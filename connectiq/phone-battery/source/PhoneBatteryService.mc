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
        applyPhoneMessage(msg.data);
        publishPhoneComplication();
        transmitWatchBattery(true);
    }

    public function onTemporalEvent() as Void {
        publishPhoneComplication();
        transmitWatchBattery(true);
    }
}
