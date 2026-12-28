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
        try {
            SyncService.start(context)
        } catch (_: Exception) {
        }
        update(context)
    }

    companion object {
        fun update(context: Context) {
            try {
                updateViews(context)
            } catch (_: Exception) {
            }
        }

        private fun updateViews(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, WatchBatteryWidget::class.java))
            if (ids.isEmpty()) {
                return
            }
            val views = RemoteViews(context.packageName, R.layout.widget_watch_battery)
            val watch = BatteryStore.watchPercent(context)
            val phone = BatteryStore.readPhone(context)
            if (watch >= 0) {
                views.setTextViewText(R.id.watch_percent, percentText(watch, BatteryStore.watchCharging(context)))
                views.setTextViewText(R.id.primary_label, watchLabel(context))
                views.setTextViewText(R.id.phone_percent, "Phone " + percentText(phone.percent, phone.charging))
            } else {
                views.setTextViewText(R.id.watch_percent, percentText(phone.percent, phone.charging))
                views.setTextViewText(R.id.primary_label, "PHONE")
                views.setTextViewText(R.id.phone_percent, "Watch --%")
            }
            val open = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setOnClickPendingIntent(R.id.widget_root, open)
            manager.updateAppWidget(ids, views)
        }

        private fun watchLabel(context: Context): String {
            val name = BatteryStore.watchName(context).trim()
            return name.ifEmpty { "Watch" }
        }

        private fun percentText(percent: Int, charging: Boolean): String {
            if (percent < 0) {
                return "--%"
            }
            return if (charging) "$percent%+" else "$percent%"
        }
    }
}
