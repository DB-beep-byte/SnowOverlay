package com.example.snowoverlay

import android.content.SharedPreferences
import android.graphics.Color
import java.util.Calendar

/** Ключи настроек. */
object Keys {
    const val PREFS = "effects"
    const val APPS_PREFS = "effects_apps" // пакет приложения -> эффект (-1 выкл)
    const val NO_RULE = 99
    const val APP_ONLY = "apponly"
    const val EFFECT = "effect"
    const val DENSITY = "density"
    const val SPEED = "speed"
    const val SIZE = "size"
    const val OPACITY = "opacity"
    const val WIND = "wind"
    const val GUSTS = "gusts"
    const val BLUR = "blur"
    const val GLOW = "glow"
    const val SWAY = "sway"
    const val VARIATION = "variation"
    const val DEPTH = "depth"
    const val LAYERS = "layers"
    const val FREQ = "freq"
    const val BOUNCE = "bounce"
    const val COLOR_MODE = "colormode"
    const val HUE = "hue"
    const val SAT = "sat"
    const val BRI = "bri"
    const val CUSTOM_IMG = "customimg"
    const val IMG_STAMP = "imgstamp"
    const val RANDOM_MODE = "randommode"
    const val RANDOM_SEC = "randomsec"
    const val CAPS = "caps"
    const val CAP_SIZE = "capsize"
    const val CAP_OFFSET = "capoff"
    const val SCHED_ON = "schedon"
    const val SCHED_START = "schedstart"
    const val SCHED_END = "schedend"
    const val BATTERY = "battery"
    const val AUTOSTART = "autostart"
    const val AUTOPAUSE = "autopause"
    const val TOUCH = "touch"
    const val TOUCH_POWER = "touchpower"
    const val TILT = "tilt"
    const val SOUND = "sound"
    const val SOUND_POWER = "soundpower"
    const val SOUND_SRC = "soundsrc"
    const val SOUND_MODE = "soundmode"
    const val FREEZE_MS = "freezems"
    const val TWINKLE = "twinkle"
    const val TWINKLE_SPEED = "twinklespeed"
    const val TWINKLE_ALL = "twinkleall"
    const val SOUND_NONCE = "soundnonce" // меняется, чтобы сервис заново попробовал слушать звук
    const val TILT_POWER = "tiltpower"
}

/** Значения по умолчанию — одни и те же для экрана настроек и для рисования. */
object Defaults {
    const val EFFECT = 0
    const val DENSITY = 120
    const val SPEED = 100
    const val SIZE = 100
    const val OPACITY = 100
    const val WIND = 0
    const val BLUR = 0
    const val GLOW = 0
    const val SWAY = 100
    const val VARIATION = 60
    const val DEPTH = 40
    const val LAYERS = 3
    const val FREQ = 100
    const val HUE = 200
    const val SAT = 20
    const val BRI = 100
    const val RANDOM_SEC = 30
    const val CAP_SIZE = 100
    const val CAP_OFFSET = 0
    const val SCHED_START = 20 * 60
    const val SCHED_END = 8 * 60
    const val TOUCH_POWER = 100
    const val TILT_POWER = 100
    const val SOUND_POWER = 100
    const val SOUND_MODE = 1
    const val FREEZE_MS = 180
    const val TWINKLE = 60
    const val TWINKLE_SPEED = 100
}

/** Снимок всех настроек. Создаётся заново при каждом изменении. */
class EffectConfig(p: SharedPreferences) {
    val effect = p.getInt(Keys.EFFECT, Defaults.EFFECT).coerceIn(0, Effects.list.size - 1)
    val density = p.getInt(Keys.DENSITY, Defaults.DENSITY).coerceIn(1, 1000)
    val speed = p.getInt(Keys.SPEED, Defaults.SPEED)
    val size = p.getInt(Keys.SIZE, Defaults.SIZE)
    val opacity = p.getInt(Keys.OPACITY, Defaults.OPACITY)
    val wind = p.getInt(Keys.WIND, Defaults.WIND)
    val gusts = p.getBoolean(Keys.GUSTS, false)
    val blur = p.getInt(Keys.BLUR, Defaults.BLUR).coerceIn(0, 10)
    val glow = p.getInt(Keys.GLOW, Defaults.GLOW).coerceIn(0, 100)
    val sway = p.getInt(Keys.SWAY, Defaults.SWAY)
    val variation = p.getInt(Keys.VARIATION, Defaults.VARIATION)
    val depth = p.getInt(Keys.DEPTH, Defaults.DEPTH)
    val layers = p.getInt(Keys.LAYERS, Defaults.LAYERS).coerceIn(1, 8)
    val freq = p.getInt(Keys.FREQ, Defaults.FREQ).coerceIn(5, 100)
    val bounce = p.getBoolean(Keys.BOUNCE, false)

    /** 0 — родные цвета эффекта, 1 — свой цвет, 2 — радужные частицы. */
    val colorMode = p.getInt(Keys.COLOR_MODE, 0)
    private val hue = p.getInt(Keys.HUE, Defaults.HUE).coerceIn(0, 359)
    private val sat = p.getInt(Keys.SAT, Defaults.SAT).coerceIn(0, 100)
    private val bri = p.getInt(Keys.BRI, Defaults.BRI).coerceIn(0, 100)
    val customRgb: Int = Color.HSVToColor(floatArrayOf(hue.toFloat(), sat / 100f, bri / 100f)) and 0xFFFFFF

    val customImage = p.getBoolean(Keys.CUSTOM_IMG, false)
    val imgStamp = p.getLong(Keys.IMG_STAMP, 0L)

    val randomMode = p.getBoolean(Keys.RANDOM_MODE, false)
    val randomSec = p.getInt(Keys.RANDOM_SEC, Defaults.RANDOM_SEC).coerceAtLeast(5)

    val caps = p.getBoolean(Keys.CAPS, true)
    val capSize = p.getInt(Keys.CAP_SIZE, Defaults.CAP_SIZE)
    val capOffset = p.getInt(Keys.CAP_OFFSET, Defaults.CAP_OFFSET)

    val schedOn = p.getBoolean(Keys.SCHED_ON, false)
    val schedStart = p.getInt(Keys.SCHED_START, Defaults.SCHED_START)
    val schedEnd = p.getInt(Keys.SCHED_END, Defaults.SCHED_END)

    val battery = p.getBoolean(Keys.BATTERY, false)
    val autopause = p.getBoolean(Keys.AUTOPAUSE, true)

    val touch = p.getBoolean(Keys.TOUCH, true)
    val touchPower = p.getInt(Keys.TOUCH_POWER, Defaults.TOUCH_POWER)
    val appOnly = p.getBoolean(Keys.APP_ONLY, false)
    val sound = p.getBoolean(Keys.SOUND, false)
    val soundPower = p.getInt(Keys.SOUND_POWER, Defaults.SOUND_POWER)
    val soundSrc = p.getInt(Keys.SOUND_SRC, 0)
    val soundMode = p.getInt(Keys.SOUND_MODE, Defaults.SOUND_MODE).coerceIn(0, 5)
    val freezeMs = p.getInt(Keys.FREEZE_MS, Defaults.FREEZE_MS).coerceIn(30, 1000)
    val twinkle = p.getInt(Keys.TWINKLE, Defaults.TWINKLE).coerceIn(0, 100)
    val twinkleSpeed = p.getInt(Keys.TWINKLE_SPEED, Defaults.TWINKLE_SPEED).coerceIn(10, 400)
    val twinkleAll = p.getBoolean(Keys.TWINKLE_ALL, false)
    val tilt = p.getBoolean(Keys.TILT, true)
    val tiltPower = p.getInt(Keys.TILT_POWER, Defaults.TILT_POWER)

    /** Попадает ли текущее время в окно расписания (если расписание выключено — всегда да). */
    fun inSchedule(): Boolean {
        if (!schedOn || schedStart == schedEnd) return true
        val cal = Calendar.getInstance()
        val now = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return if (schedStart < schedEnd) {
            now >= schedStart && now < schedEnd
        } else {
            now >= schedStart || now < schedEnd
        }
    }
}
