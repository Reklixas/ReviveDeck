using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;

namespace ReviveDeck;

/// <summary>
/// The photo frame's pictures. The tablet never gets the original file: each photo is turned upright, shrunk to the
/// size of the tablet's card and saved as a JPEG of about 100–200 KB, so an old tablet decodes it at once and keeps
/// only one picture in memory.
/// </summary>
public static class PhotoFrame
{
    private static readonly string[] Extensions = [".jpg", ".jpeg", ".png", ".bmp", ".gif", ".tif", ".tiff"];
    private static readonly object Gate = new();
    private static readonly Dictionary<string, (DateTime At, List<string> Files)> Listings = new(StringComparer.OrdinalIgnoreCase);

    public static bool IsPicture(string path) => Extensions.Contains(Path.GetExtension(path).ToLowerInvariant());

    /// <summary>The pictures of a folder (and its subfolders), sorted by name; looked up again after a minute.</summary>
    public static List<string> Pictures(string folder, bool shuffle)
    {
        if (string.IsNullOrWhiteSpace(folder) || !Directory.Exists(folder)) return [];
        List<string> files;
        lock (Gate)
        {
            if (!Listings.TryGetValue(folder, out var l) || DateTime.UtcNow - l.At > TimeSpan.FromMinutes(1))
            {
                try
                {
                    var found = Directory.EnumerateFiles(folder, "*.*", new EnumerationOptions { RecurseSubdirectories = true, IgnoreInaccessible = true, MaxRecursionDepth = 4 })
                        .Where(IsPicture).Take(5000).OrderBy(f => f, StringComparer.OrdinalIgnoreCase).ToList();
                    l = (DateTime.UtcNow, found);
                }
                catch { l = (DateTime.UtcNow, []); }
                Listings[folder] = l;
            }
            files = l.Files;
        }
        if (!shuffle) return files;
        // shuffled, but the same order all day, so "next" never repeats a picture before the rest have been shown
        var rnd = new Random(folder.GetHashCode() ^ DateTime.Today.DayOfYear);
        return files.OrderBy(_ => rnd.Next()).ToList();
    }

    /// <summary>The picture upright and no larger than <paramref name="maxSide"/> pixels, as a JPEG; null if unreadable.</summary>
    public static byte[]? Load(string path, int maxSide)
    {
        try
        {
            using var src = Image.FromFile(path);
            Upright(src);
            double scale = Math.Min(1.0, (double)maxSide / Math.Max(src.Width, src.Height));
            int w = Math.Max(1, (int)Math.Round(src.Width * scale)), h = Math.Max(1, (int)Math.Round(src.Height * scale));
            using var dst = new Bitmap(w, h, PixelFormat.Format24bppRgb);
            using (var g = Graphics.FromImage(dst))
            {
                g.Clear(Color.Black);
                g.InterpolationMode = InterpolationMode.HighQualityBicubic;
                g.PixelOffsetMode = PixelOffsetMode.HighQuality;
                g.DrawImage(src, 0, 0, w, h);
            }
            var codec = ImageCodecInfo.GetImageEncoders().First(c => c.FormatID == ImageFormat.Jpeg.Guid);
            using var prm = new EncoderParameters(1);
            prm.Param[0] = new EncoderParameter(Encoder.Quality, 80L);
            using var ms = new MemoryStream();
            dst.Save(ms, codec, prm);
            return ms.ToArray();
        }
        catch { return null; }
    }

    /// <summary>Phone photos are stored sideways with an orientation tag; turn them the way they were taken.</summary>
    private static void Upright(Image img)
    {
        const int Orientation = 0x0112;
        if (!img.PropertyIdList.Contains(Orientation)) return;
        var flip = (img.GetPropertyItem(Orientation)?.Value?[0] ?? 1) switch
        {
            2 => RotateFlipType.RotateNoneFlipX,
            3 => RotateFlipType.Rotate180FlipNone,
            4 => RotateFlipType.Rotate180FlipX,
            5 => RotateFlipType.Rotate90FlipX,
            6 => RotateFlipType.Rotate90FlipNone,
            7 => RotateFlipType.Rotate270FlipX,
            8 => RotateFlipType.Rotate270FlipNone,
            _ => RotateFlipType.RotateNoneFlipNone,
        };
        if (flip != RotateFlipType.RotateNoneFlipNone) img.RotateFlip(flip);
    }

    /// <summary>
    /// One folder for the settings page's own folder browser: its subfolders, its pictures (when choosing a single
    /// photo) and how many pictures it holds. With no path: the usual places (Pictures, Desktop, Downloads, OneDrive)
    /// and the drives. Windows' own chooser is not used: opened by a background program it often appears behind the
    /// browser, where nobody sees it.
    /// </summary>
    public static object Browse(string? path, bool images)
    {
        if (string.IsNullOrWhiteSpace(path) || !Directory.Exists(path))
        {
            var places = new List<object>();
            void Add(string name, string? p) { if (!string.IsNullOrEmpty(p) && Directory.Exists(p)) places.Add(new { name, path = p }); }
            var home = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
            Add("Resimler", Environment.GetFolderPath(Environment.SpecialFolder.MyPictures));
            Add("OneDrive Resimler", Path.Combine(Environment.GetEnvironmentVariable("OneDrive") ?? "", "Pictures"));
            Add("OneDrive Resimler", Path.Combine(Environment.GetEnvironmentVariable("OneDrive") ?? "", "Resimler"));
            Add("Masaüstü", Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory));
            Add("İndirilenler", Path.Combine(home, "Downloads"));
            foreach (var d in DriveInfo.GetDrives())
            {
                try { if (d.IsReady) places.Add(new { name = $"{(string.IsNullOrWhiteSpace(d.VolumeLabel) ? "Yerel Disk" : d.VolumeLabel)} ({d.Name.TrimEnd('\\')})", path = d.RootDirectory.FullName }); }
                catch { }
            }
            return new { path = "", parent = (string?)null, dirs = places, files = Array.Empty<object>(), pictures = 0 };
        }
        var full = Path.GetFullPath(path);
        var opt = new EnumerationOptions { IgnoreInaccessible = true, AttributesToSkip = FileAttributes.Hidden | FileAttributes.System };
        List<object> dirs = [], files = [];
        int count = 0;
        try
        {
            dirs = Directory.EnumerateDirectories(full, "*", opt).OrderBy(d => d, StringComparer.CurrentCultureIgnoreCase).Take(500)
                .Select(d => (object)new { name = Path.GetFileName(d), path = d }).ToList();
            var pics = Directory.EnumerateFiles(full, "*", opt).Where(IsPicture).OrderBy(f => f, StringComparer.CurrentCultureIgnoreCase).ToList();
            count = pics.Count;
            if (images) files = pics.Take(500).Select(f => (object)new { name = Path.GetFileName(f), path = f }).ToList();
        }
        catch { }
        var parent = Directory.GetParent(full)?.FullName ?? "";
        return new { path = full, parent, dirs, files, pictures = count };
    }

    /// <summary>A small preview of a picture for the folder browser (about 160 px).</summary>
    public static byte[]? Thumb(string path) => File.Exists(path) && IsPicture(path) ? Load(path, 160) : null;
}
