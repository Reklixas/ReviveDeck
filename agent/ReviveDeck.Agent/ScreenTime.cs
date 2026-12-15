using System.Runtime.InteropServices;

namespace ReviveDeck;

/// <summary>
/// How long the user has been at the PC without a real break, from the PC's own keyboard and mouse activity.
/// Five minutes without input counts as a break and starts the count over; "AFK" on the tablet does the same at
/// once and holds until the tablet is tapped again (or the PC is used again a couple of minutes later).
/// </summary>
public sealed class ScreenTime
{
    private static readonly TimeSpan Break = TimeSpan.FromMinutes(5), AfkGrace = TimeSpan.FromMinutes(2);

    private DateTimeOffset _since = DateTimeOffset.UtcNow, _afkAt;
    private bool _afk, _resting;
    private DateTime _day = DateTime.Today;
    private double _todaySeconds;
    private int _lastSent = -1;

    /// <summary>Called once a second. True when the tablets should hear about it.</summary>
    public bool Tick()
    {
        var now = DateTimeOffset.UtcNow;
        if (DateTime.Today != _day) { _day = DateTime.Today; _todaySeconds = 0; }
        var idle = IdleTime();
        if (_afk)
        {
            // back at the keyboard a while after stepping away: count again
            if (idle < TimeSpan.FromSeconds(3) && now - _afkAt > AfkGrace) { _afk = false; _since = now; return true; }
            return false;
        }
        if (idle < TimeSpan.FromMinutes(1)) _todaySeconds += 1;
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

    public void Set(bool afk)
    {
        _afk = afk;
        if (afk) _afkAt = DateTimeOffset.UtcNow;
        _since = DateTimeOffset.UtcNow;
        _lastSent = -1;
    }

    public object Message() => new
    {
        t = "screen",
        afk = _afk,
        since = _since.ToUnixTimeMilliseconds(),
        ago = (long)(DateTimeOffset.UtcNow - _since).TotalMilliseconds, // the tablet's own clock may be off
        today = (long)(_todaySeconds * 1000),
    };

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
