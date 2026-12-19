using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace ReviveDeck;

public sealed class DeckSettings
{
    /// <summary>Stable id of this PC, so a tablet finds it again after its address changes.</summary>
    public string AgentId { get; set; } = "";
    /// <summary>The name tablets show; empty = the computer's name.</summary>
    public string Name { get; set; } = "";
    public string Accent { get; set; } = "#3DFFA8";
    public List<PairedDevice> Devices { get; set; } = [];
    public List<Shortcut> Shortcuts { get; set; } = [];
    public bool ClaudeUsage { get; set; } = true;
    public WeatherConfig Weather { get; set; } = new();
    public ObsConfig Obs { get; set; } = new();
    /// <summary>The tablet's Games tab with the installed Steam games.</summary>
    public bool SteamGames { get; set; } = true;
    public DiscordConfig Discord { get; set; } = new();
    /// <summary>Tablets may lock, sleep, restart or shut down this PC (they ask for a 1-second hold first).</summary>
    public bool AllowPower { get; set; } = true;
    /// <summary>Tablets may end apps from the process list.</summary>
    public bool AllowKill { get; set; } = true;
    public PageGrid Grid { get; set; } = new();
    /// <summary>The tablet's pages; empty in configs from before pages existed (filled with the defaults on load).</summary>
    public List<Page> Pages { get; set; } = [];
    /// <summary>The layout for an upright tablet (null: the tablet stays sideways and never turns).</summary>
    public PageGrid? PortraitGrid { get; set; }
    public List<Page>? PortraitPages { get; set; }
    /// <summary>Devices with a layout of their own (by device id): a phone and a big tablet need different pages.</summary>
    public Dictionary<string, DeviceLayout> DeviceLayouts { get; set; } = new();
    /// <summary>The to-do list (settings page "Yapılacaklar", ticked off on the tablet).</summary>
    public List<TodoItem> Todos { get; set; } = [];
    /// <summary>The market card's portfolio and alarms (kept on this PC only).</summary>
    public MarketConfig Market { get; set; } = new();
    public NotifyConfig Notify { get; set; } = new();
    public MailConfig Mail { get; set; } = new();
    public AgentConfig Agent { get; set; } = new();
    public VaultConfig Vault { get; set; } = new();
    /// <summary>The app usage report: off until turned on (nothing is recorded while off).</summary>
    public UsageConfig Usage { get; set; } = new();
    public WorkModeConfig WorkMode { get; set; } = new();

    /// <summary>The grid and pages a device shows: its own when it has them, otherwise the shared ones.</summary>
    public (PageGrid Grid, List<Page> Pages) LayoutFor(string? deviceId) =>
        deviceId is not null && DeviceLayouts.TryGetValue(deviceId, out var own) ? (own.Grid, own.Pages) : (Grid, Pages);

    /// <summary>The upright layout a device shows, or null when it has none (then the tablet stays sideways).</summary>
    public (PageGrid Grid, List<Page> Pages)? PortraitFor(string? deviceId)
    {
        if (deviceId is not null && DeviceLayouts.TryGetValue(deviceId, out var own))
            return own.PortraitPages is { Count: > 0 } op ? (own.PortraitGrid ?? new PageGrid { Cols = 5, Rows = 8 }, op) : null;
        return PortraitPages is { Count: > 0 } p ? (PortraitGrid ?? new PageGrid { Cols = 5, Rows = 8 }, p) : null;
    }

    /// <summary>Every page of every layout, sideways and upright (which services are needed, which icons to send).</summary>
    public IEnumerable<Page> AllPages() => Pages.Concat(PortraitPages ?? [])
        .Concat(DeviceLayouts.Values.SelectMany(d => d.Pages.Concat(d.PortraitPages ?? [])));
    /// <summary>The tablet's look: theme, background, wallpaper, font, header and touch settings.</summary>
    public LookConfig Look { get; set; } = new();

    public string DisplayName => string.IsNullOrWhiteSpace(Name) ? Environment.MachineName : Name.Trim();
}

public sealed class LookConfig
{
    /// <summary>The look: "classic", "aurora" (navy and blue light), "nature" (forest and sunlight) "fire" (embers), "onyx" (OLED black), "summer", "winter", "love", "purple" or "ocean".</summary>
    public string Style { get; set; } = "classic";
    /// <summary>Widget cards: "rounded", "glass" (see-through) or "flat" (square, touching, split by lines).</summary>
    public string Cards { get; set; } = "rounded";
    /// <summary>Where the tablet's page menu is: top, left, right, bottom, or hidden (swipe only).</summary>
    public string Menu { get; set; } = "left";
    /// <summary>dark | light | auto</summary>
    public string Theme { get; set; } = "dark";
    /// <summary>For auto: "time" (LightFrom/DarkFrom) or "sun" (sunrise/sunset of the weather place).</summary>
    public string Auto { get; set; } = "time";
    public string LightFrom { get; set; } = "07:00";
    public string DarkFrom { get; set; } = "19:00";
    /// <summary>Background colour of the tablet; "" = the theme's.</summary>
    public string Background { get; set; } = "";
    public bool Wallpaper { get; set; }
    /// <summary>Darkening over the wallpaper, 0–90 %.</summary>
    public int Dim { get; set; } = 35;
    /// <summary>Blur of the wallpaper, 0–20.</summary>
    public int Blur { get; set; } = 4;
    /// <summary>The accent colour comes from the wallpaper.</summary>
    public bool WallpaperAccent { get; set; }
    /// <summary>How solid the cards are, 30–100 % (below 100 the wallpaper shows through).</summary>
    public int CardOpacity { get; set; } = 88;
    /// <summary>A Google Fonts family ("" = the tablet's own font).</summary>
    public string Font { get; set; } = "";
    public bool Haptics { get; set; } = true;
    public bool Swipe { get; set; } = true;
    /// <summary>Pages turn by themselves every this many seconds (0 = off; never under 15).</summary>
    public int Cycle { get; set; }
    /// <summary>Space between widgets: "s", "" (normal), "l".</summary>
    public string Gap { get; set; } = "";
    /// <summary>Page tabs: "both" (icon and name) or "icon".</summary>
    public string Tabs { get; set; } = "both";
    public bool ShowName { get; set; } = true;
    public bool ShowLatency { get; set; } = true;
    public bool ShowBattery { get; set; } = true;
    public bool ShowVersion { get; set; } = true;
    /// <summary>Dim the tablet's screen at night.</summary>
    public bool NightDim { get; set; }
    public int NightLevel { get; set; } = 20;
    public string NightFrom { get; set; } = "23:00";
    public string NightTo { get; set; } = "07:00";
    // Screen care (the tablet is on day and night)
    /// <summary>Move the whole panel by a pixel or two every few minutes, so nothing stays in one place.</summary>
    public bool Shift { get; set; } = true;
    public int ShiftMinutes { get; set; } = 3;
    /// <summary>Brightness by itself: "off", "time" (bright by day, lower in the evening) or "sensor" (the light sensor).</summary>
    public string AutoBright { get; set; } = "off";
    /// <summary>A 30-second colour cycle once a night, at RefreshAt.</summary>
    public bool Refresh { get; set; }
    public string RefreshAt { get; set; } = "03:00";
    /// <summary>The light theme turns dark during the night hours (NightFrom–NightTo).</summary>
    public bool NightDark { get; set; }
    // At the desk or away (the PC's keyboard, mouse and lock)
    public bool DeskOn { get; set; } = true;
    /// <summary>Minutes away before the tablet dims, and before it shows the night clock.</summary>
    public int DeskDim { get; set; } = 2;
    public int DeskClock { get; set; } = 5;
    /// <summary>The dimmed brightness, 5–80 %.</summary>
    public int DeskLevel { get; set; } = 15;
    /// <summary>A full-screen app (film, game) in front does not count as away.</summary>
    public bool DeskFullscreen { get; set; } = true;
    /// <summary>The "Sen yokken" card when the user is back.</summary>
    public bool DeskWelcome { get; set; } = true;
    /// <summary>The night clock's look: "" (dim grey digits) or "bold" (big overlapping coloured digits).</summary>
    public string DeskFace { get; set; } = "";
    /// <summary>The bold night clock's colours: "red", "blue", "mix", "green", "purple", "pink", "yellow" or "grey".</summary>
    public string DeskColor { get; set; } = "red";
    /// <summary>The night clock's digit size, 40–100 % of the biggest that fits.</summary>
    public int DeskSize { get; set; } = 100;
}

public sealed class DeviceLayout
{
    public PageGrid Grid { get; set; } = new();
    public List<Page> Pages { get; set; } = [];
    public PageGrid? PortraitGrid { get; set; }
    public List<Page>? PortraitPages { get; set; }
}

public sealed class TodoItem
{
    public string Id { get; set; } = "";
    public string Text { get; set; } = "";
    public bool Done { get; set; }
    /// <summary>When it was ticked off (ms), for sorting finished items to the bottom.</summary>
    public long DoneAt { get; set; }
}

public sealed class PairedDevice
{
    public string Id { get; set; } = "";
    public string Name { get; set; } = "";
    /// <summary>SHA-256 of the device's token (hex). The token itself is never stored.</summary>
    public string TokenHash { get; set; } = "";
    public DateTimeOffset PairedAt { get; set; }
    public DateTimeOffset? LastSeen { get; set; }
    /// <summary>What the tablet says about itself on connecting and every few minutes.</summary>
    public string? Model { get; set; }
    public string? Android { get; set; }
    public string? AppVersion { get; set; }
    public int? Battery { get; set; }
    public bool Charging { get; set; }
    /// <summary>Wi-Fi signal in dBm (null on a cable or unknown).</summary>
    public int? Wifi { get; set; }
}

public sealed class Shortcut
{
    public string Id { get; set; } = "";
    public string Label { get; set; } = "";
    /// <summary>app | url | keys | text</summary>
    public string Kind { get; set; } = "app";
    /// <summary>app: program or .lnk path; url: address; keys: "ctrl+shift+m, enter"; text: the text to type.</summary>
    public string Target { get; set; } = "";
    public string Args { get; set; } = "";
    public string Color { get; set; } = "#1E2633";
    /// <summary>Material icon name chosen by the user; "" = automatic (the program's own icon, or one for its kind).</summary>
    public string Icon { get; set; } = "";
}

public sealed class WeatherConfig
{
    public string City { get; set; } = "";
    public double? Lat { get; set; }
    public double? Lon { get; set; }
    /// <summary>The city text Lat/Lon were looked up for; another text means a new lookup.</summary>
    public string? ResolvedFor { get; set; }
    public string? DisplayName { get; set; }
}

public sealed class WorkModeConfig
{
    public bool Enabled { get; set; }
    /// <summary>Turned on at least once: from then on the tablet's top bar has its switch.</summary>
    public bool Used { get; set; }
    /// <summary>The switch in the tablet's top bar.</summary>
    public bool Bar { get; set; } = true;
    /// <summary>Shortcuts for browsers (the browser pack): off unless turned on.</summary>
    public bool Browsers { get; set; }
    /// <summary>Packs whose usual state is flipped (a pack on by default turned off, or the browser pack turned on).</summary>
    public List<string> Toggled { get; set; } = [];
    /// <summary>Programs whose panel the user asked never to see again.</summary>
    public List<string> Never { get; set; } = [];
    /// <summary>The user's packs: changed built-in ones (same id) and new ones.</summary>
    public List<WorkPack> Packs { get; set; } = [];
}

public sealed class UsageConfig
{
    public bool Enabled { get; set; }
    /// <summary>A program's category chosen by hand (program name, e.g. "chrome", to "İş", "Oyun", "Sosyal", "Eğlence" or "Diğer").</summary>
    public Dictionary<string, string> Categories { get; set; } = new();
    /// <summary>Programs never recorded.</summary>
    public List<string> Exclude { get; set; } = [];
    public List<UsageGoal> Goals { get; set; } = [];
    /// <summary>The weekly summary's day (0 Sunday … 6 Saturday; -1 off) and hour.</summary>
    public int SummaryDay { get; set; }
    public int SummaryHour { get; set; } = 20;
}

/// <summary>A daily limit for a category or one program.</summary>
public sealed class UsageGoal
{
    public string Target { get; set; } = "";
    public int Minutes { get; set; }
}

public sealed class NotifyConfig
{
    public bool Enabled { get; set; }
    /// <summary>The 4-second banner on the tablet when the list is not on screen.</summary>
    public bool Toast { get; set; } = true;
    /// <summary>"HH:mm"; empty when there are no quiet hours.</summary>
    public string QuietFrom { get; set; } = "";
    public string QuietTo { get; set; } = "";
    /// <summary>Programs whose notifications go to the tablet (empty at first).</summary>
    public List<NotifyApp> Apps { get; set; } = [];
}

public sealed class NotifyApp
{
    public string Name { get; set; } = "";
    /// <summary>"full" title and text, "title" title only, "app" the program's name only.</summary>
    public string Privacy { get; set; } = "full";
}

public sealed class MarketConfig
{
    /// <summary>One holding per line: "3 gram altın", "500 USD", "0,01 BTC". Only its total goes to the tablet.</summary>
    public string Portfolio { get; set; } = "";
    /// <summary>One rule per line: "USD > 36", "BTC < 2.500.000".</summary>
    public string Alarms { get; set; } = "";
}

public sealed class ObsConfig
{
    public bool Enabled { get; set; }
    public string Host { get; set; } = "127.0.0.1";
    public int Port { get; set; } = 4455;
    public string Password { get; set; } = "";
}

public sealed class DiscordConfig
{
    public bool Enabled { get; set; }
    public string ClientId { get; set; } = "";
    public string ClientSecret { get; set; } = "";
    public string AccessToken { get; set; } = "";
    public string RefreshToken { get; set; } = "";
    /// <summary>Unix seconds.</summary>
    public long ExpiresAt { get; set; }
}

/// <summary>config.json in %APPDATA%\ReviveDeck. All changes go through <see cref="Update"/>.</summary>
public sealed class SettingsStore
{
    private readonly object _gate = new();
    private DeckSettings _config;

    /// <summary>Raised after a change that tablets can see (name, accent, shortcuts).</summary>
    public event Action? Changed;

    public SettingsStore()
    {
        _config = Load();
        var dirty = false;
        if (string.IsNullOrEmpty(_config.AgentId)) { _config.AgentId = Guid.NewGuid().ToString("N"); dirty = true; }
        if (_config.Shortcuts.Count == 0) { _config.Shortcuts = DefaultShortcuts(); dirty = true; }
        if (_config.Pages.Count == 0) { _config.Pages = Layouts.Defaults(); dirty = true; }
        // v0.6: icons for the default shortcuts and pages of earlier versions
        foreach (var s in _config.Shortcuts.Where(x => x.Icon == "" && x.Kind == "keys"))
        {
            var icon = s.Target.Trim().ToLowerInvariant() switch { "win+d" => "desktop_windows", "win+shift+s" => "screenshot_monitor", _ => "" };
            if (icon != "") { s.Icon = icon; dirty = true; }
        }
        foreach (var p in _config.Pages.Where(x => x.Icon == ""))
        {
            var icon = p.Name switch { "Ana" => "home", "Bilgi" => "info", "Oyun" => "sports_esports", _ => "" };
            if (icon != "") { p.Icon = icon; dirty = true; }
        }
        // widgets whose type was removed (e.g. "chart", "screen" in 0.9.46) leave every layout
        foreach (var p in _config.AllPages())
            if (p.Widgets.RemoveAll(w => !Layouts.Types.ContainsKey(w.Type)) > 0) dirty = true;
        if (dirty) Save(_config);
    }

    public DeckSettings Current { get { lock (_gate) return _config; } }

    /// <summary>Changes a copy and saves it; readers never see a half-changed config.</summary>
    public void Update(Action<DeckSettings> change, bool notifyTablets = true)
    {
        lock (_gate)
        {
            var copy = Clone(_config);
            change(copy);
            Save(copy);
            _config = copy;
        }
        if (notifyTablets) Changed?.Invoke();
    }

    public PairedDevice? FindDeviceByToken(string token)
    {
        var hash = HashToken(token);
        foreach (var d in Current.Devices)
            if (CryptographicOperations.FixedTimeEquals(Encoding.ASCII.GetBytes(d.TokenHash), Encoding.ASCII.GetBytes(hash)))
                return d;
        return null;
    }

    public static string HashToken(string token) => Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(token)));

    private static DeckSettings Load()
    {
        try
        {
            if (File.Exists(DeckPaths.Config))
                return JsonSerializer.Deserialize<DeckSettings>(File.ReadAllText(DeckPaths.Config), Json.Pretty) ?? new DeckSettings();
        }
        catch (Exception ex)
        {
            Log.Error("config unreadable, keeping a copy and starting fresh", ex);
            try { File.Copy(DeckPaths.Config, DeckPaths.Config + ".broken", overwrite: true); } catch { }
        }
        return new DeckSettings();
    }

    private static void Save(DeckSettings config)
    {
        var tmp = DeckPaths.Config + ".tmp";
        File.WriteAllText(tmp, JsonSerializer.Serialize(config, Json.Pretty));
        File.Move(tmp, DeckPaths.Config, overwrite: true);
    }

    private static DeckSettings Clone(DeckSettings c) =>
        JsonSerializer.Deserialize<DeckSettings>(JsonSerializer.Serialize(c, Json.Pretty), Json.Pretty)!;

    private static List<Shortcut> DefaultShortcuts() =>
    [
        new() { Id = NewId(), Label = "Görev Yöneticisi", Kind = "app", Target = "taskmgr.exe", Color = "#1E2633" },
        new() { Id = NewId(), Label = "Masaüstü", Kind = "keys", Target = "win+d", Color = "#1E2633", Icon = "desktop_windows" },
        new() { Id = NewId(), Label = "Ekran görüntüsü", Kind = "keys", Target = "win+shift+s", Color = "#1E2633", Icon = "screenshot_monitor" },
        new() { Id = NewId(), Label = "Hesap makinesi", Kind = "app", Target = "calc.exe", Color = "#1E2633" },
    ];

    public static string NewId() => Guid.NewGuid().ToString("N")[..10];
}
