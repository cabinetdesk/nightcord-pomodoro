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
import android.os.Build;
import android.provider.Settings;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.Person;
import androidx.core.graphics.drawable.IconCompat;
import java.util.ArrayList;
import java.util.HashMap;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.InputStream;

/** The ongoing timer notification and chat notifications from the members. */
@CapacitorPlugin(name = "NcNative")
public class NcNativePlugin extends Plugin {

    private static final int CHAT_ID = 1000;
    // conversations shown in notifications ("group" for the server, "dm-<member>" for DMs): {name, text, avatar path, time}
    private static final HashMap<String, ArrayList<String[]>> threads = new HashMap<>();
    private static final HashMap<String, Bitmap> avatars = new HashMap<>();
    private static NcNativePlugin instance;

    @Override
    public void load() {
        instance = this;
    }

    @Override
    protected void handleOnDestroy() {
        if (instance == this) instance = null;
    }

    /** What a widget asked for before the page was ready to hear it (start, join). */
    static volatile String pending = null;

    @PluginMethod
    public void widget(PluginCall call) {
        NcWidgets.save(getContext(), call.getString("s", "{}"));
        call.resolve();
    }

    @PluginMethod
    public void takeAction(PluginCall call) {
        com.getcapacitor.JSObject o = new com.getcapacitor.JSObject();
        o.put("action", pending);
        pending = null;
        call.resolve(o);
    }

    static boolean alive() {
        return instance != null;
    }

    /** Keeps the Quick Settings tile in step with deafen in the app. */
    @PluginMethod
    public void setDeaf(PluginCall call) {
        DeafTile.setDeaf(getContext(), Boolean.TRUE.equals(call.getBoolean("deaf", false)));
        call.resolve();
    }

    @PluginMethod
    public void getDeaf(PluginCall call) {
        com.getcapacitor.JSObject o = new com.getcapacitor.JSObject();
        o.put("deaf", DeafTile.isDeaf(getContext()));
        call.resolve(o);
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
            TimerService.update(ctx, "run".equals(state), endAt, leftMs, call.getString("label", ""), call.getString("short", ""), Boolean.TRUE.equals(call.getBoolean("deaf", false)), call.getData().optLong("buzz", 0), call.getString("avatar", ""), call.getString("color", "#8888cc"));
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
        String name = call.getString("name", "");
        String text = call.getString("text", "");
        String avatarPath = call.getString("avatar", null);
        String thread = call.getString("thread", "group");
        boolean dm = thread.startsWith("dm-");
        ArrayList<String[]> messages = threads.get(thread);
        if (messages == null) {
            messages = new ArrayList<>();
            threads.put(thread, messages);
        }
        messages.add(new String[] { name, text, avatarPath, String.valueOf(System.currentTimeMillis()) });
        while (messages.size() > 12) messages.remove(0);
        int notifId = dm ? CHAT_ID + 100 + (thread.hashCode() & 0x3f) : CHAT_ID;

        Person me = new Person.Builder().setName(call.getString("me", "you")).setKey("you").build();
        NotificationCompat.MessagingStyle style = new NotificationCompat.MessagingStyle(me)
            .setConversationTitle(dm ? null : "25時、ナイトコードで。")
            .setGroupConversation(!dm);
        for (String[] m : messages) {
            Person.Builder pb = new Person.Builder().setName(m[0]).setKey(m[0]);
            Bitmap b = avatar(ctx, m[2]);
            if (b != null) pb.setIcon(IconCompat.createWithBitmap(b));
            style.addMessage(m[1], Long.parseLong(m[3]), pb.build());
        }
        NotificationCompat.Builder b = new NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat_nc)
            .setColor(0xFF8888CC)
            .setContentTitle(name)
            .setContentText(text)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setSilent(Boolean.TRUE.equals(call.getBoolean("silent", false)))
            .setAutoCancel(true)
            .setContentIntent(pi);
        Bitmap av = avatar(ctx, avatarPath);
        if (av != null) b.setLargeIcon(av);
        try {
            if (NotificationManagerCompat.from(ctx).areNotificationsEnabled()) {
                NotificationManagerCompat.from(ctx).notify(notifId, b.build());
            }
        } catch (SecurityException e) {
            // notifications not allowed; nothing to do
        }
        call.resolve();
    }

    /** Whether Android lets this app show its timer as a Live Update (status bar pill, Now Bar). */
    @PluginMethod
    public void liveStatus(PluginCall call) {
        com.getcapacitor.JSObject o = new com.getcapacitor.JSObject();
        boolean supported = Build.VERSION.SDK_INT >= 36;
        o.put("supported", supported);
        boolean allowed = false;
        if (supported) {
            try {
                NotificationManager nm = (NotificationManager) getContext().getSystemService(Context.NOTIFICATION_SERVICE);
                allowed = nm.canPostPromotedNotifications();
            } catch (Throwable ignored) {
            }
        }
        o.put("allowed", allowed);
        call.resolve(o);
    }

    @PluginMethod
    public void openLiveSettings(PluginCall call) {
        Context ctx = getContext();
        String pkg = ctx.getPackageName();
        Intent i = new Intent(Build.VERSION.SDK_INT >= 36 ? "android.settings.APP_NOTIFICATION_PROMOTION_SETTINGS" : Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(i);
        } catch (Exception e) {
            try {
                ctx.startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) {
            }
        }
        call.resolve();
    }

    /** Keep the screen on while the app is open ("always on" button). */
    @PluginMethod
    public void keepAwake(PluginCall call) {
        boolean on = Boolean.TRUE.equals(call.getBoolean("on", false));
        getActivity().runOnUiThread(() -> {
            if (on) getActivity().getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getActivity().getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        });
        call.resolve();
    }

    @PluginMethod
    public void clearChat(PluginCall call) {
        threads.clear();
        // only cancel the chat notifications that are actually showing: hundreds of cancel calls in a row
        // trip Android's notification rate limit, which freezes live notifications (ours and other apps')
        android.app.NotificationManager nm = (android.app.NotificationManager) getContext().getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            try {
                for (android.service.notification.StatusBarNotification sb : nm.getActiveNotifications()) {
                    int id = sb.getId();
                    if (id >= 1000 && id <= 1900) nm.cancel(id);
                }
            } catch (Exception ignored) {
            }
        }
        call.resolve();
    }

    static Bitmap avatar(Context ctx, String path) {
        if (path == null || path.isEmpty()) return null;
        if (avatars.containsKey(path)) return avatars.get(path);
        try (InputStream in = ctx.getAssets().open(path)) {
            Bitmap src = BitmapFactory.decodeStream(in);
            if (src == null) return null;
            int s = Math.min(src.getWidth(), src.getHeight());
            Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            new Canvas(out).drawCircle(s / 2f, s / 2f, s / 2f, p);
            avatars.put(path, out);
            return out;
        } catch (Exception e) {
            return null;
        }
    }
}
