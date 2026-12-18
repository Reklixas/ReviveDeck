using System.Diagnostics;
using System.Reflection;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace ReviveDeck;

/// <summary>What the settings page and the tray show about updates.</summary>
public sealed record UpdateState(
    string Current, string? Latest, string? Notes, string? Url, bool Available,
    string Status, int Progress, string? Error, string? ApkVersion, long? Checked);

/// <summary>
/// Updates over the internet from the project's GitHub Releases:
/// the PC app asks GitHub for the newest release, offers it, and on "Güncelle" downloads the new exe, checks it,
/// starts it and closes itself. The tablet app for this PC version (the .apk of the same release, or one built next to
/// the exe) is kept here and handed to paired tablets over their own pinned connection, so tablets never need
/// a cable or an internet connection of their own.
/// </summary>
public sealed class Updater
{
    /// <summary>"owner/repo" whose Releases are checked (set in the project file, built into the exe).</summary>
    public static readonly string Repo =
        typeof(Updater).Assembly.GetCustomAttributes<AssemblyMetadataAttribute>().FirstOrDefault(a => a.Key == "Repo")?.Value?.Trim() ?? "";

    public static bool Configured => Repo.Contains('/');

    public UpdateState State { get; private set; } = new(Program.Version, null, null, null, false, "idle", 0, null, null, null);
    public event Action? Changed;
    /// <summary>A newer PC version was found (once per version): the tray shows a balloon.</summary>
    public event Action<string>? Found;
    /// <summary>The tablet app for this version is ready to hand out.</summary>
    public event Action? ApkReady;

    /// <summary>The .apk tablets get, and its version (null when there is none).</summary>
    public string? ApkPath { get; private set; }
    public string? ApkVersion { get; private set; }

    private string? _exeUrl, _exeDigest;
    private long _exeSize;
    private string? _announced;
    private int _installing;
    private CancellationTokenSource? _cts;
    private readonly SemaphoreSlim _gate = new(1, 1);
    private static readonly TimeSpan Every = TimeSpan.FromHours(6);
    private static string Dir => Directory.CreateDirectory(Path.Combine(DeckPaths.Data, "updates")).FullName;

    public void Start()
    {
        _cts = new CancellationTokenSource();
        var ct = _cts.Token;
        FindLocalApk();
        _ = Task.Run(async () =>
        {
            try { await Task.Delay(TimeSpan.FromSeconds(20), ct); } catch { return; } // let the app settle first
            while (!ct.IsCancellationRequested)
            {
                await CheckAsync(ct);
                try { await Task.Delay(Every, ct); } catch { return; }
            }
        }, ct);
    }

    public void Stop() => _cts?.Cancel();

    /// <summary>Asks GitHub now (the settings page's "Güncellemeleri denetle").</summary>
    public async Task CheckAsync(CancellationToken ct)
    {
        if (!Configured) { Set(State with { Status = "off", Error = null }); return; }
        await _gate.WaitAsync(ct); // a second ask waits for the running one instead of answering with stale state
        try
        {
            Set(State with { Status = "checking", Error = null });
            using var latest = await GetJsonAsync($"https://api.github.com/repos/{Repo}/releases/latest", ct);
            if (latest is null)
            {
                Set(State with { Status = "idle", Error = Token() is null ? "Sürüm bulunamadı (gizli depo: GitHub girişi gerekli)" : "GitHub'da sürüm bulunamadı", Checked = Now() });
                return;
            }
            var root = latest.RootElement;
            var tag = Str(root, "tag_name") ?? "";
            var ver = tag.TrimStart('v', 'V');
            var newer = Compare(ver, Program.Version) > 0;
            _exeUrl = null; _exeDigest = null; _exeSize = 0;
            foreach (var a in Assets(root))
                if (Str(a, "name") is { } n && n.EndsWith(".exe", StringComparison.OrdinalIgnoreCase))
                {
                    _exeUrl = AssetUrl(a);
                    _exeDigest = Str(a, "digest");
                    _exeSize = a.TryGetProperty("size", out var s) && s.TryGetInt64(out var sz) ? sz : 0;
                    break;
                }
            Set(State with
            {
                Latest = ver, Notes = Trim(Str(root, "body")), Url = Str(root, "html_url"),
                Available = newer && _exeUrl is not null, Status = "idle", Checked = Now(),
            });
            if (newer && _exeUrl is not null && _announced != ver) { _announced = ver; Found?.Invoke(ver); }

            // the tablet app that goes with this PC version
            if (ApkVersion is null || Compare(ApkVersion, Program.Version) < 0)
            {
                using var mine = ver == Program.Version ? null : await GetJsonAsync($"https://api.github.com/repos/{Repo}/releases/tags/v{Program.Version}", ct);
                await FetchApkAsync((mine ?? latest).RootElement, ct);
            }
        }
        catch (OperationCanceledException) when (ct.IsCancellationRequested) { }
        catch (Exception ex)
        {
            Log.Warn($"update check: {ex.Message}");
            Set(State with { Status = "idle", Error = "GitHub'a ulaşılamadı: " + ex.Message, Checked = Now() });
        }
        finally { _gate.Release(); }
    }

    /// <summary>Downloads the new exe, checks it, then hands over to it: this copy closes, the new one starts.</summary>
    public async Task<bool> InstallAsync(Action exitApp)
    {
        if (_exeUrl is null || !State.Available) return false;
        if (Interlocked.Exchange(ref _installing, 1) == 1) return false;
        try
        {
            var ver = State.Latest!;
            var file = Path.Combine(Dir, $"ReviveDeck-v{ver}.exe");
            Set(State with { Status = "downloading", Progress = 0, Error = null });
            await DownloadAsync(_exeUrl, file, _exeSize, _exeDigest, p => Set(State with { Progress = p }), CancellationToken.None);

            // the new exe goes where this one is (named for its version, like the build does), or into the user's
            // own programs folder when this one sits somewhere Windows does not let us write
            var here = Environment.ProcessPath ?? throw new InvalidOperationException("no exe path");
            var folder = Path.GetDirectoryName(here)!;
            if (!CanWrite(folder)) folder = Directory.CreateDirectory(Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Programs", "ReviveDeck")).FullName;
            var target = Path.Combine(folder, $"ReviveDeck-v{ver}.exe");

            // a small script waits for this copy to close, puts the new exe in place, starts it, removes the old one
            var script = Path.Combine(Dir, "update.cmd");
            var oldDelete = string.Equals(here, target, StringComparison.OrdinalIgnoreCase) ? "" : $"del /f /q \"{here}\" >nul 2>nul";
            File.WriteAllText(script, string.Join("\r\n",
                "@echo off",
                "chcp 65001 >nul",
                $":wait",
                $"tasklist /fi \"PID eq {Environment.ProcessId}\" 2>nul | find \"{Environment.ProcessId}\" >nul && (timeout /t 1 /nobreak >nul & goto wait)",
                $"copy /y \"{file}\" \"{target}\" >nul || (timeout /t 2 /nobreak >nul & copy /y \"{file}\" \"{target}\" >nul)",
                $"start \"\" \"{target}\" --updated",
                oldDelete,
                $"del /f /q \"{file}\" >nul 2>nul",
                "(goto) 2>nul & del \"%~f0\""), new UTF8Encoding(false));
            Process.Start(new ProcessStartInfo("cmd.exe", $"/c \"{script}\"")
            {
                UseShellExecute = false, CreateNoWindow = true, WindowStyle = ProcessWindowStyle.Hidden, WorkingDirectory = Dir,
            });
            Log.Info($"update: handing over to v{ver} ({target})");
            Set(State with { Status = "restarting", Progress = 100 });
            await Task.Delay(600);
            exitApp();
            return true;
        }
        catch (Exception ex)
        {
            Log.Error("update install", ex);
            Set(State with { Status = "idle", Error = "Güncelleme indirilemedi: " + ex.Message });
            Interlocked.Exchange(ref _installing, 0);
            return false;
        }
    }

    // ------------------------------------------------------------------ the tablet app

    /// <summary>An .apk of this version built next to the exe (build-apk.bat puts both in dist) counts too.</summary>
    private void FindLocalApk()
    {
        try
        {
            var name = $"ReviveDeck-v{Program.Version}.apk";
            foreach (var dir in new[] { Path.GetDirectoryName(Environment.ProcessPath) ?? "", Dir })
            {
                var f = Path.Combine(dir, name);
                if (dir.Length > 0 && File.Exists(f)) { UseApk(f, Program.Version); return; }
            }
        }
        catch (Exception ex) { Log.Warn($"update apk: {ex.Message}"); }
    }

    private async Task FetchApkAsync(JsonElement release, CancellationToken ct)
    {
        var ver = (Str(release, "tag_name") ?? "").TrimStart('v', 'V');
        if (ver.Length == 0 || Compare(ver, Program.Version) > 0) return; // never hand out a tablet app newer than this PC app
        if (ApkVersion is not null && Compare(ApkVersion, ver) >= 0) return;
        foreach (var a in Assets(release))
        {
            if (Str(a, "name") is not { } n || !n.EndsWith(".apk", StringComparison.OrdinalIgnoreCase)) continue;
            var file = Path.Combine(Dir, $"ReviveDeck-v{ver}.apk");
            if (!File.Exists(file))
            {
                var size = a.TryGetProperty("size", out var s) && s.TryGetInt64(out var sz) ? sz : 0;
                await DownloadAsync(AssetUrl(a)!, file, size, Str(a, "digest"), null, ct);
            }
            UseApk(file, ver);
            return;
        }
    }

    private void UseApk(string file, string ver)
    {
        ApkPath = file;
        ApkVersion = ver;
        Log.Info($"update: tablet app v{ver} ready ({file})");
        Set(State with { ApkVersion = ver });
        ApkReady?.Invoke();
        // older tablet apps left from earlier versions
        try
        {
            foreach (var old in Directory.GetFiles(Dir, "ReviveDeck-v*.apk"))
                if (!string.Equals(old, file, StringComparison.OrdinalIgnoreCase)) File.Delete(old);
        }
        catch { }
    }

    // ------------------------------------------------------------------ helpers

    private static string? _token;
    private static long _tokenAt;

    /// <summary>
    /// A GitHub token for a private repo: GH_TOKEN / GITHUB_TOKEN, else the signed-in GitHub CLI ("gh auth token").
    /// It stays on this PC and is sent only to api.github.com. Looked up again every 10 minutes.
    /// </summary>
    private static string? Token()
    {
        if (Environment.TickCount64 - _tokenAt < 600_000 && _tokenAt != 0) return _token;
        _tokenAt = Environment.TickCount64;
        _token = Environment.GetEnvironmentVariable("GH_TOKEN") is { Length: > 0 } e1 ? e1
            : Environment.GetEnvironmentVariable("GITHUB_TOKEN") is { Length: > 0 } e2 ? e2 : null;
        if (_token is null)
            try
            {
                using var p = Process.Start(new ProcessStartInfo("gh", "auth token")
                {
                    UseShellExecute = false, CreateNoWindow = true, RedirectStandardOutput = true, RedirectStandardError = true,
                });
                if (p is not null)
                {
                    var t = p.StandardOutput.ReadToEnd().Trim();
                    if (p.WaitForExit(5000) && p.ExitCode == 0 && t.Length > 0) _token = t;
                }
            }
            catch { } // no GitHub CLI: public repos still work
        return _token;
    }

    /// <summary>With a token, the API url (works for private repos); without, the public download link.</summary>
    private static string? AssetUrl(JsonElement asset) =>
        Token() is not null && Str(asset, "url") is { } api ? api : Str(asset, "browser_download_url");

    private static void Auth(HttpRequestMessage req)
    {
        if (req.RequestUri?.Host == "api.github.com" && Token() is { } t) req.Headers.Authorization = new("Bearer", t);
        req.Headers.CacheControl = new() { NoCache = true }; // always the live release, never a cached answer
    }

    private static async Task<JsonDocument?> GetJsonAsync(string url, CancellationToken ct)
    {
        using var req = new HttpRequestMessage(HttpMethod.Get, url);
        req.Headers.Accept.ParseAdd("application/vnd.github+json");
        Auth(req);
        using var res = await Web.Http.SendAsync(req, ct);
        if (res.StatusCode == System.Net.HttpStatusCode.NotFound) return null; // no release yet
        res.EnsureSuccessStatusCode();
        await using var s = await res.Content.ReadAsStreamAsync(ct);
        return await JsonDocument.ParseAsync(s, cancellationToken: ct);
    }

    /// <summary>Downloads to a temporary name, checks the size and GitHub's SHA-256, then moves it into place.</summary>
    private static async Task DownloadAsync(string url, string file, long size, string? digest, Action<int>? progress, CancellationToken ct)
    {
        var part = file + ".part";
        using (var cts = CancellationTokenSource.CreateLinkedTokenSource(ct))
        {
            cts.CancelAfter(TimeSpan.FromMinutes(15));
            using var req = new HttpRequestMessage(HttpMethod.Get, url);
            req.Headers.Accept.ParseAdd("application/octet-stream"); // the API asset url answers with the file itself
            Auth(req); // .NET drops the token on the redirect to the file host
            using var res = await Web.Http.SendAsync(req, HttpCompletionOption.ResponseHeadersRead, cts.Token);
            res.EnsureSuccessStatusCode();
            var total = res.Content.Headers.ContentLength ?? size;
            await using var src = await res.Content.ReadAsStreamAsync(cts.Token);
            await using var dst = File.Create(part);
            using var sha = IncrementalHash.CreateHash(HashAlgorithmName.SHA256);
            var buf = new byte[81920];
            long got = 0;
            int last = -1, n;
            while ((n = await src.ReadAsync(buf, cts.Token)) > 0)
            {
                await dst.WriteAsync(buf.AsMemory(0, n), cts.Token);
                sha.AppendData(buf, 0, n);
                got += n;
                var p = total > 0 ? (int)(got * 100 / total) : 0;
                if (p != last) { last = p; progress?.Invoke(p); }
            }
            if (size > 0 && got != size) throw new IOException("eksik indirildi");
            if (digest is { } d && d.StartsWith("sha256:", StringComparison.OrdinalIgnoreCase)
                && !Convert.ToHexString(sha.GetHashAndReset()).Equals(d[7..], StringComparison.OrdinalIgnoreCase))
                throw new IOException("dosya doğrulanamadı");
        }
        File.Move(part, file, overwrite: true);
    }

    private static bool CanWrite(string folder)
    {
        try
        {
            var probe = Path.Combine(folder, ".rd-write-test");
            File.WriteAllText(probe, "");
            File.Delete(probe);
            return true;
        }
        catch { return false; }
    }

    /// <summary>"0.10.2" vs "0.9.7" by number.</summary>
    public static int Compare(string? a, string? b)
    {
        static int[] Parts(string? v) => (v ?? "").Split('.', '-', '+').Take(3).Select(x => int.TryParse(x, out var i) ? i : 0).Concat(new[] { 0, 0, 0 }).Take(3).ToArray();
        var (x, y) = (Parts(a), Parts(b));
        for (var i = 0; i < 3; i++) if (x[i] != y[i]) return x[i].CompareTo(y[i]);
        return 0;
    }

    private static IEnumerable<JsonElement> Assets(JsonElement release) =>
        release.TryGetProperty("assets", out var a) && a.ValueKind == JsonValueKind.Array ? a.EnumerateArray().ToArray() : Array.Empty<JsonElement>();

    private static string? Str(JsonElement e, string name) =>
        e.ValueKind == JsonValueKind.Object && e.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString() : null;

    private static string? Trim(string? notes) => notes is null ? null : notes.Length > 1500 ? notes[..1500] + "…" : notes;

    private static long Now() => DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();

    private void Set(UpdateState s) { State = s; Changed?.Invoke(); }
}
