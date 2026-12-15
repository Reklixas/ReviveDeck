package app.revivedeck;

import android.app.Activity;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Wireless tablet updates. The PC app keeps the tablet app that goes with its version (from GitHub, or built next to it)
 * and tells each tablet about it; when it is newer than this one, the tablet asks, downloads it from the PC over the
 * same pinned connection it already trusts, and opens Android's installer. No cable, no internet on the tablet.
 */
final class AppUpdate {
    private AppUpdate() {}

    /** What shows the update: the popup, the header button and the download's progress. */
    interface Listener {
        /** A newer app is ready on the PC; {@code popup} is false once the user closed the popup for this version. */
        void updateAvailable(String ver, String mine, long size, boolean popup);
        void updateProgress(int percent);
        void updateFailed(String error);
    }

    private static String pending;   // the newer version the PC has, while it is not installed
    private static long pendingSize;
    private static String shown;     // the version whose popup was already shown in this run
    private static boolean busy;

    /** A new connection to the PC: nothing to reset; the header button stays while an update is pending. */
    static void reconnected() {}

    static String pending() { return pending; }

    /** The PC offers tablet app {@code ver}. */
    static void offer(Activity a, String ver, long size) {
        if (ver == null || ver.length() == 0) return;
        String mine = own(a);
        if (compare(ver, mine) <= 0) { pending = null; return; }
        pending = ver;
        pendingSize = size;
        boolean popup = !busy && !ver.equals(shown) && !ver.equals(prefs(a).getString("updateClosed", null));
        if (popup) shown = ver;
        ((Listener) a).updateAvailable(ver, mine, size, popup);
    }

    /** The popup was closed with its X: from now on only the header button offers this version. */
    static void closed(Context c) {
        if (pending != null) prefs(c).edit().putString("updateClosed", pending).commit();
    }

    private static android.content.SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("deck", Context.MODE_PRIVATE);
    }

    /** "Hemen Güncelle": download the pending version from the PC, then open Android's installer. */
    static void start(final Activity a, final Net.Pairing pairing) {
        if (busy || pending == null || pairing == null) return;
        busy = true;
        final Listener ui = (Listener) a;
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() { @Override public void run() {
            File out = target(a);
            String error = null;
            try {
                OkHttpClient http = Net.client(new Net.PinnedTrust(pairing.fp), false).newBuilder()
                        .readTimeout(60, TimeUnit.SECONDS).build();
                Request req = new Request.Builder()
                        .url("https://" + pairing.host + ":" + pairing.port + "/update.apk")
                        .header("Authorization", "Bearer " + pairing.token)
                        .build();
                Response r = http.newCall(req).execute();
                try {
                    if (!r.isSuccessful() || r.body() == null) throw new java.io.IOException("PC " + r.code());
                    long total = r.body().contentLength();
                    if (total <= 0) total = pendingSize;
                    InputStream in = r.body().byteStream();
                    FileOutputStream fo = open(a);
                    try {
                        byte[] buf = new byte[32768];
                        long got = 0;
                        int n, last = -1;
                        while ((n = in.read(buf)) > 0) {
                            fo.write(buf, 0, n);
                            got += n;
                            final int p = total > 0 ? (int) Math.min(100, got * 100 / total) : 0;
                            if (p != last) { last = p; main.post(new Runnable() { @Override public void run() { ui.updateProgress(p); }}); }
                        }
                        fo.getFD().sync();
                    } finally { fo.close(); }
                } finally { r.close(); }
                // the installer runs as another app: on old Android it reads the file directly
                out.setReadable(true, false);
                File dir = out.getParentFile();
                if (dir != null) dir.setExecutable(true, false);
            } catch (Exception e) {
                error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
            final String err = error;
            final File file = out;
            main.post(new Runnable() { @Override public void run() {
                busy = false;
                if (err != null) { ui.updateFailed(err); return; }
                ui.updateProgress(100);
                install(a, file);
            }});
        }}, "rd-update").start();
    }

    private static void install(Activity a, File apk) {
        try {
            Intent i;
            if (Build.VERSION.SDK_INT >= 24) {
                i = new Intent(Intent.ACTION_INSTALL_PACKAGE);
                i.setData(Uri.parse("content://" + a.getPackageName() + ".apk/update.apk"));
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } else {
                i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(Uri.fromFile(apk), "application/vnd.android.package-archive");
            }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(i);
        } catch (Exception e) {
            ((Listener) a).updateFailed("Yükleyici açılamadı. Bilinmeyen kaynaklar iznini açıp tekrar dene.");
        }
    }

    /**
     * Where the download goes. Old Android (before 7): the app's own files folder, opened readable for other apps,
     * so the installer can read it straight from there (shared storage is not writable on every tablet).
     * Android 7+: the app's cache, handed to the installer through {@link Provider}.
     */
    static File target(Context c) {
        return Build.VERSION.SDK_INT < 24 ? c.getFileStreamPath("update.apk") : new File(c.getCacheDir(), "update.apk");
    }

    @SuppressWarnings("deprecation")
    private static FileOutputStream open(Context c) throws java.io.IOException {
        if (Build.VERSION.SDK_INT < 24) return c.openFileOutput("update.apk", Context.MODE_WORLD_READABLE);
        return new FileOutputStream(target(c));
    }

    /** After an update: "Revive Deck vX kuruldu" once, so the user sees it worked. */
    static void announce(Context c) {
        String now = own(c);
        android.content.SharedPreferences p = c.getSharedPreferences("deck", Context.MODE_PRIVATE);
        String before = p.getString("appVersion", null);
        if (now.equals(before)) return;
        p.edit().putString("appVersion", now).commit();
        if (before != null) android.widget.Toast.makeText(c, "Revive Deck v" + now + " kuruldu", android.widget.Toast.LENGTH_LONG).show();
        target(c).delete(); // the downloaded installer is not needed any more
    }

    static String own(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; }
        catch (Exception e) { return "0"; }
    }

    /** "0.10.0" vs "0.9.7" by number. */
    static int compare(String a, String b) {
        String[] x = a.split("[.\\-+]"), y = b.split("[.\\-+]");
        for (int i = 0; i < 3; i++) {
            int p = i < x.length ? num(x[i]) : 0, q = i < y.length ? num(y[i]) : 0;
            if (p != q) return p < q ? -1 : 1;
        }
        return 0;
    }

    private static int num(String s) { try { return Integer.parseInt(s.trim()); } catch (Exception e) { return 0; } }

    /** Hands the downloaded file to the installer on Android 7+ (file links between apps are not allowed there). */
    public static final class Provider extends ContentProvider {
        @Override public boolean onCreate() { return true; }
        @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
            File f = target(getContext());
            if (!f.exists()) throw new FileNotFoundException();
            return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
        }
        @Override public String getType(Uri uri) { return "application/vnd.android.package-archive"; }
        @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
        @Override public Uri insert(Uri u, ContentValues v) { return null; }
        @Override public int delete(Uri u, String s, String[] a) { return 0; }
        @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
    }
}
