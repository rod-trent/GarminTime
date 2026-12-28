import Toybox.Background;
import Toybox.Communications;
import Toybox.System;

(:background)
class PhoneBatteryFieldService extends System.ServiceDelegate {
    public function initialize() {
        ServiceDelegate.initialize();
    }

    public function onPhoneAppMessage(msg as Communications.PhoneAppMessage) as Void {
        if (!Background.getPhoneAppMessageEventRegistered()) {
            Background.registerForPhoneAppMessageEvent();
        }
        applyPhoneMessage(msg.data);
        Background.exit(0);
    }
}
