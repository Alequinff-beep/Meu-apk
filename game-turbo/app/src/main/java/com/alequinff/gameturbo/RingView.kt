package com.alequinff.gameturbo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View

/** Medidor circular minimalista com o valor no centro. */
class RingView(context: Context) : View(context) {

    private var progress = 0f
    private var centerText = ""

    var trackColor: Int = Color.parseColor("#26262D")

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.WHITE
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = Color.parseColor("#F4F4F5")
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val oval = RectF()

    fun set(value: Float, text: String, color: Int) {
        progress = value.coerceIn(0f, 1f)
        centerText = text
        arcPaint.color = color
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = minOf(width, height).toFloat()
        if (size <= 0f) return
        val stroke = size * 0.075f
        trackPaint.strokeWidth = stroke
        trackPaint.color = trackColor
        arcPaint.strokeWidth = stroke

        val left = (width - size) / 2f + stroke / 2f
        val top = (height - size) / 2f + stroke / 2f
        oval.set(left, top, left + size - stroke, top + size - stroke)

        canvas.drawArc(oval, 0f, 360f, false, trackPaint)
        if (progress > 0f) canvas.drawArc(oval, -90f, 360f * progress, false, arcPaint)

        textPaint.textSize = size * 0.2f
        val y = height / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(centerText, width / 2f, y, textPaint)
    }
}
