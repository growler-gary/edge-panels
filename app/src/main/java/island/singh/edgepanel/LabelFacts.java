package island.singh.edgepanel;

import java.util.Locale;

/** Timing and drowsiness flags read from directions or a public label. */
public final class LabelFacts {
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

    public static LabelFacts fromText(String... parts) {
        LabelFacts f = new LabelFacts();
        StringBuilder b = new StringBuilder();
        if (parts != null) {
            for (String p : parts) {
                if (p == null || p.isEmpty()) continue;
                if (b.length() > 0) b.append('\n');
                b.append(p);
            }
        }
        String d = b.toString().toLowerCase(Locale.US);
        if (d.isEmpty()) return f;
        f.drowsy = has(d, "drowsiness", "drowsy", "sleepy", "sleepiness", "somnolence");
        f.avoidBed = d.contains("do not take at bedtime") || d.contains("don't take at bedtime");
        f.stimulating = f.avoidBed || has(d, "sleeplessness", "trouble sleeping", "insomnia",
                "difficulty falling asleep", "keep you awake", "keeps you awake");
        f.emptyStomach = has(d, "empty stomach", "without food", "on an empty stomach");
        f.beforeBreakfast = f.emptyStomach || has(d, "before breakfast", "before eating", "before meals",
                "30 minutes before", "one hour before", "1 hour before");
        f.afterMeals = has(d, "after meals", "after eating", "after food", "after a meal");
        f.withFood = has(d, "with food", "with meals", "with a meal", "with milk", "with breakfast",
                "with lunch", "with dinner");
        f.bedtime = has(d, "at bedtime", "before bed", "at bed time", "bedtime");
        f.morning = has(d, "in the morning", "every morning", "each morning", "in the am");
        f.evening = has(d, "in the evening", "every evening", "each evening");
        if (has(d, "at night", "nightly") && !f.avoidBed) f.bedtime = true;
        if (f.avoidBed) f.bedtime = false;
        return f;
    }

    public static LabelFacts merge(LabelFacts a, LabelFacts b) {
        LabelFacts f = new LabelFacts();
        if (a != null) copy(f, a);
        if (b != null) copy(f, b);
        return f;
    }

    private static void copy(LabelFacts to, LabelFacts from) {
        to.drowsy |= from.drowsy;
        to.stimulating |= from.stimulating;
        to.avoidBed |= from.avoidBed;
        to.beforeBreakfast |= from.beforeBreakfast;
        to.emptyStomach |= from.emptyStomach;
        to.withFood |= from.withFood;
        to.afterMeals |= from.afterMeals;
        to.bedtime |= from.bedtime;
        to.morning |= from.morning;
        to.evening |= from.evening;
        if (to.avoidBed) to.bedtime = false;
    }

    public boolean anyTiming() {
        return beforeBreakfast || emptyStomach || withFood || afterMeals || bedtime || morning || evening;
    }

    private static boolean has(String d, String... needles) {
        for (String n : needles) {
            if (d.contains(n)) return true;
        }
        return false;
    }
}
