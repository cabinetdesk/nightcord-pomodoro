package io.github.cabinetdesk.nightcord;

import android.content.Intent;
import android.os.Bundle;
import androidx.activity.EdgeToEdge;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        registerPlugin(NcNativePlugin.class);
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        // opened from a widget button: the page picks this up once it has loaded
        String a = getIntent() == null ? null : getIntent().getStringExtra("nc_action");
        if (a != null) NcNativePlugin.pending = a;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String a = intent == null ? null : intent.getStringExtra("nc_action");
        if (a == null) return;
        if (NcNativePlugin.alive()) NcNativePlugin.emit(a);
        else NcNativePlugin.pending = a;
    }
}
