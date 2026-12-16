import Toybox.Application.Storage;
import Toybox.Background;
import Toybox.Communications;
import Toybox.Complications;
import Toybox.Lang;
import Toybox.System;
import Toybox.Time;

// Phone -> watch: "p:<percent>:<charging 0|1>"
// Watch -> phone: "w:<percent>:<charging 0|1>"
// The same strings are parsed by the data field and the Android app.

(:background :glance)
function applyPhoneMessage(data as Object) as Void {
    if (!(data instanceof String)) {
        return;
    }
    var text = data as String;
    // substring() is a new String. == and != compare references, so the
    // prefix has to be checked with equals() or every message is ignored.
    if ((text.length() < 3) || !text.substring(0, 2).equals("p:")) {
        return;
    }

    var digits = "";
    var charging = false;
    var pastSeparator = false;
    for (var i = 2; i < text.length(); i += 1) {
        var ch = text.substring(i, i + 1);
        if (ch.equals(":")) {
            pastSeparator = true;
        } else if (!pastSeparator) {
            digits += ch;
        } else if (ch.equals("1")) {
            charging = true;
        }
    }

    var parsed = digits.toNumber();
    if (parsed == null) {
        return;
    }
    var percent = parsed;
    if (percent < 0) {
        percent = 0;
    } else if (percent > 100) {
        percent = 100;
    }
    Storage.setValue("phonePct", percent);
    Storage.setValue("phoneChg", charging);
}

(:background :glance)
function phonePercent() as Number or Null {
    var value = Storage.getValue("phonePct");
    if (value instanceof Number) {
        return value as Number;
    }
    return null;
}

(:background :glance)
function phoneCharging() as Boolean {
    return Storage.getValue("phoneChg") == true;
}

(:background :glance)
function phoneDisplay() as String {
    var percent = phonePercent();
    if (percent == null) {
        return "---";
    }
    if (phoneCharging()) {
        return percent.toString() + "%+";
    }
    return percent.toString() + "%";
}

(:background)
function watchPayload() as String {
    var stats = System.getSystemStats();
    var percent = stats.battery.toNumber();
    if (percent < 0) {
        percent = 0;
    } else if (percent > 100) {
        percent = 100;
    }
    var charging = stats.charging ? "1" : "0";
    return "w:" + percent.toString() + ":" + charging;
}

(:background)
function publishPhoneComplication() as Void {
    var percent = phonePercent();
    if (percent == null) {
        return;
    }
    try {
        Complications.updateComplication(0, {
            :value => percent,
            :units => "%"
        });
    } catch (ex) {
    }
}

// The transmit callback target has to stay referenced. A listener that only
// lives in a local variable can be collected while the send is still in
// flight, and the late callback will reboot the watch.
(:background)
var _quietListener as QuietTransmit?;
(:background)
var _exitListener as ExitAfterTransmit?;
(:background)
var _backgroundFinished as Boolean = false;

(:background)
class QuietTransmit extends Communications.ConnectionListener {
    public function initialize() {
        ConnectionListener.initialize();
    }

    public function onComplete() as Void {
    }

    public function onError() as Void {
    }
}

(:background)
class ExitAfterTransmit extends Communications.ConnectionListener {
    public function initialize() {
        ConnectionListener.initialize();
    }

    public function onComplete() as Void {
        finishBackground();
    }

    public function onError() as Void {
        finishBackground();
    }
}

(:background)
function finishBackground() as Void {
    if (_backgroundFinished) {
        return;
    }
    _backgroundFinished = true;
    Background.exit(0);
}

(:background)
function transmitWatchBattery(exitAfter as Boolean) as Void {
    var listener = exitAfter ? _exitListener as Communications.ConnectionListener? : _quietListener as Communications.ConnectionListener?;
    if (listener == null) {
        if (exitAfter) {
            _exitListener = new ExitAfterTransmit();
            listener = _exitListener;
        } else {
            _quietListener = new QuietTransmit();
            listener = _quietListener;
        }
    }
    try {
        Communications.transmit(watchPayload(), null, listener as Communications.ConnectionListener);
    } catch (ex) {
        if (exitAfter) {
            finishBackground();
        }
    }
}

(:background)
function disarmBackground() as Void {
    try {
        Background.deleteTemporalEvent();
    } catch (ex) {
    }
    try {
        Background.deletePhoneAppMessageEvent();
    } catch (ex) {
    }
}

(:background :glance)
function registerSync() as Void {
    try {
        if (!Background.getPhoneAppMessageEventRegistered()) {
            Background.registerForPhoneAppMessageEvent();
        }
        if (Background.getTemporalEventRegisteredTime() == null) {
            // Five minutes is the shortest interval Connect IQ allows.
            Background.registerForTemporalEvent(new Time.Duration(5 * 60));
        }
    } catch (ex) {
    }
}
