package com.rodtrent.garmintime

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class WatchBatteryWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        update(context)
    }

    companion object {
        fun update(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, WatchBatteryWidget::class.java))
            if (ids.isEmpty()) {
                return
            }
            val views = RemoteViews(context.packageName, R.layout.widget_watch_battery)
            views.setTextViewText(R.id.watch_percent, percentText(BatteryStore.watchPercent(context), BatteryStore.watchCharging(context)))
            val phone = BatteryStore.readPhone(context)
            val phoneText = if (phone.percent < 0) {
                "Phone --%"
            } else {
                "Phone " + percentText(phone.percent, phone.charging)
            }
            views.setTextViewText(R.id.phone_percent, phoneText)
            val open = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setOnClickPendingIntent(R.id.widget_root, open)
            manager.updateAppWidget(ids, views)
        }

        private fun percentText(percent: Int, charging: Boolean): String {
            if (percent < 0) {
                return "--%"
            }
            return if (charging) "$percent%+" else "$percent%"
        }
    }
}
