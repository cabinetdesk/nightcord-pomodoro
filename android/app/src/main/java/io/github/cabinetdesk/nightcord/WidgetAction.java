package io.github.cabinetdesk.nightcord;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import org.json.JSONObject;

/** Buttons on the widgets that work without opening the app. */
public class WidgetAction extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (a == null || !a.startsWith("nc.w.")) return;
        a = a.substring(5);
        if (NcNativePlugin.alive()) {
            NcNativePlugin.emit(a);
            return;
        }
        if ("deaf".equals(a)) {
            // the app is closed: flip it like the Quick Settings tile does
            boolean now = !DeafTile.isDeaf(c);
            DeafTile.setDeaf(c, now);
            JSONObject s = NcWidgets.state(c);
            try {
                s.put("deaf", now);
            } catch (Exception ignored) {
            }
            NcWidgets.save(c, s.toString());
        }
    }
}
