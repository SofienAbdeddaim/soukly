package tn.soukly.app;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import org.json.JSONException;

/**
 * Opens an outbound link (Facebook or Instagram post, WhatsApp chat) in the app installed for it
 * (MOB-07). The link is given to each package in turn; resolves with opened: false when none is
 * installed, and the web side then opens the in-app browser. No queries element is needed in the
 * manifest: an explicit package is started without looking at the installed apps.
 */
@CapacitorPlugin(name = "ExternalApp")
public class ExternalAppPlugin extends Plugin {

    @PluginMethod
    public void open(PluginCall call) {
        String url = call.getString("url");
        JSArray packages = call.getArray("androidPackages", new JSArray());
        if (url == null) {
            call.reject("Missing url");
            return;
        }
        boolean opened = false;
        try {
            for (String androidPackage : packages.<String>toList()) {
                if (start(url, androidPackage)) {
                    opened = true;
                    break;
                }
            }
        } catch (JSONException e) {
            call.reject("Invalid androidPackages", e);
            return;
        }
        JSObject result = new JSObject();
        result.put("opened", opened);
        call.resolve(result);
    }

    private boolean start(String url, String androidPackage) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        intent.setPackage(androidPackage);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            getContext().startActivity(intent);
            return true;
        } catch (ActivityNotFoundException e) {
            return false;
        }
    }
}
