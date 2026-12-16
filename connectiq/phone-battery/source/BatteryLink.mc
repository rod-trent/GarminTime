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
    if ((text.length() < 3) || (text.substring(0, 2) != "p:")) {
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
        Complications.updateComplication(0, {
            :value => "---",
            :units => null
        });
        return;
    }
    Complications.updateComplication(0, {
        :value => percent,
        :units => "%"
    });
}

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
        Background.exit(null);
    }

    public function onError() as Void {
        Background.exit(null);
    }
}

(:background)
function transmitWatchBattery(exitAfter as Boolean) as Void {
    var listener = exitAfter ? new ExitAfterTransmit() : new QuietTransmit();
    try {
        Communications.transmit(watchPayload(), null, listener);
    } catch (ex) {
        if (exitAfter) {
            Background.exit(null);
        }
    }
}

(:background :glance)
function registerSync() as Void {
    if (!Background.getPhoneAppMessageEventRegistered()) {
        Background.registerForPhoneAppMessageEvent();
    }
    if (Background.getTemporalEventRegisteredTime() == null) {
        // Five minutes is the shortest interval Connect IQ allows.
        Background.registerForTemporalEvent(new Time.Duration(5 * 60));
    }
}
