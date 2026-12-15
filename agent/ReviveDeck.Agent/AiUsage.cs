using System.Globalization;
using System.Net;
using System.Net.Http.Headers;
using System.Text.Json;

namespace ReviveDeck;

// ====================================================================== other AI tools' usage limits

/// <summary>One AI tool's limits. Found: the tool's sign-in was found on this PC.</summary>
public sealed record AiState(bool Found, string? Plan, List<QuotaItem> Limits, string? Error, long? Updated, string? Source);

/// <summary>
/// Usage limits of other AI tools, read with their own sign-in on this PC (nothing is sent anywhere else):
/// <list type="bullet">
/// <item>Codex (ChatGPT plan): ~/.codex/auth.json → ChatGPT's usage endpoint (the one Codex's /status uses); if that
/// is not reachable, the limits Codex wrote into its newest session log the last time it ran.</item>
/// <item>GitHub Copilot: the Copilot sign-in of the editors (or the GitHub CLI) → GitHub's Copilot quota endpoint.</item>
/// </list>
/// These are not public APIs: they are asked rarely and read defensively.
/// </summary>
public sealed class AiUsage
{
    public AiState Codex { get; private set; } = new(false, null, [], null, null, null);
    public AiState Copilot { get; private set; } = new(false, null, [], null, null, null);
    public event Action? Changed;

    private CancellationTokenSource? _cts;

    public void Start()
    {
        if (_cts is { IsCancellationRequested: false }) return;
        _cts = new CancellationTokenSource();
        _ = Task.Run(() => LoopAsync(_cts.Token));
    }

    public void Stop() => _cts?.Cancel();

    private async Task LoopAsync(CancellationToken ct)
    {
        var n = 0;
        while (!ct.IsCancellationRequested)
        {
            try { await CodexAsync(ct); } catch (OperationCanceledException) when (ct.IsCancellationRequested) { return; } catch (OperationCanceledException) { Log.Warn("codex usage: timeout"); } catch (Exception ex) { Log.Warn($"codex usage: {ex.Message}"); }
            // Copilot changes slowly: every 4th round (12 minutes)
            if (n++ % 4 == 0)
                try { await CopilotAsync(ct); } catch (OperationCanceledException) when (ct.IsCancellationRequested) { return; } catch (OperationCanceledException) { Log.Warn("copilot usage: timeout"); } catch (Exception ex) { Log.Warn($"copilot usage: {ex.Message}"); }
            try { await Task.Delay(TimeSpan.FromMinutes(3), ct); } catch (OperationCanceledException) { return; }
        }
    }

    private static string Home => Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);

    // ------------------------------------------------------------------ Codex

    private static string CodexHome => Environment.GetEnvironmentVariable("CODEX_HOME") is { Length: > 0 } h ? h : Path.Combine(Home, ".codex");

    private async Task CodexAsync(CancellationToken ct)
    {
        var auth = Path.Combine(CodexHome, "auth.json");
        var sessions = Path.Combine(CodexHome, "sessions");
        if (!File.Exists(auth) && !Directory.Exists(sessions))
        {
            SetCodex(new AiState(false, null, [], "not-found", null, null));
            return;
        }
        string? token = null, account = null, plan = null;
        try
        {
            using var doc = JsonDocument.Parse(await File.ReadAllTextAsync(auth, ct));
            if (doc.RootElement.TryGetProperty("tokens", out var t) && t.ValueKind == JsonValueKind.Object)
            {
                token = Str(t, "access_token");
                account = Str(t, "account_id");
            }
        }
        catch (Exception ex) when (ex is not OperationCanceledException) { }

        string? apiError = null;
        if (!string.IsNullOrEmpty(token))
        {
            using var req = new HttpRequestMessage(HttpMethod.Get, "https://chatgpt.com/backend-api/wham/usage");
            req.Headers.Authorization = new AuthenticationHeaderValue("Bearer", token);
            if (!string.IsNullOrEmpty(account)) req.Headers.TryAddWithoutValidation("ChatGPT-Account-Id", account);
            req.Headers.TryAddWithoutValidation("User-Agent", "codex_cli_rs");
            req.Headers.TryAddWithoutValidation("originator", "codex_cli_rs");
            try
            {
                using var res = await Web.Http.SendAsync(req, ct);
                if (res.IsSuccessStatusCode)
                {
                    using var doc = JsonDocument.Parse(await res.Content.ReadAsStringAsync(ct));
                    plan = Str(doc.RootElement, "plan_type");
                    var limits = CodexWindows(doc.RootElement, DateTimeOffset.Now);
                    if (limits.Count > 0)
                    {
                        SetCodex(new AiState(true, plan, limits, null, Now(), "api"));
                        return;
                    }
                    apiError = "unknown-reply";
                }
                else apiError = res.StatusCode == HttpStatusCode.Unauthorized ? "expired" : $"http-{(int)res.StatusCode}";
            }
            catch (HttpRequestException) { apiError = "offline"; }
        }

        // the limits Codex itself wrote the last time it ran
        var fromLog = await CodexFromLogsAsync(sessions, ct);
        if (fromLog is not null) { SetCodex(fromLog with { Plan = plan ?? fromLog.Plan }); return; }
        SetCodex(new AiState(true, plan, [], apiError ?? "no-data", null, null));
    }

    /// <summary>
    /// The usage reply: a "rate_limit" with "primary_window" (5 hours) and "secondary_window" (weekly), each with
    /// "used_percent" and "reset_at" (seconds since 1970) or "reset_after_seconds".
    /// </summary>
    internal static List<QuotaItem> CodexWindows(JsonElement root, DateTimeOffset at)
    {
        var list = new List<QuotaItem>();
        var rl = root.TryGetProperty("rate_limit", out var r) && r.ValueKind == JsonValueKind.Object ? r : root;
        foreach (var (key, fallback) in new[] { ("primary_window", "session"), ("secondary_window", "weekly"), ("primary", "session"), ("secondary", "weekly") })
        {
            if (!rl.TryGetProperty(key, out var w) || w.ValueKind != JsonValueKind.Object) continue;
            var pct = Num(w, "used_percent");
            if (pct is null) continue;
            var minutes = Num(w, "window_minutes") ?? (Num(w, "limit_window_seconds") is { } sec ? sec / 60 : null);
            var kind = minutes is { } m ? (m <= 600 ? "session" : "weekly") : fallback;
            long? reset = Num(w, "reset_at") is { } ra ? (long)(ra * 1000)
                : Num(w, "resets_at") is { } ra2 ? (long)(ra2 * 1000)
                : Num(w, "reset_after_seconds") is { } after ? at.AddSeconds(after).ToUnixTimeMilliseconds()
                : Num(w, "resets_in_seconds") is { } inS ? at.AddSeconds(inS).ToUnixTimeMilliseconds() : null;
            if (list.Any(x => x.Kind == kind)) continue;
            list.Add(new QuotaItem(kind, null, pct.Value, reset));
        }
        return list;
    }

    /// <summary>The newest session log's last "rate_limits" (Codex writes them with each answer).</summary>
    private static async Task<AiState?> CodexFromLogsAsync(string sessions, CancellationToken ct)
    {
        if (!Directory.Exists(sessions)) return null;
        var files = new DirectoryInfo(sessions).EnumerateFiles("*.jsonl", SearchOption.AllDirectories)
            .OrderByDescending(f => f.LastWriteTimeUtc).Take(5);
        foreach (var f in files)
        {
            string[] lines;
            try
            {
                await using var fs = new FileStream(f.FullName, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete);
                using var sr = new StreamReader(fs);
                lines = (await sr.ReadToEndAsync(ct)).Split('\n');
            }
            catch (IOException) { continue; }
            for (var i = lines.Length - 1; i >= 0; i--)
            {
                var line = lines[i];
                if (!line.Contains("rate_limits")) continue;
                try
                {
                    using var doc = JsonDocument.Parse(line);
                    var root = doc.RootElement;
                    var at = DateTimeOffset.TryParse(Str(root, "timestamp"), CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal, out var ts) ? ts : new DateTimeOffset(f.LastWriteTimeUtc);
                    var rl = Find(root, "rate_limits");
                    if (rl is null) continue;
                    var limits = CodexWindows(rl.Value, at);
                    if (limits.Count == 0) continue;
                    return new AiState(true, rl.Value.TryGetProperty("plan_type", out var pt) && pt.ValueKind == JsonValueKind.String ? pt.GetString() : null,
                        limits, null, at.ToUnixTimeMilliseconds(), "log");
                }
                catch (JsonException) { }
            }
        }
        return null;
    }

    private void SetCodex(AiState s)
    {
        if (s.Error != Codex.Error) Log.Info($"codex usage: {(s.Error ?? "ok")}{(s.Source is null ? "" : " (" + s.Source + ")")}");
        Codex = s;
        Changed?.Invoke();
    }

    // ------------------------------------------------------------------ GitHub Copilot

    private static IEnumerable<string> CopilotTokens()
    {
        var local = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
        var roaming = Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData);
        // the editors' Copilot sign-in (JetBrains, Visual Studio, Neovim...), then the GitHub CLI's
        foreach (var file in new[] { Path.Combine(local, "github-copilot", "apps.json"), Path.Combine(local, "github-copilot", "hosts.json"),
                     Path.Combine(Home, ".config", "github-copilot", "apps.json"), Path.Combine(Home, ".config", "github-copilot", "hosts.json") })
        {
            if (!File.Exists(file)) continue;
            string? token = null;
            try
            {
                using var doc = JsonDocument.Parse(File.ReadAllText(file));
                foreach (var p in doc.RootElement.EnumerateObject())
                    if (p.Name.StartsWith("github.com") && p.Value.ValueKind == JsonValueKind.Object && Str(p.Value, "oauth_token") is { Length: > 0 } t) { token = t; break; }
            }
            catch (Exception) { }
            if (token is not null) yield return token;
        }
        var gh = Path.Combine(roaming, "GitHub CLI", "hosts.yml");
        if (File.Exists(gh))
        {
            string? token = null;
            try
            {
                foreach (var line in File.ReadAllLines(gh))
                {
                    var t = line.Trim();
                    if (t.StartsWith("oauth_token:")) { token = t["oauth_token:".Length..].Trim(); break; }
                }
            }
            catch (Exception) { }
            if (!string.IsNullOrEmpty(token)) yield return token;
        }
    }

    private async Task CopilotAsync(CancellationToken ct)
    {
        var tokens = CopilotTokens().Distinct().ToList();
        if (tokens.Count == 0) { SetCopilot(new AiState(false, null, [], "not-found", null, null)); return; }
        string? error = null;
        foreach (var token in tokens)
        {
            using var req = new HttpRequestMessage(HttpMethod.Get, "https://api.github.com/copilot_internal/user");
            req.Headers.Authorization = new AuthenticationHeaderValue("token", token);
            req.Headers.TryAddWithoutValidation("User-Agent", "ReviveDeck");
            req.Headers.TryAddWithoutValidation("Editor-Version", "vscode/1.99.0");
            req.Headers.TryAddWithoutValidation("Accept", "application/json");
            try
            {
                using var res = await Web.Http.SendAsync(req, ct);
                if (!res.IsSuccessStatusCode) { error = res.StatusCode == HttpStatusCode.Unauthorized ? "expired" : $"http-{(int)res.StatusCode}"; continue; }
                using var doc = JsonDocument.Parse(await res.Content.ReadAsStringAsync(ct));
                var root = doc.RootElement;
                var plan = Str(root, "copilot_plan") ?? Str(root, "access_type_sku");
                long? reset = DateTimeOffset.TryParse(Str(root, "quota_reset_date") ?? Str(root, "quota_reset_date_utc"), CultureInfo.InvariantCulture,
                    DateTimeStyles.AssumeUniversal, out var rd) ? rd.ToUnixTimeMilliseconds() : null;
                var limits = new List<QuotaItem>();
                if (root.TryGetProperty("quota_snapshots", out var qs) && qs.ValueKind == JsonValueKind.Object)
                {
                    foreach (var (key, kind) in new[] { ("premium_interactions", "premium"), ("chat", "chat"), ("completions", "completions") })
                    {
                        if (!qs.TryGetProperty(key, out var q) || q.ValueKind != JsonValueKind.Object) continue;
                        if (q.TryGetProperty("unlimited", out var u) && u.ValueKind == JsonValueKind.True) continue;
                        var left = Num(q, "percent_remaining");
                        if (left is null) continue;
                        limits.Add(new QuotaItem(kind, null, Math.Clamp(100 - left.Value, 0, 100), reset));
                    }
                }
                SetCopilot(new AiState(true, plan, limits, limits.Count == 0 ? "unlimited" : null, Now(), "api"));
                return;
            }
            catch (HttpRequestException) { error = "offline"; }
        }
        SetCopilot(new AiState(true, null, [], error, null, null));
    }

    private void SetCopilot(AiState s)
    {
        if (s.Error != Copilot.Error) Log.Info($"copilot usage: {s.Error ?? "ok"}");
        Copilot = s;
        Changed?.Invoke();
    }

    // ------------------------------------------------------------------ JSON helpers

    private static long Now() => DateTimeOffset.Now.ToUnixTimeMilliseconds();

    private static JsonElement? Find(JsonElement e, string name)
    {
        if (e.ValueKind == JsonValueKind.Object)
        {
            foreach (var p in e.EnumerateObject())
            {
                if (p.Name == name && p.Value.ValueKind == JsonValueKind.Object) return p.Value;
                if (Find(p.Value, name) is { } f) return f;
            }
        }
        else if (e.ValueKind == JsonValueKind.Array)
            foreach (var x in e.EnumerateArray()) if (Find(x, name) is { } f) return f;
        return null;
    }

    private static string? Str(JsonElement e, string n) => e.ValueKind == JsonValueKind.Object && e.TryGetProperty(n, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString() : null;
    private static double? Num(JsonElement e, string n) => e.ValueKind == JsonValueKind.Object && e.TryGetProperty(n, out var v) && v.ValueKind == JsonValueKind.Number ? v.GetDouble() : null;
}
