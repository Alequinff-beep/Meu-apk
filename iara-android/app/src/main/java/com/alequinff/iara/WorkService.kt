package com.alequinff.iara

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager

/**
 * Mantém a Iara viva enquanto ela pensa/escreve, mesmo com o app minimizado
 * ou a tela apagada. Mostra "Iara está pensando…" na barra, com botão Parar.
 */
class WorkService : Service() {

    companion object {
        const val CH_WORK = "iara_work"
        const val CH_DONE = "iara_done"
        const val ID_WORK = 7001
        const val ACTION_START = "iara.START"
        const val ACTION_UPDATE = "iara.UPDATE"
        const val ACTION_STOP_WORK = "iara.STOP_WORK"
        const val ACTION_CANCEL = "iara.CANCEL"

        @Volatile var running = false
        /** Chamado quando a pessoa toca em "Parar" na notificação. */
        @Volatile var onCancel: (() -> Unit)? = null

        fun channels(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CH_WORK, "Iara trabalhando", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Aparece enquanto a Iara pensa em segundo plano"
                    setShowBadge(false)
                }
            )
            nm.createNotificationChannel(
                NotificationChannel(CH_DONE, "Respostas prontas", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Avisa quando a Iara termina uma resposta ou um código"
                    enableVibration(true)
                }
            )
        }

        fun openAppIntent(ctx: Context, chat: String?): PendingIntent {
            val i = Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                if (!chat.isNullOrBlank()) putExtra("chat", chat)
            }
            return PendingIntent.getActivity(
                ctx, (chat ?: "").hashCode(), i,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }

    private var title = "Iara está pensando…"
    private var text = "Você pode sair do app, eu aviso quando terminar."
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                onCancel?.invoke()
                finish()
                return START_NOT_STICKY
            }
            ACTION_STOP_WORK -> {
                finish()
                return START_NOT_STICKY
            }
            else -> {
                intent?.getStringExtra("title")?.let { title = it }
                intent?.getStringExtra("text")?.let { text = it }
            }
        }
        channels(this)
        val n = build()
        if (!running) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(ID_WORK, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(ID_WORK, n)
            }
            running = true
            holdWake()
        } else {
            getSystemService(NotificationManager::class.java).notify(ID_WORK, n)
        }
        return START_NOT_STICKY
    }

    private fun build(): Notification {
        val cancel = PendingIntent.getService(
            this, 1, Intent(this, WorkService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CH_WORK)
            .setSmallIcon(R.drawable.ic_stat_iara)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(0, 0, true)
            .setContentIntent(openAppIntent(this, null))
            .addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, "Parar", cancel).build())
            .build()
    }

    /** Impede o celular de "dormir" a internet com a tela apagada (no máximo 15 min). */
    private fun holdWake() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Iara:work").apply {
                setReferenceCounted(false)
                acquire(15 * 60 * 1000L)
            }
        } catch (_: Exception) { }
    }

    private fun finish() {
        running = false
        try { wake?.let { if (it.isHeld) it.release() } } catch (_: Exception) { }
        wake = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onTimeout(startId: Int) {
        // Android 15+: limite de tempo do serviço. Encerra sem travar o app.
        finish()
    }

    override fun onDestroy() {
        running = false
        try { wake?.let { if (it.isHeld) it.release() } } catch (_: Exception) { }
        super.onDestroy()
    }
}
