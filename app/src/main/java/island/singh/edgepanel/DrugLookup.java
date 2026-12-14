package island.singh.edgepanel;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * Looks up a medicine name on public NIH and FDA sites. The photo never leaves
 * the phone. Only the name is sent, and the answer is cached on the phone.
 */
public final class DrugLookup {
    private static final long FRESH_MS = 30L * 24L * 60L * 60L * 1000L;
    private static final String RX = "https://rxnav.nlm.nih.gov/REST/";
    private static final String FDA = "https://api.fda.gov/drug/label.json";
    private static final String DSLD = "https://api.ods.od.nih.gov/dsld/v9/";

    public static final class Info {
        public String typedName = "";
        public String normalizedName = "";
        public String rxcui = "";
        public boolean hasDrugLabel;
        public boolean supplementLike;
        public boolean networkError;
        public boolean fromCache;
        public String blurb = "";
        public String suggestedDirections = "";
        public String interactionText = "";
        public String source = "";
        public LabelFacts facts = new LabelFacts();
        public boolean mineral;
        public boolean bindsMinerals;
    }

    public interface Callback {
        void onDone(Info info);
    }

    private DrugLookup() {}

    public static void lookup(Context c, String name, Callback cb) {
        Context app = c.getApplicationContext();
        String typed = name == null ? "" : name.trim();
        new Thread(() -> {
            Info info = fetch(app, typed);
            new Handler(Looper.getMainLooper()).post(() -> {
                if (cb != null) cb.onDone(info);
            });
        }, "med-lookup").start();
    }

    public static void refreshWarnings(Context c) {
        List<MedStore.Med> meds = MedStore.meds(c);
        for (MedStore.Med med : meds) {
            LinkedHashSet<String> notes = new LinkedHashSet<>();
            for (MedStore.Med other : meds) {
                if (other.id.equals(med.id)) continue;
                String otherGeneric = other.normalizedName == null || other.normalizedName.isEmpty()
                        ? other.name : other.normalizedName;
                notes.addAll(MedRules.notes(labelName(med), med.interactionText, med.mineral, med.bindsMinerals,
                        med.minutes, other.name, otherGeneric, other.mineral, other.bindsMinerals, other.minutes));
            }
            med.warnings = notes.toArray(new String[0]);
        }
        MedStore.replaceAll(c, meds);
    }

    private static String labelName(MedStore.Med med) {
        if (med.normalizedName != null && !med.normalizedName.isEmpty()) return med.normalizedName;
        return med.name == null ? "" : med.name;
    }

    private static Info fetch(Context c, String typed) {
        Info cached = readCache(c, typed);
        if (cached != null && !cached.networkError && System.currentTimeMillis() - cachedStamp(c, typed) < FRESH_MS) {
            cached.fromCache = true;
            return cached;
        }
        Info info = new Info();
        info.typedName = typed;
        if (typed.isEmpty()) {
            info.blurb = "Type a name to look it up.";
            return info;
        }
        boolean online = false;
        try {
            normalize(info, typed);
            online = true;
            if (!fillFda(info)) fillSupplement(info);
        } catch (Exception e) {
            if (cached != null) {
                cached.fromCache = true;
                cached.networkError = true;
                if (!cached.blurb.startsWith("Showing saved")) {
                    cached.blurb = "Showing saved public information because the sites could not be reached. " + cached.blurb;
                }
                return cached;
            }
            info.networkError = true;
            info.blurb = "Could not reach the public drug sites. You can still set times from the directions you type.";
            info.mineral = MedRules.mineral(typed);
            info.bindsMinerals = MedRules.bindsMinerals(typed);
            return info;
        }
        if (!online) {
            info.blurb = "Could not reach the public drug sites. You can still set times from the directions you type.";
        }
        if (!info.mineral) info.mineral = MedRules.mineral(info.normalizedName) || MedRules.mineral(typed);
        if (!info.bindsMinerals) info.bindsMinerals = MedRules.bindsMinerals(info.normalizedName) || MedRules.bindsMinerals(typed);
        if (info.blurb == null || info.blurb.isEmpty()) {
            info.blurb = "No public drug or supplement label matched this name. Set the times from your bottle.";
            info.source = "none";
        }
        writeCache(c, typed, info);
        return info;
    }

    private static void normalize(Info info, String typed) throws Exception {
        String body = http(RX + "approximateTerm.json?maxEntries=8&term=" + enc(typed));
        if (body == null) return;
        JSONObject root = new JSONObject(body);
        JSONObject group = root.optJSONObject("approximateGroup");
        if (group == null) return;
        JSONArray cand = group.optJSONArray("candidate");
        if (cand == null) return;
        String rxcui = "";
        String name = "";
        for (int i = 0; i < cand.length(); i++) {
            JSONObject o = cand.optJSONObject(i);
            if (o == null) continue;
            String n = o.optString("name");
            if (n.isEmpty()) continue;
            if (name.isEmpty() || "RXNORM".equals(o.optString("source"))) {
                name = n;
                rxcui = o.optString("rxcui");
                if ("RXNORM".equals(o.optString("source"))) break;
            }
        }
        if (!rxcui.matches("\\d+")) return;
        info.rxcui = rxcui;
        info.normalizedName = name;
        String props = http(RX + "rxcui/" + rxcui + "/properties.json");
        if (props == null) return;
        JSONObject p = new JSONObject(props).optJSONObject("properties");
        if (p != null && !p.optString("name").isEmpty()) info.normalizedName = p.optString("name");
    }

    private static boolean fillFda(Info info) throws Exception {
        String[] names = new String[] {info.normalizedName, info.typedName};
        String[] fields = new String[] {"openfda.generic_name", "openfda.brand_name", "openfda.substance_name"};
        for (String name : names) {
            if (name == null || name.isEmpty()) continue;
            for (String field : fields) {
                String search = field + ":\"" + name.replace("\"", "") + "\"";
                String body = http(FDA + "?limit=1&search=" + enc(search));
                if (body == null) continue;
                JSONObject root = new JSONObject(body);
                JSONArray results = root.optJSONArray("results");
                if (results == null || results.length() == 0) continue;
                JSONObject label = results.optJSONObject(0);
                if (label == null) continue;
                applyFda(info, label);
                return true;
            }
        }
        return false;
    }

    private static void applyFda(Info info, JSONObject label) {
        info.hasDrugLabel = true;
        info.source = "FDA label";
        String warnings = join(label, "warnings", "boxed_warning", "do_not_use", "when_using",
                "information_for_patients", "patient_medication_information");
        String dosage = join(label, "dosage_and_administration");
        info.facts = LabelFacts.fromText(warnings, dosage);
        info.interactionText = cap(join(label, "drug_interactions"), 6000);
        info.suggestedDirections = firstTake(dosage);
        String shown = info.normalizedName.isEmpty() ? info.typedName : info.normalizedName;
        StringBuilder b = new StringBuilder();
        b.append("Found a public FDA label");
        if (!shown.isEmpty()) b.append(" for ").append(shown);
        b.append(". ");
        b.append(factSentences(info.facts));
        info.blurb = b.toString().trim();
        JSONObject openfda = label.optJSONObject("openfda");
        if (openfda != null) {
            JSONArray generic = openfda.optJSONArray("generic_name");
            if ((info.normalizedName == null || info.normalizedName.isEmpty()) && generic != null && generic.length() > 0) {
                info.normalizedName = generic.optString(0);
            }
        }
    }

    private static void fillSupplement(Info info) throws Exception {
        String q = info.normalizedName.isEmpty() ? info.typedName : info.normalizedName;
        String body = http(DSLD + "search-filter?pageSize=5&q=" + enc(q));
        if (body == null) {
            info.blurb = "No public drug or supplement label matched this name. Set the times from your bottle.";
            info.source = "none";
            return;
        }
        JSONObject root = new JSONObject(body);
        JSONArray hits = root.optJSONArray("hits");
        String id = bestHit(hits, q);
        if (id == null) {
            info.blurb = "No FDA drug label for this name, and no close match in the NIH supplement list. Set the times from your bottle.";
            info.source = "none";
            return;
        }
        String labelBody = http(DSLD + "label/" + id);
        info.supplementLike = true;
        info.source = "NIH supplement list";
        String use = "";
        if (labelBody != null) {
            JSONObject label = new JSONObject(labelBody);
            String full = label.optString("fullName");
            if (!full.isEmpty()) info.normalizedName = full;
            JSONArray statements = label.optJSONArray("statements");
            if (statements != null) {
                for (int i = 0; i < statements.length(); i++) {
                    JSONObject s = statements.optJSONObject(i);
                    if (s == null) continue;
                    String type = s.optString("type");
                    if (type.startsWith("Suggested")) use = s.optString("notes");
                }
            }
            JSONArray rows = label.optJSONArray("ingredientRows");
            if (rows != null) {
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject row = rows.optJSONObject(i);
                    if (row != null && MedRules.mineral(row.optString("name"))) info.mineral = true;
                }
            }
            info.facts = LabelFacts.fromText(use);
        }
        info.suggestedDirections = firstTake(use);
        StringBuilder b = new StringBuilder();
        b.append("No FDA drug label for this name. It does match a public supplement label");
        if (!info.normalizedName.isEmpty()) b.append(" (").append(info.normalizedName).append(")");
        b.append(". Supplements are often missing from the drug list. Use the directions on your bottle. ");
        if (!use.isEmpty()) {
            String shortUse = use.replace('\n', ' ').trim();
            if (shortUse.length() > 180) shortUse = shortUse.substring(0, 180) + "…";
            b.append("One public label says: ").append(shortUse).append(" That may be a different brand.");
        }
        info.blurb = b.toString().trim();
    }

    private static String bestHit(JSONArray hits, String query) {
        if (hits == null || query == null) return null;
        String q = query.toLowerCase(Locale.US).trim();
        String bestId = null;
        int best = 0;
        for (int i = 0; i < hits.length(); i++) {
            JSONObject hit = hits.optJSONObject(i);
            if (hit == null) continue;
            String id = hit.optString("_id");
            if (!id.matches("\\d+")) continue;
            JSONObject src = hit.optJSONObject("_source");
            String full = src == null ? "" : src.optString("fullName").toLowerCase(Locale.US);
            int score = 0;
            if (full.equals(q)) score = 3;
            else if (!full.isEmpty() && (full.contains(q) || q.contains(full))) score = 2;
            if (score > best) {
                best = score;
                bestId = id;
            }
        }
        return best >= 2 ? bestId : null;
    }

    private static String factSentences(LabelFacts f) {
        StringBuilder b = new StringBuilder();
        if (f.drowsy) b.append("It mentions drowsiness. ");
        if (f.stimulating) b.append("It mentions trouble sleeping. ");
        if (f.beforeBreakfast || f.emptyStomach) b.append("It says to take it on an empty stomach or before breakfast. ");
        else if (f.withFood) b.append("It says to take it with food. ");
        else if (f.afterMeals) b.append("It says to take it after a meal. ");
        if (f.bedtime) b.append("It says bedtime. ");
        else if (f.morning) b.append("It says morning. ");
        else if (f.evening) b.append("It says evening. ");
        return b.toString();
    }

    private static String firstTake(String dosage) {
        if (dosage == null || dosage.isEmpty()) return "";
        String flat = dosage.replace('\n', ' ').replaceAll("\\s+", " ").trim();
        int at = flat.toLowerCase(Locale.US).indexOf("take ");
        if (at < 0) at = flat.toLowerCase(Locale.US).indexOf("directions:");
        if (at < 0) return "";
        String s = flat.substring(at).trim();
        int dot = s.indexOf('.');
        if (dot > 20 && dot < 220) s = s.substring(0, dot + 1);
        if (s.length() > 220) s = s.substring(0, 220) + "…";
        return s;
    }

    private static String join(JSONObject o, String... keys) {
        StringBuilder b = new StringBuilder();
        for (String key : keys) {
            JSONArray a = o.optJSONArray(key);
            if (a != null) {
                for (int i = 0; i < a.length(); i++) {
                    if (b.length() > 0) b.append('\n');
                    b.append(a.optString(i));
                }
            } else if (o.has(key) && !o.isNull(key)) {
                String s = o.optString(key);
                if (!s.isEmpty()) {
                    if (b.length() > 0) b.append('\n');
                    b.append(s);
                }
            }
            if (b.length() > 20000) break;
        }
        return cap(b.toString(), 20000);
    }

    private static String cap(String s, int max) {
        if (s == null) return "";
        if (s.length() <= max) return s;
        return s.substring(0, max);
    }

    private static String http(String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(8000);
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("User-Agent", "EdgePanels/" + BuildConfig.VERSION_NAME + " (medication name lookup)");
        int code = conn.getResponseCode();
        InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        String body = read(in);
        conn.disconnect();
        if (code == 404) return null;
        if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
        return body;
    }

    private static String read(InputStream in) throws Exception {
        if (in == null) return "";
        try (InputStream stream = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = stream.read(buf)) >= 0) {
                out.write(buf, 0, n);
                if (out.size() > 1_000_000) break;
            }
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static String enc(String s) throws Exception {
        return URLEncoder.encode(s, StandardCharsets.UTF_8.name());
    }

    private static File cacheFile(Context c, String name) {
        File dir = new File(c.getFilesDir(), "drugcache");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, hash(name) + ".json");
    }

    private static String hash(String name) {
        try {
            byte[] dig = MessageDigest.getInstance("SHA-256")
                    .digest(name.toLowerCase(Locale.US).trim().getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 8; i++) b.append(String.format(Locale.US, "%02x", dig[i]));
            return b.toString();
        } catch (Exception e) {
            return Integer.toHexString(name.toLowerCase(Locale.US).hashCode());
        }
    }

    private static long cachedStamp(Context c, String name) {
        File f = cacheFile(c, name);
        return f.exists() ? f.lastModified() : 0;
    }

    private static Info readCache(Context c, String name) {
        File f = cacheFile(c, name);
        if (!f.exists()) return null;
        try {
            byte[] buf;
            try (FileInputStream in = new FileInputStream(f); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] tmp = new byte[4096];
                int n;
                while ((n = in.read(tmp)) >= 0) out.write(tmp, 0, n);
                buf = out.toByteArray();
            }
            JSONObject o = new JSONObject(new String(buf, StandardCharsets.UTF_8));
            Info info = new Info();
            info.typedName = o.optString("typedName");
            info.normalizedName = o.optString("normalizedName");
            info.rxcui = o.optString("rxcui");
            info.hasDrugLabel = o.optBoolean("hasDrugLabel");
            info.supplementLike = o.optBoolean("supplementLike");
            info.blurb = o.optString("blurb");
            info.suggestedDirections = o.optString("suggestedDirections");
            info.interactionText = o.optString("interactionText");
            info.source = o.optString("source");
            info.mineral = o.optBoolean("mineral");
            info.bindsMinerals = o.optBoolean("bindsMinerals");
            info.facts = LabelFacts.fromText();
            info.facts.drowsy = o.optBoolean("drowsy");
            info.facts.stimulating = o.optBoolean("stimulating");
            info.facts.avoidBed = o.optBoolean("avoidBed");
            info.facts.beforeBreakfast = o.optBoolean("beforeBreakfast");
            info.facts.emptyStomach = o.optBoolean("emptyStomach");
            info.facts.withFood = o.optBoolean("withFood");
            info.facts.afterMeals = o.optBoolean("afterMeals");
            info.facts.bedtime = o.optBoolean("bedtime");
            info.facts.morning = o.optBoolean("morning");
            info.facts.evening = o.optBoolean("evening");
            return info;
        } catch (Exception e) {
            return null;
        }
    }

    private static void writeCache(Context c, String name, Info info) {
        JSONObject o = new JSONObject();
        try {
            o.put("typedName", info.typedName);
            o.put("normalizedName", info.normalizedName);
            o.put("rxcui", info.rxcui);
            o.put("hasDrugLabel", info.hasDrugLabel);
            o.put("supplementLike", info.supplementLike);
            o.put("blurb", info.blurb);
            o.put("suggestedDirections", info.suggestedDirections);
            o.put("interactionText", info.interactionText);
            o.put("source", info.source);
            o.put("mineral", info.mineral);
            o.put("bindsMinerals", info.bindsMinerals);
            LabelFacts f = info.facts == null ? new LabelFacts() : info.facts;
            o.put("drowsy", f.drowsy);
            o.put("stimulating", f.stimulating);
            o.put("avoidBed", f.avoidBed);
            o.put("beforeBreakfast", f.beforeBreakfast);
            o.put("emptyStomach", f.emptyStomach);
            o.put("withFood", f.withFood);
            o.put("afterMeals", f.afterMeals);
            o.put("bedtime", f.bedtime);
            o.put("morning", f.morning);
            o.put("evening", f.evening);
            try (FileOutputStream out = new FileOutputStream(cacheFile(c, name))) {
                out.write(o.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        }
    }
}
