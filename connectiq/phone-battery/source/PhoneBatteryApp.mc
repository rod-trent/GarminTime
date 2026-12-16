import Toybox.Application;
import Toybox.Communications;
import Toybox.Lang;
import Toybox.System;
import Toybox.WatchUi;

(:background :glance)
class PhoneBatteryApp extends Application.AppBase {
    public function initialize() {
        AppBase.initialize();
    }

    public function onStart(state as Dictionary?) as Void {
    }

    public function onStop(state as Dictionary?) as Void {
        // Arm the background sync only after the screen has closed cleanly.
        registerSync();
    }

    public function getInitialView() as [Views] or [Views, InputDelegates] {
        // The previous build registered this on launch, then crashed the watch.
        // Drop that schedule before drawing anything.
        disarmBackground();
        try {
            Communications.registerForPhoneAppMessages(method(:onPhoneMessage));
        } catch (ex) {
        }
        return [new PhoneBatteryView()];
    }

    (:glance)
    public function getGlanceView() as [GlanceView] or [GlanceView, GlanceViewDelegate] or Null {
        return [new PhoneBatteryGlance()];
    }

    (:background)
    public function getServiceDelegate() as [ServiceDelegate] {
        return [new PhoneBatteryService()];
    }

    public function onPhoneMessage(msg as Communications.PhoneAppMessage) as Void {
        applyPhoneMessage(msg.data);
        publishPhoneComplication();
        transmitWatchBattery(false);
        try {
            WatchUi.requestUpdate();
        } catch (ex) {
        }
    }
}
