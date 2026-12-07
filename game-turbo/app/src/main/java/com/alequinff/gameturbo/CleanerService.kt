package com.alequinff.gameturbo

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/**
 * Assistente de limpeza: usa a Acessibilidade para abrir a tela de cada app
 * e tocar em "Limpar cache" ou "Forçar parada", como o CCleaner faz.
 * Só age quando o usuário manda; fora disso, ignora tudo.
 */
class CleanerService : AccessibilityService() {

    data class Step(val mode: Int, val pkg: String, val label: String)
    data class RunResult(val cacheCleared: Int, val stopped: Int, val freed: Long, val cancelled: Boolean)

    companion object {
        const val MODE_CACHE = 0
        const val MODE_STOP = 1

        @Volatile
        var instance: CleanerService? = null
            private set

        @Volatile
        private var result: RunResult? = null

        private val STORAGE = listOf(
            "Armazenamento e cache", "Armazenamento e memória cache", "Armazenamento", "Uso de armazenamento",
            "Storage & cache", "Storage and cache", "Storage", "Almacenamiento y caché", "Almacenamiento"
        )
        private val CLEAR_CACHE = listOf(
            "Limpar cache", "Limpar o cache", "Limpar memória cache", "Apagar cache", "Esvaziar cache",
            "Clear cache", "Borrar caché", "Borrar memoria caché", "Vaciar caché"
        )
        private val FORCE_STOP = listOf(
            "Forçar parada", "Forçar interrupção", "Forçar fechamento", "Forçar encerramento", "Forçar paragem",
            "Force stop", "Forzar detención", "Forzar cierre"
        )
        private val CONFIRM = listOf("OK", "Ok", "Sim", "Confirmar", "Aceitar")

        fun isEnabled(c: Context): Boolean {
            val enabled = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?: return false
            val me = ComponentName(c, CleanerService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }

        /** Começa uma sequência. [next] é aberto no fim (ex.: o jogo); se nulo, volta ao Game Turbo. */
        fun start(steps: List<Step>, estimates: Map<String, Long>, baseFreed: Long, next: Intent?): Boolean {
            val s = instance ?: return false
            if (steps.isEmpty() || s.running) return false
            s.handler.post { s.begin(steps, estimates, baseFreed, next) }
            return true
        }

        fun takeResult(): RunResult? {
            val r = result
            result = null
            return r
        }

        @Suppress("DEPRECATION")
        fun hibernateSteps(c: Context, exclude: String?): List<Step> {
            val list = GameMode.prefs(c).getStringSet("hibList", emptySet()) ?: emptySet()
            val pm = c.packageManager
            return list.filter { it != exclude }.mapNotNull { pkg ->
                try {
                    Step(MODE_STOP, pkg, pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString())
                } catch (e: Exception) {
                    null
                }
            }
        }
    }

    val handler = Handler(Looper.getMainLooper())

    private var running = false
    private var steps: List<Step> = emptyList()
    private var estimates: Map<String, Long> = emptyMap()
    private var baseFreed = 0L
    private var nextIntent: Intent? = null
    private var idx = 0
    private var phase = 0
    private var phaseStart = 0L
    private var scrolled = false
    private var okCache = 0
    private var okStop = 0
    private var freed = 0L

    private var overlay: View? = null
    private var overlayTitle: TextView? = null
    private var overlayText: TextView? = null
    private var overlayBar: ProgressBar? = null

    private val tick = object : Runnable {
        override fun run() {
            handler.removeCallbacks(this)
            if (!running) return
            try {
                step()
            } catch (e: Exception) {
                advance()
            }
            if (running) {
                handler.removeCallbacks(this)
                handler.postDelayed(this, 300)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // A limpeza é feita por consulta periódica; aqui só detectamos qual app está na frente.
        if (event == null || running) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        onForeground(pkg)
    }

    // ------------------------------------------------------------------
    // Detecção automática de jogos
    // ------------------------------------------------------------------

    private var foreground: String? = null

    private val exitCheck = Runnable {
        val f = foreground
        if (!running && f != null && !GameMode.isGame(this, f)) {
            if (GameMode.prefs(this).getString("sessionPkg", null) != null) GameMode.exitGame(this)
        }
    }

    private fun ignored(pkg: String): Boolean {
        if (pkg == "android" || pkg == "com.android.systemui") return true
        if (pkg.contains("permissioncontroller") || pkg.contains("packageinstaller")) return true
        if (pkg == "com.google.android.gms" || pkg.startsWith("com.google.android.play.games")) return true
        val ime = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: ""
        return ime.startsWith("$pkg/")
    }

    private fun onForeground(pkg: String) {
        val p = GameMode.prefs(this)
        if (!p.getBoolean("autoDetect", false) || ignored(pkg)) return
        foreground = pkg
        handler.removeCallbacks(exitCheck)
        val session = p.getString("sessionPkg", null)
        if (GameMode.isGame(this, pkg)) {
            if (session != pkg) {
                val on = GameMode.enterGame(this, pkg)
                if (on) {
                    try {
                        android.widget.Toast.makeText(this, "Modo Jogo ligado", android.widget.Toast.LENGTH_SHORT).show()
                    } catch (e: Exception) {
                        // sem aviso
                    }
                }
            }
        } else if (session != null) {
            handler.postDelayed(exitCheck, 4000)
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        if (running) finishRun(true)
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (running) finishRun(true)
        instance = null
        super.onDestroy()
    }

    // ------------------------------------------------------------------
    // Sequência
    // ------------------------------------------------------------------

    private fun begin(newSteps: List<Step>, est: Map<String, Long>, base: Long, next: Intent?) {
        steps = newSteps
        estimates = est
        baseFreed = base
        nextIntent = next
        idx = 0
        okCache = 0
        okStop = 0
        freed = 0L
        running = true
        showOverlay()
        openCurrent()
    }

    private fun openCurrent() {
        if (idx >= steps.size) {
            finishRun(false)
            return
        }
        val s = steps[idx]
        phase = 0
        phaseStart = System.currentTimeMillis()
        scrolled = false
        updateOverlay()
        val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${s.pkg}"))
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or
                    Intent.FLAG_ACTIVITY_NO_HISTORY or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
        try {
            startActivity(i)
        } catch (e: Exception) {
            idx++
            handler.post { openCurrent() }
            return
        }
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, 600)
    }

    private fun advance() {
        idx++
        openCurrent()
    }

    private fun nextPhase(p: Int) {
        phase = p
        phaseStart = System.currentTimeMillis()
        scrolled = false
    }

    private fun step() {
        if (idx >= steps.size) return
        val s = steps[idx]
        val elapsed = System.currentTimeMillis() - phaseStart
        if (elapsed < 550) return
        if (elapsed > 5500) {
            logFailure(s)
            advance()
            return
        }
        val root = targetRoot() ?: return

        if (s.mode == MODE_CACHE) {
            when (phase) {
                0 -> {
                    if (!pageIsFor(root, s) && elapsed < 2500) return
                    val n = findExact(root, STORAGE)
                    if (n != null && click(n)) nextPhase(1) else maybeScroll(root, elapsed)
                }
                1 -> {
                    val n = findExact(root, CLEAR_CACHE)
                    if (n == null) {
                        maybeScroll(root, elapsed)
                        return
                    }
                    if (!n.isEnabled) {
                        advance() // cache já está vazio
                        return
                    }
                    if (click(n)) {
                        okCache++
                        freed += estimates[s.pkg] ?: 0L
                        nextPhase(2)
                    }
                }
                else -> {
                    // Alguns aparelhos pedem confirmação. Só confirma se o diálogo falar de cache.
                    val ok = confirmButton(root, requireCache = true)
                    if (ok != null) {
                        click(ok)
                        advance()
                    } else if (elapsed > 1300) {
                        advance()
                    }
                }
            }
        } else {
            when (phase) {
                0 -> {
                    if (!pageIsFor(root, s) && elapsed < 2500) return
                    val n = findExact(root, FORCE_STOP)
                    if (n == null) {
                        maybeScroll(root, elapsed)
                        return
                    }
                    if (!n.isEnabled) {
                        advance() // já estava parado
                        return
                    }
                    if (click(n)) nextPhase(1)
                }
                else -> {
                    val ok = confirmButton(root, requireCache = false)
                    if (ok != null && click(ok)) {
                        okStop++
                        advance()
                    }
                }
            }
        }
    }

    private fun finishRun(cancelled: Boolean) {
        running = false
        handler.removeCallbacks(tick)
        hideOverlay()
        result = RunResult(okCache, okStop, baseFreed + freed, cancelled)
        AutoClean.addFreed(this, freed)
        val next = nextIntent
        nextIntent = null
        val target = if (!cancelled && next != null) {
            next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(this, MainActivity::class.java)
                .putExtra("showResult", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        try {
            startActivity(target)
        } catch (e: Exception) {
            // usuário volta manualmente
        }
    }

    // ------------------------------------------------------------------
    // Busca de botões na tela
    // ------------------------------------------------------------------

    private fun targetRoot(): AccessibilityNodeInfo? {
        try {
            for (w in windows) {
                if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
                val r = w.root ?: continue
                if (r.packageName?.toString() == packageName) continue
                return r
            }
        } catch (e: Exception) {
            // cai para a janela ativa
        }
        val r = rootInActiveWindow ?: return null
        return if (r.packageName?.toString() == packageName) null else r
    }

    private fun pageIsFor(root: AccessibilityNodeInfo, s: Step): Boolean =
        s.label.isNotBlank() && root.findAccessibilityNodeInfosByText(s.label).isNotEmpty()

    /** Só aceita textos idênticos, para nunca tocar em "Limpar dados" ou parecidos. */
    private fun findExact(root: AccessibilityNodeInfo, labels: List<String>): AccessibilityNodeInfo? {
        for (label in labels) {
            val nodes = root.findAccessibilityNodeInfosByText(label) ?: continue
            for (n in nodes) {
                val t = (n.text ?: n.contentDescription)?.toString()?.trim() ?: continue
                if (t.equals(label, ignoreCase = true)) return n
            }
        }
        return null
    }

    private fun confirmButton(root: AccessibilityNodeInfo, requireCache: Boolean): AccessibilityNodeInfo? {
        if (requireCache && root.findAccessibilityNodeInfosByText("cache").isNullOrEmpty()) return null
        val byId = root.findAccessibilityNodeInfosByViewId("android:id/button1")
        if (!byId.isNullOrEmpty()) return byId[0]
        if (root.findAccessibilityNodeInfosByViewId("android:id/button2").isNullOrEmpty() && !requireCache) {
            // Sem diálogo visível: tenta só "OK"
            return findExact(root, listOf("OK", "Ok"))
        }
        return findExact(root, if (requireCache) CONFIRM else CONFIRM + FORCE_STOP)
    }

    /** Guarda o que estava na tela quando um passo falhou, para ajustar a marca do aparelho. */
    private fun logFailure(s: Step) {
        try {
            val root = targetRoot()
            val texts = ArrayList<String>()
            if (root != null) collectTexts(root, texts, 0)
            val what = if (s.mode == MODE_CACHE) "limpar cache" else "forçar parada"
            val time = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
            val line = "[$time] $what · etapa ${phase + 1} · ${s.label} · tela: ${root?.packageName}\n" +
                "  Botões: ${texts.distinct().take(30).joinToString(" | ")}\n"
            val p = GameMode.prefs(this)
            val old = p.getString("a11yLog", "") ?: ""
            p.edit().putString("a11yLog", (old + line).takeLast(6000)).apply()
        } catch (e: Exception) {
            // sem registro
        }
    }

    private fun collectTexts(n: AccessibilityNodeInfo, out: MutableList<String>, depth: Int) {
        if (depth > 30 || out.size > 80) return
        val t = (n.text ?: n.contentDescription)?.toString()?.trim()
        if (!t.isNullOrEmpty() && t.length <= 40) out.add(t)
        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            collectTexts(c, out, depth + 1)
        }
    }

    private fun click(node: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = node
        var depth = 0
        while (cur != null && !cur.isClickable && depth < 6) {
            cur = cur.parent
            depth++
        }
        return cur?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    private fun maybeScroll(root: AccessibilityNodeInfo, elapsed: Long) {
        if (scrolled || elapsed < 1800) return
        scrolled = true
        findScrollable(root, 0)?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
    }

    private fun findScrollable(n: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (n.isScrollable) return n
        if (depth > 25) return null
        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            val found = findScrollable(c, depth + 1)
            if (found != null) return found
        }
        return null
    }

    // ------------------------------------------------------------------
    // Tela de progresso por cima de tudo
    // ------------------------------------------------------------------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun showOverlay() {
        hideOverlay()
        try {
            val wm = getSystemService(WindowManager::class.java)
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundColor(Color.parseColor("#F20A0A0B"))
                setPadding(dp(32), dp(32), dp(32), dp(32))
                isClickable = true
            }
            val title = TextView(this).apply {
                textSize = 26f
                setTextColor(Color.parseColor("#F4F4F5"))
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
            }
            val subtitle = TextView(this).apply {
                textSize = 15f
                setTextColor(Color.parseColor("#8B8B94"))
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, dp(24))
            }
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                progressTintList = ColorStateList.valueOf(Color.parseColor("#9B87F5"))
                progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#26262D"))
            }
            val cancel = TextView(this).apply {
                text = "Cancelar"
                textSize = 15f
                setTextColor(Color.parseColor("#F4F4F5"))
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
                    setStroke(dp(1), Color.parseColor("#3A3A42"))
                    cornerRadius = dp(12).toFloat()
                }
                setPadding(dp(28), dp(12), dp(28), dp(12))
                setOnClickListener { if (running) finishRun(true) }
            }
            box.addView(title)
            box.addView(subtitle)
            box.addView(bar, LinearLayout.LayoutParams(dp(220), dp(6)))
            box.addView(View(this), LinearLayout.LayoutParams(1, dp(36)))
            box.addView(cancel)

            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )
            wm.addView(box, lp)
            overlay = box
            overlayTitle = title
            overlayText = subtitle
            overlayBar = bar
        } catch (e: Exception) {
            overlay = null
        }
    }

    private fun updateOverlay() {
        val s = steps.getOrNull(idx) ?: return
        overlayTitle?.text = if (s.mode == MODE_CACHE) "Limpando cache" else "Hibernando apps"
        overlayText?.text = "${s.label}  ·  ${idx + 1} de ${steps.size}"
        overlayBar?.max = steps.size
        overlayBar?.progress = idx
    }

    private fun hideOverlay() {
        val v = overlay ?: return
        try {
            getSystemService(WindowManager::class.java).removeView(v)
        } catch (e: Exception) {
            // já removida
        }
        overlay = null
        overlayTitle = null
        overlayText = null
        overlayBar = null
    }
}
