using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Reflection;
using System.Security.Authentication;
using System.Text.Json;
using Microsoft.AspNetCore.Builder;
using Microsoft.AspNetCore.Hosting;
using Microsoft.AspNetCore.Http;
using Microsoft.Extensions.Logging;

namespace ReviveDeck;

/// <summary>
/// Two listeners: 127.0.0.1:47800 for the settings page (this PC only) and 0.0.0.0:47801 (TLS) for tablets.
/// </summary>
public sealed class WebServer
{
    private readonly AgentCore _core;
    private WebApplication? _app;

    public WebServer(AgentCore core) => _core = core;

    public void Start()
    {
        var builder = WebApplication.CreateBuilder(new WebApplicationOptions { ContentRootPath = AppContext.BaseDirectory });
        builder.Logging.ClearProviders();
        builder.Logging.AddProvider(new LogSinkProvider());
        builder.WebHost.ConfigureKestrel(k =>
        {
            k.AddServerHeader = false;
            k.Listen(IPAddress.Loopback, Program.LocalPort);
            k.Listen(IPAddress.Any, Program.DeckPort, l => l.UseHttps(https =>
            {
                https.ServerCertificate = _core.Certs.Certificate;
                https.SslProtocols = SslProtocols.Tls12 | SslProtocols.Tls13;
            }));
        });

        var app = builder.Build();
        app.UseWebSockets(new WebSocketOptions { KeepAliveInterval = TimeSpan.FromSeconds(15) });
        app.Use(GateAsync);
        MapDeck(app);
        MapLocal(app);
        app.StartAsync().GetAwaiter().GetResult();
        _app = app;
        Log.Info($"listening: settings http://localhost:{Program.LocalPort}, tablets https://*:{Program.DeckPort}");
    }

    public async Task StopAsync()
    {
        if (_app is null) return;
        using var timeout = new CancellationTokenSource(TimeSpan.FromSeconds(3));
        await _app.StopAsync(timeout.Token);
    }

    /// <summary>
    /// The settings port answers only to this PC's browser: the Host header must be localhost (stops DNS rebinding),
    /// and every change needs the X-RD header, which other web sites cannot send without asking first (CSRF).
    /// The tablet port only has the tablet paths.
    /// </summary>
    private static async Task GateAsync(HttpContext ctx, Func<Task> next)
    {
        var port = ctx.Connection.LocalPort;
        var path = ctx.Request.Path.Value ?? "";
        if (port == Program.LocalPort)
        {
            var host = ctx.Request.Host.Host;
            if (host is not ("localhost" or "127.0.0.1")) { ctx.Response.StatusCode = 403; return; }
            // Claude Code's hooks: their own random key instead of X-RD (checked in the handler)
            if (path == AgentBridge.Path_) { await next(); return; }
            if (!HttpMethods.IsGet(ctx.Request.Method) && ctx.Request.Headers["X-RD"] != "1") { ctx.Response.StatusCode = 403; return; }
            await next();
            return;
        }
        if (port == Program.DeckPort && (path is "/api/hello" or "/api/pair" or "/api/pair/ask" or "/ws" or "/update.apk"
            || (path.StartsWith("/api/pair/ask/", StringComparison.Ordinal) && HttpMethods.IsGet(ctx.Request.Method)))) { await next(); return; }
        ctx.Response.StatusCode = 404;
    }

    // ------------------------------------------------------------------ tablet port

    private void MapDeck(WebApplication app)
    {
        app.MapGet("/api/hello", () => Results.Json(new
        {
            rd = 1, id = _core.Config.Current.AgentId, name = _core.Config.Current.DisplayName, ver = Program.Version,
        }));

        app.MapPost("/api/pair", async (HttpRequest req) =>
        {
            if (req.HttpContext.Connection.LocalPort != Program.DeckPort) return Results.NotFound();
            PairRequest? body;
            try { body = await req.ReadFromJsonAsync<PairRequest>(Json.Options); }
            catch { return Results.BadRequest(); }
            var result = _core.Pairing.Claim(body?.Nonce, body?.Device, body?.Proof);
            return result.Ok ? Results.Json(result.Body) : Results.Json(new { error = result.Error }, statusCode: 403);
        });

        // pairing without a code: the tablet asks, the user allows it on the PC, the tablet collects its token
        app.MapPost("/api/pair/ask", async (HttpRequest req) =>
        {
            if (req.HttpContext.Connection.LocalPort != Program.DeckPort) return Results.NotFound();
            PairRequest? body;
            try { body = await req.ReadFromJsonAsync<PairRequest>(Json.Options); }
            catch { return Results.BadRequest(); }
            var ip = req.HttpContext.Connection.RemoteIpAddress?.MapToIPv4().ToString() ?? "?";
            var id = _core.Pairing.NewAsk(body?.Device, ip);
            return id is null ? Results.Json(new { error = "busy" }, statusCode: 429) : Results.Json(new { id });
        });
        app.MapGet("/api/pair/ask/{id}", (HttpContext ctx, string id) =>
            ctx.Connection.LocalPort != Program.DeckPort ? Results.NotFound() : Results.Json(_core.Pairing.Poll(id)));

        app.MapGet("/update.apk", (HttpContext ctx) => ApkFor(ctx));

        app.Map("/ws", async (HttpContext ctx) =>
        {
            if (ctx.Connection.LocalPort != Program.DeckPort) { ctx.Response.StatusCode = 404; return; }
            var auth = ctx.Request.Headers.Authorization.ToString();
            var device = auth.StartsWith("Bearer ", StringComparison.Ordinal) ? _core.Config.FindDeviceByToken(auth[7..]) : null;
            if (device is null) { ctx.Response.StatusCode = 401; return; }
            if (!ctx.WebSockets.IsWebSocketRequest) { ctx.Response.StatusCode = 400; return; }
            await _core.Hub.HandleAsync(ctx, device);
        });
    }

    /// <summary>The tablet app update, only for paired tablets (same token as their connection).</summary>
    private IResult ApkFor(HttpContext ctx)
    {
        if (ctx.Connection.LocalPort != Program.DeckPort) return Results.NotFound();
        var auth = ctx.Request.Headers.Authorization.ToString();
        if (!auth.StartsWith("Bearer ", StringComparison.Ordinal) || _core.Config.FindDeviceByToken(auth[7..]) is null) return Results.Unauthorized();
        if (_core.Updates.ApkPath is not { } p || !File.Exists(p)) return Results.NotFound();
        Log.Info($"update: tablet app v{_core.Updates.ApkVersion} sent to {ctx.Connection.RemoteIpAddress}");
        return Results.File(p, "application/vnd.android.package-archive", $"ReviveDeck-v{_core.Updates.ApkVersion}.apk");
    }

    private sealed record PairRequest(string? Nonce, string? Device, string? Proof);
    private sealed record PagesBody(PageGrid? Grid, List<Page>? Pages);

    // ------------------------------------------------------------------ settings page (local only)

    private void MapLocal(WebApplication app)
    {
        app.MapGet("/", () => Embedded("index.html"));
        app.MapGet("/theme.css", () => Embedded("theme-" + _core.Config.Current.Look.Style + ".css"));
        app.MapGet("/icons.json", (HttpContext ctx) =>
        {
            ctx.Response.Headers.ContentEncoding = "gzip";
            ctx.Response.Headers.CacheControl = "max-age=86400";
            return Results.Bytes(IconSet.Gzipped, "application/json");
        });
        app.MapGet("/{file}", (string file) => Embedded(file));

        app.MapGet("/api/status", () =>
        {
            var cfg = _core.Config.Current;
            var code = _core.Pairing.Active;
            var connected = _core.Hub.Connected;
            return Results.Json(new
            {
                ver = Program.Version,
                name = cfg.DisplayName,
                customName = cfg.Name,
                accent = cfg.Accent,
                addresses = LanAddresses(),
                port = Program.DeckPort,
                fingerprint = _core.Certs.Fingerprint,
                fpShort = _core.Pairing.ShortFingerprint,
                asks = _core.Pairing.Waiting().Select(a => new { a.Id, a.Device, a.Ip }),
                pairing = code is { } c ? new { code = c.Code, link = PairLink(LanAddresses(), c.Code), secondsLeft = (int)Math.Max(0, (c.Expires - DateTimeOffset.Now).TotalSeconds) } : null,
                lastPaired = _core.Pairing.LastPaired,
                devices = cfg.Devices.Select(d => new
                {
                    d.Id, d.Name, d.PairedAt, d.LastSeen, d.Model, d.Android, d.AppVersion, d.Battery, d.Charging, d.Wifi,
                    own = cfg.DeviceLayouts.ContainsKey(d.Id),
                    online = connected.Any(x => x.DeviceId == d.Id),
                    rtt = connected.FirstOrDefault(x => x.DeviceId == d.Id)?.Rtt,
                    address = connected.FirstOrDefault(x => x.DeviceId == d.Id)?.Address,
                }),
                sys = _core.Sys.Last,
                media = _core.Media.State,
                autostart = Autostart.Enabled,
                allowPower = cfg.AllowPower,
                allowKill = cfg.AllowKill,
                claude = new { enabled = cfg.ClaudeUsage, state = _core.Claude.State, credentials = File.Exists(ClaudeQuota.CredentialsPath) },
                weather = new { city = cfg.Weather.City, found = cfg.Weather.DisplayName, state = _core.Weather.State, error = _core.Weather.Error },
                discord = new { cfg.Discord.Enabled, cfg.Discord.ClientId, hasSecret = cfg.Discord.ClientSecret.Length > 0, state = _core.Discord.State },
                steam = new { enabled = cfg.SteamGames, found = _core.Steam.SteamPath is not null, games = _core.Steam.Games.Count, others = _core.StoreGames.Games.Count },
                obs = new { cfg.Obs.Enabled, cfg.Obs.Host, cfg.Obs.Port, hasPassword = cfg.Obs.Password.Length > 0, state = _core.Obs.State },
                market = new { portfolio = cfg.Market.Portfolio, alarms = cfg.Market.Alarms },
                update = _core.Updates.State,
                running = _core.RunningNow,
                repo = Updater.Configured ? Updater.Repo : null,
            }, Json.Options);
        });

        app.MapPost("/api/update/check", async (CancellationToken ct) => { await _core.Updates.CheckAsync(ct); return Results.Json(_core.Updates.State, Json.Options); });
        app.MapPost("/api/update/install", () =>
        {
            if (!_core.Updates.State.Available) return Results.Json(new { ok = false });
            _ = _core.Updates.InstallAsync(_core.ExitApp);
            return Results.Json(new { ok = true });
        });

        app.MapPost("/api/pair/start", () =>
        {
            var (code, expires) = _core.Pairing.Start();
            return Results.Json(new { code, secondsLeft = (int)(expires - DateTimeOffset.Now).TotalSeconds });
        });
        app.MapPost("/api/pair/cancel", () => { _core.Pairing.Cancel(); return Results.Ok(); });
        app.MapPost("/api/pair/answer", (string id, bool allow) => _core.Pairing.Answer(id, allow) ? Results.Ok() : Results.NotFound());

        app.MapPut("/api/devices/{id}", async (HttpRequest req, string id) =>
        {
            JsonElement b;
            try { b = await req.ReadFromJsonAsync<JsonElement>(Json.Options); } catch { return Results.BadRequest(); }
            var name = b.TryGetProperty("name", out var n) ? (n.GetString() ?? "").Trim() : "";
            if (name.Length == 0) return Results.BadRequest();
            name = name[..Math.Min(name.Length, 60)];
            _core.Config.Update(c => { if (c.Devices.FirstOrDefault(d => d.Id == id) is { } d) d.Name = name; }, notifyTablets: false);
            return Results.Ok();
        });

        // the new tablet wizard: adb over USB
        app.MapGet("/api/adb", async () =>
        {
            var adb = Adb.Find();
            if (adb is null) return Results.Json(new { adb = (string?)null, devices = Array.Empty<object>(), apk = _core.Updates.ApkPath is { } a && File.Exists(a) });
            var list = await Adb.DevicesAsync(adb);
            return Results.Json(new { adb, devices = list.Select(d => new { serial = d.Serial, state = d.State, model = d.Model }), apk = _core.Updates.ApkPath is { } p && File.Exists(p) });
        });
        app.MapPost("/api/adb/install", async (string serial) =>
        {
            if (Adb.Find() is not { } adb) return Results.Json(new { ok = false, text = "adb bulunamadı" });
            if (_core.Updates.ApkPath is not { } apk || !File.Exists(apk)) return Results.Json(new { ok = false, text = "Tablet uygulaması (APK) exe'nin yanında bulunamadı" });
            var (ok, text) = await Adb.RunAsync(adb, ["-s", serial, "install", "-r", apk]);
            ok = ok && text.Contains("Success");
            if (ok)
            {
                // wireless updates later need "unknown sources" on Android 4-7 (some tablets crash opening that page)
                await Adb.RunAsync(adb, ["-s", serial, "shell", "settings", "put", "global", "install_non_market_apps", "1"], 20);
                await Adb.RunAsync(adb, ["-s", serial, "shell", "settings", "put", "secure", "install_non_market_apps", "1"], 20);
                await Adb.RunAsync(adb, ["-s", serial, "shell", "am", "start", "-n", "app.revivedeck/.MainActivity"], 20);
            }
            Log.Info($"adb install on {serial}: {(ok ? "ok" : text)}");
            return Results.Json(new { ok, text = text.Length > 600 ? text[^600..] : text });
        });
        // pairing over the cable: the tablet app opens the same link the QR holds, so nothing is typed
        app.MapPost("/api/adb/pair", async (string serial) =>
        {
            if (Adb.Find() is not { } adb) return Results.Json(new { ok = false, text = "adb bulunamadı" });
            var hosts = LanAddresses();
            if (hosts.Count == 0) return Results.Json(new { ok = false, text = "Bu bilgisayarın ağ adresi bulunamadı" });
            var (code, _) = _core.Pairing.Start();
            var link = PairLink(hosts, code);
            var (ok, text) = await Adb.RunAsync(adb, ["-s", serial, "shell", "am", "start", "-a", "android.intent.action.VIEW", "-d", $"'{link}'", "app.revivedeck"], 20);
            return Results.Json(new { ok = ok && !text.Contains("Error"), text });
        });

        app.MapDelete("/api/devices/{id}", (string id) =>
        {
            _core.Config.Update(c => { c.Devices.RemoveAll(d => d.Id == id); c.DeviceLayouts.Remove(id); }, notifyTablets: false);
            _core.Hub.Disconnect(id);
            return Results.Ok();
        });

        app.MapGet("/api/shortcuts", () => Results.Json(_core.Config.Current.Shortcuts, Json.Options));

        app.MapPut("/api/shortcuts", async (HttpRequest req) =>
        {
            List<Shortcut>? list;
            try { list = await req.ReadFromJsonAsync<List<Shortcut>>(Json.Options); }
            catch { return Results.BadRequest(new { error = "bad json" }); }
            if (list is null || list.Count > 200) return Results.BadRequest(new { error = "bad list" });
            foreach (var s in list)
            {
                if (string.IsNullOrWhiteSpace(s.Id)) s.Id = SettingsStore.NewId();
                s.Label = (s.Label ?? "").Trim();
                s.Kind = s.Kind is "app" or "url" or "keys" or "text" ? s.Kind : "app";
                s.Target ??= ""; s.Args ??= ""; s.Color = ValidColor(s.Color) ?? "#1E2633";
                s.Icon = Layouts.IconName(s.Icon);
            }
            _core.Config.Update(c => c.Shortcuts = list);
            return Results.Json(list, Json.Options);
        });

        app.MapPost("/api/shortcuts/test", async (HttpRequest req) =>
        {
            Shortcut? s;
            try { s = await req.ReadFromJsonAsync<Shortcut>(Json.Options); }
            catch { return Results.BadRequest(); }
            if (s is null) return Results.BadRequest();
            var err = ShortcutRunner.Run(s);
            return Results.Json(new { ok = err is null, err });
        });

        app.MapPut("/api/settings", async (HttpRequest req) =>
        {
            JsonElement body;
            try { body = await req.ReadFromJsonAsync<JsonElement>(Json.Options); }
            catch { return Results.BadRequest(); }
            _core.Config.Update(c =>
            {
                if (body.TryGetProperty("name", out var n) && n.ValueKind == JsonValueKind.String) c.Name = (n.GetString() ?? "").Trim();
                if (body.TryGetProperty("accent", out var a) && a.ValueKind == JsonValueKind.String && ValidColor(a.GetString()) is { } color) c.Accent = color;
            });
            if (body.TryGetProperty("market", out var mk) && mk.ValueKind == JsonValueKind.Object)
            {
                static string Lines(JsonElement e, string k) => e.TryGetProperty(k, out var v) && v.ValueKind == JsonValueKind.String
                    ? string.Join("\n", (v.GetString() ?? "").Split('\n').Select(l => l.Trim()).Where(l => l.Length > 0).Take(40).Select(l => l.Length > 80 ? l[..80] : l)) : "\0";
                var pf = Lines(mk, "portfolio");
                var al = Lines(mk, "alarms");
                _core.Config.Update(c =>
                {
                    if (pf != "\0") c.Market.Portfolio = pf;
                    if (al != "\0") c.Market.Alarms = al;
                }, notifyTablets: false);
                _core.Hub.BroadcastInfo("market");
                _core.Market.Wake();
            }
            if (body.TryGetProperty("autostart", out var auto) && auto.ValueKind is JsonValueKind.True or JsonValueKind.False)
                Autostart.Set(auto.GetBoolean());

            if (body.TryGetProperty("claudeUsage", out var cu) && cu.ValueKind is JsonValueKind.True or JsonValueKind.False)
            {
                var on = cu.GetBoolean();
                _core.Config.Update(c => c.ClaudeUsage = on, notifyTablets: false);
                if (on) _core.Claude.Start(); else _core.Claude.Stop();
                _core.Hub.BroadcastInfo("quota");
            }
            if (body.TryGetProperty("discord", out var dj) && dj.ValueKind == JsonValueKind.Object)
            {
                _core.Config.Update(c =>
                {
                    if (dj.TryGetProperty("enabled", out var en) && en.ValueKind is JsonValueKind.True or JsonValueKind.False) c.Discord.Enabled = en.GetBoolean();
                    if (dj.TryGetProperty("clientId", out var id) && id.ValueKind == JsonValueKind.String)
                    {
                        var v = (id.GetString() ?? "").Trim();
                        if (v != c.Discord.ClientId) { c.Discord.ClientId = v; c.Discord.AccessToken = ""; c.Discord.RefreshToken = ""; }
                    }
                    if (dj.TryGetProperty("clientSecret", out var sec) && sec.ValueKind == JsonValueKind.String && (sec.GetString() ?? "").Trim().Length > 0)
                    {
                        c.Discord.ClientSecret = sec.GetString()!.Trim();
                        c.Discord.AccessToken = ""; c.Discord.RefreshToken = "";
                    }
                }, notifyTablets: false);
                _core.Discord.Restart();
                _core.Hub.BroadcastInfo("discord");
            }
            if (body.TryGetProperty("allowPower", out var ap) && ap.ValueKind is JsonValueKind.True or JsonValueKind.False)
            {
                var on = ap.GetBoolean();
                _core.Config.Update(c => c.AllowPower = on, notifyTablets: false);
            }
            if (body.TryGetProperty("allowKill", out var ak) && ak.ValueKind is JsonValueKind.True or JsonValueKind.False)
            {
                var on = ak.GetBoolean();
                _core.Config.Update(c => c.AllowKill = on, notifyTablets: false);
            }
            if (body.TryGetProperty("steamGames", out var sg) && sg.ValueKind is JsonValueKind.True or JsonValueKind.False)
            {
                var on = sg.GetBoolean();
                _core.Config.Update(c => c.SteamGames = on, notifyTablets: false);
                _core.Hub.BroadcastGames();
            }
            if (body.TryGetProperty("place", out var place) && place.ValueKind == JsonValueKind.Object
                && place.TryGetProperty("lat", out var pla) && pla.TryGetDouble(out var plat)
                && place.TryGetProperty("lon", out var plo) && plo.TryGetDouble(out var plon))
            {
                // a place picked from the search list: its own coordinates, no lookup by name
                var label = place.TryGetProperty("label", out var pl) ? (pl.GetString() ?? "").Trim() : "";
                if (label.Length > 60) label = label[..60];
                _core.Config.Update(c =>
                {
                    c.Weather.City = label; c.Weather.Lat = plat; c.Weather.Lon = plon;
                    c.Weather.ResolvedFor = label; c.Weather.DisplayName = label;
                }, notifyTablets: false);
                _core.Weather.Refresh();
            }
            else if (body.TryGetProperty("city", out var city) && city.ValueKind == JsonValueKind.String)
            {
                var text = (city.GetString() ?? "").Trim();
                _core.Config.Update(c => c.Weather.City = text, notifyTablets: false);
                _core.Weather.Refresh();
            }
            if (body.TryGetProperty("obs", out var obs) && obs.ValueKind == JsonValueKind.Object)
            {
                _core.Config.Update(c =>
                {
                    if (obs.TryGetProperty("enabled", out var en) && en.ValueKind is JsonValueKind.True or JsonValueKind.False) c.Obs.Enabled = en.GetBoolean();
                    if (obs.TryGetProperty("host", out var h) && h.ValueKind == JsonValueKind.String && (h.GetString() ?? "").Trim().Length > 0) c.Obs.Host = h.GetString()!.Trim();
                    if (obs.TryGetProperty("port", out var pt) && pt.ValueKind == JsonValueKind.Number && pt.TryGetInt32(out var port) && port is > 0 and < 65536) c.Obs.Port = port;
                    if (obs.TryGetProperty("password", out var pw) && pw.ValueKind == JsonValueKind.String) c.Obs.Password = pw.GetString() ?? "";
                }, notifyTablets: false);
                _core.Obs.Restart();
                _core.Hub.BroadcastInfo("obs");
            }
            return Results.Ok();
        });

        // layouts: the shared one, or a device's own (?device=id)
        // the tablet's pages: sideways (default) or upright (orient=portrait), shared or of one device
        app.MapGet("/api/pages", (string? device, string? orient) =>
        {
            var cfg = _core.Config.Current;
            var own = device is not null && cfg.DeviceLayouts.ContainsKey(device);
            var key = own ? device : null;
            var (grid, pages) = cfg.LayoutFor(key);
            var upright = cfg.PortraitFor(key);
            var portrait = orient == "portrait";
            // upright without a layout yet: a preview made from the sideways one (saved once changed or turned on)
            if (portrait) (grid, pages) = upright ?? Layouts.ToPortrait(grid, pages);
            return Results.Json(new
            {
                grid,
                pages,
                own,
                orient = portrait ? "portrait" : "landscape",
                portraitOn = upright is not null,
                // only tablets connected now (and the one being edited), the rest stay paired out of sight
                devices = cfg.Devices.Where(d => d.Id == device || _core.Hub.Connected.Any(x => x.DeviceId == d.Id))
                    .Select(d => new { id = d.Id, name = d.Name, own = cfg.DeviceLayouts.ContainsKey(d.Id) }),
                types = Layouts.Types.Select(t => new { type = t.Key, minW = t.Value.W, minH = t.Value.H }),
            }, Json.Options);
        });

        app.MapPut("/api/pages", async (HttpRequest req, string? device, string? orient) =>
        {
            PagesBody? body;
            try { body = await req.ReadFromJsonAsync<PagesBody>(Json.Options); }
            catch { return Results.BadRequest(new { error = "bad json" }); }
            var (grid, pages) = Layouts.Clean(body?.Grid, body?.Pages);
            var portrait = orient == "portrait";
            _core.Config.Update(c =>
            {
                var mine = device is not null && c.DeviceLayouts.TryGetValue(device, out var d) ? d : null;
                if (portrait)
                {
                    if (mine is not null) { mine.PortraitGrid = grid; mine.PortraitPages = pages; }
                    else { c.PortraitGrid = grid; c.PortraitPages = pages; }
                }
                else if (mine is not null) { mine.Grid = grid; mine.Pages = pages; }
                else { c.Grid = grid; c.Pages = pages; }
            });
            return Results.Json(new { grid, pages }, Json.Options);
        });

        // the upright layout on (made from the sideways one) or off (the tablet stays sideways again)
        app.MapPost("/api/pages/portrait", (string? device, bool on) =>
        {
            _core.Config.Update(c =>
            {
                var mine = device is not null && c.DeviceLayouts.TryGetValue(device, out var d) ? d : null;
                var (grid, pages) = mine is not null ? (mine.Grid, mine.Pages) : (c.Grid, c.Pages);
                var (pg, pp) = on ? Layouts.ToPortrait(grid, pages) : (null as PageGrid, null as List<Page>);
                if (mine is not null) { mine.PortraitGrid = pg; mine.PortraitPages = pp; }
                else { c.PortraitGrid = pg; c.PortraitPages = pp; }
            });
            return Results.Ok();
        });

        // give a device a layout of its own (a copy of the shared one to start from), or send it back to the shared one
        app.MapPost("/api/pages/own", (string device, bool on) =>
        {
            _core.Config.Update(c =>
            {
                if (c.Devices.All(d => d.Id != device)) return;
                if (!on) { c.DeviceLayouts.Remove(device); return; }
                if (c.DeviceLayouts.ContainsKey(device)) return;
                List<Page>? Copy(List<Page>? p) => p is null ? null : JsonSerializer.Deserialize<List<Page>>(JsonSerializer.Serialize(p, Json.Options), Json.Options);
                c.DeviceLayouts[device] = new DeviceLayout
                {
                    Grid = new PageGrid { Cols = c.Grid.Cols, Rows = c.Grid.Rows }, Pages = Copy(c.Pages) ?? [],
                    PortraitGrid = c.PortraitGrid is null ? null : new PageGrid { Cols = c.PortraitGrid.Cols, Rows = c.PortraitGrid.Rows },
                    PortraitPages = Copy(c.PortraitPages),
                };
            });
            return Results.Ok();
        });

        app.MapPost("/api/pages/reset", (string? device, string? orient) =>
        {
            _core.Config.Update(c =>
            {
                var mine = device is not null && c.DeviceLayouts.TryGetValue(device, out var d) ? d : null;
                if (orient == "portrait")
                {
                    // the upright layout made again from the sideways one
                    var (pg, pp) = mine is not null ? Layouts.ToPortrait(mine.Grid, mine.Pages) : Layouts.ToPortrait(c.Grid, c.Pages);
                    if (mine is not null) { mine.PortraitGrid = pg; mine.PortraitPages = pp; }
                    else { c.PortraitGrid = pg; c.PortraitPages = pp; }
                }
                else if (mine is not null) { mine.Grid = new PageGrid(); mine.Pages = Layouts.Defaults(); }
                else { c.Grid = new PageGrid(); c.Pages = Layouts.Defaults(); }
            });
            return Results.Ok();
        });

        // Çalışma Modu
        app.MapPost(AgentBridge.Path_, async (HttpContext ctx) =>
        {
            if (!System.Net.IPAddress.IsLoopback(ctx.Connection.RemoteIpAddress ?? System.Net.IPAddress.None)) return Results.StatusCode(403);
            if (!_core.Agent.KeyMatches(ctx.Request.Headers[AgentBridge.KeyHeader])) return Results.StatusCode(401);
            JsonElement e;
            try { e = await ctx.Request.ReadFromJsonAsync<JsonElement>(); } catch { return Results.BadRequest(); }
            var answer = await _core.Agent.OnEventAsync(e, ctx.RequestAborted);
            return answer is null ? Results.Ok() : Results.Json(answer);
        });
        app.MapGet("/api/agent", () =>
        {
            var a = _core.Config.Current.Agent;
            return Results.Json(new { a.Enabled, a.ShowCommand, a.Timeout, linked = _core.Agent.Linked(), stale = _core.Agent.Stale(), file = AgentBridge.SettingsFile }, Json.Options);
        });
        app.MapPut("/api/agent", async (HttpRequest req) =>
        {
            AgentConfig? b;
            try { b = await req.ReadFromJsonAsync<AgentConfig>(Json.Options); } catch { return Results.BadRequest(); }
            if (b is null) return Results.BadRequest();
            _core.Config.Update(c => { c.Agent.Enabled = b.Enabled; c.Agent.ShowCommand = b.ShowCommand; c.Agent.Timeout = Math.Clamp(b.Timeout, 15, 300); }, notifyTablets: false);
            _core.Hub.BroadcastInfo("agents");
            return Results.Ok();
        });
        // what "Claude Code'a Bağla" / "Bağlantıyı Kaldır" would write: shown to the user before anything changes
        app.MapGet("/api/agent/preview", (bool link) =>
        {
            try { return Results.Json(new { file = AgentBridge.SettingsFile, hooks = link ? _core.Agent.HooksToAdd().ToJsonString(new JsonSerializerOptions { WriteIndented = true }) : null, after = _core.Agent.Preview(link) }); }
            catch (Exception ex) { return Results.Json(new { error = "settings.json okunamadı: " + ex.Message }); }
        });
        // only after the user confirmed the preview on the settings page
        app.MapPost("/api/agent/apply", (bool link) =>
        {
            try { return Results.Json(new { backup = _core.Agent.Write(link), linked = _core.Agent.Linked() }); }
            catch (Exception ex) { return Results.Json(new { error = ex.Message }); }
        });

        // Şifre Yöneticisi: lists carry no passwords; anything that reveals one is a POST (X-RD header, never a plain link)
        // the Şifreler view's own lock: every /api/vault call but these needs the key from /api/vault/open
        app.Use(async (ctx, next) =>
        {
            var path = ctx.Request.Path.Value ?? "";
            if (path.StartsWith("/api/vault", StringComparison.OrdinalIgnoreCase)
                && !path.Equals("/api/vault/open", StringComparison.OrdinalIgnoreCase)
                && !path.Equals("/api/vault/lockstate", StringComparison.OrdinalIgnoreCase)
                && !_core.Vault.WebOk(ctx.Request.Headers["X-Vault"].FirstOrDefault()))
            {
                ctx.Response.StatusCode = 401;
                await ctx.Response.WriteAsJsonAsync(new { error = "locked" });
                return;
            }
            await next();
        });
        app.MapGet("/api/vault/lockstate", async () =>
            Results.Json(new { has = _core.Vault.HasPattern(), hello = await WinHello.AvailableAsync() }));
        app.MapPost("/api/vault/open", async (HttpRequest req) =>
        {
            JsonElement b;
            try { b = await req.ReadFromJsonAsync<JsonElement>(); } catch { return Results.BadRequest(); }
            var how = b.TryGetProperty("how", out var hv) ? hv.GetString() : "";
            if (how == "hello")
            {
                var r = await WinHello.VerifyAsync("Revive Deck: Şifreler sayfasını aç");
                if (r == "ok") return Results.Json(new { key = _core.Vault.WebUnlockTrusted(true) });
                // no pattern yet and no Windows Hello on this PC: nothing to check against, the page opens
                if (r == "unavailable" && !_core.Vault.HasPattern()) return Results.Json(new { key = _core.Vault.WebUnlockTrusted(false) });
                return Results.Json(new { error = r });
            }
            var p = b.TryGetProperty("p", out var pv) && pv.ValueKind == JsonValueKind.String ? pv.GetString() ?? "" : "";
            var (key, err, value) = _core.Vault.WebUnlock(p);
            return key is not null ? Results.Json(new { key }) : Results.Json(new { error = err, value });
        });
        app.MapPost("/api/vault/lock", () => { _core.Vault.WebLock(); return Results.Ok(); });
        app.MapGet("/api/vault", () =>
        {
            try { return Results.Json(new { has = _core.Vault.HasPattern(), autolock = _core.Config.Current.Vault.AutoLock, items = _core.Vault.List() }, Json.Options); }
            catch (Exception ex) { return Results.Json(new { error = ex.Message }); }
        });
        app.MapPost("/api/vault/reveal", (string id) => Results.Json(new { pw = _core.Vault.Reveal(id) }));
        app.MapPut("/api/vault/item", async (HttpRequest req) =>
        {
            VaultService.Entry? e;
            try { e = await req.ReadFromJsonAsync<VaultService.Entry>(Json.Options); } catch { return Results.BadRequest(); }
            if (e is null || (e.Title.Trim().Length == 0 && e.Url.Trim().Length == 0)) return Results.BadRequest(new { error = "title" });
            _core.Vault.Put(e);
            return Results.Ok();
        });
        app.MapDelete("/api/vault/item", (string id) => { _core.Vault.Delete(id); return Results.Ok(); });
        app.MapPost("/api/vault/pattern", async (HttpRequest req) =>
        {
            JsonElement b;
            try { b = await req.ReadFromJsonAsync<JsonElement>(); } catch { return Results.BadRequest(); }
            var p = b.TryGetProperty("p", out var pv) && pv.ValueKind == JsonValueKind.String ? pv.GetString() ?? "" : "";
            if (!VaultService.ValidPattern(p)) return Results.BadRequest(new { error = "pattern" });
            // replacing a pattern needs the old one, or Windows Hello in the last two minutes ("Deseni Unuttum")
            var old = b.TryGetProperty("old", out var ov) && ov.ValueKind == JsonValueKind.String ? ov.GetString() ?? "" : "";
            if (_core.Vault.HasPattern() && !_core.Vault.CheckPattern(old) && !_core.Vault.RecentHello()) return Results.Json(new { error = "old" });
            _core.Vault.SetPattern(p);
            return Results.Ok();
        });
        app.MapPost("/api/vault/pattern/check", async (HttpRequest req) =>
        {
            JsonElement b;
            try { b = await req.ReadFromJsonAsync<JsonElement>(); } catch { return Results.BadRequest(); }
            var p = b.TryGetProperty("p", out var pv) && pv.ValueKind == JsonValueKind.String ? pv.GetString() ?? "" : "";
            return Results.Json(new { ok = _core.Vault.CheckPattern(p) });
        });
        app.MapPut("/api/vault/options", async (HttpRequest req) =>
        {
            JsonElement b;
            try { b = await req.ReadFromJsonAsync<JsonElement>(); } catch { return Results.BadRequest(); }
            if (b.TryGetProperty("autolock", out var al) && al.TryGetInt32(out var s)) _core.Config.Update(c => c.Vault.AutoLock = Math.Clamp(s, 15, 900), notifyTablets: false);
            return Results.Ok();
        });
        app.MapPost("/api/vault/import", async (HttpRequest req) =>
        {
            using var r = new StreamReader(req.Body, System.Text.Encoding.UTF8);
            var text = await r.ReadToEndAsync();
            if (text.Length > 5_000_000) return Results.BadRequest(new { error = "too big" });
            try { var (a, u, s) = _core.Vault.Import(text); return Results.Json(new { added = a, updated = u, skipped = s }); }
            catch (Exception ex) { return Results.Json(new { error = ex.Message }); }
        });
        app.MapPost("/api/vault/export", () => Results.Text(_core.Vault.Export(), "text/csv; charset=utf-8"));

        // the settings page's portfolio list: what can be added (grouped) and what is held
        app.MapGet("/api/market/catalog", () => Results.Json(new { assets = MarketService.Catalog(), rows = _core.Market.PortfolioRows() }, Json.Options));

        app.MapGet("/api/mail", () =>
        {
            var m = _core.Config.Current.Mail;
            return Results.Json(new
            {
                m.Important, m.QuietFrom, m.QuietTo, m.Minutes,
                accounts = m.Accounts.Select(a => new { a.Id, a.Name, a.Kind, a.User, a.Host, a.Port, a.Color, a.Web, hasPass = MailService.HasPassword(a.Id) }),
                status = (JsonElement)JsonSerializer.SerializeToElement(_core.Mail.Message(), Json.Options),
            }, Json.Options);
        });
        app.MapPut("/api/mail", async (HttpRequest req) =>
        {
            MailConfig? b;
            try { b = await req.ReadFromJsonAsync<MailConfig>(Json.Options); } catch { return Results.BadRequest(); }
            if (b is null) return Results.BadRequest();
            static string Hm(string? s) => TimeOnly.TryParse(s, out var t) ? t.ToString("HH:mm") : "";
            _core.Config.Update(c =>
            {
                c.Mail.Important = b.Important.Select(x => x.Trim().ToLowerInvariant()).Where(x => x.Contains('@') && x.Length < 200).Distinct().Take(30).ToList();
                c.Mail.QuietFrom = Hm(b.QuietFrom); c.Mail.QuietTo = Hm(b.QuietTo);
                c.Mail.Minutes = Math.Clamp(b.Minutes, 2, 5);
            }, notifyTablets: false);
            _core.Hub.BroadcastInfo("mail");
            return Results.Ok();
        });
        // one account; the password, when given, goes to the encrypted mail.dat only
        app.MapPut("/api/mail/account", async (HttpRequest req) =>
        {
            JsonElement b;
            try { b = await req.ReadFromJsonAsync<JsonElement>(Json.Options); } catch { return Results.BadRequest(); }
            var a = b.TryGetProperty("account", out var ae) ? ae.Deserialize<MailAccount>(Json.Options) : null;
            if (a is null || a.Name.Trim().Length == 0 || a.User.Trim().Length == 0) return Results.BadRequest(new { error = "Ad ve e-posta gerekli" });
            a.Id = string.IsNullOrWhiteSpace(a.Id) ? "m-" + SettingsStore.NewId() : a.Id.Trim();
            a.Name = a.Name.Trim()[..Math.Min(30, a.Name.Trim().Length)];
            a.User = a.User.Trim();
            a.Kind = a.Kind is "gmail" or "outlook" or "yandex" ? a.Kind : "custom";
            a.Host = a.Host.Trim();
            a.Web = a.Web.Trim().StartsWith("https://", StringComparison.OrdinalIgnoreCase) ? a.Web.Trim() : "";
            if (!System.Text.RegularExpressions.Regex.IsMatch(a.Color, "^#[0-9a-fA-F]{6}$")) a.Color = "#4F8CFF";
            if (b.TryGetProperty("password", out var pw) && pw.GetString() is { Length: > 0 } pass) MailService.SetPassword(a.Id, pass);
            _core.Config.Update(c =>
            {
                var i = c.Mail.Accounts.FindIndex(x => x.Id == a.Id);
                if (i >= 0) c.Mail.Accounts[i] = a; else if (c.Mail.Accounts.Count < 8) c.Mail.Accounts.Add(a);
            }, notifyTablets: false);
            _ = Task.Run(() => _core.Mail.PollAllAsync());
            return Results.Json(new { id = a.Id });
        });
        app.MapDelete("/api/mail/account", (string id) =>
        {
            _core.Config.Update(c => c.Mail.Accounts.RemoveAll(x => x.Id == id), notifyTablets: false);
            MailService.Prune(_core.Config.Current.Mail.Accounts.Select(x => x.Id));
            _ = Task.Run(() => _core.Mail.PollAllAsync());
            return Results.Ok();
        });
        // "Bağlantıyı Dene": logs in once with the stored (or just typed) password and says what happened
        app.MapPost("/api/mail/test", async (HttpRequest req) =>
        {
            JsonElement b;
            try { b = await req.ReadFromJsonAsync<JsonElement>(Json.Options); } catch { return Results.BadRequest(); }
            var id = b.TryGetProperty("id", out var ie) ? ie.GetString() ?? "" : "";
            var a = _core.Config.Current.Mail.Accounts.FirstOrDefault(x => x.Id == id);
            if (a is null) return Results.BadRequest(new { error = "Önce hesabı kaydet" });
            try
            {
                var secrets = MailService.HasPassword(id);
                if (!secrets) return Results.Json(new { ok = false, error = "Şifre girilmemiş" });
                await _core.Mail.PollAllAsync();
                var st = (JsonElement)JsonSerializer.SerializeToElement(_core.Mail.Message(), Json.Options);
                var row = st.GetProperty("accounts").EnumerateArray().FirstOrDefault(x => x.GetProperty("id").GetString() == id);
                var err = row.ValueKind == JsonValueKind.Object && row.GetProperty("err").ValueKind == JsonValueKind.String ? row.GetProperty("err").GetString() : null;
                return Results.Json(new { ok = err is null, error = err, unread = row.ValueKind == JsonValueKind.Object ? row.GetProperty("unread").GetInt32() : 0 });
            }
            catch (Exception ex) { return Results.Json(new { ok = false, error = ex.Message }); }
        });

        app.MapGet("/api/notify", () =>
        {
            var n = _core.Config.Current.Notify;
            return Results.Json(new { n.Enabled, n.Toast, n.QuietFrom, n.QuietTo, n.Apps, access = _core.Notify.Status(), recent = _core.Notify.Recent() }, Json.Options);
        });
        // Windows' own notification settings (its "turn on do not disturb while playing a game" rule lives there)
        app.MapPost("/api/notify/windows", () =>
        {
            System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo("ms-settings:notifications") { UseShellExecute = true });
            return Results.Ok();
        });
        app.MapPost("/api/notify/access", async () => Results.Json(new { access = await _core.Notify.RequestAsync() }));
        app.MapPut("/api/notify", async (HttpRequest req) =>
        {
            NotifyConfig? b;
            try { b = await req.ReadFromJsonAsync<NotifyConfig>(Json.Options); } catch { return Results.BadRequest(); }
            if (b is null) return Results.BadRequest();
            static string Hm(string? s) => TimeOnly.TryParse(s, out var t) ? t.ToString("HH:mm") : "";
            var apps = b.Apps.Where(a => a.Name.Trim().Length is > 0 and < 120)
                .Select(a => new NotifyApp { Name = a.Name.Trim(), Privacy = a.Privacy is "title" or "app" ? a.Privacy : "full" })
                .DistinctBy(a => a.Name.ToLowerInvariant()).Take(50).ToList();
            _core.Config.Update(c =>
            {
                c.Notify.Enabled = b.Enabled; c.Notify.Toast = b.Toast;
                c.Notify.QuietFrom = Hm(b.QuietFrom); c.Notify.QuietTo = Hm(b.QuietTo);
                c.Notify.Apps = apps;
            }, notifyTablets: false);
            if (b.Enabled && _core.Notify.Status() != "allowed") await _core.Notify.RequestAsync();
            _core.Hub.BroadcastInfo("notifylist");
            return Results.Ok();
        });

        app.MapGet("/api/workmode", () =>
        {
            var w = _core.Config.Current.WorkMode;
            return Results.Json(new
            {
                w.Enabled, w.Bar, w.Browsers, w.Never,
                packs = _core.Work.Packs().Select(p => new
                {
                    p.Id, p.Name, p.Group, p.Procs, p.Keys, on = _core.Work.IsOn(p), builtin = p.Builtin,
                    changed = p.Builtin && w.Packs.Any(u => u.Id == p.Id),
                }),
            }, Json.Options);
        });
        app.MapGet("/api/workmode/windows", () => Results.Json(_core.Work.Windows(), Json.Options));
        app.MapPut("/api/workmode", async (HttpRequest req) =>
        {
            JsonElement b;
            try { b = await req.ReadFromJsonAsync<JsonElement>(Json.Options); } catch { return Results.BadRequest(); }
            if (b.TryGetProperty("enabled", out var en) && en.ValueKind is JsonValueKind.True or JsonValueKind.False) _core.Work.SetEnabled(en.GetBoolean());
            _core.Config.Update(c =>
            {
                if (b.TryGetProperty("bar", out var bar) && bar.ValueKind is JsonValueKind.True or JsonValueKind.False) c.WorkMode.Bar = bar.GetBoolean();
                if (b.TryGetProperty("browsers", out var br) && br.ValueKind is JsonValueKind.True or JsonValueKind.False) c.WorkMode.Browsers = br.GetBoolean();
                if (b.TryGetProperty("packOn", out var po) && po.ValueKind == JsonValueKind.Object && po.TryGetProperty("id", out var pid) && po.TryGetProperty("on", out var pon))
                {
                    var id = pid.GetString() ?? "";
                    var pack = _core.Work.Packs().FirstOrDefault(p => p.Id == id);
                    if (pack is not null && id == "browser") c.WorkMode.Browsers = pon.GetBoolean();
                    else if (pack is not null)
                    {
                        c.WorkMode.Toggled.Remove(id);
                        if (pon.GetBoolean() == pack.Off) c.WorkMode.Toggled.Add(id); // differs from its usual state
                    }
                }
                if (b.TryGetProperty("never", out var nv) && nv.ValueKind == JsonValueKind.Array)
                    c.WorkMode.Never = nv.EnumerateArray().Select(x => (x.GetString() ?? "").ToLowerInvariant()).Where(x => x.Length > 0).Distinct().Take(100).ToList();
            }, notifyTablets: false);
            _core.Work.OnForegroundNow();
            _core.Hub.BroadcastInfo("workmode");
            return Results.Ok();
        });
        // a changed built-in pack or a new one (the whole pack)
        app.MapPut("/api/workmode/pack", async (HttpRequest req) =>
        {
            WorkPack? p;
            try { p = await req.ReadFromJsonAsync<WorkPack>(Json.Options); } catch { return Results.BadRequest(); }
            if (p is null || p.Name.Trim().Length == 0 || p.Procs.Count == 0) return Results.BadRequest(new { error = "name and program needed" });
            p.Id = string.IsNullOrWhiteSpace(p.Id) ? "u-" + SettingsStore.NewId() : p.Id.Trim();
            p.Name = p.Name.Trim()[..Math.Min(40, p.Name.Trim().Length)];
            p.Procs = p.Procs.Select(x => x.Trim().ToLowerInvariant().Replace(".exe", "")).Where(x => x.Length is > 0 and < 80).Distinct().Take(20).ToList();
            p.Keys = p.Keys.Where(k => k.Name.Trim().Length > 0 && k.Combo.Trim().Length > 0).Take(32)
                .Select(k => k with { Name = k.Name.Trim()[..Math.Min(30, k.Name.Trim().Length)], Combo = k.Combo.Trim().ToLowerInvariant(), Icon = k.Icon.Length > 0 ? k.Icon : "keyboard" }).ToList();
            _core.Config.Update(c => { c.WorkMode.Packs.RemoveAll(x => x.Id == p.Id); c.WorkMode.Packs.Add(p); }, notifyTablets: false);
            _core.Work.OnForegroundNow();
            _core.Hub.BroadcastInfo("workmode");
            return Results.Json(new { id = p.Id });
        });
        // back to the built-in pack, or a new pack removed
        app.MapDelete("/api/workmode/pack", (string id) =>
        {
            _core.Config.Update(c => { c.WorkMode.Packs.RemoveAll(x => x.Id == id); c.WorkMode.Toggled.Remove(id); }, notifyTablets: false);
            _core.Work.OnForegroundNow();
            _core.Hub.BroadcastInfo("workmode");
            return Results.Ok();
        });

        // the to-do list
        app.MapGet("/api/usage", () => Results.Json(_core.Usage.Overview(), Json.Options));
        app.MapPut("/api/usage", async (HttpRequest req) =>
        {
            UsageConfig? u;
            try { u = await req.ReadFromJsonAsync<UsageConfig>(Json.Options); }
            catch { return Results.BadRequest(new { error = "bad json" }); }
            if (u is null) return Results.BadRequest();
            u.Categories = u.Categories.Where(kv => kv.Key.Length is > 0 and < 80 && UsageService.Cats.Contains(kv.Value))
                .Take(500).ToDictionary(kv => kv.Key.ToLowerInvariant(), kv => kv.Value);
            u.Exclude = u.Exclude.Where(x => x.Length is > 0 and < 80).Select(x => x.ToLowerInvariant()).Distinct().Take(200).ToList();
            u.Goals = u.Goals.Where(g => g.Target.Length is > 0 and < 80 && g.Minutes is > 0 and <= 1440).Take(30).ToList();
            u.SummaryDay = Math.Clamp(u.SummaryDay, -1, 6);
            u.SummaryHour = Math.Clamp(u.SummaryHour, 0, 23);
            _core.Usage.Save();
            _core.Config.Update(c => c.Usage = u, notifyTablets: false);
            _core.Hub.BroadcastInfo("usage");
            return Results.Json(_core.Usage.Overview(), Json.Options);
        });
        app.MapPost("/api/usage/clear", () => { _core.Usage.Clear(); return Results.Ok(); });
        // screenshots for the project page (see DeckHub.ShotRunAsync); body: { device, layout: {grid, pages}, look, prefix, wait }
        app.MapPost("/api/shots", async (HttpRequest req) =>
        {
            System.Text.Json.Nodes.JsonNode? b;
            try { b = await System.Text.Json.Nodes.JsonNode.ParseAsync(req.Body); } catch { return Results.BadRequest(); }
            if (b?["layout"] is null) return Results.BadRequest();
            try
            {
                await _core.Hub.ShotRunAsync((string?)b["device"] ?? "", b["layout"]!, b["look"] as System.Text.Json.Nodes.JsonObject,
                    (string?)b["prefix"] ?? "shot", (int?)b["wait"] ?? 3000);
                return Results.Json(new { ok = true, dir = DeckHub.ShotDir });
            }
            catch (Exception ex) { return Results.Json(new { error = ex.Message }); }
        });
        // the night clock for a few seconds on every tablet (to see a design or size change)
        app.MapPost("/api/desk/preview", () => { _core.Hub.Broadcast(new { t = "deskpreview", ms = 6000 }); return Results.Ok(); });
        // the weekly summary card, now (to see how it looks)
        app.MapPost("/api/usage/summary", () =>
        {
            _core.Hub.Broadcast(new { t = "welcome", title = "Haftalık Özet", hold = true, lines = _core.Usage.WeekLines() });
            return Results.Ok();
        });

        app.MapGet("/api/todos", () => Results.Json(_core.Config.Current.Todos, Json.Options));
        app.MapPut("/api/todos", async (HttpRequest req) =>
        {
            List<TodoItem>? list;
            try { list = await req.ReadFromJsonAsync<List<TodoItem>>(Json.Options); }
            catch { return Results.BadRequest(new { error = "bad json" }); }
            if (list is null || list.Count > 300) return Results.BadRequest(new { error = "bad list" });
            foreach (var t in list)
            {
                if (string.IsNullOrWhiteSpace(t.Id)) t.Id = SettingsStore.NewId();
                t.Text = (t.Text ?? "").Trim();
                if (t.Text.Length > 200) t.Text = t.Text[..200];
            }
            list.RemoveAll(t => t.Text.Length == 0);
            _core.Config.Update(c => c.Todos = list, notifyTablets: false);
            _core.Hub.BroadcastInfo("todo");
            return Results.Json(list, Json.Options);
        });

        // the photo frame's folder browser (the settings page runs on this PC)
        app.MapGet("/api/fs", (string? path, bool? images) => Results.Json(PhotoFrame.Browse(path, images == true), Json.Options));
        app.MapGet("/api/thumb", (string path) => PhotoFrame.Thumb(path) is { } jpg ? Results.Bytes(jpg, "image/jpeg") : Results.NotFound());

        app.MapGet("/api/apps", () => Results.Json(Icons.StartMenuApps(), Json.Options));

        app.MapGet("/api/icon", (string path) =>
        {
            var b64 = Icons.ForShortcut(new Shortcut { Kind = "app", Target = path });
            return b64 is null ? Results.NotFound() : Results.Bytes(Convert.FromBase64String(b64), "image/png");
        });

        // ---- the look (settings page → Ayarlar → Görünüm / Tablet)
        app.MapGet("/api/look", () =>
        {
            var view = _core.Look.View();
            return Results.Json(new { look = _core.Config.Current.Look, fonts = LookService.Fonts, wallpaperId = view?.Id }, Json.Options);
        });
        app.MapPut("/api/look", async (HttpRequest req) =>
        {
            LookConfig? body;
            try { body = await req.ReadFromJsonAsync<LookConfig>(Json.Options); }
            catch { return Results.BadRequest(); }
            var clean = LookService.Clean(body);
            var before = _core.Config.Current;
            clean.Wallpaper = before.Look.Wallpaper; // only uploading or removing changes this
            var accent = clean.WallpaperAccent && !before.Look.WallpaperAccent ? _core.Look.WallpaperAccent() : null;
            _core.Config.Update(c => { c.Look = clean; if (accent is not null) c.Accent = accent; }, notifyTablets: false);
            if (accent is not null) _core.Hub.BroadcastLayout(); // the hello message carries the accent
            _core.Hub.BroadcastLook();
            return Results.Json(new { look = _core.Config.Current.Look, accent = _core.Config.Current.Accent }, Json.Options);
        });
        app.MapPost("/api/wallpaper", async (HttpRequest req) =>
        {
            using var ms = new MemoryStream();
            await req.Body.CopyToAsync(ms);
            if (ms.Length == 0 || ms.Length > 30_000_000) return Results.BadRequest();
            var accentBefore = _core.Config.Current.Accent;
            var err = _core.Look.SetWallpaper(ms.ToArray());
            if (err is not null) return Results.Json(new { ok = false, err });
            if (_core.Config.Current.Accent != accentBefore) _core.Hub.BroadcastLayout();
            _core.Hub.BroadcastLook();
            return Results.Json(new { ok = true, accent = _core.Config.Current.Accent });
        });
        app.MapDelete("/api/wallpaper", () => { _core.Look.RemoveWallpaper(); _core.Hub.BroadcastLook(); return Results.Json(new { ok = true }); });
        app.MapGet("/api/wallpaper", () => _core.Look.View() is { } v ? Results.Bytes(v.Jpeg, "image/jpeg") : Results.NotFound());

        // ---- backup: everything but the paired tablets and the passwords
        app.MapGet("/api/export", (HttpContext ctx) =>
        {
            var c = _core.Config.Current;
            var data = new
            {
                app = "Revive Deck", version = Program.Version, exported = DateTimeOffset.Now,
                c.Name, c.Accent, c.Shortcuts, c.Grid, c.Pages, c.Look, c.ClaudeUsage, c.SteamGames, c.AllowPower, c.AllowKill,
                weather = new { c.Weather.City, c.Weather.Lat, c.Weather.Lon },
                obs = new { c.Obs.Enabled, c.Obs.Host, c.Obs.Port },
            };
            ctx.Response.Headers.ContentDisposition = $"attachment; filename=\"ReviveDeck-ayarlar-{DateTime.Now:yyyy-MM-dd}.json\"";
            return Results.Json(data, Json.Pretty);
        });
        app.MapPost("/api/import", async (HttpRequest req) =>
        {
            JsonElement b;
            try { b = await req.ReadFromJsonAsync<JsonElement>(Json.Options); }
            catch { return Results.Json(new { ok = false, err = "bad-file" }); }
            if (b.ValueKind != JsonValueKind.Object || !b.TryGetProperty("pages", out _) && !b.TryGetProperty("shortcuts", out _))
                return Results.Json(new { ok = false, err = "bad-file" });
            T? Read<T>(string name) where T : class
            {
                try { return b.TryGetProperty(name, out var v) ? v.Deserialize<T>(Json.Options) : null; } catch { return null; }
            }
            var shortcuts = Read<List<Shortcut>>("shortcuts");
            var pages = Read<List<Page>>("pages");
            var grid = Read<PageGrid>("grid");
            var look = Read<LookConfig>("look");
            bool? Flag(string name) => b.TryGetProperty(name, out var v) && v.ValueKind is JsonValueKind.True or JsonValueKind.False ? v.GetBoolean() : null;
            string? Text(string name) => b.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString() : null;
            _core.Config.Update(c =>
            {
                if (Text("name") is { } n) c.Name = n.Trim();
                if (ValidColor(Text("accent")) is { } a) c.Accent = a;
                if (shortcuts is not null)
                {
                    foreach (var s in shortcuts) { s.Id = string.IsNullOrWhiteSpace(s.Id) ? SettingsStore.NewId() : s.Id; s.Color = ValidColor(s.Color) ?? "#1E2633"; s.Icon = Layouts.IconName(s.Icon); }
                    c.Shortcuts = shortcuts.Take(64).ToList();
                }
                if (pages is not null) { var (g, p) = Layouts.Clean(grid ?? c.Grid, pages); c.Grid = g; c.Pages = p; }
                if (look is not null) { var l = LookService.Clean(look); l.Wallpaper = c.Look.Wallpaper; c.Look = l; }
                if (Flag("claudeUsage") is { } cu) c.ClaudeUsage = cu;
                if (Flag("steamGames") is { } sg) c.SteamGames = sg;
                if (Flag("allowPower") is { } ap) c.AllowPower = ap;
                if (Flag("allowKill") is { } ak) c.AllowKill = ak;
                if (b.TryGetProperty("weather", out var w) && w.ValueKind == JsonValueKind.Object)
                {
                    if (w.TryGetProperty("city", out var wc) && wc.ValueKind == JsonValueKind.String) c.Weather.City = wc.GetString() ?? "";
                    c.Weather.Lat = w.TryGetProperty("lat", out var la) && la.TryGetDouble(out var lat) ? lat : null;
                    c.Weather.Lon = w.TryGetProperty("lon", out var lo) && lo.TryGetDouble(out var lon) ? lon : null;
                    c.Weather.ResolvedFor = c.Weather.Lat is null ? null : c.Weather.City;
                    c.Weather.DisplayName = c.Weather.City;
                }
                if (b.TryGetProperty("obs", out var o) && o.ValueKind == JsonValueKind.Object)
                {
                    if (o.TryGetProperty("enabled", out var oe) && oe.ValueKind is JsonValueKind.True or JsonValueKind.False) c.Obs.Enabled = oe.GetBoolean();
                    if (o.TryGetProperty("host", out var oh) && oh.ValueKind == JsonValueKind.String) c.Obs.Host = oh.GetString() ?? c.Obs.Host;
                    if (o.TryGetProperty("port", out var op) && op.TryGetInt32(out var port)) c.Obs.Port = port;
                }
            });
            _core.Weather.Refresh();
            _core.Hub.BroadcastLook();
            return Results.Json(new { ok = true });
        });

        app.MapGet("/api/football/leagues", (string? sport) => Results.Json(FootballService.Leagues.Where(l => l.Sport == (sport ?? "soccer")), Json.Options));
        app.MapGet("/api/f1", () => Results.Json(_core.F1.State, Json.Options));
        app.MapGet("/api/football/teams", async (string? league, CancellationToken ct) => Results.Json(await _core.Football.TeamsAsync(league ?? "", ct), Json.Options));
        app.MapGet("/api/places", async (string? q, CancellationToken ct) => Results.Json(await WeatherService.SearchAsync(q ?? "", ct), Json.Options));

        app.MapPost("/api/firewall", () => Results.Json(new { ok = Firewall.AddRule() }));
    }

    private static string? ValidColor(string? c) =>
        c is { Length: 7 } && c[0] == '#' && c.Skip(1).All(Uri.IsHexDigit) ? c.ToUpperInvariant() : null;

    private static IResult Embedded(string file)
    {
        if (file.Contains("..") || file.Contains('/') || file.Contains('\\')) return Results.NotFound();
        var asm = Assembly.GetExecutingAssembly();
        var stream = asm.GetManifestResourceStream("www/" + file);
        if (stream is null) return Results.NotFound();
        var type = Path.GetExtension(file).ToLowerInvariant() switch
        {
            ".html" => "text/html; charset=utf-8",
            ".css" => "text/css; charset=utf-8",
            ".js" => "text/javascript; charset=utf-8",
            ".svg" => "image/svg+xml",
            ".png" => "image/png",
            ".ico" => "image/x-icon",
            _ => "application/octet-stream",
        };
        return Results.Stream(stream, type);
    }

    /// <summary>The addresses a tablet on the same network can use, best first (adapters with a gateway).</summary>
    /// <summary>The link the pairing QR holds (and the wizard sends over USB): addresses, port, code, the first 16
    /// characters of the certificate fingerprint. Kept under 106 characters, the QR's limit.</summary>
    public string PairLink(List<string> hosts, string code) =>
        $"revivedeck://pair?h={string.Join(',', hosts.Take(2))}&p={Program.DeckPort}&c={code}&f={_core.Certs.Fingerprint[..16]}";

    public static List<string> LanAddresses()
    {
        var list = new List<(string Ip, bool Gateway)>();
        try
        {
            foreach (var nic in NetworkInterface.GetAllNetworkInterfaces())
            {
                if (nic.OperationalStatus != OperationalStatus.Up || nic.NetworkInterfaceType == NetworkInterfaceType.Loopback) continue;
                var props = nic.GetIPProperties();
                var gw = props.GatewayAddresses.Any(g => g.Address.AddressFamily == AddressFamily.InterNetwork && !g.Address.Equals(IPAddress.Any));
                foreach (var a in props.UnicastAddresses)
                    if (a.Address.AddressFamily == AddressFamily.InterNetwork && !IPAddress.IsLoopback(a.Address))
                        list.Add((a.Address.ToString(), gw));
            }
        }
        catch { }
        return list.OrderByDescending(x => x.Gateway).Select(x => x.Ip).Distinct().ToList();
    }
}

/// <summary>ASP.NET Core's own messages go to the agent log (warnings and errors only).</summary>
internal sealed class LogSinkProvider : ILoggerProvider
{
    public ILogger CreateLogger(string categoryName) => new LogSink(categoryName);
    public void Dispose() { }

    private sealed class LogSink(string category) : ILogger
    {
        public IDisposable? BeginScope<TState>(TState state) where TState : notnull => null;
        public bool IsEnabled(LogLevel logLevel) => logLevel >= LogLevel.Warning;
        public void Log<TState>(LogLevel logLevel, EventId eventId, TState state, Exception? exception, Func<TState, Exception?, string> formatter)
        {
            if (!IsEnabled(logLevel)) return;
            var msg = $"[{category}] {formatter(state, exception)}";
            if (logLevel >= LogLevel.Error) ReviveDeck.Log.Error(msg, exception);
            else ReviveDeck.Log.Warn(msg);
        }
    }
}
