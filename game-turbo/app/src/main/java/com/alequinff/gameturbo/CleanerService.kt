package com.alequinff.gameturbo

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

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
        private val MIUI_CLEAR = listOf("Limpar dados", "Clear data", "Borrar datos")
        private val isXiaomi = android.os.Build.MANUFACTURER.lowercase().let {
            it.contains("xiaomi") || it.contains("redmi") || it.contains("poco")
        }

        /** Ativado na Acessibilidade e de fato rodando agora. */
        fun isRunning(): Boolean = instance != null

        fun refreshHud() {
            val s = instance ?: return
            s.handler.post { s.reloadHud() }
        }

        /** Mostra o HUD por alguns segundos para testar. Retorna false se o Assistente não estiver rodando. */
        fun previewHud(ms: Long): Boolean {
            val s = instance ?: return false
            s.handler.post { s.previewHud(ms) }
            return true
        }

        fun refreshCrosshair() {
            val s = instance ?: return
            s.handler.post { s.reloadCrosshair() }
        }

        /** Mostra a mira por alguns segundos para testar. Retorna false se o Assistente não estiver rodando. */
        fun previewCrosshair(ms: Long): Boolean {
            val s = instance ?: return false
            s.handler.post { s.previewCrosshair(ms) }
            return true
        }

        fun isEnabled(c: Context): Boolean {
            val enabled = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?: return false
            val me = ComponentName(c, CleanerService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }

        /** Começa uma sequência. [next] é aberto no fim (ex.: o jogo); se nulo, volta ao Overdrive. */
        fun start(steps: List<Step>, estimates: Map<String, Long>, baseFreed: Long, next: Intent?): Boolean {
            val s = instance ?: return false
            if (steps.isEmpty()) return false
            if (s.running) {
                // Uma sequência travada há mais de 3 minutos não pode bloquear as próximas
                if (System.currentTimeMillis() - s.runStarted < 180_000) return false
                s.handler.post { s.finishRun(true) }
            }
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
    private var runStarted = 0L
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
        GameMode.prefs(this).edit().putLong("a11yConnectedAt", System.currentTimeMillis()).apply()
        handler.post(tempWatch)
    }

    // ------------------------------------------------------------------
    // Alerta de temperatura durante o jogo
    // ------------------------------------------------------------------

    private val tempWatch = object : Runnable {
        override fun run() {
            handler.removeCallbacks(this)
            try {
                checkTemp()
                sampleSession()
            } catch (e: Exception) {
                // tenta de novo no próximo ciclo
            }
            handler.postDelayed(this, 30_000)
        }
    }

    private fun sampleSession() {
        if (GameMode.prefs(this).getString("sessionPkg", null) == null) return
        val app = applicationContext
        Thread {
            val temp = GameMode.batteryTemp(app)
            val ping = try {
                val addr = InetAddress.getByName("1.1.1.1")
                Socket().use { s ->
                    val t0 = System.nanoTime()
                    s.connect(InetSocketAddress(addr, 443), 1500)
                    (System.nanoTime() - t0) / 1_000_000
                }
            } catch (e: Exception) {
                null
            }
            GameMode.recordSample(app, temp, ping)
        }.start()
    }

    private fun checkTemp() {
        val p = GameMode.prefs(this)
        if (!p.getBoolean("tempAlert", true)) return
        if (p.getString("sessionPkg", null) == null) return
        val start = p.getLong("sessionStart", 0L)
        if (p.getLong("tempAlertedFor", -1L) == start) return
        val b = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val temp = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
        val thermal = try {
            getSystemService(android.os.PowerManager::class.java).currentThermalStatus
        } catch (e: Exception) {
            0
        }
        if (temp >= 43f || thermal >= android.os.PowerManager.THERMAL_STATUS_SEVERE) {
            p.edit().putLong("tempAlertedFor", start).apply()
            Notifs.alert(
                this,
                "Celular quente: ${String.format("%.0f", temp)} °C",
                "O sistema pode reduzir o desempenho do jogo. Se der, faça uma pausa, tire a capinha ou pare de carregar."
            )
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // A limpeza é feita por consulta periódica; aqui só detectamos qual app está na frente.
        if (event == null || running) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // Janelas do próprio Overdrive que não são telas (painel flutuante, avisos) não contam
        if (pkg == packageName && event.className?.toString()?.endsWith("Activity") != true) return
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
            hideHud()
            hideCrosshair()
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
        if (ignored(pkg)) return
        detectGame(pkg)
        syncHud(pkg)
        syncCrosshair(pkg)
    }

    // ------------------------------------------------------------------
    // Mira na tela
    // ------------------------------------------------------------------

    private var crosshair: CrosshairView? = null
    private var previewing = false

    private fun syncCrosshair(pkg: String) {
        if (previewing) return
        val p = GameMode.prefs(this)
        val inGame = p.getString("sessionPkg", null) == pkg || GameMode.isGame(this, pkg)
        val want = p.getBoolean("xhair", false) && !running && inGame
        if (want) showCrosshair() else hideCrosshair()
    }

    private fun showCrosshair() {
        if (crosshair != null) return
        try {
            val p = GameMode.prefs(this)
            val view = CrosshairView(this).apply {
                setup(
                    p.getInt("xhStyle", 0),
                    p.getString("xhColor", CrosshairView.COLORS[0]) ?: CrosshairView.COLORS[0],
                    p.getInt("xhAlpha", 90)
                )
            }
            val size = dp(p.getInt("xhSize", 36))
            val lp = WindowManager.LayoutParams(
                size, size,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
                x = dp(p.getInt("xhX", 0))
                y = dp(p.getInt("xhY", 0))
            }
            getSystemService(WindowManager::class.java).addView(view, lp)
            crosshair = view
        } catch (e: Exception) {
            crosshair = null
        }
    }

    private fun hideCrosshair() {
        val v = crosshair ?: return
        try {
            getSystemService(WindowManager::class.java).removeView(v)
        } catch (e: Exception) {
            // já removida
        }
        crosshair = null
    }

    /** Aplica mudanças feitas na tela da Mira. */
    private fun reloadCrosshair() {
        if (crosshair == null) return
        hideCrosshair()
        showCrosshair()
    }

    private fun previewCrosshair(ms: Long) {
        previewing = true
        hideCrosshair()
        showCrosshair()
        handler.postDelayed({
            previewing = false
            val p = GameMode.prefs(this)
            val inGame = p.getBoolean("xhair", false) && p.getString("sessionPkg", null) != null
            if (!inGame) hideCrosshair()
        }, ms)
    }

    private fun detectGame(pkg: String) {
        val p = GameMode.prefs(this)
        if (!p.getBoolean("autoDetect", false)) return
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
        hideHud()
        if (running) finishRun(true)
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(tempWatch)
        hideHud()
        hideCrosshair()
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
        runStarted = System.currentTimeMillis()
        hideHud()
        hideCrosshair()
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
                    if (n != null && click(n)) {
                        nextPhase(1)
                        return
                    }
                    // Xiaomi, Redmi e Poco: o botão "Limpar dados" abre uma escolha com "Limpar cache"
                    if (isXiaomi) {
                        val m = findExact(root, MIUI_CLEAR)
                        if (m != null && click(m)) {
                            nextPhase(1)
                            return
                        }
                    }
                    maybeScroll(root, elapsed)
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

    fun finishRun(cancelled: Boolean) {
        running = false
        handler.removeCallbacks(tick)
        hideOverlay()
        result = RunResult(okCache, okStop, baseFreed + freed, cancelled)
        AutoClean.addFreed(this, freed, "Cache dos apps")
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
    // Painel flutuante durante o jogo
    // ------------------------------------------------------------------

    private var hud: LinearLayout? = null
    private var hudParams: WindowManager.LayoutParams? = null
    private var hudTemp: TextView? = null
    private var hudBat: TextView? = null
    private var hudPing: TextView? = null
    private var hudClock: TextView? = null
    private var hudRam: TextView? = null
    private var hudWatt: TextView? = null
    private var hudHz: TextView? = null

    @Volatile
    private var hudPingMs = -1L

    @Volatile
    private var hudGen = 0

    private val hudTick = object : Runnable {
        override fun run() {
            handler.removeCallbacks(this)
            if (hud == null) return
            updateHud()
            handler.postDelayed(this, 2000)
        }
    }

    private var previewingHud = false

    /** O HUD aparece em qualquer jogo na tela (não só quando aberto pelo Overdrive). */
    private fun syncHud(pkg: String) {
        if (previewingHud) return
        val p = GameMode.prefs(this)
        val inGame = p.getString("sessionPkg", null) == pkg || GameMode.isGame(this, pkg)
        val want = p.getBoolean("hud", false) && !running && inGame
        if (want) showHud() else hideHud()
    }

    private fun previewHud(ms: Long) {
        previewingHud = true
        hideHud()
        showHud()
        handler.postDelayed({
            previewingHud = false
            hideHud()
        }, ms)
    }

    private fun reloadHud() {
        if (hud == null) return
        hideHud()
        showHud()
    }

    private fun showHud() {
        if (hud != null) return
        try {
            val wm = getSystemService(WindowManager::class.java)
            val p = GameMode.prefs(this)
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#D90A0A0B"))
                    cornerRadius = dp(14).toFloat()
                    setStroke(1, Color.parseColor("#33FFFFFF"))
                }
                setPadding(dp(8), dp(6), dp(8), dp(6))
            }
            fun item(): TextView = TextView(this).apply {
                textSize = 11f
                setTextColor(Color.parseColor("#F4F4F5"))
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setPadding(dp(5), 0, dp(5), 0)
            }
            val t = item()
            val b = item()
            val pg = item()
            val rm = item()
            val wt = item()
            val hz = item()
            val ck = item()
            fun add(v: TextView, key: String) {
                if (p.getBoolean(key, true)) box.addView(v)
            }
            add(t, "hudTemp")
            add(b, "hudBat")
            add(pg, "hudPing")
            add(rm, "hudRam")
            add(wt, "hudWatt")
            add(hz, "hudHz")
            add(ck, "hudClock")
            if (box.childCount == 0) box.addView(t)

            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = p.getInt("hudX", dp(12))
                y = p.getInt("hudY", dp(40))
            }

            var downX = 0f
            var downY = 0f
            var startX = 0
            var startY = 0
            box.setOnTouchListener { v, e ->
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = e.rawX
                        downY = e.rawY
                        startX = lp.x
                        startY = lp.y
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        lp.x = startX + (e.rawX - downX).toInt()
                        lp.y = startY + (e.rawY - downY).toInt()
                        try {
                            wm.updateViewLayout(v, lp)
                        } catch (ex: Exception) {
                            // painel removido
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        p.edit().putInt("hudX", lp.x).putInt("hudY", lp.y).apply()
                        true
                    }
                    else -> false
                }
            }

            wm.addView(box, lp)
            hud = box
            hudParams = lp
            hudTemp = t
            hudBat = b
            hudPing = pg
            hudRam = rm
            hudWatt = wt
            hudHz = hz
            hudClock = ck
            startHudPing()
            handler.post(hudTick)
        } catch (e: Exception) {
            hud = null
        }
    }

    private fun startHudPing() {
        val gen = ++hudGen
        hudPingMs = -1L
        Thread {
            val addr = try {
                InetAddress.getByName("1.1.1.1")
            } catch (e: Exception) {
                null
            }
            while (gen == hudGen) {
                hudPingMs = if (addr == null) -1L else try {
                    val t0 = System.nanoTime()
                    Socket().use { it.connect(InetSocketAddress(addr, 443), 1500) }
                    (System.nanoTime() - t0) / 1_000_000
                } catch (e: Exception) {
                    -1L
                }
                try {
                    Thread.sleep(4000)
                } catch (e: InterruptedException) {
                    break
                }
            }
        }.start()
    }

    private fun updateHud() {
        val b = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (b != null) {
            val level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val pct = if (level >= 0 && scale > 0) level * 100 / scale else 0
            val temp = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
            hudTemp?.text = String.format("%.0f°C", temp)
            hudTemp?.setTextColor(
                Color.parseColor(
                    when {
                        temp >= 42f -> "#F87171"
                        temp >= 38f -> "#FBBF24"
                        else -> "#4ADE80"
                    }
                )
            )
            hudBat?.text = "$pct%"
        }
        val ms = hudPingMs
        hudPing?.text = if (ms < 0) "— ms" else "$ms ms"
        hudPing?.setTextColor(
            Color.parseColor(
                when {
                    ms < 0 -> "#8B8B94"
                    ms < 80 -> "#4ADE80"
                    ms < 150 -> "#FBBF24"
                    else -> "#F87171"
                }
            )
        )
        hudClock?.text = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())

        // Memória em uso
        try {
            val am = getSystemService(android.app.ActivityManager::class.java)
            val mi = android.app.ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            val pct = if (mi.totalMem > 0) ((mi.totalMem - mi.availMem) * 100 / mi.totalMem).toInt() else 0
            hudRam?.text = "RAM $pct%"
            hudRam?.setTextColor(Color.parseColor(if (pct >= 85) "#FBBF24" else "#F4F4F5"))
        } catch (e: Exception) {
            hudRam?.text = "RAM —"
        }

        // Consumo de energia (corrente × tensão da bateria)
        try {
            val bm = getSystemService(BatteryManager::class.java)
            val microA = kotlin.math.abs(bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW))
            val mV = b?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
            // Alguns aparelhos informam em mA em vez de µA
            val amps = if (microA in 1..20_000) microA / 1000.0 else microA / 1_000_000.0
            val watts = amps * mV / 1000.0
            hudWatt?.text = if (watts > 0.05) String.format("%.1f W", watts) else "— W"
            hudWatt?.setTextColor(Color.parseColor(if (watts >= 8) "#FBBF24" else "#F4F4F5"))
        } catch (e: Exception) {
            hudWatt?.text = "— W"
        }

        // Taxa da tela agora
        try {
            @Suppress("DEPRECATION")
            val hz = getSystemService(WindowManager::class.java).defaultDisplay.refreshRate
            hudHz?.text = if (hz > 0) String.format("%.0f Hz", hz) else "— Hz"
        } catch (e: Exception) {
            hudHz?.text = "— Hz"
        }
    }

    private fun hideHud() {
        hudGen++
        handler.removeCallbacks(hudTick)
        val v = hud ?: return
        try {
            getSystemService(WindowManager::class.java).removeView(v)
        } catch (e: Exception) {
            // já removido
        }
        hud = null
        hudParams = null
        hudTemp = null
        hudBat = null
        hudPing = null
        hudClock = null
        hudRam = null
        hudWatt = null
        hudHz = null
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
                progressTintList = ColorStateList.valueOf(GameMode.accent(this@CleanerService))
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
