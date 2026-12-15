using System.Diagnostics;
using System.Text.Json;
using System.Text.Json.Serialization;

namespace ReviveDeck;

internal static class DeckPaths
{
    public static string Data { get; } = CreateDir(Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "ReviveDeck"));

    public static string Config => Path.Combine(Data, "config.json");
    public static string Certificate => Path.Combine(Data, "deck-cert.pfx");
    public static string LogFile => Path.Combine(Data, "agent.log");

    private static string CreateDir(string dir) { Directory.CreateDirectory(dir); return dir; }
}

internal static class Log
{
    private static readonly object Gate = new();

    public static void Info(string msg) => Write("INFO", msg);
    public static void Warn(string msg) => Write("WARN", msg);
    public static void Error(string msg, Exception? ex = null) => Write("ERROR", ex is null ? msg : $"{msg}: {ex}");

    private static void Write(string level, string msg)
    {
        var line = $"{DateTime.Now:yyyy-MM-dd HH:mm:ss.fff} {level} {msg}{Environment.NewLine}";
        Debug.Write(line);
        lock (Gate)
        {
            try
            {
                var file = new FileInfo(DeckPaths.LogFile);
                if (file.Exists && file.Length > 1_000_000)
                {
                    File.Copy(file.FullName, file.FullName + ".1", overwrite: true);
                    file.Delete();
                }
                File.AppendAllText(DeckPaths.LogFile, line);
            }
            catch { /* logging must never break the agent */ }
        }
    }
}

internal static class Json
{
    public static readonly JsonSerializerOptions Options = new(JsonSerializerDefaults.Web)
    {
        DefaultIgnoreCondition = JsonIgnoreCondition.Never,
        WriteIndented = false,
    };

    public static readonly JsonSerializerOptions Pretty = new(JsonSerializerDefaults.Web) { WriteIndented = true };

    public static byte[] Bytes(object value) => JsonSerializer.SerializeToUtf8Bytes(value, Options);
}

internal static class Shell
{
    public static void OpenUrl(string url)
    {
        try { Process.Start(new ProcessStartInfo(url) { UseShellExecute = true }); }
        catch (Exception ex) { Log.Error("open url", ex); }
    }
}
