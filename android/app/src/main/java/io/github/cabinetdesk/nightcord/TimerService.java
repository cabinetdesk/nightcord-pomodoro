package io.github.cabinetdesk.nightcord;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;
import android.widget.RemoteViews;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

/**
 * Keeps the call going while the app is in the background and shows the
 * countdown in a notification that stays until the session ends.
 */
public class TimerService extends Service {

    static final String CHANNEL = "nc-timer-live";
    static final int ID = 4242;

    private static volatile boolean alive = false;
    private static boolean run = false;
    private static long endAt = 0, leftMs = 0;
    private static String label = "";

    static void update(Context c, boolean isRunning, long end, long left, String lab) {
        run = isRunning;
        endAt = end;
        leftMs = left;
        label = lab == null ? "" : lab;
        channel(c);
        if (alive) {
            try {
                NotificationManagerCompat.from(c).notify(ID, build(c));
            } catch (SecurityException e) {
                // notifications not allowed
            }
            return;
        }
        try {
            ContextCompat.startForegroundService(c, new Intent(c, TimerService.class));
        } catch (Exception e) {
            // Android can refuse to start it from the background; show the notification on its own then
            try {
                NotificationManagerCompat.from(c).notify(ID, build(c));
            } catch (SecurityException ignored) {
            }
        }
    }

    static void stop(Context c) {
        c.stopService(new Intent(c, TimerService.class));
        NotificationManagerCompat.from(c).cancel(ID);
    }

    private static void channel(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(CHANNEL) != null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Timer", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("The countdown while a session is running");
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    static Notification build(Context c) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.nc_timer_notif);
        long now = SystemClock.elapsedRealtime();
        if (run) {
            v.setChronometer(R.id.nc_time, now + Math.max(0, endAt - System.currentTimeMillis()), null, true);
            v.setTextViewText(R.id.nc_sub, label);
        } else {
            v.setChronometer(R.id.nc_time, now + leftMs, null, false);
            v.setTextViewText(R.id.nc_sub, "Paused · " + label);
        }
        v.setChronometerCountDown(R.id.nc_time, true);
        Intent open = new Intent(c, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_nc)
            .setColor(0xFF8888CC)
            .setContentTitle(label)
            .setCustomContentView(v)
            .setStyle(new NotificationCompat.DecoratedCustomViewStyle())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(pi)
            .build();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        channel(this);
        Notification n = build(this);
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(ID, n);
        }
        alive = true;
        return START_NOT_STICKY;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // the app was swiped away: end the call and remove the notification
        stopSelf();
    }

    @Override
    public void onDestroy() {
        alive = false;
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
