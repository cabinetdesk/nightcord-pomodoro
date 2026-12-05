package io.github.cabinetdesk.nightcord;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.os.Build;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

/**
 * "Vibrate when a session ends, even on mute": fires at the end of a session and vibrates the way
 * an alarm does, which Android allows even when the phone is muted. When the phone isn't muted,
 * the normal notification already vibrates, so this does nothing.
 */
public class BuzzReceiver extends BroadcastReceiver {

    static final String EXTRA_MS = "ms";

    private static long lastAt = 0;

    // one alarm per session end, so starting the next session can't cancel the one that is just firing
    static PendingIntent intent(Context c, long at, long ms) {
        Intent i = new Intent(c, BuzzReceiver.class).putExtra(EXTRA_MS, ms);
        return PendingIntent.getBroadcast(c, (int) ((at / 1000) % 1000000), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void schedule(Context c, long at, long ms) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        if (lastAt != at) cancel(c);
        lastAt = at;
        PendingIntent pi = intent(c, at, ms);
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } else {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    /** Cancels the pending one, unless it is due now (then let it ring). */
    static void cancel(Context c) {
        if (lastAt == 0 || lastAt < System.currentTimeMillis() + 2000) return;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(intent(c, lastAt, 0));
        lastAt = 0;
    }

    @Override
    public void onReceive(Context c, Intent i) {
        AudioManager audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        boolean muted = audio != null && audio.getRingerMode() == AudioManager.RINGER_MODE_SILENT;
        boolean dnd = nm != null && nm.getCurrentInterruptionFilter() > NotificationManager.INTERRUPTION_FILTER_ALL;
        if (!muted && !dnd) return;
        long ms = Math.max(150, Math.min(1500, i.getLongExtra(EXTRA_MS, 500)));
        Vibrator v;
        if (Build.VERSION.SDK_INT >= 31) {
            VibratorManager vm = (VibratorManager) c.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            v = vm == null ? null : vm.getDefaultVibrator();
        } else {
            v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
        }
        if (v == null || !v.hasVibrator()) return;
        // three pulses, like an alarm
        VibrationEffect fx = VibrationEffect.createWaveform(new long[] { 0, ms, 250, ms, 250, ms }, -1);
        if (Build.VERSION.SDK_INT >= 33) {
            v.vibrate(fx, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM));
        } else {
            v.vibrate(fx, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
        }
    }
}
