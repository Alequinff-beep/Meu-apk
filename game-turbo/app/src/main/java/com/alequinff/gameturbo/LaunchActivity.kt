package com.alequinff.gameturbo

import android.app.Activity
import android.os.Bundle
import android.widget.Toast

/** Abre um jogo a partir de um atalho da tela inicial, já com o Modo Jogo. */
class LaunchActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pkg = intent.getStringExtra("pkg")
        val launch = if (pkg != null) packageManager.getLaunchIntentForPackage(pkg) else null
        if (pkg == null || launch == null) {
            Toast.makeText(this, "Esse jogo não está mais instalado.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        GameMode.markPlayed(this, pkg)
        if (GameMode.autoMode(this) && GameMode.set(this, true)) {
            Toast.makeText(this, "Modo Jogo ativado", Toast.LENGTH_SHORT).show()
        }
        if (GameMode.prefs(this).getBoolean("hibOnLaunch", false) && CleanerService.isEnabled(this)) {
            val steps = CleanerService.hibernateSteps(this, pkg)
            if (steps.isNotEmpty() && CleanerService.start(steps, emptyMap(), 0L, launch)) {
                finish()
                return
            }
        }
        startActivity(launch)
        finish()
    }
}
