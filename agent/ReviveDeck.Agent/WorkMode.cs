using System.Reflection;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.Json;

namespace ReviveDeck;

/// <summary>
/// The program in front, asked once a second from the live loop and shared by everything that needs it (the usage
/// report, the work mode). Only the program's name is read, never a window title.
/// </summary>
public static class Foreground
{
    public static IntPtr Hwnd { get; private set; }
    public static int Pid { get; private set; }
    /// <summary>The program's file name without ".exe", lower case ("photoshop"); "" for the desktop and taskbar.</summary>
    public static string Key { get; private set; } = "";
    public static string Exe { get; private set; } = "";
    public static event Action? Changed;
    private static readonly Dictionary<int, string> Paths = new();

    [DllImport("user32.dll")] private static extern IntPtr GetForegroundWindow();
    [DllImport("user32.dll")] private static extern uint GetWindowThreadProcessId(IntPtr hwnd, out uint pid);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] private static extern int GetClassName(IntPtr hwnd, StringBuilder name, int max);

    public static void Poll()
    {
        var hwnd = GetForegroundWindow();
        if (hwnd == Hwnd) return;
        Hwnd = hwnd;
        GetWindowThreadProcessId(hwnd, out var pid);
        Pid = (int)pid;
        var cls = new StringBuilder(64);
        GetClassName(hwnd, cls, 64);
        // the taskbar, the desktop and the start menu belong to no program the user works in
        var shell = cls.ToString() is "Shell_TrayWnd" or "Shell_SecondaryTrayWnd" or "Progman" or "WorkerW" or "Windows.UI.Core.CoreWindow" or "XamlExplorerHostIslandWindow";
        string exe;
        lock (Paths)
        {
            if (!Paths.TryGetValue(Pid, out exe!))
            {
                if (Paths.Count > 300) Paths.Clear();
                Paths[Pid] = exe = pid == 0 ? "" : NetQuality.ImagePath(Pid) ?? "";
            }
        }
        var key = shell || exe.Length == 0 ? "" : Path.GetFileNameWithoutExtension(exe).ToLowerInvariant();
        Exe = exe;
        if (key == Key) return;
        Key = key;
        Changed?.Invoke();
    }
}

/// <summary>
/// "Çalışma Modu": while it is on, the program in front brings its shortcut panel up on the tablet (as a Stream Deck
/// changes profile). The built-in packs ship inside the exe (shortcut-packs.json); the user's changes live in the
/// config and win over a pack of the same id, so a newer built-in pack never undoes them. Keys go only to the program
/// the panel belongs to: it is brought to the front first, and when that fails nothing is sent.
/// </summary>
public sealed class WorkMode
{
    private readonly AgentCore _core;
    private readonly List<WorkPack> _builtin;
    private string _app = "";
    private IntPtr _hwnd;

    public event Action? Changed;

    public WorkMode(AgentCore core)
    {
        _core = core;
        _builtin = LoadBuiltin();
        Foreground.Changed += OnForeground;
    }

    private static List<WorkPack> LoadBuiltin()
    {
        try
        {
            using var s = Assembly.GetExecutingAssembly().GetManifestResourceStream("www/shortcut-packs.json");
            if (s is null) return [];
            using var doc = JsonDocument.Parse(s);
            var list = new List<WorkPack>();
            foreach (var p in doc.RootElement.GetProperty("packs").EnumerateArray())
            {
                list.Add(new WorkPack
                {
                    Id = p.GetProperty("id").GetString()!,
                    Name = p.GetProperty("name").GetString()!,
                    Group = p.TryGetProperty("group", out var g) ? g.GetString() ?? "" : "",
                    Procs = p.GetProperty("procs").EnumerateArray().Select(x => x.GetString()!).ToList(),
                    Keys = p.GetProperty("keys").EnumerateArray().Select(k => new WorkKey { Name = k[0].GetString()!, Combo = k[1].GetString()!, Icon = k[2].GetString()! }).ToList(),
                    Off = p.TryGetProperty("off", out var off) && off.GetBoolean(),
                });
            }
            return list;
        }
        catch (Exception ex) { Log.Warn($"workmode: packs {ex.Message}"); return []; }
    }

    /// <summary>Every pack, built-in ones overridden by the user's, then the user's own.</summary>
    public List<WorkPack> Packs()
    {
        var cfg = _core.Config.Current.WorkMode;
        var list = _builtin.Select(b => cfg.Packs.FirstOrDefault(u => u.Id == b.Id) is { } u ? u with { Builtin = true } : b with { Builtin = true }).ToList();
        list.AddRange(cfg.Packs.Where(u => _builtin.All(b => b.Id != u.Id)));
        return list;
    }

    public bool IsOn(WorkPack p)
    {
        var cfg = _core.Config.Current.WorkMode;
        if (p.Id == "browser") return cfg.Browsers;
        return cfg.Toggled.Contains(p.Id) ? p.Off : !p.Off;
    }

    private WorkPack? PackFor(string key) =>
        key.Length == 0 ? null : Packs().FirstOrDefault(p => p.Procs.Any(x => x.Equals(key, StringComparison.OrdinalIgnoreCase)));


    private void OnForeground()
    {
        var cfg = _core.Config.Current.WorkMode;
        if (!cfg.Enabled) return;
        var key = Foreground.Key;
        // its own settings page or the taskbar: the panel stays while its program's window is still there
        if (key.Length == 0 || key.StartsWith("revivedeck", StringComparison.OrdinalIgnoreCase)) { Tick(); return; }
        var pack = PackFor(key);
        if (pack is null || !IsOn(pack) || cfg.Never.Contains(key))
        {
            if (_app.Length == 0) return;
            _app = "";
            Changed?.Invoke();
            return;
        }
        _hwnd = Foreground.Hwnd;
        _closed = false;
        if (key == _app) return;
        _app = key;
        Changed?.Invoke();
    }

    /// <summary>Set when the panel's program was closed: the tablet hides it at once instead of after its short wait.</summary>
    private bool _closed;

    /// <summary>Once a second: the panel's program was closed, so its panel goes at once on every tablet.</summary>
    public void Tick()
    {
        if (_app.Length == 0 || _hwnd == IntPtr.Zero || IsWindow(_hwnd)) return;
        _app = "";
        _closed = true;
        Changed?.Invoke();
    }

    public void SetEnabled(bool on)
    {
        _core.Config.Update(c => { c.WorkMode.Enabled = on; if (on) c.WorkMode.Used = true; }, notifyTablets: false);
        _app = "";
        if (on) OnForegroundNow();
        Changed?.Invoke();
    }

    /// <summary>Looks at the front program again (after the mode or the packs changed).</summary>
    public void OnForegroundNow()
    {
        var keep = _app;
        _app = "";
        OnForeground();
        if (_app.Length == 0 && keep.Length > 0) Changed?.Invoke();
    }

    public void Never(string app)
    {
        app = app.ToLowerInvariant();
        _core.Config.Update(c => { if (!c.WorkMode.Never.Contains(app)) c.WorkMode.Never.Add(app); }, notifyTablets: false);
        if (_app == app) { _app = ""; Changed?.Invoke(); }
    }

    public object Message()
    {
        var cfg = _core.Config.Current.WorkMode;
        var pack = _app.Length > 0 && cfg.Enabled ? PackFor(_app) : null;
        string? icon = null;
        if (pack is not null && Foreground.Key == _app && Foreground.Exe.Length > 0) icon = Icons.ForFile(Foreground.Exe, 64);
        return new
        {
            t = "workmode",
            on = cfg.Enabled,
            bar = cfg.Used && cfg.Bar,
            app = pack is null ? null : _app,
            closed = pack is null && _closed,
            name = pack?.Name,
            icon,
            keys = pack?.Keys.Select(k => new { n = k.Name, i = k.Icon }),
            icons = IconSet.Pick((pack?.Keys.Select(k => k.Icon) ?? []).Append("work")), // "work": the top bar's switch
        };
    }

    // ------------------------------------------------------------------ sending a key, to the right program only

    [DllImport("user32.dll")] private static extern bool SetForegroundWindow(IntPtr hwnd);
    [DllImport("user32.dll")] private static extern IntPtr GetForegroundWindow();
    [DllImport("user32.dll")] private static extern bool IsWindow(IntPtr hwnd);
    [DllImport("user32.dll")] private static extern bool IsWindowVisible(IntPtr hwnd);
    [DllImport("user32.dll")] private static extern bool IsIconic(IntPtr hwnd);
    [DllImport("user32.dll")] private static extern bool ShowWindow(IntPtr hwnd, int cmd);
    [DllImport("user32.dll")] private static extern uint GetWindowThreadProcessId(IntPtr hwnd, out uint pid);
    [DllImport("user32.dll")] private static extern void keybd_event(byte vk, byte scan, uint flags, UIntPtr extra);
    [DllImport("user32.dll")] private static extern bool EnumWindows(EnumProc proc, IntPtr lParam);
    [DllImport("user32.dll")] private static extern IntPtr GetWindow(IntPtr hwnd, uint cmd);
    private delegate bool EnumProc(IntPtr hwnd, IntPtr lParam);

    [DllImport("kernel32.dll")] private static extern IntPtr OpenProcess(uint access, bool inherit, int pid);
    [DllImport("kernel32.dll")] private static extern bool CloseHandle(IntPtr h);
    [DllImport("advapi32.dll", SetLastError = true)] private static extern bool OpenProcessToken(IntPtr process, uint access, out IntPtr token);
    [DllImport("advapi32.dll")] private static extern bool GetTokenInformation(IntPtr token, int cls, out int info, int len, out int ret);

    private static int PidOf(IntPtr hwnd) { GetWindowThreadProcessId(hwnd, out var p); return (int)p; }

    private static string KeyOfPid(int pid) => NetQuality.ImagePath(pid) is { } path ? Path.GetFileNameWithoutExtension(path).ToLowerInvariant() : "";

    /// <summary>True when the process runs as administrator (or cannot even be looked at, which means the same).</summary>
    private static bool Elevated(int pid)
    {
        var h = OpenProcess(0x1000, false, pid); // PROCESS_QUERY_LIMITED_INFORMATION
        if (h == IntPtr.Zero) return true;
        try
        {
            if (!OpenProcessToken(h, 0x0008, out var token)) return true; // TOKEN_QUERY
            try { return GetTokenInformation(token, 20, out var elevated, 4, out _) && elevated != 0; } // TokenElevation
            finally { CloseHandle(token); }
        }
        finally { CloseHandle(h); }
    }

    private static readonly bool SelfElevated = Elevated(Environment.ProcessId);

    /// <summary>A visible top-level window of the program (the last one it brought up first).</summary>
    private IntPtr FindWindow(string app)
    {
        if (_hwnd != IntPtr.Zero && IsWindow(_hwnd) && KeyOfPid(PidOf(_hwnd)) == app) return _hwnd;
        IntPtr found = IntPtr.Zero;
        EnumWindows((h, _) =>
        {
            if (!IsWindowVisible(h) || GetWindow(h, 4) != IntPtr.Zero) return true; // GW_OWNER: dialogs and tool windows aside
            if (KeyOfPid(PidOf(h)) != app) return true;
            found = h;
            return false;
        }, IntPtr.Zero);
        return found;
    }

    /// <summary>Sends the pack's key number <paramref name="index"/> to <paramref name="app"/>; the error to show, or null.</summary>
    public string? Press(string app, int index)
    {
        var pack = PackFor(app);
        if (pack is null || index < 0 || index >= pack.Keys.Count) return "Bu kısayol artık yok";
        var name = pack.Name;
        var fg = GetForegroundWindow();
        if (KeyOfPid(PidOf(fg)) != app)
        {
            var win = FindWindow(app);
            if (win == IntPtr.Zero) return $"{name} açık değil";
            if (IsIconic(win)) ShowWindow(win, 9); // SW_RESTORE
            // Windows lets a program take the front only right after input: a lone Alt tap counts as that
            keybd_event(0x12, 0, 0, UIntPtr.Zero);
            keybd_event(0x12, 0, 2, UIntPtr.Zero);
            SetForegroundWindow(win);
            Thread.Sleep(120);
            fg = GetForegroundWindow();
            if (KeyOfPid(PidOf(fg)) != app) return $"{name} önde değil";
        }
        if (!SelfElevated && Elevated(PidOf(fg)))
            return $"{name} yönetici olarak çalışıyor; tuş gönderilemez. Revive Deck'i de yönetici olarak aç.";
        return KeyPresser.SendCombos(pack.Keys[index].Combo) is { } err ? err : null;
    }

    /// <summary>Programs with a window now, for a new pack (name and what it is called).</summary>
    public List<object> Windows()
    {
        var seen = new Dictionary<string, string>();
        EnumWindows((h, _) =>
        {
            if (!IsWindowVisible(h) || GetWindow(h, 4) != IntPtr.Zero) return true;
            var path = NetQuality.ImagePath(PidOf(h));
            if (path is null) return true;
            var key = Path.GetFileNameWithoutExtension(path).ToLowerInvariant();
            if (seen.ContainsKey(key) || key.StartsWith("revivedeck")) return true;
            string desc = key;
            try { var v = System.Diagnostics.FileVersionInfo.GetVersionInfo(path); if (v.FileDescription is { Length: > 1 } d) desc = d.Trim(); } catch { }
            seen[key] = desc;
            return true;
        }, IntPtr.Zero);
        return seen.OrderBy(kv => kv.Value).Select(kv => (object)new { key = kv.Key, name = kv.Value }).ToList();
    }
}

public sealed record WorkKey
{
    public string Name { get; set; } = "";
    /// <summary>Keys as the shortcut editor writes them: "ctrl+shift+z"; several in a row with commas ("ctrl+k, ctrl+c").</summary>
    public string Combo { get; set; } = "";
    public string Icon { get; set; } = "keyboard";
}

public sealed record WorkPack
{
    public string Id { get; set; } = "";
    public string Name { get; set; } = "";
    public string Group { get; set; } = "";
    public List<string> Procs { get; set; } = [];
    public List<WorkKey> Keys { get; set; } = [];
    /// <summary>Off unless turned on (the browser pack).</summary>
    public bool Off { get; set; }
    [System.Text.Json.Serialization.JsonIgnore] public bool Builtin { get; init; }
}
