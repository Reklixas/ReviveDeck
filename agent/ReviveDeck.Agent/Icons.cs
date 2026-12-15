using System.Collections.Concurrent;
using System.Drawing.Imaging;
using System.Runtime.InteropServices;

namespace ReviveDeck;

/// <summary>Program icons for the tablet's tiles (96 px PNG, the same picture Explorer shows) and the Start menu app list.</summary>
public static class Icons
{
    private static readonly ConcurrentDictionary<string, string?> Cache = new(StringComparer.OrdinalIgnoreCase);

    public static string? ForShortcut(Shortcut s)
    {
        if (s.Kind != "app" || string.IsNullOrWhiteSpace(s.Target)) return null;
        var path = ResolvePath(Environment.ExpandEnvironmentVariables(s.Target.Trim()));
        if (path is null) return null;
        var key = path + "|" + File.GetLastWriteTimeUtc(path).Ticks;
        return Cache.GetOrAdd(key, _ => RunSta(() => Extract(path, 96)));
    }

    /// <summary>A file's icon as base64 PNG at about <paramref name="size"/> px (null when it has none).</summary>
    public static string? ForFile(string path, int size) =>
        File.Exists(path) ? Cache.GetOrAdd(path + "|" + size, _ => RunSta(() => Extract(path, size))) : null;

    /// <summary>A bare "calc.exe" is found the way Windows' Run box finds it: System32 and PATH.</summary>
    private static string? ResolvePath(string target)
    {
        if (Path.IsPathRooted(target)) return File.Exists(target) || Directory.Exists(target) ? target : null;
        var dirs = new List<string> { Environment.SystemDirectory, Environment.GetFolderPath(Environment.SpecialFolder.Windows) };
        dirs.AddRange((Environment.GetEnvironmentVariable("PATH") ?? "").Split(';', StringSplitOptions.RemoveEmptyEntries));
        foreach (var d in dirs)
        {
            try
            {
                var p = Path.Combine(d.Trim(), target);
                if (File.Exists(p)) return p;
                if (!target.Contains('.') && File.Exists(p + ".exe")) return p + ".exe";
            }
            catch { }
        }
        return null;
    }

    private static string? Extract(string path, int size)
    {
        try
        {
            var iid = typeof(IShellItemImageFactory).GUID;
            if (SHCreateItemFromParsingName(path, IntPtr.Zero, ref iid, out var factory) == 0 && factory is not null)
            {
                try
                {
                    // SIIGBF_ICONONLY | SIIGBF_BIGGERSIZEOK: the icon, never a document thumbnail
                    if (factory.GetImage(new SIZE { Cx = size, Cy = size }, 0x4 | 0x1, out var hbitmap) == 0 && hbitmap != IntPtr.Zero)
                    {
                        try { return ToPng(hbitmap); }
                        finally { DeleteObject(hbitmap); }
                    }
                }
                finally { Marshal.ReleaseComObject(factory); }
            }
        }
        catch (Exception ex) { Log.Warn($"icon ({path}): {ex.Message}"); }

        try
        {
            using var icon = Icon.ExtractAssociatedIcon(path);
            if (icon is null) return null;
            using var bmp = icon.ToBitmap();
            using var ms = new MemoryStream();
            bmp.Save(ms, ImageFormat.Png);
            return Convert.ToBase64String(ms.ToArray());
        }
        catch { return null; }
    }

    /// <summary>Bitmap.FromHbitmap drops the alpha channel; copy the raw (premultiplied) pixels instead.</summary>
    private static string ToPng(IntPtr hbitmap)
    {
        using var opaque = Image.FromHbitmap(hbitmap);
        if (Image.GetPixelFormatSize(opaque.PixelFormat) != 32)
        {
            using var plain = new MemoryStream();
            opaque.Save(plain, ImageFormat.Png);
            return Convert.ToBase64String(plain.ToArray());
        }
        var rect = new Rectangle(0, 0, opaque.Width, opaque.Height);
        var data = opaque.LockBits(rect, ImageLockMode.ReadOnly, opaque.PixelFormat);
        try
        {
            using var withAlpha = new Bitmap(data.Width, data.Height, data.Stride, PixelFormat.Format32bppPArgb, data.Scan0);
            using var copy = new Bitmap(withAlpha); // detach from the locked bits
            using var ms = new MemoryStream();
            copy.Save(ms, ImageFormat.Png);
            return Convert.ToBase64String(ms.ToArray());
        }
        finally { opaque.UnlockBits(data); }
    }

    /// <summary>Shell calls are happiest on an STA thread.</summary>
    private static T RunSta<T>(Func<T> work)
    {
        T result = default!;
        var thread = new Thread(() => { result = work(); }) { IsBackground = true };
        thread.SetApartmentState(ApartmentState.STA);
        thread.Start();
        thread.Join(5000);
        return result;
    }

    public sealed record StartApp(string Name, string Path);

    /// <summary>Shortcuts in the Start menu (all users and the current user), for the settings page's app picker.</summary>
    public static List<StartApp> StartMenuApps()
    {
        var roots = new[]
        {
            Environment.GetFolderPath(Environment.SpecialFolder.CommonStartMenu),
            Environment.GetFolderPath(Environment.SpecialFolder.StartMenu),
        };
        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var list = new List<StartApp>();
        foreach (var root in roots)
        {
            if (string.IsNullOrEmpty(root) || !Directory.Exists(root)) continue;
            IEnumerable<string> files;
            try { files = Directory.EnumerateFiles(root, "*.lnk", new EnumerationOptions { RecurseSubdirectories = true, IgnoreInaccessible = true }); }
            catch { continue; }
            foreach (var f in files)
            {
                var name = Path.GetFileNameWithoutExtension(f);
                var lower = name.ToLowerInvariant();
                if (lower.Contains("uninstall") || lower.Contains("kaldır") || lower.Contains("readme") || lower.Contains("help")) continue;
                if (seen.Add(name)) list.Add(new StartApp(name, f));
            }
        }
        return list.OrderBy(a => a.Name, StringComparer.CurrentCultureIgnoreCase).ToList();
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct SIZE { public int Cx, Cy; }

    [ComImport, Guid("bcc18b79-ba16-442f-80c4-8a59c30c463b"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IShellItemImageFactory
    {
        [PreserveSig] int GetImage(SIZE size, int flags, out IntPtr phbm);
    }

    [DllImport("shell32.dll", CharSet = CharSet.Unicode, PreserveSig = true)]
    private static extern int SHCreateItemFromParsingName(string path, IntPtr bindCtx, ref Guid riid,
        [MarshalAs(UnmanagedType.Interface)] out IShellItemImageFactory? item);

    [DllImport("gdi32.dll")]
    private static extern bool DeleteObject(IntPtr obj);
}
