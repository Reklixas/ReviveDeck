using System.Globalization;
using System.Text.Json;
using System.Xml.Linq;

namespace ReviveDeck;

/// <summary>
/// The "Piyasa" card: currencies, gold and crypto in Turkish lira, the user's portfolio total and price alarms.
/// Sources, none needs a key: CoinGecko's exchange rates (every currency and the gold / silver ounce, in one call,
/// updated through the day), CoinGecko's simple price (crypto, with its 24-hour change; PAX Gold gives gold's), and
/// the central bank's daily rates (TCMB today.xml, once an hour) as the reference for a currency's daily change.
/// Asked every 2 minutes (2 calls: far under CoinGecko's free limit), only while a connected tablet has the card.
/// The last 24 hours of prices stay on this PC (%AppData%\ReviveDeck\market.json). The portfolio never leaves the
/// PC: the tablet gets its total only.
/// </summary>
public sealed class MarketService
{
    private const int Every = 120_000;
    private const double TroyOunce = 31.1035;
    private readonly AgentCore _core;
    private readonly object _gate = new();
    private readonly Dictionary<string, List<(long T, double P)>> _hist = new(StringComparer.OrdinalIgnoreCase);
    private readonly Dictionary<string, Quote> _quotes = new(StringComparer.OrdinalIgnoreCase);
    private readonly Dictionary<string, double> _tcmb = new(StringComparer.OrdinalIgnoreCase);
    private readonly Dictionary<string, bool> _fired = new();
    private readonly List<Alert> _alerts = [];
    private long _tcmbAt, _savedAt;

    public event Action? Changed;

    public MarketService(AgentCore core)
    {
        _core = core;
        Load();
    }

    private sealed record Quote(double Price, double? Change, long At);
    public sealed record Alert(string Id, string Text, long At);

    /// <summary>Gold coins by their usual 22-carat weight, as 24-carat grams (approximate: not a jeweller's price).</summary>
    private static readonly Dictionary<string, (string Name, double Grams)> Gold = new()
    {
        ["GRAM"] = ("Gram Altın", 1),
        ["CEYREK"] = ("Çeyrek Altın", 1.75 * 0.916),
        ["YARIM"] = ("Yarım Altın", 3.5 * 0.916),
        ["TAM"] = ("Tam Altın", 7.0 * 0.916),
        ["ATA"] = ("Ata Altın", 7.216 * 0.916),
        ["CUMHURIYET"] = ("Cumhuriyet Altını", 7.216 * 0.916),
        ["RESAT"] = ("Reşat Altın", 7.216 * 0.916),
        ["GREMSE"] = ("Gremse Altın", 17.54 * 0.916),
        ["BESLI"] = ("Beşli Altın", 36.08 * 0.916),
        ["AYAR22"] = ("22 Ayar Gram", 0.916),
        ["AYAR14"] = ("14 Ayar Gram", 0.585),
    };

    private static readonly Dictionary<string, string> CoinIds = new(StringComparer.OrdinalIgnoreCase)
    {
        ["BTC"] = "bitcoin", ["ETH"] = "ethereum", ["SOL"] = "solana", ["XRP"] = "ripple", ["BNB"] = "binancecoin",
        ["DOGE"] = "dogecoin", ["ADA"] = "cardano", ["AVAX"] = "avalanche-2", ["USDT"] = "tether", ["TRX"] = "tron",
        ["DOT"] = "polkadot", ["LTC"] = "litecoin", ["LINK"] = "chainlink", ["SHIB"] = "shiba-inu", ["TON"] = "the-open-network",
    };

    private static readonly Dictionary<string, string> Names = new(StringComparer.OrdinalIgnoreCase)
    {
        ["USD"] = "Dolar", ["EUR"] = "Euro", ["GBP"] = "Sterlin", ["CHF"] = "İsviçre Frangı", ["JPY"] = "Japon Yeni",
        ["SAR"] = "Riyal", ["AED"] = "Dirhem", ["RUB"] = "Ruble", ["CNY"] = "Yuan", ["CAD"] = "Kanada Doları", ["AUD"] = "Avustralya Doları",
        ["ONS"] = "Ons Altın", ["GUMUS"] = "Gram Gümüş", ["BTC"] = "Bitcoin", ["ETH"] = "Ethereum",
        ["SOL"] = "Solana", ["XRP"] = "XRP", ["BNB"] = "BNB", ["DOGE"] = "Dogecoin", ["ADA"] = "Cardano", ["AVAX"] = "Avalanche",
        ["USDT"] = "Tether", ["TRX"] = "TRON", ["DOT"] = "Polkadot", ["LTC"] = "Litecoin", ["LINK"] = "Chainlink",
        ["SHIB"] = "Shiba Inu", ["TON"] = "Toncoin",
    };

    /// <summary>Currencies the settings page offers (the TCMB / exchange-rate list).</summary>
    private static readonly string[] Fiat = ["USD", "EUR", "GBP", "CHF", "JPY", "SAR", "AED", "RUB", "CNY", "CAD", "AUD"];

    /// <summary>"gold", "fx", "silver" or "crypto": the group a code is listed under, and its icon on the tablet.</summary>
    internal static string Cat(string code) =>
        Gold.ContainsKey(code) || code == "ONS" ? "gold" : code == "GUMUS" ? "silver"
        : Fiat.Contains(code) || (code.Length == 3 && Names.ContainsKey(code) && !CoinIds.ContainsKey(code)) ? "fx" : "crypto";

    /// <summary>Everything the settings page's asset list offers, grouped: gold, currencies, silver, crypto.</summary>
    public static List<object> Catalog() =>
        Gold.Keys.Append("ONS").Concat(Fiat).Append("GUMUS").Concat(CoinIds.Keys)
            .Select(c => (object)new { code = c, name = NameOf(c), cat = Cat(c) }).ToList();

    /// <summary>The portfolio as the settings page lists it: one row per holding, the amount as written.</summary>
    public List<object> PortfolioRows() =>
        Portfolio(_core.Config.Current.Market.Portfolio).Select(p => (object)new { code = p.Code, name = NameOf(p.Code), cat = Cat(p.Code), amount = p.Amount }).ToList();

    /// <summary>"gram altın", "çeyrek", "dolar", "btc"… → the asset code.</summary>
    internal static string Code(string word)
    {
        var w = word.Trim().ToLowerInvariant().Replace("ı", "i").Replace("ç", "c").Replace("ş", "s").Replace("ü", "u").Replace("ö", "o").Replace("ğ", "g");
        w = w.Replace(" altin", "").Replace("altin", "gram").Trim();
        return w switch
        {
            "gram" or "ga" or "gr" or "g" => "GRAM",
            "ceyrek" or "ceyreki" => "CEYREK",
            "yarim" or "yarimi" => "YARIM",
            "tam" => "TAM",
            "ata" or "atai" => "ATA",
            "cumhuriyet" or "cumhuriyeti" => "CUMHURIYET",
            "resat" or "resati" => "RESAT",
            "gremse" or "gremsei" => "GREMSE",
            "besli" or "beslii" => "BESLI",
            "22 ayar" or "22 ayar gram" or "bilezik" => "AYAR22",
            "14 ayar" or "14 ayar gram" => "AYAR14",
            "ons" or "xau" => "ONS",
            "gumus" or "gram gumus" or "xag" => "GUMUS",
            "dolar" or "$" => "USD",
            "euro" or "avro" or "€" => "EUR",
            "sterlin" or "£" => "GBP",
            _ => w.ToUpperInvariant(),
        };
    }

    /// <summary>"36", "36,5", "2.500.000", "2500000.50" (a comma is the decimal mark; dots before 3 digits group thousands).</summary>
    internal static bool Number(string s, out double v)
    {
        s = s.Trim().Replace(" ", "").Replace("₺", "");
        if (s.Contains(',')) s = s.Replace(".", "").Replace(',', '.');
        else if (s.Count(ch => ch == '.') > 1 || (s.LastIndexOf('.') is var d and > 0 && s.Length - d - 1 == 3 && !s.StartsWith("0."))) s = s.Replace(".", "");
        return double.TryParse(s, NumberStyles.Float, CultureInfo.InvariantCulture, out v);
    }

    /// <summary>Portfolio lines "3 gram altın", "500 USD", "0,01 BTC" → (code, amount).</summary>
    internal static List<(string Code, double Amount)> Portfolio(string text)
    {
        var list = new List<(string, double)>();
        foreach (var raw in text.Split('\n', ';'))
        {
            var line = raw.Trim();
            var sp = line.IndexOf(' ');
            if (sp <= 0 || !Number(line[..sp], out var n) || n <= 0) continue;
            list.Add((Code(line[(sp + 1)..]), n));
        }
        return list;
    }

    /// <summary>Alarm lines "USD > 36", "BTC < 2.500.000" → (line, code, above?, value).</summary>
    internal static List<(string Text, string Code, bool Above, double Value)> Rules(string text)
    {
        var list = new List<(string, string, bool, double)>();
        foreach (var raw in text.Split('\n', ';'))
        {
            var line = raw.Trim();
            var op = line.IndexOfAny(['>', '<']);
            if (op <= 0 || !Number(line[(op + 1)..], out var v)) continue;
            list.Add((line, Code(line[..op]), line[op] == '>', v));
        }
        return list;
    }

    /// <summary>The assets every card on every layout asks for, in order.</summary>
    private List<string> Wanted()
    {
        var cfg = _core.Config.Current;
        var set = new List<string>();
        foreach (var w in cfg.AllPages().SelectMany(p => p.Widgets).Where(w => w.Type == "market"))
            foreach (var c in Assets(w.Opt.GetValueOrDefault("assets")))
                if (!set.Contains(c)) set.Add(c);
        if (set.Count == 0) return set;
        foreach (var (c, _) in Portfolio(cfg.Market.Portfolio)) if (!set.Contains(c)) set.Add(c);
        foreach (var r in Rules(cfg.Market.Alarms)) if (!set.Contains(r.Code)) set.Add(r.Code);
        return set;
    }

    /// <summary>A new card: the dollar, the euro, gram gold and the best-known coins.</summary>
    public const string DefaultAssets = "USD,EUR,GRAM,BTC,ETH,SOL,BNB,XRP";

    public static IEnumerable<string> Assets(string? opt) =>
        (string.IsNullOrWhiteSpace(opt) ? DefaultAssets : opt).Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries).Select(Code).Take(12);

    private readonly SemaphoreSlim _wake = new(0, 1);

    /// <summary>The portfolio or the alarms changed: fetch now, so a newly added asset has a price and the total is right.</summary>
    public void Wake() { if (_wake.CurrentCount == 0) try { _wake.Release(); } catch (SemaphoreFullException) { } }

    public async Task RunAsync(CancellationToken ct)
    {
        var first = true;
        while (!ct.IsCancellationRequested)
        {
            if (!first) try { await _wake.WaitAsync(Every, ct); } catch (OperationCanceledException) { return; }
            if (!_core.Hub.HasClients) { first = true; try { await Task.Delay(5000, ct); } catch { return; } continue; }
            var want = Wanted();
            if (want.Count == 0) { first = true; try { await Task.Delay(5000, ct); } catch { return; } continue; }
            first = false;
            try { await PollAsync(want, ct); }
            catch (OperationCanceledException) { return; }
            catch (Exception ex) { Log.Warn($"market: {ex.Message}"); }
            Check();
            Changed?.Invoke();
        }
    }

    private async Task PollAsync(List<string> want, CancellationToken ct)
    {
        var now = DateTimeOffset.UtcNow.ToUnixTimeSeconds();
        if (now - _tcmbAt > 3600 && want.Any(c => !Gold.ContainsKey(c) && !CoinIds.ContainsKey(c)))
        {
            try
            {
                var xml = XDocument.Parse(await Web.Http.GetStringAsync("https://www.tcmb.gov.tr/kurlar/today.xml", ct));
                lock (_gate)
                    foreach (var c in xml.Root!.Elements("Currency"))
                        if (double.TryParse((string?)c.Element("ForexSelling"), NumberStyles.Float, CultureInfo.InvariantCulture, out var v) && v > 0
                            && double.TryParse((string?)c.Element("Unit"), NumberStyles.Float, CultureInfo.InvariantCulture, out var unit) && unit > 0)
                            _tcmb[(string?)c.Attribute("Kod") ?? ""] = v / unit;
                _tcmbAt = now;
            }
            catch (Exception ex) when (ex is not OperationCanceledException) { Log.Warn($"market: tcmb {ex.Message}"); }
        }

        // every currency and the ounce against bitcoin: one call gives them all against the lira
        Dictionary<string, double> rates = new(StringComparer.OrdinalIgnoreCase);
        using (var doc = JsonDocument.Parse(await Web.Http.GetStringAsync("https://api.coingecko.com/api/v3/exchange_rates", ct)))
            foreach (var r in doc.RootElement.GetProperty("rates").EnumerateObject())
                if (r.Value.TryGetProperty("value", out var v) && v.ValueKind == JsonValueKind.Number && v.GetDouble() > 0) rates[r.Name] = v.GetDouble();
        if (!rates.TryGetValue("try", out var tryRate)) return;

        var coins = want.Where(c => !Gold.ContainsKey(c) && c is not "ONS" and not "GUMUS" && !rates.ContainsKey(c.ToLowerInvariant()) || CoinIds.ContainsKey(c))
            .Select(c => CoinIds.GetValueOrDefault(c, c.ToLowerInvariant())).Append("pax-gold").Distinct().ToList();
        var cg = new Dictionary<string, JsonElement>();
        using var sp = JsonDocument.Parse(await Web.Http.GetStringAsync(
            $"https://api.coingecko.com/api/v3/simple/price?ids={string.Join(',', coins)}&vs_currencies=try,usd&include_24hr_change=true", ct));
        foreach (var p in sp.RootElement.EnumerateObject()) cg[p.Name] = p.Value.Clone();
        double? goldChg = cg.TryGetValue("pax-gold", out var pg) && pg.TryGetProperty("try_24h_change", out var gc) && gc.ValueKind == JsonValueKind.Number ? gc.GetDouble() : null;
        double? goldChgUsd = cg.TryGetValue("pax-gold", out pg) && pg.TryGetProperty("usd_24h_change", out gc) && gc.ValueKind == JsonValueKind.Number ? gc.GetDouble() : null;

        lock (_gate)
        {
            foreach (var code in want)
            {
                double? price = null, chg = null;
                if (Gold.TryGetValue(code, out var g) && rates.TryGetValue("xau", out var xau)) { price = tryRate / xau / TroyOunce * g.Grams; chg = goldChg; }
                else if (code == "ONS" && rates.TryGetValue("xau", out xau) && rates.TryGetValue("usd", out var usd)) { price = usd / xau; chg = goldChgUsd; }
                else if (code == "GUMUS" && rates.TryGetValue("xag", out var xag)) price = tryRate / xag / TroyOunce;
                else if (!CoinIds.ContainsKey(code) && rates.TryGetValue(code.ToLowerInvariant(), out var fiat))
                {
                    price = tryRate / fiat;
                    chg = DayChange(code, price.Value) ?? (_tcmb.TryGetValue(code, out var off) ? (price.Value / off - 1) * 100 : null);
                }
                else if (cg.TryGetValue(CoinIds.GetValueOrDefault(code, code.ToLowerInvariant()), out var c) && c.TryGetProperty("try", out var t) && t.ValueKind == JsonValueKind.Number)
                {
                    price = t.GetDouble();
                    chg = c.TryGetProperty("try_24h_change", out var tc) && tc.ValueKind == JsonValueKind.Number ? tc.GetDouble() : null;
                }
                if (price is not { } pr || pr <= 0) continue; // the source failed: the last price stays, with its age
                chg ??= DayChange(code, pr);
                _quotes[code] = new Quote(pr, chg, now);
                if (!_hist.TryGetValue(code, out var h)) _hist[code] = h = [];
                h.Add((now, pr));
                h.RemoveAll(x => now - x.T > 86400);
            }
        }
        if (now - _savedAt > 600) Save();
    }

    /// <summary>The change since a day ago, from the kept history (null until it reaches back 20 hours).</summary>
    private double? DayChange(string code, double price) =>
        _hist.TryGetValue(code, out var h) && h.Count > 0 && h[^1].T - h[0].T > 72000 ? (price / h[0].P - 1) * 100 : null;

    /// <summary>
    /// Fires each rule once when its line is crossed; it is armed again only after the price is back 0.5% on the
    /// other side, so a price hovering around the line does not ring again and again.
    /// </summary>
    private void Check()
    {
        var rules = Rules(_core.Config.Current.Market.Alarms);
        var now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        var changed = false;
        lock (_gate)
        {
            foreach (var r in rules)
            {
                if (!_quotes.TryGetValue(r.Code, out var q)) continue;
                var crossed = r.Above ? q.Price > r.Value : q.Price < r.Value;
                var back = r.Above ? q.Price < r.Value * 0.995 : q.Price > r.Value * 1.005;
                var was = _fired.GetValueOrDefault(r.Text);
                if (crossed && !was)
                {
                    _fired[r.Text] = true;
                    changed = true;
                    _alerts.RemoveAll(a => a.Id == r.Text);
                    _alerts.Add(new Alert(r.Text, $"{NameOf(r.Code)} {(r.Above ? "↑" : "↓")} {r.Value.ToString("#,0.##", Tr)}", now));
                    Log.Info($"market: alarm {r.Text}");
                }
                else if (was && back) { _fired[r.Text] = false; changed = true; _alerts.RemoveAll(a => a.Id == r.Text); }
            }
            var keep = rules.Select(r => r.Text).ToHashSet();
            _alerts.RemoveAll(a => !keep.Contains(a.Id));
            // which rules rang is kept, so a restart of the PC does not ring them again
            if (changed)
                try { System.IO.File.WriteAllText(Fired, JsonSerializer.Serialize(_fired.Where(kv => kv.Value).Select(kv => kv.Key))); }
                catch (Exception ex) { Log.Warn($"market: {ex.Message}"); }
        }
    }

    private static string Fired => Path.Combine(DeckPaths.Data, "market-alarms.json");

    private static readonly CultureInfo Tr = CultureInfo.GetCultureInfo("tr-TR");
    private static string NameOf(string code) => Gold.TryGetValue(code, out var g) ? g.Name : Names.GetValueOrDefault(code, code);

    /// <summary>The tablet's message: prices, the portfolio's total (never its parts) and the alarms that rang.</summary>
    public object Message()
    {
        var cfg = _core.Config.Current;
        var now = DateTimeOffset.UtcNow.ToUnixTimeSeconds();
        lock (_gate)
        {
            var items = _quotes.Select(kv => new
            {
                id = kv.Key,
                name = NameOf(kv.Key),
                price = kv.Value.Price,
                usd = kv.Key == "ONS",
                cat = Cat(kv.Key),
                chg = kv.Value.Change is { } c ? Math.Round(c, 2) : (double?)null,
                ago = now - kv.Value.At,
                pts = Spark(kv.Key),
            }).ToList();
            object? pf = null;
            var parts = Portfolio(cfg.Market.Portfolio);
            if (parts.Count > 0)
            {
                double total = 0, before = 0;
                foreach (var (code, n) in parts)
                {
                    if (!_quotes.TryGetValue(code, out var q)) continue;
                    total += q.Price * n;
                    before += q.Price * n / (1 + (q.Change ?? 0) / 100);
                }
                pf = new { total = Math.Round(total), chg = before > 0 ? Math.Round((total / before - 1) * 100, 2) : 0 };
            }
            return new { t = "market", items, pf, icons = IconSet.Pick(["toll-fill", "payments", "currency_bitcoin", "notifications"]), alerts = _alerts.ToList(), now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds() };
        }
    }

    /// <summary>The last 24 hours in at most 48 points.</summary>
    private List<double> Spark(string code)
    {
        if (!_hist.TryGetValue(code, out var h) || h.Count == 0) return [];
        var per = Math.Max(1, (h.Count + 47) / 48);
        var list = new List<double>();
        for (var i = 0; i < h.Count; i += per) list.Add(h[Math.Min(h.Count - 1, i + per - 1)].P);
        if (list[^1] != h[^1].P) list.Add(h[^1].P);
        return list;
    }

    private static string File => Path.Combine(DeckPaths.Data, "market.json");

    private void Load()
    {
        try
        {
            if (System.IO.File.Exists(Fired))
                foreach (var f in JsonSerializer.Deserialize<List<string>>(System.IO.File.ReadAllText(Fired)) ?? []) _fired[f] = true;
            if (!System.IO.File.Exists(File)) return;
            var d = JsonSerializer.Deserialize<Dictionary<string, List<double[]>>>(System.IO.File.ReadAllText(File));
            var now = DateTimeOffset.UtcNow.ToUnixTimeSeconds();
            if (d is null) return;
            foreach (var (k, v) in d)
            {
                var h = v.Where(x => x.Length == 2 && now - (long)x[0] <= 86400).Select(x => ((long)x[0], x[1])).ToList();
                if (h.Count == 0) continue;
                _hist[k] = h;
                _quotes[k] = new Quote(h[^1].Item2, null, h[^1].Item1); // shown with its age until the first answer
            }
        }
        catch (Exception ex) { Log.Warn($"market: load {ex.Message}"); }
    }

    private void Save()
    {
        try
        {
            Dictionary<string, double[][]> d;
            lock (_gate) d = _hist.ToDictionary(kv => kv.Key, kv => kv.Value.Select(x => new[] { x.T, x.P }).ToArray());
            var tmp = File + ".tmp";
            System.IO.File.WriteAllText(tmp, JsonSerializer.Serialize(d));
            System.IO.File.Move(tmp, File, true);
            _savedAt = DateTimeOffset.UtcNow.ToUnixTimeSeconds();
        }
        catch (Exception ex) { Log.Warn($"market: save {ex.Message}"); }
    }

    public void Flush() => Save();
}
