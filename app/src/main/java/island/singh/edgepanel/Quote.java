package island.singh.edgepanel;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Live price from CNBC's public quote feed. No key. The regular session
 * price and the day's change stay separate from a pre-market or after-hours price.
 */
public final class Quote {
    public static final String DEFAULT_TICKER = "SPCX";
    private static final String SOURCE =
            "https://quote.cnbc.com/quote-html-webservice/restQuote/symbolType/symbol";
    private static final TimeZone NEW_YORK = TimeZone.getTimeZone("America/New_York");

    public final String symbol;
    public final Double price;
    public final Double change;
    public final Double changePercent;
    public final Double extendedPrice;
    public final Double extendedChange;
    public final Double extendedChangePercent;
    /** REGULAR, PRE, POST, or CLOSED. Empty when unknown. */
    public final String session;
    public final long fetchedAt;
    /** null when the quote is good. "offline" or "unknown" otherwise. */
    public final String problem;

    public Quote(String symbol, Double price, Double change, Double changePercent,
                 Double extendedPrice, Double extendedChange, Double extendedChangePercent,
                 String session, long fetchedAt, String problem) {
        this.symbol = symbol == null || symbol.isEmpty() ? DEFAULT_TICKER : symbol;
        this.price = price;
        this.change = change;
        this.changePercent = changePercent;
        this.extendedPrice = extendedPrice;
        this.extendedChange = extendedChange;
        this.extendedChangePercent = extendedChangePercent;
        this.session = session == null ? "" : session;
        this.fetchedAt = fetchedAt;
        this.problem = problem == null || problem.isEmpty() ? null : problem;
    }

    public static String normalize(String raw) {
        if (raw == null) return DEFAULT_TICKER;
        String s = raw.trim().toUpperCase(Locale.US);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length() && b.length() < 12; i++) {
            char ch = s.charAt(i);
            if ((ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9') || ch == '.' || ch == '-') {
                b.append(ch);
            }
        }
        return b.length() == 0 ? DEFAULT_TICKER : b.toString();
    }

    /** How long to wait before asking again, based on the US stock session. */
    public static long refreshMillis(String session) {
        if ("REGULAR".equals(session)) return 60_000L;
        if ("PRE".equals(session) || "POST".equals(session)) return 5L * 60_000L;
        return 30L * 60_000L;
    }

    public static long nextDelay(Quote q) {
        if (q == null) return 60_000L;
        if ("unknown".equals(q.problem)) return 30L * 60_000L;
        if (q.problem != null) return 2L * 60_000L;
        if (q.price == null) return 60_000L;
        return refreshMillis(q.session);
    }

    public static String sessionFromStatus(String status) {
        if (status == null) return "";
        switch (status) {
            case "REG_MKT": return "REGULAR";
            case "PRE_MKT": return "PRE";
            case "POST_MKT": return "POST";
            case "CLOSED": return "CLOSED";
            default: return "";
        }
    }

    /** Weekday session in New York. Holidays still look open here; the quote feed is the tie-break. */
    public static String sessionFromClock(long epochMs) {
        Calendar c = Calendar.getInstance(NEW_YORK);
        c.setTimeInMillis(epochMs);
        int dow = c.get(Calendar.DAY_OF_WEEK);
        if (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY) return "CLOSED";
        int minute = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        if (minute >= 9 * 60 + 30 && minute < 16 * 60) return "REGULAR";
        if (minute >= 4 * 60 && minute < 9 * 60 + 30) return "PRE";
        if (minute >= 16 * 60 && minute < 20 * 60) return "POST";
        return "CLOSED";
    }

    public static Quote fetch(String symbol) {
        String sym = normalize(symbol);
        long now = System.currentTimeMillis();
        HttpURLConnection conn = null;
        try {
            String url = SOURCE
                    + "?symbols=" + URLEncoder.encode(sym, "UTF-8")
                    + "&requestMethod=itv&noform=1&partnerId=2&fund=1&exthrs=1&output=json";
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(12000);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "EdgePanels/" + BuildConfig.VERSION_NAME);
            int code = conn.getResponseCode();
            if (code != 200) return problem(sym, code == 404 ? "unknown" : "offline", now);
            return parse(sym, read(conn.getInputStream()), now);
        } catch (Exception e) {
            return problem(sym, "offline", now);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static Quote parse(String requested, String body, long now) {
        String symbol = normalize(requested);
        if (body == null || body.trim().isEmpty()) return problem(symbol, "offline", now);
        try {
            JSONObject root = new JSONObject(body);
            if (!root.has("FormattedQuoteResult")) return problem(symbol, "offline", now);
            JSONObject result = root.optJSONObject("FormattedQuoteResult");
            if (result == null) return problem(symbol, "unknown", now);
            JSONObject q = firstQuote(result.opt("FormattedQuote"));
            if (q == null) return problem(symbol, "unknown", now);
            if (q.has("code") && q.optInt("code", 1) != 0) return problem(symbol, "unknown", now);
            Double price = num(q.opt("last"));
            if (price == null) return problem(symbol, "unknown", now);
            String session = sessionFromStatus(q.optString("curmktstatus", ""));
            if (session.isEmpty()) session = sessionFromClock(now);
            Double extPrice = null;
            Double extChange = null;
            Double extPct = null;
            if (!"REGULAR".equals(session)) {
                JSONObject ext = q.optJSONObject("ExtendedMktQuote");
                if (ext != null) {
                    extPrice = num(ext.opt("last"));
                    extChange = num(ext.opt("change"));
                    extPct = num(ext.opt("change_pct"));
                    if (extPrice == null) {
                        extChange = null;
                        extPct = null;
                    }
                }
            }
            String reported = q.optString("symbol", symbol);
            if (reported.isEmpty()) reported = symbol;
            return new Quote(reported, price, num(q.opt("change")), num(q.opt("change_pct")),
                    extPrice, extChange, extPct, session, now, null);
        } catch (JSONException e) {
            return problem(symbol, "offline", now);
        }
    }

    public static Quote problem(String symbol, String problem, long now) {
        return new Quote(normalize(symbol), null, null, null, null, null, null,
                sessionFromClock(now), now, problem);
    }

    public String symbolText() {
        return symbol == null || symbol.isEmpty() ? DEFAULT_TICKER : symbol;
    }

    public String panelPrice() {
        if (price == null) {
            if ("unknown".equals(problem)) return "No quote";
            if ("offline".equals(problem)) return "Offline";
            return "…";
        }
        return "$" + money(price);
    }

    public String panelChangeAmount() {
        if (price == null || change == null) return "";
        String n = signedMoney(change);
        return extendedPrice != null ? "Day " + n : n;
    }

    public String panelChangePercent() {
        if (price == null || changePercent == null) return "";
        return signedPercent(changePercent);
    }

    public String panelExtended() {
        if (price == null || extendedPrice == null) return "";
        return extendedTag() + " $" + money(extendedPrice);
    }

    /** After-hours line, or a short offline note when the last price is still on screen. */
    public String panelNote() {
        String extended = panelExtended();
        if (!extended.isEmpty()) return extended;
        if (price != null && "offline".equals(problem)) return "Offline";
        return "";
    }

    public int directionColor() {
        double v = change != null ? change : (changePercent != null ? changePercent : 0);
        if (v > 0) return 0xFF3DDC84;
        if (v < 0) return 0xFFE24B4B;
        return 0xFFA0A0A6;
    }

    public String notificationTitle() {
        if (price == null) return symbolText();
        double live = extendedPrice != null ? extendedPrice : price;
        return symbolText() + "   $" + money(live);
    }

    public String notificationText() {
        if (price == null) {
            if ("unknown".equals(problem)) return "No quote for this symbol.";
            if ("offline".equals(problem)) return "No network. The price will update when it can.";
            return "Checking the price…";
        }
        String day = dayChangePhrase();
        String text;
        if (extendedPrice != null) {
            String tag = "Pre".equals(extendedTag()) ? "Pre-market" : "After hours";
            String move = extendedMovePhrase();
            text = move.isEmpty() ? tag : tag + "  " + move;
            if (!day.isEmpty()) text = text + "   ·   Day " + day;
        } else {
            text = day.isEmpty() ? symbolText() : day;
        }
        if ("offline".equals(problem)) text = text + "   ·   Offline";
        return text;
    }

    private String dayChangePhrase() {
        if (change != null && changePercent != null) return signedMoney(change) + " (" + signedPercent(changePercent) + ")";
        if (change != null) return signedMoney(change);
        if (changePercent != null) return signedPercent(changePercent);
        return "";
    }

    private String extendedMovePhrase() {
        if (extendedChange != null && extendedChangePercent != null) {
            return signedMoney(extendedChange) + " (" + signedPercent(extendedChangePercent) + ")";
        }
        if (extendedChange != null) return signedMoney(extendedChange);
        if (extendedChangePercent != null) return signedPercent(extendedChangePercent);
        return "";
    }

    private String extendedTag() {
        return "PRE".equals(session) ? "Pre" : "AH";
    }

    public static String money(double v) {
        double abs = Math.abs(v);
        String body = abs > 0 && abs < 1
                ? String.format(Locale.US, "%.4f", abs)
                : String.format(Locale.US, "%.2f", abs);
        return v < 0 ? "-" + body : body;
    }

    public static String signedMoney(double v) {
        String n = money(Math.abs(v));
        if (v > 0) return "+" + n;
        if (v < 0) return "-" + n;
        return n;
    }

    public static String signedPercent(double v) {
        String n = String.format(Locale.US, "%.2f", Math.abs(v));
        if (v > 0) return "+" + n + "%";
        if (v < 0) return "-" + n + "%";
        return n + "%";
    }

    private static JSONObject firstQuote(Object raw) {
        if (raw instanceof JSONArray) {
            JSONArray arr = (JSONArray) raw;
            if (arr.length() == 0) return null;
            return arr.optJSONObject(0);
        }
        if (raw instanceof JSONObject) return (JSONObject) raw;
        return null;
    }

    static Double num(Object v) {
        if (v == null || v == JSONObject.NULL) return null;
        String s = String.valueOf(v).trim();
        if (s.isEmpty() || "null".equalsIgnoreCase(s)) return null;
        s = s.replace(",", "").replace("%", "").replace("+", "");
        try {
            return Double.valueOf(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String read(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] tmp = new byte[4096];
        int n;
        while ((n = in.read(tmp)) >= 0) buf.write(tmp, 0, n);
        in.close();
        return buf.toString(StandardCharsets.UTF_8.name());
    }
}
