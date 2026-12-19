using System.Text.RegularExpressions;
using System.Collections.Concurrent;
using System.Net.WebSockets;
using System.Text.Json;
using System.Threading.Channels;
using Microsoft.AspNetCore.Http;

namespace ReviveDeck;

/// <summary>
/// The live channel to every connected tablet (one WebSocket each). Each tablet has its own send queue, so a slow
/// or sleeping tablet can never hold up the others or the PC.
/// </summary>
public sealed class DeckHub
{
    private readonly AgentCore _core;
    private readonly ConcurrentDictionary<long, Client> _clients = new();
    private long _nextId;
    private readonly Dictionary<string, LayoutParts> _layouts = new(); // by device id ("" = the shared layout)

    /// <summary>A layout before it is sent: each tablet gets the shortcuts and icons only when they are new to it.</summary>
    private sealed record LayoutParts(object Shortcuts, string ShortcutsKey, object Grid, object Pages, object? Portrait, Dictionary<string, string> Icons);
    private readonly object _layoutGate = new();

    public DeckHub(AgentCore core) => _core = core;

    public sealed record ClientInfo(string DeviceId, string Name, string Address, DateTimeOffset Since, int? Rtt);

    public bool HasClients => !_clients.IsEmpty;

    public List<ClientInfo> Connected =>
        _clients.Values.Select(c => new ClientInfo(c.Device.Id, c.Device.Name, c.Address, c.Since, c.Rtt)).ToList();

    public void Disconnect(string deviceId)
    {
        foreach (var c in _clients.Values.Where(c => c.Device.Id == deviceId))
            c.Abort();
    }

    public async Task HandleAsync(HttpContext ctx, PairedDevice device)
    {
        using var ws = await ctx.WebSockets.AcceptWebSocketAsync();
        var id = Interlocked.Increment(ref _nextId);
        var client = new Client(device, ws, ctx.Connection.RemoteIpAddress?.ToString() ?? "?");
        _clients[id] = client;
        Log.Info($"tablet connected: {device.Name} ({client.Address})");
        var seen = DateTimeOffset.Now;
        _core.Config.Update(c => { var d = c.Devices.FirstOrDefault(x => x.Id == device.Id); if (d is not null) d.LastSeen = seen; }, notifyTablets: false);

        using var cts = CancellationTokenSource.CreateLinkedTokenSource(ctx.RequestAborted);
        var sender = client.RunSenderAsync(cts.Token);

        try
        {
            var cfg = _core.Config.Current;
            client.Enqueue(Json.Bytes(new { t = "hello", name = cfg.DisplayName, ver = Program.Version, repo = Updater.Configured ? Updater.Repo : "", accent = cfg.Accent, tz = (int)TimeZoneInfo.Local.GetUtcOffset(DateTime.Now).TotalMinutes, now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds() }));
            SendLookTo(client, cts.Token);
            var firstLayout = await LayoutAsync(client.Device.Id);
            lock (client) client.Enqueue(LayoutBytes(client, firstLayout));
            SendMediaTo(client);
            if (_core.Sys.Last is { } sys) client.Enqueue(SysBytes(sys));
            foreach (var kind in new[] { "quota", "weather", "running", "todo", "obs", "discord", "mixicons", "mixer", "mic", "airplane", "procs", "onair", "presence", "netq", "lyrics", "market", "usageicons", "usage", "workmode", "notifyicons", "notifylist", "mail", "agents" }) client.Enqueue(InfoBytes(kind));
            foreach (var (lid, ldata) in _core.Football.Logos)
                if (ldata is not null && client.CoversSent.TryAdd("fl" + lid, true)) client.Enqueue(Json.Bytes(new { t = "flogo", id = lid, data = ldata }));
            client.Enqueue(InfoBytes("football"));
            client.Enqueue(InfoBytes("ai"));
            client.Enqueue(InfoBytes("f1"));
            SendGamesTo(client, cts.Token);
            if (ApkBytes() is { } apk) client.Enqueue(apk);

            await ReceiveLoopAsync(client, cts.Token);
        }
        catch (Exception ex) when (ex is WebSocketException or OperationCanceledException) { }
        catch (Exception ex) { Log.Error("tablet receive", ex); }
        finally
        {
            _clients.TryRemove(id, out _);
            client.Complete();
            cts.Cancel();
            try { await sender; } catch { }
            Log.Info($"tablet disconnected: {device.Name}");
        }
    }

    private async Task ReceiveLoopAsync(Client client, CancellationToken ct)
    {
        var buffer = new byte[8192];
        using var message = new MemoryStream();
        while (client.Socket.State == WebSocketState.Open && !ct.IsCancellationRequested)
        {
            var result = await client.Socket.ReceiveAsync(new ArraySegment<byte>(buffer), ct);
            if (result.MessageType == WebSocketMessageType.Close) return;
            message.Write(buffer, 0, result.Count);
            if (message.Length > 8_000_000) return; // the largest is a screenshot (a JPEG of the screen)
            if (!result.EndOfMessage) continue;
            var bytes = message.ToArray();
            message.SetLength(0);
            if (result.MessageType == WebSocketMessageType.Text) Handle(client, bytes);
        }
    }

    private void Handle(Client client, byte[] bytes)
    {
        JsonDocument doc;
        try { doc = JsonDocument.Parse(bytes); }
        catch { return; }
        using var docScope = doc;
        var msg = doc.RootElement;
        if (msg.ValueKind != JsonValueKind.Object) return;
        var type = Str(msg, "t");
        var n = msg.TryGetProperty("n", out var nEl) && nEl.ValueKind == JsonValueKind.Number && nEl.TryGetInt64(out var nv) ? nv : 0;

        switch (type)
        {
            case "ping":
                if (msg.TryGetProperty("rtt", out var rttEl) && rttEl.ValueKind == JsonValueKind.Number && rttEl.TryGetInt32(out var rtt)) client.Rtt = rtt;
                client.Enqueue(Json.Bytes(new { t = "pong", n }));
                break;

            case "shot":
                // a screenshot the settings page asked for: saved next to the config, nothing else is done with it
                try
                {
                    var data = Convert.FromBase64String(Str(msg, "data") ?? "");
                    var name = Regex.Replace(Str(msg, "name") ?? "shot", @"[^\w-]", "");
                    Directory.CreateDirectory(ShotDir);
                    var file = Path.Combine(ShotDir, $"{(name.Length > 0 ? name : "shot")}.jpg");
                    File.WriteAllBytes(file, data);
                    Log.Info($"screenshot from {client.Device.Name}: {file} ({data.Length / 1024} KB)");
                }
                catch (Exception ex) { Log.Warn($"screenshot: {ex.Message}"); }
                break;

            case "diag":
                // the tablet's own report: a crash (sent on the next connection) or a message that held its screen
                var dtext = Str(msg, "text") ?? "";
                Log.Warn($"tablet {client.Device.Name} {Str(msg, "kind")}: {dtext[..Math.Min(dtext.Length, 6000)]}");
                break;

            case "devinfo":
                var info = msg;
                _core.Config.Update(c =>
                {
                    if (c.Devices.FirstOrDefault(x => x.Id == client.Device.Id) is not { } d) return;
                    static string? Cut(string? s) => s is null ? null : s[..Math.Min(s.Length, 60)];
                    d.Model = Cut(Str(info, "model"));
                    d.Android = Cut(Str(info, "android"));
                    d.AppVersion = Cut(Str(info, "ver"));
                    d.Battery = Int(info, "batt") is { } bt && bt is >= 0 and <= 100 ? bt : null;
                    d.Charging = Bool(info, "chg") == true;
                    d.Wifi = Int(info, "wifi") is { } wf && wf is < 0 and > -127 ? wf : null;
                }, notifyTablets: false);
                break;

            case "vault":
                // the password vault: only paired tablets reach this socket; each one is unlocked on its own
                var vdev = client.Device.Id;
                try
                {
                    switch (Str(msg, "a"))
                    {
                        case "unlock":
                            var (verr, vval) = _core.Vault.Unlock(vdev, Str(msg, "p") ?? "");
                            Log.Info($"vault: unlock from {client.Device.Name}: {verr ?? "ok"}");
                            client.Enqueue(Json.Bytes(_core.Vault.State(vdev, verr, vval)));
                            break;
                        case "lock":
                            _core.Vault.Lock(vdev);
                            client.Enqueue(Json.Bytes(_core.Vault.State(vdev)));
                            break;
                        case "show":
                            var vid = Str(msg, "id") ?? "";
                            var pw = _core.Vault.Show(vdev, vid);
                            client.Enqueue(pw is null ? Json.Bytes(_core.Vault.State(vdev)) : Json.Bytes(new { t = "vaultpw", id = vid, pw }));
                            break;
                        case "type":
                            var typed = _core.Vault.Type(vdev, Str(msg, "id") ?? "", Str(msg, "f") == "pass");
                            client.Enqueue(Ack(n, typed ? null : "locked"));
                            if (!typed) client.Enqueue(Json.Bytes(_core.Vault.State(vdev)));
                            break;
                        default:
                            client.Enqueue(Json.Bytes(_core.Vault.State(vdev)));
                            break;
                    }
                }
                catch (Exception ex) { Log.Warn($"vault: {ex.Message}"); client.Enqueue(Json.Bytes(new { t = "vault", has = true, open = false, err = "error" })); }
                break;

            case "agentok":
                // only paired tablets reach this socket; the request id must match a waiting request
                var aid = Str(msg, "id") ?? "";
                var allow = msg.TryGetProperty("allow", out var av) && av.ValueKind == JsonValueKind.True;
                var decided = _core.Agent.Decide(aid, allow);
                Log.Info($"agent: answer from {client.Device.Name}: {(allow ? "allow" : "deny")} ({(decided ? "applied" : "expired")})");
                client.Enqueue(Ack(n, decided ? null : "expired"));
                break;

            case "mailopen":
                var mid = Str(msg, "id") ?? "";
                _ = Task.Run(() => { try { _core.Mail.Open(mid); } catch (Exception ex) { Log.Warn($"mail: open {ex.Message}"); } });
                break;

            case "notif":
                var na = Str(msg, "a") ?? "";
                var nid = msg.TryGetProperty("id", out var nidv) && nidv.ValueKind == JsonValueKind.Number ? nidv.GetUInt32() : 0u;
                _ = Task.Run(() => { try { _core.Notify.Command(na, nid); } catch (Exception ex) { Log.Warn($"notify: {ex.Message}"); } });
                break;

            case "work":
                var wa = Str(msg, "a") ?? "";
                var wapp = Str(msg, "app") ?? "";
                var wi = Int(msg, "i") ?? -1;
                _ = Task.Run(() =>
                {
                    string? err = null;
                    try
                    {
                        if (wa == "toggle") _core.Work.SetEnabled(!_core.Config.Current.WorkMode.Enabled);
                        else if (wa == "never") _core.Work.Never(wapp);
                        else err = _core.Work.Press(wapp, wi);
                    }
                    catch (Exception ex) { err = ex.Message; }
                    client.Enqueue(Ack(n, err));
                    if (err is not null) client.Enqueue(Json.Bytes(new { t = "workerr", text = err }));
                });
                break;

            case "run":
                var shortcutId = Str(msg, "id") ?? "";
                // Off the receive loop at once: the next tap is read while this one runs.
                _ = Task.Run(() =>
                {
                    var err = _core.Shortcuts.Run(shortcutId);
                    client.Enqueue(Ack(n, err));
                });
                break;

            case "media":
                var action = Str(msg, "a") ?? "";
                var value = msg.TryGetProperty("v", out var mv) && mv.ValueKind == JsonValueKind.Number ? mv.GetDouble() : 0;
                var source = Str(msg, "id") ?? "";
                _ = Task.Run(async () =>
                {
                    string? err = null;
                    try
                    {
                        if (action == "sleep") _core.Media.Sleep((int)Math.Clamp(value, -1, 240));
                        else if (action == "source") _core.Media.Choose(source);
                        else if (!await _core.Media.CommandAsync(action, value)) err = "no-player";
                    }
                    catch (Exception ex) { err = ex.Message; }
                    client.Enqueue(Ack(n, err));
                });
                break;

            case "obs":
                var obsAction = Str(msg, "a") ?? "";
                var obsArgs = msg.Clone(); // the document is disposed when this method returns
                _ = Task.Run(async () => client.Enqueue(Ack(n, await _core.Obs.CommandAsync(obsAction, obsArgs))));
                break;

            // touchpad: in order and at once, on the receive loop itself (no ack; there are dozens a second)
            case "mouse":
                MouseSender.Move(Int(msg, "dx") ?? 0, Int(msg, "dy") ?? 0);
                break;
            case "click":
                MouseSender.Button(Str(msg, "b") ?? "left", Str(msg, "a") ?? "click");
                break;
            case "scroll":
                MouseSender.Scroll(Int(msg, "dy") ?? 0, Int(msg, "dx") ?? 0);
                break;
            // keyboard widget: text is typed as is (any PC keyboard layout); keys and combos by name
            case "kb":
                var kbText = Str(msg, "s");
                if (!string.IsNullOrEmpty(kbText)) KeyPresser.TypeString(kbText.Length > 64 ? kbText[..64] : kbText);
                else if (Str(msg, "k") is { Length: > 0 and <= 40 } kbKey && KeyPresser.SendCombos(kbKey) is { } kbErr) Log.Warn($"keyboard: {kbErr}");
                break;

            case "appvol":
                var appId = Str(msg, "id") ?? "";
                var appVol = Int(msg, "v");
                bool? appMute = Bool(msg, "mute");
                _ = Task.Run(() =>
                {
                    string? err;
                    try { err = _core.Mixer.SetApp(appId, appVol, appMute); _core.Mixer.Refresh(); }
                    catch (Exception ex) { err = ex.Message; }
                    client.Enqueue(Ack(n, err));
                });
                break;

            case "mic":
                bool? micMute = Bool(msg, "mute");
                var micVol = Int(msg, "v");
                var micAll = Bool(msg, "all") == true;
                _ = Task.Run(() =>
                {
                    string? err;
                    try { err = _core.Mixer.SetMic(micMute, micVol, micAll); _core.Mixer.Refresh(); }
                    catch (Exception ex) { err = ex.Message; }
                    client.Enqueue(Ack(n, err));
                });
                break;

            case "power":
                var powerAction = Str(msg, "a") ?? "";
                if (!_core.Config.Current.AllowPower && powerAction is not ("lock" or "monitors" or "airplane")) { client.Enqueue(Ack(n, "not-allowed")); break; }
                Log.Info($"power from {client.Device.Name}: {powerAction}");
                _ = Task.Run(() =>
                {
                    client.Enqueue(Ack(n, Power.Run(powerAction)));
                    if (powerAction == "airplane") BroadcastInfo("airplane");
                });
                break;

            case "todo":
                // ticked or unticked on the tablet
                var todoId = Str(msg, "id") ?? "";
                var done = msg.TryGetProperty("done", out var doneEl) && doneEl.ValueKind == JsonValueKind.True;
                _core.Config.Update(c =>
                {
                    var item = c.Todos.FirstOrDefault(x => x.Id == todoId);
                    if (item is not null) { item.Done = done; item.DoneAt = done ? DateTimeOffset.UtcNow.ToUnixTimeMilliseconds() : 0; }
                }, notifyTablets: false);
                BroadcastInfo("todo");
                client.Enqueue(Ack(n, null));
                break;

            case "updcheck":
                // "Güncellemeleri Denetle" in the tablet's About card: ask GitHub, then tell this tablet what was found
                _ = Task.Run(async () =>
                {
                    try { await _core.Updates.CheckAsync(CancellationToken.None); } catch { }
                    var st = _core.Updates.State;
                    if (ApkBytes() is { } apkOffer) client.Enqueue(apkOffer); // first, so the tablet knows its own state when the answer comes
                    client.Enqueue(Json.Bytes(new { t = "updcheck", available = st.Available, latest = st.Latest, current = st.Current, error = st.Error }));
                });
                break;

            case "photo":
                // the photo frame asks for picture number n of its folder (or its single photo), at its own size;
                // the path comes from the widget's settings on the PC, never from the tablet
                var photoWidget = Str(msg, "w") ?? "";
                var photoIndex = Math.Max(0, Int(msg, "n") ?? 0);
                var photoSide = Math.Clamp(Int(msg, "px") ?? 1024, 240, 1600);
                var spec = _core.Config.Current.AllPages().SelectMany(p => p.Widgets).FirstOrDefault(x => x.Id == photoWidget && x.Type == "photo");
                _ = Task.Run(() =>
                {
                    var o = spec?.Opt ?? new Dictionary<string, string>();
                    var one = o.GetValueOrDefault("mode") == "one";
                    var files = one
                        ? (o.GetValueOrDefault("file") is { } f && File.Exists(f) && PhotoFrame.IsPicture(f) ? [f] : new List<string>())
                        : PhotoFrame.Pictures(o.GetValueOrDefault("folder") ?? "", o.GetValueOrDefault("shuffle") == "1");
                    if (files.Count == 0) { client.Enqueue(Json.Bytes(new { t = "photo", w = photoWidget, n = 0, count = 0 })); return; }
                    // an unreadable file is skipped, up to a few in a row
                    for (int tries = 0; tries < Math.Min(5, files.Count); tries++)
                    {
                        var i = (photoIndex + tries) % files.Count;
                        var jpeg = PhotoFrame.Load(files[i], photoSide);
                        if (jpeg is null) continue;
                        client.Enqueue(Json.Bytes(new { t = "photo", w = photoWidget, n = i, count = files.Count, data = Convert.ToBase64String(jpeg) }));
                        return;
                    }
                    client.Enqueue(Json.Bytes(new { t = "photo", w = photoWidget, n = photoIndex, count = files.Count, err = "unreadable" }));
                });
                break;


            case "kill":
                var procName = Str(msg, "name") ?? "";
                if (!_core.Config.Current.AllowKill) { client.Enqueue(Ack(n, "not-allowed")); break; }
                Log.Info($"end process from {client.Device.Name}: {procName}");
                _ = Task.Run(() => client.Enqueue(Ack(n, TaskWatch.Kill(procName))));
                break;

            case "discord":
                var discordAction = Str(msg, "a") ?? "";
                _ = Task.Run(async () => client.Enqueue(Ack(n, await _core.Discord.TabletCommandAsync(discordAction))));
                break;

            case "game":
                var gameId = Str(msg, "id") ?? "";
                _ = Task.Run(() => client.Enqueue(Ack(n, gameId.Contains(':') ? _core.StoreGames.Launch(gameId) : SteamShelf.Launch(gameId))));
                break;

            case "vol":
                int? volume = msg.TryGetProperty("v", out var vEl) && vEl.ValueKind == JsonValueKind.Number && vEl.TryGetInt32(out var v) ? v : null;
                bool? mute = msg.TryGetProperty("mute", out var mEl) && mEl.ValueKind is JsonValueKind.True or JsonValueKind.False ? mEl.GetBoolean() : null;
                _ = Task.Run(() =>
                {
                    string? err = null;
                    try { _core.Volume.Set(volume, mute); }
                    catch (Exception ex) { err = ex.Message; }
                    client.Enqueue(Ack(n, err));
                });
                break;
        }
    }

    /// <summary>Icons some widgets draw that the tablet does not have built in (power buttons and the like).</summary>
    private static readonly string[] WidgetIcons = ["lock", "desktop_access_disabled", "bedtime", "flight", "restart_alt", "power_settings_new", "pause", "play_arrow", "light_mode"];

    private static byte[] Ack(long n, string? err) => Json.Bytes(new { t = "ack", n, ok = err is null, err });

    private static int? Int(JsonElement e, string name) =>
        e.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.Number && v.TryGetInt32(out var i) ? i : null;

    private static bool? Bool(JsonElement e, string name) =>
        e.TryGetProperty(name, out var v) && v.ValueKind is JsonValueKind.True or JsonValueKind.False ? v.GetBoolean() : null;

    private static string? Str(JsonElement e, string name) =>
        e.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString() : null;

    // ------------------------------------------------------------------ broadcasts

    public void BroadcastSys(SysSnapshot s)
    {
        if (_clients.IsEmpty) return;
        var bytes = SysBytes(s);
        foreach (var c in _clients.Values) c.Enqueue(bytes, droppable: true);
    }

    private static byte[] SysBytes(SysSnapshot s) => Json.Bytes(new { t = "sys", cpu = s.Cpu, ram = s.Ram, gpu = s.Gpu, net = s.Net, disks = s.Disks, uptime = s.Uptime });

    public void BroadcastMedia()
    {
        foreach (var c in _clients.Values) SendMediaTo(c);
    }

    private void SendMediaTo(Client c)
    {
        var m = _core.Media.State;
        var (vol, muted) = _core.Volume.Read();
        if (m.ArtId is not null && _core.Media.Art is { } art && art.Id == m.ArtId && c.ArtId != art.Id)
        {
            c.Enqueue(Json.Bytes(new { t = "art", id = art.Id, data = art.Data }));
            c.ArtId = art.Id;
        }
        // the position now (counted on from when Windows measured it, while playing): the tablet counts on from here
        var pos = m.Pos;
        if (m.Playing && m.PosAt > 0) pos += (DateTimeOffset.Now.ToUnixTimeMilliseconds() - m.PosAt) / 1000.0;
        if (m.Dur > 0) pos = Math.Min(pos, m.Dur);
        c.Enqueue(Json.Bytes(new { t = "media", has = m.Has, title = m.Title, artist = m.Artist, app = m.App, playing = m.Playing, artId = m.ArtId,
            album = m.Album, pos = Math.Round(pos, 1), dur = Math.Round(m.Dur, 1), shuffle = m.Shuffle, repeat = m.Repeat, canSeek = m.CanSeek,
            sources = _core.Media.Sources.Select(x => new { id = x.Id, name = x.Name }), source = _core.Media.Chosen, sleepAt = _core.Media.SleepAt,
            now = DateTimeOffset.Now.ToUnixTimeMilliseconds(), // the tablet's clock may be off: the sleep timer counts from the difference
            key = LyricsService.SongKey(m.Artist, m.Title), vol, muted }));
    }

    public void BroadcastInfo(string kind)
    {
        if (_clients.IsEmpty) return;
        var bytes = InfoBytes(kind);
        foreach (var c in _clients.Values) c.Enqueue(bytes);
    }

    /// <summary>A one-off message to every tablet.</summary>
    public void Broadcast(object message)
    {
        if (_clients.IsEmpty) return;
        var bytes = Json.Bytes(message);
        foreach (var c in _clients.Values) c.Enqueue(bytes);
    }

    public int ClientCount => _clients.Count;

    /// <summary>The music's 24 bands, to every tablet (no ack, no queue build-up: an old frame is simply replaced).</summary>
    public void BroadcastViz(byte[] bands)
    {
        if (_clients.IsEmpty) return;
        var bytes = Json.Bytes(new { t = "viz", b = Convert.ToBase64String(bands) });
        foreach (var c in _clients.Values) c.Enqueue(bytes, droppable: true); // a slow tablet skips frames
    }

    /// <summary>A club logo is ready: to every tablet that does not have it yet.</summary>
    /// <summary>The tablet app for this PC version (each tablet compares it with its own and offers the update).</summary>
    private byte[]? ApkBytes() =>
        _core.Updates.ApkVersion is { } v && _core.Updates.ApkPath is { } p && File.Exists(p)
            ? Json.Bytes(new { t = "apk", ver = v, size = new FileInfo(p).Length })
            : null;

    public void BroadcastApk()
    {
        if (ApkBytes() is not { } bytes) return;
        foreach (var c in _clients.Values) c.Enqueue(bytes);
    }

    public void BroadcastLogo(string id)
    {
        var data = _core.Football.Logos.FirstOrDefault(kv => kv.Key == id).Value;
        if (data is null) return;
        byte[]? bytes = null;
        foreach (var c in _clients.Values)
            if (c.CoversSent.TryAdd("fl" + id, true)) c.Enqueue(bytes ??= Json.Bytes(new { t = "flogo", id, data }));
    }

    /// <summary>The information cards. A card the user has not set up is sent as "off", so the tablet hides it.</summary>
    private byte[] InfoBytes(string kind)
    {
        var cfg = _core.Config.Current;
        switch (kind)
        {
            case "quota":
                var q = _core.Claude.State;
                return Json.Bytes(new { t = "quota", on = cfg.ClaudeUsage, signedIn = q.SignedIn, plan = q.Plan, limits = q.Limits, error = q.Error, updated = q.Updated });
            case "weather":
                var w = _core.Weather.State;
                return Json.Bytes(new { t = "weather", on = w is not null, city = w?.City, temp = w?.Temp, code = w?.Code, isDay = w?.IsDay, wind = w?.Wind, days = w?.Days });
            case "mixer":
                return Json.Bytes(new { t = "mixer", apps = _core.Mixer.Apps });
            case "airplane":
                return Json.Bytes(new { t = "airplane", on = Airplane.On });
            case "mixicons":
                return Json.Bytes(new { t = "mixicons", icons = _core.Mixer.IconsSnapshot() });
            case "running":
                return Json.Bytes(new { t = "running", ids = _core.RunningNow });
            case "todo":
                return Json.Bytes(new { t = "todo", items = cfg.Todos });
            case "presence":
                return Json.Bytes(_core.Presence.Message());
            case "lyrics":
                return Json.Bytes(new { t = "lyrics", key = _core.Lyrics.Key, lines = _core.Lyrics.Lines });
            case "netq":
                return Json.Bytes(_core.Net.Message());
            case "mail":
                return Json.Bytes(_core.Mail.Message());
            case "agents":
                return Json.Bytes(_core.Agent.Message());
            case "notifyicons":
                return Json.Bytes(new { t = "notifyicons", icons = _core.Notify.IconsSnapshot() });
            case "notifylist":
                return Json.Bytes(_core.Notify.Message());
            case "workmode":
                return Json.Bytes(_core.Work.Message());
            case "usage":
                return Json.Bytes(_core.Usage.Message());
            case "usageicons":
                return Json.Bytes(new { t = "usageicons", icons = _core.Usage.IconsSnapshot() });
            case "market":
                return Json.Bytes(_core.Market.Message());
            case "welcome":
                return Json.Bytes(new { t = "welcome", lines = _core.Presence.WelcomeLines });
            case "mic":
                return Json.Bytes(new { t = "mic", mic = _core.Mixer.Mic });
            case "f1":
                var f1 = _core.F1.State;
                return Json.Bytes(new { t = "f1", ok = f1.Ok, gp = f1.Gp, live = f1.Live, sessions = f1.Sessions, order = f1.Order, orderOf = f1.OrderOf,
                    nextGp = f1.NextGp, nextWhen = f1.NextWhen, seasonOver = f1.SeasonOver });
            case "ai":
                return Json.Bytes(new { t = "ai", codex = _core.Ai.Codex, copilot = _core.Ai.Copilot });
            case "football":
                return Json.Bytes(new { t = "football", matches = _core.Football.Matches });
            case "procs":
                return Json.Bytes(new { t = "procs", list = _core.Procs.Top, canKill = cfg.AllowKill });
            case "onair":
                var air = _core.OnAirNow;
                return Json.Bytes(new { t = "onair", mic = air.Mic, cam = air.Cam, micApps = air.MicApps, camApps = air.CamApps });
            case "discord":
                var dc = _core.Discord.State;
                return Json.Bytes(new { t = "discord", on = cfg.Discord.Enabled, dc.Connected, dc.Authorized, dc.Mute, dc.Deaf, dc.Channel, dc.Members, dc.Error });
            default:
                var o = _core.Obs.State;
                return Json.Bytes(new
                {
                    t = "obs", on = cfg.Obs.Enabled, o.Connected, o.Streaming, o.Recording, o.RecordPaused, o.Scene, o.Scenes,
                    o.Replay, o.VirtualCam, o.StreamStart, o.RecordStart, sources = o.Sources ?? new List<ObsSource>(), inputs = o.Inputs ?? new List<ObsInput>(),
                    now = DateTimeOffset.Now.ToUnixTimeMilliseconds(), // the tablet's clock may be off: timers use the difference
                });
        }
    }

    // ------------------------------------------------------------------ look (theme, wallpaper, font)

    public static string ShotDir => Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "ReviveDeck", "shots");

    /// <summary>
    /// Screenshots for the project page: the tablet gets a made-up layout (never saved), each of its pages is opened
    /// and photographed, then the real layout and look come back. look: fields laid over the look message
    /// (for example a light theme), or null. extra: messages sent before the shots (a night clock preview).
    /// </summary>
    public async Task ShotRunAsync(string devicePrefix, System.Text.Json.Nodes.JsonNode layout, System.Text.Json.Nodes.JsonObject? look, string prefix, int waitMs)
    {
        var c = _clients.Values.FirstOrDefault(x => x.Device.Id.StartsWith(devicePrefix, StringComparison.Ordinal))
            ?? throw new InvalidOperationException("no such tablet online");
        if (look is not null)
        {
            var lm = System.Text.Json.Nodes.JsonNode.Parse(LookBytes())!.AsObject();
            foreach (var kv in look) lm[kv.Key] = kv.Value?.DeepClone();
            c.Enqueue(System.Text.Encoding.UTF8.GetBytes(lm.ToJsonString()));
        }
        var real = await LayoutAsync(c.Device.Id);
        var pages = layout["pages"]!.AsArray();
        var names = pages.Select(p => (string?)p?["icon"]).Concat(WidgetIcons)
            .Concat(pages.SelectMany(p => p!["widgets"]!.AsArray()).SelectMany(w => (w?["opt"] as System.Text.Json.Nodes.JsonObject)?.Where(kv => kv.Key.EndsWith("icon")).Select(kv => (string?)kv.Value) ?? []));
        var icons = IconSet.Pick(names).Concat(real.Icons).GroupBy(kv => kv.Key).ToDictionary(g => g.Key, g => g.First().Value);
        var msg = new System.Text.Json.Nodes.JsonObject
        {
            ["t"] = "layout",
            ["shortcuts"] = System.Text.Json.Nodes.JsonNode.Parse(Json.Bytes(real.Shortcuts)),
            ["grid"] = layout["grid"]?.DeepClone() ?? System.Text.Json.Nodes.JsonNode.Parse(Json.Bytes(real.Grid)),
            ["pages"] = pages.DeepClone(),
            ["portrait"] = null,
            ["icons"] = System.Text.Json.Nodes.JsonNode.Parse(Json.Bytes(icons)),
        };
        c.Enqueue(Json.Bytes(new { t = "shotmode", on = true }));
        lock (c) { c.Enqueue(System.Text.Encoding.UTF8.GetBytes(msg.ToJsonString())); c.ShortcutsKey = null; }
        await Task.Delay(1500);
        for (var i = 0; i < pages.Count; i++)
        {
            c.Enqueue(Json.Bytes(new { t = "gopage", i }));
            await Task.Delay(waitMs);
            if ((bool?)pages[i]?["night"] == true) { c.Enqueue(Json.Bytes(new { t = "deskpreview", ms = 6000 })); await Task.Delay(2500); }
            c.Enqueue(Json.Bytes(new { t = "shot", name = $"{prefix}-{i + 1:00}-{(string?)pages[i]?["shot"] ?? "page"}" }));
            await Task.Delay(2500);
        }
        // back to the real layout and look
        c.Enqueue(Json.Bytes(new { t = "shotmode", on = false }));
        lock (c) c.Enqueue(LayoutBytes(c, real));
        SendLookTo(c, CancellationToken.None);
    }

    public void BroadcastLook()
    {
        foreach (var c in _clients.Values) SendLookTo(c, CancellationToken.None);
    }

    private byte[] LookBytes()
    {
        var l = _core.Config.Current.Look;
        var today = _core.Weather.State?.Days.FirstOrDefault();
        var view = _core.Look.View();
        return Json.Bytes(new
        {
            t = "look", style = l.Style, cards = l.Cards, menu = l.Menu, theme = l.Theme, auto = l.Auto, lightFrom = l.LightFrom, darkFrom = l.DarkFrom,
            sunrise = today?.Sunrise, sunset = today?.Sunset,
            bg = l.Background, wallpaper = view?.Id, card = l.CardOpacity, font = l.Font,
            haptics = l.Haptics, swipe = l.Swipe, cycle = l.Cycle, gap = l.Gap, tabs = l.Tabs,
            header = new { name = l.ShowName, latency = l.ShowLatency, battery = l.ShowBattery, version = l.ShowVersion },
            night = new { on = l.NightDim, level = l.NightLevel, from = l.NightFrom, to = l.NightTo },
            desk = new { on = l.DeskOn, dim = l.DeskDim, clock = Math.Max(l.DeskClock, l.DeskDim), level = l.DeskLevel, face = l.DeskFace, color = l.DeskColor, size = l.DeskSize },
            care = new { shift = l.Shift, shiftMin = l.ShiftMinutes, bright = l.AutoBright, refresh = l.Refresh, refreshAt = l.RefreshAt, nightDark = l.NightDark },
        });
    }

    /// <summary>The look first (small); the wallpaper and the font files only when this tablet does not have them yet.</summary>
    private void SendLookTo(Client c, CancellationToken ct)
    {
        c.Enqueue(LookBytes());
        var l = _core.Config.Current.Look;
        var view = _core.Look.View();
        if (view is { } v && c.WallpaperId != v.Id)
        {
            c.WallpaperId = v.Id;
            c.Enqueue(Json.Bytes(new { t = "wallpaper", id = v.Id, data = Convert.ToBase64String(v.Jpeg) }));
        }
        if (l.Font != "" && c.Font != l.Font)
        {
            var family = l.Font;
            c.Font = family;
            _ = Task.Run(async () =>
            {
                var files = await _core.Look.FontAsync(family, ct);
                if (files is { } f && c.Socket.State == WebSocketState.Open)
                    c.Enqueue(Json.Bytes(new { t = "font", family, regular = Convert.ToBase64String(f.Regular), bold = Convert.ToBase64String(f.Bold) }));
                else c.Font = null;
            });
        }
    }

    public void BroadcastGames()
    {
        foreach (var c in _clients.Values) SendGamesTo(c, CancellationToken.None);
    }

    /// <summary>The lists first (small), then each cover the tablet does not have yet, one by one in the background.</summary>
    private void SendGamesTo(Client c, CancellationToken ct)
    {
        var on = _core.Config.Current.SteamGames;
        var steam = on && _core.Steam.SteamPath is not null ? _core.Steam.Games : [];
        var others = on ? _core.StoreGames.Games : [];
        c.Enqueue(Json.Bytes(new
        {
            t = "games", on,
            games = steam.Select(g => new { id = g.Id, name = g.Name }),
            others = others.Select(g => new { id = g.Id, name = g.Name, store = g.Store }),
        }));
        if (!on) return;
        _ = Task.Run(async () =>
        {
            var jobs = steam.Take(80).Select(g => (g.Id, (Func<Task<string?>>)(() => _core.Steam.CoverAsync(g.Id, ct))))
                .Concat(others.Take(60).Select(g => (g.Id, (Func<Task<string?>>)(() => _core.StoreGames.CoverAsync(g.Id, ct)))));
            foreach (var (id, load) in jobs)
            {
                if (ct.IsCancellationRequested || c.Socket.State != WebSocketState.Open) return;
                if (!c.CoversSent.TryAdd(id, true)) continue;
                try
                {
                    var data = await load();
                    if (data is not null) c.Enqueue(Json.Bytes(new { t = "cover", id, data }));
                }
                catch (OperationCanceledException) { return; }
                catch (Exception ex) { Log.Warn($"cover {id}: {ex.Message}"); }
            }
        });
    }

    public void BroadcastLayout()
    {
        lock (_layoutGate) _layouts.Clear();
        if (_clients.IsEmpty) return;
        _ = Task.Run(async () =>
        {
            var cfg = _core.Config.Current;
            var hello = Json.Bytes(new { t = "hello", name = cfg.DisplayName, ver = Program.Version, repo = Updater.Configured ? Updater.Repo : "", accent = cfg.Accent, tz = (int)TimeZoneInfo.Local.GetUtcOffset(DateTime.Now).TotalMinutes, now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds() });
            foreach (var c in _clients.Values)
            {
                var parts = await LayoutAsync(c.Device.Id);
                // two quick edits: the one that sends the shortcuts must also be queued first
                lock (c) { c.Enqueue(hello); c.Enqueue(LayoutBytes(c, parts)); }
            }
        });
    }

    /// <summary>
    /// The layout message for one tablet. The shortcut list (with the programs' icon pictures) and the icons' path
    /// data are most of its size, and an edit on the settings page rarely changes them: they go only when this
    /// tablet does not have them yet, so moving or resizing a widget sends a few kilobytes instead of hundreds.
    /// </summary>
    private byte[] LayoutBytes(Client c, LayoutParts l)
    {
        // tablet apps before 0.9.51 need the list in every layout message
        var ver = _core.Config.Current.Devices.FirstOrDefault(d => d.Id == c.Device.Id)?.AppVersion;
        var knows = Version.TryParse(ver, out var v) && v >= new Version(0, 9, 51);
        var sameShortcuts = knows && c.ShortcutsKey == l.ShortcutsKey;
        c.ShortcutsKey = l.ShortcutsKey;
        var icons = l.Icons.Where(kv => c.IconsSent.TryGetValue(kv.Key, out var d) is false || d != kv.Value)
            .ToDictionary(kv => kv.Key, kv => kv.Value);
        foreach (var kv in icons) c.IconsSent[kv.Key] = kv.Value;
        var bytes = sameShortcuts
            ? Json.Bytes(new { t = "layout", grid = l.Grid, pages = l.Pages, portrait = l.Portrait, icons })
            : Json.Bytes(new { t = "layout", shortcuts = l.Shortcuts, grid = l.Grid, pages = l.Pages, portrait = l.Portrait, icons });
        if (bytes.Length > 64 * 1024) Log.Info($"layout to {c.Device.Name}: {bytes.Length / 1024} KB");
        return bytes;
    }

    private Task<LayoutParts> LayoutAsync(string deviceId)
    {
        var key = _core.Config.Current.DeviceLayouts.ContainsKey(deviceId) ? deviceId : "";
        lock (_layoutGate) if (_layouts.TryGetValue(key, out var cached)) return Task.FromResult(cached);
        return Task.Run(() =>
        {
            var cfg = _core.Config.Current;
            var (grid, pages) = cfg.LayoutFor(key == "" ? null : key);
            var upright = cfg.PortraitFor(key == "" ? null : key);
            var portrait = upright is { } u ? new { grid = u.Grid, pages = u.Pages } : null;
            var allPages = pages.Concat(upright?.Pages ?? []).ToList();
            var shortcuts = cfg.Shortcuts
                .Select(s => new
                {
                    id = s.Id, label = s.Label, color = s.Color, kind = s.Kind,
                    // a chosen Material icon wins; otherwise the program's own icon, else one for the kind
                    icon = s.Icon == "" ? Icons.ForShortcut(s) : null,
                    glyph = s.Icon != "" ? s.Icon : s.Kind switch { "keys" => "keyboard", "url" => "language", "text" => "text_fields", _ => "apps" },
                })
                .ToList();
            // the pages travel with the shortcuts: one message, so the tablet never draws a page with a stale list
            // the path data of every icon the layout names (the tablet has only a few built in)
            var names = shortcuts.Select(s => s.glyph)
                .Concat(allPages.Select(p => p.Icon))
                .Concat(allPages.SelectMany(p => p.Widgets).SelectMany(w => w.Opt.Where(kv => kv.Key.EndsWith("icon", StringComparison.Ordinal)).Select(kv => kv.Value)))
                .Concat(WidgetIcons);
            var icons = IconSet.Pick(names);
            // portrait: the upright layout (null: the tablet stays sideways and does not turn)
            var parts = new LayoutParts(shortcuts, Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(Json.Bytes(shortcuts))), grid, pages, portrait, icons);
            lock (_layoutGate) _layouts[key] = parts;
            return parts;
        });
    }

    // ------------------------------------------------------------------ one tablet

    private sealed class Client
    {
        public PairedDevice Device { get; }
        public WebSocket Socket { get; }
        public string Address { get; }
        public DateTimeOffset Since { get; } = DateTimeOffset.Now;
        public int? Rtt { get; set; }
        public string? ArtId { get; set; }
        public ConcurrentDictionary<string, bool> CoversSent { get; } = new();
        /// <summary>What this tablet already has from earlier layout messages (see LayoutBytes).</summary>
        public string? ShortcutsKey { get; set; }
        public ConcurrentDictionary<string, string> IconsSent { get; } = new();
        public string? WallpaperId { get; set; }
        public string? Font { get; set; }

        private readonly Channel<byte[]> _queue = Channel.CreateUnbounded<byte[]>(new UnboundedChannelOptions { SingleReader = true });

        public Client(PairedDevice device, WebSocket socket, string address)
        {
            Device = device; Socket = socket; Address = address;
        }

        /// <summary>
        /// droppable: a sys frame is skipped while two are still waiting (a newer one follows in a second).
        /// A tablet that has stopped reading for minutes is disconnected instead of growing the queue.
        /// </summary>
        public void Enqueue(byte[] bytes, bool droppable = false)
        {
            var waiting = Volatile.Read(ref _waiting);
            if (droppable && waiting >= 2) return;
            if (waiting > 500) { Log.Warn($"tablet {Device.Name} stopped reading; disconnecting"); Abort(); return; }
            if (_queue.Writer.TryWrite(bytes)) Interlocked.Increment(ref _waiting);
        }

        private int _waiting; // messages queued but not sent yet

        public void Complete() => _queue.Writer.TryComplete();

        public void Abort() { try { Socket.Abort(); } catch { } Complete(); }

        public async Task RunSenderAsync(CancellationToken ct)
        {
            try
            {
                await foreach (var bytes in _queue.Reader.ReadAllAsync(ct))
                {
                    Interlocked.Decrement(ref _waiting);
                    if (Socket.State != WebSocketState.Open) return;
                    await Socket.SendAsync(new ArraySegment<byte>(bytes), WebSocketMessageType.Text, true, ct);
                }
            }
            catch (Exception ex) when (ex is WebSocketException or OperationCanceledException or ObjectDisposedException) { }
        }
    }
}
