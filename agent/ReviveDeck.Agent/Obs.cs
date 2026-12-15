using System.Collections.Concurrent;
using System.Net.WebSockets;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;

namespace ReviveDeck;

public sealed record ObsSource(int Id, string Name, bool Enabled);
public sealed record ObsInput(string Name, int Vol, bool Muted);
/// <param name="Replay">null when the replay buffer is not set up in OBS.</param>
/// <param name="StreamStart">Unix ms when the stream started (the tablet counts from it), or null.</param>
public sealed record ObsState(bool Connected, bool Streaming, bool Recording, bool RecordPaused, string? Scene, List<string> Scenes, string? Error,
    bool? Replay = null, bool VirtualCam = false, long? StreamStart = null, long? RecordStart = null,
    List<ObsSource>? Sources = null, List<ObsInput>? Inputs = null);

/// <summary>
/// OBS Studio through obs-websocket 5 (built into OBS 28+: Tools → WebSocket Server Settings).
/// One connection while enabled; OBS pushes every change, so the tablet's buttons are always right.
/// </summary>
public sealed class ObsClient
{
    private readonly SettingsStore _config;
    private CancellationTokenSource? _cts;
    private ClientWebSocket? _ws;
    private readonly SemaphoreSlim _sendLock = new(1, 1);
    private readonly ConcurrentDictionary<string, TaskCompletionSource<JsonElement>> _pending = new();
    private readonly SemaphoreSlim _nudge = new(0);

    public ObsState State { get; private set; } = new(false, false, false, false, null, [], null);
    public event Action? Changed;

    public ObsClient(SettingsStore config) => _config = config;

    public void Start()
    {
        _cts = new CancellationTokenSource();
        _ = Task.Run(() => LoopAsync(_cts.Token));
    }

    public void Stop() { _cts?.Cancel(); _ws?.Abort(); }

    /// <summary>Settings changed: drop the connection and connect again with the new ones.</summary>
    public void Restart()
    {
        try { _ws?.Abort(); } catch { }
        _nudge.Release();
    }

    private async Task LoopAsync(CancellationToken ct)
    {
        while (!ct.IsCancellationRequested)
        {
            var cfg = _config.Current.Obs;
            if (cfg.Enabled)
            {
                try { await RunOnceAsync(cfg, ct); }
                catch (OperationCanceledException) when (ct.IsCancellationRequested) { return; }
                catch (Exception ex) { Set(State with { Connected = false, Error = Describe(ex) }); }
                foreach (var p in _pending.Values) p.TrySetCanceled();
                _pending.Clear();
                if (State.Connected) Set(State with { Connected = false });
            }
            else if (State.Connected || State.Error is not null)
            {
                Set(new ObsState(false, false, false, false, null, [], null));
            }
            try { await _nudge.WaitAsync(TimeSpan.FromSeconds(cfg.Enabled ? 5 : 3600), ct); }
            catch (OperationCanceledException) { return; }
        }
    }

    private static string Describe(Exception ex) => ex switch
    {
        WebSocketException => "unreachable",
        UnauthorizedAccessException => "wrong-password",
        _ => ex.Message,
    };

    private async Task RunOnceAsync(ObsConfig cfg, CancellationToken ct)
    {
        using var ws = new ClientWebSocket();
        ws.Options.AddSubProtocol("obswebsocket.json");
        _ws = ws;
        using (var connectTimeout = CancellationTokenSource.CreateLinkedTokenSource(ct))
        {
            connectTimeout.CancelAfter(4000);
            await ws.ConnectAsync(new Uri($"ws://{cfg.Host.Trim()}:{cfg.Port}"), connectTimeout.Token);
        }

        // Hello → Identify (with the password, if OBS asks for one) → Identified
        var hello = await ReceiveAsync(ws, ct) ?? throw new WebSocketException("closed");
        var d = hello.RootElement.GetProperty("d");
        var identify = new JsonObject { ["rpcVersion"] = 1, ["eventSubscriptions"] = 1 | 4 | 8 | 64 | 128 }; // General, Scenes, Inputs, Outputs, SceneItems
        if (d.TryGetProperty("authentication", out var auth))
        {
            if (string.IsNullOrEmpty(cfg.Password)) throw new UnauthorizedAccessException();
            var secret = Convert.ToBase64String(SHA256.HashData(Encoding.UTF8.GetBytes(cfg.Password + auth.GetProperty("salt").GetString())));
            identify["authentication"] = Convert.ToBase64String(SHA256.HashData(Encoding.UTF8.GetBytes(secret + auth.GetProperty("challenge").GetString())));
        }
        await SendAsync(ws, new JsonObject { ["op"] = 1, ["d"] = identify }, ct);
        var identified = await ReceiveAsync(ws, ct);
        if (identified is null || identified.RootElement.GetProperty("op").GetInt32() != 2)
            throw new UnauthorizedAccessException(); // OBS closes with 4009 on a wrong password

        Log.Info("OBS connected");
        var reader = Task.Run(() => ReadLoopAsync(ws, ct), ct);
        await RefreshAllAsync(ct);
        await reader;
    }

    private async Task ReadLoopAsync(ClientWebSocket ws, CancellationToken ct)
    {
        while (ws.State == WebSocketState.Open && !ct.IsCancellationRequested)
        {
            using var doc = await ReceiveAsync(ws, ct);
            if (doc is null) return;
            var root = doc.RootElement;
            var op = root.GetProperty("op").GetInt32();
            var data = root.GetProperty("d");
            if (op == 7)
            {
                var id = data.GetProperty("requestId").GetString() ?? "";
                if (_pending.TryRemove(id, out var tcs)) tcs.TrySetResult(data.Clone());
            }
            else if (op == 5)
            {
                var type = data.GetProperty("eventType").GetString();
                var ev = data.TryGetProperty("eventData", out var e) ? e : default;
                var now = DateTimeOffset.Now.ToUnixTimeMilliseconds();
                switch (type)
                {
                    case "StreamStateChanged":
                        var streaming = ev.GetProperty("outputActive").GetBoolean();
                        Set(State with { Streaming = streaming, StreamStart = streaming ? State.StreamStart ?? now : null });
                        break;
                    case "RecordStateChanged":
                        var state = ev.TryGetProperty("outputState", out var os) ? os.GetString() : null;
                        var recording = ev.GetProperty("outputActive").GetBoolean();
                        Set(State with { Recording = recording, RecordPaused = state == "OBS_WEBSOCKET_OUTPUT_PAUSED", RecordStart = recording ? State.RecordStart ?? now : null });
                        break;
                    case "ReplayBufferStateChanged":
                        Set(State with { Replay = ev.GetProperty("outputActive").GetBoolean() });
                        break;
                    case "VirtualcamStateChanged":
                        Set(State with { VirtualCam = ev.GetProperty("outputActive").GetBoolean() });
                        break;
                    case "SceneItemEnableStateChanged":
                        if (ev.GetProperty("sceneName").GetString() == State.Scene && State.Sources is { } src)
                        {
                            var id = ev.GetProperty("sceneItemId").GetInt32();
                            var on = ev.GetProperty("sceneItemEnabled").GetBoolean();
                            Set(State with { Sources = src.Select(x => x.Id == id ? x with { Enabled = on } : x).ToList() });
                        }
                        break;
                    case "InputMuteStateChanged":
                        UpdateInput(ev.GetProperty("inputName").GetString(), muted: ev.GetProperty("inputMuted").GetBoolean());
                        break;
                    case "InputVolumeChanged":
                        UpdateInput(ev.GetProperty("inputName").GetString(), vol: DbToPercent(ev.GetProperty("inputVolumeDb").GetDouble()));
                        break;
                    case "CurrentProgramSceneChanged":
                    case "SceneListChanged":
                    case "SceneNameChanged":
                    case "SceneCreated":
                    case "SceneRemoved":
                    case "SceneItemCreated":
                    case "SceneItemRemoved":
                    case "InputCreated":
                    case "InputRemoved":
                    case "InputNameChanged":
                        _ = Task.Run(() => RefreshAllAsync(ct), ct);
                        break;
                }
            }
        }
    }

    private async Task RefreshAllAsync(CancellationToken ct)
    {
        var stream = await RequestAsync("GetStreamStatus", null, ct);
        var record = await RequestAsync("GetRecordStatus", null, ct);
        var scenes = await RequestAsync("GetSceneList", null, ct);
        var names = new List<string>();
        if (scenes.TryGetProperty("scenes", out var list))
            foreach (var s in list.EnumerateArray()) names.Add(s.GetProperty("sceneName").GetString() ?? "");
        names.Reverse(); // OBS lists the bottom scene first
        var current = scenes.TryGetProperty("currentProgramSceneName", out var cs) ? cs.GetString() : null;
        var now = DateTimeOffset.Now.ToUnixTimeMilliseconds();
        var streaming = stream.TryGetProperty("outputActive", out var sa) && sa.GetBoolean();
        var recording = record.TryGetProperty("outputActive", out var ra) && ra.GetBoolean();
        long? streamStart = streaming && stream.TryGetProperty("outputDuration", out var sd) ? now - sd.GetInt64() : null;
        long? recordStart = recording && record.TryGetProperty("outputDuration", out var rd) ? now - rd.GetInt64() : null;

        // optional parts: each may be missing (replay buffer not set up, older OBS...)
        bool? replay = null;
        try { var r = await RequestAsync("GetReplayBufferStatus", null, ct); replay = r.TryGetProperty("outputActive", out var x) && x.GetBoolean(); } catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; } catch { }
        var vcam = false;
        try { var v = await RequestAsync("GetVirtualCamStatus", null, ct); vcam = v.TryGetProperty("outputActive", out var x) && x.GetBoolean(); } catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; } catch { }

        var sources = new List<ObsSource>();
        if (current is not null)
        {
            try
            {
                var items = await RequestAsync("GetSceneItemList", new JsonObject { ["sceneName"] = current }, ct);
                if (items.TryGetProperty("sceneItems", out var arr))
                    foreach (var it in arr.EnumerateArray())
                        sources.Add(new ObsSource(it.GetProperty("sceneItemId").GetInt32(), it.GetProperty("sourceName").GetString() ?? "", it.GetProperty("sceneItemEnabled").GetBoolean()));
                sources.Reverse(); // top of OBS's list first
            }
            catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; }
            catch { }
        }

        // the audio mixer: Desktop Audio and Mic/Aux from OBS's settings
        var inputs = new List<ObsInput>();
        try
        {
            var special = await RequestAsync("GetSpecialInputs", null, ct);
            foreach (var key in new[] { "desktop1", "desktop2", "mic1", "mic2", "mic3", "mic4" })
            {
                if (!special.TryGetProperty(key, out var n) || n.ValueKind != JsonValueKind.String) continue;
                var name = n.GetString()!;
                var vol = await RequestAsync("GetInputVolume", new JsonObject { ["inputName"] = name }, ct);
                var mute = await RequestAsync("GetInputMute", new JsonObject { ["inputName"] = name }, ct);
                inputs.Add(new ObsInput(name, DbToPercent(vol.GetProperty("inputVolumeDb").GetDouble()), mute.GetProperty("inputMuted").GetBoolean()));
            }
        }
        catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; }
        catch { }

        Set(new ObsState(true, streaming, recording, record.TryGetProperty("outputPaused", out var rp) && rp.GetBoolean(),
            current, names, null, replay, vcam, streamStart, recordStart, sources, inputs));
    }

    /// <summary>OBS faders work in decibels; the tablet's slider is 0–100 over −60…0 dB.</summary>
    private static int DbToPercent(double db) => db <= -60 ? 0 : (int)Math.Round(100 + db / 0.6);
    private static double PercentToDb(int p) => p <= 0 ? -100 : (Math.Clamp(p, 0, 100) - 100) * 0.6;

    private void UpdateInput(string? name, int? vol = null, bool? muted = null)
    {
        if (name is null || State.Inputs is not { } inputs) return;
        Set(State with
        {
            Inputs = inputs.Select(i => i.Name != name ? i : i with { Vol = vol ?? i.Vol, Muted = muted ?? i.Muted }).ToList(),
        });
    }

    /// <summary>A tablet command: stream, record, pause, scene, replay, save-replay, vcam, source, input-mute, input-vol.</summary>
    public async Task<string?> CommandAsync(string action, JsonElement msg)
    {
        if (!State.Connected) return "obs-offline";
        var ct = _cts?.Token ?? CancellationToken.None;
        string? Str(string key) => msg.TryGetProperty(key, out var el) && el.ValueKind == JsonValueKind.String ? el.GetString() : null;
        int? Int(string key) => msg.TryGetProperty(key, out var el) && el.ValueKind == JsonValueKind.Number && el.TryGetInt32(out var iv) ? iv : null;
        try
        {
            switch (action)
            {
                case "stream": await RequestAsync("ToggleStream", null, ct); break;
                case "record": await RequestAsync("ToggleRecord", null, ct); break;
                case "pause": await RequestAsync("ToggleRecordPause", null, ct); break;
                case "replay": await RequestAsync("ToggleReplayBuffer", null, ct); break;
                case "save-replay": await RequestAsync("SaveReplayBuffer", null, ct); break;
                case "vcam": await RequestAsync("ToggleVirtualCam", null, ct); break;
                case "scene" when Str("scene") is { Length: > 0 } scene:
                    await RequestAsync("SetCurrentProgramScene", new JsonObject { ["sceneName"] = scene }, ct);
                    break;
                case "source" when Int("id") is { } id && State.Scene is { } sceneName:
                    var item = State.Sources?.FirstOrDefault(x => x.Id == id);
                    if (item is null) return "unknown-source";
                    await RequestAsync("SetSceneItemEnabled", new JsonObject { ["sceneName"] = sceneName, ["sceneItemId"] = id, ["sceneItemEnabled"] = !item.Enabled }, ct);
                    break;
                case "input-mute" when Str("name") is { } input:
                    await RequestAsync("ToggleInputMute", new JsonObject { ["inputName"] = input }, ct);
                    break;
                case "input-vol" when Str("name") is { } input2 && Int("v") is { } v:
                    await RequestAsync("SetInputVolume", new JsonObject { ["inputName"] = input2, ["inputVolumeDb"] = PercentToDb(v) }, ct);
                    break;
                default: return "unknown";
            }
            return null;
        }
        catch (Exception ex) { return ex.Message; }
    }

    /// <returns>responseData (an empty object when there is none).</returns>
    private async Task<JsonElement> RequestAsync(string type, JsonObject? data, CancellationToken ct)
    {
        var ws = _ws ?? throw new InvalidOperationException("obs-offline");
        var id = Guid.NewGuid().ToString("N");
        var tcs = new TaskCompletionSource<JsonElement>(TaskCreationOptions.RunContinuationsAsynchronously);
        _pending[id] = tcs;
        var d = new JsonObject { ["requestType"] = type, ["requestId"] = id };
        if (data is not null) d["requestData"] = data;
        await SendAsync(ws, new JsonObject { ["op"] = 6, ["d"] = d }, ct);
        using var timeout = CancellationTokenSource.CreateLinkedTokenSource(ct);
        timeout.CancelAfter(5000);
        using (timeout.Token.Register(() => tcs.TrySetCanceled()))
        {
            var res = await tcs.Task;
            var status = res.GetProperty("requestStatus");
            if (!status.GetProperty("result").GetBoolean())
                throw new InvalidOperationException(status.TryGetProperty("comment", out var c) ? c.GetString() : $"OBS refused {type}");
            return res.TryGetProperty("responseData", out var rd) ? rd : JsonDocument.Parse("{}").RootElement;
        }
    }

    private async Task SendAsync(ClientWebSocket ws, JsonObject msg, CancellationToken ct)
    {
        var bytes = Encoding.UTF8.GetBytes(msg.ToJsonString());
        await _sendLock.WaitAsync(ct);
        try { await ws.SendAsync(new ArraySegment<byte>(bytes), WebSocketMessageType.Text, true, ct); }
        finally { _sendLock.Release(); }
    }

    private static async Task<JsonDocument?> ReceiveAsync(ClientWebSocket ws, CancellationToken ct)
    {
        var buffer = new byte[16384];
        using var ms = new MemoryStream();
        while (true)
        {
            var r = await ws.ReceiveAsync(new ArraySegment<byte>(buffer), ct);
            if (r.MessageType == WebSocketMessageType.Close)
            {
                if ((int?)ws.CloseStatus == 4009) throw new UnauthorizedAccessException();
                return null;
            }
            ms.Write(buffer, 0, r.Count);
            if (r.EndOfMessage) break;
        }
        return JsonDocument.Parse(ms.ToArray());
    }

    private void Set(ObsState s) { State = s; Changed?.Invoke(); }
}
