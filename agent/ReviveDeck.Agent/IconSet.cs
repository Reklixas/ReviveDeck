using System.IO.Compression;
using System.Reflection;
using System.Text.Json;

namespace ReviveDeck;

/// <summary>
/// Google's Material Symbols (rounded, Apache 2.0): every icon on fonts.google.com/icons as SVG path data,
/// "name" for the outlined and "name-fill" for the filled one. Kept gzipped inside the exe (~1 MB); the settings
/// page loads it for its icon picker, and tablets get only the icons their layout uses.
/// </summary>
public static class IconSet
{
    private static byte[]? _gz;
    private static Dictionary<string, string>? _paths;
    private static readonly object Gate = new();

    public static byte[] Gzipped
    {
        get
        {
            lock (Gate)
            {
                if (_gz is not null) return _gz;
                using var s = Assembly.GetExecutingAssembly().GetManifestResourceStream("www/icons.json.gz");
                using var ms = new MemoryStream();
                s?.CopyTo(ms);
                return _gz = ms.ToArray();
            }
        }
    }

    public static IReadOnlyDictionary<string, string> Paths
    {
        get
        {
            lock (Gate)
            {
                if (_paths is not null) return _paths;
                try
                {
                    using var gz = new GZipStream(new MemoryStream(Gzipped), CompressionMode.Decompress);
                    _paths = JsonSerializer.Deserialize<Dictionary<string, string>>(gz) ?? [];
                }
                catch (Exception ex) { Log.Warn($"icons: {ex.Message}"); _paths = []; }
                return _paths;
            }
        }
    }

    /// <summary>The path data of the given icons that exist (for the tablet).</summary>
    public static Dictionary<string, string> Pick(IEnumerable<string?> names)
    {
        var all = Paths;
        var result = new Dictionary<string, string>();
        foreach (var n in names)
            if (!string.IsNullOrEmpty(n) && !result.ContainsKey(n) && all.TryGetValue(n, out var d)) result[n] = d;
        return result;
    }
}
