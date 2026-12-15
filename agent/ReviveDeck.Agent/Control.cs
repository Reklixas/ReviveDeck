using System.Diagnostics;
using System.Runtime.InteropServices;
using Microsoft.Win32;
using NAudio.CoreAudioApi;

namespace ReviveDeck;

// ====================================================================== mouse (touchpad widget)

/// <summary>The tablet's touchpad: relative moves, clicks and the wheel, sent straight to Windows with SendInput.</summary>
public static class MouseSender
{
    private const uint MOVE = 0x0001, LEFTDOWN = 0x0002, LEFTUP = 0x0004, RIGHTDOWN = 0x0008, RIGHTUP = 0x0010,
        MIDDLEDOWN = 0x0020, MIDDLEUP = 0x0040, WHEEL = 0x0800, HWHEEL = 0x01000;

    public static void Move(int dx, int dy)
    {
        if (dx == 0 && dy == 0) return;
        Send(new MOUSEINPUT { Dx = Math.Clamp(dx, -2000, 2000), Dy = Math.Clamp(dy, -2000, 2000), Flags = MOVE });
    }

    /// <param name="button">left | right | middle</param>
    /// <param name="action">click | down | up</param>
    public static void Button(string button, string action)
    {
        var (down, up) = button switch
        {
            "right" => (RIGHTDOWN, RIGHTUP),
            "middle" => (MIDDLEDOWN, MIDDLEUP),
            _ => (LEFTDOWN, LEFTUP),
        };
        if (action is "down" or "click") Send(new MOUSEINPUT { Flags = down });
        if (action is "up" or "click") Send(new MOUSEINPUT { Flags = up });
    }

    /// <param name="dy">Wheel notches × 120 (positive = up).</param>
    public static void Scroll(int dy, int dx)
    {
        if (dy != 0) Send(new MOUSEINPUT { Flags = WHEEL, MouseData = unchecked((uint)Math.Clamp(dy, -2400, 2400)) });
        if (dx != 0) Send(new MOUSEINPUT { Flags = HWHEEL, MouseData = unchecked((uint)Math.Clamp(dx, -2400, 2400)) });
    }

    private static void Send(MOUSEINPUT mi)
    {
        var input = new[] { new INPUT { Type = 0, U = new InputUnion { Mi = mi } } };
        SendInput(1, input, Marshal.SizeOf<INPUT>());
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct INPUT { public uint Type; public InputUnion U; }

    [StructLayout(LayoutKind.Explicit)]
    private struct InputUnion
    {
        [FieldOffset(0)] public MOUSEINPUT Mi;
        [FieldOffset(0)] public KEYBDINPUT Ki;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct MOUSEINPUT { public int Dx, Dy; public uint MouseData, Flags, Time; public IntPtr ExtraInfo; }

    [StructLayout(LayoutKind.Sequential)]
    private struct KEYBDINPUT { public ushort Vk, Scan; public uint Flags, Time; public IntPtr ExtraInfo; }

    [DllImport("user32.dll", SetLastError = true)]
    private static extern uint SendInput(uint count, INPUT[] inputs, int size);
}

// ====================================================================== power

public static class Power
{
    /// <param name="action">lock | sleep | restart | shutdown | monitors</param>
    public static string? Run(string action)
    {
        try
        {
            switch (action)
            {
                case "lock":
                    return LockWorkStation() ? null : "failed";
                case "monitors":
                    // SC_MONITORPOWER 2 = off; posted, so a hung window can never block us
                    PostMessage(new IntPtr(0xFFFF), 0x0112, new IntPtr(0xF170), new IntPtr(2));
                    return null;
                case "sleep":
                    // the reply has to leave before the PC sleeps
                    _ = Task.Run(async () => { await Task.Delay(400); SetSuspendState(false, false, false); });
                    return null;
                case "restart":
                    Process.Start(new ProcessStartInfo("shutdown.exe", "/r /t 3") { CreateNoWindow = true, UseShellExecute = false })?.Dispose();
                    return null;
                case "shutdown":
                    Process.Start(new ProcessStartInfo("shutdown.exe", "/s /t 3") { CreateNoWindow = true, UseShellExecute = false })?.Dispose();
                    return null;
                case "airplane":
                    return Airplane.ToggleAsync().GetAwaiter().GetResult();
                default:
                    return "unknown";
            }
        }
        catch (Exception ex) { return ex.Message; }
    }

    [DllImport("user32.dll")] private static extern bool LockWorkStation();
    [DllImport("user32.dll")] private static extern bool PostMessage(IntPtr hWnd, uint msg, IntPtr wParam, IntPtr lParam);
    [DllImport("powrprof.dll")] private static extern bool SetSuspendState(bool hibernate, bool force, bool disableWakeEvents);
}

/// <summary>
/// Airplane mode: every radio of the PC (Wi-Fi, Bluetooth, mobile data) off, or back on. Windows offers no public
/// switch for the mode itself, so the radios are switched one by one, which is what the mode does.
/// </summary>
public static class Airplane
{
    /// <summary>The last known state: true when no radio is on.</summary>
    public static bool On { get; private set; }

    public static async Task RefreshAsync()
    {
        try
        {
            var radios = await Windows.Devices.Radios.Radio.GetRadiosAsync();
            On = radios.Count > 0 && radios.All(r => r.State != Windows.Devices.Radios.RadioState.On);
        }
        catch (Exception ex) { Log.Warn($"airplane: {ex.Message}"); }
    }

    public static async Task<string?> ToggleAsync()
    {
        try
        {
            var access = await Windows.Devices.Radios.Radio.RequestAccessAsync();
            if (access != Windows.Devices.Radios.RadioAccessStatus.Allowed) return "denied";
            var radios = await Windows.Devices.Radios.Radio.GetRadiosAsync();
            if (radios.Count == 0) return "no-radio";
            var turnOff = radios.Any(r => r.State == Windows.Devices.Radios.RadioState.On);
            foreach (var r in radios)
            {
                try { await r.SetStateAsync(turnOff ? Windows.Devices.Radios.RadioState.Off : Windows.Devices.Radios.RadioState.On); }
                catch (Exception ex) { Log.Warn($"airplane {r.Name}: {ex.Message}"); }
            }
            await RefreshAsync();
            return null;
        }
        catch (Exception ex) { return ex.Message; }
    }
}

// ====================================================================== per-app volume and microphones

public sealed record AppAudio(string Id, string Name, int Vol, bool Muted);
public sealed record MicState(bool Has, string Name, int Vol, bool Muted, int Count, int MutedCount);

/// <summary>
/// The audio mixer of Windows: each app's volume on the default output, and the microphones. Read every 1.5 s
/// while a tablet is connected; a message goes out only when something changed.
/// </summary>
public sealed class AudioMixer
{
    private readonly object _gate = new();
    private MMDeviceEnumerator? _enumerator;
    private string _appsKey = "", _micKey = "";

    public List<AppAudio> Apps { get; private set; } = [];
    public MicState Mic { get; private set; } = new(false, "", 0, false, 0, 0);
    public event Action? AppsChanged, MicChanged, IconsChanged;
    private readonly Dictionary<string, string> _icons = new();

    /// <summary>Each app's own icon (64 px PNG, base64) by its name; sent to tablets apart, only when an app is new.</summary>
    public Dictionary<string, string> IconsSnapshot() { lock (_gate) return new Dictionary<string, string>(_icons); }

    public void Refresh()
    {
        lock (_gate)
        {
            try
            {
                _enumerator ??= new MMDeviceEnumerator();
                ReadApps();
                ReadMics();
            }
            catch (Exception ex) { Log.Warn($"mixer: {ex.Message}"); }
        }
    }

    private void ReadApps()
    {
        var list = new List<AppAudio>();
        var newIcons = false;
        using (var dev = _enumerator!.GetDefaultAudioEndpoint(DataFlow.Render, Role.Multimedia))
        {
            var manager = dev.AudioSessionManager;
            manager.RefreshSessions();
            var sessions = manager.Sessions;
            for (var i = 0; i < sessions.Count; i++)
            {
                var s = sessions[i];
                if (s.State == NAudio.CoreAudioApi.Interfaces.AudioSessionState.AudioSessionStateExpired) continue;
                string name;
                string? exe = null;
                if (s.IsSystemSoundsSession) name = "Sistem sesleri";
                else
                {
                    name = s.DisplayName;
                    try
                    {
                        using var p = Process.GetProcessById((int)s.GetProcessID);
                        if (string.IsNullOrWhiteSpace(name) || name.StartsWith('@')) name = Pretty(p);
                        if (!_icons.ContainsKey(name)) exe = p.MainModule?.FileName;
                    }
                    catch { if (string.IsNullOrWhiteSpace(name) || name.StartsWith('@')) name = "?"; }
                }
                if (exe is not null && !_icons.ContainsKey(name) && Icons.ForFile(exe, 64) is { } png) { _icons[name] = png; newIcons = true; }
                list.Add(new AppAudio(s.GetSessionInstanceIdentifier, name,
                    (int)Math.Round(s.SimpleAudioVolume.Volume * 100), s.SimpleAudioVolume.Mute));
            }
        }
        // one row per app (a browser has many sessions): the first session stands for the app
        list = list.GroupBy(a => a.Name).Select(g => g.First()).OrderBy(a => a.Name == "Sistem sesleri" ? 1 : 0).ThenBy(a => a.Name).ToList();
        if (newIcons) IconsChanged?.Invoke();
        var key = string.Join("|", list.Select(a => $"{a.Id}:{a.Vol}:{a.Muted}"));
        if (key == _appsKey) return;
        _appsKey = key;
        Apps = list;
        AppsChanged?.Invoke();
    }

    private void ReadMics()
    {
        var all = _enumerator!.EnumerateAudioEndPoints(DataFlow.Capture, DeviceState.Active).ToList();
        try
        {
            MicState state;
            if (all.Count == 0) state = new MicState(false, "", 0, false, 0, 0);
            else
            {
                using var def = _enumerator.GetDefaultAudioEndpoint(DataFlow.Capture, Role.Communications);
                state = new MicState(true, def.FriendlyName, (int)Math.Round(def.AudioEndpointVolume.MasterVolumeLevelScalar * 100),
                    def.AudioEndpointVolume.Mute, all.Count, all.Count(d => d.AudioEndpointVolume.Mute));
            }
            var key = $"{state.Has}:{state.Name}:{state.Vol}:{state.Muted}:{state.Count}:{state.MutedCount}";
            if (key == _micKey) return;
            _micKey = key;
            Mic = state;
            MicChanged?.Invoke();
        }
        finally { foreach (var d in all) d.Dispose(); }
    }

    private static string Pretty(Process p)
    {
        try
        {
            var desc = p.MainModule?.FileVersionInfo.FileDescription;
            if (!string.IsNullOrWhiteSpace(desc)) return desc.Trim();
        }
        catch { }
        return p.ProcessName;
    }

    public string? SetApp(string id, int? vol, bool? mute)
    {
        lock (_gate)
        {
            _enumerator ??= new MMDeviceEnumerator();
            using var dev = _enumerator.GetDefaultAudioEndpoint(DataFlow.Render, Role.Multimedia);
            var sessions = dev.AudioSessionManager.Sessions;
            // apply to every session of the same app (same name as the chosen row)
            var target = Apps.FirstOrDefault(a => a.Id == id);
            if (target is null) return "gone";
            var found = false;
            for (var i = 0; i < sessions.Count; i++)
            {
                var s = sessions[i];
                var match = s.GetSessionInstanceIdentifier == id;
                if (!match && !s.IsSystemSoundsSession)
                {
                    try { using var p = Process.GetProcessById((int)s.GetProcessID); match = Pretty(p) == target.Name || s.DisplayName == target.Name; }
                    catch { }
                }
                if (!match) continue;
                found = true;
                if (vol is { } v) s.SimpleAudioVolume.Volume = Math.Clamp(v, 0, 100) / 100f;
                if (mute is { } m) s.SimpleAudioVolume.Mute = m;
            }
            _appsKey = ""; // report the change at the next read
            return found ? null : "gone";
        }
    }

    /// <param name="all">true: every microphone (the panic button); false: the default one.</param>
    public string? SetMic(bool? mute, int? vol, bool all)
    {
        lock (_gate)
        {
            _enumerator ??= new MMDeviceEnumerator();
            var devices = all
                ? _enumerator.EnumerateAudioEndPoints(DataFlow.Capture, DeviceState.Active).ToList()
                : [_enumerator.GetDefaultAudioEndpoint(DataFlow.Capture, Role.Communications)];
            try
            {
                foreach (var d in devices)
                {
                    if (mute is { } m) d.AudioEndpointVolume.Mute = m;
                    if (vol is { } v) d.AudioEndpointVolume.MasterVolumeLevelScalar = Math.Clamp(v, 0, 100) / 100f;
                }
            }
            finally { foreach (var d in devices) d.Dispose(); }
            _micKey = "";
            return null;
        }
    }
}

// ====================================================================== heaviest processes

public sealed record ProcInfo(string Name, double Cpu, double Ram, int Count);

/// <summary>The apps using the most CPU and memory, grouped by name (Chrome's 30 processes are one row).</summary>
public sealed class TaskWatch
{
    private readonly Dictionary<int, TimeSpan> _lastCpu = [];
    private DateTime _lastAt;
    private static readonly HashSet<string> NeverKill = new(StringComparer.OrdinalIgnoreCase)
    {
        "System", "Idle", "Registry", "smss", "csrss", "wininit", "winlogon", "services", "lsass", "svchost", "dwm",
        "explorer", "fontdrvhost", "Memory Compression", "MsMpEng", "audiodg", "ReviveDeck", "sihost", "ctfmon",
    };

    public List<ProcInfo> Top { get; private set; } = [];

    public List<ProcInfo> Sample()
    {
        var now = DateTime.UtcNow;
        var seconds = _lastAt == default ? 0 : (now - _lastAt).TotalSeconds;
        _lastAt = now;
        var cores = Environment.ProcessorCount;
        var groups = new Dictionary<string, (double Cpu, long Ram, int Count)>(StringComparer.OrdinalIgnoreCase);
        var seen = new Dictionary<int, TimeSpan>();
        foreach (var p in Process.GetProcesses())
        {
            using (p)
            {
                try
                {
                    if (p.Id == 0) continue;
                    var name = p.ProcessName;
                    double cpu = 0;
                    try
                    {
                        var total = p.TotalProcessorTime;
                        seen[p.Id] = total;
                        if (seconds > 0 && _lastCpu.TryGetValue(p.Id, out var before))
                            cpu = (total - before).TotalSeconds / seconds / cores * 100;
                    }
                    catch { } // protected processes: memory only
                    var g = groups.GetValueOrDefault(name);
                    groups[name] = (g.Cpu + cpu, g.Ram + p.WorkingSet64, g.Count + 1);
                }
                catch { }
            }
        }
        _lastCpu.Clear();
        foreach (var kv in seen) _lastCpu[kv.Key] = kv.Value;
        Top = groups.Where(g => g.Key != "Idle")
            .Select(g => new ProcInfo(g.Key, Math.Round(Math.Max(0, g.Value.Cpu), 1), Math.Round(g.Value.Ram / 1048576.0), g.Value.Count))
            .OrderByDescending(p => p.Cpu).ThenByDescending(p => p.Ram).Take(12).ToList();
        return Top;
    }

    public static string? Kill(string name)
    {
        if (string.IsNullOrWhiteSpace(name) || NeverKill.Contains(name)) return "protected";
        var killed = 0;
        foreach (var p in Process.GetProcessesByName(name))
        {
            using (p)
            {
                try { p.Kill(entireProcessTree: true); killed++; }
                catch (Exception ex) { Log.Warn($"kill {name}: {ex.Message}"); }
            }
        }
        return killed > 0 ? null : "not-killed";
    }
}

// ====================================================================== on air

public sealed record OnAirState(bool Mic, bool Cam, List<string> MicApps, List<string> CamApps);

/// <summary>
/// Is any app using the microphone or the camera right now? Windows records this for its privacy icon under
/// CapabilityAccessManager\ConsentStore: an entry with a start time and no stop time is in use.
/// </summary>
public static class LiveStatus
{
    private const string Store = @"Software\Microsoft\Windows\CurrentVersion\CapabilityAccessManager\ConsentStore\";

    public static OnAirState Read()
    {
        var mic = InUse("microphone");
        var cam = InUse("webcam");
        return new OnAirState(mic.Count > 0, cam.Count > 0, mic, cam);
    }

    private static List<string> InUse(string capability)
    {
        var apps = new List<string>();
        try
        {
            using var root = Registry.CurrentUser.OpenSubKey(Store + capability);
            if (root is null) return apps;
            Collect(root, apps);
            using var nonPackaged = root.OpenSubKey("NonPackaged");
            if (nonPackaged is not null) Collect(nonPackaged, apps);
        }
        catch { }
        return apps;
    }

    private static void Collect(RegistryKey parent, List<string> apps)
    {
        foreach (var name in parent.GetSubKeyNames())
        {
            if (name == "NonPackaged") continue;
            using var k = parent.OpenSubKey(name);
            if (k is null) continue;
            var start = k.GetValue("LastUsedTimeStart") is long s ? s : 0;
            var stop = k.GetValue("LastUsedTimeStop") is long e ? e : -1;
            if (start > 0 && stop == 0)
            {
                // "C:#Program Files#Discord#Discord.exe" → "Discord"; "Microsoft.WindowsCamera_8wekyb3d8bbwe" → "Microsoft.WindowsCamera"
                var display = name.Contains('#') ? Path.GetFileNameWithoutExtension(name.Replace('#', '\\')) : name.Split('_')[0];
                apps.Add(display);
            }
        }
    }
}
