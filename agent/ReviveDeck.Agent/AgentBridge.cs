using System.Collections.Concurrent;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Text.RegularExpressions;

namespace ReviveDeck;

/// <summary>
/// "Ajan Kontrol Paneli": Claude Code's HTTP hooks post their events to http://127.0.0.1:47800/hook/claude (the
/// settings page's port, loopback only) with a random local key in a header. Sessions are kept as metadata only:
/// project folder name, state, start time and the last tool's name; prompts and code never leave the PC.
/// A permission request is held until a paired tablet answers or the time runs out; on time-out the hook answers
/// nothing, so Claude Code shows its own dialog. Revive Deck never allows anything by itself.
/// </summary>
public sealed class AgentBridge
{
    private readonly AgentCore _core;
    private readonly ConcurrentDictionary<string, Session> _sessions = new();
    private readonly ConcurrentDictionary<string, Pending> _pending = new();
    public event Action? Changed;
    /// <summary>A session finished: the tablet buzzes once.</summary>
    public event Action<string>? Finished;

    public const string Path_ = "/hook/claude";
    public const string KeyHeader = "X-Revive-Deck-Key";

    public sealed class Session
    {
        public string Id = "";
        public string Project = "";
        public string State = "working"; // working, waiting, done, error
        public long Started;
        public long Updated;
        public string? Tool;
    }

    private sealed class Pending
    {
        public string Id = "";
        public string Session = "";
        public string Project = "";
        public string Tool = "";
        public string Summary = "";
        public bool Risky;
        public long At;
        public readonly TaskCompletionSource<bool?> Answer = new(TaskCreationOptions.RunContinuationsAsynchronously);
    }

    public AgentBridge(AgentCore core) { _core = core; }

    /// <summary>The local key the hooks send; made once.</summary>
    public string Key
    {
        get
        {
            var k = _core.Config.Current.Agent.Key;
            if (k.Length >= 32) return k;
            // the key was lost (e.g. an older version saved config.json without it): take back the one our hooks send
            k = HookKey() is { Length: >= 32 } hk ? hk : Convert.ToHexString(RandomNumberGenerator.GetBytes(24)).ToLowerInvariant();
            _core.Config.Update(c => c.Agent.Key = k, notifyTablets: false);
            return k;
        }
    }

    private static long Now => DateTimeOffset.UtcNow.ToUnixTimeSeconds();

    public bool KeyMatches(string? given)
    {
        var a = Encoding.UTF8.GetBytes(given ?? "");
        var b = Encoding.UTF8.GetBytes(Key);
        return a.Length == b.Length && CryptographicOperations.FixedTimeEquals(a, b);
    }

    // ------------------------------------------------------------------ hook events

    /// <summary>One hook event; returns the JSON to answer with, or null for an empty 200 (no decision).</summary>
    public async Task<object?> OnEventAsync(JsonElement e, CancellationToken ct)
    {
        var ev = Str(e, "hook_event_name");
        var id = Str(e, "session_id");
        if (id.Length == 0) return null;
        var s = _sessions.GetOrAdd(id, _ => new Session { Id = id, Started = Now });
        var cwd = Str(e, "cwd");
        if (cwd.Length > 0) s.Project = Path.GetFileName(cwd.TrimEnd('\\', '/'));
        s.Updated = Now;
        switch (ev)
        {
            case "SessionStart":
                s.State = "working"; s.Started = Now; s.Tool = null;
                break;
            case "UserPromptSubmit":
                s.State = "working";
                break;
            case "PreToolUse":
                s.State = "working";
                s.Tool = Str(e, "tool_name");
                break;
            case "Stop":
                s.State = "done";
                Finished?.Invoke(s.Project);
                break;
            case "StopFailure":
                s.State = "error";
                break;
            case "SessionEnd":
                _sessions.TryRemove(id, out _);
                break;
            case "PermissionRequest":
                Changed?.Invoke();
                return await AskAsync(s, e, ct);
        }
        Prune();
        Changed?.Invoke();
        return null;
    }

    private async Task<object?> AskAsync(Session s, JsonElement e, CancellationToken ct)
    {
        var cfg = _core.Config.Current.Agent;
        // no tablet to ask: Claude Code shows its own dialog at once
        if (!cfg.Enabled || !_core.Hub.HasClients) return null;
        var tool = Str(e, "tool_name");
        var input = e.TryGetProperty("tool_input", out var ti) ? ti : default;
        var p = new Pending
        {
            Id = Convert.ToHexString(RandomNumberGenerator.GetBytes(8)).ToLowerInvariant(),
            Session = s.Id, Project = s.Project, Tool = tool, At = Now,
            Summary = Summary(tool, input),
            Risky = Risky(tool, input),
        };
        var prev = s.State;
        s.State = "waiting";
        _pending[p.Id] = p;
        Changed?.Invoke();
        bool? answer = null;
        try { answer = await p.Answer.Task.WaitAsync(TimeSpan.FromSeconds(Math.Clamp(cfg.Timeout, 15, 300)), ct); }
        catch { } // time-out or Claude Code gave up: no decision
        _pending.TryRemove(p.Id, out _);
        s.State = prev == "waiting" ? "working" : prev;
        if (answer == true) s.State = "working";
        Changed?.Invoke();
        if (answer is null) return null;
        Log.Info($"agent: {(answer.Value ? "allowed" : "denied")} {tool} from the tablet");
        return new
        {
            hookSpecificOutput = new
            {
                hookEventName = "PermissionRequest",
                decision = answer.Value
                    ? (object)new { behavior = "allow" }
                    : new { behavior = "deny", message = "Revive Deck tabletinden reddedildi." },
            },
        };
    }

    /// <summary>A paired tablet's answer (the hub only reaches here for paired devices).</summary>
    public bool Decide(string id, bool allow)
    {
        if (!_pending.TryGetValue(id, out var p)) return false;
        return p.Answer.TrySetResult(allow);
    }

    private void Prune()
    {
        foreach (var (k, v) in _sessions)
            if (v.State is "done" or "error" ? Now - v.Updated > 1800 : Now - v.Updated > 6 * 3600) _sessions.TryRemove(k, out _);
    }

    // ------------------------------------------------------------------ what the tablet sees (metadata only)

    public object Message()
    {
        Prune();
        var cfg = _core.Config.Current.Agent;
        var pend = _pending.Values.OrderBy(p => p.At).FirstOrDefault();
        return new
        {
            t = "agents",
            on = cfg.Enabled,
            linked = !_sessions.IsEmpty || Linked(),
            now = Now,
            sessions = _sessions.Values.OrderByDescending(s => s.Updated).Take(8)
                .Select(s => new { id = s.Id, project = s.Project, state = s.State, started = s.Started, tool = s.Tool }),
            pending = pend is null ? null : new
            {
                id = pend.Id, project = pend.Project, tool = pend.Tool, risky = pend.Risky, at = pend.At,
                summary = cfg.ShowCommand ? pend.Summary : null,
                timeout = Math.Clamp(cfg.Timeout, 15, 300),
            },
        };
    }

    private static string Str(JsonElement e, string name) =>
        e.ValueKind == JsonValueKind.Object && e.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString() ?? "" : "";

    /// <summary>"npm test" for Bash; the file's name for edits; nothing else of the input.</summary>
    public static string Summary(string tool, JsonElement input)
    {
        var cmd = Str(input, "command");
        if (cmd.Length > 0) { cmd = Regex.Replace(cmd, @"\s+", " ").Trim(); return cmd.Length > 90 ? cmd[..90] + "…" : cmd; }
        var file = Str(input, "file_path");
        if (file.Length == 0) file = Str(input, "notebook_path");
        if (file.Length > 0) return Path.GetFileName(file);
        var url = Str(input, "url");
        if (url.Length > 0 && Uri.TryCreate(url, UriKind.Absolute, out var u)) return u.Host;
        return "";
    }

    private static readonly Regex RiskyCommand = new(
        @"(^|[\s;&|(])(rm|rmdir|del|erase|rd|mkfs|diskpart|shutdown|reg|regedit|sudo|chmod|chown|dd)(\s|$)|format\s+[a-z]:|Remove-Item|git\s+push|git\s+reset\s+--hard|git\s+clean|git\s+branch\s+-D|--force|Format-Volume|Set-ItemProperty\s+.*HK|HKLM:|HKCU:|Stop-Computer|Restart-Computer",
        RegexOptions.IgnoreCase | RegexOptions.Compiled);

    private static readonly Regex SystemPath = new(@"^[a-z]:\\(windows|program files|program files \(x86\)|programdata)\\|^/(etc|usr|bin|sbin|boot|system)/", RegexOptions.IgnoreCase | RegexOptions.Compiled);

    /// <summary>Deleting, pushing, the registry, system folders: these need "Eminim" first on the tablet.</summary>
    public static bool Risky(string tool, JsonElement input)
    {
        var cmd = Str(input, "command");
        if (cmd.Length > 0 && RiskyCommand.IsMatch(cmd)) return true;
        if (cmd.Length > 0 && Regex.IsMatch(cmd, @"[a-z]:\\(windows|program files)", RegexOptions.IgnoreCase)) return true;
        var file = Str(input, "file_path");
        return file.Length > 0 && SystemPath.IsMatch(file.Replace('/', '\\').Replace("\\etc\\", "/etc/"));
    }

    // ------------------------------------------------------------------ ~/.claude/settings.json (preview, then the user's yes)

    private static string ClaudeDir => Environment.GetEnvironmentVariable("CLAUDE_CONFIG_DIR") is { Length: > 0 } c ? c
        : Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), ".claude");
    public static string SettingsFile => Path.Combine(ClaudeDir, "settings.json");

    private static readonly (string Event, int Timeout)[] Events =
    [
        ("SessionStart", 5), ("UserPromptSubmit", 5), ("PreToolUse", 5), ("PermissionRequest", 330),
        ("Stop", 5), ("StopFailure", 5), ("SessionEnd", 2),
    ];

    private string Url => $"http://127.0.0.1:{Program.LocalPort}{Path_}";

    /// <summary>The hooks that "Claude Code'a Bağla" adds, exactly as they will be written.</summary>
    public JsonObject HooksToAdd()
    {
        var o = new JsonObject();
        foreach (var (ev, timeout) in Events)
            o[ev] = new JsonArray(new JsonObject
            {
                ["hooks"] = new JsonArray(new JsonObject
                {
                    ["type"] = "http",
                    ["url"] = Url,
                    ["timeout"] = timeout,
                    ["headers"] = new JsonObject { [KeyHeader] = Key },
                }),
            });
        return o;
    }

    private static bool Ours(JsonNode? handler) =>
        handler?["url"]?.GetValue<string>() is { } u && u.Contains(Path_, StringComparison.Ordinal) && u.StartsWith("http://127.0.0.1:", StringComparison.Ordinal);

    /// <summary>Our hook entries in settings.json (empty when not linked or unreadable).</summary>
    private static List<JsonNode> OurHooks()
    {
        try
        {
            if (!File.Exists(SettingsFile)) return [];
            return (Load()["hooks"] as JsonObject)?
                .SelectMany(kv => kv.Value as JsonArray ?? [])
                .SelectMany(g => g?["hooks"] as JsonArray ?? [])
                .Where(Ours).Select(h => h!).ToList() ?? [];
        }
        catch { return []; }
    }

    private static string? HookKey() => OurHooks().Select(h => h["headers"]?[KeyHeader]?.GetValue<string>()).FirstOrDefault(k => k is not null);

    public bool Linked() => OurHooks().Count > 0;

    /// <summary>Linked, but the hooks send another key (every event would be refused): "Claude Code'a Bağla" again.</summary>
    public bool Stale() => HookKey() is { } k && !KeyMatches(k);

    /// <summary>The settings file as it would be after linking (or unlinking); the original is never touched here.</summary>
    public string Preview(bool link)
    {
        var root = Load();
        Apply(root, link);
        return root.ToJsonString(new JsonSerializerOptions { WriteIndented = true });
    }

    private static JsonObject Load()
    {
        if (!File.Exists(SettingsFile)) return new JsonObject();
        var text = File.ReadAllText(SettingsFile);
        return JsonNode.Parse(text, documentOptions: new JsonDocumentOptions { CommentHandling = JsonCommentHandling.Skip, AllowTrailingCommas = true }) as JsonObject
            ?? throw new InvalidDataException("settings.json is not a JSON object");
    }

    private void Apply(JsonObject root, bool link)
    {
        var hooks = root["hooks"] as JsonObject;
        // our old entries go first, so linking twice never doubles them
        if (hooks is not null)
            foreach (var ev in hooks.Select(kv => kv.Key).ToList())
            {
                if (hooks[ev] is not JsonArray groups) continue;
                foreach (var g in groups.ToList())
                {
                    if (g?["hooks"] is not JsonArray hs) continue;
                    foreach (var h in hs.Where(Ours).ToList()) hs.Remove(h);
                    if (hs.Count == 0) groups.Remove(g);
                }
                if (groups.Count == 0) hooks.Remove(ev);
            }
        if (link)
        {
            if (hooks is null) root["hooks"] = hooks = new JsonObject();
            foreach (var (ev, node) in HooksToAdd().ToList())
            {
                if (hooks[ev] is not JsonArray groups) hooks[ev] = groups = new JsonArray();
                groups.Add(node!.AsArray()[0]!.DeepClone());
            }
        }
        else if (hooks is { Count: 0 }) root.Remove("hooks");
    }

    /// <summary>Writes the change after the user confirmed the preview; a dated copy of the old file is kept next to it.</summary>
    public string Write(bool link)
    {
        var root = Load();
        Directory.CreateDirectory(ClaudeDir);
        string backup = "";
        if (File.Exists(SettingsFile))
        {
            backup = SettingsFile + ".revivedeck-" + DateTime.Now.ToString("yyyyMMdd-HHmmss") + ".bak";
            File.Copy(SettingsFile, backup, overwrite: false);
        }
        Apply(root, link);
        var tmp = SettingsFile + ".tmp";
        File.WriteAllText(tmp, root.ToJsonString(new JsonSerializerOptions { WriteIndented = true }));
        File.Move(tmp, SettingsFile, overwrite: true);
        Log.Info($"agent: Claude Code hooks {(link ? "added" : "removed")} (backup {backup})");
        return backup;
    }

    /// <summary>Checks of the parts that need no Claude Code.</summary>
    public static void SelfTest()
    {
        static JsonElement J(string s) => JsonDocument.Parse(s).RootElement;
        System.Diagnostics.Debug.Assert(Risky("Bash", J("{\"command\":\"rm -rf build\"}")));
        System.Diagnostics.Debug.Assert(Risky("Bash", J("{\"command\":\"git push origin main\"}")));
        System.Diagnostics.Debug.Assert(!Risky("Bash", J("{\"command\":\"npm test\"}")));
        System.Diagnostics.Debug.Assert(!Risky("Bash", J("{\"command\":\"npm run format\"}")));
        System.Diagnostics.Debug.Assert(Risky("Write", J("{\"file_path\":\"C:\\\\Windows\\\\System32\\\\x.dll\"}")));
        System.Diagnostics.Debug.Assert(Summary("Edit", J("{\"file_path\":\"D:\\\\a\\\\b.cs\",\"old_string\":\"secret\"}")) == "b.cs");
    }
}

public sealed class AgentConfig
{
    /// <summary>Permission requests go to the tablet (the session list works whenever the hooks are linked).</summary>
    public bool Enabled { get; set; } = true;
    /// <summary>Show the command ("Bash: npm test") on the tablet's card.</summary>
    public bool ShowCommand { get; set; } = true;
    /// <summary>Seconds to wait for the tablet before Claude Code shows its own dialog.</summary>
    public int Timeout { get; set; } = 60;
    /// <summary>The hooks' local key (random, made on first use).</summary>
    public string Key { get; set; } = "";
}
