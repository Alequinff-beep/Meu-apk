package com.alequinff.gameturbo

import android.app.ActivityManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.text.format.Formatter
import android.widget.RemoteViews

/** Widget da tela inicial: números do celular, Otimizar e Modo Jogo. */
class TurboWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = build(context)
        ids.forEach { manager.updateAppWidget(it, views) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE) {
            if (GameMode.hasAccess(context)) GameMode.set(context, !GameMode.isOn(context))
            refreshAll(context)
        }
    }

    companion object {
        const val ACTION_TOGGLE = "com.alequinff.gameturbo.WIDGET_TOGGLE"

        fun refreshAll(c: Context) {
            try {
                val m = AppWidgetManager.getInstance(c) ?: return
                val ids = m.getAppWidgetIds(ComponentName(c, TurboWidget::class.java))
                if (ids.isEmpty()) return
                val views = build(c)
                ids.forEach { m.updateAppWidget(it, views) }
            } catch (e: Exception) {
                // widget não adicionado
            }
        }

        fun build(c: Context): RemoteViews {
            val v = RemoteViews(c.packageName, R.layout.widget_turbo)

            val am = c.getSystemService(ActivityManager::class.java)
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            val ramPct = if (mi.totalMem > 0) ((mi.totalMem - mi.availMem) * 100 / mi.totalMem).toInt() else 0
            v.setTextViewText(R.id.w_ram, "$ramPct%")

            val st = StatFs(Environment.getDataDirectory().path)
            v.setTextViewText(R.id.w_free, Formatter.formatShortFileSize(c, st.availableBytes))

            val b = c.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (b != null) {
                val level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                val pct = if (level >= 0 && scale > 0) level * 100 / scale else 0
                val temp = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
                v.setTextViewText(R.id.w_bat, "$pct%")
                v.setTextViewText(R.id.w_temp, String.format("%.1f °C", temp))
                v.setTextColor(
                    R.id.w_temp,
                    Color.parseColor(
                        when {
                            temp >= 42f -> "#F87171"
                            temp >= 38f -> "#FBBF24"
                            else -> "#F4F4F5"
                        }
                    )
                )
            }

            val on = GameMode.isOn(c)
            v.setTextViewText(R.id.w_mode, if (on) "Modo Jogo ligado" else "Modo Jogo")
            v.setInt(R.id.w_mode, "setBackgroundResource", if (on) R.drawable.widget_btn_on else R.drawable.widget_btn)
            v.setTextColor(R.id.w_mode, Color.parseColor(if (on) "#0A0A0B" else "#F4F4F5"))

            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            val open = PendingIntent.getActivity(
                c, 10,
                Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                flags
            )
            val optimize = PendingIntent.getActivity(
                c, 11,
                Intent(c, MainActivity::class.java)
                    .putExtra("quickOptimize", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                flags
            )
            val toggle = if (GameMode.hasAccess(c)) {
                PendingIntent.getBroadcast(
                    c, 12,
                    Intent(c, TurboWidget::class.java).setAction(ACTION_TOGGLE),
                    flags
                )
            } else {
                open
            }
            v.setOnClickPendingIntent(R.id.w_root, open)
            v.setOnClickPendingIntent(R.id.w_opt, optimize)
            v.setOnClickPendingIntent(R.id.w_mode, toggle)
            return v
        }
    }
}
