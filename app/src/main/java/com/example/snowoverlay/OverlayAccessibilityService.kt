package com.example.snowoverlay

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Служба спец. возможностей. Делает три вещи:
 *  1. Даёт «доверенный» слой для оверлея — через него Android не блокирует нажатия в окнах Google.
 *  2. Замечает окна Google/системных разрешений и просит убрать эффекты, пока они на экране.
 *  3. Находит иконки приложений на рабочем столе, чтобы нарисовать на них шапки снега.
 * Ничего не нажимает и не сохраняет.
 */
class OverlayAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: OverlayAccessibilityService? = null

        // окна, где Android защищает кнопки от перекрытия (вход в аккаунт, разрешения, установка)
        private val SENSITIVE = setOf(
            "com.google.android.gms",
            "com.google.android.gsf",
            "com.google.android.permissioncontroller",
            "com.android.permissioncontroller",
            "com.google.android.packageinstaller",
            "com.android.packageinstaller"
        )

        // шторка, клавиатура и т.п. не должны сбивать определение «текущего» приложения
        private val IGNORE = setOf("com.android.systemui")
    }

    private val handler = Handler(Looper.getMainLooper())
    private var homePackages: Set<String> = emptySet()
    private var pending = false
    private val scan = Runnable {
        pending = false
        doScan()
    }

    // листание закончилось: пересчитываем положение иконок и возвращаем шапки на место
    private val settle = Runnable {
        doScan()
        OverlayState.capsHidden = false
        if (!pending) {
            pending = true
            handler.postDelayed(scan, 300) // повторная проверка, когда лаунчер доанимировался
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        homePackages = findHomePackages()
        OverlayState.connected = true

        val svc = OverlayService.instance
        if (svc != null) {
            svc.rehost() // перенести окно в доверенный слой
        } else if (getSharedPreferences(Keys.PREFS, MODE_PRIVATE).getBoolean(Keys.AUTOSTART, false)) {
            try {
                startForegroundService(Intent(this, OverlayService::class.java))
            } catch (_: Exception) {
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!OverlayService.running) return
        // эффект касания: тап по кнопке/иконке — брызги из центра нажатого элемента
        val type = event?.eventType
        if (type == AccessibilityEvent.TYPE_VIEW_CLICKED || type == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED) {
            val on = getSharedPreferences(Keys.PREFS, MODE_PRIVATE).getBoolean(Keys.TOUCH, true)
            if (on) {
                val src = event?.source
                if (src != null) {
                    val r = Rect()
                    src.getBoundsInScreen(r)
                    if (!r.isEmpty) OverlayService.instance?.touch(r.exactCenterX(), r.exactCenterY())
                }
            }
            return
        }
        if (type == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            // пока листают, шапки прячем: положение иконок меняется быстрее, чем мы его читаем
            if (OverlayState.caps.isNotEmpty() || OverlayState.capsHidden) {
                OverlayState.capsHidden = true
                handler.removeCallbacks(settle)
                handler.postDelayed(settle, 160)
            }
            return
        }
        if (pending) return
        val capsOn = getSharedPreferences(Keys.PREFS, MODE_PRIVATE).getBoolean(Keys.CAPS, true)
        // без шапок интересует только смена окна
        if (!capsOn && event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        pending = true
        handler.postDelayed(scan, 120) // не чаще ~8 раз в секунду
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        handler.removeCallbacks(scan)
        handler.removeCallbacks(settle)
        OverlayState.capsHidden = false
        instance = null
        OverlayState.connected = false
        OverlayState.sensitiveActive = false
        OverlayState.currentPkg = null
        OverlayState.setCaps(emptyList())
        OverlayService.instance?.rehost() // вернуть окно в обычный слой (или остановиться)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    private fun findHomePackages(): Set<String> {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION")
        return packageManager.queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.packageName }
            .toSet()
    }

    private fun doScan() {
        if (!OverlayService.running) {
            OverlayState.sensitiveActive = false
            OverlayState.setCaps(emptyList())
            return
        }
        val root = rootInActiveWindow
        val pkg = root?.packageName?.toString()

        // окно Google / системных разрешений?
        if (pkg != null && pkg !in IGNORE) {
            val sensitive = pkg in SENSITIVE
            var changed = false
            if (sensitive != OverlayState.sensitiveActive) {
                OverlayState.sensitiveActive = sensitive
                changed = true
            }
            if (pkg != OverlayState.currentPkg) {
                OverlayState.currentPkg = pkg // эффект «для приложения» зависит от того, что на экране
                changed = true
            }
            if (changed) OverlayService.instance?.evaluate()
        }

        // шапки на иконках лаунчера
        val capsOn = getSharedPreferences(Keys.PREFS, MODE_PRIVATE).getBoolean(Keys.CAPS, true)
        if (homePackages.isEmpty()) homePackages = findHomePackages()
        if (!capsOn || root == null || pkg == null || pkg !in homePackages) {
            OverlayState.setCaps(emptyList())
            return
        }
        val out = ArrayList<RectF>()
        collect(root, out, resources.displayMetrics.density, 0)
        OverlayState.setCaps(out)
    }

    private fun collect(node: AccessibilityNodeInfo, out: MutableList<RectF>, d: Float, depth: Int) {
        if (depth > 14) return
        if (node.isVisibleToUser && node.isClickable) {
            val label = node.contentDescription ?: node.text
            if (!label.isNullOrEmpty()) {
                val r = Rect()
                node.getBoundsInScreen(r)
                val w = r.width() / d
                val h = r.height() / d
                // иконка приложения: небольшой «квадратный» элемент (не поиск, не виджет)
                if (w in 40f..130f && h in 40f..150f) {
                    out.add(RectF(r))
                    return
                }
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collect(child, out, d, depth + 1)
        }
    }
}
