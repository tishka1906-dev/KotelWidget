package com.kotel.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import java.util.Locale

class KotelWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAllWidgets(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, KotelWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                val views = RemoteViews(context.packageName, R.layout.widget_kotel)
                views.setTextViewText(R.id.tv_last_update, "запрос...")
                for (id in ids) {
                    manager.partiallyUpdateAppWidget(id, views)
                }
            }
            val serviceIntent = Intent(context, MqttService::class.java).apply {
                action = ACTION_REFRESH
            }
            ContextCompat.startForegroundService(context, serviceIntent)
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.kotel.widget.ACTION_REFRESH"

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, KotelWidgetProvider::class.java))
            if (ids.isEmpty()) return

            val prefs = context.getSharedPreferences("kotel_data", Context.MODE_PRIVATE)
            val tempMain = prefs.getFloat("temp_main", Float.NaN)
            val tempSupply = prefs.getFloat("temp_supply", Float.NaN)
            val tempReturn = prefs.getFloat("temp_return", Float.NaN)
            val trend5m = prefs.getFloat("trend_5m", 0f)
            val fanSpeed = prefs.getInt("fan_speed", 0)
            val mode = prefs.getString("mode", "ОЖИДАНИЕ") ?: "ОЖИДАНИЕ"
            val lastUpdate = prefs.getLong("last_update", 0L)

            val views = RemoteViews(context.packageName, R.layout.widget_kotel)

            views.setTextViewText(R.id.tv_mode, mode.uppercase(Locale.getDefault()))
            views.setTextViewText(R.id.tv_temp_main, if (tempMain.isNaN()) "--.-°" else String.format(Locale.US, "%.1f°", tempMain))
            views.setTextViewText(R.id.tv_supply, if (tempSupply.isNaN()) "--.-°" else String.format(Locale.US, "%.1f°", tempSupply))
            views.setTextViewText(R.id.tv_return, if (tempReturn.isNaN()) "--.-°" else String.format(Locale.US, "%.1f°", tempReturn))

            if (!tempSupply.isNaN() && !tempReturn.isNaN()) {
                val delta = tempSupply - tempReturn
                views.setTextViewText(R.id.tv_delta, String.format(Locale.US, "%+.1f°", delta))
            } else {
                views.setTextViewText(R.id.tv_delta, "--.-°")
            }

            views.setTextViewText(R.id.tv_trend, String.format(Locale.US, "5 мин: %+.1f°", trend5m))
            views.setTextViewText(R.id.tv_fan_pct, "$fanSpeed%")
            views.setProgressBar(R.id.pb_fan, 100, fanSpeed.coerceIn(0, 100), false)

            if (lastUpdate == 0L) {
                views.setImageViewResource(R.id.iv_status_dot, R.drawable.dot_red)
                views.setTextViewText(R.id.tv_last_update, "нет связи")
            } else {
                val diffSec = (System.currentTimeMillis() - lastUpdate) / 1000L
                val dotRes = when {
                    diffSec < 60 -> R.drawable.dot_green
                    diffSec <= 180 -> R.drawable.dot_yellow
                    else -> R.drawable.dot_red
                }
                val timeText = when {
                    diffSec < 60 -> "${diffSec}с назад"
                    diffSec < 3600 -> "${diffSec / 60}м ${diffSec % 60}с"
                    else -> "> 1 ч"
                }
                views.setImageViewResource(R.id.iv_status_dot, dotRes)
                views.setTextViewText(R.id.tv_last_update, timeText)
            }

            // Клик по виджету посылает запрос на сервер для обновления данных
            val refreshIntent = Intent(context, KotelWidgetProvider::class.java).apply {
                action = ACTION_REFRESH
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context, 0, refreshIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

            for (id in ids) {
                manager.updateAppWidget(id, views)
            }
        }
    }
}
