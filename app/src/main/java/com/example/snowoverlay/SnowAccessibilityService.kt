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
 * Читает дерево окна лаунчера и находит иконки приложений.
 * Ничего не нажимает и не сохраняет — только запоминает прямоугольники иконок для шапок снега.
 */
class SnowAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var homePackages: Set<String> = emptySet()
    private var pending = false
    private val scan = Runnable {
        pending = false
        doScan()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        homePackages = findHomePackages()
        SnowState.connected = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (pending) return
        pending = true
        handler.postDelayed(scan, 120) // не чаще ~8 раз в секунду
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        handler.removeCallbacks(scan)
        SnowState.connected = false
        SnowState.setCaps(emptyList())
        return super.onUnbind(intent)
    }

    private fun findHomePackages(): Set<String> {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION")
        return packageManager.queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.packageName }
            .toSet()
    }

    private fun doScan() {
        val enabled = getSharedPreferences(SnowService.PREFS, MODE_PRIVATE)
            .getBoolean(SnowService.KEY_CAPS, true)
        if (!enabled || !SnowService.running) {
            SnowState.setCaps(emptyList())
            return
        }
        if (homePackages.isEmpty()) homePackages = findHomePackages()

        val root = rootInActiveWindow
        val pkg = root?.packageName?.toString()
        if (root == null || pkg == null || pkg !in homePackages) {
            SnowState.setCaps(emptyList())
            return
        }
        val out = ArrayList<RectF>()
        collect(root, out, resources.displayMetrics.density, 0)
        SnowState.setCaps(out)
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
