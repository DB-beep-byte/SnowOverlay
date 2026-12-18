package com.example.snowoverlay

import android.graphics.RectF

/** Общее состояние процесса: иконки лаунчера, паузы и «опасные» окна. */
object OverlayState {
    @Volatile
    var caps: List<RectF> = emptyList()
        private set

    @Volatile
    var version = 0
        private set

    /** Служба спец. возможностей подключена. */
    @Volatile
    var connected = false

    /** На экране окно Google/системное (вход в аккаунт, разрешения) — эффекты на время убираются. */
    @Volatile
    var sensitiveActive = false

    /** Текущая громкость звука 0..1 (пишет SoundMonitor). */
    @Volatile
    var soundLevel = 0f

    /** Громкость только низких частот (бас) 0..1 — по ней ловится бит. */
    @Volatile
    var soundBass = 0f

    /** Что слушаем: null — сейчас не слушаем, "" — не получилось, иначе описание источника. */
    @Volatile
    var soundStatus: String? = null

    /** Приложение на экране сейчас (по данным службы спец. возможностей), null — неизвестно. */
    @Volatile
    var currentPkg: String? = null

    /** Лаунчер сейчас листают — шапки на иконках скрыты, чтобы не «ехали» за пальцем с опозданием. */
    @Volatile
    var capsHidden = false

    /** Пауза из уведомления. */
    @Volatile
    var manualPause = false

    /** Временное скрытие (для скриншота), SystemClock.elapsedRealtime(). */
    @Volatile
    var hideUntil = 0L

    fun setCaps(list: List<RectF>) {
        if (list == caps) return
        caps = list
        version++
    }
}
