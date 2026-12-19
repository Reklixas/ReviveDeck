using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace ReviveDeck;

/// <summary>
/// "Şifre Yöneticisi": a small password vault on the PC. Everything (entries and the pattern's hash) lives in vault.dat,
/// encrypted with the Windows account's key (DPAPI); never in config.json or the settings export. A paired tablet opens
/// it with a pattern (3 × 3 dots): the PC checks it (PBKDF2 hash, a growing wait after every 5 wrong tries) and keeps
/// that tablet unlocked until it has been idle for the auto-lock time. The tablet gets titles and user names; a
/// password only when "Göster" is pressed, or it is typed on the PC ("Yaz") without reaching the tablet at all.
/// </summary>
public sealed class VaultService
{
    private readonly AgentCore _core;
    private readonly object _gate = new();
    private readonly Dictionary<string, long> _unlocked = new(); // device id → unlocked until (unix ms)
    private int _fails;
    private long _waitUntil;

    public VaultService(AgentCore core) { _core = core; }

    public sealed class Entry
    {
        public string Id { get; set; } = "";
        public string Title { get; set; } = "";
        public string Url { get; set; } = "";
        public string User { get; set; } = "";
        public string Pass { get; set; } = "";
        public string Note { get; set; } = "";
    }

    private sealed class Data
    {
        public List<Entry> Items { get; set; } = [];
        public string? Salt { get; set; }
        public string? Hash { get; set; }
    }

    private static string FilePath => Path.Combine(DeckPaths.Data, "vault.dat");
    private static long NowMs => DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();

    private static Data Load()
    {
        try
        {
            if (!File.Exists(FilePath)) return new();
            var plain = ProtectedData.Unprotect(File.ReadAllBytes(FilePath), null, DataProtectionScope.CurrentUser);
            return JsonSerializer.Deserialize<Data>(plain) ?? new();
        }
        catch (Exception ex) { Log.Warn($"vault: load {ex.Message}"); throw new InvalidOperationException("vault.dat could not be opened"); }
    }

    private static void Save(Data d)
    {
        var blob = ProtectedData.Protect(JsonSerializer.SerializeToUtf8Bytes(d), null, DataProtectionScope.CurrentUser);
        var tmp = FilePath + ".tmp";
        File.WriteAllBytes(tmp, blob);
        File.Move(tmp, FilePath, overwrite: true);
    }

    private int AutoLockSeconds => Math.Clamp(_core.Config.Current.Vault.AutoLock, 15, 900);

    // ------------------------------------------------------------------ settings page

    public bool HasPattern() { lock (_gate) return Load().Hash is not null; }

    /// <summary>Titles, addresses and user names only (passwords stay out of lists).</summary>
    public List<object> List()
    {
        lock (_gate)
            return Load().Items.OrderBy(e => e.Title, StringComparer.CurrentCultureIgnoreCase)
                .Select(e => (object)new { e.Id, e.Title, e.Url, e.User, e.Note }).ToList();
    }

    public string? Reveal(string id) { lock (_gate) return Load().Items.FirstOrDefault(e => e.Id == id)?.Pass; }

    /// <summary>Adds an entry, or changes the one with the same id (an empty password keeps the old one).</summary>
    public void Put(Entry e)
    {
        lock (_gate)
        {
            var d = Load();
            e.Title = Clip(e.Title, 120); e.Url = Clip(e.Url, 500); e.User = Clip(e.User, 200); e.Note = Clip(e.Note, 1000); e.Pass = Clip(e.Pass, 500);
            if (e.Title.Length == 0) e.Title = TitleFromUrl(e.Url) ?? e.User;
            var old = d.Items.FirstOrDefault(x => x.Id == e.Id && e.Id.Length > 0);
            if (old is not null)
            {
                if (e.Pass.Length == 0) e.Pass = old.Pass;
                d.Items[d.Items.IndexOf(old)] = e;
            }
            else { e.Id = SettingsStore.NewId(); d.Items.Add(e); }
            Save(d);
        }
    }

    public void Delete(string id) { lock (_gate) { var d = Load(); d.Items.RemoveAll(e => e.Id == id); Save(d); } }

    public void SetPattern(string pattern)
    {
        if (!ValidPattern(pattern)) throw new ArgumentException("pattern");
        lock (_gate)
        {
            var d = Load();
            var salt = RandomNumberGenerator.GetBytes(16);
            d.Salt = Convert.ToBase64String(salt);
            d.Hash = Convert.ToBase64String(Hash(pattern, salt));
            Save(d);
            _unlocked.Clear(); // a new pattern locks every tablet
        }
    }

    private static byte[] Hash(string pattern, byte[] salt) => Rfc2898DeriveBytes.Pbkdf2(Encoding.UTF8.GetBytes(pattern), salt, 120_000, HashAlgorithmName.SHA256, 32);

    /// <summary>"0,4,8,5": 4–9 different dots of the 3 × 3 grid, numbered 0–8.</summary>
    internal static bool ValidPattern(string p)
    {
        var parts = p.Split(',');
        return parts.Length is >= 4 and <= 9 && parts.All(x => x.Length == 1 && x[0] is >= '0' and <= '8') && parts.Distinct().Count() == parts.Length;
    }

    // ------------------------------------------------------------------ the tablet

    public bool IsUnlocked(string device)
    {
        lock (_gate)
        {
            if (!_unlocked.TryGetValue(device, out var until)) return false;
            if (NowMs < until) return true;
            _unlocked.Remove(device);
            return false;
        }
    }

    private void Touch(string device) { lock (_gate) _unlocked[device] = NowMs + AutoLockSeconds * 1000L; }

    public void Lock(string device) { lock (_gate) _unlocked.Remove(device); }

    /// <summary>null when it opened, else "wrong" (with tries left) or "wait" (seconds).</summary>
    // ------------------------------------------------------------------ the settings page's lock

    // The browser's Şifreler view opens only with the tablet pattern or Windows Hello: anyone at an unlocked PC could
    // otherwise read the list or set a new pattern. A success gives a random key the page sends with every vault
    // call (kept in memory only: a reload locks again); it ends after the auto-lock time without use.
    private string? _webKey;
    private long _webUntil, _helloAt;

    private string NewWebKey(bool hello)
    {
        _webKey = Convert.ToHexString(RandomNumberGenerator.GetBytes(24));
        _webUntil = NowMs + Math.Max(300, AutoLockSeconds) * 1000L;
        if (hello) _helloAt = NowMs;
        return _webKey;
    }

    /// <summary>Opens the page's lock with the pattern (same wrong-try limits as the tablet).</summary>
    public (string? Key, string? Err, int Value) WebUnlock(string pattern)
    {
        var (err, value) = Unlock("web", pattern);
        if (err is not null) return (null, err, value);
        lock (_gate) return (NewWebKey(false), null, 0);
    }

    /// <summary>A key after Windows Hello said yes (or, with no pattern and no Hello on this PC, at once).</summary>
    public string WebUnlockTrusted(bool hello) { lock (_gate) return NewWebKey(hello); }

    public bool WebOk(string? key)
    {
        lock (_gate)
        {
            if (_webKey is null || key is null || NowMs > _webUntil) return false;
            if (!CryptographicOperations.FixedTimeEquals(Encoding.ASCII.GetBytes(key), Encoding.ASCII.GetBytes(_webKey))) return false;
            _webUntil = NowMs + Math.Max(300, AutoLockSeconds) * 1000L;
            return true;
        }
    }

    /// <summary>Windows Hello confirmed in the last two minutes (to set a new pattern without the old one).</summary>
    public bool RecentHello() { lock (_gate) return NowMs - _helloAt < 120_000; }

    public void WebLock() { lock (_gate) { _webKey = null; _helloAt = 0; } }

    /// <summary>The settings page's "Deseni Değiştir": the current pattern drawn again before a new one is set.</summary>
    public bool CheckPattern(string pattern)
    {
        lock (_gate)
        {
            var d = Load();
            if (d.Hash is null || d.Salt is null || !ValidPattern(pattern)) return false;
            return CryptographicOperations.FixedTimeEquals(Hash(pattern, Convert.FromBase64String(d.Salt)), Convert.FromBase64String(d.Hash));
        }
    }

    public (string? Err, int Value) Unlock(string device, string pattern)
    {
        lock (_gate)
        {
            var now = NowMs;
            if (now < _waitUntil) return ("wait", (int)Math.Ceiling((_waitUntil - now) / 1000.0));
            var d = Load();
            if (d.Hash is null || d.Salt is null || !ValidPattern(pattern)) return ("wrong", 5 - _fails % 5);
            var ok = CryptographicOperations.FixedTimeEquals(Hash(pattern, Convert.FromBase64String(d.Salt)), Convert.FromBase64String(d.Hash));
            if (!ok)
            {
                _fails++;
                if (_fails % 5 == 0)
                {
                    // 30 s after five wrong tries, doubling each round, at most 15 minutes
                    var wait = Math.Min(900, 30 << Math.Min(5, _fails / 5 - 1));
                    _waitUntil = now + wait * 1000L;
                    Log.Warn($"vault: {_fails} wrong patterns, waiting {wait} s");
                    return ("wait", wait);
                }
                return ("wrong", 5 - _fails % 5);
            }
            _fails = 0;
            _unlocked[device] = now + AutoLockSeconds * 1000L;
            return (null, 0);
        }
    }

    /// <summary>The tablet's view: locked, or the list (no passwords).</summary>
    public object State(string device, string? err = null, int value = 0)
    {
        var open = IsUnlocked(device);
        if (open) Touch(device);
        return new
        {
            t = "vault",
            has = HasPattern(),
            open,
            err, value,
            autolock = AutoLockSeconds,
            items = open ? List() : null,
        };
    }

    /// <summary>A password for "Göster", only while that tablet is unlocked.</summary>
    public string? Show(string device, string id)
    {
        if (!IsUnlocked(device)) return null;
        Touch(device);
        return Reveal(id);
    }

    /// <summary>Types the user name or the password into the PC's window in front; nothing goes to the tablet.</summary>
    public bool Type(string device, string id, bool pass)
    {
        if (!IsUnlocked(device)) return false;
        Touch(device);
        Entry? e;
        lock (_gate) e = Load().Items.FirstOrDefault(x => x.Id == id);
        var text = e is null ? null : pass ? e.Pass : e.User;
        if (string.IsNullOrEmpty(text)) return false;
        KeyPresser.TypeString(text);
        return true;
    }

    // ------------------------------------------------------------------ CSV (browser exports)

    private static readonly string[] TitleCols = ["name", "title", "account", "site"];
    private static readonly string[] UrlCols = ["url", "login_uri", "origin", "website", "web site", "hostname", "address"];
    private static readonly string[] UserCols = ["username", "login_username", "user", "login", "email", "user name", "e-mail"];
    private static readonly string[] PassCols = ["password", "login_password", "pass"];
    private static readonly string[] NoteCols = ["note", "notes", "extra", "comment", "comments"];

    /// <summary>
    /// Chrome, Edge, Brave, Opera (name,url,username,password,note), Firefox (url,username,password,…), Safari
    /// (Title,URL,Username,Password,Notes), Bitwarden (name,login_uri,login_username,login_password,notes) and similar.
    /// An entry with the same address and user name gets the new password. Returns (added, updated, skipped).
    /// </summary>
    public (int Added, int Updated, int Skipped) Import(string csv)
    {
        var rows = ParseCsv(csv);
        if (rows.Count < 2) return (0, 0, 0);
        var head = rows[0].Select(h => h.Trim().Trim('\uFEFF').ToLowerInvariant()).ToList();
        int Col(string[] names) { foreach (var n in names) { var i = head.IndexOf(n); if (i >= 0) return i; } return -1; }
        int ct = Col(TitleCols), cu = Col(UrlCols), cn = Col(UserCols), cp = Col(PassCols), co = Col(NoteCols);
        if (cp < 0) throw new InvalidDataException("no password column");
        int added = 0, updated = 0, skipped = 0;
        lock (_gate)
        {
            var d = Load();
            foreach (var r in rows.Skip(1))
            {
                string At(int i) => i >= 0 && i < r.Count ? r[i].Trim() : "";
                var e = new Entry { Title = Clip(At(ct), 120), Url = Clip(At(cu), 500), User = Clip(At(cn), 200), Pass = Clip(At(cp), 500), Note = Clip(At(co), 1000) };
                if (e.Pass.Length == 0) { skipped++; continue; }
                if (e.Title.Length == 0) e.Title = TitleFromUrl(e.Url) ?? e.User;
                var same = d.Items.FirstOrDefault(x => x.User == e.User && Host(x.Url) == Host(e.Url) && Host(e.Url).Length > 0);
                if (same is not null) { same.Pass = e.Pass; if (e.Note.Length > 0) same.Note = e.Note; updated++; }
                else { e.Id = SettingsStore.NewId(); d.Items.Add(e); added++; }
            }
            Save(d);
        }
        Log.Info($"vault: CSV import {added} added, {updated} updated, {skipped} skipped");
        return (added, updated, skipped);
    }

    /// <summary>The whole vault as a CSV that browsers import (name,url,username,password,note): plain text.</summary>
    public string Export()
    {
        var b = new StringBuilder("name,url,username,password,note\r\n");
        lock (_gate)
            foreach (var e in Load().Items)
                b.Append(string.Join(',', new[] { e.Title, e.Url, e.User, e.Pass, e.Note }.Select(Quote))).Append("\r\n");
        return b.ToString();
    }

    private static string Quote(string s) => s.IndexOfAny([',', '"', '\r', '\n']) >= 0 ? "\"" + s.Replace("\"", "\"\"") + "\"" : s;

    /// <summary>RFC 4180: quoted fields with commas, doubled quotes and line breaks.</summary>
    internal static List<List<string>> ParseCsv(string text)
    {
        var rows = new List<List<string>>();
        var row = new List<string>();
        var f = new StringBuilder();
        bool quoted = false;
        for (var i = 0; i < text.Length; i++)
        {
            var ch = text[i];
            if (quoted)
            {
                if (ch == '"' && i + 1 < text.Length && text[i + 1] == '"') { f.Append('"'); i++; }
                else if (ch == '"') quoted = false;
                else f.Append(ch);
                continue;
            }
            if (ch == '"' && f.Length == 0) quoted = true;
            else if (ch == ',') { row.Add(f.ToString()); f.Clear(); }
            else if (ch is '\n' or '\r')
            {
                if (ch == '\r' && i + 1 < text.Length && text[i + 1] == '\n') i++;
                row.Add(f.ToString()); f.Clear();
                if (row.Count > 1 || row[0].Length > 0) rows.Add(row);
                row = [];
            }
            else f.Append(ch);
        }
        row.Add(f.ToString());
        if (row.Count > 1 || row[0].Length > 0) rows.Add(row);
        return rows;
    }

    private static string Host(string url) =>
        Uri.TryCreate(url.Contains("://") ? url : "https://" + url, UriKind.Absolute, out var u) && url.Length > 0 ? u.Host.ToLowerInvariant().Replace("www.", "") : "";

    private static string? TitleFromUrl(string url) => Host(url) is { Length: > 0 } h ? h : null;

    private static string Clip(string? s, int max) { s = (s ?? "").Trim(); return s.Length > max ? s[..max] : s; }

    public static void SelfTest()
    {
        var rows = ParseCsv("name,url,username,password,note\r\n\"Gmail, kişisel\",https://mail.google.com,ali@x.com,\"p\"\"w,1\",\"iki\nsatır\"\r\n");
        System.Diagnostics.Debug.Assert(rows.Count == 2 && rows[1][0] == "Gmail, kişisel" && rows[1][3] == "p\"w,1" && rows[1][4] == "iki\nsatır");
        System.Diagnostics.Debug.Assert(ValidPattern("0,4,8,5") && !ValidPattern("0,4,8") && !ValidPattern("0,4,4,5") && !ValidPattern("0,4,9,5"));
        System.Diagnostics.Debug.Assert(Host("https://www.Example.com/login") == "example.com");
    }
}

public sealed class VaultConfig
{
    /// <summary>Seconds without use before a tablet locks the vault again.</summary>
    public int AutoLock { get; set; } = 60;
}
