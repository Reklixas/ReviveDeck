using System.Collections.Concurrent;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.Globalization;
using System.Text.Json;

namespace ReviveDeck;

// ====================================================================== football (live scores)

public sealed record FootballLeague(string Id, string Name, string Sport = "soccer");
public sealed record FootballTeam(string Id, string Name, string Short, string Abbr);
public sealed record FootballSide(string Id, string Name, string Abbr, int? Score, int? Pens, string? Color, string Logo);
public sealed record FootballGoal(string Minute, string Player, bool Home, bool Penalty, bool Own);

/// <summary>
/// What a football widget shows for its team. State: "live", "pre" (today, not started), "post" (today, over),
/// "none" (no match today; Next* tells the next one, if known).
/// </summary>
public sealed record FootballMatch(
    string Key, string TeamId, string TeamName, string State, string? Competition, string? Status, string? When,
    FootballSide? Home, FootballSide? Away, List<FootballGoal> Goals,
    string? NextOpponent, string? NextOpponentId, bool NextHome, string? NextWhen, string? NextCompetition,
    string? TeamLogo = null, string? NextLogo = null);

/// <summary>
/// Live scores from ESPN's public scoreboard (no key). The teams to follow come from the football widgets on the
/// tablet's pages (league + team in their settings). While a followed team plays it is asked every 30 seconds,
/// otherwise every few minutes. Team logos are fetched once, made small and sent to the tablets as PNG.
/// </summary>
public sealed class FootballService
{
    private const string Root = "https://site.api.espn.com/apis/site/v2/sports/";

    private static string Api(string league) => Root + SportOf(league) + "/" + league;

    /// <summary>The leagues offered in the widget's settings (ESPN's codes).</summary>
    public static readonly FootballLeague[] Leagues =
    [
        new("tur.1", "Türkiye Süper Lig"),
        new("eng.1", "İngiltere Premier Lig"),
        new("esp.1", "İspanya La Liga"),
        new("ita.1", "İtalya Serie A"),
        new("ger.1", "Almanya Bundesliga"),
        new("fra.1", "Fransa Ligue 1"),
        new("ned.1", "Hollanda Eredivisie"),
        new("por.1", "Portekiz Primeira Liga"),
        new("sco.1", "İskoçya Premiership"),
        new("bel.1", "Belçika Pro League"),
        new("ksa.1", "Suudi Arabistan Pro Lig"),
        new("usa.1", "ABD MLS"),
        new("bra.1", "Brezilya Série A"),
        new("arg.1", "Arjantin Primera"),
        new("uefa.champions", "UEFA Şampiyonlar Ligi"),
        new("uefa.europa", "UEFA Avrupa Ligi"),
        new("uefa.europa.conf", "UEFA Konferans Ligi"),
        new("nba", "NBA", "basketball"),
        new("wnba", "WNBA", "basketball"),
        new("tbl", "Türkiye Basketbol Süper Ligi", "basketball"),
        new("eurocup", "EuroCup", "basketball"),
        new("mens-college-basketball", "NCAA Basketbol (Erkekler)", "basketball"),
    ];

    // Leagues ESPN does not carry, from TheSportsDB's free service: no live score (the result comes when the game
    // is over), and its free list has the league's best-known clubs only
    private const string TsdbApi = "https://www.thesportsdb.com/api/v1/json/123/";
    private static readonly Dictionary<string, string> Tsdb = new() { ["tbl"] = "Turkish Basketbol Super Ligi", ["eurocup"] = "EuroCup Basketball" };

    private static string SportOf(string league) => Leagues.FirstOrDefault(l => l.Id == league)?.Sport ?? "soccer";

    /// <summary>The key a logo is known by: soccer clubs by their id, others with the league in front.</summary>
    private static string LogoKey(string league, string id) => SportOf(league) == "soccer" ? id : league + ":" + id;

    /// <summary>Also looked at for a followed club when "European matches too" is on (ESPN's team ids are shared).</summary>
    private static readonly string[] Cups = ["uefa.champions", "uefa.europa", "uefa.europa.conf"];

    private readonly SettingsStore _config;
    private readonly SemaphoreSlim _nudge = new(0);
    private CancellationTokenSource? _cts;
    private readonly Dictionary<string, (DateTime At, JsonDocument Doc)> _boards = new();
    private readonly Dictionary<string, (DateTime At, JsonDocument Doc)> _fixtures = new();
    private readonly ConcurrentDictionary<string, List<FootballTeam>> _teams = new();
    private readonly ConcurrentDictionary<string, string?> _logos = new();

    public List<FootballMatch> Matches { get; private set; } = [];
    public event Action? Changed;

    public FootballService(SettingsStore config) => _config = config;

    public void Start()
    {
        _cts = new CancellationTokenSource();
        _config.Changed += Refresh;
        _ = Task.Run(() => LoopAsync(_cts.Token));
    }

    public void Stop() => _cts?.Cancel();

    /// <summary>The pages changed (a football widget may have been added or set to another team): look now.</summary>
    private string _targetsKey = "";

    /// <summary>A settings change: fetch again only when the followed teams changed (not on every widget move).</summary>
    public void Refresh()
    {
        var key = string.Join("|", Targets().Select(t => t.Key + t.Cups));
        if (key == _targetsKey) return;
        _targetsKey = key;
        if (_nudge.CurrentCount == 0) _nudge.Release();
    }

    private sealed record Target(string League, string Team, bool Cups) { public string Key => League + "/" + Team; }

    private List<Target> Targets() =>
        _config.Current.AllPages().SelectMany(p => p.Widgets) // device-own and upright layouts too
            .Where(w => (w.Type == "football" || w.Type == "basketball") && w.Opt.TryGetValue("league", out var l) && l != "" && w.Opt.TryGetValue("team", out var t) && t != "")
            .Select(w => new Target(w.Opt["league"], w.Opt["team"], SportOf(w.Opt["league"]) == "soccer" && (!w.Opt.TryGetValue("cups", out var c) || c != "0")))
            .Distinct().ToList();

    private async Task LoopAsync(CancellationToken ct)
    {
        while (!ct.IsCancellationRequested)
        {
            var wait = TimeSpan.FromMinutes(5);
            try { wait = await TickAsync(ct); }
            catch (OperationCanceledException) when (ct.IsCancellationRequested) { return; }
            catch (OperationCanceledException) { Log.Warn("football: no answer in time (timeout), trying again later"); }
            catch (Exception ex) { Log.Warn($"football: {ex.Message}"); wait = TimeSpan.FromMinutes(2); }
            try { await _nudge.WaitAsync(wait, ct); } catch (OperationCanceledException) { return; }
        }
    }

    /// <summary>Looks up every followed team; returns how long to wait before the next look.</summary>
    private async Task<TimeSpan> TickAsync(CancellationToken ct)
    {
        var targets = Targets();
        if (targets.Count == 0)
        {
            if (Matches.Count > 0) { Matches = []; Changed?.Invoke(); }
            return TimeSpan.FromMinutes(30);
        }
        var list = new List<FootballMatch>();
        var soon = false;
        foreach (var t in targets)
        {
            var m = await MatchForAsync(t, ct);
            list.Add(m);
            if (m.State == "live") soon = true;
            if (m.State == "pre" && m.Home is not null) soon |= StartsWithin(t, TimeSpan.FromMinutes(20));
        }
        Matches = list;
        Changed?.Invoke();
        return soon ? TimeSpan.FromSeconds(30) : list.Any(m => m.State == "pre") ? TimeSpan.FromMinutes(2) : TimeSpan.FromMinutes(10);
    }

    private readonly Dictionary<string, DateTimeOffset> _starts = new();

    private bool StartsWithin(Target t, TimeSpan span) =>
        _starts.TryGetValue(t.Key, out var s) && s - DateTimeOffset.Now <= span;

    private async Task<FootballMatch> MatchForAsync(Target t, CancellationToken ct)
    {
        var teamName = (await TeamsAsync(t.League, ct)).FirstOrDefault(x => x.Id == t.Team)?.Short ?? "";
        if (Tsdb.ContainsKey(t.League)) return await TsdbMatchAsync(t, teamName, ct);
        // today's match: the league's scoreboard, then the European cups'
        IEnumerable<string> leagues = t.Cups ? new[] { t.League }.Concat(Cups.Where(c => c != t.League)) : new[] { t.League };
        foreach (var lg in leagues)
        {
            JsonDocument board;
            try { board = await BoardAsync(lg, ct); }
            catch (Exception ex) when (ex is not OperationCanceledException) { Log.Warn($"football {lg}: {ex.Message}"); continue; }
            var competition = board.RootElement.TryGetProperty("leagues", out var ls) && ls.GetArrayLength() > 0 ? Str(ls[0], "name") : null;
            foreach (var ev in Arr(board.RootElement, "events"))
            {
                var comp = Arr(ev, "competitions").FirstOrDefault();
                if (comp.ValueKind != JsonValueKind.Object) continue;
                var sides = Arr(comp, "competitors").ToList();
                if (!sides.Any(s => Str(s, "id") == t.Team)) continue;
                return Build(t, lg, teamName, ev, comp, sides, LeagueName(lg) ?? competition);
            }
        }
        // no match today: the next one from the team's fixtures
        string? nextOpp = null, nextOppId = null, nextWhen = null, nextComp = null;
        var nextHome = false;
        try
        {
            var fx = await FixturesAsync(t.League, t.Team, ct);
            foreach (var ev in Arr(fx.RootElement, "events"))
            {
                var comp = Arr(ev, "competitions").FirstOrDefault();
                if (comp.ValueKind != JsonValueKind.Object) continue;
                if (!DateTimeOffset.TryParse(Str(ev, "date"), CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal, out var at) || at < DateTimeOffset.Now.AddHours(-3)) continue;
                var sides = Arr(comp, "competitors").ToList();
                var me = sides.FirstOrDefault(s => Str(s, "id") == t.Team);
                var other = sides.FirstOrDefault(s => Str(s, "id") != t.Team);
                if (other.ValueKind != JsonValueKind.Object) continue;
                nextOpp = TeamShort(other);
                nextOppId = Str(other, "id");
                Remember(t.League, other);
                nextHome = me.ValueKind == JsonValueKind.Object && Str(me, "homeAway") == "home";
                nextWhen = When(at);
                nextComp = LeagueName(t.League);
                if (nextOppId is not null) _ = LogoAsync(LogoKey(t.League, nextOppId), ct);
                break;
            }
        }
        catch (Exception ex) when (ex is not OperationCanceledException) { Log.Warn($"football fixtures {t.Team}: {ex.Message}"); }
        _ = LogoAsync(LogoKey(t.League, t.Team), ct);
        _starts.Remove(t.Key);
        return new FootballMatch(t.Key, t.Team, teamName, "none", null, null, null, null, null, [], nextOpp, nextOppId, nextHome, nextWhen, nextComp,
            LogoKey(t.League, t.Team), nextOppId is null ? null : LogoKey(t.League, nextOppId));
    }

    private FootballMatch Build(Target t, string league, string teamName, JsonElement ev, JsonElement comp, List<JsonElement> sides, string? competition)
    {
        var status = comp.TryGetProperty("status", out var st) ? st : ev.GetProperty("status");
        var type = status.TryGetProperty("type", out var ty) ? ty : default;
        var state = type.ValueKind == JsonValueKind.Object ? Str(type, "state") ?? "pre" : "pre";
        var name = type.ValueKind == JsonValueKind.Object ? Str(type, "name") ?? "" : "";
        DateTimeOffset.TryParse(Str(ev, "date"), CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal, out var at);
        if (state == "pre") _starts[t.Key] = at; else _starts.Remove(t.Key);

        var basket = SportOf(league) == "basketball";
        var period = status.TryGetProperty("period", out var pe) && pe.TryGetInt32(out var pv) ? pv : 0;
        var clock = Str(status, "displayClock") ?? "";
        var halves = league == "mens-college-basketball";
        string Period(int n) => halves ? (n <= 2 ? $"{n}. yarı" : "Uzatma") : (n <= 4 ? $"{n}. çeyrek" : "Uzatma");
        string? label = basket ? state switch
        {
            "in" => name switch
            {
                "STATUS_HALFTIME" => "Devre arası",
                "STATUS_END_PERIOD" => Period(period) + " sonu",
                _ => period > 0 ? Period(period) + (clock is { Length: > 0 } && clock != "0.0" ? " " + clock : "") : "Canlı",
            },
            "post" => name switch
            {
                "STATUS_POSTPONED" => "Ertelendi",
                "STATUS_CANCELED" => "İptal",
                _ => (Str(type, "detail") ?? "").Contains("OT") ? "Uzatma sonu" : "Maç sonu",
            },
            _ => name == "STATUS_POSTPONED" ? "Ertelendi" : null,
        } : state switch
        {
            "in" => name switch
            {
                "STATUS_HALFTIME" => "Devre arası",
                "STATUS_SHOOTOUT" => "Penaltılar",
                "STATUS_END_OF_REGULATION" => "Uzatmalar öncesi",
                _ => Str(status, "displayClock") is { Length: > 0 } c && c != "0'" ? c : "Canlı",
            },
            "post" => name switch
            {
                "STATUS_FINAL_AET" => "Uzatmalar sonu",
                "STATUS_FINAL_PEN" => "Penaltılar sonu",
                "STATUS_POSTPONED" => "Ertelendi",
                "STATUS_CANCELED" => "İptal",
                "STATUS_ABANDONED" => "Yarıda kaldı",
                _ => "Maç sonu",
            },
            _ => name == "STATUS_POSTPONED" ? "Ertelendi" : null,
        };
        var homeEl = sides.FirstOrDefault(s => Str(s, "homeAway") == "home");
        var awayEl = sides.FirstOrDefault(s => Str(s, "homeAway") == "away");
        if (homeEl.ValueKind != JsonValueKind.Object) homeEl = sides[0];
        if (awayEl.ValueKind != JsonValueKind.Object) awayEl = sides.Count > 1 ? sides[1] : sides[0];
        var started = state != "pre";
        Remember(league, homeEl);
        Remember(league, awayEl);
        var home = Side(homeEl, started, league);
        var away = Side(awayEl, started, league);
        _ = LogoAsync(home.Logo, CancellationToken.None);
        _ = LogoAsync(away.Logo, CancellationToken.None);

        var goals = new List<FootballGoal>();
        foreach (var d in Arr(comp, "details"))
        {
            if (!(d.TryGetProperty("scoringPlay", out var sp) && sp.ValueKind == JsonValueKind.True)) continue;
            var minute = d.TryGetProperty("clock", out var cl) ? Str(cl, "displayValue") ?? "" : "";
            var player = Arr(d, "athletesInvolved").Select(a => Str(a, "shortName") ?? Str(a, "displayName")).FirstOrDefault(x => x is not null) ?? "";
            var teamId = d.TryGetProperty("team", out var tm) ? Str(tm, "id") : null;
            var pen = d.TryGetProperty("penaltyKick", out var pk) && pk.ValueKind == JsonValueKind.True;
            var own = d.TryGetProperty("ownGoal", out var og) && og.ValueKind == JsonValueKind.True;
            goals.Add(new FootballGoal(minute, player, teamId == home.Id, pen, own));
        }
        var lbl = state == "in" ? "live" : state == "post" ? "post" : "pre";
        return new FootballMatch(t.Key, t.Team, teamName, lbl, competition, label, When(at), home, away, goals, null, null, false, null, null,
            LogoKey(t.League, t.Team), null);
    }

    private static FootballSide Side(JsonElement c, bool started, string league)
    {
        var team = c.TryGetProperty("team", out var tm) ? tm : c;
        int? score = null;
        if (started && c.TryGetProperty("score", out var s))
            score = s.ValueKind == JsonValueKind.String && int.TryParse(s.GetString(), out var v) ? v
                : s.ValueKind == JsonValueKind.Object && s.TryGetProperty("value", out var sv) && sv.TryGetDouble(out var d) ? (int)d : null;
        int? pens = c.TryGetProperty("shootoutScore", out var ps) && ps.TryGetDouble(out var pd) ? (int)pd : null;
        var color = Str(team, "color");
        var id = Str(c, "id") ?? Str(team, "id") ?? "";
        return new FootballSide(id, TeamShort(c), Str(team, "abbreviation") ?? "",
            score, pens, color is { Length: 6 } ? "#" + color : null, LogoKey(league, id));
    }

    private static string TeamShort(JsonElement c)
    {
        var team = c.TryGetProperty("team", out var tm) ? tm : c;
        return Str(team, "shortDisplayName") ?? Str(team, "displayName") ?? Str(team, "name") ?? "?";
    }

    private static string? LeagueName(string id) => Leagues.FirstOrDefault(l => l.Id == id)?.Name;

    /// <summary>"Bugün 19:00", "Yarın 21:45", "Cmt 19 Ara 19:00" in this PC's time.</summary>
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

    // ------------------------------------------------------------------ ESPN lookups (cached)

    private async Task<JsonDocument> BoardAsync(string league, CancellationToken ct)
    {
        if (_boards.TryGetValue(league, out var c) && DateTime.UtcNow - c.At < TimeSpan.FromSeconds(25)) return c.Doc;
        var doc = await GetAsync(Api(league) + "/scoreboard", ct);
        if (_boards.TryGetValue(league, out var old)) old.Doc.Dispose();
        _boards[league] = (DateTime.UtcNow, doc);
        return doc;
    }

    private async Task<JsonDocument> FixturesAsync(string league, string team, CancellationToken ct)
    {
        var key = league + "/" + team;
        if (_fixtures.TryGetValue(key, out var c) && DateTime.UtcNow - c.At < TimeSpan.FromHours(1)) return c.Doc;
        var doc = await GetAsync(Api(league) + "/teams/" + Uri.EscapeDataString(team) + "/schedule" + (SportOf(league) == "soccer" ? "?fixture=true" : ""), ct);
        if (_fixtures.TryGetValue(key, out var old)) old.Doc.Dispose();
        _fixtures[key] = (DateTime.UtcNow, doc);
        return doc;
    }

    /// <summary>A league's clubs, for the widget's settings (A–Z).</summary>
    public async Task<List<FootballTeam>> TeamsAsync(string league, CancellationToken ct)
    {
        if (!Leagues.Any(l => l.Id == league)) return [];
        if (_teams.TryGetValue(league, out var cached)) return cached;
        if (Tsdb.TryGetValue(league, out var tsdbName)) return await TsdbTeamsAsync(league, tsdbName, ct);
        try
        {
            using var doc = await GetAsync(Api(league) + "/teams", ct);
            var list = new List<FootballTeam>();
            foreach (var s in Arr(doc.RootElement, "sports"))
                foreach (var l in Arr(s, "leagues"))
                    foreach (var t in Arr(l, "teams"))
                    {
                        var team = t.TryGetProperty("team", out var tm) ? tm : t;
                        var id = Str(team, "id");
                        if (id is null) continue;
                        list.Add(new FootballTeam(id, Str(team, "displayName") ?? id, Str(team, "shortDisplayName") ?? Str(team, "displayName") ?? id, Str(team, "abbreviation") ?? ""));
                        if (team.TryGetProperty("logos", out var lg) && lg.ValueKind == JsonValueKind.Array && lg.GetArrayLength() > 0 && Str(lg[0], "href") is { } href)
                            _logoUrls[LogoKey(league, id)] = href;
                    }
            list.Sort((a, b) => string.Compare(a.Name, b.Name, StringComparison.CurrentCultureIgnoreCase));
            if (list.Count > 0) _teams[league] = list;
            return list;
        }
        catch (Exception ex) when (ex is not OperationCanceledException) { Log.Warn($"football teams {league}: {ex.Message}"); return []; }
    }

    private static async Task<JsonDocument> GetAsync(string url, CancellationToken ct)
    {
        using var res = await Web.Http.GetAsync(url, ct);
        res.EnsureSuccessStatusCode();
        await using var s = await res.Content.ReadAsStreamAsync(ct);
        return await JsonDocument.ParseAsync(s, cancellationToken: ct);
    }

    /// <summary>A club's logo as a 96×96 PNG in base64 (null when it has none). Fetched once.</summary>
    public async Task<string?> LogoAsync(string id, CancellationToken ct)
    {
        if (string.IsNullOrEmpty(id)) return null;
        if (_logos.TryGetValue(id, out var cached)) return cached;
        var url = _logoUrls.TryGetValue(id, out var u) ? u : id.All(char.IsDigit) ? $"https://a.espncdn.com/i/teamlogos/soccer/500/{id}.png" : null;
        if (url is null) return null; // not known yet: asked again when the scoreboard names it
        string? data = null;
        try
        {
            var raw = await Web.Http.GetByteArrayAsync(url, ct);
            using var src = Image.FromStream(new MemoryStream(raw));
            using var dst = new Bitmap(96, 96, PixelFormat.Format32bppArgb);
            using (var g = Graphics.FromImage(dst))
            {
                g.InterpolationMode = InterpolationMode.HighQualityBicubic;
                g.SmoothingMode = SmoothingMode.HighQuality;
                g.PixelOffsetMode = PixelOffsetMode.HighQuality;
                var scale = Math.Min(96f / src.Width, 96f / src.Height);
                float w = src.Width * scale, h = src.Height * scale;
                g.DrawImage(src, (96 - w) / 2, (96 - h) / 2, w, h);
            }
            using var ms = new MemoryStream();
            dst.Save(ms, ImageFormat.Png);
            data = Convert.ToBase64String(ms.ToArray());
        }
        catch (OperationCanceledException) { throw; }
        catch (Exception ex) { Log.Warn($"football logo {id}: {ex.Message}"); }
        _logos[id] = data;
        if (data is not null) LogoReady?.Invoke(id);
        return data;
    }

    private readonly ConcurrentDictionary<string, string> _logoUrls = new();

    // ------------------------------------------------------------------ TheSportsDB (Turkish basketball, EuroCup)

    private async Task<List<FootballTeam>> TsdbTeamsAsync(string league, string name, CancellationToken ct)
    {
        try
        {
            using var doc = await GetAsync(TsdbApi + "search_all_teams.php?l=" + Uri.EscapeDataString(name), ct);
            var list = new List<FootballTeam>();
            foreach (var t in Arr(doc.RootElement, "teams"))
            {
                var id = Str(t, "idTeam");
                if (id is null) continue;
                var full = Str(t, "strTeam") ?? id;
                list.Add(new FootballTeam(id, full, Str(t, "strTeamAlternate") is { Length: > 0 and < 20 } alt ? alt : full, Str(t, "strTeamShort") ?? ""));
                if (Str(t, "strBadge") is { } badge) _logoUrls[LogoKey(league, id)] = badge + "/small";
            }
            list.Sort((a, b) => string.Compare(a.Name, b.Name, StringComparison.CurrentCultureIgnoreCase));
            if (list.Count > 0) _teams[league] = list;
            return list;
        }
        catch (Exception ex) when (ex is not OperationCanceledException) { Log.Warn($"football teams {league}: {ex.Message}"); return []; }
    }

    private readonly Dictionary<string, (DateTime At, JsonElement? Last, JsonElement? Next)> _tsdb = new();

    /// <summary>The team's last and next game: today's game as live (no score until it is over), over or to come.</summary>
    private async Task<FootballMatch> TsdbMatchAsync(Target t, string teamName, CancellationToken ct)
    {
        if (!_tsdb.TryGetValue(t.Key, out var c) || DateTime.UtcNow - c.At > TimeSpan.FromMinutes(4))
        {
            JsonElement? lastGame = null, nextGame = null;
            try { using var d = await GetAsync(TsdbApi + "eventslast.php?id=" + Uri.EscapeDataString(t.Team), ct); var e = Arr(d.RootElement, "results").FirstOrDefault(); if (e.ValueKind == JsonValueKind.Object) lastGame = e.Clone(); }
            catch (Exception ex) when (ex is not OperationCanceledException) { Log.Warn($"tsdb last {t.Team}: {ex.Message}"); }
            try { using var d = await GetAsync(TsdbApi + "eventsnext.php?id=" + Uri.EscapeDataString(t.Team), ct); var e = Arr(d.RootElement, "events").FirstOrDefault(); if (e.ValueKind == JsonValueKind.Object) nextGame = e.Clone(); }
            catch (Exception ex) when (ex is not OperationCanceledException) { Log.Warn($"tsdb next {t.Team}: {ex.Message}"); }
            c = (DateTime.UtcNow, lastGame, nextGame);
            _tsdb[t.Key] = c;
        }
        _ = LogoAsync(LogoKey(t.League, t.Team), ct);
        var now = DateTimeOffset.Now;
        static DateTimeOffset When0(JsonElement e) =>
            DateTimeOffset.TryParse(Str(e, "strTimestamp") ?? (Str(e, "dateEvent") + "T" + (Str(e, "strTime") ?? "00:00:00")), CultureInfo.InvariantCulture,
                DateTimeStyles.AssumeUniversal, out var at) ? at : default;
        FootballSide TSide(JsonElement e, bool home)
        {
            var id = Str(e, home ? "idHomeTeam" : "idAwayTeam") ?? "";
            var name = Str(e, home ? "strHomeTeam" : "strAwayTeam") ?? "?";
            if (Str(e, home ? "strHomeTeamBadge" : "strAwayTeamBadge") is { } badge) _logoUrls.TryAdd(LogoKey(t.League, id), badge + "/small");
            _ = LogoAsync(LogoKey(t.League, id), CancellationToken.None);
            int? score = int.TryParse(Str(e, home ? "intHomeScore" : "intAwayScore"), out var v) ? v : null;
            var abbr = new string(name.Where(char.IsLetter).Take(3).ToArray()).ToUpperInvariant();
            return new FootballSide(id, name, abbr, score, null, null, LogoKey(t.League, id));
        }
        FootballMatch Game(JsonElement e, string state, string? status) =>
            new(t.Key, t.Team, teamName, state, Str(e, "strLeague") is { } lg && lg.Contains("EuroCup") ? "EuroCup" : LeagueName(t.League), status, When(When0(e)),
                TSide(e, true), TSide(e, false), [], null, null, false, null, null, LogoKey(t.League, t.Team), null);

        if (c.Last is { ValueKind: JsonValueKind.Object } last && When0(last).ToLocalTime().Date == DateTime.Today)
            return Game(last, "post", "Maç sonu");
        if (c.Next is { ValueKind: JsonValueKind.Object } next)
        {
            var at = When0(next);
            if (at.ToLocalTime().Date == DateTime.Today)
                return at > now ? Game(next, "pre", null) : Game(next, "live", "Oynanıyor");
            var home = Str(next, "idHomeTeam") == t.Team;
            var opp = TSide(next, !home);
            return new FootballMatch(t.Key, t.Team, teamName, "none", null, null, null, null, null, [], opp.Name, opp.Id, home, When(at),
                LeagueName(t.League), LogoKey(t.League, t.Team), opp.Logo);
        }
        return new FootballMatch(t.Key, t.Team, teamName, "none", null, null, null, null, null, [], null, null, false, null, null, LogoKey(t.League, t.Team), null);
    }

    /// <summary>Notes where a team's logo is (the scoreboard and the fixtures name it).</summary>
    private void Remember(string league, JsonElement competitor)
    {
        var team = competitor.TryGetProperty("team", out var tm) ? tm : competitor;
        var id = Str(competitor, "id") ?? Str(team, "id");
        if (id is null) return;
        var href = Str(team, "logo");
        if (href is null && team.TryGetProperty("logos", out var lg) && lg.ValueKind == JsonValueKind.Array && lg.GetArrayLength() > 0) href = Str(lg[0], "href");
        if (href is not null) _logoUrls.TryAdd(LogoKey(league, id), href);
    }

    /// <summary>A logo is ready to be sent to the tablets.</summary>
    public event Action<string>? LogoReady;

    /// <summary>Logos already fetched (for a tablet that just connected).</summary>
    public IEnumerable<KeyValuePair<string, string?>> Logos => _logos;

    // ------------------------------------------------------------------ JSON helpers

    private static string? Str(JsonElement e, string name) =>
        e.ValueKind == JsonValueKind.Object && e.TryGetProperty(name, out var v) ? v.ValueKind switch
        {
            JsonValueKind.String => v.GetString(),
            JsonValueKind.Number => v.GetRawText(),
            _ => null,
        } : null;

    private static IEnumerable<JsonElement> Arr(JsonElement e, string name) =>
        e.ValueKind == JsonValueKind.Object && e.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.Array ? v.EnumerateArray() : Enumerable.Empty<JsonElement>();
}
