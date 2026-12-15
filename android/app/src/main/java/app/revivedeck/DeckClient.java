package app.revivedeck;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONObject;

import java.util.List;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/**
 * The one long-lived connection to the PC. Every tap goes over it, so no tap ever waits for a TLS handshake.
 * Reconnects by itself (fast at first), and looks the PC up again by its id when its address may have changed.
 */
final class DeckClient {
    static final int OFFLINE = 0, CONNECTING = 1, ONLINE = 2;

    interface Listener {
        void onState(int state);
        void onMessage(String type, JSONObject msg);
        void onRtt(int ms);
        void onUnauthorized();
        void onAddressChanged(Net.Pairing pairing);
    }

    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Net.Pairing pairing;
    private OkHttpClient http;
    private WebSocket socket;
    private int generation; // ignores callbacks from sockets that were replaced
    private int attempt;
    private boolean stopped = true;
    private int seq;
    private long pingSentAt;
    private int pingSeq = -1;
    private int lastRtt = -1;
    private int state = OFFLINE;

    DeckClient(Context context, Net.Pairing pairing, Listener listener) {
        this.context = context.getApplicationContext();
        this.pairing = pairing;
        this.listener = listener;
        this.http = Net.client(new Net.PinnedTrust(pairing.fp), true);
    }

    int state() { return state; }

    /** Failed attempts since the connection was last up. */
    int attempts() { return attempt; }

    void start() {
        if (!stopped) return;
        stopped = false;
        attempt = 0;
        connect();
    }

    void stop() {
        stopped = true;
        main.removeCallbacksAndMessages(null);
        generation++;
        if (socket != null) socket.close(1000, "bye");
        socket = null;
        setState(OFFLINE);
    }

    /** Wi-Fi came back: skip the back-off and try now. */
    void reconnectNow() {
        // only when waiting to retry: an attempt in progress must not be replaced (it would leave a second socket open)
        if (stopped || state != OFFLINE) return;
        main.removeCallbacks(reconnect);
        attempt = 0;
        connect();
    }

    /** Sends a command; returns its sequence number (or -1 when offline). */
    int send(String type, Object... keyValues) {
        if (socket == null || state != ONLINE) return -1;
        int n = ++seq;
        try {
            JSONObject o = new JSONObject();
            o.put("t", type);
            o.put("n", n);
            for (int i = 0; i + 1 < keyValues.length; i += 2) o.put((String) keyValues[i], keyValues[i + 1]);
            return socket.send(o.toString()) ? n : -1;
        } catch (Exception e) {
            return -1;
        }
    }

    private void connect() {
        if (stopped) return;
        final int gen = ++generation;
        setState(CONNECTING);
        Request req = new Request.Builder()
                .url("https://" + pairing.host + ":" + pairing.port + "/ws")
                .header("Authorization", "Bearer " + pairing.token)
                .build();
        socket = http.newWebSocket(req, new WebSocketListener() {
            @Override public void onOpen(WebSocket ws, Response response) {
                main.post(new Runnable() { @Override public void run() {
                    if (gen != generation) return;
                    attempt = 0;
                    setState(ONLINE);
                    main.removeCallbacks(pinger);
                    main.postDelayed(pinger, 300);
                }});
            }

            @Override public void onMessage(WebSocket ws, String text) {
                final JSONObject o;
                try { o = new JSONObject(text); } catch (Exception e) { return; }
                final String type = o.optString("t");
                main.post(new Runnable() { @Override public void run() {
                    if (gen != generation) return;
                    if ("pong".equals(type)) {
                        if (o.optInt("n") == pingSeq && pingSentAt > 0) {
                            lastRtt = (int) (SystemClock.elapsedRealtime() - pingSentAt);
                            listener.onRtt(lastRtt);
                        }
                        return;
                    }
                    listener.onMessage(type, o);
                }});
            }

            @Override public void onClosing(WebSocket ws, int code, String reason) {
                ws.close(1000, null);
            }

            @Override public void onClosed(WebSocket ws, int code, String reason) {
                main.post(new Runnable() { @Override public void run() { if (gen == generation) lost(); }});
            }

            @Override public void onFailure(WebSocket ws, Throwable t, final Response response) {
                final int code = response != null ? response.code() : 0;
                if (response != null) response.close();
                main.post(new Runnable() { @Override public void run() {
                    if (gen != generation) return;
                    if (code == 401) {
                        stopped = true;
                        setState(OFFLINE);
                        listener.onUnauthorized();
                        return;
                    }
                    lost();
                }});
            }
        });
    }

    private void lost() {
        socket = null;
        main.removeCallbacks(pinger);
        setState(OFFLINE);
        if (stopped) return;
        long delay = Math.min(4000, 250L << Math.min(attempt, 4)); // 250, 500, 1000, 2000, 4000 ms
        attempt++;
        main.postDelayed(reconnect, delay);
    }

    private final Runnable reconnect = new Runnable() {
        @Override public void run() {
            // Every third failure the PC may have a new address (DHCP): look it up by its id first.
            if (attempt % 3 == 0 && pairing.agentId != null && pairing.agentId.length() > 0) {
                new Thread(new Runnable() { @Override public void run() {
                    List<Net.Found> found = Net.discover(context);
                    for (Net.Found f : found) {
                        if (f.id.equals(pairing.agentId) && (!f.host.equals(pairing.host) || f.port != pairing.port)) {
                            pairing.host = f.host;
                            pairing.port = f.port;
                            main.post(new Runnable() { @Override public void run() { listener.onAddressChanged(pairing); }});
                        }
                    }
                    main.post(new Runnable() { @Override public void run() { connect(); }});
                }}).start();
            } else {
                connect();
            }
        }
    };

    /** A small ping every 2 s: measures the real round trip shown in the corner, and tells the PC our latency. */
    private final Runnable pinger = new Runnable() {
        @Override public void run() {
            if (state != ONLINE || socket == null) return;
            int n = ++seq;
            pingSeq = n;
            pingSentAt = SystemClock.elapsedRealtime();
            try {
                JSONObject o = new JSONObject();
                o.put("t", "ping");
                o.put("n", n);
                if (lastRtt >= 0) o.put("rtt", lastRtt);
                socket.send(o.toString());
            } catch (Exception ignored) { }
            main.postDelayed(this, 2000);
        }
    };

    private void setState(int s) {
        if (state == s) return;
        state = s;
        listener.onState(s);
    }
}
