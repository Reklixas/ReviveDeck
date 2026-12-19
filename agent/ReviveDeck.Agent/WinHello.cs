using Windows.Security.Credentials.UI;

namespace ReviveDeck;

/// <summary>
/// Windows Hello (PIN, fingerprint or face) as a second lock for the settings page's Şifreler view. The prompt needs
/// a window of ours: a tiny invisible one is opened on the tray's UI thread for it and closed afterwards.
/// </summary>
public static class WinHello
{
    /// <summary>The tray's UI thread (set by the tray at start).</summary>
    public static SynchronizationContext? Ui;

    public static async Task<bool> AvailableAsync()
    {
        try { return await UserConsentVerifier.CheckAvailabilityAsync() == UserConsentVerifierAvailability.Available; }
        catch { return false; }
    }

    /// <summary>"ok", "cancel" or "unavailable".</summary>
    public static Task<string> VerifyAsync(string message)
    {
        var done = new TaskCompletionSource<string>();
        var ui = Ui;
        if (ui is null) { done.SetResult("unavailable"); return done.Task; }
        ui.Post(async _ =>
        {
            Form? host = null;
            try
            {
                if (!await AvailableAsync()) { done.TrySetResult("unavailable"); return; }
                host = new Form
                {
                    FormBorderStyle = FormBorderStyle.None, ShowInTaskbar = false, TopMost = true, Opacity = 0,
                    StartPosition = FormStartPosition.CenterScreen, Size = new Size(1, 1),
                };
                host.Show();
                host.Activate();
                var r = await UserConsentVerifierInterop.RequestVerificationForWindowAsync(host.Handle, message);
                done.TrySetResult(r == UserConsentVerificationResult.Verified ? "ok" : "cancel");
            }
            catch (Exception ex) { Log.Warn($"hello: {ex.Message}"); done.TrySetResult("unavailable"); }
            finally { host?.Close(); host?.Dispose(); }
        }, null);
        return done.Task;
    }
}
