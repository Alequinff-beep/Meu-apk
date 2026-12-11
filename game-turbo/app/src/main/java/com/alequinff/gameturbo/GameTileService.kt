package com.alequinff.gameturbo

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Bloco "Modo Jogo" no painel rápido do Android. */
class GameTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        GameMode.sync(this)
        update()
    }

    override fun onClick() {
        super.onClick()
        if (!GameMode.hasAccess(this)) {
            openAndCollapse(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            return
        }
        GameMode.set(this, !GameMode.isOn(this))
        update()
    }

    @Suppress("DEPRECATION")
    private fun openAndCollapse(intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                val pi = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
                startActivityAndCollapse(pi)
            } else {
                startActivityAndCollapse(intent)
            }
        } catch (e: Exception) {
            // sem tela de configurações
        }
    }

    private fun update() {
        val tile = qsTile ?: return
        val on = GameMode.isOn(this)
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Modo Jogo"
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = when {
                !GameMode.hasAccess(this) -> "Toque para permitir"
                on -> "Ligado"
                else -> "Desligado"
            }
        }
        tile.updateTile()
    }
}
