using System.Diagnostics;
using System.Net;
using System.Net.NetworkInformation;
using System.Runtime.InteropServices;
using System.Text;

namespace ReviveDeck;

/// <summary>
/// The "Bağlantı Kalitesi" card: ping to the internet (1.1.1.1 or the card's own target) and, while a game is open,
/// to the server it is connected to. Every 3 seconds, only while a connected tablet has the card (or the
/// performance card with its ping line) on its pages. Plain ICMP through Windows' Ping: no admin rights needed.
/// </summary>
public sealed class NetQuality
{
    private const int Every = 3000, Timeout = 1000, Keep = 1200; // 1200 × 3 s = one hour of history
    private readonly AgentCore _core;
    private readonly Dictionary<string, Series> _targets = new(StringComparer.OrdinalIgnoreCase);
    private readonly object _gate = new();
    private GameLink? _game;

    public event Action? Changed;

    public NetQuality(AgentCore core) => _core = core;

    private sealed class Series
    {
        public readonly List<int> Ms = []; // -1 = no answer
        public int Last = -1;

        public void Add(int ms)
        {
            Last = ms;
            Ms.Add(ms);
            if (Ms.Count > Keep) Ms.RemoveRange(0, Ms.Count - Keep);
        }

        /// <summary>Lost answers among the last 50, in percent.</summary>
        public int Loss()
        {
            int n = Math.Min(50, Ms.Count), lost = 0;
            for (var i = Ms.Count - n; i < Ms.Count; i++) if (Ms[i] < 0) lost++;
            return n == 0 ? 0 : (int)Math.Round(100.0 * lost / n);
        }

        /// <summary>The average change between answers that came, among the last 50 (ms).</summary>
        public int Jitter()
        {
            int prev = -1, sum = 0, n = 0;
            for (var i = Math.Max(0, Ms.Count - 50); i < Ms.Count; i++)
            {
                if (Ms[i] < 0) continue;
                if (prev >= 0) { sum += Math.Abs(Ms[i] - prev); n++; }
                prev = Ms[i];
            }
            return n == 0 ? 0 : (int)Math.Round((double)sum / n);
        }

        /// <summary>
        /// The history (up to an hour) in at most 60 points, each the average of its samples (-1: none came back).
        /// A short history keeps every sample, so the line shows from the first minutes.
        /// </summary>
        public List<int> Hour()
        {
            var per = Math.Max(1, (Ms.Count + 59) / 60);
            var list = new List<int>(60);
            for (var start = Ms.Count % per == 0 ? 0 : Ms.Count % per - per; start < Ms.Count; start += per)
            {
                int sum = 0, n = 0;
                for (var i = Math.Max(0, start); i < start + per; i++) if (Ms[i] >= 0) { sum += Ms[i]; n++; }
                list.Add(n == 0 ? -1 : sum / n);
            }
            return list;
        }
    }

    private sealed class GameLink
    {
        public string Name = "", Host = "";
        public readonly Series Ping = new();
        /// <summary>No answer to the last 5 pings while the internet answers: the server ignores ping.</summary>
        public bool Closed => Ping.Ms.Count >= 5 && Ping.Ms.Skip(Ping.Ms.Count - 5).All(m => m < 0);
    }

    public async Task RunAsync(CancellationToken ct)
    {
        using var ping = new Ping();
        while (!ct.IsCancellationRequested)
        {
            try { await Task.Delay(Every, ct); } catch (OperationCanceledException) { return; }
            if (Wanted() is not { } want) { lock (_gate) { _targets.Clear(); _game = null; } continue; }
            if (!_core.Hub.HasClients) continue; // no tablet: nothing measured, the history waits (a gap in the line)
            try
            {
                foreach (var t in want.Targets)
                {
                    var ms = await PingAsync(ping, t);
                    lock (_gate)
                    {
                        if (!_targets.TryGetValue(t, out var s)) _targets[t] = s = new Series();
                        s.Add(ms);
                    }
                }
                lock (_gate) foreach (var old in _targets.Keys.Except(want.Targets, StringComparer.OrdinalIgnoreCase).ToList()) _targets.Remove(old);
                if (want.Game && FindGame() is { } found)
                {
                    lock (_gate) if (_game is null || _game.Host != found.Host) _game = new GameLink { Name = found.Name, Host = found.Host };
                    var ms = await PingAsync(ping, found.Host);
                    lock (_gate) _game?.Ping.Add(ms);
                }
                else lock (_gate) _game = null;
                Changed?.Invoke();
            }
            catch (Exception ex) { Log.Warn($"net quality: {ex.Message}"); }
        }
    }

    private static async Task<int> PingAsync(Ping ping, string host)
    {
        try
        {
            var r = await ping.SendPingAsync(host, Timeout);
            return r.Status == IPStatus.Success ? (int)Math.Max(1, r.RoundtripTime) : -1;
        }
        catch { return -1; }
    }

    public object Message()
    {
        lock (_gate)
            return new
            {
                t = "netq",
                targets = _targets.Select(kv => new { host = kv.Key, ms = kv.Value.Last, loss = kv.Value.Loss(), jitter = kv.Value.Jitter(), hour = kv.Value.Hour() }).ToList(),
                game = _game is null ? null : new { name = _game.Name, host = _game.Host, ms = _game.Ping.Last, closed = _game.Closed, loss = _game.Ping.Loss(), jitter = _game.Ping.Jitter() },
            };
    }

    // ------------------------------------------------------------------ what the tablets show

    private sealed record Want(List<string> Targets, bool Game);

    /// <summary>The targets of every "Bağlantı Kalitesi" card (and performance cards with ping) on any layout; null when none.</summary>
    private Want? Wanted()
    {
        var cfg = _core.Config.Current;
        var pages = cfg.Pages.Concat(cfg.PortraitPages ?? []).Concat(cfg.DeviceLayouts.Values.SelectMany(d => d.Pages.Concat(d.PortraitPages ?? [])));
        var targets = new List<string>();
        bool any = false, game = false;
        foreach (var w in pages.SelectMany(p => p.Widgets))
        {
            if (w.Type == "netq")
            {
                any = true;
                if (!w.Opt.TryGetValue("game", out var g) || g != "0") game = true;
                Add(w.Opt.GetValueOrDefault("target"));
            }
            else if (w.Type == "system" && w.Opt.GetValueOrDefault("ping") == "1") { any = true; Add(w.Opt.GetValueOrDefault("target")); }
        }
        return any ? new Want(targets, game) : null;

        void Add(string? t)
        {
            t = Target(t);
            if (targets.Count < 3 && !targets.Contains(t, StringComparer.OrdinalIgnoreCase)) targets.Add(t);
        }
    }

    /// <summary>A host name or an IP address; anything else is the default.</summary>
    public static string Target(string? t)
    {
        t = (t ?? "").Trim();
        return t.Length is > 0 and <= 253 && t.All(c => char.IsAsciiLetterOrDigit(c) || c is '.' or '-' or ':') ? t : "1.1.1.1";
    }

    // ------------------------------------------------------------------ the game's server

    private sealed record Found(string Name, string Host);

    /// <summary>
    /// A game that is open (a program under a Steam library's "common" folder, or a game the store scan found) and the
    /// remote address it keeps the most TCP connections to, web ports (80/443) only when there is nothing else.
    /// shortcut: TCP only — Windows gives no remote address for UDP without admin rights (ETW); a UDP-only game falls back to the internet ping.
    /// </summary>
    private Found? FindGame()
    {
        var byPid = Connections();
        if (byPid.Count == 0) return null;
        var storeDirs = _core.StoreGames.Games.Select(g => g.Exe is { Length: > 0 } e ? Path.GetDirectoryName(e) : null)
            .Where(d => !string.IsNullOrEmpty(d)).Select(d => d!.TrimEnd('\\') + "\\").ToList();
        foreach (var (pid, remotes) in byPid)
        {
            var path = ImagePath(pid);
            if (path is null) continue;
            var steam = path.IndexOf("\\steamapps\\common\\", StringComparison.OrdinalIgnoreCase);
            if (steam < 0 && !storeDirs.Any(d => path.StartsWith(d, StringComparison.OrdinalIgnoreCase))) continue;
            var pick = remotes.Where(r => r.Port is not (80 or 443)).ToList();
            if (pick.Count == 0) pick = remotes;
            var host = pick.GroupBy(r => r.Address).OrderByDescending(g => g.Count()).First().Key;
            return new Found(GameName(path, steam), host);
        }
        return null;
    }

    private static string GameName(string path, int steam)
    {
        try
        {
            var v = FileVersionInfo.GetVersionInfo(path);
            if (v.ProductName is { Length: > 1 } p && !p.Contains("Unreal", StringComparison.OrdinalIgnoreCase) && !p.Contains("Unity", StringComparison.OrdinalIgnoreCase)) return p.Trim();
        }
        catch { }
        if (steam >= 0)
        {
            var rest = path[(steam + "\\steamapps\\common\\".Length)..];
            var cut = rest.IndexOf('\\');
            return cut > 0 ? rest[..cut] : rest;
        }
        return Path.GetFileNameWithoutExtension(path);
    }

    private sealed record Remote(string Address, int Port);

    [DllImport("iphlpapi.dll", SetLastError = true)]
    private static extern uint GetExtendedTcpTable(IntPtr table, ref int size, bool sort, int af, int tableClass, uint reserved);

    /// <summary>Established IPv4 TCP connections to public addresses, by process.</summary>
    private static Dictionary<int, List<Remote>> Connections()
    {
        const int AF_INET = 2, TCP_TABLE_OWNER_PID_CONNECTIONS = 4, ESTABLISHED = 5;
        var result = new Dictionary<int, List<Remote>>();
        var size = 0;
        GetExtendedTcpTable(IntPtr.Zero, ref size, false, AF_INET, TCP_TABLE_OWNER_PID_CONNECTIONS, 0);
        var buf = Marshal.AllocHGlobal(size + 4096);
        try
        {
            size += 4096;
            if (GetExtendedTcpTable(buf, ref size, false, AF_INET, TCP_TABLE_OWNER_PID_CONNECTIONS, 0) != 0) return result;
            var count = Marshal.ReadInt32(buf);
            for (var i = 0; i < count; i++)
            {
                var row = buf + 4 + i * 24; // MIB_TCPROW_OWNER_PID: state, local addr, local port, remote addr, remote port, pid
                if (Marshal.ReadInt32(row) != ESTABLISHED) continue;
                var ip = new IPAddress(BitConverter.GetBytes(Marshal.ReadInt32(row + 12)));
                if (!Public(ip)) continue;
                var port = (ushort)IPAddress.NetworkToHostOrder((short)Marshal.ReadInt16(row + 16));
                var pid = Marshal.ReadInt32(row + 20);
                if (!result.TryGetValue(pid, out var list)) result[pid] = list = [];
                list.Add(new Remote(ip.ToString(), port));
            }
        }
        finally { Marshal.FreeHGlobal(buf); }
        return result;
    }

    private static bool Public(IPAddress ip)
    {
        var b = ip.GetAddressBytes();
        return !(b[0] is 10 or 127 or 0 || (b[0] == 172 && b[1] is >= 16 and <= 31) || (b[0] == 192 && b[1] == 168) || (b[0] == 169 && b[1] == 254) || b[0] >= 224
                 || (b[0] == 100 && b[1] is >= 64 and <= 127));
    }

    [DllImport("kernel32.dll", SetLastError = true)] private static extern IntPtr OpenProcess(uint access, bool inherit, int pid);
    [DllImport("kernel32.dll")] private static extern bool CloseHandle(IntPtr h);
    [DllImport("kernel32.dll", CharSet = CharSet.Unicode)] private static extern bool QueryFullProcessImageName(IntPtr h, int flags, StringBuilder name, ref int size);

    internal static string? ImagePath(int pid)
    {
        var h = OpenProcess(0x1000 /* PROCESS_QUERY_LIMITED_INFORMATION */, false, pid);
        if (h == IntPtr.Zero) return null;
        try
        {
            var sb = new StringBuilder(1024);
            var n = sb.Capacity;
            return QueryFullProcessImageName(h, 0, sb, ref n) ? sb.ToString(0, n) : null;
        }
        finally { CloseHandle(h); }
    }
}
