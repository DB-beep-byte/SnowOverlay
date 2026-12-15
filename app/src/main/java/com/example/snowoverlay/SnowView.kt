package com.example.snowoverlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Прозрачный View: рисует падающий снег и снежные шапки на иконках лаунчера. */
class SnowView(context: Context) : View(context) {

    private class Flake(
        var x: Float,
        var y: Float,
        val r: Float,
        val speed: Float,
        val phase: Float,
        val amp: Float,
        val alpha: Int
    )

    private val dp = resources.displayMetrics.density
    private val flakes = ArrayList<Flake>()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    // лёгкий голубоватый ореол, чтобы снег был виден и на белом фоне
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(45, 90, 130, 190) }

    private val capFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val capStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp
        color = Color.argb(90, 90, 130, 190)
    }
    private val capPaths = ArrayList<Path>()
    private var capsVersion = -1
    private val loc = IntArray(2)

    private var target = 120
    private var speedFactor = 1f
    private var capsEnabled = true
    private var capScale = 1f
    private var capOffset = 0f
    private var last = 0L
    private var time = 0f

    fun configure(count: Int, speed: Float, caps: Boolean, capScale: Float, capOffsetPx: Float) {
        target = count
        speedFactor = speed
        capsEnabled = caps
        this.capScale = capScale
        capOffset = capOffsetPx
        capsVersion = -1 // пересобрать шапки с новыми настройками
    }

    private fun newFlake(w: Float, h: Float, anywhere: Boolean): Flake {
        val size = 1.5f + Random.nextFloat() * 3.5f // 1.5..5 dp
        val r = size * dp
        return Flake(
            x = Random.nextFloat() * w,
            y = if (anywhere) Random.nextFloat() * h else -r,
            r = r,
            speed = (25f + size * 15f) * dp,      // крупные (ближние) летят быстрее
            phase = Random.nextFloat() * 2f * PI.toFloat(),
            amp = (10f + Random.nextFloat() * 20f) * dp,
            alpha = (150 + size / 5f * 105f).toInt().coerceIn(0, 255)
        )
    }

    /** Строит «шапку» снега для каждой найденной иконки. */
    private fun rebuildCaps() {
        capsVersion = SnowState.version
        capPaths.clear()
        for (r in SnowState.caps) {
            val iconW = min(r.width(), r.height() * 0.7f)
            val w = iconW * 0.85f * capScale
            val h = w * 0.30f
            val cx = r.centerX()
            val base = r.top + r.height() * 0.10f + h * 0.35f + capOffset
            val left = cx - w / 2f
            val right = cx + w / 2f

            val p = Path()
            p.moveTo(left, base)
            // купол сверху
            p.cubicTo(left + w * 0.02f, base - h * 1.15f, right - w * 0.02f, base - h * 1.15f, right, base)
            // волнистый нижний край справа налево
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
        val now = System.nanoTime()
        val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
        last = now
        time += dt

        val w = width.toFloat()
        val h = height.toFloat()

        if (capsEnabled) {
            if (capsVersion != SnowState.version) rebuildCaps()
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

        while (flakes.size < target) flakes.add(newFlake(w, h, anywhere = true))
        while (flakes.size > target) flakes.removeAt(flakes.size - 1)

        for (f in flakes) {
            f.y += f.speed * speedFactor * dt
            f.x += sin(time * 0.9f + f.phase) * f.amp * dt
            if (f.y - f.r > h) {
                f.y = -f.r
                f.x = Random.nextFloat() * w
            }
            if (f.x < -f.r) f.x = w + f.r else if (f.x > w + f.r) f.x = -f.r

            halo.alpha = f.alpha / 5
            canvas.drawCircle(f.x, f.y, f.r * 1.5f, halo)
            fill.alpha = f.alpha
            canvas.drawCircle(f.x, f.y, f.r, fill)
        }
        postInvalidateOnAnimation()
    }
}
