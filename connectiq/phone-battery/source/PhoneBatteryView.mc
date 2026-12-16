import Toybox.Graphics;
import Toybox.Lang;
import Toybox.System;
import Toybox.Timer;
import Toybox.WatchUi;

class PhoneBatteryView extends WatchUi.View {
    private var _timer as Timer.Timer?;

    public function initialize() {
        View.initialize();
    }

    public function onShow() as Void {
        publishPhoneComplication();
        transmitWatchBattery(false);
        if (_timer == null) {
            _timer = new Timer.Timer();
        }
        _timer.start(method(:onTick), 60000, true);
    }

    public function onHide() as Void {
        var timer = _timer;
        if (timer != null) {
            timer.stop();
        }
    }

    public function onTick() as Void {
        transmitWatchBattery(false);
        WatchUi.requestUpdate();
    }

    public function onUpdate(dc as Dc) as Void {
        var width = dc.getWidth();
        var height = dc.getHeight();
        var center = width / 2;
        dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_BLACK);
        dc.clear();

        dc.drawText(center, height * 0.16, Graphics.FONT_SMALL, "PHONE", Graphics.TEXT_JUSTIFY_CENTER);
        dc.setColor(percentColor(phonePercent(), phoneCharging()), Graphics.COLOR_TRANSPARENT);
        dc.drawText(center, height * 0.28, Graphics.FONT_NUMBER_HOT, phoneDisplay(), Graphics.TEXT_JUSTIFY_CENTER);

        var hint = phonePercent() == null ? "Waiting for phone" : (phoneCharging() ? "Charging" : "Phone battery");
        dc.setColor(Graphics.COLOR_LT_GRAY, Graphics.COLOR_TRANSPARENT);
        dc.drawText(center, height * 0.58, Graphics.FONT_XTINY, hint, Graphics.TEXT_JUSTIFY_CENTER);

        var stats = System.getSystemStats();
        var watchPercent = stats.battery.toNumber();
        var watchText = watchPercent.toString() + "%";
        if (stats.charging) {
            watchText += "+";
        }
        dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_TRANSPARENT);
        dc.drawText(center, height * 0.70, Graphics.FONT_XTINY, "WATCH", Graphics.TEXT_JUSTIFY_CENTER);
        dc.setColor(percentColor(watchPercent, stats.charging), Graphics.COLOR_TRANSPARENT);
        dc.drawText(center, height * 0.76, Graphics.FONT_MEDIUM, watchText, Graphics.TEXT_JUSTIFY_CENTER);
    }

    private function percentColor(percent as Number or Null, charging as Boolean) as Number {
        if (charging) {
            return Graphics.COLOR_GREEN;
        }
        if ((percent != null) && (percent < 20)) {
            return Graphics.COLOR_RED;
        }
        return Graphics.COLOR_WHITE;
    }
}
