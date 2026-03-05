package com.simats.smartengrave.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.AccelerateInterpolator
import java.util.*

class SplashParticleView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val particles = mutableListOf<Particle>()
    private val paint = Paint().apply {
        color = Color.WHITE
        isAntiAlias = true
    }
    private val random = Random()
    private var animator: ValueAnimator? = null

    private data class Particle(
        var x: Float,
        var y: Float,
        var z: Float,
        var size: Float,
        val speed: Float
    )

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        initParticles()
    }

    private fun initParticles() {
        particles.clear()
        for (i in 0 until 150) {
            particles.add(createParticle())
        }
    }

    private fun createParticle(): Particle {
        return Particle(
            x = (random.nextFloat() - 0.5f) * width * 2,
            y = (random.nextFloat() - 0.5f) * height * 2,
            z = random.nextFloat() * 1000f,
            size = random.nextFloat() * 4f + 1f,
            speed = random.nextFloat() * 5f + 2f
        )
    }

    fun startAnimation() {
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 3000
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                updateParticles()
                invalidate()
            }
            start()
        }
    }

    private fun updateParticles() {
        val w2 = width / 2f
        val h2 = height / 2f
        for (p in particles) {
            p.z -= p.speed * 2f
            if (p.z <= 0) {
                p.z = 1000f
                p.x = (random.nextFloat() - 0.5f) * width * 2
                p.y = (random.nextFloat() - 0.5f) * height * 2
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w2 = width / 2f
        val h2 = height / 2f

        for (p in particles) {
            val factor = 200f / p.z
            val sx = w2 + p.x * factor
            val sy = h2 + p.y * factor
            val size = p.size * factor

            if (sx in 0f..width.toFloat() && sy in 0f..height.toFloat()) {
                paint.alpha = ((1f - p.z / 1000f) * 255).toInt().coerceIn(0, 255)
                canvas.drawCircle(sx, sy, size, paint)
            }
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        animator?.cancel()
    }
}
