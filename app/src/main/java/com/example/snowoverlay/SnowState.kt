package com.example.snowoverlay

import android.graphics.RectF

/** Общее состояние: где на экране лежат иконки лаунчера (их находит служба спец. возможностей). */
object SnowState {
    @Volatile
    var caps: List<RectF> = emptyList()
        private set

    @Volatile
    var version = 0
        private set

    @Volatile
    var connected = false

    fun setCaps(list: List<RectF>) {
        if (list == caps) return
        caps = list
        version++
    }
}
