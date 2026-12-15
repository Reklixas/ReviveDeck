using System.Globalization;
using System.Net;
using System.Net.Http.Headers;
using System.Text;
using System.Text.Json;

namespace ReviveDeck;

/// <summary>Shared HTTP client for the agent's own lookups (Claude usage, weather, sports, updates).</summary>
internal static class Web
{
    public static readonly HttpClient Http = new(new SocketsHttpHandler
    {
        PooledConnectionLifetime = TimeSpan.FromMinutes(10),
        AutomaticDecompression = DecompressionMethods.All,
    })
    {
        Timeout = TimeSpan.FromSeconds(20),
        DefaultRequestHeaders = { { "User-Agent", $"ReviveDeck/{Program.Version}" } },
    };
}

// ====================================================================== Claude usage

public sealed record QuotaItem(string Kind, string? Model, double Percent, long? ResetsAt);
public sealed record ClaudeState(bool SignedIn, string? Plan, List<QuotaItem> Limits, string? Error, long? Updated);

/// <summary>
/// Claude Code's usage limits (5-hour session, weekly), read with Claude Code's own sign-in from
/// %USERPROFILE%\.claude\.credentials.json. This is the endpoint Claude Code's /usage uses; it is not a public API,
/// so it is asked at most every 3 minutes and its answer is read defensively.
/// </summary>
public sealed class ClaudeQuota
{
    public ClaudeState State { get; private set; } = new(false, null, [], null, null);
    public event Action? Changed;

    private CancellationTokenSource? _cts;
    private static readonly TimeSpan Every = TimeSpan.FromMinutes(3);

    public static string CredentialsPath =>
        Path.Combine(Environment.GetEnvironmentVariable("CLAUDE_CONFIG_DIR") is { Length: > 0 } dir ? dir
            : Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), ".claude"), ".credentials.json");

    public void Start()
    {
        if (_cts is { IsCancellationRequested: false }) return;
        _cts = new CancellationTokenSource();
        _ = Task.Run(() => LoopAsync(_cts.Token));
    }

    public void Stop() => _cts?.Cancel();

    private async Task LoopAsync(CancellationToken ct)
    {
        while (!ct.IsCancellationRequested)
        {
            var wait = Every;
            try { wait = await TickAsync(ct) ?? Every; }
            catch (OperationCanceledException) when (ct.IsCancellationRequested) { return; }
            catch (OperationCanceledException) { Log.Warn("claude usage: no answer in time (timeout), trying again in a minute"); Set(Keep(State.Plan, "offline")); wait = TimeSpan.FromMinutes(1); }
            catch (Exception ex) { Log.Warn($"claude usage: {ex.Message}"); }
            try { await Task.Delay(wait, ct); } catch (OperationCanceledException) { return; }
        }
    }

    /// <returns>How long to wait before the next request when Anthropic asked for more.</returns>
    private async Task<TimeSpan?> TickAsync(CancellationToken ct)
    {
        string? token = null, plan = null;
        try
        {
            if (File.Exists(CredentialsPath))
            {
                using var creds = JsonDocument.Parse(await File.ReadAllTextAsync(CredentialsPath, ct));
                if (creds.RootElement.TryGetProperty("claudeAiOauth", out var o) && o.ValueKind == JsonValueKind.Object)
                {
                    token = Str(o, "accessToken");
                    plan = Str(o, "subscriptionType");
                }
            }
        }
        catch (Exception ex) { Log.Warn($"claude credentials: {ex.Message}"); }

        if (string.IsNullOrEmpty(token))
        {
            Set(new ClaudeState(false, null, [], "no-signin", null));
            return null;
        }

        using var req = new HttpRequestMessage(HttpMethod.Get, "https://api.anthropic.com/api/oauth/usage");
        req.Headers.Authorization = new AuthenticationHeaderValue("Bearer", token);
        req.Headers.Add("anthropic-beta", "oauth-2025-04-20");
        HttpResponseMessage res;
        try { res = await Web.Http.SendAsync(req, ct); }
        catch (HttpRequestException) { Set(Keep(plan, "offline")); return TimeSpan.FromMinutes(1); }
        using (res)
        {
            if (res.StatusCode is HttpStatusCode.TooManyRequests or HttpStatusCode.ServiceUnavailable)
                return res.Headers.RetryAfter?.Delta is { } d && d > Every ? d : TimeSpan.FromMinutes(5);
            if (res.StatusCode == HttpStatusCode.Unauthorized)
            {
                // The sign-in expired. Claude Code renews it when it runs; while it is closed we renew it ourselves
                // (with Claude Code's own refresh token, written back to its file) and ask again at once.
                if (await RefreshAsync(ct)) return TimeSpan.FromSeconds(2);
                Set(Keep(plan, "expired"));
                return null;
            }
            if (!res.IsSuccessStatusCode) { Set(Keep(plan, $"http-{(int)res.StatusCode}")); return null; }

            var body = await res.Content.ReadAsStringAsync(ct);
            var limits = new List<QuotaItem>();
            try
            {
                using var doc = JsonDocument.Parse(body);
                limits = Parse(doc.RootElement);
            }
            catch (JsonException) { }
            if (limits.Count == 0) Log.Warn($"claude usage: unknown reply: {(body.Length > 300 ? body[..300] : body)}");
            Set(limits.Count == 0
                ? Keep(plan, "unknown-reply")
                : new ClaudeState(true, plan, limits, null, DateTimeOffset.Now.ToUnixTimeMilliseconds()));
            return null;
        }
    }

    private DateTime _lastRefresh;

    /// <summary>
    /// Is Claude Code (the command-line tool) running? The Claude desktop app is also "claude.exe", so it is told
    /// apart by where it is installed (AnthropicClaude folder or the Microsoft Store's WindowsApps).
    /// </summary>
    private static bool ClaudeCodeRunning()
    {
        foreach (var p in System.Diagnostics.Process.GetProcessesByName("claude"))
        {
            try
            {
                var path = p.MainModule?.FileName ?? "";
                if (path.Contains("AnthropicClaude", StringComparison.OrdinalIgnoreCase) || path.Contains("WindowsApps", StringComparison.OrdinalIgnoreCase)
                    || path.Contains("\\Programs\\Claude\\", StringComparison.OrdinalIgnoreCase)) continue;
                return true;
            }
            catch { /* no access: not ours to judge, skip it */ }
            finally { p.Dispose(); }
        }
        return false;
    }

    /// <summary>
    /// Renews Claude Code's sign-in with its refresh token and saves the new tokens into its own file, exactly where
    /// Claude Code keeps them, so Claude Code goes on using them. Only while Claude Code is not running (it renews by
    /// itself then) and at most every 10 minutes. Nothing changes in the file if anything goes wrong.
    /// </summary>
    private async Task<bool> RefreshAsync(CancellationToken ct)
    {
        if (DateTime.UtcNow - _lastRefresh < TimeSpan.FromMinutes(10)) return false;
        _lastRefresh = DateTime.UtcNow;
        try
        {
            if (ClaudeCodeRunning()) { Log.Info("claude usage: sign-in expired; Claude Code is running and will renew it"); return false; }
            var path = CredentialsPath;
            var text = await File.ReadAllTextAsync(path, ct);
            var root = System.Text.Json.Nodes.JsonNode.Parse(text) as System.Text.Json.Nodes.JsonObject;
            var oauth = root?["claudeAiOauth"] as System.Text.Json.Nodes.JsonObject;
            var refresh = oauth?["refreshToken"]?.GetValue<string>();
            if (oauth is null || string.IsNullOrEmpty(refresh)) return false;

            var body = JsonSerializer.Serialize(new
            {
                grant_type = "refresh_token",
                refresh_token = refresh,
                client_id = "9d1c250a-e61b-44d9-88ed-5944d1962f5e", // Claude Code's public client id
            });
            string? reply = null;
            // Claude Code's token address (it moved once; both are tried)
            foreach (var url in new[] { "https://console.anthropic.com/v1/oauth/token", "https://platform.claude.com/v1/oauth/token" })
            {
                try
                {
                    using var req = new HttpRequestMessage(HttpMethod.Post, url) { Content = new StringContent(body, System.Text.Encoding.UTF8, "application/json") };
                    using var res = await Web.Http.SendAsync(req, ct);
                    if (res.IsSuccessStatusCode) { reply = await res.Content.ReadAsStringAsync(ct); break; }
                    Log.Warn($"claude sign-in renewal: {url} http {(int)res.StatusCode}");
                }
                catch (Exception ex) when (ex is HttpRequestException || (ex is OperationCanceledException && !ct.IsCancellationRequested))
                {
                    Log.Warn($"claude sign-in renewal: {url} {ex.Message}");
                }
            }
            if (reply is null) return false;
            using var doc = JsonDocument.Parse(reply);
            var access = Str(doc.RootElement, "access_token");
            if (string.IsNullOrEmpty(access)) return false;
            var newRefresh = Str(doc.RootElement, "refresh_token") ?? refresh;
            var expiresIn = Num(doc.RootElement, "expires_in") ?? 28800;

            // the file again, just before writing: if Claude Code changed it meanwhile, keep its version
            if (await File.ReadAllTextAsync(path, ct) != text) return true;
            oauth["accessToken"] = access;
            oauth["refreshToken"] = newRefresh;
            oauth["expiresAt"] = DateTimeOffset.UtcNow.AddSeconds(expiresIn).ToUnixTimeMilliseconds();
            var tmp = path + ".revivedeck.tmp";
            await File.WriteAllTextAsync(tmp, root!.ToJsonString(), ct);
            File.Move(tmp, path, overwrite: true);
            Log.Info("claude sign-in renewed (Claude Code was closed)");
            return true;
        }
        catch (Exception ex) when (ex is not OperationCanceledException)
        {
            Log.Warn($"claude sign-in renewal: {ex.Message}");
            return false;
        }
    }

    /// <summary>Two reply shapes are known: a "limits" array (newer) and five_hour / seven_day objects (older).</summary>
    internal static List<QuotaItem> Parse(JsonElement root)
    {
        var list = new List<QuotaItem>();
        if (root.ValueKind != JsonValueKind.Object) return list;
        if (root.TryGetProperty("limits", out var arr) && arr.ValueKind == JsonValueKind.Array)
        {
            foreach (var l in arr.EnumerateArray())
            {
                if (l.ValueKind != JsonValueKind.Object) continue;
                var kind = Str(l, "kind") ?? "limit";
                string? model = null;
                if (l.TryGetProperty("scope", out var sc) && sc.ValueKind == JsonValueKind.Object
                    && sc.TryGetProperty("model", out var m) && m.ValueKind == JsonValueKind.Object)
                    model = Str(m, "display_name");
                list.Add(new QuotaItem(kind switch { "session" => "session", "weekly_all" => "weekly", "weekly_scoped" => "weekly", _ => kind },
                    model, Num(l, "percent") ?? 0, Time(Str(l, "resets_at"))));
            }
        }
        if (list.Count == 0)
        {
            foreach (var (key, kind, model) in new[] { ("five_hour", "session", (string?)null), ("seven_day", "weekly", null), ("seven_day_opus", "weekly", "Opus") })
                if (root.TryGetProperty(key, out var o) && o.ValueKind == JsonValueKind.Object)
                    list.Add(new QuotaItem(kind, model, Num(o, "utilization") ?? 0, Time(Str(o, "resets_at"))));
        }
        return list;
    }

    private ClaudeState Keep(string? plan, string error) =>
        State.Limits.Count > 0 ? State with { Plan = plan, Error = error } : new ClaudeState(true, plan, [], error, null);

    private void Set(ClaudeState s)
    {
        // a change of state goes to the log, so a missing card can be explained
        if (s.Error != State.Error || s.SignedIn != State.SignedIn)
            Log.Info($"claude usage: {(s.Error ?? "ok")}{(s.Error == "no-signin" ? " (" + CredentialsPath + " not found or without a sign-in)" : "")}");
        State = s;
        Changed?.Invoke();
    }

    private static string? Str(JsonElement e, string n) => e.TryGetProperty(n, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString() : null;
    private static double? Num(JsonElement e, string n) => e.TryGetProperty(n, out var v) && v.ValueKind == JsonValueKind.Number ? v.GetDouble() : null;
    private static long? Time(string? iso) =>
        DateTimeOffset.TryParse(iso, CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal, out var t) ? t.ToUnixTimeMilliseconds() : null;
}

// ====================================================================== weather

public sealed record WeatherDay(long Date, double Max, double Min, int Code, long Sunrise, long Sunset);
public sealed record WeatherState(string City, double Temp, int Code, bool IsDay, double Wind, List<WeatherDay> Days, long Updated);

/// <summary>
/// Open-Meteo (no key). Fetched here and sent to the tablet, because Android 4.x no longer trusts today's web
/// certificates and could not ask itself.
/// </summary>
/// <summary>A place to show the weather for, as offered by the place search.</summary>
public sealed record Place(string Label, string Detail, double Lat, double Lon);

public sealed class WeatherService
{
    /// <summary>
    /// Places for a search: cities from Open-Meteo, plus districts and neighbourhoods from OpenStreetMap
    /// ("Buca", "Buca, İzmir", "Alsancak İzmir"). Words after a comma narrow the list to that province.
    /// </summary>
    public static async Task<List<Place>> SearchAsync(string query, CancellationToken ct)
    {
        var q = query.Trim();
        var result = new List<Place>();
        if (q.Length < 2) return result;
        var parts = q.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries);
        var tr = CultureInfo.GetCultureInfo("tr-TR");
        bool Narrow(string detail) => parts.Skip(1).All(p => tr.CompareInfo.IndexOf(detail, p, CompareOptions.IgnoreCase | CompareOptions.IgnoreNonSpace) >= 0);

        try
        {
            var url = "https://geocoding-api.open-meteo.com/v1/search?count=10&language=tr&name=" + Uri.EscapeDataString(parts.Length > 0 ? parts[0] : q);
            using var geo = JsonDocument.Parse(await Web.Http.GetStringAsync(url, ct));
            if (geo.RootElement.TryGetProperty("results", out var results))
                foreach (var r in results.EnumerateArray())
                {
                    string S(string k) => r.TryGetProperty(k, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString() ?? "" : "";
                    var name = S("name");
                    var detail = string.Join(", ", new[] { S("admin2"), S("admin1"), S("country") }.Where(x => x.Length > 0 && x != name).Distinct());
                    if (!Narrow(name + ", " + detail)) continue;
                    result.Add(new Place(name, detail, r.GetProperty("latitude").GetDouble(), r.GetProperty("longitude").GetDouble()));
                }
        }
        catch (OperationCanceledException) { throw; }
        catch (Exception ex) { Log.Warn($"place search (open-meteo): {ex.Message}"); }

        try
        {
            // OpenStreetMap knows districts and neighbourhoods; its rules ask for a real User-Agent and few requests
            var url = "https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&limit=8&accept-language=tr&q=" + Uri.EscapeDataString(q);
            using var req = new HttpRequestMessage(HttpMethod.Get, url);
            req.Headers.UserAgent.ParseAdd($"ReviveDeck/{Program.Version} (+https://github.com/)");
            using var res = await Web.Http.SendAsync(req, ct);
            if (res.IsSuccessStatusCode)
            {
                using var doc = JsonDocument.Parse(await res.Content.ReadAsStringAsync(ct));
                foreach (var r in doc.RootElement.EnumerateArray())
                {
                    if (!double.TryParse(r.GetProperty("lat").GetString(), NumberStyles.Float, CultureInfo.InvariantCulture, out var lat)) continue;
                    if (!double.TryParse(r.GetProperty("lon").GetString(), NumberStyles.Float, CultureInfo.InvariantCulture, out var lon)) continue;
                    var a = r.TryGetProperty("address", out var ad) ? ad : default;
                    string A(string k) => a.ValueKind == JsonValueKind.Object && a.TryGetProperty(k, out var v) ? v.GetString() ?? "" : "";
                    var name = r.TryGetProperty("name", out var n) && n.GetString() is { Length: > 0 } nm ? nm : (r.GetProperty("display_name").GetString() ?? q).Split(',')[0];
                    var detail = string.Join(", ", new[] { A("suburb"), A("town"), A("city_district"), A("county"), A("city"), A("province"), A("state"), A("country") }
                        .Where(x => x.Length > 0 && x != name).Distinct());
                    if (result.Any(p => Math.Abs(p.Lat - lat) < 0.02 && Math.Abs(p.Lon - lon) < 0.02 && p.Label == name)) continue;
                    result.Add(new Place(name, detail, lat, lon));
                }
            }
        }
        catch (OperationCanceledException) { throw; }
        catch (Exception ex) { Log.Warn($"place search (osm): {ex.Message}"); }
        return result.Take(12).ToList();
    }

    private readonly SettingsStore _config;
    private CancellationTokenSource? _cts;
    private readonly SemaphoreSlim _nudge = new(0);

    public WeatherState? State { get; private set; }
    public string? Error { get; private set; }
    public event Action? Changed;

    public WeatherService(SettingsStore config) => _config = config;

    public void Start()
    {
        _cts = new CancellationTokenSource();
        _ = Task.Run(() => LoopAsync(_cts.Token));
    }

    public void Stop() => _cts?.Cancel();

    /// <summary>The city changed on the settings page: look it up now.</summary>
    public void Refresh() => _nudge.Release();

    private async Task LoopAsync(CancellationToken ct)
    {
        while (!ct.IsCancellationRequested)
        {
            try { await TickAsync(ct); }
            catch (OperationCanceledException) when (ct.IsCancellationRequested) { return; }
            catch (OperationCanceledException) { Log.Warn("info: no answer in time (timeout), trying again later"); }
            catch (Exception ex) { Error = ex.Message; Log.Warn($"weather: {ex.Message}"); }
            try { await _nudge.WaitAsync(TimeSpan.FromMinutes(15), ct); } catch (OperationCanceledException) { return; }
        }
    }

    private async Task TickAsync(CancellationToken ct)
    {
        var w = _config.Current.Weather;
        if (string.IsNullOrWhiteSpace(w.City))
        {
            if (State is not null) { State = null; Changed?.Invoke(); }
            return;
        }

        if (w.Lat is null || w.Lon is null || !string.Equals(w.ResolvedFor, w.City, StringComparison.OrdinalIgnoreCase))
        {
            var url = "https://geocoding-api.open-meteo.com/v1/search?count=1&language=tr&name=" + Uri.EscapeDataString(w.City.Trim());
            using var geo = JsonDocument.Parse(await Web.Http.GetStringAsync(url, ct));
            if (!geo.RootElement.TryGetProperty("results", out var results) || results.GetArrayLength() == 0)
            {
                Error = "city-not-found";
                State = null;
                Changed?.Invoke();
                return;
            }
            var r = results[0];
            var lat = r.GetProperty("latitude").GetDouble();
            var lon = r.GetProperty("longitude").GetDouble();
            var name = r.TryGetProperty("name", out var n) ? n.GetString() ?? w.City : w.City;
            _config.Update(c => { c.Weather.Lat = lat; c.Weather.Lon = lon; c.Weather.ResolvedFor = c.Weather.City; c.Weather.DisplayName = name; }, notifyTablets: false);
            w = _config.Current.Weather;
        }

        var inv = CultureInfo.InvariantCulture;
        var forecast = $"https://api.open-meteo.com/v1/forecast?latitude={w.Lat!.Value.ToString(inv)}&longitude={w.Lon!.Value.ToString(inv)}" +
                       "&current=temperature_2m,weather_code,is_day,wind_speed_10m&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset" +
                       "&timezone=auto&forecast_days=7&timeformat=unixtime";
        using var doc = JsonDocument.Parse(await Web.Http.GetStringAsync(forecast, ct));
        var root = doc.RootElement;
        var cur = root.GetProperty("current");
        var daily = root.GetProperty("daily");
        var days = new List<WeatherDay>();
        var times = daily.GetProperty("time");
        for (var i = 0; i < times.GetArrayLength(); i++)
        {
            days.Add(new WeatherDay(times[i].GetInt64() * 1000,
                Math.Round(daily.GetProperty("temperature_2m_max")[i].GetDouble()),
                Math.Round(daily.GetProperty("temperature_2m_min")[i].GetDouble()),
                daily.GetProperty("weather_code")[i].GetInt32(),
                daily.GetProperty("sunrise")[i].GetInt64() * 1000,
                daily.GetProperty("sunset")[i].GetInt64() * 1000));
        }
        State = new WeatherState(w.DisplayName ?? w.City, Math.Round(cur.GetProperty("temperature_2m").GetDouble()),
            cur.GetProperty("weather_code").GetInt32(), cur.GetProperty("is_day").GetInt32() == 1,
            Math.Round(cur.GetProperty("wind_speed_10m").GetDouble()), days, DateTimeOffset.Now.ToUnixTimeMilliseconds());
        Error = null;
        Changed?.Invoke();
    }
}
