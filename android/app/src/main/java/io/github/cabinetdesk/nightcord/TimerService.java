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
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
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

    static final String CHANNEL = "nc-timer-high";
    static final int ID = 4242;

    private static volatile boolean alive = false;
    private static boolean run = false;
    private static long endAt = 0, leftMs = 0;
    private static String label = "";
    private static String shortLabel = "";
    private static boolean deaf = false;
    // the work buddy: their avatar is the notification picture and their colour its accent
    private static String buddyAv = "";
    private static int buddyCol = 0xFF8888CC;
    private android.content.BroadcastReceiver screenOn;
    private static Context appCtx;
    // on Android 16+ the time is the notification's title, so it's refreshed every second
    private static final Handler ticker = new Handler(Looper.getMainLooper());
    // never update the notification more than about once a second, so Android doesn't start dropping updates
    private static long lastPost = 0;
    private static boolean postPending = false;

    private static void post(Context c) {
        long now = android.os.SystemClock.uptimeMillis(), gap = now - lastPost;
        if (gap < 800) {
            if (!postPending) {
                postPending = true;
                ticker.postDelayed(() -> {
                    postPending = false;
                    post(c);
                }, 800 - gap);
            }
            return;
        }
        lastPost = now;
        try {
            NotificationManagerCompat.from(c).notify(ID, build(c));
        } catch (SecurityException ignored) {
            // notifications not allowed
        }
    }
    private static final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!alive || !run || appCtx == null) return;
            // only redraw the countdown while someone can see it; the screen-on receiver catches up
            android.os.PowerManager pm = (android.os.PowerManager) appCtx.getSystemService(Context.POWER_SERVICE);
            if (pm == null || pm.isInteractive()) {
                post(appCtx);
            } else {
                ticker.postDelayed(this, 5000);
                return;
            }
            long ms = endAt - System.currentTimeMillis();
            ticker.postDelayed(this, ms > 0 ? (ms % 1000) + 20 : 1000);
        }
    };

    // the widgets' ring moves once a minute while a session runs (their clock counts down by itself)
    private static final Runnable widgetTick = new Runnable() {
        @Override
        public void run() {
            if (!alive || !run || appCtx == null) return;
            NcWidgets.refresh(appCtx);
            ticker.postDelayed(this, 60000);
        }
    };

    private static void startTicking() {
        ticker.removeCallbacks(widgetTick);
        if (run && alive) ticker.postDelayed(widgetTick, 60000);
        ticker.removeCallbacks(tick);
        if (Build.VERSION.SDK_INT >= 36 && run && alive) ticker.post(tick);
    }

    static void update(Context c, boolean isRunning, long end, long left, String lab, String shortLab, boolean isDeaf, long buzzMs, String av, String col) {
        buddyAv = av == null ? "" : av;
        try {
            buddyCol = android.graphics.Color.parseColor(col);
        } catch (Exception e) {
            buddyCol = 0xFF8888CC;
        }
        if (isRunning && buzzMs > 0 && end > System.currentTimeMillis()) BuzzReceiver.schedule(c, end, buzzMs);
        else BuzzReceiver.cancel(c);
        deaf = isDeaf;
        shortLabel = shortLab == null || shortLab.isEmpty() ? lab : shortLab;
        run = isRunning;
        endAt = end;
        leftMs = left;
        label = lab == null ? "" : lab;
        appCtx = c.getApplicationContext();
        channel(c);
        if (alive) {
            post(c.getApplicationContext());
            startTicking();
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
        BuzzReceiver.cancel(c);
        ticker.removeCallbacks(tick);
        c.stopService(new Intent(c, TimerService.class));
        NotificationManagerCompat.from(c).cancel(ID);
    }

    private static void channel(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        for (String old : new String[] { "nc-timer-live", "nc-timer-top" }) {
            if (nm.getNotificationChannel(old) != null) nm.deleteNotificationChannel(old); // older versions of this channel
        }
        if (nm.getNotificationChannel(CHANNEL) != null) return;
        // high importance ranks it above the chat and other apps' notifications, like the Clock app's timer;
        // it still makes no sound or vibration
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Timer", NotificationManager.IMPORTANCE_HIGH);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        ch.setDescription("The countdown while a session is running");
        ch.setSound(null, null);
        ch.enableVibration(false);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    static Notification build(Context c) {
        if (Build.VERSION.SDK_INT >= 36) return buildLive(c);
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
        PendingIntent toggle = PendingIntent.getService(c, 2, new Intent(c, TimerService.class).setAction(run ? "nc.pause" : "nc.resume"), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent deafen = PendingIntent.getService(c, 3, new Intent(c, TimerService.class).setAction("nc.deaf"), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new NotificationCompat.Builder(c, CHANNEL)
            .addAction(0, run ? "Pause" : "Resume", toggle)
            .addAction(0, deaf ? "Undeafen" : "Deafen", deafen)
            // a coloured ongoing notification from a running service is kept at the top of the list
            .setColorized(true)
            .setSmallIcon(R.drawable.ic_stat_nc)
            .setColor(0xFF544C70)
            .setContentTitle(label)
            .setLargeIcon(NcNativePlugin.avatar(c, buddyAv))
            .setCustomContentView(v)
            .setStyle(new NotificationCompat.DecoratedCustomViewStyle())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(pi)
            .build();
    }

    /**
     * Android 16 and newer: a "Live Update". It stays at the top of the notifications, shows the
     * countdown in a chip in the status bar and on the lock screen, and can appear in Samsung's Now Bar.
     * Live Updates must use the standard layout, so this one has no custom view.
     */
    private static Notification buildLive(Context c) {
        Intent open = new Intent(c, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent toggle = PendingIntent.getService(c, 2, new Intent(c, TimerService.class).setAction(run ? "nc.pause" : "nc.resume"), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent deafen = PendingIntent.getService(c, 3, new Intent(c, TimerService.class).setAction("nc.deaf"), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = new Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_nc)
            .setColor(buddyCol)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_STOPWATCH)
            .setVisibility(Notification.VISIBILITY_PUBLIC) // the time is not private, so show it on the lock screen and Now Bar
            .setContentIntent(pi)
            .addAction(new Notification.Action.Builder(null, run ? "Pause" : "Resume", toggle).build())
            .addAction(new Notification.Action.Builder(null, deaf ? "Undeafen" : "Deafen", deafen).build())
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        long ms = run ? Math.max(0, endAt - System.currentTimeMillis()) : leftMs;
        long sec = (ms + 999) / 1000;
        String time = sec >= 3600
            ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", sec / 3600, (sec / 60) % 60, sec % 60)
            : String.format(java.util.Locale.ROOT, "%02d:%02d", sec / 60, sec % 60);
        // bigger time, like the Clock app's timer
        android.text.SpannableString big = new android.text.SpannableString(time);
        big.setSpan(new android.text.style.RelativeSizeSpan(1.6f), 0, time.length(), 0);
        b.setContentTitle(big)
            .setContentText(run ? label : "Paused · " + label)
            .setShowWhen(false)
            // shown as the second line of the Now Bar on Samsung phones
            .setShortCriticalText(run ? shortLabel : "Paused · " + shortLabel);
        android.graphics.Bitmap av = NcNativePlugin.avatar(c, buddyAv);
        if (av != null) b.setLargeIcon(android.graphics.drawable.Icon.createWithBitmap(av));
        b.setRequestPromotedOngoing(true);
        return b.build();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getAction() != null && intent.getAction().startsWith("nc.")) {
            NcNativePlugin.emit(intent.getAction().substring(3));
        }
        channel(this);
        Notification n = build(this);
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(ID, n);
        }
        alive = true;
        appCtx = getApplicationContext();
        if (screenOn == null) {
            screenOn = new android.content.BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    startTicking();
                }
            };
            android.content.IntentFilter f = new android.content.IntentFilter(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_USER_PRESENT);
            ContextCompat.registerReceiver(this, screenOn, f, ContextCompat.RECEIVER_NOT_EXPORTED);
        }
        startTicking();
        return START_NOT_STICKY;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // the app was swiped away: end the call and remove the notification
        NcWidgets.markIdle(this);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        alive = false;
        if (screenOn != null) {
            try {
                unregisterReceiver(screenOn);
            } catch (Exception ignored) {
            }
            screenOn = null;
        }
        ticker.removeCallbacks(tick);
        ticker.removeCallbacks(widgetTick);
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
