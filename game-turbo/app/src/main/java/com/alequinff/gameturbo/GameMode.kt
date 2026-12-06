package com.alequinff.gameturbo

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.service.quicksettings.TileService

/** Lógica do Modo Jogo, compartilhada pelo app, pelo bloco do painel rápido e pelos atalhos. */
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

    /** Liga ou desliga. Retorna false se não houver permissão ou o sistema recusar. */
    fun set(c: Context, on: Boolean): Boolean {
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
                nm.setInterruptionFilter(filter(c))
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
        try {
            nm(c).setInterruptionFilter(filter(c))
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
    }
}
