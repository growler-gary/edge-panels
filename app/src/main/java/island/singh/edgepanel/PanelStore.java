package island.singh.edgepanel;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

public final class PanelStore {
    public static final String PREFS = "edge_panel";
    public static final String APPS = "apps";
    public static final String PEOPLE = "people";
    public static final String TASKS = "tasks";
    public static final String TOOLS = "tools";
    public static final String CLIPBOARD = "clipboard";
    public static final String REMINDER = "reminder";
    public static final String MEDS = "meds";
    public static final String[] PANELS = {APPS, PEOPLE, TASKS, TOOLS, CLIPBOARD, REMINDER, MEDS};

    private PanelStore() {}

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String label(String id) {
        switch (id) {
            case APPS: return "Apps";
            case PEOPLE: return "People";
            case TASKS: return "Tasks";
            case TOOLS: return "Tools";
            case CLIPBOARD: return "Clipboard";
            case REMINDER: return "Reminder";
            case MEDS: return "Meds";
            default: return id;
        }
    }

    public static boolean isPanel(String id) {
        for (String p : PANELS) {
            if (p.equals(id)) return true;
        }
        return false;
    }

    public static boolean panelOn(Context c, String id) {
        boolean def = APPS.equals(id) || TASKS.equals(id) || TOOLS.equals(id) || CLIPBOARD.equals(id) || MEDS.equals(id);
        return prefs(c).getBoolean("panel_" + id, def);
    }

    public static void setPanel(Context c, String id, boolean on) {
        prefs(c).edit().putBoolean("panel_" + id, on).apply();
    }

    public static List<String> order(Context c) {
        List<String> out = new ArrayList<>();
        String raw = prefs(c).getString("order", "");
        if (!raw.isEmpty()) {
            try {
                JSONArray a = new JSONArray(raw);
                for (int i = 0; i < a.length(); i++) {
                    String id = a.getString(i);
                    if (isPanel(id) && !out.contains(id)) out.add(id);
                }
            } catch (JSONException ignored) {
            }
        }
        for (String id : PANELS) {
            if (!out.contains(id)) out.add(id);
        }
        return out;
    }

    public static void setOrder(Context c, List<String> ids) {
        JSONArray a = new JSONArray();
        for (String id : ids) a.put(id);
        prefs(c).edit().putString("order", a.toString()).apply();
    }

    public static List<String> enabled(Context c) {
        List<String> out = new ArrayList<>();
        for (String id : order(c)) {
            if (panelOn(c, id)) out.add(id);
        }
        if (out.isEmpty()) out.add(APPS);
        return out;
    }

    public static boolean rightSide(Context c) {
        return prefs(c).getBoolean("right", true);
    }

    public static void setRight(Context c, boolean right) {
        prefs(c).edit().putBoolean("right", right).apply();
    }

    public static int widthDp(Context c) {
        return prefs(c).getInt("w", 16);
    }

    public static int heightDp(Context c) {
        return prefs(c).getInt("h", 118);
    }

    public static float alpha(Context c) {
        return prefs(c).getFloat("a", 0.42f);
    }

    public static int color(Context c) {
        return prefs(c).getInt("color", 0xFFFFFFFF);
    }

    public static float yFrac(Context c) {
        return prefs(c).getFloat("y", 0.30f);
    }

    public static boolean locked(Context c) {
        return prefs(c).getBoolean("lock", false);
    }

    public static boolean alphaOrder(Context c) {
        return prefs(c).getBoolean("alpha", false);
    }

    public static void setAlphaOrder(Context c, boolean on) {
        prefs(c).edit().putBoolean("alpha", on).apply();
    }

    public static void setWidth(Context c, int v) {
        prefs(c).edit().putInt("w", v).apply();
    }

    public static void setHeight(Context c, int v) {
        prefs(c).edit().putInt("h", v).apply();
    }

    public static void setAlpha(Context c, float v) {
        prefs(c).edit().putFloat("a", v).apply();
    }

    public static void setColor(Context c, int v) {
        prefs(c).edit().putInt("color", v).apply();
    }

    public static void setY(Context c, float v) {
        prefs(c).edit().putFloat("y", Math.max(0.05f, Math.min(0.92f, v))).apply();
    }

    public static void setLocked(Context c, boolean v) {
        prefs(c).edit().putBoolean("lock", v).apply();
    }

    public static boolean pinsReady(Context c) {
        return prefs(c).getBoolean("pins_ready", false);
    }

    public static List<String> pins(Context c) {
        return readList(prefs(c).getString("pins", "[]"));
    }

    public static void setPins(Context c, List<String> pins) {
        prefs(c).edit().putString("pins", writeList(pins)).putBoolean("pins_ready", true).apply();
    }

    public static List<String> reminders(Context c) {
        return readList(prefs(c).getString("reminders", "[]"));
    }

    public static void setReminders(Context c, List<String> items) {
        prefs(c).edit().putString("reminders", writeList(items)).apply();
    }

    public static int pageWidthDp(String id) {
        switch (id) {
            case PEOPLE: return 196;
            case TASKS: return 214;
            case TOOLS: return 188;
            case CLIPBOARD: return 232;
            case REMINDER: return 232;
            case MEDS: return 276;
            default: return 84;
        }
    }

    public static void setError(Context c, String msg) {
        prefs(c).edit().putString("err", msg == null ? "" : msg).apply();
    }

    public static String error(Context c) {
        return prefs(c).getString("err", "");
    }

    public static boolean serviceEnabled(Context c) {
        String on = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (on == null || on.isEmpty()) return false;
        ComponentName cn = new ComponentName(c, EdgePanelService.class);
        return on.contains(cn.flattenToString()) || on.contains(cn.flattenToShortString());
    }

    private static List<String> readList(String raw) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(raw);
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (JSONException ignored) {
        }
        return out;
    }

    private static String writeList(List<String> items) {
        JSONArray a = new JSONArray();
        for (String p : items) a.put(p);
        return a.toString();
    }
}
