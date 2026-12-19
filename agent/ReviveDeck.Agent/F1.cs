using System.Globalization;
using System.Text.Json;

namespace ReviveDeck;

// ====================================================================== Formula 1

public sealed record F1Session(string Name, string When, string State, long Start, bool Next);
public sealed record F1Driver(int Pos, string Name, string? Team, string? Flag);

/// <summary>
/// The current (or next) Grand Prix. Live: the session running and the order. Before: the weekend's sessions with
/// the next one marked. After the race: the podium. Off-season: the last podium and the first race of next season.
/// </summary>
public sealed record F1State(bool Ok, string? Gp, string? Live, List<F1Session> Sessions, List<F1Driver> Order, string? OrderOf,
    string? NextGp, string? NextWhen, bool SeasonOver);

/// <summary>Formula 1 from ESPN's public scoreboard (no key). Asked every minute during a session, else every 10.</summary>
public sealed class F1Service
{
    private const string Url = "https://site.api.espn.com/apis/site/v2/sports/racing/f1/scoreboard";
    private readonly SettingsStore _config;
    private CancellationTokenSource? _cts;
    private readonly SemaphoreSlim _nudge = new(0);

    public F1State State { get; private set; } = new(false, null, null, [], [], null, null, null, false);
    public event Action? Changed;

    public F1Service(SettingsStore config) => _config = config;

    public void Start()
    {
        _cts = new CancellationTokenSource();
        // fetch again only when an F1 widget was added or removed, not on every settings change
        _config.Changed += () => { var w = Wanted(); if (w == _wanted) return; _wanted = w; if (_nudge.CurrentCount == 0) _nudge.Release(); };
        _ = Task.Run(() => LoopAsync(_cts.Token));
    }

    public void Stop() => _cts?.Cancel();

    private bool _wanted;
    private bool Wanted() => _config.Current.AllPages().Any(p => p.Widgets.Any(w => w.Type == "f1"));

    private async Task LoopAsync(CancellationToken ct)
    {
        while (!ct.IsCancellationRequested)
        {
            var wait = TimeSpan.FromMinutes(10);
            if (Wanted())
            {
                try
                {
                    State = await ReadAsync(ct);
                    Changed?.Invoke();
                    wait = State.Live is not null ? TimeSpan.FromMinutes(1)
                        : State.Sessions.Any(s => s.State == "pre" && s.Start - DateTimeOffset.Now.ToUnixTimeMilliseconds() < 30 * 60_000) ? TimeSpan.FromMinutes(2)
                        : TimeSpan.FromMinutes(10);
                }
                catch (OperationCanceledException) when (ct.IsCancellationRequested) { return; }
                catch (OperationCanceledException) { Log.Warn("f1: no answer in time (timeout), trying again later"); }
                catch (Exception ex) { Log.Warn($"f1: {ex.Message}"); wait = TimeSpan.FromMinutes(3); }
            }
            try { await _nudge.WaitAsync(wait, ct); } catch (OperationCanceledException) { return; }
        }
    }

    private static async Task<F1State> ReadAsync(CancellationToken ct)
    {
        using var res = await Web.Http.GetAsync(Url, ct);
        res.EnsureSuccessStatusCode();
        using var doc = await JsonDocument.ParseAsync(await res.Content.ReadAsStreamAsync(ct), cancellationToken: ct);
        var root = doc.RootElement;
        var ev = Arr(root, "events").FirstOrDefault();
        var sessions = new List<F1Session>();
        string? gp = null, live = null, orderOf = null;
        var order = new List<F1Driver>();
        var now = DateTimeOffset.Now;
        if (ev.ValueKind == JsonValueKind.Object)
        {
            gp = Short(Str(ev, "shortName") ?? Str(ev, "name"));
            JsonElement? lastDone = null, running = null;
            foreach (var comp in Arr(ev, "competitions"))
            {
                var abbr = comp.TryGetProperty("type", out var ty) ? Str(ty, "abbreviation") ?? Str(ty, "text") : null;
                var name = SessionName(abbr);
                var state = comp.TryGetProperty("status", out var st) && st.TryGetProperty("type", out var stt) ? Str(stt, "state") ?? "pre" : "pre";
                DateTimeOffset.TryParse(Str(comp, "date") ?? Str(comp, "startDate"), CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal, out var at);
                sessions.Add(new F1Session(name, When(at), state, at.ToUnixTimeMilliseconds(), false));
                if (state == "in") { running = comp; live = name; }
                if (state == "post" && comp.TryGetProperty("competitors", out var cs) && cs.ValueKind == JsonValueKind.Array && cs.GetArrayLength() > 0) lastDone = comp;
            }
            // the next session to come
            var next = sessions.FindIndex(x => x.State == "pre");
            if (next >= 0) sessions[next] = sessions[next] with { Next = true };
            var src = running ?? lastDone;
            if (src is { } c)
            {
                orderOf = running is not null ? live : SessionName(c.TryGetProperty("type", out var ty) ? Str(ty, "abbreviation") : null);
                foreach (var d in Arr(c, "competitors"))
                {
                    var pos = d.TryGetProperty("order", out var o) && o.TryGetInt32(out var ov) ? ov : order.Count + 1;
                    var ath = d.TryGetProperty("athlete", out var a) ? a : d;
                    var driver = Str(ath, "shortName") ?? Str(ath, "displayName") ?? "?";
                    string? team = d.TryGetProperty("team", out var tm) ? Str(tm, "displayName") ?? Str(tm, "name") : null;
                    if (team is null && d.TryGetProperty("vehicle", out var v)) team = Str(v, "manufacturer");
                    var flag = ath.TryGetProperty("flag", out var fl) ? Str(fl, "alt") : null;
                    order.Add(new F1Driver(pos, driver, team, flag));
                }
                order.Sort((x, y) => x.Pos.CompareTo(y.Pos));
                if (order.Count > 20) order = order.Take(20).ToList();
            }
        }
        // after the last race of the season: the first Grand Prix to come from the calendar
        string? nextGp = null, nextWhen = null;
        var over = sessions.Count > 0 && sessions.All(x => x.State == "post") && sessions.Max(x => x.Start) < now.AddDays(-2).ToUnixTimeMilliseconds();
        if (sessions.Count == 0 || over)
        {
            foreach (var lg in Arr(root, "leagues"))
                foreach (var cal in Arr(lg, "calendar"))
                    if (DateTimeOffset.TryParse(Str(cal, "startDate"), CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal, out var st) && st > now)
                    {
                        nextGp = Short(Str(cal, "label"));
                        nextWhen = When(st);
                        goto found;
                    }
            found:;
        }
        return new F1State(true, gp, live, sessions, order, orderOf, nextGp, nextWhen, over);
    }

    /// <summary>"Etihad Airways Abu Dhabi Grand Prix" → "Abu Dhabi GP" (sponsors dropped).</summary>
    private static string? Short(string? name)
    {
        if (string.IsNullOrWhiteSpace(name)) return name;
        var n = name.Replace("Grand Prix", "GP").Trim();
        var words = n.Split(' ', StringSplitOptions.RemoveEmptyEntries).ToList();
        // keep the last words that name the place: up to three before "GP"
        var gp = words.LastIndexOf("GP");
        if (gp > 0)
        {
            var from = Math.Max(0, gp - 2);
            // drop a leading sponsor word that is not part of a place name (two-word places: Abu Dhabi, Saudi Arabian, Las Vegas...)
            var two = new[] { "Abu", "Saudi", "Las", "São", "Sao", "Mexico", "Emilia", "United", "Great" };
            if (gp - 2 >= 0 && !two.Contains(words[gp - 2])) from = gp - 1;
            n = string.Join(' ', words.Skip(from).Take(gp - from + 1));
        }
        return n;
    }

    private static string SessionName(string? abbr) => (abbr ?? "").ToUpperInvariant() switch
    {
        "FP1" => "1. antrenman",
        "FP2" => "2. antrenman",
        "FP3" => "3. antrenman",
        "QUAL" or "Q" => "Sıralama",
        "SS" or "SQ" or "SPRINT SHOOTOUT" => "Sprint sıralama",
        "SPRINT" or "SR" => "Sprint",
        "RACE" => "Yarış",
        _ => abbr ?? "Seans",
    };

    private static string When(DateTimeOffset at)
    {
        var local = at.ToLocalTime();
        var tr = CultureInfo.GetCultureInfo("tr-TR");
        var days = (local.Date - DateTime.Today).TotalDays;
        var time = local.ToString("HH:mm", tr);
        return days switch
        {
            0 => "Bugün " + time,
            1 => "Yarın " + time,
            -1 => "Dün " + time,
            _ => local.ToString("ddd d MMM", tr) + " " + time,
        };
    }

    private static string? Str(JsonElement e, string n) =>
        e.ValueKind == JsonValueKind.Object && e.TryGetProperty(n, out var v) ? v.ValueKind switch
        {
            JsonValueKind.String => v.GetString(),
            JsonValueKind.Number => v.GetRawText(),
            _ => null,
        } : null;

    private static IEnumerable<JsonElement> Arr(JsonElement e, string n) =>
        e.ValueKind == JsonValueKind.Object && e.TryGetProperty(n, out var v) && v.ValueKind == JsonValueKind.Array ? v.EnumerateArray() : Enumerable.Empty<JsonElement>();
}
