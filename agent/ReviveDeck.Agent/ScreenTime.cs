using System.Runtime.InteropServices;

namespace ReviveDeck;

/// <summary>
/// How long the user has been at the PC without a real break, from the PC's own keyboard and mouse activity.
/// Five minutes without input count as a break and start the count over. "Mola Veriyorum" on the tablet starts a break:
/// the count is at zero until "Geri Döndüm" is pressed, then starts fresh.
/// </summary>
public sealed class ScreenTime
{
    private static readonly TimeSpan Break = TimeSpan.FromMinutes(5);

    private DateTimeOffset _since = DateTimeOffset.UtcNow;
    /// <summary>"Mola Veriyorum" pressed and not ended yet.</summary>
    private bool _break;
    private bool _resting;
    private DateTime _day = DateTime.Today;
    private double _todaySeconds;
    private int _lastSent = -1;
    private readonly Func<TimeSpan> _idle;

    public ScreenTime() : this(IdleTime) { }
    internal ScreenTime(Func<TimeSpan> idle) { _idle = idle; }

    /// <summary>Called once a second. True when the tablets should hear about it.</summary>
    public bool Tick() => Tick(DateTimeOffset.UtcNow);

    internal bool Tick(DateTimeOffset now)
    {
        if (DateTime.Today != _day) { _day = DateTime.Today; _todaySeconds = 0; }
        var idle = _idle();
        if (idle < TimeSpan.FromMinutes(1)) _todaySeconds += 1;
        if (_break) { _since = now; return false; } // waits for "Geri Döndüm"
        if (idle >= Break)
        {
            // a real break: the count stays at zero until the PC is used again
            _since = now;
            if (!_resting) { _resting = true; _lastSent = 0; return true; }
            return false;
        }
        _resting = false;
        // a nudge every minute so the tablet's face keeps up
        var minute = (int)(now - _since).TotalMinutes;
        if (minute != _lastSent) { _lastSent = minute; return true; }
        return false;
    }

    /// <summary>"break" (Mola Veriyorum) or "back" (Geri Döndüm); older tablets send "afk" for a break.</summary>
    public void Set(string action) => Set(action, DateTimeOffset.UtcNow);

    internal void Set(string action, DateTimeOffset now)
    {
        _break = action is "break" or "afk";
        _since = now; // a break starts at zero, and so does the count after it
        _lastSent = -1;
    }

    public object Message() => new
    {
        t = "screen",
        brk = _break,
        rested = _break, // older tablets: "Moladasın"
        afk = _break, // older tablets
        since = _since.ToUnixTimeMilliseconds(),
        ago = (long)(DateTimeOffset.UtcNow - _since).TotalMilliseconds, // the tablet's own clock may be off
        today = (long)(_todaySeconds * 1000),
    };

    public static void SelfTest()
    {
        var idle = TimeSpan.Zero;
        var st = new ScreenTime(() => idle);
        var t = DateTimeOffset.UtcNow;
        st._since = t;
        st.Tick(t); st.Tick(t.AddMinutes(40));
        st.Set("break", t.AddMinutes(40));
        st.Tick(t.AddMinutes(41)); // on a break, even with input: still at zero, still on the break
        System.Diagnostics.Debug.Assert(st._break && st._since == t.AddMinutes(41));
        st.Set("back", t.AddMinutes(45));
        st.Tick(t.AddMinutes(50));
        System.Diagnostics.Debug.Assert(!st._break && st._since == t.AddMinutes(45));
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct LASTINPUTINFO { public uint cbSize; public uint dwTime; }

    [DllImport("user32.dll")] private static extern bool GetLastInputInfo(ref LASTINPUTINFO info);

    private static TimeSpan IdleTime()
    {
        var info = new LASTINPUTINFO { cbSize = (uint)Marshal.SizeOf<LASTINPUTINFO>() };
        if (!GetLastInputInfo(ref info)) return TimeSpan.Zero;
        var ms = unchecked((uint)Environment.TickCount - info.dwTime);
        return TimeSpan.FromMilliseconds(ms);
    }
}
