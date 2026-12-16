package island.singh.edgepanel;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/**
 * Ongoing status-bar price. A special-use foreground service is what Android 14 and 15
 * allow for a quiet notification that stays up. The channel is low importance and silent.
 */
public class QuoteService extends Service {
    public static final String CHANNEL = "quote";
    public static final int NOTIF_ID = 21;

    private static volatile boolean up;

    private Handler handler;
    private int generation;

    public static boolean isUp() {
        return up;
    }

    public static void sync(Context c) {
        Context app = c.getApplicationContext();
        Intent i = new Intent(app, QuoteService.class);
        if (!QuoteStore.enabled(app)) {
            app.stopService(i);
            NotificationManager nm = (NotificationManager) app.getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIF_ID);
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= 26) app.startForegroundService(i);
            else app.startService(i);
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        up = true;
        handler = new Handler(Looper.getMainLooper());
        ensureChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        ensureChannel();
        Notification shown = build(QuoteStore.load(this));
        startInForeground(shown);
        if (!QuoteStore.enabled(this)) {
            shutdown();
            return START_NOT_STICKY;
        }
        kick();
        return START_STICKY;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        if (QuoteStore.enabled(this)) {
            try {
                startInForeground(build(QuoteStore.load(this)));
            } catch (Exception ignored) {
            }
        }
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        up = false;
        generation++;
        if (handler != null) handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void kick() {
        final int gen = ++generation;
        if (handler != null) handler.removeCallbacksAndMessages(null);
        new Thread(() -> {
            String symbol = QuoteStore.ticker(QuoteService.this);
            Quote got = Quote.fetch(symbol);
            if (handler == null) return;
            handler.post(() -> {
                if (gen != generation) return;
                if (!symbol.equals(QuoteStore.ticker(QuoteService.this))) return;
                QuoteStore.remember(QuoteService.this, got);
                if (!QuoteStore.enabled(QuoteService.this)) {
                    shutdown();
                    return;
                }
                try {
                    startInForeground(build(QuoteStore.load(QuoteService.this)));
                } catch (Exception ignored) {
                }
                if (handler == null) return;
                handler.postDelayed(() -> {
                    if (gen != generation) return;
                    kick();
                }, Quote.nextDelay(got));
            });
        }, "quote").start();
    }

    private void shutdown() {
        generation++;
        if (handler != null) handler.removeCallbacksAndMessages(null);
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (Exception ignored) {
        }
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIF_ID);
        stopSelf();
    }

    private void startInForeground(Notification n) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private Notification build(Quote q) {
        if (q == null) q = Quote.problem(QuoteStore.ticker(this), "", System.currentTimeMillis());
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_quote)
                .setContentTitle(q.notificationTitle())
                .setContentText(q.notificationText())
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_STATUS)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(openPi())
                .setDeleteIntent(repostPi());
        if (q.fetchedAt > 0) {
            b.setWhen(q.fetchedAt);
            b.setShowWhen(true);
        } else {
            b.setShowWhen(false);
        }
        if (Build.VERSION.SDK_INT >= 31) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return b.build();
    }

    private PendingIntent openPi() {
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(this, 21, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private PendingIntent repostPi() {
        Intent i = new Intent(this, QuoteService.class);
        return PendingIntent.getService(this, 22, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private void ensureChannel() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Stock price", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Live price in the status bar. No sound.");
        ch.setSound(null, null);
        ch.enableVibration(false);
        ch.setShowBadge(false);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ch);
    }
}
