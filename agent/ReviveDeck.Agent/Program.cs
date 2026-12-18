namespace ReviveDeck;

internal static class Program
{
    /// <summary>From the VERSION file (built into the exe), e.g. "0.6.0".</summary>
    public static readonly string Version = typeof(Program).Assembly.GetName().Version is { } v ? $"{v.Major}.{v.Minor}.{v.Build}" : "0.0.0";
    public const int LocalPort = 47800;   // settings page, 127.0.0.1 only
    public const int DeckPort = 47801;    // HTTPS + WebSocket for tablets
    public const int DiscoveryPort = 47802; // UDP

    [STAThread]
    private static void Main(string[] args)
    {
        using var single = new Mutex(true, @"Local\ReviveDeck.Agent", out var first);
        if (!first)
        {
            // Already running: just open the settings page of the running copy.
            Shell.OpenUrl($"http://localhost:{LocalPort}/");
            return;
        }

        Application.SetHighDpiMode(HighDpiMode.PerMonitorV2);
        Application.EnableVisualStyles();
        Application.SetCompatibleTextRenderingDefault(false);

        Log.Info($"Revive Deck {Version} starting");
        AppDomain.CurrentDomain.UnhandledException += (_, e) => Log.Error("unhandled", e.ExceptionObject as Exception);
        TaskScheduler.UnobservedTaskException += (_, e) => { Log.Error("unobserved task", e.Exception); e.SetObserved(); };

        var core = new AgentCore();
        string? startError = null;
        try { core.Start(); }
        catch (Exception ex)
        {
            Log.Error("start failed", ex);
            startError = ex.Message;
        }

        using var tray = new TrayApp(core, startError, openSettings: !args.Contains("--background") && !args.Contains("--updated"), updated: args.Contains("--updated"));
        Application.Run(tray);

        try { core.StopAsync().Wait(TimeSpan.FromSeconds(5)); } catch (Exception ex) { Log.Error("stop", ex); }
        Log.Info("stopped");
    }
}

/// <summary>Owns every service of the agent.</summary>
public sealed class AgentCore
{
    public SettingsStore Config { get; } = new();
    public CertStore Certs { get; } = new();
    public Pairing Pairing { get; }
    public DeckHub Hub { get; }
    public HardwareWatch Sys { get; }
    public MediaWatch Media { get; }
    public VolumeControl Volume { get; }
    public ShortcutRunner Shortcuts { get; }
    public Discovery Discovery { get; }
    public ClaudeQuota Claude { get; } = new();
    public WeatherService Weather { get; }
    public FootballService Football { get; }
    public AiUsage Ai { get; } = new();
    public F1Service F1 { get; }
    public Visualizer? Viz { get; private set; }
    public LookService Look { get; }
    public ObsClient Obs { get; }
    public SteamShelf Steam { get; } = new();
    public StoreGames StoreGames { get; } = new();
    public DiscordClient Discord { get; }
    public AudioMixer Mixer { get; } = new();
    public TaskWatch Procs { get; } = new();
    public Updater Updates { get; } = new();
    public ScreenTime ScreenTime { get; } = new();
    public Presence Presence { get; private set; } = null!;
    public NetQuality Net { get; private set; } = null!;
    public MarketService Market { get; private set; } = null!;
    public UsageService Usage { get; private set; } = null!;
    public WorkMode Work { get; private set; } = null!;
    public NotifyService Notify { get; private set; } = null!;
    public MailService Mail { get; private set; } = null!;
    public AgentBridge Agent { get; private set; } = null!;
    public VaultService Vault { get; private set; } = null!;
    public LyricsService Lyrics { get; private set; } = null!;
    /// <summary>Closes the app (set by the tray, which owns the message loop); the updater uses it to hand over.</summary>
    public Action ExitApp { get; set; } = () => Application.Exit();
    public OnAirState OnAirNow { get; private set; } = new(false, false, [], []);
    private CancellationTokenSource? _live;
    private WebServer? _web;

    public AgentCore()
    {
        Pairing = new Pairing(Config, Certs);
        Volume = new VolumeControl();
        Media = new MediaWatch(Volume);
        Shortcuts = new ShortcutRunner(Config);
        Hub = new DeckHub(this);
        Sys = new HardwareWatch();
        Discovery = new Discovery(Config, Certs);
        Weather = new WeatherService(Config);
        Football = new FootballService(Config);
        F1 = new F1Service(Config);
        Look = new LookService(Config);
        Obs = new ObsClient(Config);
        Discord = new DiscordClient(Config);
    }

    public void Start()
    {
        Certs.Load();
        Sys.Updated += snapshot => Hub.BroadcastSys(snapshot);
        Lyrics = new LyricsService(Config);
        Lyrics.Changed += () => Hub.BroadcastInfo("lyrics");
        Media.Changed += () => { Hub.BroadcastMedia(); Lyrics.OnSong(Media.State); };
        Volume.Changed += () => Hub.BroadcastMedia();
        Config.Changed += () => Hub.BroadcastLayout();
        Claude.Changed += () => Hub.BroadcastInfo("quota");
        Weather.Changed += () => { Hub.BroadcastInfo("weather"); Hub.BroadcastLook(); }; // sunrise/sunset for the auto theme
        Football.Changed += () => Hub.BroadcastInfo("football");
        Ai.Changed += () => Hub.BroadcastInfo("ai");
        F1.Changed += () => Hub.BroadcastInfo("f1");
        Football.LogoReady += id => Hub.BroadcastLogo(id);
        Updates.ApkReady += () => Hub.BroadcastApk();
        Obs.Changed += () => Hub.BroadcastInfo("obs");
        Steam.Changed += () => Hub.BroadcastGames();
        StoreGames.Changed += () => Hub.BroadcastGames();
        Discord.Changed += () => Hub.BroadcastInfo("discord");
        Mixer.AppsChanged += () => Hub.BroadcastInfo("mixer");
        Mixer.IconsChanged += () => Hub.BroadcastInfo("mixicons");
        _ = Task.Run(Airplane.RefreshAsync);
        Mixer.MicChanged += () => Hub.BroadcastInfo("mic");
        Presence = new Presence(Config, Obs);
        Presence.Changed += () => Hub.BroadcastInfo("presence");
        Presence.Welcome += () => Hub.BroadcastInfo("welcome");
        Net = new NetQuality(this);
        Market = new MarketService(this);
        Usage = new UsageService(this);
        Work = new WorkMode(this);
        Vault = new VaultService(this);
#if DEBUG
        VaultService.SelfTest();
#endif
        Agent = new AgentBridge(this);
        Agent.Changed += () => Hub.BroadcastInfo("agents");
        Agent.Finished += project => Hub.Broadcast(new { t = "agentdone", project });
#if DEBUG
        AgentBridge.SelfTest();
#endif
        Mail = new MailService(this);
        Mail.Changed += () => Hub.BroadcastInfo("mail");
#if DEBUG
        MailService.SelfTest();
#endif
        Notify = new NotifyService(this);
#if DEBUG
        ScreenTime.SelfTest();
        NotifyService.SelfTest();
#endif
        Notify.Changed += () => Hub.BroadcastInfo("notifylist");
        Notify.IconsChanged += () => Hub.BroadcastInfo("notifyicons");
        Notify.Arrived += item => Hub.Broadcast(new { t = "notify", id = item.Id, app = item.App, title = item.Title, text = item.Text, at = item.At });
        Work.Changed += () => Hub.BroadcastInfo("workmode");
        Usage.Changed += () => Hub.BroadcastInfo("usage");
        Usage.IconsChanged += () => Hub.BroadcastInfo("usageicons");
        Usage.Summary += lines => Hub.Broadcast(new { t = "welcome", title = "Haftalık Özet", hold = true, lines });
        Market.Changed += () => Hub.BroadcastInfo("market");
        Net.Changed += () => Hub.BroadcastInfo("netq");
        Sys.Start();
        _ = Media.StartAsync();
        Discovery.Start();
        if (Config.Current.ClaudeUsage) Claude.Start();
        Weather.Start();
        Updates.Start();
        Football.Start();
        Ai.Start();
        F1.Start();
        Viz = new Visualizer(this);
        Viz.Frame += bands => Hub.BroadcastViz(bands);
        Obs.Start();
        // v0.6.0's YouTube card downloaded yt-dlp and Deno here; the card is gone, so is the folder (~60 MB)
        _ = Task.Run(() => { try { var t = Path.Combine(DeckPaths.Data, "tools"); if (Directory.Exists(t)) Directory.Delete(t, true); } catch { } });
        Steam.Start();
        StoreGames.Start();
        Discord.Start();
        _live = new CancellationTokenSource();
        _ = Task.Run(() => LiveLoopAsync(_live.Token));
        _ = Task.Run(() => Net.RunAsync(_live.Token));
        _ = Task.Run(() => Market.RunAsync(_live.Token));
        _ = Task.Run(() => Notify.RunAsync(_live.Token));
        _ = Task.Run(() => Mail.RunAsync(_live.Token));
        _web = new WebServer(this);
        _web.Start();
    }

    public async Task StopAsync()
    {
        Discovery.Stop();
        Updates.Stop();
        Sys.Stop();
        Claude.Stop();
        Weather.Stop();
        Football.Stop();
        Ai.Stop();
        F1.Stop();
        Viz?.Dispose();
        Obs.Stop();
        Steam.Stop();
        StoreGames.Stop();
        Discord.Stop();
        Presence?.Dispose();
        Market?.Flush();
        Usage?.Save();
        _live?.Cancel();
        if (_web is not null) await _web.StopAsync();
    }

    /// <summary>
    /// Things Windows does not announce (app volumes, microphones, processes, camera/mic in use) are read here,
    /// only while a tablet is connected: an idle agent costs nothing.
    /// </summary>
    /// <summary>Ids of the program shortcuts that are open (green dot on their tiles).</summary>
    public List<string> RunningNow { get; private set; } = [];

    private async Task LiveLoopAsync(CancellationToken ct)
    {
        var tick = 0;
        while (!ct.IsCancellationRequested)
        {
            try { await Task.Delay(1000, ct); } catch (OperationCanceledException) { return; }
            if (!Hub.HasClients) continue;
            tick++;
            try
            {
                if (tick % 2 == 0) Mixer.Refresh();
                if (tick % 3 == 0) { Procs.Sample(); Hub.BroadcastInfo("procs"); }
                if (ScreenTime.Tick()) Hub.BroadcastInfo("screen");
                Presence.Tick();
                if (Config.Current.Usage.Enabled || Config.Current.WorkMode.Enabled) Foreground.Poll();
                Work.Tick();
                Usage.Tick();
                if (tick % 3 == 1)
                {
                    var ids = RunningApps.Ids(Config.Current.Shortcuts);
                    if (!ids.SequenceEqual(RunningNow)) { RunningNow = ids; Hub.BroadcastInfo("running"); }
                }
                var air = LiveStatus.Read();
                if (air.Mic != OnAirNow.Mic || air.Cam != OnAirNow.Cam || !air.MicApps.SequenceEqual(OnAirNow.MicApps) || !air.CamApps.SequenceEqual(OnAirNow.CamApps))
                {
                    OnAirNow = air;
                    Hub.BroadcastInfo("onair");
                }
            }
            catch (Exception ex) { Log.Warn($"live loop: {ex.Message}"); }
        }
    }
}
