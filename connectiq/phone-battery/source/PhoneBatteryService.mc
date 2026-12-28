import Toybox.Background;
import Toybox.Communications;
import Toybox.Lang;
import Toybox.System;

(:background)
class PhoneBatteryService extends System.ServiceDelegate {
    public function initialize() {
        ServiceDelegate.initialize();
    }

    public function onPhoneAppMessage(msg as Communications.PhoneAppMessage) as Void {
        try {
            // Charging can pause the watch. Re-arm the schedule before replying.
            registerSync();
            applyPhoneMessage(msg.data);
            publishPhoneComplication();
            transmitWatchBattery(true);
        } catch (ex) {
            finishBackground();
        }
    }

    public function onTemporalEvent() as Void {
        try {
            registerSync();
            publishPhoneComplication();
            transmitWatchBattery(true);
        } catch (ex) {
            finishBackground();
        }
    }
}
