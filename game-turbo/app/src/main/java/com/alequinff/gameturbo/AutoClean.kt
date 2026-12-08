package com.alequinff.gameturbo

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import org.json.JSONArray
import org.json.JSONObject

/** Limpeza automática em segundo plano (JobScheduler). */
object AutoClean {

    private const val JOB_ID = 4101
    private const val NOTIF_ID = 4102
    private const val CHANNEL = "auto_clean"

    private fun prefs(c: Context) = GameMode.prefs(c)

    fun intervalDays(c: Context): Int = when (prefs(c).getInt("autoFreq", 0)) {
        0 -> 1
        1 -> 3
        else -> 7
    }

    fun schedule(c: Context) {
        val js = c.getSystemService(JobScheduler::class.java)
        val ms = intervalDays(c) * 24L * 3600L * 1000L
        val info = JobInfo.Builder(JOB_ID, ComponentName(c, AutoCleanJob::class.java))
            .setPeriodic(ms)
            .setRequiresBatteryNotLow(true)
            .setPersisted(true)
            .build()
        try {
            js.schedule(info)
        } catch (e: Exception) {
            // agendamento recusado
        }
    }

    fun cancel(c: Context) {
        c.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
    }

    fun totalFreed(c: Context): Long = prefs(c).getLong("totalFreed", 0L)

    fun addFreed(c: Context, bytes: Long, label: String = "Limpeza") {
        if (bytes <= 0) return
        val p = prefs(c)
        p.edit().putLong("totalFreed", p.getLong("totalFreed", 0L) + bytes).apply()
        logHistory(c, label, bytes)
    }

    @Synchronized
    private fun logHistory(c: Context, label: String, bytes: Long) {
        val p = prefs(c)
        val old = try {
            JSONArray(p.getString("history", "[]"))
        } catch (e: Exception) {
            JSONArray()
        }
        val out = JSONArray()
        out.put(JSONObject().put("t", System.currentTimeMillis()).put("l", label).put("b", bytes))
        for (i in 0 until minOf(old.length(), 49)) out.put(old.get(i))
        p.edit().putString("history", out.toString()).apply()
    }

    /** Data, tipo e bytes de cada limpeza, da mais nova para a mais antiga. */
    fun history(c: Context): List<Triple<Long, String, Long>> {
        val arr = try {
            JSONArray(prefs(c).getString("history", "[]"))
        } catch (e: Exception) {
            return emptyList()
        }
        val out = ArrayList<Triple<Long, String, Long>>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(Triple(o.optLong("t"), o.optString("l"), o.optLong("b")))
        }
        return out
    }

    /** Limpa só o que é seguro apagar sem perguntar. */
    fun run(c: Context): Long {
        var freed = Junk.cleanOwnCache(c)
        if (Junk.hasFilesAccess()) {
            val includeApks = prefs(c).getBoolean("autoApks", true)
            val cats = Junk.scan(c).filter { it.autoSafe || (includeApks && it.id == "apks") }
            freed += Junk.clean(c, cats)
        }
        addFreed(c, freed, "Limpeza automática")
        prefs(c).edit()
            .putLong("lastAuto", System.currentTimeMillis())
            .putLong("lastAutoBytes", freed)
            .apply()
        return freed
    }

    fun notify(c: Context, freed: Long) {
        if (Build.VERSION.SDK_INT >= 33 &&
            c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Limpeza automática", NotificationManager.IMPORTANCE_LOW)
        )
        val cache = try {
            Junk.appCaches(c).sumOf { it.cache }
        } catch (e: Exception) {
            0L
        }
        var text = "${Formatter.formatShortFileSize(c, freed)} liberados em segundo plano."
        if (cache > 100L * 1024 * 1024) {
            text += " Há ${Formatter.formatShortFileSize(c, cache)} em cache de apps: toque para limpar."
        }
        val open = Intent(c, MainActivity::class.java)
            .putExtra("openClean", true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(
            c, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle("Limpeza automática concluída")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIF_ID, n)
    }
}

class AutoCleanJob : JobService() {

    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        Thread {
            try {
                val freed = AutoClean.run(app)
                AutoClean.notify(app, freed)
            } catch (e: Exception) {
                // tenta de novo no próximo ciclo
            } finally {
                jobFinished(params, false)
            }
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}
