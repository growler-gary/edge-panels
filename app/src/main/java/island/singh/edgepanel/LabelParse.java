package island.singh.edgepanel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns words read off a label into fields a person can correct. */
public final class LabelParse {
    private static final Pattern STRENGTH = Pattern.compile(
            "(?i)\\b(\\d+(?:\\.\\d+)?)\\s*(mg|mcg|μg|µg|g|iu|ml|%)\\b");
    private static final Pattern QTY = Pattern.compile(
            "(?i)\\b(?:qty|quantity)\\s*[:.]?\\s*(\\d{1,4})\\b");
    private static final Pattern COUNT = Pattern.compile(
            "(?i)\\b(\\d{1,4})\\s*(?:tablets?|capsules?|softgels?|caplets?|pills?|count)\\b");
    private static final Pattern REFILLS = Pattern.compile(
            "(?i)\\brefills?\\s*[:.]?\\s*(\\d{1,2})\\b");
    private static final Pattern NO_REFILLS = Pattern.compile("(?i)\\bno\\s+refills?\\b");
    private static final Pattern PER_DOSE = Pattern.compile(
            "(?i)\\btake\\s+(\\d{1,2})\\s+(?:tablet|capsule|softgel|caplet|pill|puff|drop|ml)s?\\b");

    public static final class Draft {
        public String name = "";
        public String strength = "";
        public String directions = "";
        public Integer count;
        public Integer refills;
        public int perDose = 1;
        public String raw = "";
    }

    private LabelParse() {}

    public static Draft parse(String raw) {
        Draft d = new Draft();
        d.raw = raw == null ? "" : raw;
        String text = d.raw.replace('\r', '\n');
        text = text.replaceAll("(?i)\\s+(?=(take|qty|quantity|refills?|ndc|directions|suggested use|sig)\\b)", "\n");
        List<String> lines = new ArrayList<>();
        for (String line : text.split("\n")) {
            String t = line.trim().replaceAll("\\s+", " ");
            if (!t.isEmpty()) lines.add(t);
        }
        if (lines.isEmpty()) return d;

        int strengthAt = -1;
        Matcher strength = null;
        for (int i = 0; i < lines.size(); i++) {
            Matcher m = STRENGTH.matcher(lines.get(i));
            if (m.find() && lines.get(i).length() < 48) {
                strengthAt = i;
                strength = m;
                break;
            }
        }
        if (strength == null) {
            Matcher m = STRENGTH.matcher(text);
            if (m.find()) strength = m;
        }
        if (strength != null) d.strength = prettyStrength(strength.group(1), strength.group(2));

        String nameLine = "";
        for (int i = (strengthAt < 0 ? lines.size() : strengthAt) - 1; i >= 0; i--) {
            String line = lines.get(i);
            if (junk(line) || header(line) || directionLine(line)) continue;
            nameLine = line;
            break;
        }
        if (nameLine.isEmpty() && strengthAt >= 0) nameLine = lines.get(strengthAt);
        if (nameLine.isEmpty()) {
            for (String line : lines) {
                if (junk(line) || header(line) || directionLine(line)) continue;
                if (STRENGTH.matcher(line).find() && line.length() < 48) continue;
                nameLine = line;
                break;
            }
        }
        d.name = cleanName(nameLine);

        StringBuilder dir = new StringBuilder();
        boolean capture = false;
        for (String line : lines) {
            String low = line.toLowerCase(Locale.US);
            if (header(line) && (low.startsWith("direction") || low.startsWith("suggested") || low.startsWith("sig"))) {
                capture = true;
                String rest = line.replaceFirst("(?i)^(directions|suggested use|sig)\\s*:?\\s*", "").trim();
                if (!rest.isEmpty() && !header(rest)) {
                    if (dir.length() > 0) dir.append(' ');
                    dir.append(rest);
                }
                continue;
            }
            if (directionLine(line)) capture = true;
            if (!capture) continue;
            if (junk(line) || qtyLine(line) || stopLine(line)) {
                if (dir.length() > 0) break;
                continue;
            }
            if (dir.length() > 0) dir.append(' ');
            dir.append(line);
            if (dir.length() > 280) break;
        }
        d.directions = dir.toString().trim();

        Matcher qty = QTY.matcher(text);
        if (qty.find()) d.count = Integer.parseInt(qty.group(1));
        else {
            for (String line : lines) {
                if (line.toLowerCase(Locale.US).startsWith("take")) continue;
                Matcher c = COUNT.matcher(line);
                if (c.find()) {
                    d.count = Integer.parseInt(c.group(1));
                    break;
                }
            }
        }
        if (NO_REFILLS.matcher(text).find()) d.refills = 0;
        else {
            Matcher r = REFILLS.matcher(text);
            if (r.find()) d.refills = Integer.parseInt(r.group(1));
        }
        Matcher dose = PER_DOSE.matcher(d.directions.isEmpty() ? text : d.directions);
        if (dose.find()) d.perDose = Math.max(1, Integer.parseInt(dose.group(1)));
        return d;
    }

    private static String prettyStrength(String num, String unit) {
        String u = unit.toLowerCase(Locale.US);
        if (u.equals("μg") || u.equals("µg")) u = "mcg";
        if (u.equals("iu")) u = "IU";
        return num + " " + u;
    }

    private static String cleanName(String line) {
        if (line == null) return "";
        String name = line.replaceFirst("(?i)^(.+?)\\s+\\d+(?:\\.\\d+)?\\s*(?:mg|mcg|μg|µg|g|iu|ml|%).*$", "$1");
        name = name.replaceAll("(?i)\\s+(tablets?|capsules?|softgels?|caplets?|gelcaps?|usp)$", "");
        name = name.trim();
        if (name.equals(name.toUpperCase(Locale.US)) && name.length() > 2) {
            String[] parts = name.toLowerCase(Locale.US).split("\\s+");
            StringBuilder b = new StringBuilder();
            for (String p : parts) {
                if (p.isEmpty()) continue;
                if (b.length() > 0) b.append(' ');
                b.append(Character.toUpperCase(p.charAt(0)));
                if (p.length() > 1) b.append(p.substring(1));
            }
            name = b.toString();
        }
        return name;
    }

    private static boolean header(String line) {
        return line.matches("(?i)(directions|suggested use|sig)\\s*:?\\s*")
                || line.matches("(?i)(warnings|uses|purpose|other information)\\s*:?");
    }

    private static boolean directionLine(String line) {
        String l = line.toLowerCase(Locale.US);
        return l.startsWith("take ") || l.startsWith("give ") || l.startsWith("apply ")
                || l.startsWith("inhale") || l.startsWith("instill") || l.startsWith("chew ")
                || l.startsWith("dissolve") || l.contains(" by mouth")
                || l.contains("every ") || l.contains("times a day") || l.contains("twice")
                || l.contains("once daily") || l.contains("at bedtime") || l.contains("with food")
                || l.startsWith("sig");
    }

    private static boolean qtyLine(String line) {
        String l = line.toLowerCase(Locale.US);
        return l.startsWith("qty") || l.startsWith("quantity") || l.startsWith("refill")
                || l.startsWith("ndc");
    }

    private static boolean stopLine(String line) {
        String l = line.toLowerCase(Locale.US);
        return l.startsWith("warning") || l.startsWith("do not") || l.startsWith("ask a doctor")
                || l.startsWith("inactive") || l.startsWith("keep out");
    }

    private static boolean junk(String line) {
        String l = line.toLowerCase(Locale.US);
        if (l.contains("drug facts") || l.contains("supplement facts")) return true;
        if (l.contains("distributed") || l.contains("manufactured") || l.contains("questions or comments")) return true;
        if (l.contains("1-800") || l.contains("www.") || l.contains("http")) return true;
        if (l.contains("pharmacy") || l.contains("drugstore")) return true;
        if (l.contains("keep out of reach") || l.contains("inactive ingredient")) return true;
        if (l.matches(".*\\b(ndc|lot|exp|expires)\\b.*") && l.length() < 40) return true;
        if (l.matches("^[\\d\\s\\-./:#]+$")) return true;
        return l.matches("(?i)(other information|purpose|warnings|uses)\\s*:?") && l.length() < 28;
    }
}
