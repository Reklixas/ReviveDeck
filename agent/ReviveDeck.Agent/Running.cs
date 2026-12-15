using System.Diagnostics;

namespace ReviveDeck;

/// <summary>
/// Which program shortcuts are open right now (their tiles get a green, breathing border):
/// a program by a process of the same name; a folder by an Explorer window showing it; command-line and shell
/// programs (always running somewhere in the background) only by the very process the shortcut started.
/// </summary>
public static class RunningApps
{
    private static readonly Dictionary<string, string?> ExeNames = new(StringComparer.OrdinalIgnoreCase);
    private static readonly Dictionary<string, Process> Started = new();
    private static readonly HashSet<string> Shells = new(StringComparer.OrdinalIgnoreCase)
        { "cmd", "powershell", "pwsh", "wt", "WindowsTerminal", "conhost", "explorer", "rundll32", "wscript", "cscript", "mshta" };

    /// <summary>A shortcut just started {@code p}: remember it, so shell programs count only while it lives.</summary>
    public static void Launched(string id, Process? p)
    {
        lock (Started)
        {
            if (Started.Remove(id, out var old)) old.Dispose();
            if (p is not null) Started[id] = p;
        }
    }

    private static bool StartedAlive(string id)
    {
        lock (Started)
        {
            if (!Started.TryGetValue(id, out var p)) return false;
            try { if (!p.HasExited) return true; } catch { }
            Started.Remove(id);
            p.Dispose();
            return false;
        }
    }

    /// <summary>Folders shown in open Explorer windows (lower case, no trailing slash).</summary>
    private static HashSet<string> OpenFolders()
    {
        var set = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        try
        {
            var type = Type.GetTypeFromProgID("Shell.Application");
            if (type is null) return set;
            dynamic? shell = Activator.CreateInstance(type);
            if (shell is null) return set;
            try
            {
                foreach (dynamic w in shell.Windows())
                {
                    try
                    {
                        string path = w.Document.Folder.Self.Path;
                        if (!string.IsNullOrEmpty(path)) set.Add(path.TrimEnd('\\'));
                    }
                    catch { } // Internet Explorer windows and the like
                }
            }
            finally { System.Runtime.InteropServices.Marshal.FinalReleaseComObject(shell); }
        }
        catch { }
        return set;
    }

    /// <summary>Ids of the "app" shortcuts whose program has a running process, in shortcut order.</summary>
    public static List<string> Ids(IEnumerable<Shortcut> shortcuts)
    {
        var running = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        foreach (var p in Process.GetProcesses())
        {
            try { running.Add(p.ProcessName); } catch { }
            finally { p.Dispose(); }
        }
        var ids = new List<string>();
        HashSet<string>? folders = null;
        foreach (var s in shortcuts)
        {
            if (s.Kind != "app" || string.IsNullOrWhiteSpace(s.Target)) continue;
            var target = Environment.ExpandEnvironmentVariables(s.Target.Trim().Trim('"'));
            if (Directory.Exists(target))
            {
                folders ??= OpenFolders();
                if (folders.Contains(target.TrimEnd('\\'))) ids.Add(s.Id);
                continue;
            }
            var exe = ExeName(s.Target);
            if (exe is null) continue;
            if (Shells.Contains(exe) ? StartedAlive(s.Id) : running.Contains(exe)) ids.Add(s.Id);
        }
        return ids;
    }

    /// <summary>"C:\…\Discord.exe" → "Discord"; a .lnk is followed to its program; anything else has no process.</summary>
    private static string? ExeName(string target)
    {
        lock (ExeNames)
        {
            if (ExeNames.TryGetValue(target, out var known)) return known;
            string? name = null;
            try
            {
                var path = Environment.ExpandEnvironmentVariables(target.Trim().Trim('"'));
                if (path.EndsWith(".lnk", StringComparison.OrdinalIgnoreCase) && File.Exists(path)) path = LinkTarget(path) ?? "";
                if (path.EndsWith(".exe", StringComparison.OrdinalIgnoreCase)) name = Path.GetFileNameWithoutExtension(path);
            }
            catch { }
            ExeNames[target] = name;
            return name;
        }
    }

    private static string? LinkTarget(string lnk)
    {
        var type = Type.GetTypeFromProgID("WScript.Shell");
        if (type is null) return null;
        dynamic? shell = Activator.CreateInstance(type);
        if (shell is null) return null;
        try
        {
            dynamic link = shell.CreateShortcut(lnk);
            string target = link.TargetPath;
            return string.IsNullOrWhiteSpace(target) ? null : target;
        }
        finally { System.Runtime.InteropServices.Marshal.FinalReleaseComObject(shell); }
    }
}
