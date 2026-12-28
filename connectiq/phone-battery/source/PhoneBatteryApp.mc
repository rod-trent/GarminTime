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
        // Keep the background schedule armed. Opening the app used to delete it,
        // and a missed onStop then left sync off until the app was closed cleanly.
        registerSync();
    }

    public function onStop(state as Dictionary?) as Void {
        registerSync();
    }

    public function getInitialView() as [Views] or [Views, InputDelegates] {
        registerSync();
        try {
            Communications.registerForPhoneAppMessages(method(:onPhoneMessage));
        } catch (ex) {
        }
        return [new PhoneBatteryView()];
    }

    (:glance)
    public function getGlanceView() as [GlanceView] or [GlanceView, GlanceViewDelegate] or Null {
        // Scrolling to the glance is enough to restore a schedule that was lost.
        registerSync();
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
