package com.example.snowoverlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Прозрачный View, который рисует падающий снег. */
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

    private var target = 120
    private var speedFactor = 1f
    private var last = 0L
    private var time = 0f

    fun configure(count: Int, speed: Float) {
        target = count
        speedFactor = speed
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

    override fun onDraw(canvas: Canvas) {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
        last = now
        time += dt

        val w = width.toFloat()
        val h = height.toFloat()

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
