package com.example.snowoverlay

/** Формы частиц. */
object Shape {
    const val DOT = 0
    const val CRYSTAL = 1
    const val SQUARE = 2
    const val STAR5 = 3
    const val STAR4 = 4
    const val HEART = 5
    const val PETAL = 6
    const val LEAF = 7
    const val STREAK = 8
}

/**
 * Описание одного эффекта: как выглядят и как движутся его частицы.
 * Размеры — радиус в dp, скорость/покачивание/вращение — множители к базовым значениям.
 */
class EffectSpec(
    val title: String,
    val emoji: String,
    val sizeMin: Float,
    val sizeMax: Float,
    val speed: Float,
    val sway: Float,
    val spin: Float,
    val twinkle: Boolean,
    val baseGlow: Int,
    val halo: Boolean,
    val snowLike: Boolean,
    val palette: IntArray,
    val shapes: IntArray
)

object Effects {
    val list: List<EffectSpec> = listOf(
        EffectSpec(
            "Реалистичный снег", "❄",
            1.5f, 5f, 1f, 1f, 1.2f, false, 0, true, true,
            intArrayOf(0xFFFFFF),
            intArrayOf(Shape.DOT, Shape.DOT, Shape.DOT, Shape.DOT, Shape.DOT, Shape.DOT, Shape.CRYSTAL)
        ),
        EffectSpec(
            "Магический снег", "✨",
            1.5f, 4.5f, 0.6f, 1.3f, 0.5f, true, 55, false, true,
            intArrayOf(0xBFE9FF, 0xFFFFFF, 0xD9C8FF),
            intArrayOf(Shape.DOT)
        ),
        EffectSpec(
            "Пиксельный снег", "▦",
            1.5f, 4f, 0.9f, 0.6f, 0f, false, 0, false, true,
            intArrayOf(0xFFFFFF, 0xDDEBFF),
            intArrayOf(Shape.SQUARE)
        ),
        EffectSpec(
            "Милый снег", "💗",
            3f, 7f, 0.7f, 1f, 1.5f, false, 10, false, true,
            intArrayOf(0xFFD1E8, 0xD6E8FF, 0xFFF2B8, 0xE3D4FF, 0xFFFFFF),
            intArrayOf(Shape.DOT, Shape.STAR5, Shape.HEART, Shape.CRYSTAL, Shape.STAR5)
        ),
        EffectSpec(
            "Лепестки сакуры", "🌸",
            4f, 8f, 0.8f, 1.4f, 2.2f, false, 0, false, false,
            intArrayOf(0xFFB7CE, 0xFFC9DA, 0xFFA6C1),
            intArrayOf(Shape.PETAL)
        ),
        EffectSpec(
            "Магическая пыль", "💫",
            1f, 3f, 0.35f, 1.6f, 1f, true, 45, false, false,
            intArrayOf(0xFFE9A8, 0xFFD27A, 0xFFF6D6),
            intArrayOf(Shape.DOT, Shape.STAR4, Shape.DOT)
        ),
        EffectSpec(
            "Дождь", "🌧",
            0.5f, 1f, 11f, 0f, 0f, false, 0, false, false,
            intArrayOf(0x9EC8FF, 0xC9E2FF),
            intArrayOf(Shape.STREAK)
        ),
        EffectSpec(
            "Звёзды", "⭐",
            1.5f, 5f, 0.08f, 0.15f, 0.3f, true, 25, false, false,
            intArrayOf(0xFFF4C2, 0xFFFFFF, 0xCFE3FF),
            intArrayOf(Shape.STAR4, Shape.STAR5, Shape.DOT)
        ),
        EffectSpec(
            "Сердечки", "❤",
            4f, 9f, 0.7f, 1.2f, 0.6f, false, 0, false, false,
            intArrayOf(0xFF6B93, 0xFF9EB8, 0xFF4D79),
            intArrayOf(Shape.HEART)
        ),
        EffectSpec(
            "Осенние листья", "🍂",
            6f, 11f, 0.9f, 1.6f, 2.5f, false, 0, false, false,
            intArrayOf(0xD9822B, 0xB5472A, 0xE6B422, 0x8C5A2B, 0xC0392B),
            intArrayOf(Shape.LEAF)
        )
    )
}
