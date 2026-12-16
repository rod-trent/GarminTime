import Toybox.Graphics;
import Toybox.Lang;
import Toybox.System;
import Toybox.Timer;
import Toybox.WatchUi;

class PhoneBatteryView extends WatchUi.View {
    private var _timer as Timer.Timer?;
    private var _visible as Boolean;

    public function initialize() {
        View.initialize();
        _visible = false;
    }

    public function onShow() as Void {
        _visible = true;
        if (_timer == null) {
            _timer = new Timer.Timer();
        }
        // Wait until the screen has stayed open. Sending during the first
        // frame crashed the watch when the screen was closed immediately.
        _timer.start(method(:onFirstTick), 1000, false);
    }

    public function onHide() as Void {
        _visible = false;
        var timer = _timer;
        if (timer != null) {
            timer.stop();
        }
    }

    public function onFirstTick() as Void {
        if (!_visible) {
            return;
        }
        transmitWatchBattery(false);
        WatchUi.requestUpdate();
        var timer = _timer;
        if (timer != null) {
            timer.start(method(:onTick), 5000, true);
        }
    }

    public function onTick() as Void {
        if (!_visible) {
            return;
        }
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
