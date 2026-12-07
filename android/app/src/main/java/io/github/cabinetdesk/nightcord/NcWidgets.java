package io.github.cabinetdesk.nightcord;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.View;
import android.widget.RemoteViews;
import org.json.JSONArray;
import org.json.JSONObject;

/** Draws the three home-screen widgets from the state the app last sent. */
public class NcWidgets {

    private static final String PREF = "ncw";
    private static final int TRACK = 0xFF3D3450, MUTED = 0xFFC9BFD8, INK = 0xFF1B1424;

    static void save(Context c, String json) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("s", json).apply();
        refresh(c);
    }

    static JSONObject state(Context c) {
        try {
            return new JSONObject(c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("s", "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /** The app was closed: no session, not in the call. */
    static void markIdle(Context c) {
        JSONObject s = state(c);
        try {
            s.put("run", false);
            s.put("active", false);
            s.put("inCall", false);
            JSONArray m = s.optJSONArray("members");
            if (m != null) for (int i = 0; i < m.length(); i++) m.getJSONObject(i).put("st", "off");
        } catch (Exception ignored) {
        }
        save(c, s.toString());
    }

    static void refresh(Context c) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            JSONObject s = state(c);
            for (int id : m.getAppWidgetIds(new ComponentName(c, WidgetCall.class))) m.updateAppWidget(id, call(c, s));
            for (int id : m.getAppWidgetIds(new ComponentName(c, WidgetChat.class))) m.updateAppWidget(id, chat(c, s));
            for (int id : m.getAppWidgetIds(new ComponentName(c, WidgetVoice.class))) m.updateAppWidget(id, voice(c, s));
            int[] cl = m.getAppWidgetIds(new ComponentName(c, WidgetClock.class));
            for (int id : cl) m.updateAppWidget(id, clock(c, s));
            if (cl.length > 0) wakeClock(c, s);
        } catch (Exception ignored) {
        }
    }

    // ---------- pieces

    private static int color(String hex, int fallback) {
        try {
            return Color.parseColor(hex);
        } catch (Exception e) {
            return fallback;
        }
    }

    private static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static PendingIntent open(Context c, String action, int req) {
        Intent i = new Intent(c, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (action != null) i.putExtra("nc_action", action);
        return PendingIntent.getActivity(c, req, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static PendingIntent act(Context c, String action, int req) {
        Intent i = new Intent(c, WidgetAction.class).setAction("nc.w." + action);
        return PendingIntent.getBroadcast(c, req, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static Bitmap ring(Context c, float frac, int accent) {
        int sz = dp(c, 104);
        Bitmap b = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(sz * 0.065f);
        p.setStrokeCap(Paint.Cap.ROUND);
        float pad = p.getStrokeWidth() / 2f + 1;
        RectF r = new RectF(pad, pad, sz - pad, sz - pad);
        p.setColor(TRACK);
        cv.drawArc(r, 0, 360, false, p);
        p.setColor(accent);
        if (frac > 0.003f) cv.drawArc(r, -90, 360f * Math.min(1f, frac), false, p);
        return b;
    }

    private static Bitmap small(Context c, String av, int px) {
        Bitmap a = NcNativePlugin.avatar(c, av);
        if (a == null) return null;
        return Bitmap.createScaledBitmap(a, px, px, true);
    }

    /** Overlapping avatars with a status dot each; anyone not in the call is faded. */
    private static Bitmap stack(Context c, JSONArray mem) {
        int n = mem == null ? 0 : mem.length();
        if (n == 0) return null;
        int d = dp(c, 30), step = dp(c, 24), ring = dp(c, 2), dot = dp(c, 10);
        Bitmap b = Bitmap.createBitmap(step * (n - 1) + d + ring, d + ring, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < n; i++) {
            JSONObject m = mem.optJSONObject(i);
            if (m == null) continue;
            String st = m.optString("st", "off");
            float x = i * step, cx = x + d / 2f, cy = d / 2f;
            p.setAlpha(255);
            p.setColor(0xFF2A2338);
            cv.drawCircle(cx, cy, d / 2f + ring / 2f, p);
            Bitmap a = small(c, m.optString("av"), d - ring * 2);
            Paint ap = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            ap.setAlpha("in".equals(st) ? 255 : 120);
            if (a != null) cv.drawBitmap(a, x + ring, ring, ap);
            else {
                ap.setColor(color(m.optString("color"), MUTED));
                cv.drawCircle(cx, cy, d / 2f - ring, ap);
            }
            p.setColor(0xFF2A2338);
            cv.drawCircle(x + d - dot / 2f, d - dot / 2f, dot / 2f + ring / 2f, p);
            p.setColor("in".equals(st) ? 0xFF3BA55D : "away".equals(st) ? 0xFFF0B232 : 0xFF80848E);
            cv.drawCircle(x + d - dot / 2f, d - dot / 2f, dot / 2f - ring / 2f, p);
        }
        return b;
    }

    private static CharSequence said(JSONObject m) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        if (m == null) return sb;
        String name = m.optString("name");
        sb.append(name);
        sb.setSpan(new ForegroundColorSpan(color(m.optString("color"), MUTED)), 0, name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), 0, name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append("  ").append(m.optString("text"));
        return sb;
    }

    private static String mmss(long ms) {
        long s = Math.max(0, (ms + 999) / 1000);
        return (s / 60) + ":" + String.format(java.util.Locale.ROOT, "%02d", s % 60);
    }

    private static String inCallLine(JSONArray mem) {
        StringBuilder names = new StringBuilder();
        int n = 0, count = 0;
        if (mem != null) for (int i = 0; i < mem.length(); i++) if ("in".equals(mem.optJSONObject(i).optString("st"))) count++;
        if (count == 0) return "nobody is in the call right now";
        if (mem != null) for (int i = 0; i < mem.length(); i++) {
            JSONObject m = mem.optJSONObject(i);
            if (!"in".equals(m.optString("st"))) continue;
            n++;
            if (n > 1) names.append(n == count ? " and " : ", ");
            names.append(m.optString("name"));
        }
        return names + (count == 1 ? " is in the call" : " are in the call");
    }

    // ---------- the 4x2 call widget

    static RemoteViews call(Context c, JSONObject s) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.nc_w_call);
        int accent = color(s.optString("accent"), 0xFFD88AB0);
        boolean run = s.optBoolean("run"), active = s.optBoolean("active");
        long total = Math.max(1, s.optLong("totalMs", 25 * 60000L));
        long left = run ? s.optLong("endAt") - System.currentTimeMillis() : s.optLong("leftMs", total);
        if (run && left <= 0) {
            run = false;
            left = 0;
        }
        String mode = s.optString("mode", "focus");
        v.setImageViewBitmap(R.id.w_ring, ring(c, (float) left / total, accent));
        if (run) {
            v.setViewVisibility(R.id.w_chrono, View.VISIBLE);
            v.setViewVisibility(R.id.w_time, View.GONE);
            v.setChronometer(R.id.w_chrono, SystemClock.elapsedRealtime() + left, null, true);
            v.setChronometerCountDown(R.id.w_chrono, true);
        } else {
            v.setViewVisibility(R.id.w_chrono, View.GONE);
            v.setViewVisibility(R.id.w_time, View.VISIBLE);
            v.setTextViewText(R.id.w_time, mmss(left));
        }
        String modeLabel = "focus".equals(mode) ? "focus" : "short".equals(mode) ? "short break" : "long break";
        v.setTextViewText(R.id.w_mode, run ? modeLabel : active ? "paused" : "ready");
        v.setTextViewText(R.id.w_session, s.optString("label", "Focus session · 1 of 4"));
        JSONObject bd = s.optJSONObject("buddy");
        if (bd != null) {
            v.setViewVisibility(R.id.w_buddy_row, View.VISIBLE);
            Bitmap a = small(c, bd.optString("av"), dp(c, 18));
            if (a != null) v.setImageViewBitmap(R.id.w_buddy_av, a);
            v.setTextViewText(R.id.w_buddy, "with " + bd.optString("name"));
        } else v.setViewVisibility(R.id.w_buddy_row, View.GONE);
        // play / pause: start opens the app, the rest work from the home screen
        v.setImageViewResource(R.id.w_go_icon, run ? R.drawable.ic_w_pause : R.drawable.ic_w_play);
        v.setInt(R.id.w_go_bg, "setColorFilter", accent);
        v.setOnClickPendingIntent(R.id.w_go, active ? act(c, run ? "pause" : "resume", 51) : open(c, "start", 52));
        boolean deaf = s.optBoolean("deaf");
        v.setImageViewResource(R.id.w_deaf_icon, deaf ? R.drawable.ic_tile_deaf : R.drawable.ic_tile_sound);
        v.setInt(R.id.w_deaf_bg, "setColorFilter", deaf ? 0xFFDA5B5B : TRACK);
        v.setOnClickPendingIntent(R.id.w_deaf, act(c, "deaf", 53));
        v.setOnClickPendingIntent(R.id.w_skip, active ? act(c, "skip", 54) : open(c, null, 55));
        Bitmap st = stack(c, s.optJSONArray("members"));
        if (st != null) v.setImageViewBitmap(R.id.w_members, st);
        JSONArray ch = s.optJSONArray("chat");
        v.setTextViewText(R.id.w_last, ch != null && ch.length() > 0 ? said(ch.optJSONObject(ch.length() - 1)) : "# 作業 is quiet");
        v.setOnClickPendingIntent(R.id.w_timer, open(c, null, 50));
        v.setOnClickPendingIntent(R.id.w_bottom, open(c, null, 56));
        return v;
    }

    // ---------- the 2x2 clock: your session, or how long until 25:00

    private static final long H = 3600000L;

    /** Next 1:00 (25:00) at or after now, and whether it is 25:00 right now (1:00 to 1:59). */
    private static long next25(long now) {
        java.util.Calendar k = java.util.Calendar.getInstance();
        k.setTimeInMillis(now);
        k.set(java.util.Calendar.HOUR_OF_DAY, 1);
        k.set(java.util.Calendar.MINUTE, 0);
        k.set(java.util.Calendar.SECOND, 0);
        k.set(java.util.Calendar.MILLISECOND, 0);
        if (k.getTimeInMillis() + H <= now) k.add(java.util.Calendar.DAY_OF_YEAR, 1);
        return k.getTimeInMillis();
    }

    static RemoteViews clock(Context c, JSONObject s) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.nc_w_clock);
        int accent = color(s.optString("accent"), 0xFFD88AB0);
        long now = System.currentTimeMillis();
        boolean run = s.optBoolean("run"), active = s.optBoolean("active");
        long total = Math.max(1, s.optLong("totalMs", 25 * 60000L));
        long left = run ? s.optLong("endAt") - now : s.optLong("leftMs", total);
        if (run && left <= 0) { run = false; active = false; }
        if (active) {
            v.setImageViewBitmap(R.id.w_ring, ring(c, (float) left / total, accent));
            String mode = s.optString("mode", "focus");
            String lab = "focus".equals(mode) ? "focus" : "short".equals(mode) ? "short break" : "long break";
            countdown(v, run, left);
            v.setTextViewText(R.id.w_mode, run ? lab : "paused");
        } else {
            long t = next25(now);
            if (now >= t) {
                // it is 25:00
                v.setImageViewBitmap(R.id.w_ring, ring(c, 1f, accent));
                v.setViewVisibility(R.id.w_chrono, View.GONE);
                v.setViewVisibility(R.id.w_time, View.VISIBLE);
                v.setTextViewText(R.id.w_time, "25:00");
                v.setTextViewText(R.id.w_mode, "its 25:00 ♪");
            } else {
                // the ring fills up from 2:00 towards 25:00
                float frac = 1f - (float) (t - now) / (23 * H);
                v.setImageViewBitmap(R.id.w_ring, ring(c, Math.max(0f, frac), accent));
                countdown(v, true, t - now);
                v.setTextViewText(R.id.w_mode, "until 25:00");
            }
        }
        v.setOnClickPendingIntent(R.id.w_root, open(c, null, 80));
        return v;
    }

    private static void countdown(RemoteViews v, boolean ticking, long left) {
        if (ticking) {
            v.setViewVisibility(R.id.w_chrono, View.VISIBLE);
            v.setViewVisibility(R.id.w_time, View.GONE);
            v.setChronometer(R.id.w_chrono, SystemClock.elapsedRealtime() + left, null, true);
            v.setChronometerCountDown(R.id.w_chrono, true);
        } else {
            v.setViewVisibility(R.id.w_chrono, View.GONE);
            v.setViewVisibility(R.id.w_time, View.VISIBLE);
            v.setTextViewText(R.id.w_time, mmss(left));
        }
    }

    /** Wake the clock at 25:00, at 26:00, and every half hour so its ring keeps moving. */
    private static void wakeClock(Context c, JSONObject s) {
        long now = System.currentTimeMillis(), t = next25(now);
        long at = now >= t ? t + H : t;
        at = Math.min(at, now + 30 * 60000L);
        if (s.optBoolean("run")) at = Math.min(at, Math.max(now + 60000L, s.optLong("endAt") + 1000));
        Intent i = new Intent(c, WidgetClock.class).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE);
        i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c, WidgetClock.class)));
        PendingIntent pi = PendingIntent.getBroadcast(c, 81, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        android.app.AlarmManager am = (android.app.AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.setWindow(android.app.AlarmManager.RTC, at, 60000L, pi);
    }

    // ---------- the 2x2 group chat widget

    static RemoteViews chat(Context c, JSONObject s) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.nc_w_chat);
        JSONArray ch = s.optJSONArray("chat");
        int n = ch == null ? 0 : ch.length();
        int[][] ids = {{R.id.w_c1, R.id.w_c1n, R.id.w_c1t}, {R.id.w_c2, R.id.w_c2n, R.id.w_c2t}};
        for (int i = 0; i < 2; i++) {
            JSONObject m = n - 2 + i >= 0 ? ch.optJSONObject(n - 2 + i) : null;
            if (m == null) {
                v.setViewVisibility(ids[i][0], View.GONE);
                continue;
            }
            v.setViewVisibility(ids[i][0], View.VISIBLE);
            v.setTextViewText(ids[i][1], m.optString("name"));
            v.setTextColor(ids[i][1], color(m.optString("color"), MUTED));
            v.setTextViewText(ids[i][2], m.optString("text"));
        }
        v.setOnClickPendingIntent(R.id.w_root, open(c, null, 60));
        return v;
    }

    // ---------- the 4x1 voice chat widget

    static RemoteViews voice(Context c, JSONObject s) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.nc_w_voice);
        int accent = color(s.optString("accent"), 0xFFD88AB0);
        boolean in = s.optBoolean("inCall");
        v.setTextViewText(R.id.w_who, inCallLine(s.optJSONArray("members")));
        v.setTextViewText(R.id.w_join_t, in ? "Open" : "Join");
        v.setInt(R.id.w_join_bg, "setColorFilter", in ? TRACK : accent);
        v.setTextColor(R.id.w_join_t, in ? 0xFFF4EEF8 : INK);
        v.setOnClickPendingIntent(R.id.w_join, open(c, in ? null : "join", 71));
        v.setOnClickPendingIntent(R.id.w_root, open(c, null, 70));
        return v;
    }
}
