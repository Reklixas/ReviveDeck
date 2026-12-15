using System.Net;
using System.Net.Sockets;
using System.Text;

namespace ReviveDeck;

/// <summary>Answers tablets that broadcast "RDECK?" on UDP 47802, so nobody has to type an IP address.</summary>
public sealed class Discovery
{
    private readonly SettingsStore _config;
    private readonly CertStore _certs;
    private UdpClient? _udp;
    private CancellationTokenSource? _cts;

    public Discovery(SettingsStore config, CertStore certs) { _config = config; _certs = certs; }

    public void Start()
    {
        try
        {
            _udp = new UdpClient(AddressFamily.InterNetwork);
            _udp.Client.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.ReuseAddress, true);
            _udp.Client.Bind(new IPEndPoint(IPAddress.Any, Program.DiscoveryPort));
            _udp.EnableBroadcast = true;
            _cts = new CancellationTokenSource();
            _ = Task.Run(() => LoopAsync(_udp, _cts.Token));
        }
        catch (Exception ex)
        {
            Log.Error("discovery port unavailable (tablets can still connect by IP)", ex);
        }
    }

    public void Stop()
    {
        _cts?.Cancel();
        _udp?.Dispose();
    }

    private async Task LoopAsync(UdpClient udp, CancellationToken ct)
    {
        while (!ct.IsCancellationRequested)
        {
            try
            {
                var result = await udp.ReceiveAsync(ct);
                if (Encoding.ASCII.GetString(result.Buffer).Trim() != "RDECK?") continue;
                var cfg = _config.Current;
                var reply = Json.Bytes(new { rd = 1, id = cfg.AgentId, name = cfg.DisplayName, port = Program.DeckPort, fp = _certs.Fingerprint[..16] });
                await udp.SendAsync(reply, result.RemoteEndPoint, ct);
            }
            catch (OperationCanceledException) { return; }
            catch (ObjectDisposedException) { return; }
            catch (SocketException ex) when (ex.SocketErrorCode == SocketError.ConnectionReset) { /* ICMP from an old send; ignore */ }
            catch (Exception ex) { Log.Error("discovery", ex); await Task.Delay(500, ct).ContinueWith(_ => { }); }
        }
    }
}
