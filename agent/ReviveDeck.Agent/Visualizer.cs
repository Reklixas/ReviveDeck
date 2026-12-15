using NAudio.Dsp;
using NAudio.Wave;

namespace ReviveDeck;

// ====================================================================== music visualiser

/// <summary>
/// What the PC is playing, as 24 frequency bands (bass on the left), about 20 times a second, for the music card's
/// equaliser. The sound is read from the speakers' own output (Windows' loopback capture, nothing is recorded or
/// stored), and only while a tablet that shows a music card is connected and music is playing.
/// </summary>
public sealed class Visualizer : IDisposable
{
    public const int Bands = 24;
    private const int FftSize = 2048; // 2^11

    private readonly AgentCore _core;
    private readonly System.Threading.Timer _check;
    private WasapiLoopbackCapture? _capture;
    private readonly float[] _ring = new float[FftSize];
    private int _ringPos, _filled;
    private readonly Complex[] _fft = new Complex[FftSize];
    private readonly float[] _level = new float[Bands];
    private long _lastSend;
    private readonly object _gate = new();

    /// <summary>24 levels, 0–100, ready to send.</summary>
    public event Action<byte[]>? Frame;

    public Visualizer(AgentCore core)
    {
        _core = core;
        // once a second: start or stop listening as tablets, the layout and the music change
        _check = new System.Threading.Timer(_ => Check(), null, 2000, 1000);
    }

    private bool Wanted() =>
        _core.Media.State is { Has: true, Playing: true }
        && _core.Hub.ClientCount > 0
        && _core.Config.Current.AllPages().Any(p => p.Widgets.Any(w => w.Type == "media"));

    private void Check()
    {
        try
        {
            lock (_gate)
            {
                var want = Wanted();
                if (want && _capture is null) Start();
                else if (!want && _capture is not null) StopCapture();
            }
        }
        catch (Exception ex) { Log.Warn($"visualiser: {ex.Message}"); StopCapture(); }
    }

    private void Start()
    {
        var cap = new WasapiLoopbackCapture();
        cap.DataAvailable += OnData;
        cap.RecordingStopped += (_, e) =>
        {
            if (e.Exception is not null) Log.Warn($"visualiser stopped: {e.Exception.Message}");
            lock (_gate) if (ReferenceEquals(_capture, cap)) { _capture = null; cap.Dispose(); }
        };
        _capture = cap;
        _filled = 0;
        cap.StartRecording();
    }

    private void StopCapture()
    {
        var cap = _capture;
        _capture = null;
        if (cap is null) return;
        try { cap.StopRecording(); } catch { }
        // silence: the tablet's bars fall down
        Array.Clear(_level);
        Frame?.Invoke(new byte[Bands]);
    }

    private void OnData(object? sender, WaveInEventArgs e)
    {
        if (sender is not WasapiLoopbackCapture cap) return;
        var fmt = cap.WaveFormat;
        var channels = Math.Max(1, fmt.Channels);
        int bytesPer = fmt.BitsPerSample / 8;
        if (bytesPer == 0) return;
        int frames = e.BytesRecorded / (bytesPer * channels);
        bool isFloat = fmt.Encoding == WaveFormatEncoding.IeeeFloat || (fmt.Encoding == WaveFormatEncoding.Extensible && fmt.BitsPerSample == 32);
        for (int i = 0; i < frames; i++)
        {
            float sum = 0;
            for (int ch = 0; ch < channels; ch++)
            {
                int at = (i * channels + ch) * bytesPer;
                sum += isFloat ? BitConverter.ToSingle(e.Buffer, at)
                    : bytesPer == 2 ? BitConverter.ToInt16(e.Buffer, at) / 32768f
                    : bytesPer == 4 ? BitConverter.ToInt32(e.Buffer, at) / 2147483648f : 0;
            }
            _ring[_ringPos] = sum / channels;
            _ringPos = (_ringPos + 1) % FftSize;
            if (_filled < FftSize) _filled++;
        }
        var now = Environment.TickCount64;
        if (_filled < FftSize || now - _lastSend < 50) return;
        _lastSend = now;
        Analyse(fmt.SampleRate);
    }

    /// <summary>A windowed FFT of the last 2048 samples, folded into 24 bands on a log scale (40 Hz – 16 kHz).</summary>
    private void Analyse(int rate)
    {
        for (int i = 0; i < FftSize; i++)
        {
            var w = (float)(0.5 * (1 - Math.Cos(2 * Math.PI * i / (FftSize - 1)))); // Hann window
            _fft[i].X = _ring[(_ringPos + i) % FftSize] * w;
            _fft[i].Y = 0;
        }
        FastFourierTransform.FFT(true, 11, _fft);
        var bytes = new byte[Bands];
        double lo = 40, hi = Math.Min(16000, rate / 2.0);
        for (int b = 0; b < Bands; b++)
        {
            double f0 = lo * Math.Pow(hi / lo, (double)b / Bands), f1 = lo * Math.Pow(hi / lo, (double)(b + 1) / Bands);
            int i0 = Math.Max(1, (int)(f0 * FftSize / rate)), i1 = Math.Max(i0 + 1, (int)(f1 * FftSize / rate));
            double max = 0;
            for (int i = i0; i < i1 && i < FftSize / 2; i++)
            {
                var m = Math.Sqrt(_fft[i].X * _fft[i].X + _fft[i].Y * _fft[i].Y);
                if (m > max) max = m;
            }
            // decibels mapped to 0..1 (-60 dB .. 0 dB), the treble lifted a little, then smoothed: fast up, slow down
            var db = 20 * Math.Log10(max + 1e-9) + 3 * Math.Log2(1 + b);
            var v = (float)Math.Clamp((db + 62) / 52, 0, 1);
            _level[b] = v > _level[b] ? v : _level[b] * 0.78f + v * 0.22f;
            bytes[b] = (byte)Math.Round(_level[b] * 100);
        }
        Frame?.Invoke(bytes);
    }

    public void Dispose()
    {
        _check.Dispose();
        lock (_gate) StopCapture();
    }
}
