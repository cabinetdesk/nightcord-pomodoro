package io.github.cabinetdesk.nightcord;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick Settings tile that deafens / undeafens the app, like the deafen button in the call. */
public class DeafTile extends TileService {

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("nc", Context.MODE_PRIVATE);
    }

    static boolean isDeaf(Context c) {
        return prefs(c).getBoolean("deaf", false);
    }

    /** Called by the app whenever deafen changes, so the tile matches it. */
    static void setDeaf(Context c, boolean deaf) {
        prefs(c).edit().putBoolean("deaf", deaf).apply();
        try {
            TileService.requestListeningState(c, new ComponentName(c, DeafTile.class));
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onStartListening() {
        paint();
    }

    @Override
    public void onClick() {
        if (NcNativePlugin.alive()) {
            // the app is running: let it toggle, it reports the new state back through setDeaf
            NcNativePlugin.emit("deaf");
            boolean now = !isDeaf(this);
            prefs(this).edit().putBoolean("deaf", now).apply();
        } else {
            // the app is closed: remember it, and the app picks it up when it opens
            prefs(this).edit().putBoolean("deaf", !isDeaf(this)).apply();
        }
        paint();
    }

    private void paint() {
        Tile t = getQsTile();
        if (t == null) return;
        boolean deaf = isDeaf(this);
        t.setState(deaf ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setIcon(Icon.createWithResource(this, deaf ? R.drawable.ic_tile_deaf : R.drawable.ic_tile_sound));
        t.setLabel(deaf ? "Deafened" : "Deafen");
        if (Build.VERSION.SDK_INT >= 29) t.setSubtitle("Nightcord");
        t.updateTile();
    }
}
