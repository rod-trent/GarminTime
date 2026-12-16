import Toybox.Application.Storage;
import Toybox.Lang;

// Phone -> watch: "p:<percent>:<charging 0|1>"

(:background)
function applyPhoneMessage(data as Object) as Void {
    if (!(data instanceof String)) {
        return;
    }
    var text = data as String;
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

(:background)
function phonePercent() as Number or Null {
    var value = Storage.getValue("phonePct");
    if (value instanceof Number) {
        return value as Number;
    }
    return null;
}

(:background)
function phoneCharging() as Boolean {
    return Storage.getValue("phoneChg") == true;
}
