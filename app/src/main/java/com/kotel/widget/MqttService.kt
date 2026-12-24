package com.kotel.widget

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import org.eclipse.paho.client.mqttv3.*
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import java.util.LinkedList

class MqttService : Service() {

    private var mqttClient: MqttClient? = null
    private val handler = Handler(Looper.getMainLooper())
    private val tempHistory = LinkedList<Pair<Long, Float>>()
    private var alarmTriggered = false

    private val tickRunnable = object : Runnable {
        override fun run() {
            KotelWidgetProvider.updateAllWidgets(this@MqttService)
            handler.postDelayed(this, 15_000L) // Обновляем таймер на виджете каждые 15 сек
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        handler.post(tickRunnable)
        connectMqtt()
    }

        override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == KotelWidgetProvider.ACTION_REFRESH) {
            connectMqtt()
        } else if (mqttClient == null || !mqttClient!!.isConnected) {
            connectMqtt()
        }
        return START_STICKY
    }


    private fun startForegroundNotification() {
        val channelId = "kotel_monitor_channel"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(channelId, "Мониторинг котла", NotificationManager.IMPORTANCE_LOW)
        nm.createNotificationChannel(channel)

        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Котёл Монитор")
            .setContentText("Связь с сервером котла активна")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .build()

        startForeground(1, notification)
    }

    private fun connectMqtt() {
        val prefs = getSharedPreferences("kotel_prefs", Context.MODE_PRIVATE)
        val host = prefs.getString("host", "") ?: ""
        val port = prefs.getString("port", "1883") ?: "1883"
        val user = prefs.getString("user", "") ?: ""
        val pass = prefs.getString("pass", "") ?: ""
        val prefix = prefs.getString("prefix", "kotel") ?: "kotel"

        if (host.isBlank()) return

        Thread {
            try {
                mqttClient?.disconnect()
                val brokerUrl = "tcp://$host:$port"
                val clientId = "AndroidKotel_${System.currentTimeMillis()}"
                mqttClient = MqttClient(brokerUrl, clientId, MemoryPersistence())

                val options = MqttConnectOptions().apply {
                    isAutomaticReconnect = true
                    isCleanSession = true
                    connectionTimeout = 10
                    keepAliveInterval = 30
                    if (user.isNotBlank()) {
                        userName = user
                        password = pass.toCharArray()
                    }
                }

                mqttClient?.setCallback(object : MqttCallbackExtended {
                    override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                        mqttClient?.subscribe("$prefix/#", 0)
                    }

                    override fun connectionLost(cause: Throwable?) {
                        KotelWidgetProvider.updateAllWidgets(this@MqttService)
                    }

                    override fun messageArrived(topic: String?, message: MqttMessage?) {
                        val payload = message?.toString()?.trim() ?: return
                        val dataPrefs = getSharedPreferences("kotel_data", Context.MODE_PRIVATE)
                        val editor = dataPrefs.edit()
                        val now = System.currentTimeMillis()
                        editor.putLong("last_update", now)

                        when {
                            topic?.endsWith("/temp_main") == true -> {
                                payload.toFloatOrNull()?.let { temp ->
                                    editor.putFloat("temp_main", temp)
                                    updateTrend(temp, now, editor)
                                    checkOverheat(temp)
                                }
                            }
                            topic?.endsWith("/temp_supply") == true -> {
                                payload.toFloatOrNull()?.let { editor.putFloat("temp_supply", it) }
                            }
                            topic?.endsWith("/temp_return") == true -> {
                                payload.toFloatOrNull()?.let { editor.putFloat("temp_return", it) }
                            }
                            topic?.endsWith("/fan_speed") == true -> {
                                payload.toFloatOrNull()?.let { editor.putInt("fan_speed", it.toInt()) }
                            }
                            topic?.endsWith("/mode") == true -> {
                                editor.putString("mode", payload)
                            }
                        }
                        editor.apply()
                        KotelWidgetProvider.updateAllWidgets(this@MqttService)
                    }

                    override fun deliveryComplete(token: IMqttDeliveryToken?) {}
                })

                mqttClient?.connect(options)
                mqttClient?.subscribe("$prefix/#", 0)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }.start()
    }

    private fun updateTrend(currentTemp: Float, now: Long, editor: android.content.SharedPreferences.Editor) {
        tempHistory.add(Pair(now, currentTemp))
        while (tempHistory.isNotEmpty() && now - tempHistory.first.first > 300_000L) {
            tempHistory.removeFirst()
        }
        val oldTemp = tempHistory.firstOrNull()?.second ?: currentTemp
        editor.putFloat("trend_5m", currentTemp - oldTemp)
    }

    private fun checkOverheat(temp: Float) {
        if (temp >= 90.0f && !alarmTriggered) {
            alarmTriggered = true
            val alarmIntent = Intent(this, AlarmActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra("temp", temp)
            }
            startActivity(alarmIntent)
        } else if (temp < 87.0f) {
            alarmTriggered = false
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(tickRunnable)
        try { mqttClient?.disconnect() } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
