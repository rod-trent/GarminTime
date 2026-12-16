import Toybox.Activity;
import Toybox.Lang;
import Toybox.Time;
import Toybox.WatchUi;

class PhoneBatteryFieldView extends WatchUi.SimpleDataField {
    public function initialize() {
        SimpleDataField.initialize();
        label = "Phone";
    }

    public function compute(info as Activity.Info) as Numeric or Duration or String or Null {
        label = phoneCharging() ? "Phone+" : "Phone";
        var percent = phonePercent();
        if (percent == null) {
            return "---";
        }
        return percent;
    }
}
