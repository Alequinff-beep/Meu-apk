package com.alequinff.gameturbo

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build

/** Canais e notificações do Game Turbo: progresso, tarefa concluída e alertas. */
object Notifs {

    const val CH_PROGRESS = "tasks_progress"
    const val CH_DONE = "tasks_done"
    const val CH_ALERTS = "alerts"
    const val ID_PROGRESS = 5001
    private const val ID_ALERT = 5002
    private var nextId = 5100

    fun canPost(c: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED

    fun ensureChannels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_PROGRESS, "Tarefas em andamento", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Mostra o progresso de análises, limpezas e otimizações"
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_DONE, "Tarefas concluídas", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Avisa quando uma tarefa termina"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERTS, "Alertas durante o jogo", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Avisa se o celular esquentar durante a partida"
                setBypassDnd(true)
            }
        )
    }

    private fun openApp(c: Context, tab: Int): PendingIntent =
        PendingIntent.getActivity(
            c, 100 + tab,
            Intent(c, MainActivity::class.java)
                .putExtra("openTab", tab)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    /** Notificação fixa enquanto uma tarefa roda. max = 0 mostra a barra animada. */
    fun progress(c: Context, title: String, text: String, value: Int, max: Int, tab: Int): Notification {
        ensureChannels(c)
        val stop = PendingIntent.getService(
            c, 1,
            Intent(c, TaskService::class.java).setAction(TaskService.ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Builder(c, CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_tile)
            .setColor(GameMode.accent(c))
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setProgress(max, value, max <= 0)
            .setContentIntent(openApp(c, tab))
            .addAction(Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_tile), "Parar", stop).build())
            .build()
    }

    fun updateProgress(c: Context, title: String, text: String, value: Int, max: Int, tab: Int) {
        if (!canPost(c)) return
        c.getSystemService(NotificationManager::class.java).notify(ID_PROGRESS, progress(c, title, text, value, max, tab))
    }

    /** Aviso de tarefa concluída. Não aparece se o app estiver aberto na tela (lá o resultado já é mostrado). */
    fun done(c: Context, title: String, text: String, tab: Int, force: Boolean = false) {
        if (!force && (Tasks.appVisible || !GameMode.prefs(c).getBoolean("notifyDone", true))) return
        if (!canPost(c)) return
        ensureChannels(c)
        val n = Notification.Builder(c, CH_DONE)
            .setSmallIcon(R.drawable.ic_tile)
            .setColor(GameMode.accent(c))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(openApp(c, tab))
            .setAutoCancel(true)
            .build()
        c.getSystemService(NotificationManager::class.java).notify(nextId++, n)
    }

    fun alert(c: Context, title: String, text: String) {
        if (!canPost(c)) return
        ensureChannels(c)
        val n = Notification.Builder(c, CH_ALERTS)
            .setSmallIcon(R.drawable.ic_tile)
            .setColor(android.graphics.Color.parseColor("#F87171"))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setTimeoutAfter(5L * 60 * 1000)
            .build()
        c.getSystemService(NotificationManager::class.java).notify(ID_ALERT, n)
    }
}
