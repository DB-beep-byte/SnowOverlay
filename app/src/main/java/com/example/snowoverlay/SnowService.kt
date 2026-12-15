package com.example.snowoverlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.WindowManager

/** Foreground-сервис: держит прозрачный оверлей со снегом поверх всех приложений. */
class SnowService : Service() {

    companion object {
        const val ACTION_UPDATE = "com.example.snowoverlay.UPDATE"
        const val ACTION_STOP = "com.example.snowoverlay.STOP"
        const val PREFS = "snow"
        const val KEY_DENSITY = "density" // количество снежинок
        const val KEY_SPEED = "speed"     // скорость, %
        const val KEY_CAPS = "caps"           // шапки на ярлыках вкл/выкл
        const val KEY_CAP_SIZE = "capsize"    // размер шапок, %
        const val KEY_CAP_OFFSET = "capoff"   // сдвиг шапок по вертикали, dp
        const val DEFAULT_DENSITY = 120
        const val DEFAULT_SPEED = 100
        private const val CHANNEL = "snow"
        private const val NOTIF_ID = 1

        @Volatile
        var running = false
    }

    private var wm: WindowManager? = null
    private var snow: SnowView? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startInForeground()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (snow == null) addOverlay()
        applyPrefs()
        running = true
        return START_STICKY
    }

    private fun addOverlay() {
        val manager = getSystemService(WINDOW_SERVICE) as WindowManager
        val view = SnowView(this)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or      // касания проходят сквозь снег
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        try {
            manager.addView(view, lp)
            wm = manager
            snow = view
        } catch (e: Exception) {
            stopSelf()
        }
    }

    private fun applyPrefs() {
        val p = getSharedPreferences(PREFS, MODE_PRIVATE)
        val d = resources.displayMetrics.density
        snow?.configure(
            p.getInt(KEY_DENSITY, DEFAULT_DENSITY),
            p.getInt(KEY_SPEED, DEFAULT_SPEED) / 100f,
            p.getBoolean(KEY_CAPS, true),
            p.getInt(KEY_CAP_SIZE, 100) / 100f,
            p.getInt(KEY_CAP_OFFSET, 0) * d
        )
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW)
        )
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), flags)
        val stop = PendingIntent.getService(
            this, 0, Intent(this, SnowService::class.java).setAction(ACTION_STOP), flags
        )
        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_notif),
            getString(R.string.notif_stop),
            stop
        ).build()

        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text))
            .setContentIntent(open)
            .addAction(stopAction)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    override fun onDestroy() {
        snow?.let { v ->
            try {
                wm?.removeView(v)
            } catch (_: Exception) {
            }
        }
        snow = null
        running = false
        super.onDestroy()
    }
}
