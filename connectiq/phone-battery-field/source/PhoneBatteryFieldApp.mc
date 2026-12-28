import Toybox.Application;
import Toybox.Background;
import Toybox.Communications;
import Toybox.Lang;
import Toybox.System;
import Toybox.WatchUi;

(:background)
class PhoneBatteryFieldApp extends Application.AppBase {
    public function initialize() {
        AppBase.initialize();
    }

    public function onStart(state as Dictionary?) as Void {
        if (!Background.getPhoneAppMessageEventRegistered()) {
            Background.registerForPhoneAppMessageEvent();
        }
    }

    public function onStop(state as Dictionary?) as Void {
    }

    public function getInitialView() as [Views] or [Views, InputDelegates] {
        if (!Background.getPhoneAppMessageEventRegistered()) {
            Background.registerForPhoneAppMessageEvent();
        }
        Communications.registerForPhoneAppMessages(method(:onPhoneMessage));
        return [new PhoneBatteryFieldView()];
    }

    (:background)
    public function getServiceDelegate() as [ServiceDelegate] {
        return [new PhoneBatteryFieldService()];
    }

    public function onPhoneMessage(msg as Communications.PhoneAppMessage) as Void {
        applyPhoneMessage(msg.data);
        WatchUi.requestUpdate();
    }
}
