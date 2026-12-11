package com.alequinff.gameturbo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Medidor em arco de 270° com ponteiro, valor grande e detalhe no centro. */
class GaugeView(context: Context) : View(context) {

    private var value = 0f
    private var main = ""
    private var sub = ""
    var accent: Int = Color.parseColor("#F28C28")
    var track: Int = Color.parseColor("#2E2F36")

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = Color.parseColor("#F4F4F5")
        typeface = Typeface.DEFAULT_BOLD
    }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = Color.parseColor("#8B8B94")
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val oval = RectF()

    fun set(v: Float, mainText: String, subText: String, color: Int) {
        value = v.coerceIn(0f, 1f)
        main = mainText
        sub = subText
        accent = color
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        if (size <= 0f) return
        val cx = width / 2f
        val cy = height / 2f
        val stroke = size * 0.075f
        val outer = size / 2f - 2f
        val r = outer - stroke * 1.2f

        ringPaint.strokeWidth = 2f
        ringPaint.color = Color.argb(70, Color.red(accent), Color.green(accent), Color.blue(accent))
        canvas.drawCircle(cx, cy, outer, ringPaint)

        oval.set(cx - r, cy - r, cx + r, cy + r)
        arcPaint.strokeWidth = stroke
        arcPaint.color = track
        canvas.drawArc(oval, 135f, 270f, false, arcPaint)
        if (value > 0f) {
            arcPaint.color = accent
            canvas.drawArc(oval, 135f, 270f * value, false, arcPaint)
        }
        val angle = Math.toRadians((135.0 + 270.0 * value))
        val kx = cx + r * cos(angle).toFloat()
        val ky = cy + r * sin(angle).toFloat()
        dotPaint.color = accent
        canvas.drawCircle(kx, ky, stroke * 0.62f, dotPaint)
        dotPaint.color = Color.WHITE
        canvas.drawCircle(kx, ky, stroke * 0.36f, dotPaint)

        mainPaint.textSize = size * 0.19f
        subPaint.textSize = size * 0.075f
        canvas.drawText(main, cx, cy + mainPaint.textSize * 0.25f, mainPaint)
        canvas.drawText(sub, cx, cy + mainPaint.textSize * 0.25f + subPaint.textSize * 1.6f, subPaint)
    }
}
