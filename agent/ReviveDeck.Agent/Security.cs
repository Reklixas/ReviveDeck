using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Text;

namespace ReviveDeck;

/// <summary>
/// The agent's own TLS certificate for the tablet port. RSA 2048 + SHA-256 because Android 4.x speaks it well.
/// Tablets pin its SHA-256 fingerprint at pairing time, so no certificate authority is involved.
/// </summary>
public sealed class CertStore
{
    private X509Certificate2? _cert;

    public X509Certificate2 Certificate => _cert ?? throw new InvalidOperationException("certificate not loaded");

    /// <summary>Upper-case hex SHA-256 of the certificate's DER bytes.</summary>
    public string Fingerprint { get; private set; } = "";

    public void Load()
    {
        var password = PasswordFor(Environment.UserName);
        if (File.Exists(DeckPaths.Certificate))
        {
            try
            {
                _cert = X509CertificateLoader.LoadPkcs12FromFile(DeckPaths.Certificate, password,
                    X509KeyStorageFlags.UserKeySet | X509KeyStorageFlags.PersistKeySet);
                if (_cert.NotAfter > DateTime.Now.AddDays(30)) { Finish(); return; }
                Log.Warn("certificate expires soon, making a new one (tablets will need to pair again)");
            }
            catch (Exception ex) { Log.Error("certificate unreadable, making a new one", ex); }
        }

        using var rsa = RSA.Create(2048);
        var request = new CertificateRequest($"CN=Revive Deck ({Environment.MachineName})", rsa,
            HashAlgorithmName.SHA256, RSASignaturePadding.Pkcs1);
        request.CertificateExtensions.Add(new X509BasicConstraintsExtension(false, false, 0, false));
        request.CertificateExtensions.Add(new X509KeyUsageExtension(
            X509KeyUsageFlags.DigitalSignature | X509KeyUsageFlags.KeyEncipherment, false));
        request.CertificateExtensions.Add(new X509EnhancedKeyUsageExtension(
            new OidCollection { new Oid("1.3.6.1.5.5.7.3.1") }, false)); // server auth
        using var created = request.CreateSelfSigned(DateTimeOffset.Now.AddDays(-1), DateTimeOffset.Now.AddYears(20));
        var pfx = created.Export(X509ContentType.Pfx, password);
        File.WriteAllBytes(DeckPaths.Certificate, pfx);
        // Re-import with a persisted key: Windows' TLS stack (SChannel) cannot use an ephemeral one.
        _cert = X509CertificateLoader.LoadPkcs12(pfx, password,
            X509KeyStorageFlags.UserKeySet | X509KeyStorageFlags.PersistKeySet);
        Log.Info("created a new TLS certificate");
        Finish();
    }

    private void Finish() => Fingerprint = Convert.ToHexString(SHA256.HashData(_cert!.RawData));

    // Not a secret against the user (the file is in their profile); it only keeps the key out of casual copies.
    private static string PasswordFor(string user) =>
        Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes("revive-deck|" + user)))[..32];
}

/// <summary>Pairing with a 6-digit code shown on the PC. See docs/PROTOCOL.md.</summary>
public sealed class Pairing
{
    private readonly SettingsStore _config;
    private readonly CertStore _certs;
    private readonly object _gate = new();
    private string? _code;
    private DateTimeOffset _expires;
    private int _failures;

    public static readonly TimeSpan Lifetime = TimeSpan.FromMinutes(5);
    private const int MaxFailures = 10;

    /// <summary>The name of the device that paired last, for the settings page.</summary>
    public string? LastPaired { get; private set; }
    public DateTimeOffset? LastPairedAt { get; private set; }

    public Pairing(SettingsStore config, CertStore certs) { _config = config; _certs = certs; }

    public (string Code, DateTimeOffset Expires) Start()
    {
        lock (_gate)
        {
            _code = RandomNumberGenerator.GetInt32(0, 1_000_000).ToString("D6");
            _expires = DateTimeOffset.Now + Lifetime;
            _failures = 0;
            return (_code, _expires);
        }
    }

    public void Cancel() { lock (_gate) _code = null; }

    public (string Code, DateTimeOffset Expires)? Active
    {
        get
        {
            lock (_gate)
            {
                if (_code is null) return null;
                if (DateTimeOffset.Now > _expires) { _code = null; return null; }
                return (_code, _expires);
            }
        }
    }

    public sealed record ClaimResult(bool Ok, string? Error, object? Body);

    public ClaimResult Claim(string? nonce, string? device, string? proof)
    {
        if (string.IsNullOrEmpty(nonce) || nonce.Length is < 16 or > 128 || string.IsNullOrEmpty(proof))
            return new(false, "bad-request", null);
        string code;
        lock (_gate)
        {
            if (_code is null || DateTimeOffset.Now > _expires) return new(false, "no-code", null);
            var expected = Hmac(_code, $"c|{nonce}|{_certs.Fingerprint}");
            if (!FixedEqualsHex(expected, proof))
            {
                if (++_failures >= MaxFailures) _code = null;
                return new(false, "wrong-code", null);
            }
            code = _code;
            _code = null; // one tablet per code
        }

        var (token, deviceId) = Issue(device);
        var cfg = _config.Current;
        return new(true, null, new
        {
            token, deviceId, agentId = cfg.AgentId, name = cfg.DisplayName,
            proof = Hmac(code, $"s|{nonce}|{_certs.Fingerprint}"),
        });
    }

    /// <summary>A new paired device and its token.</summary>
    private (string Token, string DeviceId) Issue(string? device)
    {
        var token = Base64Url(RandomNumberGenerator.GetBytes(32));
        var name = CleanName(device);
        var deviceId = SettingsStore.NewId();
        _config.Update(c => c.Devices.Add(new PairedDevice
        {
            Id = deviceId, Name = name, TokenHash = SettingsStore.HashToken(token), PairedAt = DateTimeOffset.Now,
        }), notifyTablets: false);
        LastPaired = name;
        LastPairedAt = DateTimeOffset.Now;
        Log.Info($"paired: {name}");
        return (token, deviceId);
    }

    private static string CleanName(string? device) =>
        string.IsNullOrWhiteSpace(device) ? "Tablet" : device.Trim()[..Math.Min(device.Trim().Length, 60)];

    // ------------------------------------------------------------------ pairing by asking the PC (no code)

    /// <summary>A tablet that tapped this PC in its list and waits for "İzin Ver" here. Its id is a secret only the
    /// tablet knows (it came back over the TLS connection pinned to our certificate), so only it can collect the token.</summary>
    public sealed class Ask
    {
        public string Id { get; init; } = "";
        public string Device { get; init; } = "";
        public string Ip { get; init; } = "";
        public DateTimeOffset At { get; init; }
        /// <summary>0 waiting, 1 allowed, 2 refused.</summary>
        public int State { get; set; }
        public object? Body { get; set; }
    }

    private readonly List<Ask> _asks = [];
    public static readonly TimeSpan AskLifetime = TimeSpan.FromMinutes(2);
    /// <summary>A new ask came in (for the tray balloon).</summary>
    public event Action<Ask>? Asked;

    /// <summary>The first 8 characters of the certificate fingerprint as "AB12 CD34", shown on both screens.</summary>
    public string ShortFingerprint => _certs.Fingerprint[..4] + " " + _certs.Fingerprint[4..8];

    public string? NewAsk(string? device, string ip)
    {
        Ask ask;
        lock (_gate)
        {
            _asks.RemoveAll(a => DateTimeOffset.Now - a.At > AskLifetime || a.Ip == ip);
            if (_asks.Count(a => a.State == 0) >= 3) return null; // a flood from the network stays small
            ask = new Ask { Id = Base64Url(RandomNumberGenerator.GetBytes(18)), Device = CleanName(device), Ip = ip, At = DateTimeOffset.Now };
            _asks.Add(ask);
        }
        Log.Info($"pair ask: {ask.Device} ({ip})");
        Asked?.Invoke(ask);
        return ask.Id;
    }

    public List<Ask> Waiting()
    {
        lock (_gate) return _asks.Where(a => a.State == 0 && DateTimeOffset.Now - a.At <= AskLifetime).ToList();
    }

    public bool Answer(string id, bool allow)
    {
        Ask? ask;
        lock (_gate)
        {
            ask = _asks.FirstOrDefault(a => a.Id == id && a.State == 0 && DateTimeOffset.Now - a.At <= AskLifetime);
            if (ask is null) return false;
            ask.State = allow ? 1 : 2;
        }
        if (allow)
        {
            var (token, deviceId) = Issue(ask.Device);
            var cfg = _config.Current;
            ask.Body = new { state = "ok", token, deviceId, agentId = cfg.AgentId, name = cfg.DisplayName };
        }
        else Log.Info($"pair ask refused: {ask.Device}");
        return true;
    }

    /// <summary>What the asking tablet sees: wait, no, gone, or (once) the token.</summary>
    public object Poll(string id)
    {
        lock (_gate)
        {
            var ask = _asks.FirstOrDefault(a => a.Id == id);
            if (ask is null || (ask.State == 0 && DateTimeOffset.Now - ask.At > AskLifetime)) return new { state = "gone" };
            if (ask.State == 0) return new { state = "wait" };
            _asks.Remove(ask); // the answer is handed over once
            return ask.State == 2 ? new { state = "no" } : ask.Body!;
        }
    }

    private static string Hmac(string key, string message) =>
        Convert.ToHexString(HMACSHA256.HashData(Encoding.UTF8.GetBytes(key), Encoding.UTF8.GetBytes(message)));

    private static bool FixedEqualsHex(string a, string b) =>
        CryptographicOperations.FixedTimeEquals(Encoding.ASCII.GetBytes(a.ToUpperInvariant()), Encoding.ASCII.GetBytes(b.ToUpperInvariant()));

    private static string Base64Url(byte[] bytes) => Convert.ToBase64String(bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_');
}
