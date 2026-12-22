import Capacitor
import UIKit

/// Opens an outbound link (Facebook or Instagram post, WhatsApp chat) in the app installed for it
/// (MOB-07), through its universal link only; resolves with `opened: false` when no app claims it,
/// and the web side then opens the in-app browser. `androidPackages` is for Android only.
@objc(ExternalAppPlugin)
public class ExternalAppPlugin: CAPPlugin, CAPBridgedPlugin {
    public let identifier = "ExternalAppPlugin"
    public let jsName = "ExternalApp"
    public let pluginMethods: [CAPPluginMethod] = [
        CAPPluginMethod(name: "open", returnType: CAPPluginReturnPromise)
    ]

    @objc func open(_ call: CAPPluginCall) {
        guard let raw = call.getString("url"), let url = URL(string: raw), url.scheme == "https" else {
            call.reject("Invalid url")
            return
        }
        DispatchQueue.main.async {
            UIApplication.shared.open(url, options: [.universalLinksOnly: true]) { opened in
                call.resolve(["opened": opened])
            }
        }
    }
}
