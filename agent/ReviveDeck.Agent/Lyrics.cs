using System.Globalization;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace ReviveDeck;

/// <summary>
/// Synced lyrics for the music card, from LRCLIB (lrclib.net: free, open, no key). Spotify, YouTube Music and
/// Windows' media session offer no official way to read lyrics, so this is the only source used. Looked up only
/// while a music card on some layout has lyrics on; every answer (found or not) is kept in %AppData%\ReviveDeck\lyrics
/// so a song is asked for once. Lyrics are only shown on the tablet, never stored anywhere else.
/// </summary>
public sealed partial class LyricsService
{
    private static string Dir => Directory.CreateDirectory(Path.Combine(DeckPaths.Data, "lyrics")).FullName;
    private readonly SettingsStore _config;
    private string _key = "";
    private CancellationTokenSource? _cts;

    /// <summary>The song the lines belong to (the tablet compares it with its own song) and the lines (ms, text).</summary>
    public string Key { get; private set; } = "";
    public List<object[]> Lines { get; private set; } = [];

    public event Action? Changed;

    public LyricsService(SettingsStore config) => _config = config;

    /// <summary>Some music card on any layout wants lyrics.</summary>
    private bool Wanted()
    {
        var cfg = _config.Current;
        var pages = cfg.Pages.Concat(cfg.PortraitPages ?? []).Concat(cfg.DeviceLayouts.Values.SelectMany(d => d.Pages.Concat(d.PortraitPages ?? [])));
        return pages.SelectMany(p => p.Widgets).Any(w => w.Type == "media" && w.Opt.GetValueOrDefault("lyrics") != "0");
    }

    public static string SongKey(string artist, string title) => (artist + "|" + title).Trim().ToLowerInvariant();

    /// <summary>The song changed (or something about it): look its lyrics up once.</summary>
    public void OnSong(MediaState m)
    {
        if (!m.Has || m.Title.Length == 0 || !Wanted()) { Set("", []); _key = ""; return; }
        var key = SongKey(m.Artist, m.Title);
        if (key == _key) return;
        _key = key;
        Set(key, []); // the old song's lines go at once
        _cts?.Cancel();
        var cts = _cts = new CancellationTokenSource();
        _ = Task.Run(() => LoadAsync(key, m, cts.Token));
    }

    private void Set(string key, List<object[]> lines)
    {
        if (key == Key && lines.Count == Lines.Count) return;
        Key = key;
        Lines = lines;
        Changed?.Invoke();
    }

    private sealed record Cached(bool Found, string Lrc, long At);

    private async Task LoadAsync(string key, MediaState m, CancellationToken ct)
    {
        try
        {
            var file = Path.Combine(Dir, Convert.ToHexString(SHA1.HashData(Encoding.UTF8.GetBytes(key)))[..20] + ".json");
            Cached? c = null;
            try { if (File.Exists(file)) c = JsonSerializer.Deserialize<Cached>(await File.ReadAllTextAsync(file, ct)); } catch { }
            // "not found" is asked again after a week (LRCLIB grows)
            if (c is null || (!c.Found && DateTimeOffset.UtcNow.ToUnixTimeSeconds() - c.At > 7 * 86400))
            {
                var lrc = await FetchAsync(m, ct);
                c = new Cached(lrc is not null, lrc ?? "", DateTimeOffset.UtcNow.ToUnixTimeSeconds());
                await File.WriteAllTextAsync(file, JsonSerializer.Serialize(c), ct);
            }
            if (ct.IsCancellationRequested || key != _key) return;
            Set(key, c.Found ? Parse(c.Lrc) : []);
        }
        catch (OperationCanceledException) { }
        catch (Exception ex) { Log.Warn($"lyrics: {ex.Message}"); }
    }

    private static async Task<string?> FetchAsync(MediaState m, CancellationToken ct)
    {
        var artist = m.Artist;
        var title = m.Title;
        // a browser tab often sends "Artist - Song" as the title and the channel as the artist
        if (artist.Length == 0 && title.Contains(" - ")) { var i = title.IndexOf(" - ", StringComparison.Ordinal); artist = title[..i]; title = title[(i + 3)..]; }
        foreach (var t in new[] { title, Clean(title) }.Distinct())
        {
            var q = $"artist_name={Uri.EscapeDataString(artist)}&track_name={Uri.EscapeDataString(t)}";
            if (m.Dur > 1) q += "&duration=" + Math.Round(m.Dur).ToString(CultureInfo.InvariantCulture);
            if (m.Album.Length > 0) q += "&album_name=" + Uri.EscapeDataString(m.Album);
            using (var r = await Web.Http.GetAsync("https://lrclib.net/api/get?" + q, ct))
                if (r.IsSuccessStatusCode && Synced(JsonDocument.Parse(await r.Content.ReadAsStringAsync(ct)).RootElement) is { } lrc) return lrc;
            // no exact match: the search, the closest length wins
            using var s = await Web.Http.GetAsync($"https://lrclib.net/api/search?artist_name={Uri.EscapeDataString(artist)}&track_name={Uri.EscapeDataString(t)}", ct);
            if (!s.IsSuccessStatusCode) continue;
            using var doc = JsonDocument.Parse(await s.Content.ReadAsStringAsync(ct));
            if (doc.RootElement.ValueKind != JsonValueKind.Array) continue;
            var best = doc.RootElement.EnumerateArray()
                .Where(e => Synced(e) is not null)
                .OrderBy(e => m.Dur > 1 && e.TryGetProperty("duration", out var d) && d.ValueKind == JsonValueKind.Number ? Math.Abs(d.GetDouble() - m.Dur) : 0)
                .FirstOrDefault();
            if (best.ValueKind == JsonValueKind.Object && (m.Dur <= 1 || !best.TryGetProperty("duration", out var bd) || Math.Abs(bd.GetDouble() - m.Dur) <= 4))
                return Synced(best);
        }
        return null;
    }

    private static string? Synced(JsonElement e) =>
        e.ValueKind == JsonValueKind.Object && e.TryGetProperty("syncedLyrics", out var s) && s.ValueKind == JsonValueKind.String && s.GetString() is { Length: > 0 } t ? t : null;

    /// <summary>"Song (Official Video) [Remastered 2011] - Live" → "Song".</summary>
    private static string Clean(string title)
    {
        var t = Brackets().Replace(title, "").Trim();
        var dash = t.IndexOf(" - ", StringComparison.Ordinal);
        return dash > 0 ? t[..dash].Trim() : t;
    }

    /// <summary>LRC → (ms, text); a line with several time tags is listed at each time.</summary>
    internal static List<object[]> Parse(string lrc)
    {
        var list = new List<(long Ms, string Text)>();
        foreach (var raw in lrc.Split('\n'))
        {
            var line = raw.TrimEnd('\r');
            var tags = Tag().Matches(line);
            if (tags.Count == 0) continue;
            var text = line[(tags[^1].Index + tags[^1].Length)..].Trim();
            foreach (Match t in tags)
            {
                var frac = t.Groups[3].Value;
                var ms = (long.Parse(t.Groups[1].Value) * 60 + long.Parse(t.Groups[2].Value)) * 1000
                         + (frac.Length == 0 ? 0 : long.Parse(frac.PadRight(3, '0')[..3]));
                list.Add((ms, text));
            }
        }
        return list.OrderBy(x => x.Ms).Select(x => new object[] { x.Ms, x.Text }).ToList();
    }

    [GeneratedRegex(@"\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?\]")]
    private static partial Regex Tag();
    [GeneratedRegex(@"\s*[\(\[][^\)\]]*[\)\]]")]
    private static partial Regex Brackets();
}
