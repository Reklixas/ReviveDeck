using System.Diagnostics;
using System.Drawing.Drawing2D;
using Microsoft.Win32;

namespace ReviveDeck;

/// <summary>The tray icon: the agent's only window on the PC. Settings live in the browser page.</summary>
internal sealed class TrayApp : ApplicationContext
{
    private bool _askShown;
    private readonly NotifyIcon _icon;
    private readonly Icon _image;
    private readonly ToolStripMenuItem _autostart;
    private readonly ToolStripMenuItem _update;
    private readonly SynchronizationContext _ui;

    public TrayApp(AgentCore core, string? startError, bool openSettings, bool updated = false)
    {
        _image = DrawIcon();
        _ui = SynchronizationContext.Current ?? new WindowsFormsSynchronizationContext();
        WinHello.Ui = _ui;
        var menu = new ContextMenuStrip();
        menu.Items.Add("Ayarları aç", null, (_, _) => OpenSettings());
        menu.Items.Add("Tablet eşleştir", null, (_, _) => OpenSettings("#pair"));
        _update = new ToolStripMenuItem("Güncellemeleri denetle", null, (_, _) =>
        {
            if (core.Updates.State.Available) OpenSettings("#update");
            else _ = Task.Run(async () =>
            {
                await core.Updates.CheckAsync(CancellationToken.None);
                var s = core.Updates.State;
                _ui.Post(_ => _icon?.ShowBalloonTip(5000, "Revive Deck",
                    !Updater.Configured ? "Güncelleme denetimi bu sürümde kapalı." :
                    s.Available ? $"Yeni sürüm hazır: v{s.Latest}" :
                    s.Error ?? $"Güncelsin (v{Program.Version}).", ToolTipIcon.Info), null);
            });
        });
        menu.Items.Add(_update);
        menu.Items.Add(new ToolStripSeparator());
        _autostart = new ToolStripMenuItem("Windows ile başlat") { Checked = Autostart.Enabled, CheckOnClick = true };
        _autostart.CheckedChanged += (_, _) => Autostart.Set(_autostart.Checked);
        menu.Items.Add(_autostart);
        menu.Items.Add("Güvenlik duvarı izni ver", null, (_, _) => Firewall.AddRule());
        menu.Items.Add("Kayıt dosyasını aç", null, (_, _) => OpenLog());
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add("Çıkış", null, (_, _) => ExitThread());
        menu.Opening += (_, _) =>
        {
            _autostart.Checked = Autostart.Enabled;
            _update.Text = core.Updates.State.Available ? $"Güncelle (v{core.Updates.State.Latest})" : "Güncellemeleri denetle";
        };

        _icon = new NotifyIcon
        {
            Icon = _image,
            Text = "Revive Deck",
            ContextMenuStrip = menu,
            Visible = true,
        };
        _icon.MouseClick += (_, e) => { if (e.Button == MouseButtons.Left) OpenSettings(); };
        _icon.BalloonTipClicked += (_, _) => OpenSettings(_askShown ? "#pair" : core.Updates.State.Available ? "#update" : "");
        _icon.BalloonTipClosed += (_, _) => _askShown = false;
        // a tablet asks to pair: the answer is given on the settings page, which this balloon opens
        core.Pairing.Asked += ask => _ui.Post(_ =>
        {
            _askShown = true;
            _icon.ShowBalloonTip(15000, "Bir tablet eşleşmek istiyor", $"{ask.Device} ({ask.Ip}) bu bilgisayara bağlanmak istiyor. İzin vermek ya da reddetmek için tıkla.", ToolTipIcon.Info);
        }, null);

        // updates: the tray says when one is out; the updater closes the app through the message loop
        core.ExitApp = () => _ui.Post(_ => ExitThread(), null);
        core.Updates.Found += ver => _ui.Post(_ => _icon.ShowBalloonTip(10000, $"Revive Deck v{ver} çıktı",
            "Güncellemek için tıkla. Tabletler de kablosuz güncellenir.", ToolTipIcon.Info), null);
        if (updated && startError is null)
            _icon.ShowBalloonTip(6000, "Revive Deck güncellendi", $"Şimdi v{Program.Version} çalışıyor.", ToolTipIcon.Info);

        if (startError is not null)
            _icon.ShowBalloonTip(8000, "Revive Deck başlatılamadı", startError, ToolTipIcon.Error);
        else
        {
            // First run: start with Windows by default (it is what a control panel is for); the user can turn it off.
            if (!Autostart.WasAsked) Autostart.Set(true);
            else if (Autostart.Enabled) Autostart.Set(true); // points the entry at this exe (a new version has a new name)
            Task.Run(Firewall.AddRuleIfMissing);
        }
        if (openSettings && startError is null) OpenSettings();
    }

    private static void OpenSettings(string hash = "") => Shell.OpenUrl($"http://localhost:{Program.LocalPort}/{hash}");

    private static void OpenLog()
    {
        try { Process.Start(new ProcessStartInfo("notepad.exe", $"\"{DeckPaths.LogFile}\"") { UseShellExecute = true }); }
        catch (Exception ex) { Log.Error("open log", ex); }
    }

    protected override void ExitThreadCore()
    {
        _icon.Visible = false;
        _icon.Dispose();
        base.ExitThreadCore();
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing) { _icon.Dispose(); _image.Dispose(); }
        base.Dispose(disposing);
    }

    /// <summary>The logo drawn in code: a rounded tile with a pulse line, in the accent colour.</summary>
    private static Icon DrawIcon()
    {
        using var bmp = new Bitmap(64, 64);
        using (var g = Graphics.FromImage(bmp))
        {
            g.SmoothingMode = SmoothingMode.AntiAlias;
            g.Clear(Color.Transparent);
            using var bg = new GraphicsPath();
            const int r = 14;
            bg.AddArc(2, 2, r * 2, r * 2, 180, 90);
            bg.AddArc(62 - r * 2, 2, r * 2, r * 2, 270, 90);
            bg.AddArc(62 - r * 2, 62 - r * 2, r * 2, r * 2, 0, 90);
            bg.AddArc(2, 62 - r * 2, r * 2, r * 2, 90, 90);
            bg.CloseFigure();
            using var fill = new SolidBrush(Color.FromArgb(14, 17, 22));
            g.FillPath(fill, bg);
            using var pen = new Pen(Color.FromArgb(61, 255, 168), 6) { LineJoin = LineJoin.Round, StartCap = LineCap.Round, EndCap = LineCap.Round };
            g.DrawLines(pen, new[] { new Point(10, 34), new Point(22, 34), new Point(28, 18), new Point(36, 48), new Point(42, 34), new Point(54, 34) });
        }
        return Icon.FromHandle(bmp.GetHicon());
    }
}

/// <summary>Start with Windows: HKCU\...\Run, no administrator rights needed.</summary>
internal static class Autostart
{
    private const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";
    private const string StateKey = @"Software\ReviveDeck";
    private const string Name = "ReviveDeck";

    public static bool Enabled
    {
        get
        {
            using var key = Registry.CurrentUser.OpenSubKey(RunKey);
            return key?.GetValue(Name) is string;
        }
    }

    /// <summary>True once the agent has set the choice at least once (first run sets it on).</summary>
    public static bool WasAsked
    {
        get
        {
            using var key = Registry.CurrentUser.OpenSubKey(StateKey);
            return key?.GetValue("AutostartSet") is int;
        }
    }

    public static void Set(bool on)
    {
        try
        {
            using (var key = Registry.CurrentUser.CreateSubKey(RunKey))
            {
                if (on) key.SetValue(Name, $"\"{Environment.ProcessPath}\" --background");
                else key.DeleteValue(Name, throwOnMissingValue: false);
            }
            using var state = Registry.CurrentUser.CreateSubKey(StateKey);
            state.SetValue("AutostartSet", 1, RegistryValueKind.DWord);
        }
        catch (Exception ex) { Log.Error("autostart", ex); }
    }
}

/// <summary>
/// Windows Firewall rule for the agent's program (covers the tablet port and discovery). Adding it needs one
/// administrator confirmation (UAC); without it tablets cannot reach the PC on most networks.
/// </summary>
internal static class Firewall
{
    private const string RuleName = "Revive Deck";
    /// <summary>
    /// Rules by port, not by program: the exe's name carries its version (ReviveDeck-v0.6.0.exe), so a rule tied to
    /// the file would stop working with every update.
    /// </summary>
    private const int RulesVersion = 2;

    public static bool AddRule()
    {
        var tcp = $"{Program.DeckPort}";
        var args = $"/c netsh advfirewall firewall delete rule name=\"{RuleName}\" >nul & " +
                   $"netsh advfirewall firewall delete rule name=\"{RuleName} (TCP)\" >nul & " +
                   $"netsh advfirewall firewall delete rule name=\"{RuleName} (UDP)\" >nul & " +
                   $"netsh advfirewall firewall add rule name=\"{RuleName} (TCP)\" dir=in action=allow protocol=TCP localport={tcp} enable=yes profile=any && " +
                   $"netsh advfirewall firewall add rule name=\"{RuleName} (UDP)\" dir=in action=allow protocol=UDP localport={Program.DiscoveryPort} enable=yes profile=any";
        try
        {
            using var p = Process.Start(new ProcessStartInfo("cmd.exe", args)
            {
                UseShellExecute = true, Verb = "runas", WindowStyle = ProcessWindowStyle.Hidden,
            });
            p?.WaitForExit(15000);
            var ok = p?.ExitCode == 0;
            Log.Info($"firewall rules: {(ok ? "added" : "failed")}");
            if (ok)
            {
                using var key = Registry.CurrentUser.CreateSubKey(@"Software\ReviveDeck");
                key.SetValue("FirewallRules", RulesVersion, RegistryValueKind.DWord);
            }
            return ok;
        }
        catch (System.ComponentModel.Win32Exception) { Log.Warn("firewall rule: the user declined UAC"); return false; }
        catch (Exception ex) { Log.Error("firewall rule", ex); return false; }
    }

    /// <summary>On start: ask once (UAC) when the current rules are missing or from an older version.</summary>
    public static void AddRuleIfMissing()
    {
        try
        {
            using var key = Registry.CurrentUser.OpenSubKey(@"Software\ReviveDeck");
            if (key?.GetValue("FirewallRules") is int v && v >= RulesVersion) return;
        }
        catch { }
        AddRule();
    }
}
