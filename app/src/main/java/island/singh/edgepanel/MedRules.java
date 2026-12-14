package island.singh.edgepanel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * General spacing notes printed on many labels, plus a check that one
 * public label names another medicine you take. This is not a full
 * interaction list.
 */
public final class MedRules {
    private static final String[] MINERALS = {
            "calcium", "iron", "ferrous", "zinc", "magnesium", "aluminum", "aluminium", "multivitamin"
    };
    private static final String[] BINDERS = {
            "levothyroxine", "synthroid", "doxycycline", "tetracycline", "minocycline",
            "ciprofloxacin", "levofloxacin", "moxifloxacin", "alendronate", "risedronate", "ibandronate"
    };

    private MedRules() {}

    public static boolean mineral(String name) {
        return word(name, MINERALS);
    }

    public static boolean bindsMinerals(String name) {
        return word(name, BINDERS);
    }

    public static boolean mentions(String text, String name) {
        String token = token(name);
        if (token.length() < 4 || text == null || text.isEmpty()) return false;
        return Pattern.compile("\\b" + Pattern.quote(token) + "\\b", Pattern.CASE_INSENSITIVE)
                .matcher(text).find();
    }

    public static List<String> notes(String name, String interactionText, boolean mineral, boolean binds,
                                     int[] minutes, String otherName, String otherGeneric,
                                     boolean otherMineral, boolean otherBinds, int[] otherMinutes) {
        List<String> out = new ArrayList<>();
        if (name == null || otherName == null) return out;
        if (name.equalsIgnoreCase(otherName)) return out;
        boolean named = mentions(interactionText, otherName) || mentions(interactionText, otherGeneric);
        if (named) {
            out.add("The public label for " + name + " mentions " + otherName
                    + ". Ask a pharmacist about taking them together.");
        }
        boolean close = closest(minutes, otherMinutes) < 240;
        if (!close) return out;
        if (mineral && otherBinds) {
            out.add(name + " and " + otherName + " are under 4 hours apart. "
                    + "Iron, calcium, zinc, and magnesium can block medicines like " + otherName
                    + " when they are taken together. A few hours apart is the usual label note.");
        } else if (binds && otherMineral) {
            out.add(otherName + " is close to " + name + ". Minerals like iron, calcium, zinc, "
                    + "and magnesium can block " + name + " if they are taken together.");
        }
        return out;
    }

    private static int closest(int[] a, int[] b) {
        if (a == null || b == null || a.length == 0 || b.length == 0) return 1440;
        int best = 1440;
        for (int x : a) {
            for (int y : b) best = Math.min(best, MedTime.gap(x, y));
        }
        return best;
    }

    private static boolean word(String name, String[] words) {
        if (name == null || name.isEmpty()) return false;
        String n = name.toLowerCase(Locale.US);
        for (String w : words) {
            if (Pattern.compile("\\b" + Pattern.quote(w) + "\\b").matcher(n).find()) return true;
        }
        return false;
    }

    private static String token(String name) {
        if (name == null) return "";
        String t = name.trim().toLowerCase(Locale.US);
        int sp = t.indexOf(' ');
        if (sp > 0 && sp < 4) {
            // keep a short first word plus the next, e.g. "vitamin d3"
            return t;
        }
        return t;
    }
}
