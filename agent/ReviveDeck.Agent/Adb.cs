using System.Diagnostics;

namespace ReviveDeck;

/// <summary>
/// The new tablet wizard's USB steps: finds Google's adb (Android SDK Platform-Tools) and runs it. Revive Deck does not
/// ship adb; when it is missing the settings page explains how to get it.
/// </summary>
public static class Adb
{
    public static string? Find()
    {
        var places = new List<string?>
        {
            Path.Combine(AppContext.BaseDirectory, "platform-tools", "adb.exe"),
            Environment.GetEnvironmentVariable("ANDROID_HOME") is { } h ? Path.Combine(h, "platform-tools", "adb.exe") : null,
            Environment.GetEnvironmentVariable("ANDROID_SDK_ROOT") is { } r ? Path.Combine(r, "platform-tools", "adb.exe") : null,
            Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Android", "Sdk", "platform-tools", "adb.exe"),
        };
        foreach (var dir in (Environment.GetEnvironmentVariable("PATH") ?? "").Split(';', StringSplitOptions.RemoveEmptyEntries))
            places.Add(Path.Combine(dir.Trim(), "adb.exe"));
        return places.FirstOrDefault(p => p is not null && File.Exists(p));
    }

    /// <summary>Runs adb with the given arguments; its output (stdout and stderr) and whether it ended well.</summary>
    public static async Task<(bool Ok, string Text)> RunAsync(string adb, IEnumerable<string> args, int seconds = 120)
    {
        var psi = new ProcessStartInfo(adb) { UseShellExecute = false, RedirectStandardOutput = true, RedirectStandardError = true, CreateNoWindow = true };
        foreach (var a in args) psi.ArgumentList.Add(a);
        using var p = Process.Start(psi)!;
        var outTask = p.StandardOutput.ReadToEndAsync();
        var errTask = p.StandardError.ReadToEndAsync();
        using var cts = new CancellationTokenSource(TimeSpan.FromSeconds(seconds));
        try { await p.WaitForExitAsync(cts.Token); }
        catch (OperationCanceledException) { try { p.Kill(true); } catch { } return (false, "adb zaman aşımına uğradı"); }
        var text = ((await outTask) + (await errTask)).Trim();
        return (p.ExitCode == 0, text);
    }

    public sealed record Device(string Serial, string State, string Model);

    /// <summary>Devices on USB: "device" (ready), "unauthorized" (the tablet has not allowed USB debugging yet) …</summary>
    public static async Task<List<Device>> DevicesAsync(string adb)
    {
        var (_, text) = await RunAsync(adb, ["devices", "-l"], 20);
        var list = new List<Device>();
        foreach (var line in text.Split('\n').Skip(1))
        {
            var parts = line.Trim().Split(' ', StringSplitOptions.RemoveEmptyEntries);
            if (parts.Length < 2 || parts[0].StartsWith('*')) continue;
            var model = parts.FirstOrDefault(x => x.StartsWith("model:"))?[6..].Replace('_', ' ') ?? "";
            list.Add(new Device(parts[0], parts[1], model));
        }
        return list;
    }
}
