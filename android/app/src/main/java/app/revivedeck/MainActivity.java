package app.revivedeck;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.Base64;
import android.util.TypedValue;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.Toast;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class MainActivity extends Activity implements DeckClient.Listener, Widgets.Host, AppUpdate.Listener, UpdateUi.Actions {
    private final Handler main = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private Net.Pairing pairing;
    private DeckClient client;
    // updates: the popup while it is open, the header pill while an update waits
    private UpdateUi.Popup updatePopup;
    private UpdateUi.Pill updatePill;
    private LinearLayout headerRow;
    private String updateVer, updateMine;
    private long updateSize;

    // dashboard (null while the pairing screen shows)
    private TextView pcName, status, versionText;
    private String agentVersion = "";
    private String repo = "";
    private boolean blinkOn;
    /** Fixed colours, whatever accent the user picks: the dot must always mean the same thing. */
    private static final int DOT_ONLINE = 0xFF2ECC71, DOT_CONNECTING = 0xFFFF9F1C, DOT_OFFLINE = 0xFFE74C3C;
    private View statusDot;
    private Ui.Battery battery;
    private LinearLayout tabs;
    private Ui.PageView pageView;
    private final List<Widgets.Widget> widgets = new ArrayList<>();

    // what the PC sent last, by message type: a page built later starts from it at once
    private final Map<String, JSONObject> last = new HashMap<>();
    private JSONArray pages = new JSONArray();
    private int cols = 8, rows = 5;
    private int page;
    private String pagesKey = "";
    private String pcLabel = "";
    private int rtt = -1;
    // ---- the look from the PC (settings page → Ayarlar)
    private JSONObject look = new JSONObject();
    private String lookKey = "";
    private Bitmap wallpaper;
    private boolean themeLight;
    private ImageView wallView;
    private TextView greeting, today; // Aurora's header
    private final Map<Integer, Ui.Tile> pending = new HashMap<>();
    private final Map<String, Bitmap> covers = new HashMap<>();
    private final Map<String, Bitmap> arts = new LinkedHashMap<String, Bitmap>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Bitmap> e) { return size() > 4; }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        // The GPU only from Android 4.3: 4.1-4.2 draw paths and rounded shapes through alpha textures that come out
        // blank on many cheap tablets' GPUs (icons, covers and cards vanish); software drawing is always right there.
        if (Build.VERSION.SDK_INT >= 18)
            getWindow().setFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED);
        Ui.density = getResources().getDisplayMetrics().density;
        catchCrashes();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        setContentView(root);
        AppUpdate.announce(this);
        registerReceiver(network, new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION));
        registerReceiver(power, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        page = getSharedPreferences("deck", MODE_PRIVATE).getInt("page", 0);

        pairing = Net.Pairing.load(this);
        // disconnected by hand last time: stay on the connection screen until a PC is chosen
        boolean paused = getSharedPreferences("deck", MODE_PRIVATE).getBoolean("paused", false);
        if (pairing.valid() && !paused) { pairing.save(this); startDeck(); } else showPairing();
        pairLink(getIntent() == null ? null : getIntent().getData());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        pairLink(intent == null ? null : intent.getData());
    }

    private static final int SCAN_QR = 47;

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != SCAN_QR || resultCode != RESULT_OK || data == null) return;
        String text = data.getStringExtra("SCAN_RESULT");
        if (text != null && text.startsWith("revivedeck://")) pairLink(android.net.Uri.parse(text));
        else Toast.makeText(this, "Bu bir Revive Deck QR'ı değil", Toast.LENGTH_LONG).show();
    }

    /** A barcode scanner app that answers "SCAN", on a tablet with a camera; null otherwise (no "QR Okut" button then). */
    private Intent scanIntent() {
        android.content.pm.PackageManager pm = getPackageManager();
        if (!pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA) && !pm.hasSystemFeature("android.hardware.camera.any")
                && !pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_FRONT)) return null;
        Intent i = new Intent("com.google.zxing.client.android.SCAN");
        i.putExtra("SCAN_MODE", "QR_CODE_MODE");
        return i.resolveActivity(pm) != null ? i : null;
    }

    /** revivedeck://pair?h=ip1,ip2&p=47801&c=123456&f=<fingerprint start>: pairs with no typing (QR or the USB wizard). */
    private void pairLink(android.net.Uri u) {
        if (u == null || !"revivedeck".equals(u.getScheme()) || !"pair".equals(u.getHost())) return;
        final String hosts = u.getQueryParameter("h"), code = u.getQueryParameter("c"), fp = u.getQueryParameter("f");
        int port = Net.DECK_PORT;
        try { port = Integer.parseInt(u.getQueryParameter("p")); } catch (Exception ignored) { }
        if (hosts == null || code == null || code.length() != 6) return;
        final int fPort = port;
        Toast.makeText(this, "Eşleştiriliyor…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() { @Override public void run() {
            Net.PairException last = new Net.PairException("unreachable");
            for (String h : hosts.split(",")) {
                if (h.trim().length() == 0) continue;
                try {
                    final Net.Pairing p = Net.pair(h.trim(), fPort, code, fp);
                    p.save(MainActivity.this);
                    main.post(new Runnable() { @Override public void run() { askGen++; pairing = p; startDeck(); }});
                    return;
                } catch (Net.PairException e) {
                    last = e;
                    if (!"unreachable".equals(e.reason)) break; // the PC answered: another address would say the same
                }
            }
            final Net.PairException fail = last;
            main.post(new Runnable() { @Override public void run() {
                int msg = "wrong-code".equals(fail.reason) ? R.string.pair_wrong_code : "no-code".equals(fail.reason) ? R.string.pair_no_code
                        : "bad-proof".equals(fail.reason) ? R.string.pair_bad_proof : R.string.pair_unreachable;
                Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
            }});
        }}).start();
    }

    /** Bumped to stop a waiting "may I pair?" question (another PC tapped, a code used, the screen left). */
    private int askGen;

    /** Tells the PC about this tablet (for its device card) on connecting and every 5 minutes. */
    private final Runnable devInfo = new Runnable() {
        @Override public void run() {
            main.removeCallbacks(this);
            int wifi = 0;
            try {
                android.net.wifi.WifiManager w = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                android.net.wifi.WifiInfo wi = w == null ? null : w.getConnectionInfo();
                if (wi != null && wi.getNetworkId() != -1) wifi = wi.getRssi();
            } catch (Exception ignored) { }
            send("devinfo", "model", Net.deviceName(), "android", Build.VERSION.RELEASE, "ver", appVersion(), "batt", batteryLevel, "chg", batteryCharging, "wifi", wifi);
            main.postDelayed(this, 5 * 60_000);
        }
    };

    @Override protected void onDestroy() {
        if (sensors != null) sensors.unregisterListener(light);
        try { unregisterReceiver(network); } catch (Exception ignored) { }
        try { unregisterReceiver(power); } catch (Exception ignored) { }
        if (client != null) client.stop();
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    // ---------------------------------------------------------------- the tablet's battery (top right)

    private int batteryLevel = -1;
    private boolean batteryCharging;

    private final BroadcastReceiver power = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            int level = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
            int scale = i.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
            int st = i.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1);
            batteryLevel = level < 0 || scale <= 0 ? -1 : Math.round(100f * level / scale);
            batteryCharging = st == android.os.BatteryManager.BATTERY_STATUS_CHARGING || st == android.os.BatteryManager.BATTERY_STATUS_FULL;
            if (battery != null) battery.set(batteryLevel, batteryCharging);
        }
    };

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        // turned: the upright or sideways pages, then everything laid out again
        JSONObject layout = last.get("layout");
        if (layout != null) selectLayout(layout);
        if (client != null && !lostToPairing) buildDashboard();
    }

    @Override public void onBackPressed() {
        // A wall panel: Back only closes the settings popup (the menu is in that popup).
        closeSettings();
    }

    private void hideSystemBars() {
        View d = getWindow().getDecorView();
        if (Build.VERSION.SDK_INT >= 19) {
            d.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        } else {
            d.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LOW_PROFILE);
        }
    }

    private final BroadcastReceiver network = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            NetworkInfo n = cm == null ? null : cm.getActiveNetworkInfo();
            if (n != null && n.isConnected() && client != null) client.reconnectNow();
        }
    };

    // ================================================================== Widgets.Host

    @Override public Context ctx() { return this; }

    @Override public int send(String type, Object... keyValues) {
        return client == null ? -1 : client.send(type, keyValues);
    }

    /** Remembers which tile sent command n, so its ack can flash it; offline taps flash red at once. */
    @Override public void track(Ui.Tile tile, int n) {
        if (n < 0) { tile.flash(false); return; }
        pending.put(n, tile);
        if (pending.size() > 50) pending.clear();
    }

    @Override public Bitmap art(String id) { return arts.get(id); }

    @Override public Bitmap cover(String id) { return covers.get(id); }

    // ================================================================== deck

    private void startDeck() {
        getSharedPreferences("deck", MODE_PRIVATE).edit().putBoolean("paused", false).apply();
        if (client != null) client.stop();
        client = new DeckClient(this, pairing, this);
        pcLabel = pairing.name != null ? pairing.name : pairing.host;
        lostToPairing = false;
        giveUpArmed = false;
        main.removeCallbacks(giveUp);
        buildDashboard();
        client.start();
        showDeckClock();
    }

    /** Clock and once-a-minute refresh of the dashboard. */
    private void showDeckClock() {
        main.removeCallbacks(tickClock);
        tickClock.run();
        main.removeCallbacks(minute);
        main.postDelayed(minute, 60_000);
    }

    /** Header (page tabs, PC name, round trip) and the current page below it. */
    /** Where the page menu is (Ayarlar → Tablet): top, left, right, bottom, or hidden (swipe only). */
    private String menu() {
        String m = look.optString("menu", "left");
        m = m.equals("top") || m.equals("right") || m.equals("bottom") || m.equals("hidden") ? m : "left";
        // held upright, a side menu would take a third of the narrow screen: the pages go to the top instead
        boolean tall = getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
        if (tall && (m.equals("left") || m.equals("right"))) return "top";
        return m;
    }

    private boolean vertical() { String m = menu(); return m.equals("left") || m.equals("right"); }

    /** The page menu where the user put it, the greeting and PC status, and the current page. */
    private void buildDashboard() {
        root.removeAllViews();
        about = null;
        nightClock = null;
        welcomeView = null;
        workPanel = null;
        if (updatePopup != null) root.post(new Runnable() { @Override public void run() {
            if (updatePopup != null && updatePopup.getParent() == null) root.addView(updatePopup, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }});
        applyBackground();
        String where = menu();
        boolean hidden = where.equals("hidden"), side = vertical();
        versionText = null; // made again with the menu's logo row
        boolean flat = "flat".equals(Ui.cards);
        int pad = hidden ? Ui.dp(8) : Ui.dp(12);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(pad, hidden ? pad : Ui.dp(8), pad, pad);
        LinearLayout sidebar = null;
        tabs = new LinearLayout(this);
        greeting = null;
        today = null;

        if (side) {
            // a sidebar on the left or right with the pages; greeting and status above the page
            LinearLayout shell = new LinearLayout(this);
            shell.setOrientation(LinearLayout.HORIZONTAL);
            sidebar = new LinearLayout(this);
            sidebar.setOrientation(LinearLayout.VERTICAL);
            sidebar.setPadding(Ui.dp(12), Ui.dp(16), Ui.dp(12), Ui.dp(14));
            if (Ui.skin != null && !Ui.light)
                sidebar.setBackgroundDrawable(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                        Ui.skin.side));
            else sidebar.setBackgroundColor(Ui.cardAlpha < 255 ? Ui.alpha(Ui.PANEL, Ui.cardAlpha / 255f) : Ui.PANEL);
            // "only icons": a narrow bar with the logo and the pages' icons
            boolean slim = "icon".equals(look.optString("tabs"));
            LinearLayout.LayoutParams sideLp = new LinearLayout.LayoutParams(Ui.dp(slim ? 76 : 188), ViewGroup.LayoutParams.MATCH_PARENT);
            LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            // a soft hairline between the menu and the page: in the style's colour, faint, fading out at both ends
            View edge = new View(this);
            int line = Ui.alpha(Ui.mix(Ui.LINE | 0xFF000000, Ui.hue(), 0.35f), Ui.light ? 0.55f : 0.40f);
            edge.setBackgroundDrawable(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[] {line & 0x00FFFFFF, line, line, line & 0x00FFFFFF}));
            LinearLayout.LayoutParams edgeLp = new LinearLayout.LayoutParams(Math.max(1, Ui.dp(1)), ViewGroup.LayoutParams.MATCH_PARENT);
            if (where.equals("right")) { shell.addView(col, colLp); shell.addView(edge, edgeLp); shell.addView(sidebar, sideLp); }
            else { shell.addView(sidebar, sideLp); shell.addView(edge, edgeLp); shell.addView(col, colLp); }
            root.addView(shell, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            LinearLayout brand = brandRow(true, slim);
            brand.setPadding(slim ? 0 : Ui.dp(4), 0, 0, Ui.dp(18));
            sidebar.addView(brand);
            ScrollView list = new ScrollView(this);
            list.setVerticalScrollBarEnabled(false);
            tabs.setOrientation(LinearLayout.VERTICAL);
            list.addView(tabs);
            sidebar.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        } else {
            root.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        boolean bottom = where.equals("bottom");
        header.setPadding(0, bottom ? Ui.dp(8) : 0, Ui.dp(4), bottom ? 0 : Ui.dp(8));
        if (side) {
            // the greeting where the tabs would be
            LinearLayout hello = new LinearLayout(this);
            hello.setOrientation(LinearLayout.VERTICAL);
            greeting = text(20, Ui.TEXT, true);
            today = text(13, Ui.MUTED, false);
            hello.addView(greeting);
            hello.addView(today);
            header.addView(hello, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            updateGreeting();
        } else {
            // top / bottom: the logo, the name and the version first, then the tabs
            if (!hidden) {
                LinearLayout brand = brandRow(false, false);
                brand.setPadding(0, 0, Ui.dp(14), 0);
                header.addView(brand);
            }
            HorizontalScrollView tabScroll = new HorizontalScrollView(this);
            tabScroll.setHorizontalScrollBarEnabled(false);
            tabs.setOrientation(LinearLayout.HORIZONTAL);
            tabScroll.addView(tabs);
            header.addView(tabScroll, new LinearLayout.LayoutParams(0, Ui.dp(40), 1f));
        }
        headerRow = header;
        updatePill = null;
        if (AppUpdate.pending() != null && updateVer != null) addUpdatePill();
        // Çalışma Modu's switch (once the mode was turned on from the PC)
        workSwitch = new WorkPanel.Switch(this);
        workSwitch.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Ui.haptics) v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                send("work", "a", "toggle");
            }
        });
        LinearLayout.LayoutParams wsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(30));
        wsLp.leftMargin = Ui.dp(10);
        header.addView(workSwitch, wsLp);
        workShow(last.get("workmode"));
        // the PC's name, the delay and the link icon live in the settings popup now; these keep the state for it
        statusDot = new View(this);
        pcName = text(16, Ui.TEXT, true);
        status = text(13, Ui.MUTED, false);
        settingsPopup = null;
        if (versionText == null || hidden) versionText = text(10, Ui.MUTED, false); // hidden menu: not shown
        battery = new Ui.Battery(this);
        battery.set(batteryLevel, batteryCharging);
        LinearLayout.LayoutParams batLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(20));
        batLp.leftMargin = Ui.dp(14);
        header.addView(battery, batLp);
        // the settings button: at the end of the page menu (the bottom of a side menu, the right of a top / bottom bar)
        if (!hidden) {
            View gear = settingsButton();
            if (side) {
                LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(44));
                gLp.topMargin = Ui.dp(8);
                sidebar.addView(gear, gLp);
            } else {
                LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(40));
                gLp.leftMargin = Ui.dp(10);
                header.addView(gear, gLp);
            }
        }
        View.OnLongClickListener longMenu = new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { showMenu(); return true; }
        };
        pcName.setOnLongClickListener(longMenu);
        status.setOnLongClickListener(longMenu);
        statusDot.setOnLongClickListener(longMenu);

        pageView = new Ui.PageView(this);
        pageView.swipe = new Ui.PageView.Swipe() {
            @Override public void onSwipe(int direction) {
                int n = pages.length();
                if (n <= 1) { pageView.animate().translationX(0).setDuration(150).start(); return; }
                showPage((page + direction + n) % n, direction);
            }
        };
        LinearLayout.LayoutParams pageLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        if (hidden) {
            // full screen: no menu, no header; swipe between pages, hold an empty spot for the swipe lock,
            // tap an empty spot twice for the menu
            col.addView(pageView, pageLp);
            pageView.locked = MoreWidgets.prefs(this).getBoolean("swipeLock", false);
            pageView.longPress = new Runnable() { @Override public void run() { toggleSwipeLock(); } };
            pageView.doubleTap = new Runnable() { @Override public void run() { showMenu(); } };
        } else if (bottom) {
            col.addView(pageView, pageLp);
            col.addView(header);
        } else {
            col.addView(header);
            col.addView(pageView, pageLp);
        }

        String gap = look.optString("gap");
        // flat: square cards with only a 2 px gap between them, no lines
        pageView.gapDp = flat ? 2f / Ui.density : "s".equals(gap) ? 6 : "l".equals(gap) ? 18 : 12;
        if (!look.optBoolean("swipe", true) && !hidden) pageView.swipe = null;

        // the page's name, shown for a moment at the bottom when the menu is hidden
        pageToast = new Ui.Badge(this);
        pageToast.setAlpha(0f);
        FrameLayout.LayoutParams toastLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        toastLp.bottomMargin = Ui.dp(20);
        root.addView(pageToast, toastLp);

        drawTabs();
        buildPage();
        updateHeader();
        hideSystemBars();
        moveContent(false);
        deskCheck();
    }

    private Ui.Badge pageToast;
    private final Runnable hideToast = new Runnable() {
        @Override public void run() { if (pageToast != null) pageToast.animate().alpha(0f).setDuration(300).start(); }
    };

    /** "Ana", "Oyun"…: the page just opened, for 1.6 s, when there is no menu to show it. */
    /** Kaydırma Kilidi (menu hidden only): on, swiping no longer changes the page; a short note says so. */
    private void toggleSwipeLock() {
        if (pageView == null) return;
        pageView.locked = !pageView.locked;
        MoreWidgets.prefs(this).edit().putBoolean("swipeLock", pageView.locked).apply();
        if (pageToast == null) return;
        pageToast.set(pageView.locked ? "Kaydırma Kilidi Açık · Menü İçin Çift Dokun" : "Kaydırma Kilidi Kapalı", pageView.locked ? "lock" : null, Ui.hue());
        pageToast.setTranslationY(Ui.dp(10));
        pageToast.animate().alpha(1f).translationY(0).setDuration(180).start();
        main.removeCallbacks(hideToast);
        main.postDelayed(hideToast, 2200);
    }

    private void toastPage() {
        if (pageToast == null || !menu().equals("hidden")) return;
        JSONObject p = pages.optJSONObject(page);
        String name = p == null ? "" : p.optString("name");
        if (name.length() == 0) return;
        pageToast.set(name, p.optString("icon", null), Ui.hue());
        pageToast.setTranslationY(Ui.dp(10));
        pageToast.animate().alpha(1f).translationY(0).setDuration(180).start();
        main.removeCallbacks(hideToast);
        main.postDelayed(hideToast, 1600);
    }

    /** "Günaydın" and the date, by the clock (sidebar layouts). */
    private void updateGreeting() {
        if (greeting == null) return;
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        greeting.setText(h >= 5 && h < 12 ? R.string.greet_morning : h < 18 && h >= 12 ? R.string.greet_day : h >= 18 && h < 22 ? R.string.greet_evening : R.string.greet_night);
        String d = new java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.getDefault()).format(new java.util.Date());
        today.setText(d.length() > 0 ? Character.toUpperCase(d.charAt(0)) + d.substring(1) : d);
    }

    // ---------------------------------------------------------------- look: theme, background, wallpaper, font

    /** The wallpaper (already blurred and darkened by the PC) or the background colour behind everything. */
    private void applyBackground() {
        int bg = Ui.parseColor(look.optString("bg"), Ui.BG);
        if (Ui.skin != null && !Ui.light && look.optString("bg").length() == 0) {
            // the style's background: a gradient with two soft lights (Aurora: blue and violet, Nature: leaf green
            // and sunlight, Fire: an ember glow rising from the bottom and red at the top)
            Ui.Skin k = Ui.skin;
            android.graphics.drawable.GradientDrawable base = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, k.back);
            android.graphics.drawable.GradientDrawable one = new android.graphics.drawable.GradientDrawable();
            one.setGradientType(android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT);
            one.setColors(new int[] {k.glow1, k.glow1 & 0x00FFFFFF});
            one.setGradientCenter(k.g1x, k.g1y);
            one.setGradientRadius(Ui.dp(520));
            android.graphics.drawable.GradientDrawable two = new android.graphics.drawable.GradientDrawable();
            two.setGradientType(android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT);
            two.setColors(new int[] {k.glow2, k.glow2 & 0x00FFFFFF});
            two.setGradientCenter(k.g2x, k.g2y);
            two.setGradientRadius(Ui.dp(440));
            root.setBackgroundDrawable(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {base, one, two}));
        } else root.setBackgroundColor(bg);
        if (wallpaper != null && !look.isNull("wallpaper") && look.optString("wallpaper").length() > 0) {
            wallView = new ImageView(this);
            wallView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            wallView.setImageBitmap(wallpaper);
            root.addView(wallView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            Ui.cardAlpha = Math.round(look.optInt("card", 88) * 2.55f);
        } else {
            wallView = null;
            Ui.cardAlpha = 255;
        }
    }

    /** Light or dark now? Auto follows the times set on the PC, or the weather place's sunrise and sunset. */
    private boolean wantLight() {
        String theme = look.optString("theme", "dark");
        JSONObject care = look.optJSONObject("care"), night = look.optJSONObject("night");
        if (care != null && care.optBoolean("nightDark") && night != null) {
            // Ekran Koruma: no bright white page during the night hours
            java.util.Calendar c = java.util.Calendar.getInstance();
            int mm = c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE);
            if (inRange(mm, hhmm(night.optString("from", "23:00")), hhmm(night.optString("to", "07:00")))) return false;
        }
        if ("light".equals(theme)) return true;
        if (!"auto".equals(theme)) return false;
        java.util.Calendar now = java.util.Calendar.getInstance();
        int m = now.get(java.util.Calendar.HOUR_OF_DAY) * 60 + now.get(java.util.Calendar.MINUTE);
        if ("sun".equals(look.optString("auto")) && look.optLong("sunrise") > 0 && look.optLong("sunset") > 0) {
            int rise = minutesOf(look.optLong("sunrise")), set = minutesOf(look.optLong("sunset"));
            return m >= rise && m < set;
        }
        return inRange(m, hhmm(look.optString("lightFrom", "07:00")), hhmm(look.optString("darkFrom", "19:00")));
    }

    private static int minutesOf(long ms) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(ms);
        return c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE);
    }

    private static int hhmm(String s) {
        try { return Integer.parseInt(s.substring(0, 2)) * 60 + Integer.parseInt(s.substring(3, 5)); }
        catch (Exception e) { return 0; }
    }

    /** from ≤ m < to, across midnight when to < from. */
    private static boolean inRange(int m, int from, int to) {
        return from <= to ? m >= from && m < to : m >= from || m < to;
    }

    /** New settings from the PC: rebuild only when something visible changed. */
    private void applyLook(JSONObject m) {
        look = m;
        Ui.haptics = m.optBoolean("haptics", true);
        Ui.style(m.optString("style"));
        Ui.cards = m.optString("cards", "rounded");
        boolean light = wantLight();
        // the parts that change the screen (sunrise/sunset alone does not)
        String key = light + "|" + m.optString("style") + "|" + m.optString("cards") + "|" + m.optString("menu") + "|" + m.optString("bg") + "|" + m.optString("wallpaper") + "|" + m.optInt("card") + "|" + m.optString("gap")
                + "|" + m.optString("tabs") + "|" + m.optBoolean("swipe", true) + "|" + String.valueOf(m.optJSONObject("header"));
        if (!m.optString("font").equals(fontFamily)) { fontFamily = m.optString("font"); loadFont(); key += "|f"; }
        applyNight();
        applyCare();
        deskCheck();
        if (key.equals(lookKey)) return;
        lookKey = key;
        themeLight = light;
        Ui.theme(light);
        buildDashboard();
    }

    private String fontFamily = "";

    /** The PC's font, if this tablet has its files; otherwise the tablet's own until they arrive. */
    private void loadFont() {
        Typeface reg = Typeface.DEFAULT, bld = Typeface.DEFAULT_BOLD;
        if (fontFamily.length() > 0) {
            java.io.File r = fontFile(fontFamily, "400"), b = fontFile(fontFamily, "700");
            try { if (r.exists()) reg = Typeface.createFromFile(r); } catch (Exception ignored) { }
            try { if (b.exists()) bld = Typeface.createFromFile(b); else if (r.exists()) bld = Typeface.create(reg, Typeface.BOLD); } catch (Exception ignored) { }
        }
        Ui.regular = reg;
        Ui.bold = bld;
    }

    /**
     * The PC sends the font again on every connect. The file in use is mapped by the font engine: writing over it
     * crashes the app (SIGBUS), so the same file is left alone and a new one goes in under a new name first.
     */
    private static boolean saveFont(java.io.File f, byte[] data) throws java.io.IOException {
        if (f.exists() && f.length() == data.length) return false;
        java.io.File tmp = new java.io.File(f.getPath() + ".new");
        java.io.FileOutputStream out = new java.io.FileOutputStream(tmp);
        try { out.write(data); } finally { out.close(); }
        if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) throw new java.io.IOException("font rename"); }
        return true;
    }

    private java.io.File fontFile(String family, String weight) {
        return new java.io.File(getFilesDir(), "font-" + family.replaceAll("[^A-Za-z0-9]", "") + "-" + weight + ".ttf");
    }

    /**
     * The window's brightness (the system setting stays): the night dimming in the night hours, and Ekran Koruma's
     * automatic brightness (by the time of day or the light sensor). When both want something, the darker wins.
     */
    private void applyNight() {
        JSONObject n = look.optJSONObject("night"), care = look.optJSONObject("care");
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        float want = 2; // 2: nothing asks
        java.util.Calendar now = java.util.Calendar.getInstance();
        int m = now.get(java.util.Calendar.HOUR_OF_DAY) * 60 + now.get(java.util.Calendar.MINUTE);
        if (n != null && n.optBoolean("on") && inRange(m, hhmm(n.optString("from", "23:00")), hhmm(n.optString("to", "07:00"))))
            want = Math.max(0.02f, n.optInt("level", 20) / 100f);
        String auto = care == null ? "off" : care.optString("bright", "off");
        if ("time".equals(auto)) {
            int rise = look.optLong("sunrise") > 0 ? minutesOf(look.optLong("sunrise")) : 7 * 60;
            int set = look.optLong("sunset") > 0 ? minutesOf(look.optLong("sunset")) : 19 * 60;
            want = Math.min(want, ScreenCare.byTime(m, rise, set));
        } else if ("sensor".equals(auto) && sensorBright >= 0) {
            want = Math.min(want, sensorBright);
        }
        JSONObject desk = look.optJSONObject("desk");
        if (deskDimmed && desk != null) want = Math.min(want, Math.max(0.02f, desk.optInt("level", 15) / 100f));
        if (want > 1) want = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        if (Math.abs(lp.screenBrightness - want) > 0.004f) { lp.screenBrightness = want; getWindow().setAttributes(lp); }
    }

    // ---------------------------------------------------------------- Masa Başı (at the desk or away)

    private String deskState = "present";
    private long deskAwayAt;
    private boolean deskDimmed;
    private Desk.NightClock nightClock;
    private long deskPreviewUntil;
    /** The settings page is taking screenshots: no dimming, no night clock (unless asked for one). */
    private boolean shotMode;
    private Desk.Welcome welcomeView;

    private final Runnable deskTick = new Runnable() {
        @Override public void run() { deskCheck(); }
    };

    /**
     * Away from the PC: dim after the set minutes, then the night clock (at once when the PC is locked). Back at the
     * PC, or a touch on the tablet, brings the panel back; after a touch the minutes count again from it.
     */
    private void deskCheck() {
        main.removeCallbacks(deskTick);
        JSONObject d = look == null ? null : look.optJSONObject("desk");
        boolean on = d != null && d.optBoolean("on") && pageView != null && client != null && client.state() == DeckClient.ONLINE;
        boolean away = on && !shotMode && !"present".equals(deskState); // screenshots: never away
        long now = android.os.SystemClock.uptimeMillis(), from = Math.max(deskAwayAt, lastTouch), gone = now - from;
        long dimMs = Math.max(1, d == null ? 2 : d.optInt("dim", 2)) * 60_000L, clockMs = Math.max(1, d == null ? 5 : d.optInt("clock", 5)) * 60_000L;
        // "Gör" on the settings page: the night clock for a few seconds, whatever the desk state
        boolean preview = d != null && now < deskPreviewUntil;
        boolean clock = preview || away && (gone >= clockMs || ("locked".equals(deskState) && lastTouch < deskAwayAt));
        boolean dim = away && (clock || gone >= dimMs);
        if (dim != deskDimmed) { deskDimmed = dim; applyNight(); }
        if (clock && nightClock == null) {
            nightClock = new Desk.NightClock(this);
            nightClock.face = d.optString("face");
            nightClock.color = d.optString("color", "red");
            nightClock.size = Math.max(40, Math.min(100, d.optInt("size", 100))) / 100f;
            JSONObject w = last.get("weather");
            if (w != null && w.optBoolean("on") && w.has("temp")) nightClock.temp = Math.round(w.optDouble("temp")) + "°";
            root.addView(nightClock, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else if (!clock && nightClock != null) {
            root.removeView(nightClock);
            nightClock = null;
        }
        if (preview) main.postDelayed(deskTick, deskPreviewUntil - now + 50);
        else if (away && !clock) main.postDelayed(deskTick, Math.max(1000, (gone < dimMs ? dimMs : clockMs) - gone + 200));
    }

    // ---------------------------------------------------------------- Bildirim Merkezi

    private View banner;

    /** A notification while no list is on the page: a themed strip slides down from the top for 4 seconds. */
    private void notifyBanner(final JSONObject m) {
        for (Widgets.Widget w : widgets) if (w instanceof NotifyWidget) return;
        JSONObject list = last.get("notifylist");
        if (list != null && (!list.optBoolean("toast", true) || list.optBoolean("quiet"))) return;
        if (banner != null) root.removeView(banner);
        final View b = new NotifyWidget.Banner(this, m);
        banner = b;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(64), Gravity.TOP);
        int side = Ui.dp(12);
        lp.setMargins(side, Ui.dp(8), side, 0);
        root.addView(b, lp);
        b.setTranslationY(-Ui.dp(90));
        b.animate().translationY(0).setDuration(240).start();
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { send("notif", "a", "open", "id", m.optLong("id")); hideBanner(b); }
        });
        main.postDelayed(new Runnable() { @Override public void run() { hideBanner(b); } }, 4000);
    }

    private void hideBanner(final View b) {
        if (b.getParent() == null) return;
        b.animate().translationY(-Ui.dp(90)).setDuration(200).withEndAction(new Runnable() {
            @Override public void run() { root.removeView(b); if (banner == b) banner = null; }
        }).start();
    }

    // ---------------------------------------------------------------- Çalışma Modu

    private WorkPanel.Switch workSwitch;
    private WorkPanel workPanel;
    /** The program whose panel was closed with the ×: it stays closed while that program stays in front. */
    private String workClosed = "";
    private final Runnable workHide = new Runnable() { @Override public void run() { workPanelOut(); } };

    private void workShow(JSONObject m) {
        if (workSwitch != null) {
            workSwitch.setVisibility(m != null && m.optBoolean("bar") ? View.VISIBLE : View.GONE);
            workSwitch.on = m != null && m.optBoolean("on");
            workSwitch.invalidate();
        }
        if (m == null || pageView == null) return;
        JSONObject icons = m.optJSONObject("icons");
        if (icons != null) {
            java.util.Iterator<String> names = icons.keys();
            while (names.hasNext()) { String name = names.next(); Icons.put(name, icons.optString(name)); }
        }
        String app = m.isNull("app") ? "" : m.optString("app");
        if (!m.optBoolean("on")) { main.removeCallbacks(workHide); workPanelOut(); return; }
        if (app.length() == 0 && m.optBoolean("closed")) {
            // the program was closed on the PC: its keys go at once
            main.removeCallbacks(workHide);
            workClosed = "";
            workPanelOut();
            return;
        }
        if (app.length() == 0) {
            // the program went to the back: the panel waits a moment, so quick window changes do not make it flicker
            main.removeCallbacks(workHide);
            main.postDelayed(workHide, 2500);
            workClosed = "";
            return;
        }
        main.removeCallbacks(workHide);
        if (app.equals(workClosed)) return;
        workClosed = "";
        boolean fresh = workPanel == null;
        if (fresh) {
            workPanel = new WorkPanel(this, this, new WorkPanel.Actions() {
                @Override public void close(boolean never) {
                    final String a = workPanel == null ? "" : workPanel.app;
                    workClosed = a;
                    workPanelOut();
                    if (!never) return;
                    confirm = new ConnectUi.Confirm(MainActivity.this, "Bir Daha Gösterilmesin Mi?", "Bu program öne gelince kısayol paneli açılmaz. PC'deki ayarlardan geri açabilirsin.",
                            "Vazgeç", "Gösterme", new ConnectUi.Answer() {
                        @Override public void yes() { closeConfirm(); send("work", "a", "never", "app", a); }
                        @Override public void no() { closeConfirm(); }
                    });
                    root.addView(confirm, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                }
            });
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
            int side = Ui.dp(12);
            lp.setMargins(side, Ui.dp(60), side, side);
            root.addView(workPanel, lp);
        }
        if (fresh || !app.equals(workPanel.app)) workPanel.set(m);
        if (fresh) {
            // slides up from the bottom edge over the page
            workPanel.setTranslationY(root.getHeight() > 0 ? root.getHeight() : Ui.dp(600));
            workPanel.animate().translationY(0).setDuration(280).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
    }

    private void workPanelOut() {
        final WorkPanel v = workPanel;
        workPanel = null;
        if (v == null) return;
        v.animate().translationY(v.getHeight() + Ui.dp(24)).setDuration(220).withEndAction(new Runnable() {
            @Override public void run() { root.removeView(v); }
        }).start();
    }

    private void showWelcome(String title, boolean hold, JSONArray lines) {
        if (lines == null || lines.length() == 0 || pageView == null) return;
        java.util.List<String> list = new java.util.ArrayList<>();
        for (int i = 0; i < lines.length(); i++) list.add(lines.optString(i));
        if (welcomeView != null) root.removeView(welcomeView);
        welcomeView = new Desk.Welcome(this, title, hold, list, new Runnable() { @Override public void run() {
            final View v = welcomeView;
            welcomeView = null;
            if (v != null) main.post(new Runnable() { @Override public void run() { root.removeView(v); } });
        }});
        root.addView(welcomeView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    // ---------------------------------------------------------------- Ekran Koruma

    private int shiftIdx;
    private float sensorBright = -1;
    private android.hardware.SensorManager sensors;
    private ScreenCare.Refresh refreshView;
    private int refreshedDay = -1;

    private final android.hardware.SensorEventListener light = new android.hardware.SensorEventListener() {
        @Override public void onSensorChanged(android.hardware.SensorEvent e) {
            float b = ScreenCare.byLux(e.values[0]);
            // follow slowly (no flicker when a hand passes over the sensor), apply only clear changes
            sensorBright = sensorBright < 0 ? b : sensorBright * 0.8f + b * 0.2f;
            float cur = getWindow().getAttributes().screenBrightness;
            if (cur < 0 || Math.abs(cur - sensorBright) > 0.04f) applyNight();
        }
        @Override public void onAccuracyChanged(android.hardware.Sensor s, int a) { }
    };

    /** Starts or stops what the screen care settings ask for: the pixel shift and the light sensor. */
    private void applyCare() {
        JSONObject care = look.optJSONObject("care");
        main.removeCallbacks(shiftTick);
        if (care == null || care.optBoolean("shift", true)) main.postDelayed(shiftTick, shiftEvery());
        else { shiftIdx = 0; moveContent(false); }
        if (sensors == null) sensors = (android.hardware.SensorManager) getSystemService(SENSOR_SERVICE);
        android.hardware.Sensor s = sensors == null ? null : sensors.getDefaultSensor(android.hardware.Sensor.TYPE_LIGHT);
        if (sensors != null) sensors.unregisterListener(light);
        if (s != null && care != null && "sensor".equals(care.optString("bright"))) sensors.registerListener(light, s, android.hardware.SensorManager.SENSOR_DELAY_NORMAL);
        else sensorBright = -1;
    }

    private long shiftEvery() {
        JSONObject care = look.optJSONObject("care");
        return Math.max(1, care == null ? 3 : care.optInt("shiftMin", 3)) * 60_000L;
    }

    private final Runnable shiftTick = new Runnable() {
        @Override public void run() {
            shiftIdx = (shiftIdx + 1) % ScreenCare.LOOP.length;
            moveContent(true);
            main.postDelayed(this, shiftEvery());
        }
    };

    /** Puts everything on the screen (but the wallpaper) at the loop's current position, gliding over 1 s. */
    private void moveContent(boolean glide) {
        if (root == null) return;
        float step = Ui.dp(1.5f);
        float dx = ScreenCare.LOOP[shiftIdx][0] * step, dy = ScreenCare.LOOP[shiftIdx][1] * step;
        for (int i = 0; i < root.getChildCount(); i++) {
            View v = root.getChildAt(i);
            if (v == wallView || v == refreshView || v == nightClock) continue;
            if (glide) v.animate().translationX(dx).translationY(dy).setDuration(1000).start();
            else { v.setTranslationX(dx); v.setTranslationY(dy); }
        }
    }

    /** Once a minute: the night refresh starts at its time (once a day, only on the dashboard). */
    private void checkRefresh() {
        JSONObject care = look.optJSONObject("care");
        if (care == null || !care.optBoolean("refresh") || refreshView != null || pageView == null) return;
        java.util.Calendar now = java.util.Calendar.getInstance();
        int m = now.get(java.util.Calendar.HOUR_OF_DAY) * 60 + now.get(java.util.Calendar.MINUTE);
        int day = now.get(java.util.Calendar.DAY_OF_YEAR);
        int at = hhmm(care.optString("refreshAt", "03:00"));
        if (day == refreshedDay || m < at || m > at + 2) return; // a 3-minute window: the minute tick may drift past one
        refreshedDay = day;
        refreshView = new ScreenCare.Refresh(this, new Runnable() { @Override public void run() { endRefresh(); } });
        root.addView(refreshView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void endRefresh() {
        final View v = refreshView;
        refreshView = null;
        if (v != null) main.post(new Runnable() { @Override public void run() { root.removeView(v); } });
    }

    /** Once a minute: the auto theme and the night dimming follow the clock. */
    private final Runnable minute = new Runnable() {
        @Override public void run() {
            if (pageView != null) {
                updateGreeting();
                applyNight();
                checkRefresh();
                if (wantLight() != themeLight) { lookKey = ""; applyLook(look); }
            }
            main.postDelayed(this, 60_000);
        }
    };

    private boolean tabsWaiting;

    private void drawTabs() {
        if (tabs == null) return;
        tabs.removeAllViews();
        int n = pages.length();
        boolean side = vertical();
        if (menu().equals("hidden") || (n <= 1 && !side)) return; // a sidebar always shows its page
        boolean iconOnly = "icon".equals(look.optString("tabs"));
        if (!side && !iconOnly) {
            // icon and name, but the row is full: icons only, so every page stays in reach without scrolling
            final View row = (View) tabs.getParent();
            int room = row == null ? 0 : row.getWidth();
            if (room == 0 && row != null && !tabsWaiting) {
                tabsWaiting = true;
                row.post(new Runnable() { @Override public void run() { tabsWaiting = false; if (row.getWidth() > 0) drawTabs(); } });
            } else if (room > 0 && n * Ui.dp(144) > room) iconOnly = true;
        }
        for (int i = 0; i < n; i++) {
            JSONObject p = pages.optJSONObject(i);
            Ui.Tile t = new Ui.Tile(this);
            t.label = p == null ? "" : p.optString("name");
            t.iconName = p == null ? null : p.optString("icon", null);
            t.inline = true;
            if (iconOnly) { t.label = ""; t.inline = false; }
            boolean on = i == page;
            if (Ui.skin != null && !Ui.light) {
                // styled looks: the open page in the style's gradient
                t.color = on ? Ui.skin.tabFrom : side ? 0x00000000 : Ui.PANEL2;
                t.gradientTo = on ? Ui.skin.tabTo : 0;
                t.ink = on ? 0xFFFFFFFF : side ? Ui.MUTED : Ui.TEXT;
            } else {
                // the open page in a dark shade of the accent colour, its icon in the accent itself
                t.color = on ? Ui.mix(Ui.PANEL2 | 0xFF000000, Ui.accent, 0.28f) : side ? 0x00000000 : Ui.PANEL2;
                t.ink = on ? Ui.mix(Ui.TEXT, Ui.accent, 0.35f) : side ? Ui.MUTED : Ui.TEXT;
            }
            final int index = i;
            t.onPress(new Ui.Press() {
                @Override public void onPress(Ui.Tile tile) { showPage(index, index > page ? 1 : -1); }
            });
            if (side) {
                t.alignLeft = !iconOnly;
                t.radiusDp = 14;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(iconOnly ? 54 : 50));
                lp.bottomMargin = Ui.dp(6);
                tabs.addView(t, lp);
            } else {
                t.radiusDp = 20;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(iconOnly ? 56 : 136), ViewGroup.LayoutParams.MATCH_PARENT);
                lp.rightMargin = Ui.dp(8);
                tabs.addView(t, lp);
            }
        }
    }

    /** Opens a page; the old one slides out and the new one in from the side of the swipe (1 = from the right). */
    private void showPage(final int index, final int direction) {
        if (index == page || pageView == null) { if (pageView != null) pageView.animate().translationX(0).setDuration(150).start(); return; }
        page = index;
        getSharedPreferences("deck", MODE_PRIVATE).edit().putInt("page", page).apply();
        drawTabs();
        toastPage();
        final float w = Math.max(1, pageView.getWidth());
        pageView.animate().translationX(-direction * w * 0.5f).alpha(0f).setDuration(110).withLayer().setListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) {
                pageView.animate().setListener(null);
                buildPage();
                pageView.setTranslationX(direction * w * 0.5f);
                pageView.animate().translationX(0).alpha(1f).setDuration(160).withLayer().start();
            }
        }).start();
    }

    /** Each widget on the page and its spec without the position: an unchanged widget is kept on a layout update. */
    private final java.util.Map<Widgets.Widget, String> widgetKeys = new java.util.HashMap<>();

    private static String specKey(JSONObject spec) {
        try {
            JSONObject k = new JSONObject(spec.toString());
            k.remove("x");
            k.remove("y");
            return k.toString();
        } catch (Exception e) { return spec.toString(); }
    }

    private void buildPage() { buildPage(false); }

    /**
     * Builds only the visible page (old tablets have little memory), then fills it from the last messages. With
     * {@code keep} (an edit from the settings page) widgets whose settings and size did not change stay as they are and
     * only move if needed; only new or changed ones are made and filled. Rebuilding every widget on each edit froze
     * old tablets for a moment, which showed as a jump in the delay (ms).
     */
    private void buildPage(boolean keep) {
        if (pageView == null) return;
        java.util.Map<String, java.util.List<Widgets.Widget>> old = new java.util.HashMap<>();
        if (keep && pageView.cols == cols && pageView.rows == rows)
            for (Widgets.Widget w : widgets) {
                String k = widgetKeys.get(w);
                if (k == null || w.getParent() != pageView) continue; // a rebuilt dashboard has a new page view
                java.util.List<Widgets.Widget> l = old.get(k);
                if (l == null) old.put(k, l = new java.util.ArrayList<>());
                l.add(w);
            }
        java.util.List<Widgets.Widget> before = new java.util.ArrayList<>(widgets);
        widgets.clear();
        widgetKeys.clear();
        pageView.cols = cols;
        pageView.rows = rows;
        if (page >= pages.length()) page = 0;
        JSONObject p = pages.length() == 0 ? null : pages.optJSONObject(page);
        JSONArray list = p == null ? null : p.optJSONArray("widgets");
        java.util.List<Widgets.Widget> fresh = new java.util.ArrayList<>();
        java.util.Set<Widgets.Widget> kept = new java.util.HashSet<>();
        java.util.List<Object[]> placed = new java.util.ArrayList<>();
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject spec = list.optJSONObject(i);
            if (spec == null) continue;
            String key = specKey(spec);
            java.util.List<Widgets.Widget> same = old.get(key);
            Widgets.Widget w = same != null && !same.isEmpty() ? same.remove(0) : null;
            if (w == null) { w = Widgets.create(this, spec); fresh.add(w); } else kept.add(w);
            placed.add(new Object[] {w, new Ui.PageView.Cell(spec.optInt("x"), spec.optInt("y"), spec.optInt("w", 1), spec.optInt("h", 1))});
            widgets.add(w);
            widgetKeys.put(w, key);
        }
        for (Widgets.Widget w : before) if (!kept.contains(w) && w.getParent() == pageView) pageView.removeView(w);
        for (Object[] o : placed) {
            Widgets.Widget w = (Widgets.Widget) o[0];
            Ui.PageView.Cell cell = (Ui.PageView.Cell) o[1];
            if (kept.contains(w)) {
                Ui.PageView.Cell now = (Ui.PageView.Cell) w.getLayoutParams();
                if (now == null || now.x != cell.x || now.y != cell.y) w.setLayoutParams(cell);
            } else pageView.addView(w, cell);
        }
        // kept widgets get the new layout message only (it carries the shortcut list); new ones every last message
        JSONObject lay = last.get("layout");
        if (lay != null && shortcutsChanged) for (Widgets.Widget w : kept) w.update("layout", lay);
        for (String type : new String[] {"layout", "sys", "media", "quota", "weather", "running", "obs", "discord", "games", "mixicons", "mixer", "mic", "airplane", "procs", "onair", "football", "ai", "f1", "todo", "netq", "lyrics", "market", "usageicons", "usage", "notifyicons", "notifylist", "mail", "agents"}) {
            JSONObject m = last.get(type);
            if (m != null) for (Widgets.Widget w : fresh) w.update(type, m);
        }
        workShow(last.get("workmode")); // the panel comes back over a rebuilt page
    }

    // ---------------------------------------------------------------- messages from the PC

    // ---------------------------------------------------------------- diagnostics: crashes and slow messages to the PC log

    /** A crash is written to a file before the app dies; the next connection sends it to the PC's log. */
    private void catchCrashes() {
        final Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        final java.io.File f = new java.io.File(getFilesDir(), "crash.txt");
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread t, Throwable e) {
                try {
                    java.io.StringWriter w = new java.io.StringWriter();
                    e.printStackTrace(new java.io.PrintWriter(w));
                    String text = w.toString();
                    java.io.FileOutputStream o = new java.io.FileOutputStream(f);
                    o.write(text.substring(0, Math.min(text.length(), 6000)).getBytes("UTF-8"));
                    o.close();
                } catch (Throwable ignored) { }
                if (old != null) old.uncaughtException(t, e);
            }
        });
    }

    private void sendCrash() {
        java.io.File f = new java.io.File(getFilesDir(), "crash.txt");
        if (!f.exists()) return;
        try {
            byte[] b = new byte[(int) Math.min(f.length(), 6000)];
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            int n = in.read(b);
            in.close();
            if (n > 0) send("diag", "kind", "crash", "text", new String(b, 0, n, "UTF-8"));
        } catch (Throwable ignored) { }
        f.delete();
    }

    private long slowSentAt;

    /** Every message's work on the main thread is timed; one that holds it 150 ms or more is told to the PC. */
    @Override public void onMessage(String type, JSONObject m) {
        long t0 = android.os.SystemClock.uptimeMillis();
        handleMessage(type, m);
        long ms = android.os.SystemClock.uptimeMillis() - t0;
        if (ms >= 150 && t0 - slowSentAt > 1000) {
            slowSentAt = t0;
            send("diag", "kind", "slow", "text", type + " " + ms + " ms, " + widgets.size() + " widgets");
        }
    }

    /** "layout" messages that come close together (a widget being resized) are applied once, the last one. */
    private JSONObject pendingLayout;
    private final Runnable applyLayout = new Runnable() {
        @Override public void run() {
            JSONObject m = pendingLayout;
            pendingLayout = null;
            if (m == null || pageView == null) return;
            long t0 = android.os.SystemClock.uptimeMillis();
            JSONArray sc = m.optJSONArray("shortcuts");
            String scKey = sc == null ? "" : sc.toString();
            shortcutsChanged = !scKey.equals(shortcutsKey);
            shortcutsKey = scKey;
            if (!applyPages(m) && shortcutsChanged) for (Widgets.Widget w : widgets) w.update("layout", m);
            long ms = android.os.SystemClock.uptimeMillis() - t0;
            if (ms >= 150 && t0 - slowSentAt > 1000) {
                slowSentAt = t0;
                send("diag", "kind", "slow", "text", "layout apply " + ms + " ms, " + widgets.size() + " widgets");
            }
        }
    };

    private void handleMessage(String type, JSONObject m) {
        if (pageView == null) return;
        switch (type) {
            case "hello":
                sendCrash();
                AppUpdate.reconnected();
                main.post(devInfo);
                pcLabel = m.optString("name", pcLabel);
                agentVersion = m.optString("ver", "");
                repo = m.optString("repo", repo);
                if (!pcLabel.equals(pairing.name)) { pairing.name = pcLabel; pairing.save(this); }
                followPcClock(m);
                int accent = Ui.parseColor(m.optString("accent"), Ui.userAccent);
                if (accent != Ui.userAccent) {
                    Ui.userAccent = accent;
                    Ui.style(Ui.skin == null ? "classic" : Ui.skin.name); // the accent counts only in Classic
                    Ui.theme(Ui.light);
                    buildDashboard();
                }
                updateHeader();
                return;
            case "apk":
                AppUpdate.offer(this, m.optString("ver", ""), m.optLong("size", 0));
                return;
            case "look":
                applyLook(m);
                return;
            case "shotmode":
                shotMode = m.optBoolean("on");
                deskPreviewUntil = 0;
                deskCheck();
                return;
            case "gopage":
                // the settings page's screenshot run: open a page
                if (pages != null && m.optInt("i") >= 0 && m.optInt("i") < pages.length()) showPage(m.optInt("i"), m.optInt("i") > page ? 1 : -1);
                return;
            case "shot":
                // the screen as it is drawn, as a JPEG for the PC (project pictures, nothing kept on the tablet)
                try {
                    Bitmap shot = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
                    root.draw(new android.graphics.Canvas(shot));
                    java.io.ByteArrayOutputStream jpg = new java.io.ByteArrayOutputStream();
                    shot.compress(Bitmap.CompressFormat.JPEG, 92, jpg);
                    shot.recycle();
                    send("shot", "name", m.optString("name"), "data", Base64.encodeToString(jpg.toByteArray(), Base64.NO_WRAP));
                } catch (Throwable e) { send("diag", "kind", "shot", "text", String.valueOf(e)); }
                return;
            case "deskpreview":
                // a fresh clock, so a design or size just changed shows
                if (nightClock != null) { root.removeView(nightClock); nightClock = null; }
                deskPreviewUntil = android.os.SystemClock.uptimeMillis() + Math.max(1000, Math.min(15000, m.optLong("ms", 6000)));
                deskCheck();
                return;
            case "wallpaper":
                try {
                    byte[] wb = Base64.decode(m.optString("data"), Base64.DEFAULT);
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inPreferredConfig = Bitmap.Config.RGB_565; // half the memory, no visible difference on a blurred picture
                    Bitmap b = BitmapFactory.decodeByteArray(wb, 0, wb.length, o);
                    if (b != null) { wallpaper = b; lookKey = ""; applyLook(look); }
                } catch (Throwable ignored) { }
                return;
            case "font":
                try {
                    String fam = m.optString("family");
                    boolean changed = saveFont(fontFile(fam, "400"), Base64.decode(m.optString("regular"), Base64.DEFAULT));
                    changed |= saveFont(fontFile(fam, "700"), Base64.decode(m.optString("bold"), Base64.DEFAULT));
                    if (changed && fam.equals(fontFamily)) { loadFont(); lookKey = ""; applyLook(look); }
                } catch (Throwable ignored) { }
                return;
            case "ack":
                Ui.Tile t = pending.remove(m.optInt("n"));
                if (t != null) t.flash(m.optBoolean("ok"));
                return;
            case "art":
                try {
                    byte[] bytes = Base64.decode(m.optString("data"), Base64.DEFAULT);
                    Bitmap b = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                    if (b != null) arts.put(m.optString("id"), b);
                } catch (Exception ignored) { }
                JSONObject media = last.get("media");
                if (media != null) for (Widgets.Widget w : widgets) w.update("media", media);
                return;
            case "updcheck":
                if (about != null) {
                    String err = m.optString("error", "");
                    if (AppUpdate.pending() != null) { about.status("Tablet için v" + AppUpdate.pending() + " hazır", false); showUpdatePopup(); }
                    else if (m.optBoolean("available")) about.status("Yeni sürüm hazır: v" + m.optString("latest") + " · PC'de Güncelle'ye bas", false);
                    else if (err.length() > 0 && !"null".equals(err)) about.status("Denetlenemedi: " + err, false);
                    else about.status("Revive Deck güncel", false);
                }
                return;
            case "photo":
                // a picture for one photo frame: handed over, never kept here (it can be a few hundred KB)
                for (Widgets.Widget w : widgets) w.update("photo", m);
                return;
            case "viz":
                // the music's bands, ~20 times a second: straight to the music cards
                MediaWidget.bands(m.optString("b"));
                for (Widgets.Widget w : widgets) if (w instanceof MediaWidget) ((MediaWidget) w).onBands();
                return;
            case "flogo":
                FootballWidget.putLogo(m);
                for (Widgets.Widget w : widgets) w.update("flogo", m);
                return;
            case "cover":
                try {
                    byte[] bytes = Base64.decode(m.optString("data"), Base64.DEFAULT);
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inPreferredConfig = Bitmap.Config.RGB_565; // half the memory; old tablets have little
                    Bitmap cover = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
                    if (cover != null) covers.put(m.optString("id"), cover);
                } catch (Exception ignored) { }
                for (Widgets.Widget w : widgets) w.update("cover", m);
                return;
            case "layout":
                JSONObject icons = m.optJSONObject("icons");
                if (icons != null) {
                    java.util.Iterator<String> names = icons.keys();
                    while (names.hasNext()) { String name = names.next(); Icons.put(name, icons.optString(name)); }
                }
                // the PC leaves the shortcut list out when this tablet already has it: keep the one we have
                JSONObject prevLayout = last.get("layout");
                if (!m.has("shortcuts") && prevLayout != null && prevLayout.has("shortcuts"))
                    try { m.put("shortcuts", prevLayout.opt("shortcuts")); } catch (Exception ignored) { }
                last.put("layout", m);
                // applied a moment later, once: a resize sends one message per grid step
                boolean first = pendingLayout == null;
                pendingLayout = m;
                if (first) main.postDelayed(applyLayout, 250);
                return; // the widgets get what they need there; replaying "layout" to all would redraw every shortcut icon
            case "presence":
                deskState = m.optString("state", "present");
                deskAwayAt = android.os.SystemClock.uptimeMillis() - m.optLong("ago");
                deskCheck();
                return;
            case "workmode":
                last.put("workmode", m);
                workShow(m);
                return;
            case "notifyicons":
                last.put(type, m);
                NotifyWidget.putIcons(m);
                break;
            case "notifylist":
                last.put(type, m);
                JSONObject ni = m.optJSONObject("icons");
                if (ni != null) { java.util.Iterator<String> it = ni.keys(); while (it.hasNext()) { String k = it.next(); Icons.put(k, ni.optString(k)); } }
                break;
            case "notify":
                notifyBanner(m);
                break;
            case "vault":
            case "vaultpw":
                // never kept for replay: a password or an open list stays only in the card that asked
                for (Widgets.Widget w : widgets) w.update(type, m);
                return;
            case "agentdone":
                // a Claude Code session finished: one buzz wherever the tablet is
                if (Ui.haptics) root.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                break;
            case "mail":
                last.put(type, m);
                JSONObject mi = m.optJSONObject("icons");
                if (mi != null) { java.util.Iterator<String> it = mi.keys(); while (it.hasNext()) { String k = it.next(); Icons.put(k, mi.optString(k)); } }
                break;
            case "workerr":
                if (workPanel != null) workPanel.error(m.optString("text"));
                else Toast.makeText(this, m.optString("text"), Toast.LENGTH_LONG).show();
                return;
            case "welcome":
                showWelcome(m.optString("title", "Sen Yokken"), m.optBoolean("hold"), m.optJSONArray("lines"));
                return;
            default:
                last.put(type, m);
                if ("sys".equals(type)) MoreWidgets.History.add(m);
                break;
        }
        for (Widgets.Widget w : widgets) w.update(type, m);
    }

    /** New pages or grid from the PC: rebuild; a change to the shortcut list alone only refreshes the widgets. */
    /** The shortcut list as last received, and whether the last layout message changed it. */
    private String shortcutsKey = "";
    private boolean shortcutsChanged = true;

    private boolean applyPages(JSONObject m) {
        if (!selectLayout(m)) return false;
        drawTabs();
        buildPage(true);
        return true;
    }

    /**
     * Picks the sideways or the upright pages for how the tablet is held. With an upright layout the tablet may turn
     * freely; without one it stays sideways, as before. True when the pages to show changed.
     */
    private boolean selectLayout(JSONObject m) {
        JSONObject upright = m.optJSONObject("portrait");
        int want = upright != null
                ? (Build.VERSION.SDK_INT >= 18 ? 13 /* FULL_USER: turns, but obeys the rotation lock */ : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR)
                : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
        if (getRequestedOrientation() != want) setRequestedOrientation(want);
        boolean tall = getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
        JSONObject src = upright != null && tall ? upright : m;
        JSONArray p = src.optJSONArray("pages");
        JSONObject g = src.optJSONObject("grid");
        String key = (src == upright ? "P" : "L") + (p == null ? "" : p.toString()) + "|" + (g == null ? "" : g.toString());
        if (key.equals(pagesKey)) return false;
        boolean turned = pagesKey.length() > 0 && pagesKey.charAt(0) != key.charAt(0);
        pagesKey = key;
        pages = p == null ? new JSONArray() : p;
        if (g != null) { cols = Math.max(1, g.optInt("cols", 8)); rows = Math.max(1, g.optInt("rows", 5)); }
        if (turned) page = Math.min(page, Math.max(0, pages.length() - 1)); // same page number after a turn, if there is one
        if (page >= pages.length()) page = 0;
        return true;
    }

    // ---------------------------------------------------------------- connection

    /** How long the PC may stay unreachable before the pairing screen opens, so another PC can be chosen. */
    private static final long GIVE_UP_MS = 35_000;
    private boolean giveUpArmed;
    // the pairing screen shows because the PC was unreachable; the old pairing is kept and still retried behind it
    private boolean lostToPairing;

    private final Runnable giveUp = new Runnable() {
        @Override public void run() {
            giveUpArmed = false;
            if (client == null || client.state() == DeckClient.ONLINE || pageView == null) return;
            lostToPairing = true;
            hideOverlay(false);
            showPairing();
        }
    };

    // ---- the reconnect overlay: shown 1.5 s after a drop (short blips stay invisible), until the tablet gives up
    private ConnectUi.PlugButton plugBtn;
    private ConnectUi.Overlay overlay;
    private ConnectUi.Confirm confirm;
    private long droppedAt;

    private final Runnable showOverlay = new Runnable() {
        @Override public void run() {
            if (client == null || client.state() == DeckClient.ONLINE || pageView == null || overlay != null) return;
            overlay = new ConnectUi.Overlay(MainActivity.this, droppedAt, GIVE_UP_MS, new ConnectUi.Retry() {
                @Override public void now() { if (client != null) client.reconnectNow(); }
                @Override public void toConnectScreen() { main.removeCallbacks(giveUp); giveUp.run(); }
            });
            overlay.attempts = Math.max(1, client.attempts());
            overlay.setAlpha(0f);
            root.addView(overlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            overlay.animate().alpha(1f).setDuration(220).start();
        }
    };

    /** Removes the overlay: at once, or (connected again) after the plug went in, fading out. */
    private void hideOverlay(boolean joined) {
        main.removeCallbacks(showOverlay);
        final ConnectUi.Overlay o = overlay;
        overlay = null;
        if (o == null) return;
        if (!joined) { root.removeView(o); return; }
        o.joinedAt = android.os.SystemClock.uptimeMillis();
        o.animate().alpha(0f).setStartDelay(450).setDuration(260).withEndAction(new Runnable() {
            @Override public void run() { root.removeView(o); }
        }).start();
    }

    /** The plug button: "disconnect?" in the style's own card. */
    private void askDisconnect() {
        if (confirm != null || client == null) return;
        if (Ui.haptics) root.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
        confirm = new ConnectUi.Confirm(this, "Bağlantı Kesilsin Mi?", "Bağlantı ekranında başka bir bilgisayar seçebilirsin.",
                "Vazgeç", "Bağlantıyı Kes", new ConnectUi.Answer() {
            @Override public void yes() { closeConfirm(); disconnect(); }
            @Override public void no() { closeConfirm(); }
        });
        root.addView(confirm, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void closeConfirm() {
        if (confirm != null) root.removeView(confirm);
        confirm = null;
    }

    /** Pulls the plug: the button animates apart, then the connection stops and the connection screen opens. */
    private void disconnect() {
        if (plugBtn != null) plugBtn.set(false);
        main.postDelayed(new Runnable() {
            @Override public void run() {
                if (client != null) client.stop();
                client = null;
                main.removeCallbacks(giveUp);
                giveUpArmed = false;
                lostToPairing = false;
                hideOverlay(false);
                // the pairing stays (it is listed on the connection screen); only reconnecting stops, also after a restart
                getSharedPreferences("deck", MODE_PRIVATE).edit().putBoolean("paused", true).apply();
                showPairing();
            }
        }, 380);
    }

    @Override public void onState(int state) {
        if (overlay != null && client != null) overlay.attempts = Math.max(1, client.attempts());
        if (state == DeckClient.ONLINE) {
            hideOverlay(true);
            main.removeCallbacks(giveUp);
            giveUpArmed = false;
            if (lostToPairing) {
                // the old PC is back while the pairing screen shows: return to its dashboard
                lostToPairing = false;
                buildDashboard();
                showDeckClock();
            }
        } else if (!giveUpArmed && !lostToPairing) {
            giveUpArmed = true;
            droppedAt = android.os.SystemClock.uptimeMillis();
            main.postDelayed(giveUp, GIVE_UP_MS);
            main.postDelayed(showOverlay, 1500);
        }
        deskCheck();
        updateHeader();
    }

    @Override public void onRtt(int ms) { rtt = ms; updateHeader(); }

    @Override public void onAddressChanged(Net.Pairing p) { p.save(this); }

    @Override public void onUnauthorized() {
        // The PC removed this tablet: pair again.
        Net.Pairing.clear(this);
        client = null;
        lostToPairing = false;
        showPairing();
    }

    private void updateHeader() {
        if (pcName == null || client == null || pageView == null) return;
        int s = client.state();
        if (s == DeckClient.OFFLINE) {
            pcName.setText(R.string.no_pc);
            pcName.setTextColor(DOT_OFFLINE);
        } else {
            pcName.setText(pcLabel);
            pcName.setTextColor(Ui.TEXT);
        }
        if (plugBtn != null) plugBtn.set(s == DeckClient.ONLINE);
        main.removeCallbacks(blink);
        if (s == DeckClient.CONNECTING) { blinkOn = true; blink.run(); }
        else statusDot.setBackgroundDrawable(Ui.round(s == DeckClient.ONLINE ? DOT_ONLINE : DOT_OFFLINE, 5));
        if (s == DeckClient.ONLINE) status.setText(rtt >= 0 ? rtt + " ms" : getString(R.string.state_online));
        else status.setText(s == DeckClient.CONNECTING ? getString(R.string.state_connecting) : "");
        status.setTextColor(s == DeckClient.ONLINE && rtt >= 0 ? Ui.rttColor(rtt) : Ui.MUTED);
        fillSettings();
        // small and quiet: this app's version, and the PC's when they differ
        String mine = appVersion();
        boolean differs = agentVersion.length() > 0 && !agentVersion.equals(mine);
        versionText.setText(differs ? "v" + mine + " · PC v" + agentVersion : "v" + mine);
        versionText.setTextColor(differs ? Ui.WARN : Ui.MUTED);
    }

    private UpdateUi.About about;

    /** About Revive Deck: the name, the versions, "check for updates" and the GitHub page. */
    private void showAbout() {
        if (about != null && about.getParent() != null) return;
        if (Ui.haptics) root.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
        about = new UpdateUi.About(this, appVersion(), agentVersion, repo.contains("/"), new UpdateUi.AboutActions() {
            @Override public void checkUpdates() {
                if (client == null || client.state() != DeckClient.ONLINE) { about.status("Bilgisayara bağlı değil", false); return; }
                about.status("GitHub'a soruluyor…", true);
                send("updcheck");
            }
            @Override public void openGitHub() {
                try {
                    startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/" + repo)));
                } catch (Exception e) { about.status("Tarayıcı açılamadı", false); }
            }
            @Override public void closeAbout() {
                if (about != null && about.getParent() != null) root.removeView(about);
                about = null;
            }
        });
        root.addView(about, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** [logo]: the logo in the accent colour, as on the PC's settings page; the name and version are in About. */
    private LinearLayout brandRow(boolean sidebar, boolean logoOnly) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(logoOnly ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
        Ui.Logo logo = new Ui.Logo(this);
        int size = Ui.dp(sidebar ? 34 : 30);
        r.addView(logo, new LinearLayout.LayoutParams(size, size));
        versionText = text(10, Ui.MUTED, false); // the version is never shown here: it is in About
        // the name beside the logo where there is room: a side menu with icons and names, or a top / bottom bar with
        // icons only; a narrow icon bar and a top bar full of page names keep the logo alone
        boolean iconTabs = "icon".equals(look.optString("tabs"));
        boolean named = !logoOnly && (sidebar ? !iconTabs : iconTabs);
        if (named) {
            TextView name = text(sidebar ? 16 : 15, Ui.TEXT, true);
            name.setText(R.string.app_name);
            name.setSingleLine(true);
            name.setPadding(Ui.dp(10), 0, 0, 0);
            r.addView(name);
        }
        // one tap on the logo (or the name): About, with the version and the update check
        r.setClickable(true);
        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAbout(); }
        });
        return r;
    }


    /**
     * The PC's time zone and clock. Old Android versions carry old time-zone rules (Turkey has been UTC+3 all year
     * since 2016, Android 4 still thinks UTC+2 in winter), and an old tablet's clock may run wrong: the app shows the
     * PC's local time instead, by using a fixed zone with the PC's offset (plus the clock difference, if over a minute).
     */
    private void followPcClock(JSONObject m) {
        if (!m.has("tz")) return;
        long offset = m.optInt("tz") * 60000L;
        long skew = m.optLong("now") - System.currentTimeMillis();
        if (m.optLong("now") > 0 && Math.abs(skew) > 60000) offset += Math.round(skew / 60000.0) * 60000L;
        java.util.TimeZone current = java.util.TimeZone.getDefault();
        if (current.getOffset(System.currentTimeMillis()) == offset) return;
        int min = (int) (offset / 60000);
        String id = String.format(java.util.Locale.US, "GMT%s%02d:%02d", min < 0 ? "-" : "+", Math.abs(min) / 60, Math.abs(min) % 60);
        java.util.TimeZone.setDefault(new java.util.SimpleTimeZone((int) offset, id));
        updateGreeting();
    }

    /** Orange, on and off twice a second, while (re)connecting. */
    private final Runnable blink = new Runnable() {
        @Override public void run() {
            if (statusDot == null) return;
            statusDot.setBackgroundDrawable(Ui.round(blinkOn ? DOT_CONNECTING : 0x33FF9F1C, 5));
            blinkOn = !blinkOn;
            main.postDelayed(this, 500);
        }
    };

    private String appVersion() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Exception e) { return "?"; }
    }

    private long lastTouch, lastTurn;

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        lastTouch = android.os.SystemClock.uptimeMillis();
        if (refreshView != null) { endRefresh(); return true; } // a touch ends the night refresh at once
        if (nightClock != null || deskDimmed) { deskPreviewUntil = 0; deskCheck(); if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN && nightClock == null) return true; }
        return super.dispatchTouchEvent(e);
    }

    /**
     * Automatic page turning (Görünüm › Otomatik Sayfa Geçişi): the next page every N seconds, never under 15.
     * A touch postpones it by a whole period, and nothing turns while a popup is open.
     */
    private void autoTurn() {
        int every = look == null ? 0 : look.optInt("cycle", 0);
        if (every <= 0 || pages.length() < 2 || pageView == null) return;
        every = Math.max(15, every);
        if (about != null || (updatePopup != null && updatePopup.getParent() != null)) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (lastTurn == 0) lastTurn = now;
        if (now - Math.max(lastTurn, lastTouch) < every * 1000L) return;
        lastTurn = now;
        showPage((page + 1) % pages.length(), 1);
    }

    private final Runnable tickClock = new Runnable() {
        @Override public void run() {
            for (Widgets.Widget w : widgets) w.tick();
            autoTurn();
            long now = System.currentTimeMillis();
            main.postDelayed(this, 1000 - (now % 1000) + 5);
        }
    };

    // ================================================================== updates

    @Override public void updateAvailable(String ver, String mine, long size, boolean popup) {
        updateVer = ver;
        updateMine = mine;
        updateSize = size;
        if (updatePill == null) addUpdatePill();
        if (popup) showUpdatePopup();
    }

    private void addUpdatePill() {
        if (headerRow == null || updatePill != null) return;
        updatePill = new UpdateUi.Pill(this, this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.dp(10);
        int at = statusDot != null ? headerRow.indexOfChild(statusDot) : -1;
        headerRow.addView(updatePill, at < 0 ? headerRow.getChildCount() : at, lp);
    }

    private void showUpdatePopup() {
        if (updatePopup != null || updateVer == null) return;
        updatePopup = new UpdateUi.Popup(this, updateVer, updateMine, updateSize, this);
        root.addView(updatePopup, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    @Override public void updateNow() {
        showUpdatePopup(); // the popup shows the download's progress
        AppUpdate.start(this, pairing);
    }

    @Override public void updateClose() {
        AppUpdate.closed(this);
        if (updatePopup != null) { root.removeView(updatePopup); updatePopup = null; }
        if (updatePill == null) addUpdatePill();
    }

    @Override public void updateProgress(int percent) { if (updatePopup != null) updatePopup.progress(percent); }

    @Override public void updateFailed(String error) {
        showUpdatePopup();
        updatePopup.failed(error);
    }

    private ConnectUi.Settings settingsPopup;

    /** The settings icon at the end of the page menu: opens the popup with the PC and the connection. */
    private View settingsButton() {
        View v = new View(this) {
            private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas c) {
                float w = getWidth(), h = getHeight(), s = Math.min(Ui.dp(24), h * 0.6f);
                if (isPressed()) {
                    p.setColor(Ui.alpha(Ui.TEXT, 0.10f));
                    float r = Math.min(w, h) / 2;
                    c.drawRoundRect(new android.graphics.RectF(0, 0, w, h), r, r, p);
                }
                p.setColor(Ui.MUTED);
                Icons.draw(c, "settings", w / 2, h / 2, s, p);
            }
        };
        v.setClickable(true);
        v.setContentDescription("Ayarlar");
        v.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View b) {
                if (Ui.haptics) b.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                showSettings();
            }
        });
        return v;
    }

    private void showSettings() {
        if (settingsPopup != null) return;
        settingsPopup = new ConnectUi.Settings(this, new ConnectUi.Panel() {
            @Override public void disconnect() { closeSettings(); askDisconnect(); }
            @Override public void about() { closeSettings(); showAbout(); }
            @Override public void close() { closeSettings(); }
        });
        fillSettings();
        root.addView(settingsPopup, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void closeSettings() {
        if (settingsPopup != null) root.removeView(settingsPopup);
        settingsPopup = null;
    }

    /** The popup's texts from the connection's state; called again whenever it changes. */
    private void fillSettings() {
        if (settingsPopup == null || client == null) return;
        int s = client.state();
        settingsPopup.online = s == DeckClient.ONLINE;
        settingsPopup.pc = s == DeckClient.OFFLINE ? getString(R.string.no_pc) : pcLabel;
        settingsPopup.state = s == DeckClient.ONLINE ? "Bağlı" + (rtt >= 0 ? " · " + rtt + " ms" : "")
                : s == DeckClient.CONNECTING ? getString(R.string.state_connecting) : "Bağlı Değil";
        settingsPopup.stateColor = s == DeckClient.ONLINE ? (rtt >= 0 ? Ui.rttColor(rtt) : DOT_ONLINE) : s == DeckClient.CONNECTING ? DOT_CONNECTING : DOT_OFFLINE;
        settingsPopup.tablet = Net.deviceName() + (batteryLevel >= 0 ? " · %" + batteryLevel : "");
        settingsPopup.version = "v" + appVersion();
        settingsPopup.invalidate();
    }

    private void showMenu() {
        new AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK)
                .setTitle(pcLabel)
                .setItems(new CharSequence[] {"Bağlantıyı Kes", getString(R.string.menu_unpair), getString(R.string.menu_close)}, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == 0) askDisconnect();
                        else if (which == 1) confirmUnpair();
                    }
                })
                .show();
    }

    private void confirmUnpair() {
        new AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK)
                .setMessage(R.string.menu_unpair_confirm)
                .setPositiveButton(R.string.yes, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        if (client != null) client.stop();
                        client = null;
                        pageView = null;
                        Net.Pairing.clear(MainActivity.this);
                        lostToPairing = false;
                        showPairing();
                    }
                })
                .setNegativeButton(R.string.no, null)
                .show();
    }

    // ================================================================== pairing screen

    private String chosenHost;
    private int chosenPort = Net.DECK_PORT;
    private final List<View> foundRows = new ArrayList<>();

    private void showPairing() {
        main.removeCallbacks(tickClock);
        main.removeCallbacks(showOverlay);
        overlay = null;
        confirm = null;
        plugBtn = null;
        settingsPopup = null;
        nightClock = null;
        welcomeView = null;
        workPanel = null;
        deskDimmed = false;
        main.removeCallbacks(deskTick);
        pageView = null;
        widgets.clear();
        root.removeAllViews();
        about = null;
        chosenHost = null;
        askGen++;
        main.removeCallbacks(devInfo);

        ScrollView scroll = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(28);
        col.setPadding(pad, pad, pad, pad);
        scroll.addView(col);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.min(Ui.dp(560), getResources().getDisplayMetrics().widthPixels), ViewGroup.LayoutParams.MATCH_PARENT);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        root.addView(scroll, lp);

        TextView title = text(28, Ui.TEXT, true);
        title.setText(R.string.pair_title);
        col.addView(title);
        TextView sub = text(15, Ui.MUTED, false);
        sub.setText(lostToPairing ? getString(R.string.pair_lost, pcLabel) + "\n\n" + getString(R.string.pair_sub) : getString(R.string.pair_sub));
        sub.setPadding(0, Ui.dp(6), 0, Ui.dp(18));
        col.addView(sub);

        // PCs paired before: one tap connects again, no code needed
        java.util.List<Net.Pairing> known = Net.Pairing.known(this);
        if (!known.isEmpty()) {
            TextView kt = text(13, Ui.MUTED, true);
            kt.setText("Eşleşmiş Bilgisayarlar");
            kt.setPadding(0, 0, 0, Ui.dp(8));
            col.addView(kt);
            for (final Net.Pairing k : known) {
                final Ui.Tile row = new Ui.Tile(this);
                String nm = k.name != null && k.name.length() > 0 ? k.name : k.host;
                row.label = nm + "   " + k.host;
                row.color = Ui.PANEL2;
                row.radiusDp = 12;
                row.onPress(new Ui.Press() {
                    @Override public void onPress(Ui.Tile t) { pairing = k; k.save(MainActivity.this); startDeck(); }
                });
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(52));
                rl.bottomMargin = Ui.dp(8);
                col.addView(row, rl);
            }
            View sp = new View(this);
            col.addView(sp, new LinearLayout.LayoutParams(1, Ui.dp(14)));
        }

        final LinearLayout found = new LinearLayout(this);
        found.setOrientation(LinearLayout.VERTICAL);
        col.addView(found);
        final TextView searchInfo = text(14, Ui.MUTED, false);
        col.addView(searchInfo);

        final Ui.Tile again = new Ui.Tile(this);
        again.label = getString(R.string.pair_search);
        again.color = Ui.PANEL2;
        again.radiusDp = 12;
        LinearLayout.LayoutParams againLp = new LinearLayout.LayoutParams(Ui.dp(180), Ui.dp(48));
        againLp.topMargin = Ui.dp(8);
        col.addView(again, againLp);
        final Intent scan = scanIntent();
        if (scan != null) {
            final Ui.Tile qr = new Ui.Tile(this);
            qr.label = "QR Okut";
            qr.color = Ui.PANEL2;
            qr.radiusDp = 12;
            qr.onPress(new Ui.Press() { @Override public void onPress(Ui.Tile t) {
                try { startActivityForResult(scan, SCAN_QR); } catch (Exception e) { t.flash(false); }
            }});
            LinearLayout.LayoutParams qrLp = new LinearLayout.LayoutParams(Ui.dp(180), Ui.dp(48));
            qrLp.topMargin = Ui.dp(8);
            col.addView(qr, qrLp);
        }

        final EditText manual = input(getString(R.string.pair_manual_hint), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mLp.topMargin = Ui.dp(18);
        col.addView(manual, mLp);

        final EditText code = input(getString(R.string.pair_code_hint), InputType.TYPE_CLASS_NUMBER);
        code.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        code.setGravity(Gravity.CENTER);
        code.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(6)});
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.topMargin = Ui.dp(12);
        col.addView(code, cLp);

        final Ui.Tile go = new Ui.Tile(this);
        go.label = getString(R.string.pair_button);
        go.color = 0xFF0F5132;
        go.radiusDp = 14;
        LinearLayout.LayoutParams goLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(60));
        goLp.topMargin = Ui.dp(14);
        col.addView(go, goLp);

        final TextView result = text(15, Ui.TEXT, false);
        result.setPadding(0, Ui.dp(12), 0, 0);
        col.addView(result);
        TextView ver = text(11, 0xFF5D6878, false);
        ver.setText("Revive Deck v" + appVersion());
        ver.setPadding(0, Ui.dp(24), 0, 0);
        col.addView(ver);

        final Runnable search = new Runnable() {
            @Override public void run() {
                searchInfo.setText(R.string.pair_searching);
                found.removeAllViews();
                foundRows.clear();
                new Thread(new Runnable() { @Override public void run() {
                    final List<Net.Found> list = Net.discover(MainActivity.this);
                    main.post(new Runnable() { @Override public void run() {
                        searchInfo.setText(list.isEmpty() ? getString(R.string.pair_none) : "");
                        for (final Net.Found f : list) {
                            final Ui.Tile row = new Ui.Tile(MainActivity.this);
                            row.label = f.name + "   " + f.host + (f.fp.length() >= 8 ? "   · " + Net.shortFp(f.fp) : "");
                            row.color = Ui.PANEL2;
                            row.radiusDp = 12;
                            row.onPress(new Ui.Press() {
                                @Override public void onPress(Ui.Tile t) {
                                    chosenHost = f.host;
                                    chosenPort = f.port;
                                    manual.setText("");
                                    for (View v : foundRows) { ((Ui.Tile) v).color = Ui.PANEL2; v.invalidate(); }
                                    row.color = 0xFF1B3B2C;
                                    row.invalidate();
                                    askPc(f, result);
                                }
                            });
                            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(56));
                            rLp.bottomMargin = Ui.dp(8);
                            found.addView(row, rLp);
                            foundRows.add(row);
                        }
                        if (list.size() == 1) { chosenHost = list.get(0).host; chosenPort = list.get(0).port; ((Ui.Tile) foundRows.get(0)).color = 0xFF1B3B2C; }
                    }});
                }}).start();
            }
        };
        again.onPress(new Ui.Press() { @Override public void onPress(Ui.Tile t) { search.run(); } });

        final Runnable doPair = new Runnable() {
            @Override public void run() {
                String host = manual.getText().toString().trim();
                int port = Net.DECK_PORT;
                if (host.length() == 0) { host = chosenHost; port = chosenPort; }
                else if (host.contains(":")) {
                    try { port = Integer.parseInt(host.substring(host.indexOf(':') + 1)); } catch (Exception ignored) { }
                    host = host.substring(0, host.indexOf(':'));
                }
                final String c = code.getText().toString().trim();
                if (host == null || host.length() == 0) { result.setText(R.string.pair_pick_pc); return; }
                if (c.length() != 6) { code.requestFocus(); return; }
                askGen++;
                result.setText(R.string.pair_working);
                final String fHost = host;
                final int fPort = port;
                new Thread(new Runnable() { @Override public void run() {
                    try {
                        final Net.Pairing p = Net.pair(fHost, fPort, c);
                        p.save(MainActivity.this);
                        main.post(new Runnable() { @Override public void run() { pairing = p; startDeck(); }});
                    } catch (final Net.PairException e) {
                        main.post(new Runnable() { @Override public void run() {
                            int msg = "wrong-code".equals(e.reason) ? R.string.pair_wrong_code
                                    : "no-code".equals(e.reason) ? R.string.pair_no_code
                                    : "bad-proof".equals(e.reason) ? R.string.pair_bad_proof : R.string.pair_unreachable;
                            result.setText(msg);
                            go.flash(false);
                        }});
                    }
                }}).start();
            }
        };
        go.onPress(new Ui.Press() { @Override public void onPress(Ui.Tile t) { doPair.run(); } });
        code.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent event) { doPair.run(); return true; }
        });
        code.setImeOptions(EditorInfo.IME_ACTION_GO);
        search.run();
    }

    /** Tapped a PC in the list: asks it to pair and waits (up to 2 minutes) for "İzin Ver" there. */
    private void askPc(final Net.Found f, final TextView result) {
        final int gen = ++askGen;
        result.setText("Bilgisayara soruluyor…");
        new Thread(new Runnable() { @Override public void run() {
            String msg;
            try {
                final Net.Ask a = Net.ask(f.host, f.port);
                main.post(new Runnable() { @Override public void run() {
                    if (gen == askGen) result.setText("“" + f.name + "” bilgisayarında çıkan soruya İzin Ver de.\nParmak izi: " + Net.shortFp(a.fp)
                            + " (bilgisayarda da aynısı görünmeli). İstersen kodu da girebilirsin.");
                }});
                long end = android.os.SystemClock.uptimeMillis() + 125_000;
                while (gen == askGen && android.os.SystemClock.uptimeMillis() < end) {
                    try { Thread.sleep(1500); } catch (InterruptedException e) { return; }
                    if (gen != askGen) return;
                    final Net.Pairing p = Net.askResult(a);
                    if (p == null) continue;
                    p.save(MainActivity.this);
                    main.post(new Runnable() { @Override public void run() { if (gen == askGen) { askGen++; pairing = p; startDeck(); } }});
                    return;
                }
                msg = "Bilgisayardan cevap gelmedi. Tekrar dokun ya da kodu gir.";
            } catch (Net.PairException e) {
                msg = "denied".equals(e.reason) ? "Bilgisayarda reddedildi."
                        : "expired".equals(e.reason) ? "Soru zaman aşımına uğradı. Tekrar dokun."
                        : "busy".equals(e.reason) ? "Bilgisayarda bekleyen çok soru var; biraz sonra dene."
                        : "old-pc".equals(e.reason) ? "Bu bilgisayardaki Revive Deck eski: oradaki 6 haneli kodu gir."
                        : getString(R.string.pair_unreachable);
            }
            final String m = msg;
            main.post(new Runnable() { @Override public void run() { if (gen == askGen) result.setText(m); }});
        }}).start();
    }

    // ================================================================== small helpers

    private LinearLayout cardLayout(int orientation) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(orientation);
        l.setBackgroundDrawable(Ui.card());
        int p = Ui.dp(16);
        l.setPadding(p, p, p, p);
        return l;
    }

    private LinearLayout.LayoutParams block(boolean fill) {
        LinearLayout.LayoutParams lp = fill
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(12);
        return lp;
    }

    private TextView text(float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(bold ? Ui.bold : Ui.regular);
        return t;
    }

    private EditText input(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setSingleLine(true);
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.MUTED);
        e.setBackgroundDrawable(Ui.round(Ui.PANEL2, 12));
        int p = Ui.dp(14);
        e.setPadding(p, p, p, p);
        return e;
    }


}
