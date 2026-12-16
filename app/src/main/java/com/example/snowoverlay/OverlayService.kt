package com.example.snowoverlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import java.io.File

/**
 * Foreground-сервис: держит прозрачный оверлей с эффектами поверх всех приложений.
 *
 * Где рисуется оверлей:
 *  1. Если включена служба спец. возможностей — в «доверенном» слое (TYPE_ACCESSIBILITY_OVERLAY).
 *     Android не считает такое окно перекрытием, поэтому кнопки в окнах Google и системных
 *     диалогах остаются нажимаемыми.
 *  2. Иначе — обычное окно «поверх других приложений». Android 12+ блокирует нажатия в защищённых
 *     окнах (вход в аккаунт Google, разрешения), поэтому там оверлей на время убирается.
 */
class OverlayService : Service() {

    companion object {
        const val ACTION_STOP = "com.example.snowoverlay.STOP"
        const val ACTION_PAUSE = "com.example.snowoverlay.PAUSE"
        const val PARTICLE_FILE = "particle.png"
        private const val CHANNEL = "effects"
        private const val NOTIF_ID = 1

        @Volatile
        var running = false

        @Volatile
        var instance: OverlayService? = null
    }

    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences(Keys.PREFS, MODE_PRIVATE) }
    private val appsPrefs by lazy { getSharedPreferences(Keys.APPS_PREFS, MODE_PRIVATE) }
    private var wm: WindowManager? = null
    private var view: OverlayView? = null
    private var cfg: EffectConfig? = null
    private var bmps: List<Bitmap> = emptyList()
    private var bmpStamp = -1L

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        handler.post { reloadConfig() }
    }

    private val tick = object : Runnable {
        override fun run() {
            evaluate()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> OverlayState.manualPause = !OverlayState.manualPause
        }
        startInForeground()
        if (!canHost()) {
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        reloadConfig()
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, 1000)
        return START_STICKY
    }

    private fun canHost(): Boolean =
        OverlayAccessibilityService.instance != null || Settings.canDrawOverlays(this)

    /** Перечитывает настройки и подгружает свою картинку-частицу, если она включена. */
    private fun reloadConfig() {
        val c = EffectConfig(prefs)
        cfg = c
        if (c.customImage) {
            if (bmps.isEmpty() || bmpStamp != c.imgStamp) {
                bmps = Particles.load(this)
                bmpStamp = c.imgStamp
            }
        } else {
            bmps = emptyList()
        }
        view?.configure(c, bmps)
        evaluate()
    }

    /** Решает, нужно ли сейчас показывать оверлей, и добавляет/убирает окно. */
    fun evaluate() {
        val c = cfg ?: return
        if (!running) return
        // правило для приложения на экране (нужны спец. возможности — иначе приложение неизвестно)
        val pkg = OverlayState.currentPkg
        var rule = Keys.NO_RULE
        if (pkg != null && pkg != packageName) rule = appsPrefs.getInt(pkg, Keys.NO_RULE)
        val appHidden = pkg != null && pkg != packageName &&
            (rule == -1 || (rule == Keys.NO_RULE && c.appOnly))
        val hidden = OverlayState.manualPause ||
            SystemClock.elapsedRealtime() < OverlayState.hideUntil ||
            (c.autopause && OverlayState.sensitiveActive) ||
            appHidden ||
            !c.inSchedule()
        if (hidden) {
            if (view != null) detach()
        } else if (view == null) {
            if (!attach() && !canHost()) stopSelf()
        }
        view?.setOverride(if (rule in 0 until Effects.list.size) rule else -1)
    }

    /** Нажатие в точке (x, y): частицы рядом отталкиваются. */
    fun touch(x: Float, y: Float) {
        view?.push(x, y)
    }

    /** Служба спец. возможностей подключилась или отключилась — окно нужно пересоздать в нужном слое. */
    fun rehost() {
        if (!running) return
        detach()
        if (!canHost()) {
            stopSelf()
            return
        }
        evaluate()
    }

    private fun attach(): Boolean {
        val c = cfg ?: return false
        val a11y = OverlayAccessibilityService.instance
        if (a11y != null && tryAdd(a11y, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)) {
            view?.configure(c, bmps)
            return true
        }
        if (Settings.canDrawOverlays(this) &&
            tryAdd(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        ) {
            view?.configure(c, bmps)
            return true
        }
        return false
    }

    private fun tryAdd(ctx: Context, type: Int): Boolean {
        return try {
            val manager = ctx.getSystemService(WINDOW_SERVICE) as WindowManager
            val v = OverlayView(ctx)
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or      // касания проходят сквозь эффекты
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT
            )
            if (Build.VERSION.SDK_INT >= 28) {
                lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            manager.addView(v, lp)
            wm = manager
            view = v
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun detach() {
        view?.let { v ->
            try {
                wm?.removeView(v)
            } catch (_: Exception) {
            }
        }
        view = null
        wm = null
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW)
        )
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), flags)
        val stop = PendingIntent.getService(
            this, 0, Intent(this, OverlayService::class.java).setAction(ACTION_STOP), flags
        )
        val pause = PendingIntent.getService(
            this, 2, Intent(this, OverlayService::class.java).setAction(ACTION_PAUSE), flags
        )
        val paused = OverlayState.manualPause
        val pauseAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_notif),
            getString(if (paused) R.string.notif_resume else R.string.notif_pause),
            pause
        ).build()
        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_notif),
            getString(R.string.notif_stop),
            stop
        ).build()

        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(if (paused) R.string.notif_text_paused else R.string.notif_text))
            .setContentIntent(open)
            .addAction(pauseAction)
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
        handler.removeCallbacksAndMessages(null)
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
        detach()
        running = false
        instance = null
        OverlayState.manualPause = false
        OverlayState.hideUntil = 0L
        super.onDestroy()
    }
}
