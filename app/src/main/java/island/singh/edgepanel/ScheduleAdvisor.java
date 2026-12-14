package island.singh.edgepanel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Suggests dose times from confirmed directions, public-label flags, and the
 * user's day. The wording is a suggestion, not an instruction to change care.
 */
public final class ScheduleAdvisor {
    private static final Pattern EVERY = Pattern.compile(
            "every\\s+(\\d{1,2})(?:\\s*(?:to|-)\\s*(\\d{1,2}))?\\s*hours");
    private static final Pattern TIMES = Pattern.compile("(\\d{1,2})\\s+times\\s+a\\s+day");

    public static final class Day {
        public final int wake;
        public final int breakfast;
        public final int lunch;
        public final int dinner;
        public final int bed;

        public Day(int wake, int breakfast, int lunch, int dinner, int bed) {
            this.wake = MedTime.norm(wake);
            this.breakfast = MedTime.norm(breakfast);
            this.lunch = MedTime.norm(lunch);
            this.dinner = MedTime.norm(dinner);
            this.bed = MedTime.norm(bed);
        }
    }

    public static final class Other {
        public final String name;
        public final int[] minutes;
        public final boolean mineral;
        public final boolean bindsMinerals;

        public Other(String name, int[] minutes, boolean mineral, boolean bindsMinerals) {
            this.name = name == null ? "" : name;
            this.minutes = minutes == null ? new int[0] : minutes;
            this.mineral = mineral;
            this.bindsMinerals = bindsMinerals;
        }
    }

    public static final class Dose {
        public final int minute;
        public final String reason;

        public Dose(int minute, String reason) {
            this.minute = minute;
            this.reason = reason;
        }
    }

    public static final class Plan {
        public final List<Dose> doses = new ArrayList<>();
        public final List<String> warnings = new ArrayList<>();
        public boolean asNeeded;
        public LabelFacts facts = new LabelFacts();
    }

    private ScheduleAdvisor() {}

    public static Plan suggest(String name, String directions, LabelFacts label,
                               boolean mineral, boolean binds, Day day, List<Other> others) {
        Plan plan = new Plan();
        String dir = directions == null ? "" : directions.toLowerCase(Locale.US);
        plan.facts = LabelFacts.merge(LabelFacts.fromText(directions), label);
        if (day.bed <= day.wake) {
            plan.warnings.add("Your bed time is not after your wake time, so these suggestions may look odd. You can set each time yourself.");
        }
        if (asNeeded(dir)) {
            plan.asNeeded = true;
            plan.warnings.add("No daily reminder, because the directions say to take it only as needed.");
            return plan;
        }
        int every = everyHours(dir);
        if (every > 0) {
            aroundClock(plan, every, day);
        } else {
            int n = timesPerDay(dir);
            if (n > 4) {
                plan.warnings.add("The directions sound like more than four doses. Four reminders were suggested. Ask a pharmacist if you need more.");
                n = 4;
            }
            place(plan, n, day);
        }
        if (mineral) separateMinerals(plan, others);
        else if (binds) warnBinders(name, plan, others);
        return plan;
    }

    private static void aroundClock(Plan plan, int every, Day day) {
        int start = plan.facts.withFood || plan.facts.afterMeals ? day.breakfast : day.wake;
        if (plan.facts.beforeBreakfast || plan.facts.emptyStomach) start = beforeBreakfast(day, plan);
        int count = (int) Math.round(24.0 / every);
        if (count < 1) count = 1;
        if (count > 6) count = 6;
        boolean night = false;
        for (int i = 0; i < count; i++) {
            int minute = Math.floorMod(start + i * every * 60, 1440);
            if (minute < day.wake || (day.bed > day.wake && minute > day.bed)) night = true;
            String why = "The directions say every " + every + " hours, so this is "
                    + MedTime.clock(minute) + ", starting from " + MedTime.clock(start) + ".";
            plan.doses.add(new Dose(minute, why));
        }
        if (night) {
            plan.warnings.add("One reminder is at night because the directions say every " + every + " hours.");
        }
        if (plan.facts.withFood) {
            plan.warnings.add("The directions also say to take it with food, including the later doses.");
        }
    }

    private static void place(Plan plan, int n, Day day) {
        LabelFacts f = plan.facts;
        if (n <= 1) {
            int minute;
            String why;
            if ((f.bedtime || (f.drowsy && !f.anyTiming())) && !f.avoidBed && !f.morning && !f.beforeBreakfast) {
                minute = day.bed;
                why = f.bedtime
                        ? "The directions say bedtime, which you set as " + MedTime.clock(day.bed) + "."
                        : "This can make you sleepy, so bedtime (" + MedTime.clock(day.bed) + ") is the suggestion.";
            } else if (f.beforeBreakfast || f.emptyStomach) {
                minute = beforeBreakfast(day, plan);
                why = "The directions say before breakfast, so this is " + MedTime.clock(minute)
                        + ", ahead of breakfast at " + MedTime.clock(day.breakfast) + ".";
            } else if (f.stimulating && !f.evening) {
                minute = f.withFood ? day.breakfast : day.wake;
                why = "This can keep you awake, so the morning (" + MedTime.clock(minute) + ") is the suggestion.";
            } else if (f.withFood && f.drowsy && !f.avoidBed) {
                minute = f.afterMeals ? plus(day.dinner, 30) : day.dinner;
                why = "The directions say to take it with food, and it can make you sleepy, so dinner ("
                        + MedTime.clock(minute) + ") is the suggestion.";
            } else if (f.afterMeals) {
                minute = plus(f.evening ? day.dinner : day.breakfast, 30);
                why = "The directions say after a meal, so this is " + MedTime.clock(minute) + ".";
            } else if (f.withFood) {
                minute = f.evening ? day.dinner : day.breakfast;
                why = "The directions say to take it with food, so " + (f.evening ? "dinner" : "breakfast")
                        + " (" + MedTime.clock(minute) + ") is the suggestion.";
            } else if (f.evening) {
                minute = day.dinner;
                why = "The directions say evening, so dinner (" + MedTime.clock(minute) + ") is the suggestion.";
            } else if (f.morning) {
                minute = day.breakfast;
                why = "The directions say morning, so breakfast (" + MedTime.clock(minute) + ") is the suggestion.";
            } else {
                minute = day.breakfast;
                why = "No time of day was found, so breakfast (" + MedTime.clock(minute)
                        + ") is the suggestion. Change it if you take it at another time.";
            }
            if (f.drowsy && f.morning) {
                plan.warnings.add("The label mentions drowsiness, and the directions also say morning. Ask a pharmacist which matters more for you.");
            }
            if (f.withFood && minute == day.bed) {
                plan.warnings.add("The directions also say to take it with food. A snack at bedtime is the usual way to do both. Ask a pharmacist if you are unsure.");
            }
            plan.doses.add(new Dose(minute, why));
            return;
        }
        if (n == 2) {
            int first = (f.beforeBreakfast || f.emptyStomach) ? beforeBreakfast(day, plan)
                    : (f.withFood || f.afterMeals ? (f.afterMeals ? plus(day.breakfast, 30) : day.breakfast) : day.wake);
            int second;
            String secondName;
            if (f.drowsy && !f.avoidBed) {
                second = day.bed;
                secondName = "bedtime";
            } else if (f.withFood || f.afterMeals) {
                second = f.afterMeals ? plus(day.dinner, 30) : day.dinner;
                secondName = "dinner";
            } else {
                second = day.dinner;
                secondName = "dinner";
            }
            plan.doses.add(new Dose(first, "The directions say twice a day. The first time is "
                    + MedTime.clock(first) + "."));
            plan.doses.add(new Dose(second, "The second time is " + secondName + " ("
                    + MedTime.clock(second) + ")."));
            return;
        }
        if (n == 3) {
            int a = f.afterMeals ? plus(day.breakfast, 30) : (f.beforeBreakfast ? beforeBreakfast(day, plan) : day.breakfast);
            int b = f.afterMeals ? plus(day.lunch, 30) : day.lunch;
            int c = f.afterMeals ? plus(day.dinner, 30) : day.dinner;
            String why = f.withFood || f.afterMeals
                    ? "The directions say three times a day with food, so this uses your meals."
                    : "The directions say three times a day, so this uses breakfast, lunch, and dinner.";
            plan.doses.add(new Dose(a, why + " First: " + MedTime.clock(a) + "."));
            plan.doses.add(new Dose(b, "Next: " + MedTime.clock(b) + "."));
            plan.doses.add(new Dose(c, "Last: " + MedTime.clock(c) + "."));
            return;
        }
        int span = day.bed - day.wake;
        if (span < 60) span = 60;
        for (int i = 0; i < n; i++) {
            int minute = MedTime.norm(day.wake + (span * i) / (n - 1));
            plan.doses.add(new Dose(minute, "Four doses spread across your day. This one is "
                    + MedTime.clock(minute) + "."));
        }
    }

    private static int beforeBreakfast(Day day, Plan plan) {
        int t = day.breakfast - 45;
        if (t < day.wake) {
            t = day.wake;
            plan.warnings.add("Before breakfast is earlier than your wake time, so this uses your wake time.");
        }
        return MedTime.norm(t);
    }

    private static void separateMinerals(Plan plan, List<Other> others) {
        List<Integer> blockers = new ArrayList<>();
        List<String> names = new ArrayList<>();
        if (others != null) {
            for (Other o : others) {
                if (!o.bindsMinerals) continue;
                for (int m : o.minutes) {
                    blockers.add(m);
                    names.add(o.name);
                }
            }
        }
        if (blockers.isEmpty()) return;
        for (int i = 0; i < plan.doses.size(); i++) {
            Dose dose = plan.doses.get(i);
            int gap = 1440;
            String near = names.get(0);
            for (int b = 0; b < blockers.size(); b++) {
                int g = MedTime.gap(dose.minute, blockers.get(b));
                if (g < gap) {
                    gap = g;
                    near = names.get(b);
                }
            }
            if (gap >= 240) continue;
            int moved = pushAway(dose.minute, blockers);
            if (moved != dose.minute && minGap(moved, blockers) >= 240) {
                String why = dose.reason + " Moved to " + MedTime.clock(moved)
                        + " so it stays a few hours away from " + near
                        + ". Minerals like iron, calcium, zinc, and magnesium can block that kind of medicine when they are taken together.";
                plan.doses.set(i, new Dose(moved, why));
            } else {
                plan.warnings.add("This stays near " + near
                        + ". Minerals are usually kept a few hours away from that medicine. Ask a pharmacist before you move either one.");
            }
        }
    }

    private static void warnBinders(String name, Plan plan, List<Other> others) {
        if (others == null) return;
        String self = name == null || name.isEmpty() ? "This medicine" : name;
        for (Other o : others) {
            if (!o.mineral) continue;
            for (Dose dose : plan.doses) {
                for (int m : o.minutes) {
                    if (MedTime.gap(dose.minute, m) < 240) {
                        plan.warnings.add(self + " is close to " + o.name
                                + ". Minerals can block this kind of medicine if they are taken together. A few hours apart is the usual label note.");
                        return;
                    }
                }
            }
        }
    }

    private static int pushAway(int minute, List<Integer> blockers) {
        int best = minute;
        int bestGap = minGap(minute, blockers);
        for (int b : blockers) {
            for (int delta : new int[] {240, -240, 300, -300, 360, -360}) {
                int c = Math.floorMod(b + delta, 1440);
                int g = minGap(c, blockers);
                if (g > bestGap) {
                    bestGap = g;
                    best = c;
                }
            }
        }
        return bestGap >= 240 ? best : minute;
    }

    private static int minGap(int minute, List<Integer> blockers) {
        int best = 1440;
        for (int b : blockers) best = Math.min(best, MedTime.gap(minute, b));
        return best;
    }

    private static int plus(int minute, int add) {
        return MedTime.norm(minute + add);
    }

    private static boolean asNeeded(String d) {
        return d.contains("as needed") || d.contains("if needed") || d.contains("when needed")
                || d.contains("as required") || d.contains("while symptoms") || d.contains("if symptoms")
                || d.contains("when symptoms") || d.matches(".*\\bprn\\b.*");
    }

    private static int everyHours(String d) {
        Matcher m = EVERY.matcher(d);
        if (!m.find()) return 0;
        int n = Integer.parseInt(m.group(1));
        if (n < 1 || n > 24) return 0;
        return n;
    }

    private static int timesPerDay(String d) {
        if (d.contains("four times") || d.contains("4 times") || d.matches(".*\\bqid\\b.*")) return 4;
        if (d.contains("three times") || d.contains("3 times") || d.matches(".*\\btid\\b.*")) return 3;
        if (d.contains("twice") || d.contains("two times") || d.contains("2 times") || d.matches(".*\\bbid\\b.*")) return 2;
        Matcher m = TIMES.matcher(d);
        if (m.find()) {
            int n = Integer.parseInt(m.group(1));
            if (n >= 1 && n <= 12) return n;
        }
        return 1;
    }
}
