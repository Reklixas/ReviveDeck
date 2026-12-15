using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Text.Json;

namespace ReviveDeck;

/// <summary>
/// "Uygulama Kullanım Raporu": how long each program was in front while the user was at the PC (or playing full
/// screen). Once a second it asks Windows for the foreground window's process; only the program's name is kept,
/// never a window title. A small JSON file per day in %AppData%\ReviveDeck\usage, at most 60 days, written once a
/// minute, and only while the feature is on.
/// </summary>
public sealed class UsageService
{
    public static readonly string[] Cats = ["İş", "Oyun", "Sosyal", "Eğlence", "Diğer"];
    private const int KeepDays = 60, DeepBlock = 25 * 60, Gap = 120;
    private static string Dir => Directory.CreateDirectory(Path.Combine(DeckPaths.Data, "usage")).FullName;

    private readonly AgentCore _core;
    private readonly object _gate = new();
    private Day _today;
    private DateTime _date = DateTime.Today;
    private readonly Dictionary<string, AppInfo> _apps;
    private readonly Dictionary<int, string> _pidKey = new();
    private readonly Dictionary<string, string> _icons = new();
    private string _current = "";
    private bool _dirty;
    private long _lastSave, _lastSent;
    // the work block running now: its start, and when work was last in front (a short look elsewhere does not end it)
    private long _blockStart, _lastWork;

    public event Action? Changed, IconsChanged;
    public event Action<List<string>>? Summary;

    public UsageService(AgentCore core)
    {
        _core = core;
        _apps = Read<Dictionary<string, AppInfo>>(Path.Combine(Dir, "apps.json")) ?? new();
        _today = Read<Day>(DayFile(_date)) ?? new Day();
    }

    public sealed class Day
    {
        public Dictionary<string, long> Apps { get; set; } = new();
        /// <summary>Seconds in unbroken work blocks of 25 minutes or more.</summary>
        public long Deep { get; set; }
        /// <summary>Program changes while working.</summary>
        public int Switches { get; set; }
    }

    public sealed class AppInfo
    {
        public string Name { get; set; } = "";
        public string Exe { get; set; } = "";
        /// <summary>The category worked out on first sight (a game, a known program, or "Diğer").</summary>
        public string Auto { get; set; } = "Diğer";
    }

    private static string DayFile(DateTime d) => Path.Combine(Dir, d.ToString("yyyy-MM-dd") + ".json");

    private static T? Read<T>(string file)
    {
        try { return File.Exists(file) ? JsonSerializer.Deserialize<T>(File.ReadAllText(file)) : default; }
        catch { return default; }
    }

    private static void Write(string file, object value)
    {
        var tmp = file + ".tmp";
        File.WriteAllText(tmp, JsonSerializer.Serialize(value));
        File.Move(tmp, file, true);
    }

    private static readonly Dictionary<string, string> Known = new(StringComparer.OrdinalIgnoreCase)
    {
        ["discord"] = "Sosyal", ["whatsapp"] = "Sosyal", ["telegram"] = "Sosyal", ["signal"] = "Sosyal", ["instagram"] = "Sosyal",
        ["chrome"] = "Eğlence", ["msedge"] = "Eğlence", ["firefox"] = "Eğlence", ["opera"] = "Eğlence", ["brave"] = "Eğlence",
        ["spotify"] = "Eğlence", ["vlc"] = "Eğlence", ["netflix"] = "Eğlence", ["steam"] = "Oyun", ["epicgameslauncher"] = "Oyun",
        ["code"] = "İş", ["devenv"] = "İş", ["winword"] = "İş", ["excel"] = "İş", ["powerpnt"] = "İş", ["outlook"] = "İş",
        ["olk"] = "İş", ["onenote"] = "İş", ["teams"] = "İş", ["ms-teams"] = "İş", ["slack"] = "İş", ["notepad++"] = "İş",
        ["rider64"] = "İş", ["idea64"] = "İş", ["pycharm64"] = "İş", ["studio64"] = "İş", ["windowsterminal"] = "İş",
        ["powershell"] = "İş", ["cmd"] = "İş", ["claude"] = "İş", ["cursor"] = "İş", ["figma"] = "İş", ["photoshop"] = "İş", ["obs64"] = "İş",
    };

    public string CategoryOf(string key) =>
        _core.Config.Current.Usage.Categories.TryGetValue(key, out var c) && Cats.Contains(c) ? c
        : _apps.TryGetValue(key, out var a) ? a.Auto : "Diğer";

    private string AutoCategory(string key, string exe)
    {
        if (exe.Contains("\\steamapps\\common\\", StringComparison.OrdinalIgnoreCase)) return "Oyun";
        if (_core.StoreGames.Games.Any(g => g.Exe is { Length: > 0 } e && Path.GetDirectoryName(e) is { } d && exe.StartsWith(d + "\\", StringComparison.OrdinalIgnoreCase))) return "Oyun";
        return Known.GetValueOrDefault(key, "Diğer");
    }

    [DllImport("user32.dll")] private static extern IntPtr GetForegroundWindow();
    [DllImport("user32.dll")] private static extern uint GetWindowThreadProcessId(IntPtr hwnd, out uint pid);

    /// <summary>Called once a second from the live loop.</summary>
    public void Tick()
    {
        var cfg = _core.Config.Current.Usage;
        if (!cfg.Enabled) return;
        var now = DateTimeOffset.UtcNow.ToUnixTimeSeconds();
        if (DateTime.Today != _date) Rollover();

        var idle = Presence.IdleTime();
        var key = "";
        if (idle < TimeSpan.FromSeconds(60) || Presence.FullScreenApp())
        {
            var pid = Foreground.Pid; // asked once a second by the live loop, shared with the work mode
            key = pid == 0 ? "" : KeyOf(pid);
        }
        lock (_gate)
        {
            if (key.Length > 0 && !cfg.Exclude.Contains(key, StringComparer.OrdinalIgnoreCase))
            {
                _today.Apps[key] = _today.Apps.GetValueOrDefault(key) + 1;
                _dirty = true;
                var work = CategoryOf(key) == "İş";
                if (key != _current && _current.Length > 0 && (work || CategoryOf(_current) == "İş")) _today.Switches++;
                if (work)
                {
                    if (_blockStart == 0 || now - _lastWork > Gap) { CloseBlock(); _blockStart = now; }
                    _lastWork = now;
                }
            }
            else key = "";
            if (_blockStart > 0 && now - _lastWork > Gap) CloseBlock();
            _current = key;
        }
        if (now - _lastSave >= 60) Save();
        if (now - _lastSent >= 30) { _lastSent = now; Changed?.Invoke(); }
        CheckSummary();
    }

    /// <summary>A work block ended: 25 minutes or more of it count toward the focus score.</summary>
    private void CloseBlock()
    {
        if (_blockStart > 0 && _lastWork - _blockStart >= DeepBlock) _today.Deep += _lastWork - _blockStart;
        _blockStart = 0;
    }

    private string KeyOf(int pid)
    {
        if (_pidKey.TryGetValue(pid, out var k)) return k;
        var exe = NetQuality.ImagePath(pid) ?? "";
        k = exe.Length == 0 ? "" : Path.GetFileNameWithoutExtension(exe).ToLowerInvariant();
        if (k is "explorer" or "lockapp" or "searchhost" or "shellexperiencehost" or "startmenuexperiencehost") k = k == "explorer" ? "explorer" : "";
        if (_pidKey.Count > 500) _pidKey.Clear();
        _pidKey[pid] = k;
        if (k.Length > 0 && !_apps.ContainsKey(k))
        {
            string name = k;
            try { var v = FileVersionInfo.GetVersionInfo(exe); name = v.FileDescription is { Length: > 1 } d ? d.Trim() : v.ProductName is { Length: > 1 } p ? p.Trim() : k; } catch { }
            if (k == "explorer") name = "Dosya Gezgini";
            lock (_gate) _apps[k] = new AppInfo { Name = name, Exe = exe, Auto = AutoCategory(k, exe) };
            _dirty = true;
        }
        if (k.Length > 0 && !_icons.ContainsKey(k) && exe.Length > 0 && Icons.ForFile(exe, 64) is { } png)
        {
            _icons[k] = png;
            IconsChanged?.Invoke();
        }
        return k;
    }

    private void Rollover()
    {
        lock (_gate) CloseBlock();
        Save();
        lock (_gate)
        {
            _date = DateTime.Today;
            _today = Read<Day>(DayFile(_date)) ?? new Day();
            _blockStart = 0;
        }
        foreach (var f in Directory.GetFiles(Dir, "????-??-??.json"))
            if (DateTime.TryParse(Path.GetFileNameWithoutExtension(f), out var d) && (DateTime.Today - d).TotalDays > KeepDays)
                try { File.Delete(f); } catch { }
    }

    public void Save()
    {
        lock (_gate)
        {
            _lastSave = DateTimeOffset.UtcNow.ToUnixTimeSeconds();
            if (!_dirty || !_core.Config.Current.Usage.Enabled) return;
            try
            {
                Write(DayFile(_date), _today);
                Write(Path.Combine(Dir, "apps.json"), _apps);
                _dirty = false;
            }
            catch (Exception ex) { Log.Warn($"usage: save {ex.Message}"); }
        }
    }

    public void Clear()
    {
        lock (_gate)
        {
            foreach (var f in Directory.GetFiles(Dir)) try { File.Delete(f); } catch { }
            _today = new Day();
            _apps.Clear();
            _pidKey.Clear();
            _blockStart = 0;
            _dirty = false;
        }
        Changed?.Invoke();
    }

    public Dictionary<string, string> IconsSnapshot() => new(_icons);

    private Day DayOf(DateTime d) => d == _date ? _today : Read<Day>(DayFile(d)) ?? new Day();

    /// <summary>
    /// The focus score, 0-100: every minute of an unbroken work block of 25 minutes or more earns points (4 hours make
    /// 100), and every 10 program changes while working take one point off (at most 30).
    /// </summary>
    public static int Focus(Day d, long liveDeep = 0) =>
        (int)Math.Clamp(Math.Round((d.Deep + liveDeep) / 60.0 / 240 * 100) - Math.Min(30, d.Switches / 10), 0, 100);

    private long LiveDeep(long now) => _blockStart > 0 && _lastWork - _blockStart >= DeepBlock ? _lastWork - _blockStart : 0;

    private object Report(int days)
    {
        var sums = new Dictionary<string, long>();
        var totals = new List<long>();
        for (var i = days - 1; i >= 0; i--)
        {
            var d = DayOf(_date.AddDays(-i));
            totals.Add(d.Apps.Values.Sum());
            foreach (var (k, s) in d.Apps) sums[k] = sums.GetValueOrDefault(k) + s;
        }
        var cats = Cats.ToDictionary(c => c, _ => 0L);
        foreach (var (k, s) in sums) cats[CategoryOf(k)] += s;
        return new
        {
            total = sums.Values.Sum(),
            cats = Cats.Select(c => cats[c]).ToArray(),
            apps = sums.OrderByDescending(kv => kv.Value).Take(5)
                .Select(kv => new { key = kv.Key, name = _apps.TryGetValue(kv.Key, out var a) ? a.Name : kv.Key, s = kv.Value, cat = Array.IndexOf(Cats, CategoryOf(kv.Key)) }),
            days = totals,
        };
    }

    /// <summary>Each daily limit with today's use of it.</summary>
    public List<(string Name, long Used, int Limit)> Goals()
    {
        var list = new List<(string, long, int)>();
        lock (_gate)
            foreach (var g in _core.Config.Current.Usage.Goals)
            {
                if (g.Minutes <= 0 || string.IsNullOrWhiteSpace(g.Target)) continue;
                var used = Cats.Contains(g.Target)
                    ? _today.Apps.Where(kv => CategoryOf(kv.Key) == g.Target).Sum(kv => kv.Value)
                    : _today.Apps.GetValueOrDefault(g.Target.ToLowerInvariant());
                var name = Cats.Contains(g.Target) ? g.Target : _apps.TryGetValue(g.Target.ToLowerInvariant(), out var a) ? a.Name : g.Target;
                list.Add((name, used, g.Minutes));
            }
        return list;
    }

    public object Message()
    {
        var cfg = _core.Config.Current.Usage;
        if (!cfg.Enabled) return new { t = "usage", on = false };
        lock (_gate)
        {
            var now = DateTimeOffset.UtcNow.ToUnixTimeSeconds();
            var goals = Goals().Select(g => new { name = g.Name, used = g.Used, limit = g.Limit * 60L, over = g.Used > g.Limit * 60L }).ToList();
            return new
            {
                t = "usage",
                on = true,
                cats = Cats,
                today = Report(1),
                week = Report(7),
                focus = Focus(_today, LiveDeep(now)),
                goals,
                over = goals.Any(g => g.over),
            };
        }
    }

    /// <summary>The API's view for the settings page: the last 7 days, every program seen, and the settings.</summary>
    public object Overview()
    {
        lock (_gate)
        {
            var days = Enumerable.Range(0, 7).Select(i => _date.AddDays(i - 6)).Select(d =>
            {
                var day = DayOf(d);
                var cats = Cats.ToDictionary(c => c, _ => 0L);
                foreach (var (k, s) in day.Apps) cats[CategoryOf(k)] += s;
                return new { date = d.ToString("yyyy-MM-dd"), cats = Cats.Select(c => cats[c]).ToArray(), focus = Focus(day) };
            }).ToList();
            var week = new Dictionary<string, long>();
            for (var i = 0; i < 7; i++) foreach (var (k, s) in DayOf(_date.AddDays(-i)).Apps) week[k] = week.GetValueOrDefault(k) + s;
            var cfg = _core.Config.Current.Usage;
            var apps = _apps.Keys.Concat(cfg.Exclude).Distinct(StringComparer.OrdinalIgnoreCase)
                .Select(k => new { key = k, name = _apps.TryGetValue(k, out var a) ? a.Name : k, cat = CategoryOf(k), s = week.GetValueOrDefault(k), excluded = cfg.Exclude.Contains(k, StringComparer.OrdinalIgnoreCase) })
                .OrderByDescending(a => a.s).ToList();
            return new { cfg.Enabled, cats = Cats, days, apps, goals = cfg.Goals, categories = cfg.Categories, cfg.SummaryDay, cfg.SummaryHour };
        }
    }

    /// <summary>Once a week (Sunday evening by default) a summary card on the tablet.</summary>
    private void CheckSummary()
    {
        var cfg = _core.Config.Current.Usage;
        var now = DateTime.Now;
        if (cfg.SummaryDay < 0 || (int)now.DayOfWeek != cfg.SummaryDay || now.Hour < cfg.SummaryHour || !_core.Hub.HasClients) return;
        var mark = Path.Combine(Dir, "summary.txt");
        var stamp = now.ToString("yyyy-MM-dd");
        try { if (File.Exists(mark) && File.ReadAllText(mark).Trim() == stamp) return; File.WriteAllText(mark, stamp); } catch { return; }
        Summary?.Invoke(WeekLines());
    }

    public List<string> WeekLines()
    {
        lock (_gate)
        {
            long This(int from) => Enumerable.Range(from, 7).Sum(i => DayOf(_date.AddDays(-i)).Apps.Values.Sum());
            long week = This(0), before = This(7);
            var lines = new List<string> { $"Bu hafta {Hours(week)} bilgisayar başındaydın" };
            if (before > 0)
            {
                var diff = (week - before) * 100 / before;
                lines.Add(diff == 0 ? "Geçen haftayla aynı" : $"Geçen haftaya göre %{Math.Abs(diff)} {(diff > 0 ? "daha fazla" : "daha az")}");
            }
            var games = new Dictionary<string, long>();
            for (var i = 0; i < 7; i++)
                foreach (var (k, s) in DayOf(_date.AddDays(-i)).Apps)
                    if (CategoryOf(k) == "Oyun" && k is not "steam" and not "epicgameslauncher") games[k] = games.GetValueOrDefault(k) + s;
            if (games.Count > 0)
            {
                var top = games.MaxBy(kv => kv.Value);
                lines.Add($"En çok oynanan: {(_apps.TryGetValue(top.Key, out var a) ? a.Name : top.Key)} ({Hours(top.Value)})");
            }
            var best = Enumerable.Range(0, 7).Select(i => (Day: _date.AddDays(-i), Score: Focus(DayOf(_date.AddDays(-i))))).MaxBy(x => x.Score);
            if (best.Score > 0) lines.Add($"En yüksek odak: {best.Day.ToString("dddd", System.Globalization.CultureInfo.GetCultureInfo("tr-TR"))} ({best.Score} puan)");
            return lines;
        }
    }

    private static string Hours(long s) => s >= 3600 ? $"{s / 3600} sa {s % 3600 / 60} dk" : $"{s / 60} dk";
}
