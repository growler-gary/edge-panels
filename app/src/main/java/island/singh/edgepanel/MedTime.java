package island.singh.edgepanel;

import java.util.Calendar;
import java.util.Locale;

/** Clock helpers that do not need Android. Minutes are counted from midnight. */
public final class MedTime {
    private MedTime() {}

    public static int norm(int minute) {
        if (minute < 0) return 0;
        if (minute > 1439) return 1439;
        return minute;
    }

    public static String clock(int minute) {
        int m = norm(minute);
        int h = m / 60;
        int min = m % 60;
        int h12 = h % 12;
        if (h12 == 0) h12 = 12;
        String ap = h < 12 ? "AM" : "PM";
        return h12 + ":" + String.format(Locale.US, "%02d", min) + " " + ap;
    }

    /** Shortest distance around the clock, in minutes. */
    public static int gap(int a, int b) {
        int d = Math.abs(norm(a) - norm(b));
        return Math.min(d, 1440 - d);
    }

    public static String dayKey(Calendar c) {
        return String.format(Locale.US, "%04d-%02d-%02d",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    public static String today() {
        return dayKey(Calendar.getInstance());
    }

    public static int nowMinute() {
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }
}
