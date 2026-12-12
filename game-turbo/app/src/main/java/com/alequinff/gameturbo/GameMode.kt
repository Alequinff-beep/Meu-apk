package com.alequinff.gameturbo

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import android.provider.Settings
import android.text.format.Formatter
import org.json.JSONArray
import org.json.JSONObject
import android.service.quicksettings.TileService

/** Lógica do Modo Jogo e dos perfis por jogo, compartilhada pelo app, pelo bloco, pelos atalhos e pelo Assistente. */
object GameMode {

    fun prefs(c: Context): SharedPreferences = c.getSharedPreferences("turbo", Context.MODE_PRIVATE)

    private fun nm(c: Context): NotificationManager = c.getSystemService(NotificationManager::class.java)

    fun hasAccess(c: Context): Boolean = nm(c).isNotificationPolicyAccessGranted

    fun isOn(c: Context): Boolean = prefs(c).getBoolean("gameMode", false)

    fun autoMode(c: Context): Boolean = prefs(c).getBoolean("autoMode", true)

    fun startedAt(c: Context): Long = prefs(c).getLong("gameStart", System.currentTimeMillis())

    private fun filter(c: Context): Int =
        if (prefs(c).getBoolean("strict", false)) NotificationManager.INTERRUPTION_FILTER_ALARMS
        else NotificationManager.INTERRUPTION_FILTER_PRIORITY

    /** Liga ou desliga com o filtro padrão. Retorna false se não houver permissão ou o sistema recusar. */
    fun set(c: Context, on: Boolean): Boolean = setWith(c, on, filter(c))

    private fun setWith(c: Context, on: Boolean, interruption: Int): Boolean {
        if (!hasAccess(c)) return false
        val nm = nm(c)
        val p = prefs(c)
        try {
            if (on) {
                if (!isOn(c)) {
                    p.edit()
                        .putInt("prevFilter", nm.currentInterruptionFilter)
                        .putLong("gameStart", System.currentTimeMillis())
                        .apply()
                }
                nm.setInterruptionFilter(interruption)
            } else {
                val prev = p.getInt("prevFilter", NotificationManager.INTERRUPTION_FILTER_ALL)
                nm.setInterruptionFilter(if (prev in 1..4) prev else NotificationManager.INTERRUPTION_FILTER_ALL)
            }
        } catch (e: Exception) {
            return false
        }
        p.edit().putBoolean("gameMode", on).apply()
        refreshTile(c)
        return true
    }

    /** Reaplica o filtro quando a opção "Bloquear chamadas" muda com o modo ligado. */
    fun reapply(c: Context) {
        if (!isOn(c) || !hasAccess(c)) return
        val pkg = prefs(c).getString("sessionPkg", null)
        try {
            nm(c).setInterruptionFilter(filterFor(c, pkg))
        } catch (e: Exception) {
            // ignorado
        }
    }

    /** Se o usuário desligou o Não Perturbe por fora, o estado acompanha. */
    fun sync(c: Context) {
        if (isOn(c) && nm(c).currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL) {
            prefs(c).edit().putBoolean("gameMode", false).apply()
            refreshTile(c)
        }
    }

    fun markPlayed(c: Context, pkg: String) {
        val p = prefs(c)
        p.edit()
            .putLong("last_$pkg", System.currentTimeMillis())
            .putInt("plays_$pkg", p.getInt("plays_$pkg", 0) + 1)
            .putInt("playsTotal", p.getInt("playsTotal", 0) + 1)
            .apply()
    }

    fun refreshTile(c: Context) {
        try {
            TileService.requestListeningState(c, ComponentName(c, GameTileService::class.java))
        } catch (e: Exception) {
            // bloco não adicionado
        }
        TurboWidget.refreshAll(c)
    }

    // ------------------------------------------------------------------
    // Cor de destaque
    // ------------------------------------------------------------------

    val ACCENTS = listOf("#8B5CF6", "#C084FC", "#F28C28", "#60A5FA", "#4ADE80", "#F472B6", "#22D3EE")
    val ACCENT_NAMES = listOf("Roxo", "Lavanda", "Laranja", "Azul", "Verde", "Rosa", "Ciano")

    fun accentHex(c: Context): String = prefs(c).getString("accentHex", null) ?: ACCENTS[0]

    fun accent(c: Context): Int = try {
        Color.parseColor(accentHex(c))
    } catch (e: Exception) {
        Color.parseColor(ACCENTS[0])
    }

    // ------------------------------------------------------------------
    // Jogos e perfis
    // ------------------------------------------------------------------

    private val categoryCache = HashMap<String, Boolean>()

    @Suppress("DEPRECATION")
    fun isGame(c: Context, pkg: String): Boolean {
        val p = prefs(c)
        if (pkg in (p.getStringSet("favs", emptySet()) ?: emptySet())) return true
        if (pkg in (p.getStringSet("notGames", emptySet()) ?: emptySet())) return false
        return categoryCache.getOrPut(pkg) {
            try {
                val ai = c.packageManager.getApplicationInfo(pkg, 0)
                ai.category == ApplicationInfo.CATEGORY_GAME || (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0
            } catch (e: Exception) {
                false
            }
        }
    }

    /** 0 padrão, 1 só notificações, 2 tudo (bloqueia chamadas), 3 não ligar. */
    fun profDnd(c: Context, pkg: String): Int = prefs(c).getInt("pDnd_$pkg", 0)

    /** 0 padrão, 1 sim, 2 não. */
    fun profHib(c: Context, pkg: String): Int = prefs(c).getInt("pHib_$pkg", 0)

    /** 0 manter, 1 50%, 2 75%, 3 100%. */
    fun profVol(c: Context, pkg: String): Int = prefs(c).getInt("pVol_$pkg", 0)

    /** 0 manter, 1 75%, 2 100%. */
    fun profBright(c: Context, pkg: String): Int = prefs(c).getInt("pBright_$pkg", 0)

    private fun applyBrightness(c: Context, pkg: String) {
        val level = profBright(c, pkg)
        if (level == 0 || !Settings.System.canWrite(c)) return
        val cr = c.contentResolver
        val p = prefs(c)
        try {
            if (!p.contains("prevBright")) {
                p.edit()
                    .putInt("prevBright", Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS))
                    .putInt("prevBrightMode", Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE))
                    .apply()
            }
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, if (level == 1) 191 else 255)
        } catch (e: Exception) {
            // sem permissão
        }
    }

    private fun restoreBrightness(c: Context) {
        val p = prefs(c)
        if (!p.contains("prevBright")) return
        try {
            if (Settings.System.canWrite(c)) {
                val cr = c.contentResolver
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, p.getInt("prevBright", 128))
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, p.getInt("prevBrightMode", 1))
            }
        } catch (e: Exception) {
            // sem permissão
        }
        p.edit().remove("prevBright").remove("prevBrightMode").apply()
    }

    // ------------------------------------------------------------------
    // Relatório de partidas
    // ------------------------------------------------------------------

    fun batteryPct(c: Context): Int {
        val b = c.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return -1
        val level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        return if (level >= 0 && scale > 0) level * 100 / scale else -1
    }

    fun batteryTemp(c: Context): Float {
        val b = c.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return 0f
        return b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
    }

    /** Uma amostra da partida em andamento (a cada 30 s, pelo Assistente). */
    @Synchronized
    fun recordSample(c: Context, temp: Float, ping: Long?) {
        val p = prefs(c)
        if (p.getString("sessionPkg", null) == null) return
        val arr = try {
            JSONArray(p.getString("sessSamples", "[]"))
        } catch (e: Exception) {
            JSONArray()
        }
        if (arr.length() >= 480) return
        arr.put(JSONObject().put("t", temp.toDouble()).put("p", ping ?: -1L))
        p.edit().putString("sessSamples", arr.toString()).apply()
    }

    @Synchronized
    private fun saveSession(c: Context, pkg: String, start: Long) {
        val p = prefs(c)
        val dur = System.currentTimeMillis() - start
        val samples = try {
            JSONArray(p.getString("sessSamples", "[]"))
        } catch (e: Exception) {
            JSONArray()
        }
        p.edit().remove("sessSamples").apply()
        if (dur < 2 * 60 * 1000) return

        val temps = ArrayList<Double>()
        val pings = ArrayList<Long>()
        for (i in 0 until samples.length()) {
            val o = samples.optJSONObject(i) ?: continue
            temps.add(o.optDouble("t"))
            val pg = o.optLong("p", -1L)
            if (pg >= 0) pings.add(pg)
        }
        temps.add(batteryTemp(c).toDouble())
        val bat0 = p.getInt("sessBat0", -1)
        val bat1 = batteryPct(c)
        val label = try {
            c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg
        }
        val tMax = temps.maxOrNull() ?: 0.0
        val tAvg = if (temps.isEmpty()) 0.0 else temps.average()
        val pAvg = if (pings.isEmpty()) -1L else pings.average().toLong()
        val pMax = pings.maxOrNull() ?: -1L
        val o = JSONObject()
            .put("pkg", pkg).put("label", label).put("start", start).put("dur", dur)
            .put("bat0", bat0).put("bat1", bat1)
            .put("tMax", tMax).put("tAvg", tAvg)
            .put("pAvg", pAvg).put("pMax", pMax)
        val old = try {
            JSONArray(p.getString("sessions", "[]"))
        } catch (e: Exception) {
            JSONArray()
        }
        val out = JSONArray().put(o)
        for (i in 0 until minOf(old.length(), 59)) out.put(old.get(i))
        p.edit().putString("sessions", out.toString()).apply()

        if (!p.getBoolean("sessionReport", true)) return
        val mins = dur / 60000
        val parts = mutableListOf("$mins min")
        if (bat0 >= 0 && bat1 >= 0) parts.add("bateria ${if (bat1 <= bat0) "-${bat0 - bat1}" else "+${bat1 - bat0}"}%")
        parts.add(String.format("máx %.0f °C", tMax))
        if (pAvg >= 0) parts.add("ping médio $pAvg ms")
        Notifs.done(c, "Resumo da partida: $label", parts.joinToString(" · "), 1, force = true)
    }

    fun sessions(c: Context): List<JSONObject> {
        val arr = try {
            JSONArray(prefs(c).getString("sessions", "[]"))
        } catch (e: Exception) {
            return emptyList()
        }
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }

    fun shouldHibernate(c: Context, pkg: String): Boolean = when (profHib(c, pkg)) {
        1 -> true
        2 -> false
        else -> prefs(c).getBoolean("hibOnLaunch", false)
    }

    private fun filterFor(c: Context, pkg: String?): Int = when (if (pkg != null) profDnd(c, pkg) else 0) {
        1 -> NotificationManager.INTERRUPTION_FILTER_PRIORITY
        2 -> NotificationManager.INTERRUPTION_FILTER_ALARMS
        else -> filter(c)
    }

    fun playTime(c: Context, pkg: String): Long = prefs(c).getLong("time_$pkg", 0L)

    /** Começa uma sessão de jogo com o perfil do jogo. Retorna true se o Modo Jogo ficou ligado. */
    fun enterGame(c: Context, pkg: String): Boolean {
        val p = prefs(c)
        if (p.getString("sessionPkg", null) == pkg) return isOn(c)
        if (p.getString("sessionPkg", null) != null) exitGame(c)

        val vol = profVol(c, pkg)
        if (vol > 0) {
            try {
                val am = c.getSystemService(AudioManager::class.java)
                if (!p.contains("prevVol")) p.edit().putInt("prevVol", am.getStreamVolume(AudioManager.STREAM_MUSIC)).apply()
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val pct = when (vol) {
                    1 -> 50
                    2 -> 75
                    else -> 100
                }
                am.setStreamVolume(AudioManager.STREAM_MUSIC, max * pct / 100, 0)
            } catch (e: Exception) {
                // volume não alterado
            }
        }

        applyBrightness(c, pkg)

        val wasOn = isOn(c)
        p.edit()
            .putString("sessionPkg", pkg)
            .putLong("sessionStart", System.currentTimeMillis())
            .putInt("sessBat0", batteryPct(c))
            .putString("sessSamples", "[]")
            .apply()
        if (profDnd(c, pkg) == 3) {
            p.edit().putBoolean("sessionTurnedOn", false).apply()
            return false
        }
        val ok = setWith(c, true, filterFor(c, pkg))
        p.edit().putBoolean("sessionTurnedOn", ok && !wasOn).apply()
        return ok
    }

    /** Encerra a sessão: soma o tempo jogado, volta o volume e desliga o modo se foi a sessão que ligou. */
    fun exitGame(c: Context) {
        val p = prefs(c)
        val pkg = p.getString("sessionPkg", null) ?: return
        val start = p.getLong("sessionStart", 0L)
        val e = p.edit()
        if (start > 0) e.putLong("time_$pkg", p.getLong("time_$pkg", 0L) + (System.currentTimeMillis() - start))
        if (p.contains("prevVol")) {
            try {
                c.getSystemService(AudioManager::class.java)
                    .setStreamVolume(AudioManager.STREAM_MUSIC, p.getInt("prevVol", 0), 0)
            } catch (ex: Exception) {
                // volume não alterado
            }
            e.remove("prevVol")
        }
        val turnedOn = p.getBoolean("sessionTurnedOn", false)
        e.remove("sessionPkg").remove("sessionStart").remove("sessionTurnedOn").apply()
        restoreBrightness(c)
        if (start > 0) saveSession(c, pkg, start)
        if (turnedOn && isOn(c)) set(c, false)
    }
}
