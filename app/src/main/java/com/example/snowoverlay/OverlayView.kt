package com.example.snowoverlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Прозрачный View: рисует частицы выбранного эффекта и снежные шапки на иконках лаунчера.
 *
 * Скорость: каждая форма (звезда, сердце, лист…) один раз рисуется в маленькую картинку-спрайт
 * вместе с размытием и свечением, а в кадре частица — это один drawBitmap с матрицей. Так 400 частиц
 * со свечением и размытием не тормозят.
 *
 * У частицы хранятся только случайные «зерна» (u*) — размеры, скорости и цвета считаются
 * из текущих настроек в каждом кадре, поэтому ползунки действуют мгновенно и без рывков.
 */
class OverlayView(context: Context) : View(context) {

    private class P {
        var x = 0f
        var y = 0f
        var vx = 0f
        var vy = 0f
        var ix = 0f // импульс от нажатия (затухает)
        var iy = 0f
        var uSize = 0f
        var uSpeed = 0f
        var uPhase = 0f
        var uAmp = 0f
        var uZ = 0f
        var uAlpha = 0f
        var uSpin = 0f
        var uTw = 0f
        var colorIdx = 0
        var shapeIdx = 0
        var hueIdx = 0
        var rot = 0f
        var dir = 1f
        var delay = 0f
    }

    private companion object {
        const val SPR = 144       // сторона спрайта, px
        const val SPR_R = 24f     // радиус фигуры внутри спрайта, px
        const val HUES = 16
        const val RINGS = 4
        const val RING_LIFE = 0.45f
    }

    private val dp = resources.displayMetrics.density
    private val ps = ArrayList<P>()

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val spritePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val m = Matrix()
    private val sprites = HashMap<Long, Bitmap>()
    private var spriteSig = -1

    private val rainbow = IntArray(HUES) {
        Color.HSVToColor(floatArrayOf(it * 360f / HUES, 0.55f, 1f)) and 0xFFFFFF
    }

    // кольца от нажатий
    private val ringX = FloatArray(RINGS)
    private val ringY = FloatArray(RINGS)
    private val ringAge = FloatArray(RINGS) { -1f }
    private var ringNext = 0

    // формы единичного размера (радиус 1)
    private val star5 = Path()
    private val star4 = Path()
    private val heart = Path()
    private val petal = Path()
    private val leaf = Path()
    private val crystalPts = floatArrayOf(
        -1f, 0f, 1f, 0f,
        -0.5f, -0.866f, 0.5f, 0.866f,
        -0.5f, 0.866f, 0.5f, -0.866f
    )

    // шапки на иконках
    private val capFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val capStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp
        color = Color.argb(90, 90, 130, 190)
    }
    private val capPaths = ArrayList<Path>()
    private var capsVersion = -1
    private val loc = IntArray(2)

    private var cfg: EffectConfig? = null
    private var images: List<Bitmap> = emptyList()

    // наклон телефона: направление «вниз» в координатах экрана, сглаженное (−1..1)
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val tiltSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
        ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var tiltX = 0f
    private var tiltY = 1f
    private var tiltRegistered = false
    private var attached = false
    private val tiltListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val ax = e.values[0]
            val ay = e.values[1]
            val gx: Float
            val gy: Float
            when (display?.rotation ?: Surface.ROTATION_0) {
                Surface.ROTATION_90 -> { gx = ay; gy = ax }
                Surface.ROTATION_180 -> { gx = ax; gy = -ay }
                Surface.ROTATION_270 -> { gx = -ay; gy = -ax }
                else -> { gx = -ax; gy = ay }
            }
            tiltX += (gx / 9.81f - tiltX) * 0.12f
            tiltY += (gy / 9.81f - tiltY) * 0.12f
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }
    private var curEffect = 0
    private var snd = 0f      // сглаженная громкость 0..1
    private var beatCd = 0f
    private var peakL = 0.05f // недавний максимум громкости — по нему подстраивается уровень
    private var peakB = 0.02f
    private var avgB = 0f     // средний уровень баса — бит это всплеск над ним
    private var holdT = 0f    // сколько ещё частицы стоят после бита
    private var surge = 0f    // рывок после остановки
    private var surgeArm = false
    private var tsNow = 1f    // текущий множитель времени движения
    private var flash = 0f    // вспышка яркости на бит
    private var drawEffect = 0 // эффект, который рисуется сейчас (с учётом правила для приложения)
    private var override = -1
    private var lastCfgEffect = -1
    private var lastSwitch = 0f
    private var last = 0L
    private var time = 0f

    init {
        buildStar(star5, 5, 0.45f)
        buildStar(star4, 4, 0.28f)

        heart.moveTo(0f, 1f)
        heart.cubicTo(-1.5f, 0.1f, -1.0f, -1.3f, 0f, -0.4f)
        heart.cubicTo(1.0f, -1.3f, 1.5f, 0.1f, 0f, 1f)
        heart.close()

        petal.moveTo(0f, -1f)
        petal.cubicTo(1.0f, -0.9f, 0.9f, 0.6f, 0.14f, 1f)
        petal.lineTo(0f, 0.68f)
        petal.lineTo(-0.14f, 1f)
        petal.cubicTo(-0.9f, 0.6f, -1.0f, -0.9f, 0f, -1f)
        petal.close()

        leaf.moveTo(0f, -1f)
        leaf.quadTo(1.0f, -0.1f, 0f, 1f)
        leaf.quadTo(-1.0f, -0.1f, 0f, -1f)
        leaf.close()
    }

    private fun buildStar(path: Path, points: Int, inner: Float) {
        path.reset()
        val n = points * 2
        for (i in 0 until n) {
            val rad = if (i % 2 == 0) 1f else inner
            val a = (-PI / 2 + i * PI / points).toFloat()
            val px = cos(a) * rad
            val py = sin(a) * rad
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        updateTilt()
    }

    override fun onDetachedFromWindow() {
        attached = false
        updateTilt()
        super.onDetachedFromWindow()
    }

    /** Датчик наклона включён, только пока окно на экране и функция включена. */
    private fun updateTilt() {
        val want = attached && (cfg?.tilt == true) && tiltSensor != null
        if (want && !tiltRegistered) {
            sensorManager.registerListener(tiltListener, tiltSensor, SensorManager.SENSOR_DELAY_UI)
            tiltRegistered = true
        } else if (!want && tiltRegistered) {
            sensorManager.unregisterListener(tiltListener)
            tiltRegistered = false
        }
    }

    /** Применяет новые настройки (и свои картинки, если они включены). */
    fun configure(c: EffectConfig, imgs: List<Bitmap>) {
        val prevRandom = cfg?.randomMode ?: false
        cfg = c
        images = if (c.customImage) imgs else emptyList()
        updateTilt()
        if (c.effect != lastCfgEffect || (c.randomMode && !prevRandom)) {
            lastCfgEffect = c.effect
            curEffect = c.effect
            lastSwitch = time
        }
        if (!c.randomMode) curEffect = c.effect
        // размытие и свечение запекаются в спрайты — при их смене спрайты строятся заново
        val sig = c.blur * 1000 + c.glow
        if (sig != spriteSig) {
            sprites.clear()
            spriteSig = sig
        }
        capsVersion = -1
        postInvalidateOnAnimation()
    }

    /** Эффект, заданный для приложения на экране (−1 — без правила, рисуем обычный). */
    fun setOverride(effect: Int) {
        override = effect
    }

    /** Нажатие в точке экрана: частицы рядом отталкиваются, по месту нажатия расходится кольцо. */
    fun push(sx: Float, sy: Float) {
        val c = cfg ?: return
        if (!c.touch) return
        getLocationOnScreen(loc)
        val x = sx - loc[0]
        val y = sy - loc[1]
        val power = c.touchPower / 100f
        val reach = 140f * dp * (0.6f + 0.4f * power)
        val force = 520f * dp * power
        for (i in 0 until ps.size) {
            val p = ps[i]
            if (p.delay > 0f) continue
            val dx = p.x - x
            val dy = p.y - y
            val dist = sqrt(dx * dx + dy * dy)
            if (dist < reach) {
                val k = (1f - dist / reach) * force / max(dist, 1f)
                p.ix += dx * k
                p.iy += dy * k
            }
        }
        ringX[ringNext] = x
        ringY[ringNext] = y
        ringAge[ringNext] = 0f
        ringNext = (ringNext + 1) % RINGS
    }

    private fun newParticle(w: Float, h: Float): P {
        val p = P()
        p.x = Random.nextFloat() * w
        p.y = Random.nextFloat() * h
        p.uSize = Random.nextFloat()
        p.uSpeed = Random.nextFloat()
        p.uPhase = Random.nextFloat()
        p.uAmp = Random.nextFloat()
        p.uZ = Random.nextFloat()
        p.uAlpha = Random.nextFloat()
        p.uSpin = Random.nextFloat()
        p.uTw = Random.nextFloat()
        p.colorIdx = Random.nextInt(1000)
        p.shapeIdx = Random.nextInt(1000)
        p.hueIdx = Random.nextInt(HUES)
        p.rot = Random.nextFloat() * 6.2832f
        return p
    }

    private fun argb(a: Float, rgb: Int): Int =
        ((a.coerceIn(0f, 1f) * 255f).toInt() shl 24) or (rgb and 0xFFFFFF)

    /** Строит «шапку» снега для каждой найденной иконки. */
    private fun rebuildCaps(c: EffectConfig) {
        capsVersion = OverlayState.version
        capPaths.clear()
        val scale = c.capSize / 100f
        val offset = c.capOffset * dp
        for (r in OverlayState.caps) {
            val iconW = min(r.width(), r.height() * 0.7f)
            val w = iconW * 0.85f * scale
            val h = w * 0.30f
            val cx = r.centerX()
            val base = r.top + r.height() * 0.10f + h * 0.35f + offset
            val left = cx - w / 2f
            val right = cx + w / 2f

            val p = Path()
            p.moveTo(left, base)
            p.cubicTo(left + w * 0.02f, base - h * 1.15f, right - w * 0.02f, base - h * 1.15f, right, base)
            val n = 4
            val seg = w / n
            for (i in 0 until n) {
                val x1 = right - seg * i
                val x0 = x1 - seg
                p.quadTo((x0 + x1) / 2f, base + h * (if (i % 2 == 0) 0.45f else 0.25f), x0, base)
            }
            p.close()
            capPaths.add(p)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val c = cfg ?: return
        val now = System.nanoTime()
        val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
        last = now
        time += dt

        // случайная смена эффектов
        if (c.randomMode && time - lastSwitch > c.randomSec) {
            var n = Random.nextInt(Effects.list.size)
            if (n == curEffect) n = (n + 1) % Effects.list.size
            curEffect = n
            lastSwitch = time
        }
        drawEffect = if (override in 0 until Effects.list.size) override else curEffect
        val spec = Effects.list[drawEffect]

        val w = width.toFloat()
        val h = height.toFloat()

        // шапки на иконках — только для «снежных» эффектов; пока лаунчер листают, они скрыты
        if (c.caps && spec.snowLike && !OverlayState.capsHidden) {
            if (capsVersion != OverlayState.version) rebuildCaps(c)
            if (capPaths.isNotEmpty()) {
                getLocationOnScreen(loc)
                canvas.save()
                canvas.translate(-loc[0].toFloat(), -loc[1].toFloat())
                for (i in 0 until capPaths.size) {
                    canvas.drawPath(capPaths[i], capFill)
                    canvas.drawPath(capPaths[i], capStroke)
                }
                canvas.restore()
            }
        }

        val target = (c.density * (if (c.battery) 0.6f else 1f)).toInt().coerceAtLeast(1)
        while (ps.size < target) ps.add(newParticle(w, h))
        while (ps.size > target) ps.removeAt(ps.size - 1)

        val sizeF = c.size / 100f
        val speedF = c.speed / 100f
        val swayF = c.sway / 100f
        val opac = c.opacity / 100f
        val vari = c.variation / 100f
        val dpt = c.depth / 100f
        val layers = c.layers
        val decay = 1f - min(1f, 3.5f * dt)

        val gust = if (c.gusts) 1f + 0.7f * sin(time * 0.45f) * sin(time * 0.17f + 1f) else 1f
        val wind = (c.wind / 100f) * 70f * dp * gust

        // реакция на звук. Бит — всплеск баса над его средним уровнем.
        var boost = 0f
        var kick = false
        var ts = 1f
        if (c.sound) {
            val pw = c.soundPower / 100f
            // автоусиление: уровень считается от недавнего максимума, поэтому тихая музыка работает так же, как громкая
            val rawL = OverlayState.soundLevel
            val rawB = OverlayState.soundBass
            peakL = max(rawL, peakL * (1f - 0.15f * dt)).coerceAtLeast(0.01f)
            peakB = max(rawB, peakB * (1f - 0.15f * dt)).coerceAtLeast(0.005f)
            val lvl = (rawL / peakL * pw * 1.2f).coerceIn(0f, 1f)
            snd += (lvl - snd) * min(1f, (if (lvl > snd) 14f else 3.5f) * dt)
            val xb = (rawB / peakB * pw).coerceIn(0f, 1.5f)
            avgB += (xb - avgB) * min(1f, (if (xb > avgB) 4f else 1.2f) * dt)
            beatCd -= dt
            flash = max(0f, flash - 5f * dt)
            if (beatCd <= 0f && xb > 0.3f && xb > avgB * 1.3f + 0.08f) {
                beatCd = 0.22f
                flash = 1f
                when (c.soundMode) {
                    0, 4 -> kick = true
                    1 -> holdT = c.freezeMs / 1000f
                    2 -> {
                        holdT = c.freezeMs / 1000f
                        surgeArm = true
                    }
                }
            }
            when (c.soundMode) {
                0, 4 -> boost = snd
                1, 2 -> {
                    if (holdT > 0f) {
                        holdT -= dt
                        if (holdT <= 0f && surgeArm) {
                            surge = 1f
                            surgeArm = false
                        }
                        tsNow = 0.02f // замерли
                    } else {
                        surge = max(0f, surge - 2.5f * dt)
                        val target = 1f + surge * 2.2f
                        tsNow += (target - tsNow) * min(1f, 12f * dt) // плавно продолжаем
                    }
                    ts = tsNow
                }
                3 -> {
                    tsNow = (0.03f + snd * 1.6f).coerceAtMost(1.8f) // тишина — стоп, громко — летят
                    ts = tsNow
                }
            }
        } else {
            snd = 0f
            flash = 0f
            holdT = 0f
            surge = 0f
            surgeArm = false
            tsNow = 1f
            avgB = 0f
            peakL = 0.05f
            peakB = 0.02f
        }
        val mdt = dt * ts // время движения частиц (замедляется/останавливается под звук)
        val sizePulse = 1f + boost * 0.5f
        val kickV = (120f * dp) * (c.soundPower / 100f).coerceAtMost(1.5f)
        val flashA = if (c.sound && (c.soundMode == 1 || c.soundMode == 2 || c.soundMode == 5)) flash else 0f

        // мерцание: резкие вспышки со своей фазой у каждой частицы
        val soundTw = c.sound && c.soundMode == 5
        val twAmt = when {
            soundTw -> (0.3f + 0.7f * snd).coerceAtMost(1f)
            spec.twinkle || c.twinkleAll -> c.twinkle / 100f
            else -> 0f
        }
        val twSpd = (c.twinkleSpeed / 100f) * (if (soundTw) 1f + snd * 1.5f else 1f)

        // наклон: боковой снос и замедление, когда телефон лежит плашмя
        val tiltOn = c.tilt && tiltRegistered
        val tiltWind = if (tiltOn) tiltX.coerceIn(-1f, 1f) * 160f * dp * (c.tiltPower / 100f) else 0f
        val fallF = if (tiltOn) 0.35f + 0.65f * tiltY.coerceIn(0f, 1f) else 1f

        for (i in 0 until ps.size) {
            val p = ps[i]
            if (p.delay > 0f) {
                p.delay -= dt
                continue
            }
            val z = if (layers <= 1) 0.5f else min((p.uZ * layers).toInt(), layers - 1) / (layers - 1f)
            if (kick) p.iy -= kickV * (0.6f + z)
            var tw = 1f
            if (twAmt > 0f) {
                val sn = 0.5f + 0.5f * sin(time * twSpd * (2f + 3f * p.uTw) + p.uPhase * 6.2832f)
                tw = sn * sn * (3f - 2f * sn) // контрастнее синуса: короткая вспышка и затухание
            }
            val sizeDp = spec.sizeMin + (spec.sizeMax - spec.sizeMin) * (0.5f + (p.uSize - 0.5f) * vari)
            val r = sizeDp * dp * sizeF * sizePulse * (1f + 0.3f * twAmt * (tw - 0.5f)) *
                (1f - 0.55f * dpt + 1.3f * dpt * z)

            val fall = (25f + sizeDp * 15f) * dp * spec.speed *
                (1f + (p.uSpeed - 0.5f) * 0.8f * vari) *
                (1f - 0.45f * dpt + 1.0f * dpt * z) * speedF
            val swayV = sin(time * 0.9f + p.uPhase * 6.2832f) *
                (10f + 20f * (0.5f + (p.uAmp - 0.5f) * vari)) * dp * spec.sway * swayF

            p.vy = fall * fallF * (1f + boost * 1.8f)
            p.vx = (wind + tiltWind) * (0.6f + 0.8f * z) + swayV
            p.y += (p.vy + p.iy) * mdt
            p.x += (p.vx * p.dir + p.ix) * mdt
            p.ix *= decay
            p.iy *= decay
            p.rot += (p.uSpin - 0.5f) * 2f * spec.spin * mdt

            // край экрана: отскок или переход на другую сторону
            if (c.bounce) {
                if (p.x < r) {
                    p.x = r
                    p.dir = -p.dir
                } else if (p.x > w - r) {
                    p.x = w - r
                    p.dir = -p.dir
                }
            } else {
                if (p.x < -r * 2f) p.x = w + r * 2f else if (p.x > w + r * 2f) p.x = -r * 2f
            }

            // частица упала — возвращаем наверх, с паузой по «частоте появления»
            if (p.y - r * 2f > h) {
                p.y = -r * 2f
                p.x = Random.nextFloat() * w
                p.dir = 1f
                p.ix = 0f
                p.iy = 0f
                p.delay = Random.nextFloat() * (100 - c.freq) / 100f * 8f
                continue
            }
            if (p.y + r * 2f < 0f && p.iy < 0f) {
                // отброшена вверх за экран — пусть вернётся сверху
                p.y = -r * 2f
                p.iy = 0f
            }

            var a = (0.55f + 0.45f * p.uAlpha) * (1f - 0.5f * dpt + 0.5f * dpt * z) * opac
            if (twAmt > 0f) a *= (1f - twAmt) + twAmt * (0.1f + 0.9f * tw)
            if (flashA > 0f) a = min(1f, a * (1f + flashA * 0.8f))

            if (boost > 0f) a = min(1f, a * (1f + boost * 0.6f))

            val imgs = images
            if (imgs.isNotEmpty()) {
                drawImage(canvas, imgs[p.shapeIdx % imgs.size], p, r, a)
                continue
            }
            val rgb = when (c.colorMode) {
                1 -> c.customRgb
                2 -> rainbow[p.hueIdx]
                else -> spec.palette[p.colorIdx % spec.palette.size]
            }
            drawParticle(canvas, c, spec, p, spec.shapes[p.shapeIdx % spec.shapes.size], r, a, rgb)
        }

        drawRings(canvas, dt)

        if (c.battery) postInvalidateDelayed(33) else postInvalidateOnAnimation()
    }

    private fun drawRings(cv: Canvas, dt: Float) {
        for (i in 0 until RINGS) {
            val age = ringAge[i]
            if (age < 0f) continue
            val t = age / RING_LIFE
            if (t >= 1f) {
                ringAge[i] = -1f
                continue
            }
            ringAge[i] = age + dt
            stroke.color = argb((1f - t) * 0.45f, 0xCFE8FF)
            stroke.strokeWidth = 2f * dp
            cv.drawCircle(ringX[i], ringY[i], (14f + 90f * t) * dp, stroke)
        }
    }

    private fun drawImage(cv: Canvas, img: Bitmap, p: P, r: Float, a: Float) {
        val k = r * 6f / max(img.width, img.height)
        m.setTranslate(-img.width / 2f, -img.height / 2f)
        m.postScale(k, k)
        m.postRotate(p.rot * 57.29578f)
        m.postTranslate(p.x, p.y)
        spritePaint.alpha = (a.coerceIn(0f, 1f) * 255f).toInt()
        cv.drawBitmap(img, m, spritePaint)
    }

    private fun drawParticle(
        cv: Canvas, c: EffectConfig, spec: EffectSpec, p: P,
        shape: Int, r: Float, a: Float, rgb: Int
    ) {
        when (shape) {
            Shape.SQUARE -> {
                val step = 2f * dp
                val s = max(step, (r * 2f / step).roundToInt() * step)
                val sx = floor(p.x / step) * step
                val sy = floor(p.y / step) * step
                fill.color = argb(a, rgb)
                cv.drawRect(sx, sy, sx + s, sy + s, fill)
            }
            Shape.STREAK -> {
                stroke.color = argb(a, rgb)
                stroke.strokeWidth = r * 1.6f
                val len = 0.04f
                cv.drawLine(p.x, p.y, p.x - (p.vx * p.dir + p.ix) * len, p.y - (p.vy + p.iy) * len, stroke)
            }
            else -> {
                val glowTotal = min(100, c.glow + spec.baseGlow)
                if (shape == Shape.DOT && c.blur == 0 && glowTotal == 0 && !spec.halo) {
                    fill.color = argb(a, rgb)
                    cv.drawCircle(p.x, p.y, r, fill)
                    return
                }
                val bmp = sprite(c, spec, shape, rgb)
                val flip = if (shape == Shape.PETAL || shape == Shape.LEAF) {
                    0.35f + 0.65f * abs(cos(time * 1.3f + p.uPhase * 6.2832f))
                } else {
                    1f
                }
                val sc = r / SPR_R
                m.setTranslate(-SPR / 2f, -SPR / 2f)
                m.postScale(sc, sc * flip)
                m.postRotate(p.rot * 57.29578f)
                m.postTranslate(p.x, p.y)
                spritePaint.alpha = (a.coerceIn(0f, 1f) * 255f).toInt()
                cv.drawBitmap(bmp, m, spritePaint)
            }
        }
    }

    // ---------- спрайты ----------

    private fun sprite(c: EffectConfig, spec: EffectSpec, shape: Int, rgb: Int): Bitmap {
        val key = (drawEffect.toLong() shl 40) or (shape.toLong() shl 32) or (rgb.toLong() and 0xFFFFFF)
        val cached = sprites[key]
        if (cached != null) return cached
        if (sprites.size > 160) sprites.clear()
        val bmp = bake(c, spec, shape, rgb)
        sprites[key] = bmp
        return bmp
    }

    /** Рисует одну частицу (с ореолом, свечением и размытием) в спрайт. */
    private fun bake(c: EffectConfig, spec: EffectSpec, shape: Int, rgb: Int): Bitmap {
        val bmp = Bitmap.createBitmap(SPR, SPR, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val cx = SPR / 2f
        val glow = min(100, c.glow + spec.baseGlow) / 100f
        if (glow > 0f) {
            for (i in 0 until 3) {
                fill.color = argb(glow * (0.10f + 0.08f * i), rgb)
                cv.drawCircle(cx, cx, SPR_R * (2.6f - 0.6f * i), fill)
            }
        }
        if (spec.halo) {
            // лёгкий голубоватый ореол, чтобы белый снег был виден и на белом фоне
            fill.color = Color.argb(40, 90, 130, 190)
            cv.drawCircle(cx, cx, SPR_R * 1.5f, fill)
        }
        val layers = if (c.blur == 0) 1 else 2 + c.blur / 2
        if (layers == 1) {
            shapeAt(cv, shape, cx, SPR_R, rgb, 1f)
        } else {
            // размытие: несколько слоёв с растущим радиусом и малой прозрачностью
            val spread = c.blur * 0.14f
            val la = min(1f, 1.7f / layers)
            for (i in 0 until layers) {
                val t = i / (layers - 1f)
                shapeAt(cv, shape, cx, SPR_R * (1f + spread * (1f - t)), rgb, la)
            }
        }
        return bmp
    }

    private fun shapeAt(cv: Canvas, shape: Int, cx: Float, r: Float, rgb: Int, a: Float) {
        val col = argb(a, rgb)
        cv.save()
        cv.translate(cx, cx)
        cv.scale(r, r)
        when (shape) {
            Shape.DOT -> {
                fill.color = col
                cv.drawCircle(0f, 0f, 1f, fill)
            }
            Shape.CRYSTAL -> {
                stroke.color = col
                stroke.strokeWidth = 0.2f
                cv.drawLines(crystalPts, stroke)
            }
            Shape.STAR5 -> {
                fill.color = col
                cv.drawPath(star5, fill)
            }
            Shape.STAR4 -> {
                fill.color = col
                cv.drawPath(star4, fill)
            }
            Shape.HEART -> {
                fill.color = col
                cv.drawPath(heart, fill)
            }
            Shape.PETAL -> {
                fill.color = col
                cv.drawPath(petal, fill)
            }
            Shape.LEAF -> {
                fill.color = col
                cv.drawPath(leaf, fill)
                stroke.color = argb(a * 0.4f, 0x3A2412)
                stroke.strokeWidth = 0.07f
                cv.drawLine(0f, -0.8f, 0f, 1.15f, stroke)
            }
        }
        cv.restore()
    }
}
