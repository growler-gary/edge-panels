package island.singh.edgepanel;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Ticker, on/off switch, and the last quote. New keys only, so older installs keep their settings. */
public final class QuoteStore {
    private static final String PREFS = "quote";
    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    private QuoteStore() {}

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean enabled(Context c) {
        return prefs(c).getBoolean("on", true);
    }

    public static void setEnabled(Context c, boolean on) {
        prefs(c).edit().putBoolean("on", on).apply();
    }

    public static String ticker(Context c) {
        return Quote.normalize(prefs(c).getString("ticker", Quote.DEFAULT_TICKER));
    }

    public static void setTicker(Context c, String raw) {
        String next = Quote.normalize(raw);
        SharedPreferences p = prefs(c);
        String prev = Quote.normalize(p.getString("ticker", Quote.DEFAULT_TICKER));
        SharedPreferences.Editor e = p.edit().putString("ticker", next);
        if (!next.equals(prev)) {
            e.putString("symbol", next);
            e.putLong("fetched_at", 0L);
            e.putString("problem", "");
            e.putString("session", "");
            clearNumbers(e);
        }
        e.apply();
        if (!next.equals(prev)) ping();
    }

    public static void remember(Context c, Quote q) {
        if (q == null) return;
        SharedPreferences p = prefs(c);
        String symbol = Quote.normalize(q.symbol);
        boolean keep = "offline".equals(q.problem)
                && symbol.equals(p.getString("symbol", ""))
                && p.getBoolean("has_price", false);
        SharedPreferences.Editor e = p.edit();
        e.putString("symbol", symbol);
        e.putLong("fetched_at", q.fetchedAt);
        e.putString("problem", q.problem == null ? "" : q.problem);
        if (!keep) {
            e.putString("session", q.session == null ? "" : q.session);
            putDouble(e, "price", q.price);
            putDouble(e, "change", q.change);
            putDouble(e, "change_pct", q.changePercent);
            putDouble(e, "ext_price", q.extendedPrice);
            putDouble(e, "ext_change", q.extendedChange);
            putDouble(e, "ext_pct", q.extendedChangePercent);
            e.putBoolean("has_price", q.price != null);
        }
        e.apply();
        ping();
    }

    public static Quote load(Context c) {
        SharedPreferences p = prefs(c);
        String symbol = p.getString("symbol", "");
        if (symbol == null || symbol.isEmpty()) symbol = ticker(c);
        String problem = p.getString("problem", "");
        boolean has = p.getBoolean("has_price", false);
        return new Quote(
                symbol,
                has ? getDouble(p, "price") : null,
                getDouble(p, "change"),
                getDouble(p, "change_pct"),
                getDouble(p, "ext_price"),
                getDouble(p, "ext_change"),
                getDouble(p, "ext_pct"),
                p.getString("session", ""),
                p.getLong("fetched_at", 0L),
                problem);
    }

    public static void listen(Runnable r) {
        if (r != null && !LISTENERS.contains(r)) LISTENERS.add(r);
    }

    public static void unlisten(Runnable r) {
        LISTENERS.remove(r);
    }

    private static void ping() {
        for (Runnable r : LISTENERS) {
            try {
                r.run();
            } catch (RuntimeException ignored) {
            }
        }
    }

    private static void clearNumbers(SharedPreferences.Editor e) {
        e.remove("price");
        e.remove("change");
        e.remove("change_pct");
        e.remove("ext_price");
        e.remove("ext_change");
        e.remove("ext_pct");
        e.putBoolean("has_price", false);
    }

    private static void putDouble(SharedPreferences.Editor e, String key, Double v) {
        if (v == null) e.remove(key);
        else e.putLong(key, Double.doubleToRawLongBits(v));
    }

    private static Double getDouble(SharedPreferences p, String key) {
        if (!p.contains(key)) return null;
        return Double.longBitsToDouble(p.getLong(key, 0L));
    }
}
