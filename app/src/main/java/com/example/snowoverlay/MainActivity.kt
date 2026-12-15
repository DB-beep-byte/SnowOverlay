package com.example.snowoverlay

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var button: Button
    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences(SnowService.PREFS, MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val d = resources.displayMetrics.density
        val pad = (24 * d).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
            setBackgroundColor(Color.parseColor("#0F1B2D"))
        }

        root.addView(TextView(this).apply {
            text = "❄ Снегопад"
            textSize = 30f
            setTextColor(Color.WHITE)
        })

        status = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.parseColor("#9FB4D0"))
            setPadding(0, pad / 2, 0, pad)
        }
        root.addView(status)

        button = Button(this).apply {
            textSize = 18f
            setOnClickListener { toggle() }
        }
        root.addView(
            button,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (64 * d).toInt()
            ).apply { bottomMargin = pad }
        )

        addSlider(root, "Количество снежинок", SnowService.KEY_DENSITY, 20, 400, SnowService.DEFAULT_DENSITY)
        addSlider(root, "Скорость падения, %", SnowService.KEY_SPEED, 20, 300, SnowService.DEFAULT_SPEED)

        root.addView(TextView(this).apply {
            text = "Касания проходят сквозь снег — телефоном можно пользоваться как обычно. " +
                "Выключить можно здесь или кнопкой в шторке уведомлений."
            textSize = 13f
            gravity = Gravity.START
            setTextColor(Color.parseColor("#6C819E"))
            setPadding(0, pad, 0, 0)
        })

        setContentView(root)
    }

    private fun addSlider(root: LinearLayout, title: String, key: String, min: Int, max: Int, def: Int) {
        val label = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 15f
        }
        val bar = SeekBar(this).apply {
            this.max = max - min
            progress = prefs.getInt(key, def) - min
        }
        fun render() {
            label.text = "$title: ${bar.progress + min}"
        }
        render()
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                render()
                if (!fromUser) return
                prefs.edit().putInt(key, p + min).apply()
                if (SnowService.running) {
                    startService(Intent(this@MainActivity, SnowService::class.java).setAction(SnowService.ACTION_UPDATE))
                }
            }

            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
        })
        root.addView(label)
        root.addView(bar)
        label.setPadding(0, 0, 0, 8)
    }

    private fun toggle() {
        if (SnowService.running) {
            stopService(Intent(this, SnowService::class.java))
            handler.postDelayed({ refresh() }, 300)
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Разреши «Поверх других приложений» и вернись назад", Toast.LENGTH_LONG).show()
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        startForegroundService(Intent(this, SnowService::class.java))
        handler.postDelayed({ refresh() }, 400)
    }

    private fun refresh() {
        val on = SnowService.running
        status.text = when {
            on -> "Снег идёт ❄"
            !Settings.canDrawOverlays(this) -> "Нужно разрешение «Поверх других приложений»"
            else -> "Снег выключен"
        }
        button.text = if (on) "Выключить снег" else "Включить снег"
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }
}
