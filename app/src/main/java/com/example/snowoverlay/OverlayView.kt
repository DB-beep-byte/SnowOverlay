package com.example.snowoverlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Прозрачный View: рисует частицы выбранного эффекта и снежные шапки на иконках лаунчера.
 * У частицы хранятся только случайные «зерна» (u*) — все размеры, скорости и цвета считаются
 * из текущих настроек в каждом кадре, поэтому ползунки действуют мгновенно и без рывков.
 */
class OverlayView(context: Context) : View(context) {

    private class P {
        var x = 0f
        var y = 0f
        var vx = 0f
        var vy = 0f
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
        var rainbow = 0
        var rot = 0f
        var dir = 1f
        var delay = 0f
        var life = 0f
        var maxLife = 0f
        var size = 0f
    }

    private val dp = resources.displayMetrics.density
    private val ps = ArrayList<P>()
    private val bursts = ArrayList<P>()

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()

    // формы единичного размера (радиус 1), масштабируются через canvas.scale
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
    private var bitmap: Bitmap? = null
    private var curEffect = 0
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

    /** Применяет новые настройки (и свою картинку, если она включена). */
    fun configure(c: EffectConfig, bmp: Bitmap?) {
        val prevRandom = cfg?.randomMode ?: false
        cfg = c
        bitmap = if (c.customImage) bmp else null
        if (c.effect != lastCfgEffect || (c.randomMode && !prevRandom)) {
            lastCfgEffect = c.effect
            curEffect = c.effect
            lastSwitch = time
        }
        if (!c.randomMode) curEffect = c.effect
        capsVersion = -1
        postInvalidateOnAnimation()
    }

    /** Эффект касания: брызги частиц из точки экрана (sx, sy) и лёгкий толчок соседним частицам. */
    fun burst(sx: Float, sy: Float) {
        val c = cfg ?: return
        if (!c.touch) return
        getLocationOnScreen(loc)
        val x = sx - loc[0]
        val y = sy - loc[1]
        val spec = Effects.list[curEffect]
        val power = c.touchPower / 100f
        val n = (14 * power).toInt().coerceIn(4, 40)
        for (i in 0 until n) {
            val p = newParticle(0f, 0f, true)
            val ang = Random.nextFloat() * 6.2832f
            val v = (60f + Random.nextFloat() * 200f) * dp * power
            p.x = x
            p.y = y
            p.vx = cos(ang) * v
            p.vy = sin(ang) * v - 80f * dp
            p.maxLife = 0.7f + Random.nextFloat() * 0.6f
            p.life = p.maxLife
            p.size = spec.sizeMin + (spec.sizeMax - spec.sizeMin) * Random.nextFloat()
            bursts.add(p)
        }
        while (bursts.size > 120) bursts.removeAt(0)
        // толчок обычным частицам рядом
        val reach = 110f * dp
        for (p in ps) {
            val dx = p.x - x
            val dy = p.y - y
            val dist = kotlin.math.sqrt(dx * dx + dy * dy)
            if (dist < reach && dist > 1f) {
                val k = (1f - dist / reach) * 45f * dp * power
                p.x += dx / dist * k
                p.y += dy / dist * k
            }
        }
    }

    private fun newParticle(w: Float, h: Float, anywhere: Boolean): P {
        val p = P()
        p.x = Random.nextFloat() * w
        p.y = if (anywhere) Random.nextFloat() * h else -20f * dp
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
        val hsv = floatArrayOf(Random.nextFloat() * 360f, 0.55f, 1f)
        p.rainbow = Color.HSVToColor(hsv) and 0xFFFFFF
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
        val spec = Effects.list[curEffect]

        val w = width.toFloat()
        val h = height.toFloat()

        // шапки на иконках — только для «снежных» эффектов
        if (c.caps && spec.snowLike) {
            if (capsVersion != OverlayState.version) rebuildCaps(c)
            if (capPaths.isNotEmpty()) {
                getLocationOnScreen(loc)
                canvas.save()
                canvas.translate(-loc[0].toFloat(), -loc[1].toFloat())
                for (p in capPaths) {
                    canvas.drawPath(p, capFill)
                    canvas.drawPath(p, capStroke)
                }
                canvas.restore()
            }
        }

        val target = (c.density * (if (c.battery) 0.6f else 1f)).toInt().coerceAtLeast(1)
        while (ps.size < target) ps.add(newParticle(w, h, anywhere = true))
        while (ps.size > target) ps.removeAt(ps.size - 1)

        val sizeF = c.size / 100f
        val speedF = c.speed / 100f
        val swayF = c.sway / 100f
        val opac = c.opacity / 100f
        val vari = c.variation / 100f
        val dpt = c.depth / 100f
        val glow = min(100, c.glow + spec.baseGlow) / 100f
        val layers = c.layers

        val gust = if (c.gusts) 1f + 0.7f * sin(time * 0.45f) * sin(time * 0.17f + 1f) else 1f
        val wind = (c.wind / 100f) * 70f * dp * gust

        for (p in ps) {
            if (p.delay > 0f) {
                p.delay -= dt
                continue
            }
            val z = if (layers <= 1) 0.5f else min((p.uZ * layers).toInt(), layers - 1) / (layers - 1f)
            val sizeDp = spec.sizeMin + (spec.sizeMax - spec.sizeMin) * (0.5f + (p.uSize - 0.5f) * vari)
            val r = sizeDp * dp * sizeF * (1f - 0.55f * dpt + 1.3f * dpt * z)

            val fall = (25f + sizeDp * 15f) * dp * spec.speed *
                (1f + (p.uSpeed - 0.5f) * 0.8f * vari) *
                (1f - 0.45f * dpt + 1.0f * dpt * z) * speedF
            val swayV = sin(time * 0.9f + p.uPhase * 6.2832f) *
                (10f + 20f * (0.5f + (p.uAmp - 0.5f) * vari)) * dp * spec.sway * swayF

            p.vy = fall
            p.vx = wind * (0.6f + 0.8f * z) + swayV
            p.y += p.vy * dt
            p.x += p.vx * p.dir * dt
            p.rot += (p.uSpin - 0.5f) * 2f * spec.spin * dt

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
                p.delay = Random.nextFloat() * (100 - c.freq) / 100f * 8f
            }

            var a = (0.55f + 0.45f * p.uAlpha) * (1f - 0.5f * dpt + 0.5f * dpt * z) * opac
            if (spec.twinkle) {
                a *= 0.35f + 0.65f * (0.5f + 0.5f * sin(time * (2f + 3f * p.uTw) + p.uPhase * 6.2832f))
            }

            val rgb = when (c.colorMode) {
                1 -> c.customRgb
                2 -> p.rainbow
                else -> spec.palette[p.colorIdx % spec.palette.size]
            }

            val bmp = bitmap
            if (bmp != null) {
                drawBitmapParticle(canvas, bmp, p, r, a)
            } else {
                drawParticle(canvas, c, spec, p, spec.shapes[p.shapeIdx % spec.shapes.size], r, a, rgb, glow)
            }
        }

        // брызги от касаний
        if (bursts.isNotEmpty()) {
            val it = bursts.iterator()
            while (it.hasNext()) {
                val p = it.next()
                p.life -= dt
                if (p.life <= 0f) {
                    it.remove()
                    continue
                }
                p.vy += 420f * dp * dt
                p.vx *= (1f - 1.5f * dt)
                p.x += p.vx * dt
                p.y += p.vy * dt
                p.rot += (p.uSpin - 0.5f) * 6f * dt
                val r = p.size * dp * sizeF
                val a = (p.life / p.maxLife).coerceIn(0f, 1f) * opac
                val rgb = when (c.colorMode) {
                    1 -> c.customRgb
                    2 -> p.rainbow
                    else -> spec.palette[p.colorIdx % spec.palette.size]
                }
                val bmp = bitmap
                if (bmp != null) {
                    drawBitmapParticle(canvas, bmp, p, r, a)
                } else {
                    var shape = spec.shapes[p.shapeIdx % spec.shapes.size]
                    if (shape == Shape.STREAK) shape = Shape.DOT
                    drawParticle(canvas, c, spec, p, shape, r, a, rgb, glow)
                }
            }
        }

        if (c.battery) postInvalidateDelayed(33) else postInvalidateOnAnimation()
    }

    private fun drawBitmapParticle(cv: Canvas, bmp: Bitmap, p: P, r: Float, a: Float) {
        val half = r * 3f
        val ratio = bmp.height / bmp.width.toFloat()
        dst.set(-half, -half * ratio, half, half * ratio)
        bmpPaint.alpha = (a.coerceIn(0f, 1f) * 255f).toInt()
        cv.save()
        cv.translate(p.x, p.y)
        cv.rotate(p.rot * 57.29578f)
        cv.drawBitmap(bmp, null, dst, bmpPaint)
        cv.restore()
    }

    private fun drawParticle(
        cv: Canvas, c: EffectConfig, spec: EffectSpec, p: P,
        shape: Int, r: Float, a: Float, rgb: Int, glow: Float
    ) {
        if (glow > 0f) {
            for (i in 0 until 3) {
                fill.color = argb(a * glow * (0.10f + 0.08f * i), rgb)
                cv.drawCircle(p.x, p.y, r * (2.6f - 0.6f * i), fill)
            }
        }
        if (spec.halo) {
            // лёгкий голубоватый ореол, чтобы белый снег был виден и на белом фоне
            fill.color = Color.argb((a * 40f).toInt().coerceIn(0, 255), 90, 130, 190)
            cv.drawCircle(p.x, p.y, r * 1.5f, fill)
        }

        val layers = if (shape == Shape.SQUARE || c.blur == 0) 1 else 2 + c.blur / 2
        if (layers == 1) {
            drawShape(cv, shape, p, r, rgb, a)
        } else {
            // размытие: несколько слоёв с растущим радиусом и малой прозрачностью
            val spread = c.blur * 0.14f
            val la = min(1f, a * 1.7f / layers)
            for (i in 0 until layers) {
                val t = i / (layers - 1f)
                drawShape(cv, shape, p, r * (1f + spread * (1f - t)), rgb, la)
            }
        }
    }

    private fun drawShape(cv: Canvas, shape: Int, p: P, r: Float, rgb: Int, a: Float) {
        val col = argb(a, rgb)
        when (shape) {
            Shape.DOT -> {
                fill.color = col
                cv.drawCircle(p.x, p.y, r, fill)
            }
            Shape.SQUARE -> {
                val step = 2f * dp
                val s = max(step, (r * 2f / step).roundToInt() * step)
                val sx = floor(p.x / step) * step
                val sy = floor(p.y / step) * step
                fill.color = col
                cv.drawRect(sx, sy, sx + s, sy + s, fill)
            }
            Shape.STREAK -> {
                stroke.color = col
                stroke.strokeWidth = r * 1.6f
                val len = 0.04f
                cv.drawLine(p.x, p.y, p.x - p.vx * p.dir * len, p.y - p.vy * len, stroke)
            }
            else -> {
                val flip = if (shape == Shape.PETAL || shape == Shape.LEAF) {
                    0.35f + 0.65f * abs(cos(time * 1.3f + p.uPhase * 6.2832f))
                } else {
                    1f
                }
                cv.save()
                cv.translate(p.x, p.y)
                cv.rotate(p.rot * 57.29578f)
                cv.scale(r, r * flip)
                when (shape) {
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
    }
}
