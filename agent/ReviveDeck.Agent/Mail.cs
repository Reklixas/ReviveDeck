using System.Diagnostics;
using System.Globalization;
using System.Net.Security;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace ReviveDeck;

/// <summary>
/// "Posta Kutusu": how many unread mails each account has, and whether one is from an important sender. Only counts
/// are asked for (IMAP STATUS UNSEEN); important senders are found by the server (SEARCH UNSEEN FROM), so no subject,
/// body or attachment is ever downloaded. The sender's name is fetched (the From line alone) only when a card asks to
/// show it. Passwords are encrypted with the Windows account's key (DPAPI) in mail.dat: never in config.json, never
/// sent to a tablet.
/// </summary>
public sealed class MailService
{
    private readonly AgentCore _core;
    private readonly Dictionary<string, State> _state = new();
    private readonly SemaphoreSlim _poll = new(1, 1);
    private static string SecretsPath => Path.Combine(DeckPaths.Data, "mail.dat");
    public event Action? Changed;

    public sealed class State
    {
        public int Unread;
        public int Important;
        public string? From;
        /// <summary>The newest unread mails (up to 5): sender, subject and arrival time; only when a card shows them.</summary>
        public List<Recent>? Recent;
        public string? Error;
        public long At;
    }

    public MailService(AgentCore core) { _core = core; }

    public static readonly Dictionary<string, (string Host, int Port, string Web)> Presets = new()
    {
        ["gmail"] = ("imap.gmail.com", 993, "https://mail.google.com/"),
        ["outlook"] = ("outlook.office365.com", 993, "https://outlook.live.com/mail/"),
        ["yandex"] = ("imap.yandex.com", 993, "https://mail.yandex.com/"),
    };

    // ------------------------------------------------------------------ passwords (DPAPI, current Windows user)

    private static Dictionary<string, string> LoadSecrets()
    {
        try
        {
            if (!File.Exists(SecretsPath)) return new();
            var plain = ProtectedData.Unprotect(File.ReadAllBytes(SecretsPath), null, DataProtectionScope.CurrentUser);
            return JsonSerializer.Deserialize<Dictionary<string, string>>(plain) ?? new();
        }
        catch (Exception ex) { Log.Warn($"mail: secrets {ex.Message}"); return new(); }
    }

    private static void SaveSecrets(Dictionary<string, string> s)
    {
        var blob = ProtectedData.Protect(JsonSerializer.SerializeToUtf8Bytes(s), null, DataProtectionScope.CurrentUser);
        File.WriteAllBytes(SecretsPath, blob);
    }

    public static bool HasPassword(string id) => LoadSecrets().ContainsKey(id);

    public static void SetPassword(string id, string? password)
    {
        lock (SecretsLock)
        {
            var s = LoadSecrets();
            if (string.IsNullOrEmpty(password)) s.Remove(id); else s[id] = password;
            SaveSecrets(s);
        }
    }

    private static readonly object SecretsLock = new();

    /// <summary>Drops the passwords of accounts that no longer exist.</summary>
    public static void Prune(IEnumerable<string> ids)
    {
        lock (SecretsLock)
        {
            var s = LoadSecrets();
            var keep = ids.ToHashSet();
            if (s.Keys.All(keep.Contains)) return;
            foreach (var k in s.Keys.Where(k => !keep.Contains(k)).ToList()) s.Remove(k);
            SaveSecrets(s);
        }
    }

    // ------------------------------------------------------------------ polling

    private bool Wanted() =>
        _core.Config.Current.Mail.Accounts.Count > 0 && _core.Config.Current.AllPages().SelectMany(p => p.Widgets).Any(w => w.Type == "mail");

    /// <summary>A mail card lists the newest unread mails (its "Son okunmamışlar" setting, on by default).</summary>
    private bool WantList() =>
        _core.Config.Current.AllPages().SelectMany(p => p.Widgets).Any(w => w.Type == "mail" && w.Opt.GetValueOrDefault("list") != "0");

    private bool WantNames() =>
        _core.Config.Current.AllPages().SelectMany(p => p.Widgets).Any(w => w.Type == "mail" && w.Opt.GetValueOrDefault("sender") == "1");

    public async Task RunAsync(CancellationToken ct)
    {
        long last = 0;
        while (!ct.IsCancellationRequested)
        {
            try { await Task.Delay(5000, ct); } catch (OperationCanceledException) { return; }
            if (!_core.Hub.HasClients || !Wanted()) continue;
            var every = Math.Clamp(_core.Config.Current.Mail.Minutes, 2, 5) * 60;
            var now = DateTimeOffset.UtcNow.ToUnixTimeSeconds();
            if (now - last < every) continue;
            last = now;
            await PollAllAsync(ct);
        }
    }

    public async Task PollAllAsync(CancellationToken ct = default)
    {
        if (!await _poll.WaitAsync(0, ct)) return;
        try
        {
            var cfg = _core.Config.Current.Mail;
            var secrets = LoadSecrets();
            var names = WantNames();
            foreach (var a in cfg.Accounts)
            {
                var st = new State { At = DateTimeOffset.UtcNow.ToUnixTimeSeconds() };
                if (!secrets.TryGetValue(a.Id, out var pass)) st.Error = "Şifre girilmemiş";
                else
                {
                    try
                    {
                        var r = await CheckAsync(a, pass, cfg.Important, names, WantList(), ct);
                        st.Unread = r.Unread; st.Important = r.Important; st.From = r.From; st.Recent = r.Recent;
                    }
                    catch (Exception ex) { st.Error = Explain(ex, a.Kind); Log.Warn($"mail: {a.Name}: {ex.Message}"); }
                }
                lock (_state) _state[a.Id] = st;
            }
            lock (_state) foreach (var k in _state.Keys.Where(k => cfg.Accounts.All(a => a.Id != k)).ToList()) _state.Remove(k);
            Changed?.Invoke();
        }
        finally { _poll.Release(); }
    }

    /// <summary>The error as the card shows it.</summary>
    private static string Explain(Exception ex, string kind) => ex switch
    {
        // Gmail and Yandex refuse the account's normal password over IMAP: only an app password works
        ImapAuthException when kind is "gmail" or "yandex" => "Giriş reddedildi: normal şifre değil, uygulama şifresi gerekli",
        ImapAuthException => "Şifre ya da kullanıcı adı yanlış",
        SocketException or TimeoutException or OperationCanceledException => "Sunucuya ulaşılamıyor",
        System.Security.Authentication.AuthenticationException => "Güvenli bağlantı kurulamadı",
        IOException => "Bağlantı koptu",
        _ => "Kontrol edilemedi",
    };

    public object Message()
    {
        var cfg = _core.Config.Current.Mail;
        var names = WantNames();
        lock (_state)
            return new
            {
                t = "mail",
                quiet = Quiet(cfg),
                accounts = cfg.Accounts.Select(a =>
                {
                    _state.TryGetValue(a.Id, out var s);
                    return new { id = a.Id, name = a.Name, color = a.Color, unread = s?.Unread ?? 0, star = s?.Important ?? 0, from = names ? s?.From : null, err = s?.Error, wait = s is null,
                        recent = s?.Recent?.Select(x => new { f = x.From, s = x.Subject, at = x.At }) };
                }),
                icons = IconSet.Pick(["mail", "star"]),
            };
    }

    public static bool Quiet(MailConfig cfg)
    {
        if (!TimeOnly.TryParse(cfg.QuietFrom, out var from) || !TimeOnly.TryParse(cfg.QuietTo, out var to) || from == to) return false;
        var now = TimeOnly.FromDateTime(DateTime.Now);
        return from < to ? now >= from && now < to : now >= from || now < to;
    }

    /// <summary>Opens the account's web mail (or the default mail program) on the PC.</summary>
    public void Open(string id)
    {
        var a = _core.Config.Current.Mail.Accounts.FirstOrDefault(x => x.Id == id);
        if (a is null) return;
        var url = a.Web.Length > 0 ? a.Web : Presets.TryGetValue(a.Kind, out var p) ? p.Web : "mailto:";
        if (url.StartsWith("https://", StringComparison.OrdinalIgnoreCase) || url == "mailto:") Shell.OpenUrl(url);
    }

    // ------------------------------------------------------------------ a tiny IMAP client (TLS only)

    public sealed class ImapAuthException(string m) : Exception(m);

    public record Recent(string From, string Subject, long At);
    public record Result(int Unread, int Important, string? From, List<Recent>? Recent);

    public static async Task<Result> CheckAsync(MailAccount a, string password, IEnumerable<string> important, bool names, bool list, CancellationToken ct)
    {
        var (host, port) = Presets.TryGetValue(a.Kind, out var p) ? (p.Host, p.Port) : (a.Host, a.Port is > 0 and < 65536 ? a.Port : 993);
        if (string.IsNullOrWhiteSpace(host)) throw new InvalidOperationException("no server");
        using var cts = CancellationTokenSource.CreateLinkedTokenSource(ct);
        cts.CancelAfter(TimeSpan.FromSeconds(25));
        using var tcp = new TcpClient();
        await tcp.ConnectAsync(host, port, cts.Token);
        await using var ssl = new SslStream(tcp.GetStream());
        await ssl.AuthenticateAsClientAsync(new SslClientAuthenticationOptions { TargetHost = host }, cts.Token);
        var imap = new Imap(ssl, cts.Token);
        var greet = await imap.LineAsync();
        if (!greet.StartsWith("* OK", StringComparison.OrdinalIgnoreCase)) throw new IOException("greeting");
        // app passwords are shown as "abcd efgh ijkl mnop"; the spaces are not part of them
        if (a.Kind is "gmail" or "yandex") password = password.Replace(" ", "");
        var login = await imap.CommandAsync($"LOGIN {Imap.Quote(a.User.Trim())} {Imap.Quote(password)}");
        if (!login.Ok) throw new ImapAuthException(login.Status);
        var status = await imap.CommandAsync("STATUS INBOX (UNSEEN)");
        var unread = 0;
        foreach (var l in status.Lines)
        {
            var m = Regex.Match(l, @"UNSEEN (\d+)", RegexOptions.IgnoreCase);
            if (m.Success) unread = int.Parse(m.Groups[1].Value);
        }
        var hits = new SortedSet<long>();
        List<Recent>? recent = null;
        // Gmail files promotions, social and updates under the inbox too: only its Primary tab counts here
        var gmail = host.Equals("imap.gmail.com", StringComparison.OrdinalIgnoreCase);
        const string Primary = " X-GM-RAW \"category:primary\"";
        if (unread > 0)
        {
            var sel = await imap.CommandAsync("EXAMINE INBOX"); // read-only: nothing is marked as read
            List<long>? unseen = null;
            if (sel.Ok && (list || gmail))
            {
                var all = await imap.CommandAsync("UID SEARCH UNSEEN" + (gmail ? Primary : ""));
                unseen = all.Lines.Where(l => l.StartsWith("* SEARCH", StringComparison.OrdinalIgnoreCase))
                    .SelectMany(l => l[8..].Split(' ', StringSplitOptions.RemoveEmptyEntries))
                    .Select(n => long.TryParse(n, out var u) ? u : -1).Where(u => u > 0).ToList();
                if (gmail && all.Ok) unread = unseen.Count;
            }
            if (unseen is not null && list)
            {
                // the five newest unread: only their From and Subject lines and arrival time (PEEK: stays unread)
                var uids = unseen.OrderByDescending(u => u).Take(5).ToList();
                recent = [];
                foreach (var uid in uids)
                {
                    var r = await imap.CommandAsync($"UID FETCH {uid} (INTERNALDATE BODY.PEEK[HEADER.FIELDS (FROM SUBJECT)])");
                    var head = string.Join("\n", r.Literals);
                    var at = 0L;
                    var dm = r.Lines.Select(l => Regex.Match(l, "INTERNALDATE \"([^\"]+)\"")).FirstOrDefault(m => m.Success);
                    if (dm is not null && InternalDate(dm.Groups[1].Value) is { } d) at = d.ToUnixTimeSeconds();
                    recent.Add(new Recent(SenderName(head) ?? "", Subject(head), at));
                }
            }
            if (sel.Ok)
                foreach (var addr in important.Where(x => x.Contains('@')).Take(30))
                {
                    var r = await imap.CommandAsync($"UID SEARCH UNSEEN FROM {Imap.Quote(addr)}" + (gmail ? Primary : ""));
                    foreach (var l in r.Lines.Where(l => l.StartsWith("* SEARCH", StringComparison.OrdinalIgnoreCase)))
                        foreach (var n in l[8..].Split(' ', StringSplitOptions.RemoveEmptyEntries))
                            if (long.TryParse(n, out var uid)) hits.Add(uid);
                }
        }
        string? from = null;
        if (names && hits.Count > 0)
        {
            var r = await imap.CommandAsync($"UID FETCH {hits.Max} (BODY.PEEK[HEADER.FIELDS (FROM)])");
            from = SenderName(string.Join("\n", r.Literals));
        }
        try { await imap.CommandAsync("LOGOUT"); } catch { }
        return new Result(unread, hits.Count, from, recent);
    }

    /// <summary>IMAP's INTERNALDATE ("17-Jul-1996 02:44:25 -0700").</summary>
    public static DateTimeOffset? InternalDate(string v)
    {
        var t = Regex.Replace(v.Trim(), @"([+-]\d\d)(\d\d)$", "$1:$2");
        return DateTimeOffset.TryParseExact(t, "d-MMM-yyyy HH:mm:ss zzz", CultureInfo.InvariantCulture, DateTimeStyles.AllowWhiteSpaces, out var d) ? d : null;
    }

    /// <summary>The Subject line, decoded and unfolded, at most 120 characters.</summary>
    public static string Subject(string header)
    {
        var line = Regex.Replace(header, @"\r?\n[ \t]+", " ");
        var m = Regex.Match(line, @"^Subject:\s*(.*)$", RegexOptions.IgnoreCase | RegexOptions.Multiline);
        var v = m.Success ? Decode(m.Groups[1].Value.Trim()).Trim() : "";
        if (v.Length == 0) v = "(Konu yok)";
        return v.Length > 120 ? v[..120] : v;
    }

    /// <summary>"Ayşe Yılmaz" from a From line ("=?UTF-8?B?...?= &lt;a@b.c&gt;" included); the address when there is no name.</summary>
    public static string? SenderName(string header)
    {
        var line = Regex.Replace(header, @"\r?\n[ \t]+", " ");
        var m = Regex.Match(line, @"^From:\s*(.+)$", RegexOptions.IgnoreCase | RegexOptions.Multiline);
        if (!m.Success) return null;
        var v = Decode(m.Groups[1].Value.Trim());
        var name = Regex.Replace(v, @"<[^>]*>", "").Trim().Trim('"').Trim();
        if (name.Length == 0) name = Regex.Match(v, @"<([^>]*)>").Groups[1].Value;
        return name.Length > 60 ? name[..60] : name;
    }

    private static string Decode(string s) => Regex.Replace(s, @"=\?([^?]+)\?([bBqQ])\?([^?]*)\?=(?:\s+(?==\?))?", m => // space only between two encoded words is dropped
    {
        try
        {
            var enc = Encoding.GetEncoding(m.Groups[1].Value);
            var raw = m.Groups[2].Value.ToUpperInvariant() == "B"
                ? Convert.FromBase64String(m.Groups[3].Value)
                : QDecode(m.Groups[3].Value);
            return enc.GetString(raw);
        }
        catch { return m.Value; }
    });

    private static byte[] QDecode(string s)
    {
        var bytes = new List<byte>();
        for (var i = 0; i < s.Length; i++)
        {
            if (s[i] == '_') bytes.Add(0x20);
            else if (s[i] == '=' && i + 2 < s.Length) { bytes.Add(Convert.ToByte(s.Substring(i + 1, 2), 16)); i += 2; }
            else bytes.Add((byte)s[i]);
        }
        return bytes.ToArray();
    }

    private sealed class Imap(Stream s, CancellationToken ct)
    {
        private int _tag;
        private readonly byte[] _one = new byte[1];

        public sealed record Response(bool Ok, string Status, List<string> Lines, List<string> Literals);

        public static string Quote(string v) => "\"" + v.Replace("\\", "\\\\").Replace("\"", "\\\"") + "\"";

        public async Task<string> LineAsync()
        {
            var buf = new List<byte>(128);
            while (true)
            {
                if (await s.ReadAsync(_one, ct) == 0) throw new IOException("closed");
                if (_one[0] == '\n') break;
                if (_one[0] != '\r') buf.Add(_one[0]);
                if (buf.Count > 100_000) throw new IOException("line too long");
            }
            return Encoding.UTF8.GetString(buf.ToArray());
        }

        public async Task<Response> CommandAsync(string cmd)
        {
            var tag = "a" + ++_tag;
            await s.WriteAsync(Encoding.UTF8.GetBytes(tag + " " + cmd + "\r\n"), ct);
            await s.FlushAsync(ct);
            var lines = new List<string>();
            var literals = new List<string>();
            while (true)
            {
                var line = await LineAsync();
                var lit = Regex.Match(line, @"\{(\d+)\}$");
                if (lit.Success)
                {
                    var n = int.Parse(lit.Groups[1].Value);
                    if (n > 64_000) throw new IOException("literal too big");
                    var data = new byte[n];
                    var got = 0;
                    while (got < n)
                    {
                        var r = await s.ReadAsync(data.AsMemory(got, n - got), ct);
                        if (r == 0) throw new IOException("closed");
                        got += r;
                    }
                    literals.Add(Encoding.UTF8.GetString(data));
                }
                if (line.StartsWith(tag + " ", StringComparison.Ordinal))
                {
                    var rest = line[(tag.Length + 1)..];
                    return new Response(rest.StartsWith("OK", StringComparison.OrdinalIgnoreCase), rest, lines, literals);
                }
                lines.Add(line);
            }
        }
    }

    /// <summary>Self-check of the parts that need no server (run from the settings page's "Dene" path once).</summary>
    public static void SelfTest()
    {
        Debug.Assert(SenderName("From: \"Ayşe Y\" <a@b.c>\r\n") == "Ayşe Y");
        Debug.Assert(SenderName("From: =?UTF-8?B?QXnFn2U=?= <a@b.c>") == "Ayşe");
        Debug.Assert(SenderName("From: <x@y.z>") == "x@y.z");
        Debug.Assert(Subject("From: a\r\nSubject: =?UTF-8?B?QXnFn2U=?= hi\r\n") == "Ayşe hi");
        Debug.Assert(InternalDate(" 7-Jul-1996 02:44:25 -0700")?.ToUnixTimeSeconds() == 836732665);
        Debug.Assert(Imap.Quote("a\"b\\c") == "\"a\\\"b\\\\c\"");
    }
}

public sealed class MailConfig
{
    public List<MailAccount> Accounts { get; set; } = [];
    /// <summary>Addresses whose unread mail makes the card glow.</summary>
    public List<string> Important { get; set; } = [];
    public string QuietFrom { get; set; } = "23:00";
    public string QuietTo { get; set; } = "07:00";
    /// <summary>How often to ask, 2–5 minutes.</summary>
    public int Minutes { get; set; } = 3;
}

public sealed class MailAccount
{
    public string Id { get; set; } = "";
    public string Name { get; set; } = "";
    /// <summary>gmail, outlook, yandex or custom.</summary>
    public string Kind { get; set; } = "gmail";
    public string User { get; set; } = "";
    public string Host { get; set; } = "";
    public int Port { get; set; } = 993;
    public string Color { get; set; } = "#4F8CFF";
    /// <summary>The page a tap opens; empty for the provider's web mail (or the default mail program).</summary>
    public string Web { get; set; } = "";
}
