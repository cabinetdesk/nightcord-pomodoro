package io.github.cabinetdesk.nightcord;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.InputStream;

/** The ongoing timer notification and chat notifications from the members. */
@CapacitorPlugin(name = "NcNative")
public class NcNativePlugin extends Plugin {

    private static int nextChatId = 1000;
    private static NcNativePlugin instance;

    @Override
    public void load() {
        instance = this;
    }

    /** Pause / resume / reset tapped on the timer notification. */
    static void emit(String action) {
        if (instance == null) return;
        com.getcapacitor.JSObject o = new com.getcapacitor.JSObject();
        o.put("action", action);
        instance.notifyListeners("timerAction", o, true);
    }

    @PluginMethod
    public void timer(PluginCall call) {
        Context ctx = getContext();
        String state = call.getString("state", "off");
        if ("off".equals(state)) {
            TimerService.stop(ctx);
        } else {
            // optLong copes with whole numbers too big for an int, which getDouble would miss
            long endAt = call.getData().optLong("endAt", 0);
            long leftMs = call.getData().optLong("leftMs", 0);
            TimerService.update(ctx, "run".equals(state), endAt, leftMs, call.getString("label", ""));
        }
        call.resolve();
    }

    @PluginMethod
    public void chat(PluginCall call) {
        Context ctx = getContext();
        boolean vib = Boolean.TRUE.equals(call.getBoolean("vib", true));
        String channel = vib ? "nc-chat" : "nc-chat-quiet";
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(channel) == null) {
            NotificationChannel ch = new NotificationChannel(channel, vib ? "Messages from the call" : "Messages from the call (no vibration)", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("When someone in the call says something while you're away");
            ch.enableVibration(vib);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(ctx, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(ctx, 1, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String text = call.getString("text", "");
        NotificationCompat.Builder b = new NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat_nc)
            .setColor(0xFF8888CC)
            .setContentTitle(call.getString("name", ""))
            .setContentText(text)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setGroup("nc-chat")
            .setAutoCancel(true)
            .setContentIntent(pi);
        Bitmap av = avatar(ctx, call.getString("avatar", null));
        if (av != null) b.setLargeIcon(av);
        try {
            if (NotificationManagerCompat.from(ctx).areNotificationsEnabled()) {
                NotificationManagerCompat.from(ctx).notify(nextChatId++, b.build());
            }
        } catch (SecurityException e) {
            // notifications not allowed; nothing to do
        }
        if (nextChatId > 1900) nextChatId = 1000;
        call.resolve();
    }

    @PluginMethod
    public void clearChat(PluginCall call) {
        NotificationManagerCompat nm = NotificationManagerCompat.from(getContext());
        for (int i = 1000; i <= 1900; i++) nm.cancel(i);
        call.resolve();
    }

    private static Bitmap avatar(Context ctx, String path) {
        if (path == null) return null;
        try (InputStream in = ctx.getAssets().open(path)) {
            Bitmap src = BitmapFactory.decodeStream(in);
            if (src == null) return null;
            int s = Math.min(src.getWidth(), src.getHeight());
            Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            new Canvas(out).drawCircle(s / 2f, s / 2f, s / 2f, p);
            return out;
        } catch (Exception e) {
            return null;
        }
    }
}
