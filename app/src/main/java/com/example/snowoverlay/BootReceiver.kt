package com.example.snowoverlay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings

/** Запускает эффекты после перезагрузки телефона, если включён автозапуск. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = context.getSharedPreferences(Keys.PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(Keys.AUTOSTART, false)) return
        // без разрешения «поверх других приложений» сервис стартует позже — из службы спец. возможностей
        if (!Settings.canDrawOverlays(context)) return
        try {
            context.startForegroundService(Intent(context, OverlayService::class.java))
        } catch (_: Exception) {
        }
    }
}
