package island.singh.edgepanel;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Medication list, dose history, and day times. Stored only in app-private files. */
public final class MedStore {
    private static final Object LOCK = new Object();
    private static final String FILE = "meds.json";

    public static final class Med {
        public String id = "";
        public String name = "";
        public String strength = "";
        public String directions = "";
        public String notes = "";
        public Integer count;
        public Integer refills;
        public int perDose = 1;
        public boolean asNeeded;
        public int[] minutes = new int[0];
        public String[] reasons = new String[0];
        public boolean drowsy;
        public boolean stimulating;
        public boolean avoidBed;
        public boolean beforeBreakfast;
        public boolean emptyStomach;
        public boolean withFood;
        public boolean afterMeals;
        public boolean bedtime;
        public boolean morning;
        public boolean evening;
        public boolean mineral;
        public boolean bindsMinerals;
        public boolean hasDrugLabel;
        public boolean supplementLike;
        public String rxcui = "";
        public String normalizedName = "";
        public String blurb = "";
        public String interactionText = "";
        public String source = "";
        public String[] warnings = new String[0];
        public String photo = "";
        public long createdAt;
        public long updatedAt;

        LabelFacts facts() {
            LabelFacts f = new LabelFacts();
            f.drowsy = drowsy;
            f.stimulating = stimulating;
            f.avoidBed = avoidBed;
            f.beforeBreakfast = beforeBreakfast;
            f.emptyStomach = emptyStomach;
            f.withFood = withFood;
            f.afterMeals = afterMeals;
            f.bedtime = bedtime;
            f.morning = morning;
            f.evening = evening;
            return f;
        }

        void applyFacts(LabelFacts f) {
            if (f == null) return;
            drowsy = f.drowsy;
            stimulating = f.stimulating;
            avoidBed = f.avoidBed;
            beforeBreakfast = f.beforeBreakfast;
            emptyStomach = f.emptyStomach;
            withFood = f.withFood;
            afterMeals = f.afterMeals;
            bedtime = f.bedtime;
            morning = f.morning;
            evening = f.evening;
        }
    }

    public static final class Log {
        public String medId = "";
        public String day = "";
        public int minute;
        public boolean extra;
        /** True when this log records a skipped dose, not a dose that was taken. */
        public boolean skipped;
        public long at;
        public int countDelta;
    }

    public static final class Snooze {
        public String medId = "";
        public String day = "";
        public int minute;
        public long until;
    }

    public static final class DayPlan {
        public int wake = 7 * 60;
        public int breakfast = 8 * 60;
        public int lunch = 12 * 60 + 30;
        public int dinner = 18 * 60 + 30;
        public int bed = 22 * 60 + 30;
    }

    private MedStore() {}

    public static List<Med> meds(Context c) {
        synchronized (LOCK) {
            return readMeds(root(c));
        }
    }

    public static Med find(Context c, String id) {
        if (id == null) return null;
        for (Med med : meds(c)) {
            if (id.equals(med.id)) return med;
        }
        return null;
    }

    public static void save(Context c, Med med) {
        synchronized (LOCK) {
            JSONObject root = root(c);
            if (med.id == null || med.id.isEmpty()) med.id = UUID.randomUUID().toString();
            long now = System.currentTimeMillis();
            if (med.createdAt == 0) med.createdAt = now;
            med.updatedAt = now;
            if (med.perDose < 1) med.perDose = 1;
            JSONArray arr = root.optJSONArray("meds");
            if (arr == null) arr = new JSONArray();
            JSONArray next = new JSONArray();
            boolean found = false;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && med.id.equals(o.optString("id"))) {
                    next.put(toJson(med));
                    found = true;
                } else if (o != null) next.put(o);
            }
            if (!found) next.put(toJson(med));
            try {
                root.put("meds", next);
            } catch (JSONException ignored) {
            }
            write(c, root);
        }
    }

    public static void replaceAll(Context c, List<Med> meds) {
        synchronized (LOCK) {
            JSONObject root = root(c);
            JSONArray arr = new JSONArray();
            if (meds != null) {
                for (Med med : meds) arr.put(toJson(med));
            }
            try {
                root.put("meds", arr);
            } catch (JSONException ignored) {
            }
            write(c, root);
        }
    }

    public static void delete(Context c, String id) {
        if (id == null) return;
        synchronized (LOCK) {
            JSONObject root = root(c);
            JSONArray arr = root.optJSONArray("meds");
            JSONArray next = new JSONArray();
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null && !id.equals(o.optString("id"))) next.put(o);
                }
            }
            JSONArray logs = root.optJSONArray("logs");
            JSONArray kept = new JSONArray();
            if (logs != null) {
                for (int i = 0; i < logs.length(); i++) {
                    JSONObject o = logs.optJSONObject(i);
                    if (o != null && !id.equals(o.optString("medId"))) kept.put(o);
                }
            }
            try {
                root.put("meds", next);
                root.put("logs", kept);
            } catch (JSONException ignored) {
            }
            dropSnoozes(root, id, null, -1);
            write(c, root);
        }
        File photo = new File(photoDir(c), id + ".jpg");
        if (photo.exists()) photo.delete();
    }

    public static boolean isTaken(Context c, String medId, String day, int minute) {
        for (Log log : logs(c)) {
            if (!log.extra && !log.skipped && medId.equals(log.medId) && day.equals(log.day) && log.minute == minute) {
                return true;
            }
        }
        return false;
    }

    public static boolean isSkipped(Context c, String medId, String day, int minute) {
        for (Log log : logs(c)) {
            if (!log.extra && log.skipped && medId.equals(log.medId) && day.equals(log.day) && log.minute == minute) {
                return true;
            }
        }
        return false;
    }

    public static int extraCount(Context c, String medId, String day) {
        int n = 0;
        for (Log log : logs(c)) {
            if (log.extra && medId.equals(log.medId) && day.equals(log.day)) n++;
        }
        return n;
    }

    public static void markTaken(Context c, String medId, String day, int minute, boolean extra) {
        synchronized (LOCK) {
            JSONObject root = root(c);
            Med med = findIn(root, medId);
            if (med == null || day == null) return;
            if (!extra && already(root, medId, day, minute)) return;
            Log log = new Log();
            log.medId = medId;
            log.day = day;
            log.minute = minute;
            log.extra = extra;
            log.at = System.currentTimeMillis();
            if (med.count != null) {
                int next = med.count - Math.max(1, med.perDose);
                if (next < 0) next = 0;
                log.countDelta = med.count - next;
                med.count = next;
                replaceMed(root, med);
            }
            JSONArray logs = root.optJSONArray("logs");
            if (logs == null) logs = new JSONArray();
            logs.put(toJson(log));
            while (logs.length() > 400) logs.remove(0);
            try {
                root.put("logs", logs);
            } catch (JSONException ignored) {
            }
            dropSnoozes(root, medId, day, extra ? -1 : minute);
            write(c, root);
        }
    }

    /** Records the dose as skipped. Does not change how many are left in the bottle. */
    public static void markSkipped(Context c, String medId, String day, int minute) {
        synchronized (LOCK) {
            JSONObject root = root(c);
            Med med = findIn(root, medId);
            if (med == null || day == null) return;
            if (already(root, medId, day, minute)) return;
            Log log = new Log();
            log.medId = medId;
            log.day = day;
            log.minute = minute;
            log.extra = false;
            log.skipped = true;
            log.at = System.currentTimeMillis();
            JSONArray logs = root.optJSONArray("logs");
            if (logs == null) logs = new JSONArray();
            logs.put(toJson(log));
            while (logs.length() > 400) logs.remove(0);
            try {
                root.put("logs", logs);
            } catch (JSONException ignored) {
            }
            dropSnoozes(root, medId, day, minute);
            write(c, root);
        }
    }

    public static void undoTaken(Context c, String medId, String day, int minute, boolean extra) {
        synchronized (LOCK) {
            JSONObject root = root(c);
            JSONArray logs = root.optJSONArray("logs");
            if (logs == null) return;
            int drop = -1;
            for (int i = logs.length() - 1; i >= 0; i--) {
                JSONObject o = logs.optJSONObject(i);
                if (o == null) continue;
                boolean same = medId.equals(o.optString("medId")) && day.equals(o.optString("day"))
                        && o.optBoolean("extra") == extra;
                if (same && (extra || o.optInt("minute") == minute)) {
                    drop = i;
                    break;
                }
            }
            if (drop < 0) return;
            JSONObject removed = logs.optJSONObject(drop);
            logs.remove(drop);
            int delta = removed == null ? 0 : removed.optInt("countDelta");
            if (delta > 0) {
                Med med = findIn(root, medId);
                if (med != null && med.count != null) {
                    med.count = med.count + delta;
                    replaceMed(root, med);
                }
            }
            try {
                root.put("logs", logs);
            } catch (JSONException ignored) {
            }
            write(c, root);
        }
    }

    public static List<Log> logs(Context c) {
        synchronized (LOCK) {
            List<Log> out = new ArrayList<>();
            JSONArray arr = root(c).optJSONArray("logs");
            if (arr == null) return out;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Log log = new Log();
                log.medId = o.optString("medId");
                log.day = o.optString("day");
                log.minute = o.optInt("minute");
                log.extra = o.optBoolean("extra");
                log.skipped = o.optBoolean("skipped");
                log.at = o.optLong("at");
                log.countDelta = o.optInt("countDelta");
                out.add(log);
            }
            return out;
        }
    }

    public static void snooze(Context c, String medId, String day, int minute, long until) {
        synchronized (LOCK) {
            JSONObject root = root(c);
            dropSnoozes(root, medId, day, minute);
            JSONArray arr = root.optJSONArray("snoozes");
            if (arr == null) arr = new JSONArray();
            JSONObject o = new JSONObject();
            try {
                o.put("medId", medId);
                o.put("day", day);
                o.put("minute", minute);
                o.put("until", until);
                arr.put(o);
                root.put("snoozes", arr);
            } catch (JSONException ignored) {
            }
            write(c, root);
        }
    }

    public static void clearSnooze(Context c, String medId, String day, int minute) {
        synchronized (LOCK) {
            JSONObject root = root(c);
            dropSnoozes(root, medId, day, minute);
            write(c, root);
        }
    }

    public static long snoozedUntil(Context c, String medId, String day, int minute) {
        long now = System.currentTimeMillis();
        long best = 0;
        for (Snooze s : snoozes(c)) {
            if (medId.equals(s.medId) && day.equals(s.day) && s.minute == minute && s.until > now) {
                best = Math.max(best, s.until);
            }
        }
        return best;
    }

    public static List<Snooze> snoozes(Context c) {
        synchronized (LOCK) {
            List<Snooze> out = new ArrayList<>();
            JSONArray arr = root(c).optJSONArray("snoozes");
            if (arr == null) return out;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Snooze s = new Snooze();
                s.medId = o.optString("medId");
                s.day = o.optString("day");
                s.minute = o.optInt("minute");
                s.until = o.optLong("until");
                out.add(s);
            }
            return out;
        }
    }

    public static void markSeen(Context c, String key) {
        synchronized (LOCK) {
            JSONObject root = root(c);
            JSONArray arr = root.optJSONArray("seen");
            if (arr == null) arr = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                if (key.equals(arr.optString(i))) return;
            }
            arr.put(key);
            while (arr.length() > 200) arr.remove(0);
            try {
                root.put("seen", arr);
            } catch (JSONException ignored) {
            }
            write(c, root);
        }
    }

    public static boolean seen(Context c, String key) {
        synchronized (LOCK) {
            JSONArray arr = root(c).optJSONArray("seen");
            if (arr == null) return false;
            for (int i = 0; i < arr.length(); i++) {
                if (key.equals(arr.optString(i))) return true;
            }
            return false;
        }
    }

    public static DayPlan day(Context c) {
        synchronized (LOCK) {
            JSONObject root = root(c);
            DayPlan d = new DayPlan();
            d.wake = root.optInt("wake", d.wake);
            d.breakfast = root.optInt("breakfast", d.breakfast);
            d.lunch = root.optInt("lunch", d.lunch);
            d.dinner = root.optInt("dinner", d.dinner);
            d.bed = root.optInt("bed", d.bed);
            return d;
        }
    }

    public static void setDay(Context c, int wake, int breakfast, int lunch, int dinner, int bed) {
        synchronized (LOCK) {
            JSONObject root = root(c);
            try {
                root.put("wake", wake);
                root.put("breakfast", breakfast);
                root.put("lunch", lunch);
                root.put("dinner", dinner);
                root.put("bed", bed);
            } catch (JSONException ignored) {
            }
            write(c, root);
        }
    }

    public static File photoFile(Context c, Med med) {
        if (med == null || med.photo == null || med.photo.isEmpty()) return null;
        File f = new File(photoDir(c), med.photo);
        return f.exists() ? f : null;
    }

    public static void attachPhoto(Context c, Med med, File src) {
        if (med == null || med.id == null || src == null || !src.exists()) return;
        File dir = photoDir(c);
        if (!dir.exists() && !dir.mkdirs()) return;
        File dest = new File(dir, med.id + ".jpg");
        if (!src.getAbsolutePath().equals(dest.getAbsolutePath())) {
            try (InputStream in = new FileInputStream(src); FileOutputStream out = new FileOutputStream(dest)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
            } catch (Exception e) {
                return;
            }
            if (src.getName().startsWith("inbox-")) src.delete();
        }
        med.photo = dest.getName();
        save(c, med);
    }

    public static File newInbox(Context c) {
        File dir = photoDir(c);
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, "inbox-" + System.currentTimeMillis() + ".jpg");
    }

    public static void cleanupInbox(Context c) {
        File dir = photoDir(c);
        File[] files = dir.listFiles();
        if (files == null) return;
        long cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L;
        for (File f : files) {
            if (f.getName().startsWith("inbox-") && f.lastModified() < cutoff) f.delete();
        }
    }

    public static boolean ownedPhoto(Context c, File file) {
        if (file == null) return false;
        try {
            String path = file.getCanonicalPath();
            String root = photoDir(c).getCanonicalPath();
            return path.startsWith(root + File.separator);
        } catch (Exception e) {
            return false;
        }
    }

    private static File photoDir(Context c) {
        return new File(c.getFilesDir(), "medphotos");
    }

    private static JSONObject root(Context c) {
        File f = new File(c.getFilesDir(), FILE);
        if (!f.exists()) return fresh();
        try {
            byte[] buf = readBytes(f);
            if (buf.length == 0) return fresh();
            return new JSONObject(new String(buf, StandardCharsets.UTF_8));
        } catch (Exception e) {
            File bak = new File(c.getFilesDir(), "meds.json.bak");
            if (!bak.exists()) f.renameTo(bak);
            return fresh();
        }
    }

    private static JSONObject fresh() {
        JSONObject o = new JSONObject();
        try {
            o.put("wake", 7 * 60);
            o.put("breakfast", 8 * 60);
            o.put("lunch", 12 * 60 + 30);
            o.put("dinner", 18 * 60 + 30);
            o.put("bed", 22 * 60 + 30);
            o.put("meds", new JSONArray());
            o.put("logs", new JSONArray());
            o.put("snoozes", new JSONArray());
            o.put("seen", new JSONArray());
        } catch (JSONException ignored) {
        }
        return o;
    }

    private static void write(Context c, JSONObject root) {
        File dir = c.getFilesDir();
        File tmp = new File(dir, "meds.json.tmp");
        File dest = new File(dir, FILE);
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(root.toString().getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (Exception e) {
            return;
        }
        if (!tmp.renameTo(dest)) {
            try (FileOutputStream out = new FileOutputStream(dest)) {
                out.write(root.toString().getBytes(StandardCharsets.UTF_8));
            } catch (Exception ignored) {
            }
            tmp.delete();
        }
    }

    private static List<Med> readMeds(JSONObject root) {
        List<Med> out = new ArrayList<>();
        JSONArray arr = root.optJSONArray("meds");
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) out.add(fromJson(o));
        }
        Collections.sort(out, DISPLAY_ORDER);
        return out;
    }

    /** Earliest reminder minute, or -1 when the medicine has no time. */
    public static int earliestMinute(Med med) {
        if (med == null || med.minutes == null || med.minutes.length == 0) return -1;
        int best = -1;
        for (int minute : med.minutes) {
            if (minute < 0 || minute > 1439) continue;
            if (best < 0 || minute < best) best = minute;
        }
        return best;
    }

    /** Earliest reminder first. Medicines with no time, including as-needed ones, go last. */
    public static final Comparator<Med> DISPLAY_ORDER = (a, b) -> {
        int ta = earliestMinute(a);
        int tb = earliestMinute(b);
        if (ta < 0 && tb >= 0) return 1;
        if (tb < 0 && ta >= 0) return -1;
        if (ta >= 0 && tb >= 0 && ta != tb) return Integer.compare(ta, tb);
        String na = a == null || a.name == null ? "" : a.name;
        String nb = b == null || b.name == null ? "" : b.name;
        int name = na.compareToIgnoreCase(nb);
        if (name != 0) return name;
        String ia = a == null || a.id == null ? "" : a.id;
        String ib = b == null || b.id == null ? "" : b.id;
        return ia.compareTo(ib);
    };

    private static Med findIn(JSONObject root, String id) {
        for (Med med : readMeds(root)) {
            if (id.equals(med.id)) return med;
        }
        return null;
    }

    private static void replaceMed(JSONObject root, Med med) {
        JSONArray arr = root.optJSONArray("meds");
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && med.id.equals(o.optString("id"))) {
                try {
                    arr.put(i, toJson(med));
                } catch (JSONException ignored) {
                }
                return;
            }
        }
    }

    private static boolean already(JSONObject root, String medId, String day, int minute) {
        JSONArray logs = root.optJSONArray("logs");
        if (logs == null) return false;
        for (int i = 0; i < logs.length(); i++) {
            JSONObject o = logs.optJSONObject(i);
            if (o == null || o.optBoolean("extra")) continue;
            if (medId.equals(o.optString("medId")) && day.equals(o.optString("day")) && o.optInt("minute") == minute) {
                return true;
            }
        }
        return false;
    }

    private static void dropSnoozes(JSONObject root, String medId, String day, int minute) {
        JSONArray arr = root.optJSONArray("snoozes");
        if (arr == null) return;
        JSONArray next = new JSONArray();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            boolean sameMed = medId.equals(o.optString("medId"));
            boolean sameSlot = day != null && day.equals(o.optString("day")) && o.optInt("minute") == minute;
            if (sameMed && (day == null || sameSlot)) continue;
            next.put(o);
        }
        try {
            root.put("snoozes", next);
        } catch (JSONException ignored) {
        }
    }

    private static JSONObject toJson(Med med) {
        JSONObject o = new JSONObject();
        try {
            o.put("id", med.id);
            o.put("name", med.name);
            o.put("strength", med.strength);
            o.put("directions", med.directions);
            o.put("notes", med.notes);
            if (med.count != null) o.put("count", med.count);
            if (med.refills != null) o.put("refills", med.refills);
            o.put("perDose", med.perDose);
            o.put("asNeeded", med.asNeeded);
            o.put("minutes", ints(med.minutes));
            o.put("reasons", strings(med.reasons));
            o.put("drowsy", med.drowsy);
            o.put("stimulating", med.stimulating);
            o.put("avoidBed", med.avoidBed);
            o.put("beforeBreakfast", med.beforeBreakfast);
            o.put("emptyStomach", med.emptyStomach);
            o.put("withFood", med.withFood);
            o.put("afterMeals", med.afterMeals);
            o.put("bedtime", med.bedtime);
            o.put("morning", med.morning);
            o.put("evening", med.evening);
            o.put("mineral", med.mineral);
            o.put("bindsMinerals", med.bindsMinerals);
            o.put("hasDrugLabel", med.hasDrugLabel);
            o.put("supplementLike", med.supplementLike);
            o.put("rxcui", med.rxcui);
            o.put("normalizedName", med.normalizedName);
            o.put("blurb", med.blurb);
            o.put("interactionText", med.interactionText);
            o.put("source", med.source);
            o.put("warnings", strings(med.warnings));
            o.put("photo", med.photo);
            o.put("createdAt", med.createdAt);
            o.put("updatedAt", med.updatedAt);
        } catch (JSONException ignored) {
        }
        return o;
    }

    private static Med fromJson(JSONObject o) {
        Med med = new Med();
        med.id = o.optString("id");
        med.name = o.optString("name");
        med.strength = o.optString("strength");
        med.directions = o.optString("directions");
        med.notes = o.optString("notes");
        if (o.has("count") && !o.isNull("count")) med.count = o.optInt("count");
        if (o.has("refills") && !o.isNull("refills")) med.refills = o.optInt("refills");
        med.perDose = Math.max(1, o.optInt("perDose", 1));
        med.asNeeded = o.optBoolean("asNeeded");
        med.minutes = ints(o.optJSONArray("minutes"));
        med.reasons = strings(o.optJSONArray("reasons"));
        med.drowsy = o.optBoolean("drowsy");
        med.stimulating = o.optBoolean("stimulating");
        med.avoidBed = o.optBoolean("avoidBed");
        med.beforeBreakfast = o.optBoolean("beforeBreakfast");
        med.emptyStomach = o.optBoolean("emptyStomach");
        med.withFood = o.optBoolean("withFood");
        med.afterMeals = o.optBoolean("afterMeals");
        med.bedtime = o.optBoolean("bedtime");
        med.morning = o.optBoolean("morning");
        med.evening = o.optBoolean("evening");
        med.mineral = o.optBoolean("mineral");
        med.bindsMinerals = o.optBoolean("bindsMinerals");
        med.hasDrugLabel = o.optBoolean("hasDrugLabel");
        med.supplementLike = o.optBoolean("supplementLike");
        med.rxcui = o.optString("rxcui");
        med.normalizedName = o.optString("normalizedName");
        med.blurb = o.optString("blurb");
        med.interactionText = o.optString("interactionText");
        med.source = o.optString("source");
        med.warnings = strings(o.optJSONArray("warnings"));
        med.photo = o.optString("photo");
        med.createdAt = o.optLong("createdAt");
        med.updatedAt = o.optLong("updatedAt");
        return med;
    }

    private static JSONObject toJson(Log log) {
        JSONObject o = new JSONObject();
        try {
            o.put("medId", log.medId);
            o.put("day", log.day);
            o.put("minute", log.minute);
            o.put("extra", log.extra);
            o.put("skipped", log.skipped);
            o.put("at", log.at);
            o.put("countDelta", log.countDelta);
        } catch (JSONException ignored) {
        }
        return o;
    }

    private static JSONArray ints(int[] values) {
        JSONArray a = new JSONArray();
        if (values != null) for (int v : values) a.put(v);
        return a;
    }

    private static int[] ints(JSONArray a) {
        if (a == null) return new int[0];
        int[] out = new int[a.length()];
        for (int i = 0; i < a.length(); i++) out[i] = a.optInt(i);
        return out;
    }

    private static JSONArray strings(String[] values) {
        JSONArray a = new JSONArray();
        if (values != null) for (String v : values) a.put(v == null ? "" : v);
        return a;
    }

    private static String[] strings(JSONArray a) {
        if (a == null) return new String[0];
        String[] out = new String[a.length()];
        for (int i = 0; i < a.length(); i++) out[i] = a.optString(i);
        return out;
    }

    private static byte[] readBytes(File f) throws Exception {
        try (InputStream in = new FileInputStream(f); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }
}
