using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.Globalization;
using System.Security.Cryptography;
using System.Text.RegularExpressions;

namespace ReviveDeck;

/// <summary>
/// The tablet's look: the wallpaper (resized, blurred and darkened here, so the tablet only shows a picture),
/// the accent colour taken from it, and Google Fonts downloaded once and handed to tablets as font files.
/// </summary>
public sealed partial class LookService
{
    private readonly SettingsStore _config;
    private readonly object _gate = new();
    private (string Id, byte[] Jpeg)? _view;
    private string _viewKey = "";

    public LookService(SettingsStore config) => _config = config;

    private static string Source => Path.Combine(DeckPaths.Data, "wallpaper.jpg");
    private static string FontDir => Directory.CreateDirectory(Path.Combine(DeckPaths.Data, "fonts")).FullName;

    // ------------------------------------------------------------------ settings

    /// <summary>Limits every value to what the tablet understands.</summary>
    public static LookConfig Clean(LookConfig? l)
    {
        l ??= new LookConfig();
        static string Pick(string? v, string def, params string[] ok) => ok.Contains(v ?? "") ? v! : def;
        static string Time(string? v, string def) => TimeRegex().IsMatch(v ?? "") ? v! : def;
        return new LookConfig
        {
            Style = Pick(l.Style, "classic", "classic", "aurora", "nature", "fire", "onyx", "summer", "winter", "love", "purple", "ocean",
                "sunset", "forest", "desert", "glacier", "volcano", "tropical", "thunder", "moonlight", "sakura", "autumn", "cyberpunk", "matrix", "hologram", "quantum", "circuit", "neon", "stealth", "digital", "galaxy", "nebula", "eclipse", "cosmos", "crystal", "mystic", "phoenix", "dragon", "titanium", "obsidian", "royal", "monochrome",
                "metro", "tokyo", "manhattan", "bauhaus", "artdeco", "concrete", "venice", "alpine", "vhs", "arcade", "polaroid", "cassette", "synthwave", "vintage", "pixel", "disco", "carbon", "copper", "chrome", "marble", "velvet", "ceramic", "amber", "pearl", "vinyl", "jazz", "blues", "opera", "electric", "rhythm", "samurai", "steampunk", "noir", "casino", "lunar", "safari", "royalty", "alchemy", "cobalt", "mirage"),
            Cards = Pick(l.Cards, "rounded", "rounded", "glass", "flat"),
            Menu = Pick(l.Menu, "left", "top", "left", "right", "bottom", "hidden"),
            Theme = Pick(l.Theme, "dark", "dark", "light", "auto"),
            Auto = Pick(l.Auto, "time", "time", "sun"),
            LightFrom = Time(l.LightFrom, "07:00"),
            DarkFrom = Time(l.DarkFrom, "19:00"),
            Background = l.Background is { Length: 7 } b && b[0] == '#' && b.Skip(1).All(Uri.IsHexDigit) ? b.ToUpperInvariant() : "",
            Wallpaper = l.Wallpaper && File.Exists(Source),
            Dim = Math.Clamp(l.Dim, 0, 90),
            Blur = Math.Clamp(l.Blur, 0, 20),
            WallpaperAccent = l.WallpaperAccent,
            CardOpacity = Math.Clamp(l.CardOpacity, 30, 100),
            Font = Fonts.Contains(l.Font ?? "") ? l.Font! : "",
            Haptics = l.Haptics,
            Swipe = l.Swipe,
            Cycle = l.Cycle <= 0 ? 0 : Math.Clamp(l.Cycle, 15, 3600),
            Gap = Pick(l.Gap, "", "", "s", "l"),
            Tabs = Pick(l.Tabs, "both", "both", "icon"),
            ShowName = l.ShowName, ShowLatency = l.ShowLatency, ShowBattery = l.ShowBattery, ShowVersion = l.ShowVersion,
            NightDim = l.NightDim,
            NightLevel = Math.Clamp(l.NightLevel, 5, 100),
            NightFrom = Time(l.NightFrom, "23:00"),
            NightTo = Time(l.NightTo, "07:00"),
            Shift = l.Shift,
            ShiftMinutes = Math.Clamp(l.ShiftMinutes, 1, 30),
            AutoBright = Pick(l.AutoBright, "off", "off", "time", "sensor"),
            Refresh = l.Refresh,
            RefreshAt = Time(l.RefreshAt, "03:00"),
            NightDark = l.NightDark,
            DeskOn = l.DeskOn,
            DeskDim = Math.Clamp(l.DeskDim, 1, 60),
            DeskClock = Math.Clamp(l.DeskClock, 1, 120),
            DeskLevel = Math.Clamp(l.DeskLevel, 5, 80),
            DeskFullscreen = l.DeskFullscreen,
            DeskWelcome = l.DeskWelcome,
            DeskFace = Pick(l.DeskFace, "", "", "bold"),
            DeskSize = Math.Clamp(l.DeskSize, 40, 100),
            DeskColor = Pick(l.DeskColor, "red", "red", "blue", "mix", "green", "purple", "pink", "yellow", "grey"),
        };
    }

    [GeneratedRegex(@"^([01]\d|2[0-3]):[0-5]\d$")]
    private static partial Regex TimeRegex();

    // ------------------------------------------------------------------ wallpaper

    /// <summary>A new wallpaper from the settings page (any picture format Windows reads).</summary>
    public string? SetWallpaper(byte[] data)
    {
        try
        {
            using var src = Image.FromStream(new MemoryStream(data));
            // kept at most 1920 px on its long side: plenty for any tablet, small to send
            var scale = Math.Min(1.0, 1920.0 / Math.Max(src.Width, src.Height));
            int w = Math.Max(1, (int)(src.Width * scale)), h = Math.Max(1, (int)(src.Height * scale));
            using var bmp = new Bitmap(w, h);
            using (var g = Graphics.FromImage(bmp))
            {
                g.InterpolationMode = InterpolationMode.HighQualityBicubic;
                g.DrawImage(src, 0, 0, w, h);
            }
            SaveJpeg(bmp, Source, 90);
            lock (_gate) { _view = null; _viewKey = ""; }
            var accent = Vivid(bmp);
            _config.Update(c =>
            {
                c.Look.Wallpaper = true;
                if (c.Look.WallpaperAccent && accent is not null) c.Accent = accent;
            }, notifyTablets: false);
            return null;
        }
        catch (Exception ex) { Log.Warn($"wallpaper: {ex.Message}"); return "bad-image"; }
    }

    public void RemoveWallpaper()
    {
        try { File.Delete(Source); } catch { }
        lock (_gate) { _view = null; _viewKey = ""; }
        _config.Update(c => c.Look.Wallpaper = false, notifyTablets: false);
    }

    /// <summary>The accent colour from the current wallpaper, or null.</summary>
    public string? WallpaperAccent()
    {
        try
        {
            if (!File.Exists(Source)) return null;
            using var img = new Bitmap(Source);
            return Vivid(img);
        }
        catch { return null; }
    }

    /// <summary>The wallpaper as the tablet shows it (blurred and darkened), with an id that changes with it.</summary>
    public (string Id, byte[] Jpeg)? View()
    {
        var l = _config.Current.Look;
        if (!l.Wallpaper || !File.Exists(Source)) return null;
        var key = $"{File.GetLastWriteTimeUtc(Source).Ticks}|{l.Dim}|{l.Blur}";
        lock (_gate) if (_view is not null && _viewKey == key) return _view;
        try
        {
            using var src = new Bitmap(Source);
            // the tablet's screen is at most ~1280 px wide: no need for more
            var scale = Math.Min(1.0, 1280.0 / Math.Max(src.Width, src.Height));
            int w = Math.Max(1, (int)(src.Width * scale)), h = Math.Max(1, (int)(src.Height * scale));
            using var outBmp = new Bitmap(w, h);
            using (var g = Graphics.FromImage(outBmp))
            {
                g.InterpolationMode = InterpolationMode.HighQualityBicubic;
                g.PixelOffsetMode = PixelOffsetMode.HighQuality;
                if (l.Blur > 0)
                {
                    // blur: shrink a lot, then stretch back smoothly (twice, so no blocks show)
                    var f = 1.0 / (1 + l.Blur * 0.9);
                    int sw = Math.Max(2, (int)(w * f)), sh = Math.Max(2, (int)(h * f));
                    using var small = new Bitmap(sw, sh);
                    using (var gs = Graphics.FromImage(small))
                    {
                        gs.InterpolationMode = InterpolationMode.HighQualityBilinear;
                        gs.DrawImage(src, 0, 0, sw, sh);
                    }
                    int mw = Math.Max(sw, (int)(w * Math.Sqrt(f))), mh = Math.Max(sh, (int)(h * Math.Sqrt(f)));
                    using var mid = new Bitmap(mw, mh);
                    using (var gm = Graphics.FromImage(mid))
                    {
                        gm.InterpolationMode = InterpolationMode.HighQualityBicubic;
                        gm.PixelOffsetMode = PixelOffsetMode.HighQuality;
                        using var attrs = new ImageAttributes();
                        attrs.SetWrapMode(WrapMode.TileFlipXY); // no dark edges
                        gm.DrawImage(small, new Rectangle(0, 0, mw, mh), 0, 0, sw, sh, GraphicsUnit.Pixel, attrs);
                    }
                    using var attrs2 = new ImageAttributes();
                    attrs2.SetWrapMode(WrapMode.TileFlipXY);
                    g.DrawImage(mid, new Rectangle(0, 0, w, h), 0, 0, mw, mh, GraphicsUnit.Pixel, attrs2);
                }
                else g.DrawImage(src, 0, 0, w, h);
                if (l.Dim > 0)
                {
                    using var shade = new SolidBrush(Color.FromArgb((int)(l.Dim * 2.55), 0, 0, 0));
                    g.FillRectangle(shade, 0, 0, w, h);
                }
            }
            using var ms = new MemoryStream();
            SaveJpeg(outBmp, ms, 85);
            var bytes = ms.ToArray();
            var id = Convert.ToHexString(SHA1.HashData(bytes))[..12];
            lock (_gate) { _view = (id, bytes); _viewKey = key; }
            return _view;
        }
        catch (Exception ex) { Log.Warn($"wallpaper view: {ex.Message}"); return null; }
    }

    private static void SaveJpeg(Bitmap bmp, object target, long quality)
    {
        var jpeg = ImageCodecInfo.GetImageEncoders().First(e => e.FormatID == ImageFormat.Jpeg.Guid);
        using var prms = new EncoderParameters(1);
        prms.Param[0] = new EncoderParameter(System.Drawing.Imaging.Encoder.Quality, quality);
        if (target is string path) bmp.Save(path, jpeg, prms);
        else bmp.Save((Stream)target, jpeg, prms);
    }

    /// <summary>The picture's strongest colour that reads well on dark cards, as #RRGGBB.</summary>
    private static string? Vivid(Bitmap img)
    {
        using var small = new Bitmap(img, new Size(24, 24));
        double best = -1;
        Color pick = Color.Empty;
        for (var y = 0; y < 24; y++)
            for (var x = 0; x < 24; x++)
            {
                var c = small.GetPixel(x, y);
                var sat = c.GetSaturation();
                var bri = c.GetBrightness();
                if (bri < 0.25 || bri > 0.85) continue;
                var score = sat * (0.5 + 0.5 * (1 - Math.Abs(bri - 0.55) * 2));
                if (score > best) { best = score; pick = c; }
            }
        if (best < 0.15 || pick == Color.Empty) return null;
        // make it bright and saturated enough for an accent
        var (hue, s, _) = (pick.GetHue(), Math.Max(0.6, pick.GetSaturation()), 0.0);
        var rgb = FromHsl(hue, s, 0.6);
        return $"#{rgb.R:X2}{rgb.G:X2}{rgb.B:X2}";
    }

    private static Color FromHsl(double h, double s, double l)
    {
        double c = (1 - Math.Abs(2 * l - 1)) * s, x = c * (1 - Math.Abs(h / 60 % 2 - 1)), m = l - c / 2;
        var (r, g, b) = h switch
        {
            < 60 => (c, x, 0.0), < 120 => (x, c, 0.0), < 180 => (0.0, c, x),
            < 240 => (0.0, x, c), < 300 => (x, 0.0, c), _ => (c, 0.0, x),
        };
        return Color.FromArgb((int)Math.Round((r + m) * 255), (int)Math.Round((g + m) * 255), (int)Math.Round((b + m) * 255));
    }

    // ------------------------------------------------------------------ fonts

    /// <summary>Google Fonts families with full Turkish letters (latin-ext), good on small screens.</summary>
    public static readonly string[] Fonts =
    [
        "Inter", "Roboto", "Open Sans", "Nunito", "Poppins", "Montserrat", "Rubik", "Manrope", "Outfit", "Lexend",
        "Ubuntu", "Quicksand", "Work Sans", "Plus Jakarta Sans", "DM Sans", "Fira Sans", "Source Sans 3", "Noto Sans",
        "Barlow", "Exo 2", "Rajdhani", "Saira", "Oxanium", "Chakra Petch", "Space Grotesk", "JetBrains Mono",
        "Comfortaa", "Baloo 2", "Merriweather Sans", "Raleway",
    ];

    /// <summary>The family's regular and bold TrueType files (downloaded once, then from disk), or null.</summary>
    public async Task<(byte[] Regular, byte[] Bold)?> FontAsync(string family, CancellationToken ct)
    {
        if (!Fonts.Contains(family)) return null;
        var safe = new string(family.Where(char.IsLetterOrDigit).ToArray());
        string reg = Path.Combine(FontDir, safe + "-400.ttf"), bold = Path.Combine(FontDir, safe + "-700.ttf");
        try
        {
            if (!File.Exists(reg) || !File.Exists(bold))
            {
                // asked like a command-line tool, Google Fonts answers with whole TrueType files, one per weight
                // (a browser gets small woff2 pieces per alphabet, which an old tablet cannot use)
                var url = "https://fonts.googleapis.com/css2?family=" + Uri.EscapeDataString(family).Replace("%20", "+") + ":wght@400;700&display=swap";
                using var req = new HttpRequestMessage(HttpMethod.Get, url);
                req.Headers.TryAddWithoutValidation("User-Agent", "curl/8.4.0");
                using var res = await Web.Http.SendAsync(req, ct);
                res.EnsureSuccessStatusCode();
                var css = await res.Content.ReadAsStringAsync(ct);
                var faces = FaceRegex().Matches(css);
                string? r400 = null, r700 = null;
                // whole files first; if the answer is split by alphabet after all, the Latin-extended piece
                // (it has ç, ğ, ı, İ, ö, ş, ü... alongside the basic letters only in the whole file)
                foreach (var pass in new[] { 0, 1 })
                    foreach (Match m in faces)
                    {
                        var block = m.Value;
                        var whole = !block.Contains("unicode-range");
                        if (pass == 0 && !whole) continue;
                        var src = SrcRegex().Match(block);
                        if (!src.Success) continue;
                        if (block.Contains("font-weight: 700")) r700 ??= src.Groups[1].Value;
                        else if (block.Contains("font-weight: 400")) r400 ??= src.Groups[1].Value;
                    }
                if (r400 is null) throw new InvalidOperationException("no truetype in css");
                await File.WriteAllBytesAsync(reg, await Web.Http.GetByteArrayAsync(r400, ct), ct);
                await File.WriteAllBytesAsync(bold, await Web.Http.GetByteArrayAsync(r700 ?? r400, ct), ct);
            }
            return (await File.ReadAllBytesAsync(reg, ct), await File.ReadAllBytesAsync(bold, ct));
        }
        catch (OperationCanceledException) { throw; }
        catch (Exception ex) { Log.Warn($"font {family}: {ex.Message}"); return null; }
    }

    [GeneratedRegex(@"@font-face\s*\{[^}]*\}", RegexOptions.Singleline)]
    private static partial Regex FaceRegex();

    [GeneratedRegex(@"url\((https://[^)]+?\.ttf)\)")]
    private static partial Regex SrcRegex();
}
