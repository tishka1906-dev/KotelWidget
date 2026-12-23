package com.kotel.widget

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("kotel_prefs", Context.MODE_PRIVATE)

        val root = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0D1117"))
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 48)
        }

        val title = TextView(this).apply {
            text = "Настройки Котёл Монитор"
            textSize = 22f
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, 36)
        }
        layout.addView(title)

        fun createInput(hintText: String, key: String, defaultVal: String = ""): EditText {
            val label = TextView(this).apply {
                text = hintText
                textSize = 13f
                setTextColor(Color.parseColor("#8B949E"))
                setPadding(0, 16, 0, 6)
            }
            layout.addView(label)

            return EditText(this).apply {
                setText(prefs.getString(key, defaultVal))
                setTextColor(Color.WHITE)
                setHintTextColor(Color.parseColor("#484F58"))
                setBackgroundColor(Color.parseColor("#161B22"))
                setPadding(32, 28, 32, 28)
                layout.addView(this)
            }
        }

        val etHost = createInput("Сервер MQTT (например, m1.wqtt.ru)", "host", "")
        val etPort = createInput("Порт (обычно 1883 или ваш порт WQTT)", "port", "1883")
        val etUser = createInput("Логин MQTT", "user", "")
        val etPass = createInput("Пароль MQTT", "pass", "")
        val etPrefix = createInput("Префикс топиков", "prefix", "kotel")

        val btnSave = Button(this).apply {
            text = "СОХРАНИТЬ И ЗАПУСТИТЬ"
            setBackgroundColor(Color.parseColor("#FF6B00"))
            setTextColor(Color.WHITE)
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 48 }
            layoutParams = params

            setOnClickListener {
                prefs.edit()
                    .putString("host", etHost.text.toString().trim())
                    .putString("port", etPort.text.toString().trim())
                    .putString("user", etUser.text.toString().trim())
                    .putString("pass", etPass.text.toString().trim())
                    .putString("prefix", etPrefix.text.toString().trim().removeSuffix("/"))
                    .apply()

                requestNeededPermissions()

                val serviceIntent = Intent(this@MainActivity, MqttService::class.java)
                ContextCompat.startForegroundService(this@MainActivity, serviceIntent)
                KotelWidgetProvider.updateAllWidgets(this@MainActivity)

                Toast.makeText(this@MainActivity, "Сохранено! Можно добавлять виджет на экран", Toast.LENGTH_LONG).show()
            }
        }
        layout.addView(btnSave)

        val btnBattery = Button(this).apply {
            text = "ОТКЛЮЧИТЬ ЭНЕРГОСБЕРЕЖЕНИЕ (ВАЖНО)"
            setBackgroundColor(Color.parseColor("#21262D"))
            setTextColor(Color.parseColor("#58A6FF"))
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 24 }
            layoutParams = params

            setOnClickListener {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    startActivity(intent)
                } else {
                    Toast.makeText(this@MainActivity, "Уже разрешено!", Toast.LENGTH_SHORT).show()
                }
            }
        }
        layout.addView(btnBattery)

        val btnTestAlarm = Button(this).apply {
            text = "ПРОВЕРИТЬ БУДИЛЬНИК ПЕРЕГРЕВА"
            setBackgroundColor(Color.parseColor("#21262D"))
            setTextColor(Color.parseColor("#FF7B72"))
            gravity = Gravity.CENTER
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 24 }
            layoutParams = params

            setOnClickListener {
                val testIntent = Intent(this@MainActivity, AlarmActivity::class.java).apply {
                    putExtra("temp", 91.5f)
                }
                startActivity(testIntent)
            }
        }
        layout.addView(btnTestAlarm)

        root.addView(layout)
        setContentView(root)
        requestNeededPermissions()
    }

    private fun requestNeededPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }
    }
}
