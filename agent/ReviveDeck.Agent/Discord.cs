using System.Collections.Concurrent;
using System.IO.Pipes;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;

namespace ReviveDeck;

public sealed record VoiceUser(string Id, string Name, bool Speaking, bool Muted, bool Deafened);
public sealed record DiscordState(bool Connected, bool Authorized, bool Mute, bool Deaf, string? Channel, List<VoiceUser> Members, string? Error);

/// <summary>
/// The Discord desktop app through its local RPC pipe (\\.\pipe\discord-ipc-N), the same one rich presence uses.
/// Voice control needs the user's own Discord application (Discord gives the RPC voice scopes only to an app's own
/// developer): its client id and secret are entered on the settings page, and Discord asks once to authorize it.
/// </summary>
public sealed class DiscordClient
{
    private readonly SettingsStore _config;
    private CancellationTokenSource? _cts;
    private NamedPipeClientStream? _pipe;
    private readonly SemaphoreSlim _sendLock = new(1, 1);
    private readonly SemaphoreSlim _nudge = new(0);
    private readonly ConcurrentDictionary<string, TaskCompletionSource<JsonElement>> _pending = new();
    private readonly ConcurrentDictionary<string, VoiceUser> _members = new();
    private readonly HashSet<string> _talking = [];
    private string? _channelId;
    private const string RedirectUri = "http://localhost";
    private static readonly string[] Scopes = ["rpc", "rpc.voice.read", "rpc.voice.write"];

    public DiscordState State { get; private set; } = new(false, false, false, false, null, [], null);
    public event Action? Changed;

    public DiscordClient(SettingsStore config) => _config = config;

    public void Start()
    {
        _cts = new CancellationTokenSource();
        _ = Task.Run(() => LoopAsync(_cts.Token));
    }

    public void Stop() { _cts?.Cancel(); _pipe?.Dispose(); }

    public void Restart() { try { _pipe?.Dispose(); } catch { } _nudge.Release(); }

    private async Task LoopAsync(CancellationToken ct)
    {
        while (!ct.IsCancellationRequested)
        {
            var cfg = _config.Current.Discord;
            if (cfg.Enabled && cfg.ClientId.Length > 0 && cfg.ClientSecret.Length > 0)
            {
                try { await RunOnceAsync(cfg, ct); }
                catch (OperationCanceledException) when (ct.IsCancellationRequested) { return; }
                catch (TimeoutException) { Set(State with { Connected = false, Error = "not-running" }); }
                catch (Exception ex) { Set(State with { Connected = false, Error = ex is IOException ? "not-running" : ex.Message }); }
                foreach (var p in _pending.Values) p.TrySetCanceled();
                _pending.Clear();
                _members.Clear();
                if (State.Connected) Set(State with { Connected = false, Channel = null, Members = [] });
            }
            else if (State.Connected || State.Error is not null) Set(new DiscordState(false, false, false, false, null, [], null));
            try { await _nudge.WaitAsync(TimeSpan.FromSeconds(cfg.Enabled ? 5 : 3600), ct); }
            catch (OperationCanceledException) { return; }
        }
    }

    private async Task RunOnceAsync(DiscordConfig cfg, CancellationToken ct)
    {
        _pipe = await OpenPipeAsync(ct) ?? throw new IOException("discord not running");
        var pipe = _pipe;
        await WriteFrameAsync(pipe, 0, new JsonObject { ["v"] = 1, ["client_id"] = cfg.ClientId }, ct);
        var ready = await ReadFrameAsync(pipe, ct);
        if (ready is null || ready.Value.Op != 1) throw new IOException("no READY");
        Set(State with { Connected = true, Error = null });
        var reader = Task.Run(() => ReadLoopAsync(pipe, ct), ct);

        // Authenticate with the saved token; refresh it, or ask Discord to authorize the app (a pop-up in Discord).
        var token = await EnsureTokenAsync(cfg, ct);
        var auth = await CommandAsync("AUTHENTICATE", new JsonObject { ["access_token"] = token }, ct, TimeSpan.FromSeconds(10));
        if (auth.ValueKind != JsonValueKind.Object || !auth.TryGetProperty("user", out _))
        {
            _config.Update(c => { c.Discord.AccessToken = ""; c.Discord.RefreshToken = ""; }, notifyTablets: false);
            throw new InvalidOperationException("auth-failed");
        }
        Set(State with { Authorized = true, Error = null });
        Log.Info("Discord connected");

        await SubscribeAsync("VOICE_SETTINGS_UPDATE", null, ct);
        await SubscribeAsync("VOICE_CHANNEL_SELECT", null, ct);
        var vs = await CommandAsync("GET_VOICE_SETTINGS", new JsonObject(), ct);
        Set(State with { Mute = Bool(vs, "mute"), Deaf = Bool(vs, "deaf") });
        var channel = await CommandAsync("GET_SELECTED_VOICE_CHANNEL", new JsonObject(), ct);
        await EnterChannelAsync(channel, ct);
        await reader;
    }

    private async Task<string> EnsureTokenAsync(DiscordConfig cfg, CancellationToken ct)
    {
        if (cfg.AccessToken.Length > 0 && cfg.ExpiresAt > DateTimeOffset.Now.AddMinutes(5).ToUnixTimeSeconds()) return cfg.AccessToken;
        if (cfg.RefreshToken.Length > 0)
        {
            try
            {
                return await ExchangeAsync(cfg, new Dictionary<string, string>
                {
                    ["grant_type"] = "refresh_token", ["refresh_token"] = cfg.RefreshToken,
                }, ct);
            }
            catch (Exception ex) { Log.Warn($"discord refresh: {ex.Message}"); }
        }
        Set(State with { Error = "authorize-in-discord" });
        var authorize = await CommandAsync("AUTHORIZE", new JsonObject
        {
            ["client_id"] = cfg.ClientId,
            ["scopes"] = new JsonArray(Scopes.Select(s => (JsonNode?)JsonValue.Create(s)).ToArray()),
        }, ct, TimeSpan.FromMinutes(2));
        var code = authorize.TryGetProperty("code", out var c) ? c.GetString() : null;
        if (string.IsNullOrEmpty(code)) throw new InvalidOperationException("authorize-declined");
        return await ExchangeAsync(cfg, new Dictionary<string, string>
        {
            ["grant_type"] = "authorization_code", ["code"] = code, ["redirect_uri"] = RedirectUri,
        }, ct);
    }

    private async Task<string> ExchangeAsync(DiscordConfig cfg, Dictionary<string, string> form, CancellationToken ct)
    {
        form["client_id"] = cfg.ClientId;
        form["client_secret"] = cfg.ClientSecret;
        using var res = await Web.Http.PostAsync("https://discord.com/api/oauth2/token", new FormUrlEncodedContent(form), ct);
        var body = await res.Content.ReadAsStringAsync(ct);
        if (!res.IsSuccessStatusCode) throw new InvalidOperationException($"token-{(int)res.StatusCode}");
        using var doc = JsonDocument.Parse(body);
        var r = doc.RootElement;
        var access = r.GetProperty("access_token").GetString() ?? "";
        var refresh = r.TryGetProperty("refresh_token", out var rt) ? rt.GetString() ?? "" : "";
        var expires = DateTimeOffset.Now.ToUnixTimeSeconds() + (r.TryGetProperty("expires_in", out var e) ? e.GetInt64() : 3600);
        _config.Update(c => { c.Discord.AccessToken = access; c.Discord.RefreshToken = refresh; c.Discord.ExpiresAt = expires; }, notifyTablets: false);
        return access;
    }

    private async Task EnterChannelAsync(JsonElement channel, CancellationToken ct)
    {
        if (_channelId is not null)
            foreach (var evt in new[] { "SPEAKING_START", "SPEAKING_STOP", "VOICE_STATE_CREATE", "VOICE_STATE_UPDATE", "VOICE_STATE_DELETE" })
                try { await CommandAsync("UNSUBSCRIBE", new JsonObject { ["channel_id"] = _channelId }, ct, evt: evt); } catch { }
        _members.Clear();
        lock (_talking) _talking.Clear();
        if (channel.ValueKind != JsonValueKind.Object || !channel.TryGetProperty("id", out var idEl))
        {
            _channelId = null;
            Set(State with { Channel = null, Members = [] });
            return;
        }
        _channelId = idEl.GetString();
        if (channel.TryGetProperty("voice_states", out var states))
            foreach (var s in states.EnumerateArray()) UpsertMember(s);
        Set(State with { Channel = channel.TryGetProperty("name", out var n) ? n.GetString() : null });
        PublishMembers();
        foreach (var evt in new[] { "SPEAKING_START", "SPEAKING_STOP", "VOICE_STATE_CREATE", "VOICE_STATE_UPDATE", "VOICE_STATE_DELETE" })
            await SubscribeAsync(evt, new JsonObject { ["channel_id"] = _channelId }, ct);
    }

    private void UpsertMember(JsonElement s)
    {
        if (!s.TryGetProperty("user", out var u)) return;
        var id = u.GetProperty("id").GetString() ?? "";
        var name = s.TryGetProperty("nick", out var nick) && nick.ValueKind == JsonValueKind.String ? nick.GetString()
            : u.TryGetProperty("global_name", out var gn) && gn.ValueKind == JsonValueKind.String ? gn.GetString()
            : u.TryGetProperty("username", out var un) ? un.GetString() : id;
        var vs = s.TryGetProperty("voice_state", out var v) ? v : default;
        bool muted = vs.ValueKind == JsonValueKind.Object && (Bool(vs, "mute") || Bool(vs, "self_mute"));
        bool deaf = vs.ValueKind == JsonValueKind.Object && (Bool(vs, "deaf") || Bool(vs, "self_deaf"));
        bool speaking;
        lock (_talking) speaking = _talking.Contains(id);
        _members[id] = new VoiceUser(id, name ?? id, speaking, muted, deaf);
    }

    private void PublishMembers() =>
        Set(State with { Members = _members.Values.OrderByDescending(m => m.Speaking).ThenBy(m => m.Name).ToList() });

    private async Task ReadLoopAsync(NamedPipeClientStream pipe, CancellationToken ct)
    {
        while (pipe.IsConnected && !ct.IsCancellationRequested)
        {
            var frame = await ReadFrameAsync(pipe, ct);
            if (frame is null) return;
            var (op, doc) = frame.Value;
            using (doc)
            {
                if (op == 2) return; // CLOSE
                if (op == 3) { await WriteFrameAsync(pipe, 4, JsonNode.Parse(doc.RootElement.GetRawText())!.AsObject(), ct); continue; }
                var root = doc.RootElement;
                var cmd = root.TryGetProperty("cmd", out var c) ? c.GetString() : null;
                var data = root.TryGetProperty("data", out var d) ? d : default;
                if (cmd == "DISPATCH")
                {
                    var evt = root.TryGetProperty("evt", out var e) ? e.GetString() : null;
                    HandleEvent(evt, data, ct);
                }
                else if (root.TryGetProperty("nonce", out var n) && n.GetString() is { } nonce && _pending.TryRemove(nonce, out var tcs))
                {
                    if (root.TryGetProperty("evt", out var ev) && ev.GetString() == "ERROR")
                        tcs.TrySetException(new InvalidOperationException(data.TryGetProperty("message", out var msg) ? msg.GetString() : "discord error"));
                    else tcs.TrySetResult(data.ValueKind == JsonValueKind.Undefined ? default : data.Clone());
                }
            }
        }
    }

    private void HandleEvent(string? evt, JsonElement data, CancellationToken ct)
    {
        switch (evt)
        {
            case "VOICE_SETTINGS_UPDATE":
                Set(State with { Mute = Bool(data, "mute"), Deaf = Bool(data, "deaf") });
                break;
            case "VOICE_CHANNEL_SELECT":
                var id = data.TryGetProperty("channel_id", out var ch) && ch.ValueKind == JsonValueKind.String ? ch.GetString() : null;
                _ = Task.Run(async () =>
                {
                    try
                    {
                        var channel = id is null ? default
                            : await CommandAsync("GET_CHANNEL", new JsonObject { ["channel_id"] = id }, ct);
                        await EnterChannelAsync(channel, ct);
                    }
                    catch (Exception ex) { Log.Warn($"discord channel: {ex.Message}"); }
                }, ct);
                break;
            case "SPEAKING_START":
            case "SPEAKING_STOP":
                var uid = data.TryGetProperty("user_id", out var u) ? u.GetString() : null;
                if (uid is null) break;
                lock (_talking) { if (evt == "SPEAKING_START") _talking.Add(uid); else _talking.Remove(uid); }
                if (_members.TryGetValue(uid, out var m)) { _members[uid] = m with { Speaking = evt == "SPEAKING_START" }; PublishMembers(); }
                break;
            case "VOICE_STATE_CREATE":
            case "VOICE_STATE_UPDATE":
                UpsertMember(data);
                PublishMembers();
                break;
            case "VOICE_STATE_DELETE":
                if (data.TryGetProperty("user", out var du) && du.GetProperty("id").GetString() is { } gone) { _members.TryRemove(gone, out _); PublishMembers(); }
                break;
        }
    }

    /// <summary>A tablet command: mute, deaf, leave.</summary>
    public async Task<string?> TabletCommandAsync(string action)
    {
        if (!State.Authorized) return "discord-offline";
        var ct = _cts?.Token ?? CancellationToken.None;
        try
        {
            switch (action)
            {
                case "mute": await CommandAsync("SET_VOICE_SETTINGS", new JsonObject { ["mute"] = !State.Mute }, ct); break;
                case "deaf": await CommandAsync("SET_VOICE_SETTINGS", new JsonObject { ["deaf"] = !State.Deaf }, ct); break;
                case "leave": await CommandAsync("SELECT_VOICE_CHANNEL", new JsonObject { ["channel_id"] = null }, ct); break;
                default: return "unknown";
            }
            return null;
        }
        catch (Exception ex) { return ex.Message; }
    }

    private Task SubscribeAsync(string evt, JsonObject? args, CancellationToken ct) =>
        CommandAsync("SUBSCRIBE", args ?? new JsonObject(), ct, evt: evt);

    private async Task<JsonElement> CommandAsync(string cmd, JsonObject args, CancellationToken ct, TimeSpan? timeout = null, string? evt = null)
    {
        var pipe = _pipe ?? throw new IOException("discord not running");
        var nonce = Guid.NewGuid().ToString();
        var tcs = new TaskCompletionSource<JsonElement>(TaskCreationOptions.RunContinuationsAsynchronously);
        _pending[nonce] = tcs;
        var msg = new JsonObject { ["cmd"] = cmd, ["args"] = args, ["nonce"] = nonce };
        if (evt is not null) msg["evt"] = evt;
        await WriteFrameAsync(pipe, 1, msg, ct);
        using var cts = CancellationTokenSource.CreateLinkedTokenSource(ct);
        cts.CancelAfter(timeout ?? TimeSpan.FromSeconds(5));
        using (cts.Token.Register(() => { _pending.TryRemove(nonce, out _); tcs.TrySetCanceled(); }))
            return await tcs.Task;
    }

    private static async Task<NamedPipeClientStream?> OpenPipeAsync(CancellationToken ct)
    {
        for (var i = 0; i < 10; i++)
        {
            var pipe = new NamedPipeClientStream(".", $"discord-ipc-{i}", PipeDirection.InOut, PipeOptions.Asynchronous);
            try { await pipe.ConnectAsync(200, ct); return pipe; }
            catch (Exception ex) when (ex is TimeoutException or IOException) { pipe.Dispose(); }
        }
        return null;
    }

    private async Task WriteFrameAsync(Stream pipe, int op, JsonObject payload, CancellationToken ct)
    {
        var json = Encoding.UTF8.GetBytes(payload.ToJsonString());
        var frame = new byte[8 + json.Length];
        BitConverter.TryWriteBytes(frame.AsSpan(0, 4), op);
        BitConverter.TryWriteBytes(frame.AsSpan(4, 4), json.Length);
        json.CopyTo(frame, 8);
        await _sendLock.WaitAsync(ct);
        try { await pipe.WriteAsync(frame, ct); await pipe.FlushAsync(ct); }
        finally { _sendLock.Release(); }
    }

    private static async Task<(int Op, JsonDocument Doc)?> ReadFrameAsync(Stream pipe, CancellationToken ct)
    {
        var header = new byte[8];
        if (!await ReadExactlyAsync(pipe, header, ct)) return null;
        var op = BitConverter.ToInt32(header, 0);
        var len = BitConverter.ToInt32(header, 4);
        if (len is < 0 or > 4_000_000) throw new IOException("bad frame");
        var body = new byte[len];
        if (!await ReadExactlyAsync(pipe, body, ct)) return null;
        return (op, JsonDocument.Parse(body));
    }

    private static async Task<bool> ReadExactlyAsync(Stream s, byte[] buffer, CancellationToken ct)
    {
        var read = 0;
        while (read < buffer.Length)
        {
            var n = await s.ReadAsync(buffer.AsMemory(read), ct);
            if (n == 0) return false;
            read += n;
        }
        return true;
    }

    private static bool Bool(JsonElement e, string name) =>
        e.ValueKind == JsonValueKind.Object && e.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.True;

    private void Set(DiscordState s) { State = s; Changed?.Invoke(); }
}
