package tn.soukly.app;

import android.content.Intent;
import android.os.Bundle;
import androidx.activity.EdgeToEdge;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // MOB-07: plugin of the app itself, registered before the bridge starts.
        registerPlugin(ExternalAppPlugin.class);
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        // Push notifications (MOB-06): a notification tapped while the app was closed starts it
        // with the message in the extras of the launch intent. The Firebase Messaging plugin reads
        // them only from a new intent: the launch intent is handed to it the same way, and it keeps
        // the event until the app listens.
        Intent intent = getIntent();
        if (savedInstanceState == null && intent != null && intent.getExtras() != null
                && intent.getExtras().containsKey("google.message_id") && bridge != null) {
            bridge.onNewIntent(intent);
        }
    }
}
