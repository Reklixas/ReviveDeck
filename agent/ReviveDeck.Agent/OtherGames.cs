using System.Diagnostics;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.Drawing.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using Microsoft.Win32;

namespace ReviveDeck;

/// <summary>One installed game from a store other than Steam.</summary>
public sealed record StoreGame(string Id, string Name, string Store, string Launch, string? Args, string? Exe);

/// <summary>
/// Games installed outside Steam, read from each store's own files and registry entries (no sign-in):
/// Epic Games, GOG, Ubisoft Connect, EA app, Battle.net and Riot; and games installed on their own (Call of Duty from a
/// stand-alone installer, say) that Windows' Game Bar has recognised as games. Each is started the way its store starts it.
/// Covers: the same game's Steam cover when the Steam store knows the name, else a card drawn from the game's icon.
/// </summary>
public sealed partial class StoreGames
{
    private CancellationTokenSource? _cts;
    private string _signature = "";

    public List<StoreGame> Games { get; private set; } = [];
    public event Action? Changed;

    private static string CoverDir => Directory.CreateDirectory(Path.Combine(DeckPaths.Data, "covers")).FullName;

    public void Start()
    {
        _cts = new CancellationTokenSource();
        _ = Task.Run(async () =>
        {
            while (!_cts.IsCancellationRequested)
            {
                try { Scan(); } catch (Exception ex) { Log.Warn($"games scan: {ex.Message}"); }
                try { await Task.Delay(TimeSpan.FromMinutes(5), _cts.Token); } catch (OperationCanceledException) { return; }
            }
        });
    }

    public void Stop() => _cts?.Cancel();

    public void Scan()
    {
        var games = new List<StoreGame>();
        void Try(string store, Action<List<StoreGame>> read)
        {
            try { read(games); } catch (Exception ex) { Log.Warn($"{store} games: {ex.Message}"); }
        }
        Try("epic", ReadEpic);
        Try("gog", ReadGog);
        Try("ubisoft", ReadUbisoft);
        Try("uninstall", ReadUninstallEntries);
        Try("game bar", ReadGameBar);

        games = games.GroupBy(g => Normalize(g.Name)).Select(g => g.First())
            .OrderBy(g => g.Name, StringComparer.CurrentCultureIgnoreCase).ToList();
        var signature = string.Join("|", games.Select(g => g.Id));
        if (signature == _signature) return;
        _signature = signature;
        Games = games;
        Changed?.Invoke();
    }

    public string? Launch(string id)
    {
        var g = Games.FirstOrDefault(x => x.Id == id);
        if (g is null) return "not-found";
        try
        {
            var psi = new ProcessStartInfo(g.Launch) { UseShellExecute = true };
            if (!string.IsNullOrEmpty(g.Args)) psi.Arguments = g.Args;
            if (File.Exists(g.Launch)) psi.WorkingDirectory = Path.GetDirectoryName(g.Launch)!;
            Process.Start(psi)?.Dispose();
            return null;
        }
        catch (Exception ex) { return ex.Message; }
    }

    // ------------------------------------------------------------------ stores

    private static void ReadEpic(List<StoreGame> games)
    {
        var dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.CommonApplicationData), "Epic", "EpicGamesLauncher", "Data", "Manifests");
        if (!Directory.Exists(dir)) return;
        foreach (var file in Directory.EnumerateFiles(dir, "*.item"))
        {
            using var doc = JsonDocument.Parse(File.ReadAllText(file));
            var r = doc.RootElement;
            string S(string name) => r.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString() ?? "" : "";
            var cats = r.TryGetProperty("AppCategories", out var c) && c.ValueKind == JsonValueKind.Array
                ? c.EnumerateArray().Select(x => x.GetString() ?? "").ToList() : [];
            if (!cats.Contains("games") || cats.Contains("plugins") || cats.Contains("engines")) continue;
            if (r.TryGetProperty("bIsIncompleteInstall", out var inc) && inc.ValueKind == JsonValueKind.True) continue;
            var app = S("AppName");
            var name = S("DisplayName");
            if (app == "" || name == "") continue;
            if (S("MainGameAppName") is { Length: > 0 } main && main != app) continue; // DLC
            var install = S("InstallLocation");
            if (install != "" && !Directory.Exists(install)) continue;
            var ns = S("CatalogNamespace");
            var item = S("CatalogItemId");
            var key = ns != "" && item != "" ? $"{ns}%3A{item}%3A{app}" : app;
            var exe = install != "" && S("LaunchExecutable") is { Length: > 0 } le ? Path.Combine(install, le) : null;
            games.Add(new StoreGame("epic:" + app, name, "Epic", $"com.epicgames.launcher://apps/{key}?action=launch&silent=true", null, exe));
        }
    }

    private static void ReadGog(List<StoreGame> games)
    {
        using var root = Registry.LocalMachine.OpenSubKey(@"SOFTWARE\WOW6432Node\GOG.com\Games");
        if (root is null) return;
        foreach (var id in root.GetSubKeyNames())
        {
            using var k = root.OpenSubKey(id);
            var name = k?.GetValue("gameName") as string;
            var exe = k?.GetValue("exe") as string;
            if (string.IsNullOrWhiteSpace(name) || string.IsNullOrWhiteSpace(exe) || !File.Exists(exe)) continue;
            if (k!.GetValue("dependsOn") is string dep && dep.Trim() != "") continue; // DLC
            var args = k.GetValue("launchParam") as string;
            games.Add(new StoreGame("gog:" + id, name.Trim(), "GOG", exe, string.IsNullOrWhiteSpace(args) ? null : args, exe));
        }
    }

    private static void ReadUbisoft(List<StoreGame> games)
    {
        using var root = Registry.LocalMachine.OpenSubKey(@"SOFTWARE\WOW6432Node\Ubisoft\Launcher\Installs");
        if (root is null) return;
        foreach (var id in root.GetSubKeyNames())
        {
            using var k = root.OpenSubKey(id);
            var dir = (k?.GetValue("InstallDir") as string)?.Replace('/', '\\').TrimEnd('\\');
            if (string.IsNullOrWhiteSpace(dir) || !Directory.Exists(dir)) continue;
            // the uninstall entry has the real name; the folder name is a fair fallback
            var name = UninstallValue($"Uplay Install {id}", "DisplayName") ?? Path.GetFileName(dir);
            var exe = UninstallValue($"Uplay Install {id}", "DisplayIcon")?.Trim('"').Split(',')[0];
            games.Add(new StoreGame("ubi:" + id, name, "Ubisoft", $"uplay://launch/{id}/0", null, exe));
        }
    }

    /// <summary>EA app, Battle.net and Riot games, found by their publisher in Windows' list of installed programs.</summary>
    private static void ReadUninstallEntries(List<StoreGame> games)
    {
        foreach (var (hive, path) in UninstallRoots)
        {
            using var root = hive.OpenSubKey(path);
            if (root is null) continue;
            foreach (var sub in root.GetSubKeyNames())
            {
                using var k = root.OpenSubKey(sub);
                if (k is null) continue;
                var name = (k.GetValue("DisplayName") as string)?.Trim();
                var publisher = (k.GetValue("Publisher") as string ?? "").Trim();
                if (string.IsNullOrEmpty(name) || k.GetValue("SystemComponent") is int sc && sc == 1) continue;
                var uninstall = k.GetValue("UninstallString") as string ?? "";
                var icon = (k.GetValue("DisplayIcon") as string)?.Trim().Trim('"').Split(',')[0].Trim('"');
                var location = (k.GetValue("InstallLocation") as string)?.Trim().Trim('"');

                if (publisher.StartsWith("Riot Games", StringComparison.OrdinalIgnoreCase))
                {
                    // "…\RiotClientServices.exe" --uninstall-product=valorant --uninstall-patchline=live
                    var m = RiotRegex().Match(uninstall);
                    var exeEnd = uninstall.IndexOf(".exe", StringComparison.OrdinalIgnoreCase);
                    if (!m.Success || exeEnd < 0) continue;
                    var client = uninstall[..exeEnd].Trim().Trim('"') + ".exe";
                    if (!File.Exists(client)) continue;
                    games.Add(new StoreGame("riot:" + m.Groups[1].Value, name, "Riot", client,
                        $"--launch-product={m.Groups[1].Value} --launch-patchline={m.Groups[2].Value}", ExeOrNull(icon) ?? client));
                }
                else if (publisher.StartsWith("Electronic Arts", StringComparison.OrdinalIgnoreCase)
                         || publisher.StartsWith("Blizzard Entertainment", StringComparison.OrdinalIgnoreCase))
                {
                    if (IsLauncher(name)) continue;
                    var exe = ExeOrNull(icon);
                    if (exe is null || Path.GetFileName(exe).Contains("unins", StringComparison.OrdinalIgnoreCase)) continue;
                    if (location is { Length: > 0 } && !Directory.Exists(location)) continue;
                    var store = publisher.StartsWith("Blizzard", StringComparison.OrdinalIgnoreCase) ? "Battle.net" : "EA";
                    games.Add(new StoreGame((store == "EA" ? "ea:" : "bnet:") + Slug(name), name, store, exe, null, exe));
                }
                else if (GamePublisherRegex().IsMatch(publisher))
                {
                    // a game with its own launcher and installer (Misa Online by "Misa Games"): Windows' Game Bar never
                    // saw it, but its publisher's name says what it is. Started with the program its entry points to.
                    if (IsLauncher(name)) continue;
                    var exe = ExeOrNull(icon);
                    if (exe is null || Path.GetFileName(exe).Contains("unins", StringComparison.OrdinalIgnoreCase)
                        || exe.Contains(@"\steamapps", StringComparison.OrdinalIgnoreCase)) continue;
                    if (location is { Length: > 0 } && !Directory.Exists(location)) continue;
                    games.Add(new StoreGame("pc:" + Slug(name), name, "PC", exe, null, exe));
                }
            }
        }
    }

    /// <summary>
    /// Games no store knows about: Windows' Game Bar keeps every program it recognised as a game (or the user marked
    /// as one) under HKCU\System\GameConfigStore\Children, with the path of its .exe. Steam's own folders are left to
    /// the Steam list, and a game whose folder a store already listed is not added twice.
    /// </summary>
    private static void ReadGameBar(List<StoreGame> games)
    {
        using var root = Registry.CurrentUser.OpenSubKey(@"System\GameConfigStore\Children");
        if (root is null) return;
        var known = games.Select(g => g.Exe ?? g.Launch).Where(p => !string.IsNullOrEmpty(p))
            .Select(p => Path.GetDirectoryName(p!) ?? "").Where(d => d.Length > 3).ToList();
        var windows = Environment.GetFolderPath(Environment.SpecialFolder.Windows);
        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        foreach (var sub in root.GetSubKeyNames())
        {
            using var k = root.OpenSubKey(sub);
            var exe = (k?.GetValue("MatchedExeFullPath") as string)?.Trim().Trim('"');
            if (exe is null || !exe.EndsWith(".exe", StringComparison.OrdinalIgnoreCase) || !seen.Add(exe) || !File.Exists(exe)) continue;
            if (exe.StartsWith(windows, StringComparison.OrdinalIgnoreCase)
                || exe.Contains(@"\steamapps\", StringComparison.OrdinalIgnoreCase)
                || exe.Contains(@"\WindowsApps\", StringComparison.OrdinalIgnoreCase)) continue;
            var dir = Path.GetDirectoryName(exe) ?? "";
            if (known.Any(d => dir.StartsWith(d, StringComparison.OrdinalIgnoreCase) || d.StartsWith(dir, StringComparison.OrdinalIgnoreCase))) continue;
            string name;
            try
            {
                var info = FileVersionInfo.GetVersionInfo(exe);
                name = new[] { info.ProductName, info.FileDescription }.Select(n => n?.Trim())
                           .FirstOrDefault(n => !string.IsNullOrEmpty(n) && n.Length > 2) ?? Path.GetFileNameWithoutExtension(exe);
            }
            catch { name = Path.GetFileNameWithoutExtension(exe); }
            if (IsLauncher(name) || name.Contains("setup", StringComparison.OrdinalIgnoreCase)
                || Path.GetFileName(exe).Contains("unins", StringComparison.OrdinalIgnoreCase)) continue;
            known.Add(dir);
            games.Add(new StoreGame("pc:" + Slug(name), name, "PC", exe, null, exe));
        }
    }

    private static readonly (RegistryKey Hive, string Path)[] UninstallRoots =
    [
        (Registry.LocalMachine, @"SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall"),
        (Registry.LocalMachine, @"SOFTWARE\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall"),
        (Registry.CurrentUser, @"SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall"),
    ];

    private static string? UninstallValue(string key, string value)
    {
        foreach (var (hive, path) in UninstallRoots)
        {
            using var k = hive.OpenSubKey(path + "\\" + key);
            if (k?.GetValue(value) is string s && s.Trim() != "") return s.Trim();
        }
        return null;
    }

    private static bool IsLauncher(string name)
    {
        var n = name.ToLowerInvariant();
        return n is "ea app" or "origin" or "ea" or "battle.net" || n.Contains("launcher") || n.Contains("redistributable")
            || n.Contains("anti-cheat") || n.Contains("anticheat") || n.Contains("touchup") || n.Contains("background service");
    }

    private static string? ExeOrNull(string? path) =>
        path is { Length: > 0 } && path.EndsWith(".exe", StringComparison.OrdinalIgnoreCase) && File.Exists(path) ? path : null;

    private static string Slug(string s) => new(s.ToLowerInvariant().Where(char.IsLetterOrDigit).Take(40).ToArray());

    private static string Normalize(string s) => Slug(s.Replace("™", "").Replace("®", ""));

    /// <summary>"Misa Games", "Rockstar Games", "Wargaming", "XYZ Game Studio": publishers of games only.</summary>
    [GeneratedRegex(@"\bgam(es|ing)\b|\bgame studios?\b|wargaming", RegexOptions.IgnoreCase)]
    private static partial Regex GamePublisherRegex();

    [GeneratedRegex(@"--uninstall-product=([\w.-]+)\s+--uninstall-patchline=([\w.-]+)", RegexOptions.IgnoreCase)]
    private static partial Regex RiotRegex();

    // ------------------------------------------------------------------ covers

    /// <summary>
    /// A 200×300 JPEG like the Steam covers: the same game's Steam cover if the Steam store finds it by name,
    /// otherwise a card with the game's own icon and name. Cached on disk.
    /// </summary>
    public async Task<string?> CoverAsync(string id, CancellationToken ct)
    {
        var g = Games.FirstOrDefault(x => x.Id == id);
        if (g is null) return null;
        var file = Path.Combine(CoverDir, "x2-" + Slug(id) + ".jpg"); // x2: the icon card of 0.9.46
        if (File.Exists(file)) return Convert.ToBase64String(await File.ReadAllBytesAsync(file, ct));

        byte[]? bytes = null;
        var steamId = await FindOnSteamAsync(g.Name, ct);
        if (steamId is not null)
        {
            foreach (var url in new[]
            {
                $"https://shared.cloudflare.steamstatic.com/store_item_assets/steam/apps/{steamId}/library_600x900.jpg",
                $"https://cdn.cloudflare.steamstatic.com/steam/apps/{steamId}/library_600x900.jpg",
            })
            {
                try
                {
                    using var res = await Web.Http.GetAsync(url, ct);
                    if (!res.IsSuccessStatusCode) continue;
                    bytes = Jpeg(await res.Content.ReadAsByteArrayAsync(ct), null, null);
                    if (bytes is not null) break;
                }
                catch (OperationCanceledException) { throw; }
                catch { }
            }
        }
        bytes ??= Jpeg(null, g.Exe is null ? null : Icons.ForFile(g.Exe, 256), g.Name);
        if (bytes is null) return null;
        await File.WriteAllBytesAsync(file, bytes, ct);
        return Convert.ToBase64String(bytes);
    }

    /// <summary>The Steam app id of a game with exactly this name (ignoring ™, ® and punctuation), or null.</summary>
    private static async Task<string?> FindOnSteamAsync(string name, CancellationToken ct)
    {
        try
        {
            var url = "https://store.steampowered.com/api/storesearch/?l=english&cc=us&term=" + Uri.EscapeDataString(name);
            using var doc = JsonDocument.Parse(await Web.Http.GetStringAsync(url, ct));
            if (!doc.RootElement.TryGetProperty("items", out var items)) return null;
            var want = Normalize(name);
            foreach (var it in items.EnumerateArray())
            {
                var n = it.TryGetProperty("name", out var nEl) ? nEl.GetString() ?? "" : "";
                if (Normalize(n) == want && it.TryGetProperty("id", out var idEl)) return idEl.GetRawText().Trim('"');
            }
        }
        catch (OperationCanceledException) { throw; }
        catch { }
        return null;
    }

    /// <summary>
    /// The visible part of an icon: its transparent margin cut away, and a thin frame too (the shell draws a 1 px box
    /// around a small icon it was asked to make large), so the picture itself fills the card.
    /// </summary>
    private static Bitmap Content(Image src)
    {
        using var bmp = new Bitmap(src);
        src.Dispose();
        Rectangle Box(Rectangle area)
        {
            int l = int.MaxValue, t = int.MaxValue, r = -1, b = -1;
            for (var y = area.Top; y < area.Bottom; y++)
                for (var x = area.Left; x < area.Right; x++)
                    if (bmp.GetPixel(x, y).A > 40) { l = Math.Min(l, x); t = Math.Min(t, y); r = Math.Max(r, x); b = Math.Max(b, y); }
            return r < 0 ? Rectangle.Empty : Rectangle.FromLTRB(l, t, r + 1, b + 1);
        }
        var box = Box(new Rectangle(0, 0, bmp.Width, bmp.Height));
        if (box.IsEmpty) return new Bitmap(bmp);
        // a frame: a ring of lines with nothing just inside it; the real picture is much smaller than the ring
        var inside = Rectangle.Inflate(box, -3, -3);
        if (inside.Width > 4 && inside.Height > 4)
        {
            var inner = Box(inside);
            if (!inner.IsEmpty && inner.Width * inner.Height < box.Width * box.Height * 0.6
                && inner.Left - box.Left > 3 && box.Right - inner.Right > 3 && inner.Top - box.Top > 3 && box.Bottom - inner.Bottom > 3)
                box = inner;
        }
        var side = Math.Max(box.Width, box.Height);
        var square = new Bitmap(side, side);
        using (var g = Graphics.FromImage(square))
            g.DrawImage(bmp, new Rectangle((side - box.Width) / 2, (side - box.Height) / 2, box.Width, box.Height), box, GraphicsUnit.Pixel);
        return square;
    }

    private static byte[]? Jpeg(byte[]? picture, string? iconPng, string? name)
    {
        try
        {
            using var dst = new Bitmap(200, 300);
            using (var g = Graphics.FromImage(dst))
            {
                g.InterpolationMode = InterpolationMode.HighQualityBicubic;
                g.SmoothingMode = SmoothingMode.AntiAlias;
                g.TextRenderingHint = TextRenderingHint.AntiAliasGridFit;
                if (picture is not null)
                {
                    using var src = Image.FromStream(new MemoryStream(picture));
                    g.DrawImage(src, 0, 0, 200, 300);
                }
                else
                {
                    // the game's icon card: the icon, its transparent margin and any frame the shell drew around a
                    // small icon cut off, large in the middle; behind it the same icon stretched over the card and
                    // softly blurred (drawn tiny, then scaled up), darkened so the name stays readable
                    using var icon = iconPng is null ? null : Content(Image.FromStream(new MemoryStream(Convert.FromBase64String(iconPng))));
                    if (icon is not null)
                    {
                        using (var tiny = new Bitmap(10, 15))
                        {
                            using (var tg = Graphics.FromImage(tiny))
                            {
                                tg.Clear(Color.FromArgb(0x1A, 0x1F, 0x2A));
                                tg.InterpolationMode = InterpolationMode.HighQualityBilinear;
                                tg.DrawImage(icon, -3, 0, 16, 15);
                            }
                            g.InterpolationMode = InterpolationMode.HighQualityBicubic;
                            g.PixelOffsetMode = PixelOffsetMode.Half;
                            g.DrawImage(tiny, 0, 0, 200, 300);
                        }
                        using var shade = new LinearGradientBrush(new Rectangle(0, 0, 200, 300), Color.FromArgb(70, 0, 0, 0), Color.FromArgb(170, 0, 0, 0), 90f);
                        g.FillRectangle(shade, 0, 0, 200, 300);
                        g.DrawImage(icon, 30, 50, 140, 140);
                    }
                    else
                    {
                        using var bg = new LinearGradientBrush(new Rectangle(0, 0, 200, 300), Color.FromArgb(0x2A, 0x33, 0x45), Color.FromArgb(0x12, 0x16, 0x1E), 90f);
                        g.FillRectangle(bg, 0, 0, 200, 300);
                    }
                    if (name is not null)
                    {
                        using var font = new Font("Segoe UI Semibold", 16f, FontStyle.Bold, GraphicsUnit.Pixel);
                        using var brush = new SolidBrush(Color.FromArgb(0xF4, 0xF6, 0xF8));
                        using var fmt = new StringFormat { Alignment = StringAlignment.Center, LineAlignment = StringAlignment.Near, Trimming = StringTrimming.EllipsisWord };
                        g.DrawString(name, font, brush, new RectangleF(12, 212, 176, 80), fmt);
                    }
                }
            }
            using var ms = new MemoryStream();
            var jpeg = ImageCodecInfo.GetImageEncoders().First(e => e.FormatID == ImageFormat.Jpeg.Guid);
            using var prms = new EncoderParameters(1);
            prms.Param[0] = new EncoderParameter(System.Drawing.Imaging.Encoder.Quality, 80L);
            dst.Save(ms, jpeg, prms);
            return ms.ToArray();
        }
        catch (Exception ex) { Log.Warn($"game cover: {ex.Message}"); return null; }
    }
}
