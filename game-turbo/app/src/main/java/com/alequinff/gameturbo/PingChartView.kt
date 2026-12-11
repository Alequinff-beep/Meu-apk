package com.alequinff.gameturbo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

/** Gráfico pequeno com os últimos pings de uma rede. */
class PingChartView(context: Context) : View(context) {

    private val samples = ArrayList<Float>()
    private var lineColor = Color.parseColor("#4ADE80")
    private var offline = true

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#17181C") }
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = Color.parseColor("#26272D")
        pathEffect = DashPathEffect(floatArrayOf(10f, 10f), 0f)
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()
    private val area = Path()

    /** [ms] nulo = sem resposta. */
    fun push(ms: Long?, color: Int) {
        lineColor = color
        offline = ms == null && samples.isEmpty()
        samples.add((ms ?: 0L).toFloat())
        while (samples.size > 30) samples.removeAt(0)
        invalidate()
    }

    fun setOffline() {
        samples.clear()
        offline = true
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, h * 0.18f, h * 0.18f, bg)
        for (i in 1..3) {
            val y = h * i / 4f
            canvas.drawLine(12f, y, w - 12f, y, grid)
        }
        val pad = h * 0.18f
        if (offline || samples.size < 2) {
            line.color = Color.parseColor("#8B8B94")
            val y = h - pad
            canvas.drawLine(pad, y, w - pad, y, line)
            dot.color = Color.parseColor("#8B8B94")
            canvas.drawCircle(w - pad, y, 9f, dot)
            dot.color = Color.parseColor("#17181C")
            canvas.drawCircle(w - pad, y, 4f, dot)
            return
        }
        val maxV = maxOf(100f, (samples.maxOrNull() ?: 0f) * 1.2f)
        val stepX = (w - pad * 2) / (30 - 1)
        val startX = w - pad - stepX * (samples.size - 1)
        path.reset()
        area.reset()
        var lastX = 0f
        var lastY = 0f
        samples.forEachIndexed { i, v ->
            val x = startX + stepX * i
            val y = h - pad - (v / maxV) * (h - pad * 2)
            if (i == 0) {
                path.moveTo(x, y)
                area.moveTo(x, h)
                area.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                area.lineTo(x, y)
            }
            lastX = x
            lastY = y
        }
        area.lineTo(lastX, h)
        area.close()
        fill.shader = LinearGradient(
            0f, 0f, 0f, h,
            Color.argb(90, Color.red(lineColor), Color.green(lineColor), Color.blue(lineColor)),
            Color.argb(0, Color.red(lineColor), Color.green(lineColor), Color.blue(lineColor)),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(area, fill)
        line.color = lineColor
        canvas.drawPath(path, line)
        dot.color = lineColor
        canvas.drawCircle(lastX, lastY, 10f, dot)
        dot.color = Color.parseColor("#17181C")
        canvas.drawCircle(lastX, lastY, 5f, dot)
    }
}
