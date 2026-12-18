namespace ReviveDeck;

/// <summary>The tablet's screens: every page is a grid of Cols × Rows cells, and each widget covers a rectangle of cells.</summary>
public sealed class PageGrid
{
    public int Cols { get; set; } = 8;
    public int Rows { get; set; } = 5;
}

public sealed class Page
{
    public string Id { get; set; } = "";
    public string Name { get; set; } = "";
    /// <summary>Material icon name shown on the page's tab ("" = none).</summary>
    public string Icon { get; set; } = "";
    public List<Widget> Widgets { get; set; } = [];
}

public sealed class Widget
{
    public string Id { get; set; } = "";
    /// <summary>One of <see cref="Layouts.Types"/>.</summary>
    public string Type { get; set; } = "";
    public int X { get; set; }
    public int Y { get; set; }
    public int W { get; set; } = 1;
    public int H { get; set; } = 1;
    /// <summary>Per-type settings, e.g. "shortcut" → the shortcut's id.</summary>
    public Dictionary<string, string> Opt { get; set; } = new();
}

public static class Layouts
{
    /// <summary>Widget types the tablet knows, with the smallest size that still makes sense (w, h).</summary>
    public static readonly Dictionary<string, (int W, int H)> Types = new()
    {
        ["clock"] = (2, 1),
        ["system"] = (2, 1),
        ["media"] = (2, 2),
        ["shortcuts"] = (1, 1),
        ["shortcut"] = (1, 1),
        ["games"] = (2, 2),
        ["weather"] = (1, 1),
        ["calendar"] = (3, 3),
        ["quota"] = (2, 1),
        ["codex"] = (2, 1),
        ["copilot"] = (2, 1),
        ["obs"] = (2, 2),
        ["discord"] = (2, 2),
        ["touchpad"] = (2, 2),
        ["keyboard"] = (4, 2),
        ["mixer"] = (1, 2),
        ["mic"] = (1, 1),
        ["power"] = (2, 1),
        ["procs"] = (2, 2),
        ["disks"] = (2, 1),
        ["chart"] = (2, 1),
        ["countdown"] = (1, 1),
        ["stopwatch"] = (2, 1),
        ["pomodoro"] = (2, 2),
        ["worldclock"] = (2, 1),
        ["analog"] = (1, 1),
        ["water"] = (2, 2),
        ["screen"] = (2, 2),
        ["todo"] = (2, 2),
        ["photo"] = (1, 1),
        ["forecast"] = (4, 2),
        ["onair"] = (1, 1),
        ["obs-replay"] = (2, 1),
        ["obs-sources"] = (2, 2),
        ["obs-mixer"] = (2, 2),
        ["football"] = (2, 1),
        ["basketball"] = (2, 1),
        ["f1"] = (2, 2),
        ["quote"] = (2, 1),
        ["netq"] = (1, 1),
        ["market"] = (1, 1),
        ["usage"] = (2, 2),
        ["notify"] = (1, 1),
        ["mail"] = (1, 1),
        ["agents"] = (2, 2),
        ["vault"] = (2, 2),
    };

    /// <summary>A Material Symbols name ("home", "home-fill"): lower-case letters, digits, "_" and "-" only ("" when anything else).</summary>
    public static string IconName(string? name) =>
        name is { Length: > 0 and <= 48 } && name.All(c => c is >= 'a' and <= 'z' or >= '0' and <= '9' or '_' or '-') ? name : "";

    public static List<Page> Defaults() =>
    [
        new()
        {
            Id = SettingsStore.NewId(), Name = "Ana", Icon = "home",
            Widgets =
            [
                W("clock", 0, 0, 3, 1),
                W("system", 0, 1, 3, 2),
                W("media", 0, 3, 3, 2),
                W("shortcuts", 3, 0, 5, 5),
            ],
        },
        new()
        {
            Id = SettingsStore.NewId(), Name = "Bilgi", Icon = "info",
            Widgets =
            [
                W("clock", 0, 0, 3, 1),
                W("weather", 0, 1, 3, 2),
                W("calendar", 0, 3, 3, 2),
                W("quota", 3, 0, 5, 2),
                W("system", 3, 2, 5, 3),
            ],
        },
        new()
        {
            Id = SettingsStore.NewId(), Name = "Oyun", Icon = "sports_esports",
            Widgets =
            [
                W("discord", 0, 0, 3, 3),
                W("obs", 0, 3, 3, 2),
                W("games", 3, 0, 5, 5),
            ],
        },
    ];

    private static Widget W(string type, int x, int y, int w, int h) =>
        new() { Id = SettingsStore.NewId(), Type = type, X = x, Y = y, W = w, H = h };

    /// <summary>
    /// Makes a layout from the settings page safe to use: known types only, inside the grid, at least the minimum
    /// size where it fits, ids present. Overlaps are allowed to stay (the editor prevents them; the tablet draws in order).
    /// </summary>
    /// <summary>
    /// An upright layout made from a sideways one: the grid turned (8 × 5 becomes 5 × 8) and each page's widgets laid
    /// out again from the top. Every page stays one page: first in the old reading order at the old sizes, then
    /// biggest first, then with the widgets at their smallest sizes. Only a page that fits in none of these ways
    /// (very full pages) continues on a second page.
    /// </summary>
    public static (PageGrid Grid, List<Page> Pages) ToPortrait(PageGrid grid, List<Page> pages)
    {
        var g = new PageGrid { Cols = Math.Clamp(Math.Min(grid.Rows, grid.Cols), 3, 12), Rows = Math.Clamp(Math.Max(grid.Rows, grid.Cols), 3, 12) };
        var result = new List<Page>();
        foreach (var p in pages)
        {
            var reading = p.Widgets.OrderBy(w => w.Y).ThenBy(w => w.X).ToList();
            var placed = Pack(reading, g, small: false)
                ?? Pack(reading.OrderByDescending(w => w.W * w.H).ToList(), g, small: false)
                ?? Pack(reading, g, small: true)
                ?? Pack(reading.OrderByDescending(w => w.W * w.H).ToList(), g, small: true);
            if (placed is not null)
            {
                result.Add(new Page { Id = SettingsStore.NewId(), Name = p.Name, Icon = p.Icon, Widgets = placed });
                continue;
            }
            // too full even at the smallest sizes: what does not fit goes on a second page
            var page = new Page { Id = SettingsStore.NewId(), Name = p.Name, Icon = p.Icon };
            var used = new bool[g.Cols, g.Rows];
            foreach (var w in reading)
            {
                var (ww, hh) = Size(w, g, small: true);
                var spot = Find(used, g, ww, hh);
                if (spot is null)
                {
                    result.Add(page);
                    page = new Page { Id = SettingsStore.NewId(), Name = p.Name.Length <= 22 ? p.Name + " 2" : p.Name, Icon = p.Icon };
                    used = new bool[g.Cols, g.Rows];
                    spot = Find(used, g, ww, hh);
                    if (spot is null) continue;
                }
                page.Widgets.Add(Place(w, used, spot.Value, ww, hh));
            }
            result.Add(page);
        }
        return Clean(g, result.Take(12).ToList());
    }

    /// <summary>The widget's size on the upright grid: its own (narrowed to the grid), or its smallest.</summary>
    private static (int W, int H) Size(Widget w, PageGrid g, bool small)
    {
        var (minW, minH) = Types.TryGetValue(w.Type, out var m) ? m : (1, 1);
        int ww = small ? minW : w.W, hh = small ? minH : w.H;
        return (Math.Clamp(ww, 1, g.Cols), Math.Clamp(hh, 1, g.Rows));
    }

    /// <summary>All of a page's widgets on the upright grid, or null when they do not all fit this way.</summary>
    private static List<Widget>? Pack(List<Widget> widgets, PageGrid g, bool small)
    {
        var used = new bool[g.Cols, g.Rows];
        var list = new List<Widget>();
        foreach (var w in widgets)
        {
            var (ww, hh) = Size(w, g, small);
            if (Find(used, g, ww, hh) is not { } spot) return null;
            list.Add(Place(w, used, spot, ww, hh));
        }
        // back in reading order, so the tablet draws them top to bottom
        return list.OrderBy(w => w.Y).ThenBy(w => w.X).ToList();
    }

    private static Widget Place(Widget w, bool[,] used, (int X, int Y) at, int ww, int hh)
    {
        for (int i = at.X; i < at.X + ww; i++) for (int j = at.Y; j < at.Y + hh; j++) used[i, j] = true;
        return new Widget { Id = SettingsStore.NewId(), Type = w.Type, X = at.X, Y = at.Y, W = ww, H = hh, Opt = new Dictionary<string, string>(w.Opt) };
    }

    private static (int X, int Y)? Find(bool[,] used, PageGrid g, int w, int h)
    {
        for (int y = 0; y + h <= g.Rows; y++)
            for (int x = 0; x + w <= g.Cols; x++)
            {
                var free = true;
                for (int i = x; i < x + w && free; i++) for (int j = y; j < y + h && free; j++) if (used[i, j]) free = false;
                if (free) return (x, y);
            }
        return null;
    }

    public static (PageGrid Grid, List<Page> Pages) Clean(PageGrid? grid, List<Page>? pages)
    {
        var g = new PageGrid
        {
            Cols = Math.Clamp(grid?.Cols ?? 8, 3, 12),
            Rows = Math.Clamp(grid?.Rows ?? 5, 3, 12),
        };
        var result = new List<Page>();
        foreach (var p in (pages ?? []).Take(12))
        {
            var page = new Page
            {
                Id = string.IsNullOrWhiteSpace(p.Id) ? SettingsStore.NewId() : p.Id,
                Name = string.IsNullOrWhiteSpace(p.Name) ? $"Sayfa {result.Count + 1}" : p.Name.Trim()[..Math.Min(p.Name.Trim().Length, 24)],
                Icon = IconName(p.Icon),
            };
            foreach (var w in (p.Widgets ?? []).Take(48))
            {
                if (w is null || !Types.ContainsKey(w.Type ?? "")) continue;
                var x = Math.Clamp(w.X, 0, g.Cols - 1);
                var y = Math.Clamp(w.Y, 0, g.Rows - 1);
                page.Widgets.Add(new Widget
                {
                    Id = string.IsNullOrWhiteSpace(w.Id) ? SettingsStore.NewId() : w.Id,
                    Type = w.Type!,
                    X = x, Y = y,
                    W = Math.Clamp(w.W, 1, g.Cols - x),
                    H = Math.Clamp(w.H, 1, g.Rows - y),
                    Opt = (w.Opt ?? new Dictionary<string, string>()).Where(kv => kv.Key.Length <= 32 && (kv.Value ?? "").Length <= (kv.Key == "quotes" ? 20000 : 600))
                        .Take(32).ToDictionary(kv => kv.Key, kv => kv.Value ?? ""),
                });
            }
            result.Add(page);
        }
        if (result.Count == 0) result = Defaults();
        return (g, result);
    }
}
