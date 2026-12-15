using System.Diagnostics;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.Text.RegularExpressions;
using Microsoft.Win32;

namespace ReviveDeck;

public sealed record Game(string Id, string Name, long LastPlayed);

/// <summary>
/// Installed Steam games, read from Steam's own files (no account, no key): libraryfolders.vdf lists the libraries,
/// each appmanifest_*.acf is one installed game. Covers come from Steam's local cache, else from Steam's CDN once,
/// and are kept small (200×300) for old tablets.
/// </summary>
public sealed partial class SteamShelf
{
    private CancellationTokenSource? _cts;
    private string _signature = "";

    public string? SteamPath { get; private set; }
    public List<Game> Games { get; private set; } = [];
    public event Action? Changed;

    private static string CoverDir => Directory.CreateDirectory(Path.Combine(DeckPaths.Data, "covers")).FullName;

    public void Start()
    {
        _cts = new CancellationTokenSource();
        _ = Task.Run(async () =>
        {
            while (!_cts.IsCancellationRequested)
            {
                try { Scan(); } catch (Exception ex) { Log.Warn($"steam scan: {ex.Message}"); }
                try { await Task.Delay(TimeSpan.FromMinutes(5), _cts.Token); } catch (OperationCanceledException) { return; }
            }
        });
    }

    public void Stop() => _cts?.Cancel();

    public void Scan()
    {
        SteamPath = FindSteam();
        var games = new List<Game>();
        if (SteamPath is not null)
        {
            foreach (var lib in Libraries(SteamPath))
            {
                var apps = Path.Combine(lib, "steamapps");
                if (!Directory.Exists(apps)) continue;
                foreach (var file in Directory.EnumerateFiles(apps, "appmanifest_*.acf"))
                {
                    try
                    {
                        var text = File.ReadAllText(file);
                        var id = Field(text, "appid");
                        var name = Field(text, "name");
                        if (id is null || name is null || IsTool(id, name)) continue;
                        if (int.TryParse(Field(text, "StateFlags"), out var flags) && (flags & 4) == 0) continue; // not fully installed
                        long.TryParse(Field(text, "LastPlayed"), out var last);
                        games.Add(new Game(id, name, last));
                    }
                    catch (Exception ex) { Log.Warn($"steam manifest {Path.GetFileName(file)}: {ex.Message}"); }
                }
            }
        }
        games = games.GroupBy(g => g.Id).Select(g => g.First())
            .OrderByDescending(g => g.LastPlayed).ThenBy(g => g.Name, StringComparer.CurrentCultureIgnoreCase).ToList();
        var signature = string.Join("|", games.Select(g => g.Id + ":" + g.LastPlayed));
        if (signature == _signature) return;
        _signature = signature;
        Games = games;
        Changed?.Invoke();
    }

    public static string? Launch(string id)
    {
        if (!id.All(char.IsDigit)) return "bad-id";
        try { Process.Start(new ProcessStartInfo("steam://rungameid/" + id) { UseShellExecute = true })?.Dispose(); return null; }
        catch (Exception ex) { return ex.Message; }
    }

    /// <summary>The cover as base64 JPEG (cached on disk after the first time), or null.</summary>
    public async Task<string?> CoverAsync(string id, CancellationToken ct)
    {
        if (!id.All(char.IsDigit)) return null;
        var cached = Path.Combine(CoverDir, id + ".jpg");
        if (File.Exists(cached)) return Convert.ToBase64String(await File.ReadAllBytesAsync(cached, ct));

        byte[]? raw = null;
        if (SteamPath is not null)
        {
            var cache = Path.Combine(SteamPath, "appcache", "librarycache");
            var candidates = new List<string> { Path.Combine(cache, id + "_library_600x900.jpg") };
            var dir = Path.Combine(cache, id);
            if (Directory.Exists(dir))
                candidates.AddRange(Directory.EnumerateFiles(dir, "library_600x900*.jpg", SearchOption.AllDirectories));
            var local = candidates.FirstOrDefault(File.Exists);
            if (local is not null) raw = await File.ReadAllBytesAsync(local, ct);
        }
        if (raw is null)
        {
            foreach (var url in new[]
            {
                $"https://shared.cloudflare.steamstatic.com/store_item_assets/steam/apps/{id}/library_600x900.jpg",
                $"https://cdn.cloudflare.steamstatic.com/steam/apps/{id}/library_600x900.jpg",
            })
            {
                try
                {
                    using var res = await Web.Http.GetAsync(url, ct);
                    if (res.IsSuccessStatusCode) { raw = await res.Content.ReadAsByteArrayAsync(ct); break; }
                }
                catch (OperationCanceledException) { throw; }
                catch { }
            }
        }
        if (raw is null) return null;

        try
        {
            using var src = Image.FromStream(new MemoryStream(raw));
            using var dst = new Bitmap(200, 300);
            using (var g = Graphics.FromImage(dst))
            {
                g.InterpolationMode = InterpolationMode.HighQualityBicubic;
                g.DrawImage(src, 0, 0, 200, 300);
            }
            using var ms = new MemoryStream();
            var jpeg = ImageCodecInfo.GetImageEncoders().First(e => e.FormatID == ImageFormat.Jpeg.Guid);
            using var prms = new EncoderParameters(1);
            prms.Param[0] = new EncoderParameter(System.Drawing.Imaging.Encoder.Quality, 80L);
            dst.Save(ms, jpeg, prms);
            var bytes = ms.ToArray();
            await File.WriteAllBytesAsync(cached, bytes, ct);
            return Convert.ToBase64String(bytes);
        }
        catch (Exception ex) { Log.Warn($"cover {id}: {ex.Message}"); return null; }
    }

    private static string? FindSteam()
    {
        try
        {
            using var key = Registry.CurrentUser.OpenSubKey(@"Software\Valve\Steam");
            if (key?.GetValue("SteamPath") is string p && Directory.Exists(p)) return Path.GetFullPath(p.Replace('/', '\\'));
        }
        catch { }
        var guess = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86), "Steam");
        return Directory.Exists(guess) ? guess : null;
    }

    private static IEnumerable<string> Libraries(string steam)
    {
        var list = new List<string> { steam };
        var vdf = Path.Combine(steam, "steamapps", "libraryfolders.vdf");
        if (File.Exists(vdf))
            foreach (Match m in PathEntry().Matches(File.ReadAllText(vdf)))
                list.Add(Unescape(m.Groups[1].Value));
        return list.Select(p => { try { return Path.GetFullPath(p); } catch { return p; } })
            .Distinct(StringComparer.OrdinalIgnoreCase);
    }

    private static string? Field(string vdf, string key)
    {
        var m = Regex.Match(vdf, "\"" + Regex.Escape(key) + "\"\\s+\"((?:[^\"\\\\]|\\\\.)*)\"", RegexOptions.IgnoreCase);
        return m.Success ? Unescape(m.Groups[1].Value) : null;
    }

    private static string Unescape(string s) => s.Replace("\\\\", "\\").Replace("\\\"", "\"");

    private static bool IsTool(string id, string name) =>
        id is "228980" or "250820" or "1070560" or "1391110" or "1628350" or "1493710" or "2180100" // redistributables, SteamVR, runtimes, Proton
        || name.Contains("Redistributable", StringComparison.OrdinalIgnoreCase)
        || name.StartsWith("Proton", StringComparison.OrdinalIgnoreCase)
        || name.StartsWith("Steam Linux Runtime", StringComparison.OrdinalIgnoreCase);

    [GeneratedRegex("\"path\"\\s+\"((?:[^\"\\\\]|\\\\.)*)\"", RegexOptions.IgnoreCase)]
    private static partial Regex PathEntry();
}
