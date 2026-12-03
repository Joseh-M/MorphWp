package com.chronomorph.wp

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.max
import kotlin.math.min

/** Draw-only glitch treatment. It never edits, re-encodes, or replaces source media. */
object GlitchEffect {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Adds animated, translucent RGB scan bands on top of the already-rendered frame. */
    fun draw(canvas: Canvas, width: Float, height: Float, intensity: Int, timeMs: Long = System.currentTimeMillis()) {
        val amount = intensity.coerceIn(0, 100)
        if (amount == 0 || width <= 0f || height <= 0f) return

        val phase = (timeMs / 90L).toInt()
        val bandCount = 2 + amount / 10
        val bandHeight = max(2f, height * (0.003f + amount * 0.00012f))
        val maxShift = width * (amount / 100f) * 0.035f
        for (i in 0 until bandCount) {
            val seed = (i * 37 + phase * (i + 3))
            val y = ((seed % 997 + 997) % 997) / 997f * height
            val xShift = (((seed * 13 % 101) - 50) / 50f) * maxShift
            val alpha = 18 + amount * 7 / 10
            paint.color = if ((i + phase) % 2 == 0) Color.argb(alpha, 0, 235, 255)
                else Color.argb(alpha, 255, 25, 115)
            canvas.drawRect(xShift, y, width + xShift, min(height, y + bandHeight), paint)
        }

        // Fine scanlines add the analog-video character without resampling the image.
        paint.color = Color.argb(amount * 24 / 100, 8, 5, 18)
        val spacing = max(4f, 18f - amount * 0.1f)
        var y = 0f
        while (y < height) {
            canvas.drawRect(0f, y, width, y + 1f, paint)
            y += spacing
        }
    }
}

/** Transparent editor overlay, animated only while the glitch effect is enabled. */
class GlitchPreviewOverlay(context: Context) : View(context) {
    var enabled = false
        set(value) { field = value; visibility = if (value) VISIBLE else GONE; invalidate() }
    var intensity = 55
        set(value) { field = value.coerceIn(0, 100); invalidate() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!enabled) return
        GlitchEffect.draw(canvas, width.toFloat(), height.toFloat(), intensity)
        postInvalidateDelayed(80)
    }
}
