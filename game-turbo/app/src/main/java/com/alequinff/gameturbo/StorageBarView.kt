package com.alequinff.gameturbo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/** Barra horizontal com uma fatia colorida por tipo de conteúdo. */
class StorageBarView(context: Context) : View(context) {

    private var parts: List<Pair<Float, Int>> = emptyList()
    private var track = Color.parseColor("#26262D")
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()
    private val rect = RectF()

    /** [p]: fração do total (0..1) e cor de cada fatia. */
    fun setParts(p: List<Pair<Float, Int>>, trackColor: Int) {
        parts = p
        track = trackColor
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = h / 2f
        rect.set(0f, 0f, w, h)
        clip.reset()
        clip.addRoundRect(rect, r, r, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        paint.color = track
        canvas.drawRect(rect, paint)
        val gap = h * 0.25f
        var x = 0f
        for ((fraction, color) in parts) {
            val sw = (fraction * w).coerceAtLeast(0f)
            if (sw < 1f) continue
            paint.color = color
            canvas.drawRect(x, 0f, minOf(w, x + sw - gap / 2f), h, paint)
            x += sw
        }
        canvas.restore()
    }
}
