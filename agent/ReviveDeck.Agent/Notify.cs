using System.Diagnostics;
using Windows.UI.Notifications;
using Windows.UI.Notifications.Management;

namespace ReviveDeck;

/// <summary>
/// "Bildirim Merkezi": reads the PC's notifications through Windows' own listener (UserNotificationListener; works
/// for this unpackaged app once the user allows it) and passes the ones from the allowed programs to the tablets.
/// Nothing is written to disk: the last 50 live in memory only, and a restart starts empty. Asked every 2 seconds
/// while it is on and a tablet is connected (the change event needs a packaged app).
/// </summary>
public sealed class NotifyService
{
    private readonly AgentCore _core;
    private readonly HashSet<uint> _seen = new();
    private readonly List<Item> _items = new();
    /// <summary>Programs that sent something lately (for the settings page's "add" list), newest first; memory only.</summary>
    private readonly List<string> _recent = new();
    private readonly Dictionary<string, string> _icons = new();
    private readonly Dictionary<string, string> _aumids = new();
    private bool _primed;
    public string Access { get; private set; } = "unknown";

    public event Action<Item>? Arrived;
    public event Action? Changed, IconsChanged;

    private static readonly System.Text.RegularExpressions.Regex Spaces = new(@"\s{2,}", System.Text.RegularExpressions.RegexOptions.Compiled);

    /// <summary>
    /// Text the tablet's fonts can draw: Android 4.x has no emoji font (4.1 none at all), so emoji, their joiners and
    /// variation selectors, and WhatsApp's invisible direction marks would show as boxes. They are dropped here.
    /// </summary>
    public static string? Plain(string? s)
    {
        if (string.IsNullOrEmpty(s)) return null;
        var b = new System.Text.StringBuilder(s.Length);
        foreach (var ch in s)
        {
            if (char.IsSurrogate(ch)) continue;                       // every emoji outside the BMP
            if (ch is >= '\u2600' and <= '\u27BF') continue;           // misc symbols, dingbats
            if (ch is >= '\u2B00' and <= '\u2BFF') continue;           // stars, arrows used as emoji
            if (ch is >= '\u2300' and <= '\u23FF') continue;           // watch, hourglass, play buttons
            if (ch is >= '\uFE00' and <= '\uFE0F' or '\u20E3') continue;  // variation selectors, keycap
            if (ch is >= '\u200B' and <= '\u200F' or >= '\u2028' and <= '\u202E' or >= '\u2060' and <= '\u206F' or '\uFEFF') continue; // zero-width, direction marks
            b.Append(char.IsControl(ch) ? ' ' : ch);
        }
        var t = Spaces.Replace(b.ToString(), " ").Trim(' ', '·', ':', '-');
        return t.Length == 0 ? null : t;
    }

    public static void SelfTest()
    {
        Debug.Assert(Plain("Ali \U0001F44D\uFE0F tamam") == "Ali tamam");
        Debug.Assert(Plain("\u2068Ayşe\u2069: Merhaba \u2764\uFE0F") == "Ayşe: Merhaba");
        Debug.Assert(Plain("\U0001F389") is null);
        Debug.Assert(Plain("Fiyat 5 € © ok") == "Fiyat 5 € © ok");
    }

    public sealed record Item(uint Id, string App, string? Title, string? Text, long At)
    {
        public bool Read { get; set; }
    }

    public NotifyService(AgentCore core) { _core = core; }

    public async Task RunAsync(CancellationToken ct)
    {
        while (!ct.IsCancellationRequested)
        {
            try { await Task.Delay(2000, ct); } catch (OperationCanceledException) { return; }
            var cfg = _core.Config.Current.Notify;
            if (!cfg.Enabled || !_core.Hub.HasClients) { _primed = false; continue; }
            try { await PollAsync(); }
            catch (Exception ex) { Log.Warn($"notify: {ex.Message}"); try { await Task.Delay(10000, ct); } catch { return; } }
        }
    }

    /// <summary>Asks Windows for access (its own prompt the first time); the answer as a word.</summary>
    public async Task<string> RequestAsync()
    {
        try { Access = Word(await UserNotificationListener.Current.RequestAccessAsync()); }
        catch (Exception ex) { Access = "error"; Log.Warn($"notify: access {ex.Message}"); }
        return Access;
    }

    private static string Word(UserNotificationListenerAccessStatus s) => s switch
    {
        UserNotificationListenerAccessStatus.Allowed => "allowed",
        UserNotificationListenerAccessStatus.Denied => "denied",
        _ => "unknown",
    };

    public string Status()
    {
        try { Access = Word(UserNotificationListener.Current.GetAccessStatus()); } catch { Access = "error"; }
        return Access;
    }

    private async Task PollAsync()
    {
        var listener = UserNotificationListener.Current;
        if (listener.GetAccessStatus() != UserNotificationListenerAccessStatus.Allowed)
        {
            if (Access != "allowed") return;
            Access = await RequestAsync();
            if (Access != "allowed") return;
        }
        Access = "allowed";
        var list = await listener.GetNotificationsAsync(NotificationKinds.Toast);
        var cfg = _core.Config.Current.Notify;

        var fresh = new List<Item>();
        foreach (var n in list.OrderBy(n => n.CreationTime))
        {
            if (!_seen.Add(n.Id) || !_primed) continue; // the ones already there when it started are not news
            string app;
            try { app = Plain(n.AppInfo.DisplayInfo.DisplayName) ?? ""; } catch { continue; }
            if (string.IsNullOrWhiteSpace(app) || app.StartsWith("Revive Deck", StringComparison.OrdinalIgnoreCase)) continue;
            lock (_recent) { _recent.Remove(app); _recent.Insert(0, app); if (_recent.Count > 20) _recent.RemoveAt(20); }
            var rule = cfg.Apps.FirstOrDefault(a => a.Name.Equals(app, StringComparison.OrdinalIgnoreCase));
            if (rule is null) continue;
            string? title = null, text = null;
            try
            {
                var binding = n.Notification.Visual.GetBinding(KnownNotificationBindings.ToastGeneric);
                var lines = binding?.GetTextElements().Select(t => t.Text).Where(t => !string.IsNullOrWhiteSpace(t)).ToList() ?? [];
                lines = lines.Select(Plain).OfType<string>().ToList();
                title = lines.FirstOrDefault();
                text = lines.Count > 1 ? string.Join(" · ", lines.Skip(1)) : null;
            }
            catch { }
            if (rule.Privacy == "app") { title = null; text = null; }
            else if (rule.Privacy == "title") text = null;
            if (title?.Length > 120) title = title[..120];
            if (text?.Length > 300) text = text[..300];
            try { _aumids[app] = n.AppInfo.AppUserModelId; } catch { }
            await IconAsync(app, n.AppInfo);
            fresh.Add(new Item(n.Id, app, title, text, n.CreationTime.ToUnixTimeSeconds()));
        }
        // ids Windows no longer holds are forgotten, so the set stays small
        var live = list.Select(n => n.Id).ToHashSet();
        _seen.RemoveWhere(id => !live.Contains(id));
        _primed = true;
        if (fresh.Count == 0) return;
        lock (_items)
        {
            foreach (var f in fresh) _items.Insert(0, f);
            if (_items.Count > 50) _items.RemoveRange(50, _items.Count - 50);
        }
        foreach (var f in fresh) Arrived?.Invoke(f);
        Changed?.Invoke();
    }

    private async Task IconAsync(string app, Windows.ApplicationModel.AppInfo info)
    {
        lock (_icons) if (_icons.ContainsKey(app)) return;
        string png = "";
        try
        {
            var logo = info.DisplayInfo.GetLogo(new Windows.Foundation.Size(64, 64));
            using var ras = await logo.OpenReadAsync();
            using var s = ras.AsStreamForRead();
            using var ms = new MemoryStream();
            await s.CopyToAsync(ms);
            if (ms.Length < 200_000) png = Convert.ToBase64String(ms.ToArray());
        }
        catch { }
        lock (_icons) _icons[app] = png;
        IconsChanged?.Invoke();
    }

    public Dictionary<string, string> IconsSnapshot() { lock (_icons) return new Dictionary<string, string>(_icons); }

    public List<string> Recent() { lock (_recent) return _recent.ToList(); }

    public object Message()
    {
        var cfg = _core.Config.Current.Notify;
        lock (_items)
            return new
            {
                t = "notifylist",
                on = cfg.Enabled,
                toast = cfg.Toast,
                quiet = Quiet(cfg),
                icons = IconSet.Pick(["notifications", "notifications_off"]),
                items = _items.Select(i => new { id = i.Id, app = i.App, title = i.Title, text = i.Text, at = i.At, read = i.Read }),
            };
    }

    /// <summary>Inside the quiet hours (no banner on the tablet; the list still fills).</summary>
    public static bool Quiet(NotifyConfig cfg)
    {
        if (!TimeOnly.TryParse(cfg.QuietFrom, out var from) || !TimeOnly.TryParse(cfg.QuietTo, out var to) || from == to) return false;
        var now = TimeOnly.FromDateTime(DateTime.Now);
        return from < to ? now >= from && now < to : now >= from || now < to;
    }

    /// <summary>The tablet's commands: open (bring the program up), read, dismiss, clear.</summary>
    public void Command(string action, uint id)
    {
        Item? item;
        lock (_items)
        {
            item = _items.FirstOrDefault(i => i.Id == id);
            switch (action)
            {
                case "clear": _items.Clear(); break;
                case "dismiss": if (item is not null) _items.Remove(item); break;
                case "read": foreach (var i in _items) i.Read = true; break;
                case "open": if (item is not null) item.Read = true; break;
            }
        }
        if (action == "open" && item is not null && _aumids.TryGetValue(item.App, out var aumid) && aumid.Length > 0)
        {
            // the Start menu's way to start (or bring up) any program by its app id, packaged or not
            try { Process.Start(new ProcessStartInfo("explorer.exe", "shell:AppsFolder\\" + aumid) { UseShellExecute = false }); }
            catch (Exception ex) { Log.Warn($"notify: open {ex.Message}"); }
        }
        Changed?.Invoke();
    }
}
