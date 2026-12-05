package island.singh.edgepanel;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Phone-side SuperGrok weekly percent. Device-code sign-in lives in app
 * private storage. An off-phone token is never copied in.
 */
public final class GrokAuth {
    static final String CLIENT_ID = BuildConfig.GROK_CLIENT_ID;
    static final String SCOPE = "openid profile email offline_access grok-cli:access api:access";
    static final String DEVICE_URL = "https://auth.x.ai/oauth2/device/code";
    static final String DISCOVERY = "https://auth.x.ai/.well-known/openid-configuration";
    static final String CREDITS = "https://grok.com/grok_api_v2.GrokBuildBilling/GetGrokCreditsConfig";
    static final String DEVICE_GRANT = "urn:ietf:params:oauth:grant-type:device_code";
    static final long SKEW_MS = 3600_000L;

    public interface Listener {
        void onCode(String userCode, String url);
        void onStatus(String text);
        void onDone(boolean ok, String text);
    }

    private static final Object LOCK = new Object();
    private static Thread poller;

    private GrokAuth() {}

    public static boolean signedIn(Context c) {
        return !prefs(c).getString("refresh", "").isEmpty();
    }

    public static String statusLine(Context c) {
        if (signedIn(c)) return "Signed in. The panel asks Grok on its own.";
        if (!prefs(c).getString("device_code", "").isEmpty()) return "Waiting for you to approve the code.";
        return "Not signed in. The panel cannot ask Grok until you do.";
    }

    public static void signOut(Context c) {
        prefs(c).edit().clear().commit();
    }

    public static void startLogin(Context c, Listener listener) {
        Context app = c.getApplicationContext();
        synchronized (LOCK) {
            if (poller != null && poller.isAlive()) return;
            poller = new Thread(() -> login(app, listener), "grok-login");
            poller.start();
        }
    }

    public static String percentText(Context c) {
        if (!signedIn(c)) return "Sign in";
        try {
            String token = freshAccess(c);
            if (token.isEmpty()) return "-";
            byte[] raw = postBytes(CREDITS, null, token, new byte[] {0, 0, 0, 0, 0},
                    "application/grpc-web+proto");
            if (raw == null) {
                forceRefresh(c);
                token = freshAccess(c);
                if (token.isEmpty()) return "-";
                raw = postBytes(CREDITS, null, token, new byte[] {0, 0, 0, 0, 0},
                        "application/grpc-web+proto");
            }
            Integer pct = parsePercent(raw);
            return pct == null ? "-" : pct + "%";
        } catch (Exception ignored) {
            return "-";
        }
    }

    public static Intent signInIntent(Context c) {
        Intent i = new Intent(c, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        i.putExtra("start_grok", true);
        return i;
    }

    private static void login(Context c, Listener listener) {
        try {
            post(listener, null, null, "Asking Grok for a code.");
            String tokenEndpoint = discoverTokenEndpoint(c);
            String body = form("client_id", CLIENT_ID, "scope", SCOPE);
            String raw = postForm(DEVICE_URL, body);
            JSONObject device = new JSONObject(raw);
            String deviceCode = device.getString("device_code");
            String userCode = device.getString("user_code");
            String url = device.optString("verification_uri_complete",
                    device.getString("verification_uri"));
            int expires = device.optInt("expires_in", 600);
            int interval = Math.max(1, device.optInt("interval", 5));
            prefs(c).edit()
                    .putString("device_code", deviceCode)
                    .putString("user_code", userCode)
                    .putString("verify_url", url)
                    .putString("token_endpoint", tokenEndpoint)
                    .putLong("poll_until", System.currentTimeMillis() + expires * 1000L)
                    .commit();
            post(listener, userCode, url, "Approve " + userCode + " in the browser.");
            try {
                c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) {
            }
            long deadline = System.currentTimeMillis() + expires * 1000L;
            int wait = interval;
            while (System.currentTimeMillis() < deadline) {
                sleep(wait);
                HttpResult result = postFormResult(tokenEndpoint, form(
                        "grant_type", DEVICE_GRANT,
                        "client_id", CLIENT_ID,
                        "device_code", deviceCode));
                if (result.code == 200) {
                    JSONObject tok = new JSONObject(result.body);
                    saveTokens(c, tok);
                    prefs(c).edit().remove("device_code").remove("user_code").remove("verify_url").commit();
                    post(listener, null, null, "Signed in. The panel asks Grok on its own.");
                    if (listener != null) listener.onDone(true, "Signed in.");
                    return;
                }
                String err = errorCode(result.body);
                if ("authorization_pending".equals(err)) continue;
                if ("slow_down".equals(err)) {
                    wait = Math.min(30, wait + 1);
                    continue;
                }
                throw new IllegalStateException(err.isEmpty() ? "Grok declined the code." : err);
            }
            throw new IllegalStateException("The code expired. Try again.");
        } catch (Exception e) {
            prefs(c).edit().remove("device_code").remove("user_code").commit();
            String msg = e.getMessage() == null ? "Sign-in failed." : e.getMessage();
            post(listener, null, null, msg);
            if (listener != null) listener.onDone(false, msg);
        }
    }

    private static void post(Listener listener, String code, String url, String status) {
        if (listener == null) return;
        if (code != null) listener.onCode(code, url);
        if (status != null) listener.onStatus(status);
    }

    private static String freshAccess(Context c) throws Exception {
        SharedPreferences p = prefs(c);
        String refresh = p.getString("refresh", "");
        if (refresh.isEmpty()) return "";
        String access = p.getString("access", "");
        long exp = p.getLong("expires_at", 0L);
        if (!access.isEmpty() && System.currentTimeMillis() < exp - SKEW_MS) return access;
        forceRefresh(c);
        return prefs(c).getString("access", "");
    }

    private static void forceRefresh(Context c) throws Exception {
        String refresh = prefs(c).getString("refresh", "");
        if (refresh.isEmpty()) return;
        String endpoint = prefs(c).getString("token_endpoint", "");
        if (endpoint.isEmpty()) endpoint = discoverTokenEndpoint(c);
        String raw = postForm(endpoint, form(
                "grant_type", "refresh_token",
                "client_id", CLIENT_ID,
                "refresh_token", refresh));
        saveTokens(c, new JSONObject(raw));
    }

    private static void saveTokens(Context c, JSONObject tok) throws Exception {
        String access = tok.optString("access_token", "");
        String refresh = tok.optString("refresh_token", prefs(c).getString("refresh", ""));
        if (access.isEmpty() || refresh.isEmpty()) {
            throw new IllegalStateException("Grok did not return a login that can refresh.");
        }
        int expiresIn = tok.optInt("expires_in", 6 * 3600);
        prefs(c).edit()
                .putString("access", access)
                .putString("refresh", refresh)
                .putLong("expires_at", System.currentTimeMillis() + expiresIn * 1000L)
                .commit();
    }

    private static String discoverTokenEndpoint(Context c) throws Exception {
        String cached = prefs(c).getString("token_endpoint", "");
        if (cached.startsWith("https://auth.x.ai/")) return cached;
        String raw = get(DISCOVERY);
        String endpoint = new JSONObject(raw).getString("token_endpoint");
        if (!endpoint.startsWith("https://auth.x.ai/")) {
            throw new IllegalStateException("Unexpected Grok sign-in address.");
        }
        prefs(c).edit().putString("token_endpoint", endpoint).commit();
        return endpoint;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("grok_auth", Context.MODE_PRIVATE);
    }

    private static String form(String... kv) throws Exception {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < kv.length; i += 2) {
            if (i > 0) b.append('&');
            b.append(URLEncoder.encode(kv[i], "UTF-8"));
            b.append('=');
            b.append(URLEncoder.encode(kv[i + 1], "UTF-8"));
        }
        return b.toString();
    }

    private static String postForm(String url, String body) throws Exception {
        HttpResult result = postFormResult(url, body);
        if (result.code != 200) {
            String err = errorCode(result.body);
            throw new IllegalStateException(err.isEmpty() ? "Grok refused the request." : err);
        }
        return result.body;
    }

    private static HttpResult postFormResult(String url, String body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(20000);
        conn.setReadTimeout(20000);
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        conn.setRequestProperty("Accept", "application/json");
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        conn.setFixedLengthStreamingMode(bytes.length);
        OutputStream out = conn.getOutputStream();
        out.write(bytes);
        out.close();
        int code = conn.getResponseCode();
        InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        String text = readText(in);
        conn.disconnect();
        return new HttpResult(code, text);
    }

    private static byte[] postBytes(String url, String unused, String bearer, byte[] body, String type)
            throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(20000);
        conn.setReadTimeout(20000);
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Authorization", "Bearer " + bearer);
        conn.setRequestProperty("Accept", type);
        conn.setRequestProperty("Content-Type", type);
        conn.setRequestProperty("x-grpc-web", "1");
        conn.setRequestProperty("x-grok-client-surface", "grok-build");
        conn.setRequestProperty("User-Agent", "edge-panel/2.5");
        conn.setFixedLengthStreamingMode(body.length);
        OutputStream out = conn.getOutputStream();
        out.write(body);
        out.close();
        int code = conn.getResponseCode();
        if (code != 200) {
            conn.disconnect();
            return null;
        }
        byte[] raw = readBytes(conn.getInputStream());
        conn.disconnect();
        return raw;
    }

    private static String get(String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(20000);
        conn.setReadTimeout(20000);
        conn.setRequestProperty("Accept", "application/json");
        int code = conn.getResponseCode();
        String text = readText(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
        conn.disconnect();
        if (code != 200) throw new IllegalStateException("Could not reach Grok sign-in.");
        return text;
    }

    private static String errorCode(String body) {
        try {
            JSONObject o = new JSONObject(body);
            String err = o.optString("error", "");
            if (!err.isEmpty()) return err;
            return o.optString("error_description", "");
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String readText(InputStream in) throws Exception {
        if (in == null) return "";
        return new String(readBytes(in), StandardCharsets.UTF_8);
    }

    private static byte[] readBytes(InputStream in) throws Exception {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] tmp = new byte[4096];
        int n;
        while ((n = in.read(tmp)) >= 0) buf.write(tmp, 0, n);
        in.close();
        return buf.toByteArray();
    }

    private static void sleep(int seconds) {
        try {
            Thread.sleep(seconds * 1000L);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    static Integer parsePercent(byte[] raw) {
        if (raw == null || raw.length == 0) return null;
        List<byte[]> frames = grpcFrames(raw);
        if (frames.isEmpty()) frames.add(raw);
        Candidate best = null;
        for (byte[] frame : frames) {
            Candidate found = scanPercent(frame, 0, frame.length, 0);
            if (found != null && (best == null || found.depth < best.depth)) best = found;
        }
        return best == null ? null : Math.round(best.value);
    }

    private static List<byte[]> grpcFrames(byte[] raw) {
        List<byte[]> frames = new ArrayList<>();
        int i = 0;
        while (i + 5 <= raw.length) {
            int flags = raw[i] & 0xFF;
            int length = ((raw[i + 1] & 0xFF) << 24) | ((raw[i + 2] & 0xFF) << 16)
                    | ((raw[i + 3] & 0xFF) << 8) | (raw[i + 4] & 0xFF);
            int start = i + 5;
            int end = start + length;
            if (length < 0 || end > raw.length) return new ArrayList<>();
            if ((flags & 0x80) == 0) {
                byte[] frame = new byte[length];
                System.arraycopy(raw, start, frame, 0, length);
                frames.add(frame);
            }
            i = end;
        }
        return frames;
    }

    private static Candidate scanPercent(byte[] buf, int from, int to, int depth) {
        Candidate best = null;
        int index = from;
        while (index < to) {
            int fieldStart = index;
            long[] keyRead = readVarint(buf, index, to);
            if (keyRead == null || keyRead[0] == 0) {
                index = fieldStart + 1;
                continue;
            }
            int key = (int) keyRead[0];
            index = (int) keyRead[1];
            int field = key >>> 3;
            int wire = key & 0x07;
            if (wire == 0) {
                long[] value = readVarint(buf, index, to);
                if (value == null) {
                    index = fieldStart + 1;
                    continue;
                }
                index = (int) value[1];
            } else if (wire == 1) {
                if (index + 8 > to) break;
                index += 8;
            } else if (wire == 2) {
                long[] lenRead = readVarint(buf, index, to);
                if (lenRead == null || index + (int) lenRead[0] > to) {
                    index = fieldStart + 1;
                    continue;
                }
                int length = (int) lenRead[0];
                index = (int) lenRead[1];
                if (depth < 4) {
                    Candidate nested = scanPercent(buf, index, index + length, depth + 1);
                    if (nested != null && (best == null || nested.depth < best.depth)) best = nested;
                }
                index += length;
            } else if (wire == 5) {
                if (index + 4 > to) break;
                if (field == 1 && depth > 0) {
                    int bits = (buf[index] & 0xFF) | ((buf[index + 1] & 0xFF) << 8)
                            | ((buf[index + 2] & 0xFF) << 16) | ((buf[index + 3] & 0xFF) << 24);
                    float value = Float.intBitsToFloat(bits);
                    if (value >= 0f && value <= 100f && (best == null || depth < best.depth)) {
                        best = new Candidate(value, depth);
                    }
                }
                index += 4;
            } else {
                index = fieldStart + 1;
            }
        }
        return best;
    }

    private static final class Candidate {
        final float value;
        final int depth;

        Candidate(float value, int depth) {
            this.value = value;
            this.depth = depth;
        }
    }

    private static long[] readVarint(byte[] buf, int index, int to) {
        long value = 0;
        int shift = 0;
        while (index < to && shift < 64) {
            int b = buf[index] & 0xFF;
            index += 1;
            value |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return new long[] {value, index};
            shift += 7;
        }
        return null;
    }

    private static final class HttpResult {
        final int code;
        final String body;

        HttpResult(int code, String body) {
            this.code = code;
            this.body = body == null ? "" : body;
        }
    }
}
