package com.alequinff.gameturbo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.min

/** Mira desenhada no centro da tela, só visual (não toca no jogo). */
class CrosshairView(context: Context) : View(context) {

    companion object {
        val STYLES = listOf("Cruz e ponto", "Cruz", "Ponto", "Círculo", "Círculo e ponto")
        val COLORS = listOf("#4ADE80", "#F87171", "#22D3EE", "#FACC15", "#F4F4F5", "#C084FC")
    }

    var style = 0
    var color = Color.parseColor(COLORS[0])
    var opacity = 0.9f

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillOutline = Paint(Paint.ANTI_ALIAS_FLAG)

    fun setup(styleIdx: Int, colorHex: String, opacityPct: Int) {
        style = styleIdx
        color = try {
            Color.parseColor(colorHex)
        } catch (e: Exception) {
            Color.parseColor(COLORS[0])
        }
        opacity = (opacityPct / 100f).coerceIn(0.2f, 1f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        if (size <= 0f) return
        val cx = width / 2f
        val cy = height / 2f
        val stroke = (size * 0.07f).coerceAtLeast(3f)
        val a = (opacity * 255).toInt()
        line.color = Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
        line.strokeWidth = stroke
        outline.color = Color.argb((a * 0.7f).toInt(), 0, 0, 0)
        outline.strokeWidth = stroke + 3f
        fill.color = line.color
        fillOutline.color = outline.color

        val r = size / 2f - stroke
        val gap = r * 0.32f
        val cross = style == 0 || style == 1
        val dot = style == 0 || style == 2 || style == 4
        val circle = style == 3 || style == 4

        if (cross) {
            for (p in listOf(outline, line)) {
                canvas.drawLine(cx - r, cy, cx - gap, cy, p)
                canvas.drawLine(cx + gap, cy, cx + r, cy, p)
                canvas.drawLine(cx, cy - r, cx, cy - gap, p)
                canvas.drawLine(cx, cy + gap, cx, cy + r, p)
            }
        }
        if (circle) {
            canvas.drawCircle(cx, cy, r * 0.72f, outline)
            canvas.drawCircle(cx, cy, r * 0.72f, line)
        }
        if (dot) {
            val dr = if (style == 2) stroke * 1.4f else stroke * 0.9f
            canvas.drawCircle(cx, cy, dr + 1.5f, fillOutline)
            canvas.drawCircle(cx, cy, dr, fill)
        }
    }
}
