using System.Runtime.InteropServices;
using Microsoft.Win32;

namespace ReviveDeck;

/// <summary>
/// Is the user at the desk? "present" (using the PC), "idle" (no keyboard or mouse for a minute) or "locked" (the
/// PC is locked or asleep). The tablet dims and then shows its night clock on its own timers; this only reports.
/// While the user is away it also counts what happened (finished Claude/Codex sessions, OBS recordings that ended,
/// files that landed in Downloads) for the "Sen yokken" card when they are back.
/// </summary>
public sealed class Presence : IDisposable
{
    private static readonly TimeSpan IdleAfter = TimeSpan.FromSeconds(60);
    private readonly SettingsStore _config;
    private readonly ObsClient _obs;
    private readonly object _gate = new();
    private string _state = "present";
    private DateTimeOffset _since = DateTimeOffset.UtcNow;
    private bool _locked, _wasRecording;
    // while away
    private DateTimeOffset? _awayFrom;
    private int _obsDone, _downloads;
    private FileSystemWatcher? _watch;

    public event Action? Changed;
    /// <summary>The user is back after something happened: the card's lines.</summary>
    public event Action? Welcome;
    /// <summary>The last "Sen yokken" card's lines.</summary>
    public List<string> WelcomeLines { get; private set; } = [];

    public Presence(SettingsStore config, ObsClient obs)
    {
        _config = config;
        _obs = obs;
        _wasRecording = obs.State.Recording;
        obs.Changed += OnObs;
        SystemEvents.SessionSwitch += OnSession;
        SystemEvents.PowerModeChanged += OnPower;
    }

    public void Dispose()
    {
        SystemEvents.SessionSwitch -= OnSession;
        SystemEvents.PowerModeChanged -= OnPower;
        _obs.Changed -= OnObs;
        StopWatch();
    }

    public object Message()
    {
        lock (_gate)
            return new
            {
                t = "presence", state = _state,
                since = _since.ToUnixTimeMilliseconds(),
                ago = (long)(DateTimeOffset.UtcNow - _since).TotalMilliseconds, // the tablet's own clock may be off
            };
    }

    private void OnSession(object? s, SessionSwitchEventArgs e)
    {
        if (e.Reason is SessionSwitchReason.SessionLock or SessionSwitchReason.ConsoleDisconnect or SessionSwitchReason.RemoteDisconnect) { _locked = true; Set("locked", DateTimeOffset.UtcNow); }
        else if (e.Reason is SessionSwitchReason.SessionUnlock or SessionSwitchReason.ConsoleConnect or SessionSwitchReason.SessionLogon) { _locked = false; Set("present", DateTimeOffset.UtcNow); }
    }

    private void OnPower(object? s, PowerModeChangedEventArgs e)
    {
        if (e.Mode == PowerModes.Suspend) Set("locked", DateTimeOffset.UtcNow);
        // after waking, the next tick decides (the lock screen keeps it "locked" through SessionSwitch)
    }

    private void OnObs()
    {
        var rec = _obs.State.Recording;
        lock (_gate) { if (_wasRecording && !rec && _awayFrom is not null) _obsDone++; }
        _wasRecording = rec;
    }

    /// <summary>Called once a second.</summary>
    public void Tick()
    {
        if (_locked) return;
        var idle = IdleTime();
        var look = _config.Current.Look;
        // a film or a game on the whole screen: watching, not away
        if (idle >= IdleAfter && !(look.DeskFullscreen && FullScreenApp())) Set("idle", DateTimeOffset.UtcNow - idle);
        else if (idle < TimeSpan.FromSeconds(2) || _state == "idle") Set("present", DateTimeOffset.UtcNow);
    }

    private void Set(string state, DateTimeOffset since)
    {
        List<string>? back = null;
        lock (_gate)
        {
            if (_state == state) return;
            var was = _state;
            _state = state;
            _since = since;
            if (state != "present" && _awayFrom is null) StartAway(since);
            else if (state == "present" && was != "present") back = EndAway();
        }
        Log.Info($"presence: {state}" + (back is null ? "" : $" ({back.Count} while away)"));
        Changed?.Invoke();
        if (back is { Count: > 0 }) { WelcomeLines = back; Welcome?.Invoke(); }
    }

    // ------------------------------------------------------------------ while away

    private void StartAway(DateTimeOffset from)
    {
        _awayFrom = from;
        _obsDone = 0;
        _downloads = 0;
        if (!_config.Current.Look.DeskWelcome) return;
        // shortcut: the usual Downloads folder only; a moved Downloads folder (Known Folder redirect) is not watched
        var dl = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Downloads");
        if (!Directory.Exists(dl)) return;
        try
        {
            _watch = new FileSystemWatcher(dl) { IncludeSubdirectories = false, NotifyFilter = NotifyFilters.FileName };
            _watch.Created += (_, e) => Landed(e.Name);
            _watch.Renamed += (_, e) => { if (Partial(e.OldName)) Landed(e.Name); };
            _watch.EnableRaisingEvents = true;
        }
        catch (Exception ex) { Log.Warn($"downloads watch: {ex.Message}"); }
    }

    private static bool Partial(string? name) =>
        name is not null && (name.EndsWith(".crdownload", StringComparison.OrdinalIgnoreCase) || name.EndsWith(".part", StringComparison.OrdinalIgnoreCase)
            || name.EndsWith(".tmp", StringComparison.OrdinalIgnoreCase) || name.EndsWith(".download", StringComparison.OrdinalIgnoreCase)
            || name.EndsWith(".partial", StringComparison.OrdinalIgnoreCase));

    private void Landed(string? name)
    {
        if (name is null || Partial(name) || name.StartsWith('~') || name.StartsWith('.')) return;
        lock (_gate) _downloads++;
    }

    private void StopWatch()
    {
        try { _watch?.Dispose(); } catch { }
        _watch = null;
    }

    /// <summary>The user is back: what happened, or nothing when the break was short or quiet.</summary>
    private List<string>? EndAway()
    {
        var from = _awayFrom;
        _awayFrom = null;
        StopWatch();
        if (from is null || !_config.Current.Look.DeskWelcome || DateTimeOffset.UtcNow - from < TimeSpan.FromMinutes(2)) return null;
        var lines = new List<string>();
        int claude = FinishedSessions(ClaudeProjects(), from.Value, top: true), codex = FinishedSessions(CodexSessions(), from.Value, top: false);
        if (claude > 0) lines.Add($"{claude} Claude oturumu tamamlandı");
        if (codex > 0) lines.Add($"{codex} Codex oturumu tamamlandı");
        if (_obsDone > 0) lines.Add(_obsDone == 1 ? "OBS kaydı bitti" : $"{_obsDone} OBS kaydı bitti");
        if (_downloads > 0) lines.Add($"İndirilenlere {_downloads} dosya geldi");
        return lines;
    }

    private static string Home => Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
    private static IEnumerable<string> ClaudeProjects()
    {
        var root = Path.Combine(Environment.GetEnvironmentVariable("CLAUDE_CONFIG_DIR") is { Length: > 0 } c ? c : Path.Combine(Home, ".claude"), "projects");
        return Directory.Exists(root) ? Directory.EnumerateDirectories(root) : [];
    }
    private static IEnumerable<string> CodexSessions()
    {
        var root = Path.Combine(Environment.GetEnvironmentVariable("CODEX_HOME") is { Length: > 0 } h ? h : Path.Combine(Home, ".codex"), "sessions");
        return Directory.Exists(root) ? [root] : [];
    }

    /// <summary>
    /// Session logs written while the user was away that have been quiet for a minute since: sessions that worked
    /// and then stopped (finished or waiting for an answer).
    /// </summary>
    private static int FinishedSessions(IEnumerable<string> dirs, DateTimeOffset from, bool top)
    {
        var quiet = DateTime.UtcNow - TimeSpan.FromMinutes(1);
        var n = 0;
        try
        {
            foreach (var d in dirs)
                foreach (var f in new DirectoryInfo(d).EnumerateFiles("*.jsonl", top ? SearchOption.TopDirectoryOnly : SearchOption.AllDirectories))
                {
                    var t = f.LastWriteTimeUtc;
                    if (t > from.UtcDateTime && t < quiet) n++;
                }
        }
        catch (Exception ex) { Log.Warn($"away sessions: {ex.Message}"); }
        return n;
    }

    // ------------------------------------------------------------------ Windows

    [StructLayout(LayoutKind.Sequential)]
    private struct LASTINPUTINFO { public uint cbSize; public uint dwTime; }
    [DllImport("user32.dll")] private static extern bool GetLastInputInfo(ref LASTINPUTINFO info);
    [DllImport("shell32.dll")] private static extern int SHQueryUserNotificationState(out int state);

    internal static TimeSpan IdleTime()
    {
        var info = new LASTINPUTINFO { cbSize = (uint)Marshal.SizeOf<LASTINPUTINFO>() };
        if (!GetLastInputInfo(ref info)) return TimeSpan.Zero;
        return TimeSpan.FromMilliseconds(unchecked((uint)Environment.TickCount - info.dwTime));
    }

    /// <summary>A full-screen app (film, game, presentation) is in front.</summary>
    internal static bool FullScreenApp()
    {
        // 2: busy (a full-screen app), 3: Direct3D full screen, 4: presentation mode
        try { return SHQueryUserNotificationState(out var s) == 0 && s is 2 or 3 or 4; }
        catch { return false; }
    }
}
