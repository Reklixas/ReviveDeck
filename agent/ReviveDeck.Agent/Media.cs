using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.Security.Cryptography;
using NAudio.CoreAudioApi;
using Windows.Media.Control;
using MediaSession = Windows.Media.Control.GlobalSystemMediaTransportControlsSession;
using MediaManager = Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager;

namespace ReviveDeck;

/// <summary>Master volume of the default output device (Windows Core Audio), with change events.</summary>
public sealed class VolumeControl : IDisposable
{
    private readonly object _gate = new();
    private MMDeviceEnumerator? _enumerator;
    private MMDevice? _device;
    private string? _deviceId;

    public event Action? Changed;

    public (int Volume, bool Muted) Read()
    {
        lock (_gate)
        {
            try
            {
                var d = Device();
                if (d is null) return (0, false);
                return ((int)Math.Round(d.AudioEndpointVolume.MasterVolumeLevelScalar * 100), d.AudioEndpointVolume.Mute);
            }
            catch (Exception ex) { Log.Warn($"volume read: {ex.Message}"); Reset(); return (0, false); }
        }
    }

    public void Set(int? volume, bool? mute)
    {
        lock (_gate)
        {
            var d = Device();
            if (d is null) return;
            if (volume is { } v) d.AudioEndpointVolume.MasterVolumeLevelScalar = Math.Clamp(v, 0, 100) / 100f;
            if (mute is { } m) d.AudioEndpointVolume.Mute = m;
        }
    }

    /// <summary>The default device can change (headset plugged in); look it up again when it did.</summary>
    private MMDevice? Device()
    {
        _enumerator ??= new MMDeviceEnumerator();
        MMDevice current;
        try { current = _enumerator.GetDefaultAudioEndpoint(DataFlow.Render, Role.Multimedia); }
        catch { return null; } // no output device at all
        if (_device is not null && current.ID == _deviceId) { current.Dispose(); return _device; }
        if (_device is not null)
        {
            _device.AudioEndpointVolume.OnVolumeNotification -= OnNotify;
            _device.Dispose();
        }
        _device = current;
        _deviceId = current.ID;
        _device.AudioEndpointVolume.OnVolumeNotification += OnNotify;
        return _device;
    }

    private void OnNotify(AudioVolumeNotificationData data) => Changed?.Invoke();

    private void Reset()
    {
        try { _device?.Dispose(); } catch { }
        _device = null; _deviceId = null;
    }

    public void Dispose() { lock (_gate) Reset(); _enumerator?.Dispose(); }
}

/// <summary>The song shown. Pos/Dur in seconds (0 = unknown), PosAt: when Pos was measured (Unix ms); Shuffle: null = not offered.</summary>
public sealed record MediaState(bool Has, string Title, string Artist, string App, bool Playing, string? ArtId,
    string Album = "", double Pos = 0, double Dur = 0, long PosAt = 0, bool? Shuffle = null);

/// <summary>
/// The current Windows media session: Spotify, YouTube Music in a browser, the Media Player app...
/// Windows tells us about changes, so there is no polling and no delay.
/// </summary>
public sealed class MediaWatch
{
    private readonly VolumeControl _volume;
    private MediaManager? _manager;
    private MediaSession? _session;
    private int _refreshQueued;

    public MediaState State { get; private set; } = new(false, "", "", "", false, null);
    public (string Id, string Data)? Art { get; private set; }

    public event Action? Changed;

    public MediaWatch(VolumeControl volume) => _volume = volume;

    public async Task StartAsync()
    {
        try
        {
            _manager = await MediaManager.RequestAsync();
            _manager.SessionsChanged += (_, _) => { WatchAll(); QueueRefresh(); };
            _manager.CurrentSessionChanged += (_, _) => QueueRefresh();
            WatchAll();
            QueueRefresh();
        }
        catch (Exception ex) { Log.Error("media sessions unavailable", ex); }
    }

    // Every player is watched, because the one shown is picked by us (music only), not by Windows.
    private readonly List<MediaSession> _watched = [];

    private void WatchAll()
    {
        if (_manager is null) return;
        lock (_watched)
        {
            foreach (var old in _watched)
            {
                old.MediaPropertiesChanged -= OnPropertiesChanged;
                old.PlaybackInfoChanged -= OnSessionChanged;
                old.TimelinePropertiesChanged -= OnSessionChanged;
            }
            _watched.Clear();
            foreach (var session in _manager.GetSessions())
            {
                session.MediaPropertiesChanged += OnPropertiesChanged;
                session.PlaybackInfoChanged += OnSessionChanged;
                session.TimelinePropertiesChanged += OnSessionChanged;
                _watched.Add(session);
            }
        }
    }

    private void OnSessionChanged(MediaSession sender, object args) => QueueRefresh();

    // the song's details changed (a new song, or its real cover after the browser's icon): read the cover again
    private int _artDirty;
    private void OnPropertiesChanged(MediaSession sender, object args) { Interlocked.Exchange(ref _artDirty, 1); QueueRefresh(); }

    /// <summary>Players fire several events per change; gather them for 60 ms and read once.</summary>
    private void QueueRefresh()
    {
        if (Interlocked.Exchange(ref _refreshQueued, 1) == 1) return;
        _ = Task.Run(async () =>
        {
            await Task.Delay(60);
            Interlocked.Exchange(ref _refreshQueued, 0);
            await RefreshAsync();
        });
    }

    // Programs that only play music (or audio); anything they play is shown.
    private static readonly string[] MusicApps =
    [
        "spotify", "applemusic", "itunes", "deezer", "tidal", "amazonmusic", "amazon music", "zunemusic", "musicbee",
        "foobar", "aimp", "winamp", "youtubemusic", "youtube music", "ytmdesktop", "th-ch.youtube-music", "soundcloud",
        "pandora", "qobuz", "napster", "audacious", "clementine", "strawberry", "dopamine", "plexamp", "tunein", "mediamonkey",
        // YouTube Music and Spotify installed as apps from Chrome or Edge. Windows shortens the app's id
        // ("Chrome._crx_cinhimbnkkghhklpknlkffjgod"), so only the start of the id is compared
        "_crx_cinhimbnkk", "cinhimbnkkaeohfgghhklpknlkffjgod",
        "_crx_pjibgclle", "pjibgclleladliembfgfagdaldikeohf",
    ];

    private static readonly string[] Browsers = ["chrome", "msedge", "firefox", "opera", "brave", "vivaldi", "yandex", "thebrowsercompany"];

    // the answer for a browser tab's current song, so its cover is looked at once, not on every event
    private readonly Dictionary<string, bool> _decided = [];

    /// <summary>
    /// Music only. A music program always counts. A browser tab counts when its picture is square (an album cover:
    /// YouTube Music, Spotify, Deezer, SoundCloud…) or it names an album; video sites send a wide picture (YouTube)
    /// or none (Instagram, X), so they stay off the card.
    /// </summary>
    private async Task<bool> IsMusicAsync(MediaSession session, GlobalSystemMediaTransportControlsSessionMediaProperties? props)
    {
        var app = (session.SourceAppUserModelId ?? "").ToLowerInvariant();
        if (MusicApps.Any(app.Contains)) return true;
        if (props is null || string.IsNullOrWhiteSpace(props.Title)) return false;
        if (!Browsers.Any(app.Contains)) return true; // any other player (VLC, a game launcher…) as before
        if (!string.IsNullOrWhiteSpace(props.AlbumTitle)) return true;

        // the tab already shown as music stays music while it lives: between songs a browser briefly reports a
        // new title without its cover, and the card must not drop to "nothing playing" for that moment
        if (_sticky is not null && ReferenceEquals(session, _sticky) && _stickyUntil > DateTime.UtcNow) return true;
        // same browser, cover not there yet, a moment after music played: a song change
        if (props.Thumbnail is null && app == _stickyApp && DateTime.UtcNow - _lastMusic < TimeSpan.FromSeconds(20)) return true;

        var key = app + "|" + props.Title + "|" + props.Artist;
        lock (_decided) if (_decided.TryGetValue(key, out var known)) return known;
        if (props.Thumbnail is null) return false; // no cover yet: decide when it comes, don't remember "no"
        var music = false;
        if (props.Thumbnail is not null)
        {
            try
            {
                using var stream = await props.Thumbnail.OpenReadAsync();
                using var img = Image.FromStream(stream.AsStreamForRead());
                var ratio = (double)img.Width / Math.Max(1, img.Height);
                music = ratio is > 0.85 and < 1.18 && img.Width >= 60;
            }
            catch { }
        }
        lock (_decided)
        {
            if (_decided.Count > 200) _decided.Clear();
            _decided[key] = music;
        }
        Log.Info($"media: {(music ? "music" : "not music")} — {session.SourceAppUserModelId}: {props.Title}");
        return music;
    }

    private string? _artKey;
    private DateTime _artAt;
    private MediaSession? _sticky;
    private string? _stickyApp;
    private DateTime _stickyUntil, _lastMusic;

    private async Task<(MediaSession Session, GlobalSystemMediaTransportControlsSessionMediaProperties? Props)?> PickAsync()
    {
        if (_manager is null) return null;
        (MediaSession, GlobalSystemMediaTransportControlsSessionMediaProperties?)? paused = null;
        var current = _manager.GetCurrentSession();
        // the Windows "current" session first, then the rest; a playing one wins over a paused one
        var sessions = _manager.GetSessions().OrderByDescending(x => ReferenceEquals(x, current)
            || x.SourceAppUserModelId == current?.SourceAppUserModelId).ToList();
        foreach (var session in sessions)
        {
            GlobalSystemMediaTransportControlsSessionMediaProperties? props = null;
            try { props = await session.TryGetMediaPropertiesAsync(); } catch { }
            if (!await IsMusicAsync(session, props)) continue;
            if (session.GetPlaybackInfo()?.PlaybackStatus == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Playing)
                return (session, props);
            paused ??= (session, props);
        }
        return paused;
    }

    private async Task RefreshAsync()
    {
        try
        {
            var pick = await PickAsync();
            _session = pick?.Session;
            if (pick is { } chosen)
            {
                // keep a browser tab that plays music trusted for a while after each refresh
                _sticky = chosen.Session;
                _stickyApp = (chosen.Session.SourceAppUserModelId ?? "").ToLowerInvariant();
                _stickyUntil = DateTime.UtcNow.AddMinutes(10);
                _lastMusic = DateTime.UtcNow;
            }
            if (pick is null)
            {
                // a gap of a moment (song change, tab reload) keeps the last song on screen; look again shortly
                if (State.Has && DateTime.UtcNow - _lastMusic < TimeSpan.FromSeconds(4))
                {
                    _ = Task.Delay(4200).ContinueWith(_ => QueueRefresh());
                    return;
                }
                State = new MediaState(false, "", "", "", false, null);
                Changed?.Invoke();
                return;
            }

            var (session, props) = pick.Value;
            var info = session.GetPlaybackInfo();
            var playing = info?.PlaybackStatus == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Playing;
            // the cover is read once per song (timeline events come every second or so)
            var songKey = session.SourceAppUserModelId + "|" + props?.Title + "|" + props?.Artist;
            string? artId = Art?.Id;
            if (props?.Thumbnail is null) artId = null;
            else if (songKey != _artKey || State.ArtId is null || Interlocked.Exchange(ref _artDirty, 0) == 1
                     || DateTime.UtcNow - _artAt < TimeSpan.FromSeconds(12))
            {
                var art = await ReadArtAsync(props.Thumbnail);
                if (art is not null)
                {
                    if (songKey != _artKey) _artAt = DateTime.UtcNow; // the first seconds of a song: the cover may still change
                    Art = art; artId = art.Value.Id; _artKey = songKey;
                }
            }
            else artId = State.ArtId;

            // where in the song: Windows tells the position at a moment; the tablet counts on from it
            double pos = 0, dur = 0;
            long posAt = DateTimeOffset.Now.ToUnixTimeMilliseconds();
            try
            {
                var tl = session.GetTimelineProperties();
                dur = Math.Max(0, (tl.EndTime - tl.StartTime).TotalSeconds);
                pos = Math.Clamp((tl.Position - tl.StartTime).TotalSeconds, 0, dur > 0 ? dur : double.MaxValue);
                if (tl.LastUpdatedTime.Year > 2000) posAt = tl.LastUpdatedTime.ToUnixTimeMilliseconds();
            }
            catch { }
            bool? shuffle = info?.Controls?.IsShuffleEnabled == true ? info.IsShuffleActive ?? false : null;

            State = new MediaState(true, props?.Title ?? "", props?.Artist ?? "", AppName(session.SourceAppUserModelId), playing, artId,
                props?.AlbumTitle ?? "", pos, dur, posAt, shuffle);
            Changed?.Invoke();
        }
        catch (Exception ex) { Log.Warn($"media refresh: {ex.Message}"); }
    }

    public async Task<bool> CommandAsync(string action)
    {
        var s = _session;
        if (s is null) return false;
        var ok = action switch
        {
            "toggle" => await s.TryTogglePlayPauseAsync(),
            "next" => await s.TrySkipNextAsync(),
            "prev" => await s.TrySkipPreviousAsync(),
            "shuffle" => await s.TryChangeShuffleActiveAsync(!(s.GetPlaybackInfo()?.IsShuffleActive ?? false)),
            _ => false,
        };
        QueueRefresh();
        return ok;
    }

    /// <summary>Album art scaled to 256 px JPEG; the id is a hash, so the same cover is never sent twice.</summary>
    private static async Task<(string Id, string Data)?> ReadArtAsync(Windows.Storage.Streams.IRandomAccessStreamReference reference)
    {
        try
        {
            using var stream = await reference.OpenReadAsync();
            using var input = stream.AsStreamForRead();
            using var ms = new MemoryStream();
            await input.CopyToAsync(ms);
            var raw = ms.ToArray();
            if (raw.Length == 0) return null;
            var id = Convert.ToHexString(SHA1.HashData(raw))[..16];

            using var src = Image.FromStream(new MemoryStream(raw));
            const int Size = 256;
            var scale = Math.Min(1.0, (double)Size / Math.Max(src.Width, src.Height));
            int w = Math.Max(1, (int)(src.Width * scale)), h = Math.Max(1, (int)(src.Height * scale));
            using var dst = new Bitmap(w, h);
            using (var g = Graphics.FromImage(dst))
            {
                g.InterpolationMode = InterpolationMode.HighQualityBicubic;
                g.DrawImage(src, 0, 0, w, h);
            }
            using var outMs = new MemoryStream();
            var jpeg = ImageCodecInfo.GetImageEncoders().First(e => e.FormatID == ImageFormat.Jpeg.Guid);
            using var prms = new EncoderParameters(1);
            prms.Param[0] = new EncoderParameter(System.Drawing.Imaging.Encoder.Quality, 82L);
            dst.Save(outMs, jpeg, prms);
            return (id, Convert.ToBase64String(outMs.ToArray()));
        }
        catch (Exception ex) { Log.Warn($"album art: {ex.Message}"); return null; }
    }

    private static string AppName(string? aumid)
    {
        if (string.IsNullOrEmpty(aumid)) return "";
        var a = aumid.ToLowerInvariant();
        if (a.Contains("spotify") || a.Contains("pjibgclle")) return "Spotify";
        if (a.Contains("cinhimbnkk")) return "YouTube Music";
        if (a.Contains("chrome")) return "Chrome";
        if (a.Contains("msedge") || a.Contains("edge")) return "Edge";
        if (a.Contains("firefox")) return "Firefox";
        if (a.Contains("opera")) return "Opera";
        if (a.Contains("zunemusic") || a.Contains("media")) return "Media Player";
        if (a.Contains("vlc")) return "VLC";
        if (a.Contains("youtube")) return "YouTube Music";
        var name = Path.GetFileNameWithoutExtension(aumid.Split('!')[0]);
        return name.Length > 24 ? name[..24] : name;
    }
}
