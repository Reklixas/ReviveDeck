package app.revivedeck;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.DhcpInfo;
import android.net.wifi.WifiManager;
import android.os.Build;

import org.json.JSONObject;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import okhttp3.ConnectionSpec;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.TlsVersion;

/** Everything network-related that is not the live channel: saved pairing, TLS, discovery and pairing. */
final class Net {
    private Net() {}

    static final int DECK_PORT = 47801;
    static final int DISCOVERY_PORT = 47802;

    // ------------------------------------------------------------------ saved pairing

    static final class Pairing {
        String host, fp, token, agentId, name;
        int port = DECK_PORT;

        boolean valid() { return host != null && fp != null && token != null; }

        static Pairing load(Context c) {
            SharedPreferences p = c.getSharedPreferences("deck", Context.MODE_PRIVATE);
            Pairing r = new Pairing();
            r.host = p.getString("host", null);
            r.port = p.getInt("port", DECK_PORT);
            r.fp = p.getString("fp", null);
            r.token = p.getString("token", null);
            r.agentId = p.getString("agentId", null);
            r.name = p.getString("name", null);
            return r;
        }

        void save(Context c) {
            SharedPreferences prefs = c.getSharedPreferences("deck", Context.MODE_PRIVATE);
            prefs.edit()
                    .putString("host", host).putInt("port", port).putString("fp", fp).putString("token", token)
                    .putString("agentId", agentId).putString("name", name)
                    .putString("known", remember(prefs.getString("known", "[]"), this, true)).commit();
        }

        /** The key that tells two pairings with the same PC apart from others: its id, else its address. */
        private String key() { return agentId != null && agentId.length() > 0 ? agentId : host + ":" + port; }

        /** The known-PCs list with {@code p} added (or refreshed, first) or removed. */
        private static String remember(String json, Pairing p, boolean add) {
            org.json.JSONArray out = new org.json.JSONArray();
            try {
                if (add && p.valid()) {
                    org.json.JSONObject o = new org.json.JSONObject();
                    o.put("host", p.host).put("port", p.port).put("fp", p.fp).put("token", p.token)
                            .put("agentId", p.agentId == null ? "" : p.agentId).put("name", p.name == null ? "" : p.name);
                    out.put(o);
                }
                org.json.JSONArray old = new org.json.JSONArray(json);
                for (int i = 0; i < old.length() && out.length() < 8; i++) {
                    org.json.JSONObject o = old.optJSONObject(i);
                    if (o == null) continue;
                    Pairing q = from(o);
                    if (!q.key().equals(p.key())) out.put(o);
                }
            } catch (Exception ignored) { }
            return out.toString();
        }

        private static Pairing from(org.json.JSONObject o) {
            Pairing r = new Pairing();
            r.host = o.optString("host", null);
            r.port = o.optInt("port", DECK_PORT);
            r.fp = o.optString("fp", null);
            r.token = o.optString("token", null);
            r.agentId = o.optString("agentId", "");
            r.name = o.optString("name", "");
            return r;
        }

        /** PCs this tablet was paired with (newest first), so one can be chosen again without a new code. */
        static java.util.List<Pairing> known(Context c) {
            java.util.List<Pairing> list = new java.util.ArrayList<>();
            try {
                org.json.JSONArray a = new org.json.JSONArray(c.getSharedPreferences("deck", Context.MODE_PRIVATE).getString("known", "[]"));
                for (int i = 0; i < a.length(); i++) {
                    org.json.JSONObject o = a.optJSONObject(i);
                    if (o != null) { Pairing p = from(o); if (p.valid()) list.add(p); }
                }
            } catch (Exception ignored) { }
            return list;
        }

        /** Forgets the current pairing (and drops it from the known PCs); the other known PCs stay. */
        static void clear(Context c) {
            SharedPreferences prefs = c.getSharedPreferences("deck", Context.MODE_PRIVATE);
            String known = remember(prefs.getString("known", "[]"), load(c), false);
            prefs.edit().clear().putString("known", known).commit();
        }
    }

    // ------------------------------------------------------------------ TLS

    /** Trusts exactly one certificate (by SHA-256), or, with a null pin, records whichever it sees (pairing only). */
    static final class PinnedTrust implements X509TrustManager {
        private final String expected;
        volatile String seen;

        PinnedTrust(String expectedFingerprint) { this.expected = expectedFingerprint; }

        @Override public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            if (chain == null || chain.length == 0) throw new CertificateException("no certificate");
            String fp = sha256Hex(chain[0].getEncoded());
            seen = fp;
            if (expected != null && !expected.equalsIgnoreCase(fp)) throw new CertificateException("certificate changed");
        }

        @Override public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            throw new CertificateException("not a server");
        }

        @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
    }

    /**
     * Turns on TLS 1.2 (off by default before Android 5) and TCP_NODELAY (no Nagle delay on small frames)
     * on every socket OkHttp makes.
     */
    static final class FastTlsFactory extends SSLSocketFactory {
        private final SSLSocketFactory d;
        FastTlsFactory(SSLSocketFactory delegate) { d = delegate; }

        private Socket patch(Socket s) {
            try { s.setTcpNoDelay(true); } catch (IOException ignored) { }
            if (s instanceof SSLSocket) {
                SSLSocket ssl = (SSLSocket) s;
                List<String> wanted = new ArrayList<>();
                List<String> supported = Arrays.asList(ssl.getSupportedProtocols());
                for (String p : new String[] {"TLSv1.3", "TLSv1.2"}) if (supported.contains(p)) wanted.add(p);
                if (!wanted.isEmpty()) ssl.setEnabledProtocols(wanted.toArray(new String[0]));
            }
            return s;
        }

        @Override public String[] getDefaultCipherSuites() { return d.getDefaultCipherSuites(); }
        @Override public String[] getSupportedCipherSuites() { return d.getSupportedCipherSuites(); }
        @Override public Socket createSocket(Socket s, String host, int port, boolean autoClose) throws IOException {
            try { s.setTcpNoDelay(true); } catch (IOException ignored) { }
            return patch(d.createSocket(s, host, port, autoClose));
        }
        @Override public Socket createSocket() throws IOException { return patch(d.createSocket()); }
        @Override public Socket createSocket(String host, int port) throws IOException { return patch(d.createSocket(host, port)); }
        @Override public Socket createSocket(String host, int port, InetAddress local, int localPort) throws IOException {
            return patch(d.createSocket(host, port, local, localPort));
        }
        @Override public Socket createSocket(InetAddress host, int port) throws IOException { return patch(d.createSocket(host, port)); }
        @Override public Socket createSocket(InetAddress address, int port, InetAddress local, int localPort) throws IOException {
            return patch(d.createSocket(address, port, local, localPort));
        }
    }

    static OkHttpClient client(PinnedTrust trust, boolean live) {
        try {
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, new TrustManager[] {trust}, new SecureRandom());
            ConnectionSpec spec = new ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
                    .tlsVersions(TlsVersion.TLS_1_3, TlsVersion.TLS_1_2)
                    .allEnabledCipherSuites()
                    .build();
            OkHttpClient.Builder b = new OkHttpClient.Builder()
                    .sslSocketFactory(new FastTlsFactory(ctx.getSocketFactory()), trust)
                    // The certificate is pinned by fingerprint; the name in it does not matter.
                    .hostnameVerifier(new HostnameVerifier() {
                        @Override public boolean verify(String hostname, SSLSession session) { return true; }
                    })
                    .connectionSpecs(Arrays.asList(spec))
                    .connectTimeout(4, TimeUnit.SECONDS)
                    .writeTimeout(5, TimeUnit.SECONDS)
                    .retryOnConnectionFailure(true);
            if (live) b.readTimeout(0, TimeUnit.MILLISECONDS).pingInterval(10, TimeUnit.SECONDS);
            else b.readTimeout(8, TimeUnit.SECONDS);
            return b.build();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ discovery

    static final class Found {
        final String host, id, name;
        /** The first 16 characters of the PC's certificate fingerprint ("" from older PCs). */
        final String fp;
        final int port;
        Found(String host, int port, String id, String name, String fp) { this.host = host; this.port = port; this.id = id; this.name = name; this.fp = fp; }
    }

    /** "AB12 CD34": the start of a fingerprint as both screens show it. */
    static String shortFp(String fp) { return fp == null || fp.length() < 8 ? "" : fp.substring(0, 4).toUpperCase() + " " + fp.substring(4, 8).toUpperCase(); }

    /** Broadcasts "RDECK?" and collects answers for about 1.2 s. Call off the main thread. */
    static List<Found> discover(Context context) {
        List<Found> result = new ArrayList<>();
        WifiManager wifi = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        WifiManager.MulticastLock lock = null;
        DatagramSocket socket = null;
        try {
            if (wifi != null) { lock = wifi.createMulticastLock("revivedeck"); lock.acquire(); }
            socket = new DatagramSocket();
            socket.setBroadcast(true);
            socket.setSoTimeout(300);
            byte[] ask = "RDECK?".getBytes("US-ASCII");
            List<InetAddress> targets = new ArrayList<>();
            targets.add(InetAddress.getByName("255.255.255.255"));
            InetAddress subnet = subnetBroadcast(wifi);
            if (subnet != null) targets.add(subnet);

            long end = System.currentTimeMillis() + 1200;
            long nextSend = 0;
            byte[] buf = new byte[1024];
            while (System.currentTimeMillis() < end) {
                if (System.currentTimeMillis() >= nextSend) {
                    for (InetAddress t : targets) {
                        try { socket.send(new DatagramPacket(ask, ask.length, t, DISCOVERY_PORT)); } catch (IOException ignored) { }
                    }
                    nextSend = System.currentTimeMillis() + 400;
                }
                DatagramPacket packet = new DatagramPacket(buf, buf.length);
                try {
                    socket.receive(packet);
                } catch (SocketTimeoutException timeout) {
                    continue;
                }
                try {
                    JSONObject o = new JSONObject(new String(packet.getData(), 0, packet.getLength(), "UTF-8"));
                    if (o.optInt("rd") != 1) continue;
                    String host = packet.getAddress().getHostAddress();
                    String id = o.optString("id");
                    boolean dup = false;
                    for (Found f : result) if (f.id.equals(id)) dup = true;
                    if (!dup) result.add(new Found(host, o.optInt("port", DECK_PORT), id, o.optString("name", host), o.optString("fp", "")));
                } catch (Exception ignored) { }
            }
        } catch (IOException ignored) {
        } finally {
            if (socket != null) socket.close();
            if (lock != null && lock.isHeld()) lock.release();
        }
        return result;
    }

    private static InetAddress subnetBroadcast(WifiManager wifi) {
        try {
            if (wifi == null) return null;
            DhcpInfo dhcp = wifi.getDhcpInfo();
            if (dhcp == null || dhcp.ipAddress == 0) return null;
            int broadcast = (dhcp.ipAddress & dhcp.netmask) | ~dhcp.netmask;
            byte[] q = new byte[4];
            for (int k = 0; k < 4; k++) q[k] = (byte) ((broadcast >> (k * 8)) & 0xFF);
            return InetAddress.getByAddress(q);
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ pairing

    static final class PairException extends Exception {
        final String reason; // wrong-code | no-code | unreachable | bad-proof
        PairException(String reason) { super(reason); this.reason = reason; }
    }

    /** The certificate the PC presents on /api/hello (its fingerprint). Call off the main thread. */
    static String seeCertificate(String host, int port) throws PairException {
        PinnedTrust capture = new PinnedTrust(null);
        try {
            Response r = client(capture, false).newCall(new Request.Builder().url("https://" + host + ":" + port + "/api/hello").build()).execute();
            r.close();
            if (capture.seen == null || !r.isSuccessful()) throw new PairException("unreachable");
            return capture.seen;
        } catch (IOException e) {
            throw new PairException("unreachable");
        }
    }

    static Pairing pair(String host, int port, String code) throws PairException { return pair(host, port, code, null); }

    /** See docs/PROTOCOL.md. {@code fpStart}: the start of the fingerprint the QR holds, or null. Call off the main thread. */
    static Pairing pair(String host, int port, String code, String fpStart) throws PairException {
        String base = "https://" + host + ":" + port;
        // 1. See which certificate the PC presents.
        String fp = seeCertificate(host, port);
        if (fpStart != null && fpStart.length() > 0 && !fp.toUpperCase().startsWith(fpStart.toUpperCase())) throw new PairException("bad-proof");

        // 2. Prove we know the code, bound to that certificate, over a connection pinned to it.
        String nonce = hex(random(16));
        String proof = hmacHex(code, "c|" + nonce + "|" + fp);
        JSONObject body = new JSONObject();
        try {
            body.put("nonce", nonce);
            body.put("device", deviceName());
            body.put("proof", proof);
        } catch (Exception ignored) { }
        try {
            Response r = client(new PinnedTrust(fp), false).newCall(new Request.Builder()
                    .url(base + "/api/pair")
                    .post(RequestBody.create(MediaType.parse("application/json"), body.toString()))
                    .build()).execute();
            String text = r.body() != null ? r.body().string() : "";
            r.close();
            JSONObject o = text.length() > 0 ? new JSONObject(text) : new JSONObject();
            if (!r.isSuccessful()) {
                String err = o.optString("error", "unreachable");
                throw new PairException("wrong-code".equals(err) || "no-code".equals(err) ? err : "unreachable");
            }
            // 3. The PC proves it knows the code too.
            String expected = hmacHex(code, "s|" + nonce + "|" + fp);
            if (!expected.equalsIgnoreCase(o.optString("proof"))) throw new PairException("bad-proof");
            Pairing p = new Pairing();
            p.host = host;
            p.port = port;
            p.fp = fp;
            p.token = o.getString("token");
            p.agentId = o.optString("agentId");
            p.name = o.optString("name", host);
            return p;
        } catch (PairException e) {
            throw e;
        } catch (Exception e) {
            throw new PairException("unreachable");
        }
    }

    // ------------------------------------------------------------------ pairing by asking the PC (no code)

    /** A question waiting on the PC: the id only this tablet knows, and the certificate it was asked over. */
    static final class Ask {
        final String host, fp, id;
        final int port;
        Ask(String host, int port, String fp, String id) { this.host = host; this.port = port; this.fp = fp; this.id = id; }
    }

    /** Asks the PC to pair; the user answers there. Call off the main thread. */
    static Ask ask(String host, int port) throws PairException {
        String fp = seeCertificate(host, port);
        JSONObject body = new JSONObject();
        try { body.put("device", deviceName()); } catch (Exception ignored) { }
        try {
            Response r = client(new PinnedTrust(fp), false).newCall(new Request.Builder()
                    .url("https://" + host + ":" + port + "/api/pair/ask")
                    .post(RequestBody.create(MediaType.parse("application/json"), body.toString()))
                    .build()).execute();
            String text = r.body() != null ? r.body().string() : "";
            int status = r.code();
            r.close();
            if (status == 404) throw new PairException("old-pc");
            if (status == 429) throw new PairException("busy");
            JSONObject o = new JSONObject(text);
            if (!r.isSuccessful() || o.optString("id").length() == 0) throw new PairException("unreachable");
            return new Ask(host, port, fp, o.getString("id"));
        } catch (PairException e) {
            throw e;
        } catch (Exception e) {
            throw new PairException("unreachable");
        }
    }

    /** The PC's answer so far: null while it waits; the pairing once allowed. Call off the main thread. */
    static Pairing askResult(Ask a) throws PairException {
        try {
            Response r = client(new PinnedTrust(a.fp), false).newCall(new Request.Builder()
                    .url("https://" + a.host + ":" + a.port + "/api/pair/ask/" + a.id).build()).execute();
            String text = r.body() != null ? r.body().string() : "";
            r.close();
            JSONObject o = new JSONObject(text);
            String st = o.optString("state");
            if ("wait".equals(st)) return null;
            if ("no".equals(st)) throw new PairException("denied");
            if (!"ok".equals(st)) throw new PairException("expired");
            Pairing p = new Pairing();
            p.host = a.host;
            p.port = a.port;
            p.fp = a.fp;
            p.token = o.getString("token");
            p.agentId = o.optString("agentId");
            p.name = o.optString("name", a.host);
            return p;
        } catch (PairException e) {
            throw e;
        } catch (Exception e) {
            return null; // a dropped poll: try again
        }
    }

    static String deviceName() {
        String m = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.trim();
        String model = Build.MODEL == null ? "Tablet" : Build.MODEL.trim();
        if (m.length() > 0 && !model.toLowerCase().startsWith(m.toLowerCase())) model = m + " " + model;
        return model;
    }

    // ------------------------------------------------------------------ crypto helpers

    static String sha256Hex(byte[] data) {
        try { return hex(MessageDigest.getInstance("SHA-256").digest(data)); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }

    static String hmacHex(String key, String message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes("UTF-8"), "HmacSHA256"));
            return hex(mac.doFinal(message.getBytes("UTF-8")));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static byte[] random(int n) {
        byte[] b = new byte[n];
        new SecureRandom().nextBytes(b);
        return b;
    }

    static String hex(byte[] b) {
        char[] digits = "0123456789ABCDEF".toCharArray();
        char[] out = new char[b.length * 2];
        for (int i = 0; i < b.length; i++) {
            out[i * 2] = digits[(b[i] >> 4) & 0xF];
            out[i * 2 + 1] = digits[b[i] & 0xF];
        }
        return new String(out);
    }
}
