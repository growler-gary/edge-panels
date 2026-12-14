package island.singh.edgepanel;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;

/** Dose alarms and the notification with Took it, Skip, and Snooze. */
public final class MedNotify {
    public static final String CHANNEL = "meds";
    public static final String ACTION_ALARM = "island.singh.edgepanel.MED_ALARM";
    public static final String ACTION_TAKEN = "island.singh.edgepanel.MED_TAKEN";
    public static final String ACTION_SKIP = "island.singh.edgepanel.MED_SKIP";
    public static final String ACTION_SNOOZE = "island.singh.edgepanel.MED_SNOOZE";
    private static final int FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
    private static final long CATCH_UP_MS = 3L * 60L * 60L * 1000L;
    private static final long SNOOZE_MS = 10L * 60L * 1000L;

    private MedNotify() {}

    public static void ensure(Context c) {
        reschedule(c);
        catchUp(c);
    }

    public static boolean exactAllowed(Context c) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        return am != null && am.canScheduleExactAlarms();
    }

    public static void reschedule(Context c) {
        ensureChannel(c);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        cancelArmed(c, am);
        JSONArray armed = new JSONArray();
        long now = System.currentTimeMillis();
        for (MedStore.Med med : MedStore.meds(c)) {
            if (med.asNeeded || med.minutes == null) continue;
            for (int minute : med.minutes) {
                long when = nextFuture(minute, now);
                String day = dayOf(when);
                arm(c, am, when, med.id, minute, day, false, armed);
            }
        }
        for (MedStore.Snooze snooze : MedStore.snoozes(c)) {
            if (snooze.until <= now) continue;
            arm(c, am, snooze.until, snooze.medId, snooze.minute, snooze.day, true, armed);
        }
        prefs(c).edit().putString("armed", armed.toString()).apply();
    }

    public static void onAlarm(Context c, String medId, int minute, String day, boolean snooze) {
        MedStore.Med med = MedStore.find(c, medId);
        if (med == null) {
            reschedule(c);
            return;
        }
        if (!snooze && day != null && settled(c, medId, day, minute)) {
            reschedule(c);
            return;
        }
        show(c, med, minute, day == null ? MedTime.today() : day, snooze);
        if (day != null) MedStore.markSeen(c, seenKey(medId, day, minute));
        reschedule(c);
    }

    public static void taken(Context c, String medId, int minute, String day) {
        if (day == null) day = MedTime.today();
        MedStore.markTaken(c, medId, day, minute, false);
        cancelNotif(c, medId, minute);
        EdgePanelService.reload(c);
        reschedule(c);
    }

    public static void skip(Context c, String medId, int minute, String day) {
        if (day == null) day = MedTime.today();
        MedStore.markSkipped(c, medId, day, minute);
        cancelNotif(c, medId, minute);
        EdgePanelService.reload(c);
        reschedule(c);
    }

    public static void snooze(Context c, String medId, int minute, String day) {
        if (day == null) day = MedTime.today();
        long until = System.currentTimeMillis() + SNOOZE_MS;
        MedStore.snooze(c, medId, day, minute, until);
        cancelNotif(c, medId, minute);
        EdgePanelService.reload(c);
        reschedule(c);
    }

    public static void cancelNotif(Context c, String medId, int minute) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(notifId(medId, minute));
    }

    private static void catchUp(Context c) {
        long now = System.currentTimeMillis();
        String day = MedTime.today();
        for (MedStore.Med med : MedStore.meds(c)) {
            if (med.asNeeded || med.minutes == null) continue;
            for (int minute : med.minutes) {
                long at = todayAt(minute);
                if (at > now || now - at > CATCH_UP_MS) continue;
                if (settled(c, med.id, day, minute)) continue;
                String key = seenKey(med.id, day, minute);
                if (MedStore.seen(c, key)) continue;
                show(c, med, minute, day, false);
                MedStore.markSeen(c, key);
            }
        }
    }

    private static void show(Context c, MedStore.Med med, int minute, String day, boolean snooze) {
        ensureChannel(c);
        String title = (snooze ? "Still time for " : "Time for ") + med.name;
        String detail = med.strength == null ? "" : med.strength;
        if (med.directions != null && !med.directions.isEmpty()) {
            String d = med.directions;
            if (d.length() > 90) d = d.substring(0, 90) + "…";
            detail = detail.isEmpty() ? d : detail + " · " + d;
        }
        if (detail.isEmpty()) detail = MedTime.clock(minute);
        Notification hidden = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_tab)
                .setContentTitle("Medication reminder")
                .setContentText("Open to see it.")
                .build();
        Intent open = new Intent(c, MedsActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(c, request(med.id, minute, "open"), open, FLAGS);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_tab)
                .setContentTitle(title)
                .setContentText(detail)
                .setStyle(new Notification.BigTextStyle().bigText(detail + "\n" + MedCopy.NOT_ADVICE_SHORT))
                .setContentIntent(content)
                .setAutoCancel(false)
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setPublicVersion(hidden)
                .addAction(new Notification.Action.Builder(
                        Icon.createWithResource(c, R.drawable.ic_check),
                        "Took it",
                        actionPi(c, ACTION_TAKEN, med.id, minute, day)).build())
                .addAction(new Notification.Action.Builder(
                        Icon.createWithResource(c, R.drawable.ic_skip),
                        "Skip",
                        actionPi(c, ACTION_SKIP, med.id, minute, day)).build())
                .addAction(new Notification.Action.Builder(
                        Icon.createWithResource(c, R.drawable.ic_snooze),
                        "Snooze",
                        actionPi(c, ACTION_SNOOZE, med.id, minute, day)).build())
                .build();
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(notifId(med.id, minute), n);
    }

    private static void arm(Context c, AlarmManager am, long when, String medId, int minute,
                            String day, boolean snooze, JSONArray armed) {
        PendingIntent pi = alarmPi(c, medId, minute, day, snooze);
        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
            }
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
        }
        JSONObject o = new JSONObject();
        try {
            o.put("medId", medId);
            o.put("minute", minute);
            o.put("day", day);
            o.put("snooze", snooze);
            armed.put(o);
        } catch (Exception ignored) {
        }
    }

    private static void cancelArmed(Context c, AlarmManager am) {
        String raw = prefs(c).getString("armed", "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                am.cancel(alarmPi(c, o.optString("medId"), o.optInt("minute"), o.optString("day"), o.optBoolean("snooze")));
            }
        } catch (Exception ignored) {
        }
        prefs(c).edit().remove("armed").apply();
    }

    private static PendingIntent alarmPi(Context c, String medId, int minute, String day, boolean snooze) {
        Intent i = new Intent(c, MedActionReceiver.class);
        i.setAction(ACTION_ALARM);
        String kind = snooze ? "snooze" : "alarm";
        i.setData(Uri.parse("edgepanel://med/" + medId + "/" + minute + "/" + kind));
        i.putExtra("medId", medId);
        i.putExtra("minute", minute);
        i.putExtra("day", day);
        i.putExtra("snooze", snooze);
        return PendingIntent.getBroadcast(c, request(medId, minute, kind), i, FLAGS);
    }

    private static PendingIntent actionPi(Context c, String action, String medId, int minute, String day) {
        Intent i = new Intent(c, MedActionReceiver.class);
        i.setAction(action);
        i.setData(Uri.parse("edgepanel://med/" + medId + "/" + minute + "/" + action));
        i.putExtra("medId", medId);
        i.putExtra("minute", minute);
        i.putExtra("day", day);
        return PendingIntent.getBroadcast(c, request(medId, minute, action), i, FLAGS);
    }

    private static int request(String medId, int minute, String kind) {
        int h = (medId + ":" + minute + ":" + kind).hashCode();
        return 1000 + Math.floorMod(h, 50000);
    }

    static int notifId(String medId, int minute) {
        return 40000 + Math.floorMod((medId + ":" + minute).hashCode(), 15000);
    }

    private static boolean settled(Context c, String medId, String day, int minute) {
        return MedStore.isTaken(c, medId, day, minute) || MedStore.isSkipped(c, medId, day, minute);
    }

    private static String seenKey(String medId, String day, int minute) {
        return medId + "|" + day + "|" + minute;
    }

    private static long nextFuture(int minute, long now) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.set(Calendar.HOUR_OF_DAY, minute / 60);
        cal.set(Calendar.MINUTE, minute % 60);
        if (cal.getTimeInMillis() <= now) cal.add(Calendar.DATE, 1);
        return cal.getTimeInMillis();
    }

    private static long todayAt(int minute) {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.set(Calendar.HOUR_OF_DAY, minute / 60);
        cal.set(Calendar.MINUTE, minute % 60);
        return cal.getTimeInMillis();
    }

    private static String dayOf(long when) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(when);
        return MedTime.dayKey(cal);
    }

    private static void ensureChannel(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Medication reminders", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("A reminder at each dose time, with buttons to mark it taken or skipped.");
        ch.enableVibration(true);
        nm.createNotificationChannel(ch);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("med_alarms", Context.MODE_PRIVATE);
    }
}
