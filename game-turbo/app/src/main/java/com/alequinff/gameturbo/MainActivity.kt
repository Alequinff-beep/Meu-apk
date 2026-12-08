package com.alequinff.gameturbo

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.DownloadManager
import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Icon
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.media.ExifInterface
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.BaseColumns
import android.provider.MediaStore
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.text.format.DateUtils
import android.text.format.Formatter
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private data class AppItem(
        val label: String,
        val pkg: String,
        val icon: Drawable,
        val isGame: Boolean,
        val lastPlayed: Long
    )

    private data class MediaFile(
        val uri: Uri,
        val name: String,
        val size: Long,
        val folder: String,
        val date: Long,
        val group: Int = -1,
        val original: Boolean = false,
        val note: String = ""
    )

    private class Shortcut(val title: String, val subtitle: String, val action: () -> Unit)

    // ---------------- Paleta ----------------
    private val cBg = Color.parseColor("#0A0A0B")
    private val cSurface = Color.parseColor("#131316")
    private val cBorder = Color.parseColor("#232329")
    private val cTrack = Color.parseColor("#26262D")
    private val cText = Color.parseColor("#F4F4F5")
    private val cMuted = Color.parseColor("#8B8B94")
    private val cFaint = Color.parseColor("#5A5A64")
    private var cAccent = Color.parseColor("#9B87F5")
    private val cGood = Color.parseColor("#4ADE80")
    private val cWarn = Color.parseColor("#FBBF24")
    private val cBad = Color.parseColor("#F87171")

    private val fontMedium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val fontLight: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)

    private val match = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
    private val checkedStates = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())

    private val reqMedia = 10
    private val reqDelete = 11

    private val ctx: Context get() = this@MainActivity
    private val prefs by lazy { getSharedPreferences("turbo", MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var content: FrameLayout
    private lateinit var bottomBar: LinearLayout
    private var onboardingStep = -1
    private var downloadId = -1L
    private val navIcons = mutableListOf<ImageView>()
    private val navLabels = mutableListOf<TextView>()
    private val navTabs = mutableListOf<Int>()

    // Apps
    private var appSort = 0
    private var appRows: List<AppRow>? = null
    private var appsLoading = false
    private var appSelectMode = false
    private val appSelected = mutableSetOf<String>()
    private val appIcons = HashMap<String, Drawable>()
    private lateinit var appListBox: LinearLayout
    private lateinit var appActionBox: LinearLayout
    private lateinit var appsSub: TextView
    private val uninstallQueue = ArrayDeque<String>()
    private val reqUninstall = 13
    private val reqWrite = 14

    // Fotos
    private var photoLevel = 0
    private var photoCandidates: List<MediaFile>? = null
    private var photoScanning = false
    private var pendingPhotos: List<MediaFile> = emptyList()
    private lateinit var photoBox: LinearLayout
    @Volatile private var photoCancel = false
    private var mediaCallback: (() -> Unit)? = null
    private var currentTab = 0

    // ---------------- Painel ----------------
    private lateinit var ringRam: RingView
    private lateinit var ringStorage: RingView
    private lateinit var ringBattery: RingView
    private lateinit var ramDetail: TextView
    private lateinit var storageDetail: TextView
    private lateinit var batteryDetail: TextView
    private lateinit var tempValue: TextView
    private lateinit var tempPill: TextView
    private lateinit var tempHint: TextView
    private lateinit var gameSwitch: Switch
    private lateinit var gameStatus: TextView

    // ---------------- Jogos ----------------
    private var showAllApps = false
    private var appsCache: List<AppItem> = emptyList()
    private var query = ""
    private lateinit var gridBox: LinearLayout
    private lateinit var gamesSub: TextView

    // ---------------- Limpeza ----------------
    private var cleanMode = 0
    private var thresholdIdx = 1
    private val thresholds = listOf(25L, 50L, 100L, 500L)
    private val files = mutableListOf<MediaFile>()
    private val selected = mutableSetOf<Uri>()
    private var scanned = false
    private var scanning = false
    private var askedMedia = false
    @Volatile private var thumbGen = 0
    private lateinit var resultBox: LinearLayout
    private lateinit var deleteBtn: TextView
    private lateinit var finderBox: LinearLayout

    // Análise completa
    private var junkCats: List<JunkCategory> = emptyList()
    private var cacheApps: List<AppCache> = emptyList()
    private var analyzing = false
    private var analyzed = false
    private var analysisTitle = ""
    private var analysisStatus = ""
    private val junkSelected = mutableSetOf<String>()
    private lateinit var analysisBox: LinearLayout
    private lateinit var cleanBtn: TextView
    private val reqNotif = 12

    // Mapa e apps esquecidos
    private var storageMap: StorageMap? = null
    private lateinit var storageBox: LinearLayout
    private var forgotten: List<ForgottenApp>? = null
    private var forgottenLoading = false
    private lateinit var forgottenBox: LinearLayout

    // ---------------- Ferramentas ----------------
    private val pingServers = listOf(
        Triple("Cloudflare", "1.1.1.1", 443),
        Triple("Google", "8.8.8.8", 443),
        Triple("AWS São Paulo", "dynamodb.sa-east-1.amazonaws.com", 443)
    )
    private var pingServer = 0
    private var pingRunning = false
    private var lastSamples: List<Long?> = emptyList()
    private lateinit var pingValue: TextView
    private lateinit var pingQuality: TextView
    private lateinit var pingMin: TextView
    private lateinit var pingJitter: TextView
    private lateinit var pingLoss: TextView
    private lateinit var pingBtn: TextView

    private val refresher = object : Runnable {
        override fun run() {
            updateStats()
            handler.postDelayed(this, 2000)
        }
    }

    // =====================================================================
    // Estrutura
    // =====================================================================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cAccent = GameMode.accent(this)

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(cBg)
        }
        content = FrameLayout(ctx)
        root.addView(content, lp(match, 0, 1f))
        bottomBar = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        bottomBar.addView(View(ctx).apply { setBackgroundColor(cBorder) }, lp(match, 1))

        val nav = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        val defs = listOf(
            Triple("Painel", R.drawable.ic_nav_dash, 0),
            Triple("Jogos", R.drawable.ic_nav_games, 1),
            Triple("Apps", R.drawable.ic_nav_apps, 4),
            Triple("Limpeza", R.drawable.ic_nav_clean, 2),
            Triple("Ajustes", R.drawable.ic_nav_tools, 3)
        )
        defs.forEach { (name, icon, i) ->
            val item = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, dp(8))
                background = ripple(12)
                setOnClickListener { showTab(i) }
            }
            val iv = ImageView(ctx).apply { setImageResource(icon) }
            item.addView(iv, lp(dp(22), dp(22)))
            val t = tv(name, 11f, cFaint, fontMedium).apply { setPadding(0, dp(4), 0, 0) }
            item.addView(t)
            navIcons.add(iv)
            navLabels.add(t)
            navTabs.add(i)
            nav.addView(item, lp(0, wrap, 1f))
        }
        bottomBar.addView(nav, lp(match, wrap))
        root.addView(bottomBar, lp(match, wrap))

        setContentView(root)
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(downloadReceiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(downloadReceiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE))
            }
        } catch (e: Exception) {
            // sem atualização automática pelo app
        }
        if (prefs.getBoolean("onboarded", false)) checkUpdates(false)
        if (prefs.getBoolean("onboarded", false)) {
            showTab(if (intent?.getBooleanExtra("openClean", false) == true) 2 else 0)
            if (intent?.getBooleanExtra("quickOptimize", false) == true) {
                intent?.removeExtra("quickOptimize")
                quickOptimize()
            }
        } else {
            showOnboarding(0)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (onboardingStep < 0 && intent.getBooleanExtra("openClean", false)) showTab(2)
        if (onboardingStep < 0 && intent.getBooleanExtra("quickOptimize", false)) {
            intent.removeExtra("quickOptimize")
            showTab(0)
            quickOptimize()
        }
    }

    override fun onResume() {
        super.onResume()
        if (onboardingStep >= 0) {
            showOnboarding(onboardingStep)
            return
        }
        syncGameModeState()
        if (currentTab == 0) startRefresh()
        forgotten = forgotten?.filter { isInstalled(it.pkg) }
        if (currentTab == 2 && !analyzing) showTab(2)
        CleanerService.takeResult()?.let { showRunSummary(it) }
        TurboWidget.refreshAll(ctx)
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(downloadReceiver)
        } catch (e: Exception) {
            // já removido
        }
        super.onDestroy()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refresher)
    }

    private fun showTab(i: Int) {
        currentTab = i
        navIcons.forEachIndexed { j, iv ->
            val c = if (navTabs[j] == i) cText else cFaint
            iv.imageTintList = ColorStateList.valueOf(c)
            navLabels[j].setTextColor(c)
        }
        handler.removeCallbacks(refresher)
        content.removeAllViews()
        content.addView(
            when (i) {
                0 -> buildDashboard()
                1 -> buildGames()
                2 -> buildCleaner()
                4 -> buildApps()
                else -> buildTools()
            }
        )
        if (i == 0) startRefresh()
    }

    private fun startRefresh() {
        handler.removeCallbacks(refresher)
        handler.post(refresher)
    }

    // =====================================================================
    // Painel
    // =====================================================================

    private fun buildDashboard(): View {
        val (scroll, col, _) = page("Painel", deviceName())

        val upd = savedRelease()
        if (upd != null) {
            col.addView(card().apply {
                background = surface(18, alpha(cAccent, 28), alpha(cAccent, 110))
                addView(tv("Atualização disponível", 16f, cText, fontMedium))
                addView(tv("A versão ${upd.version} está pronta para instalar.", 13f, cMuted).apply {
                    setPadding(0, dp(2), 0, 0)
                })
                addView(primaryButton("Ver novidades e atualizar") { showUpdateDialog(upd) })
            })
            col.addView(space(12))
        }

        val rings = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        ringRam = RingView(ctx)
        ringStorage = RingView(ctx)
        ringBattery = RingView(ctx)
        ramDetail = tv("", 11f, cFaint)
        storageDetail = tv("", 11f, cFaint)
        batteryDetail = tv("", 11f, cFaint)
        rings.addView(ringColumn(ringRam, "Memória", ramDetail), lp(0, wrap, 1f))
        rings.addView(ringColumn(ringStorage, "Armazenamento", storageDetail), lp(0, wrap, 1f))
        rings.addView(ringColumn(ringBattery, "Bateria", batteryDetail), lp(0, wrap, 1f))
        col.addView(card().apply {
            setPadding(dp(8), dp(22), dp(8), dp(20))
            addView(rings)
        })

        // Otimização rápida
        col.addView(space(12))
        col.addView(card().apply {
            addView(tv("Otimização rápida", 17f, cText, fontMedium))
            val total = AutoClean.totalFreed(ctx)
            val sub = if (total > 0) "Já liberou ${fmt(total)} no seu celular"
            else "Limpa lixo, cache dos apps e hiberna apps com um toque"
            addView(tv(sub, 13f, cMuted).apply { setPadding(0, dp(2), 0, 0) })
            addView(primaryButton("Otimizar agora") { quickOptimize() })
        })

        // Modo Jogo
        col.addView(section("Modo Jogo"))
        col.addView(card().apply {
            val top = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(tv("Modo Jogo", 17f, cText, fontMedium))
            gameStatus = tv("", 13f, cMuted).apply { setPadding(0, dp(2), 0, 0) }
            texts.addView(gameStatus)
            top.addView(texts, lp(0, wrap, 1f))
            gameSwitch = styledSwitch()
            top.addView(gameSwitch)
            addView(top)
            addView(divider())
            addView(
                switchRow(
                    "Ativar ao abrir um jogo",
                    "Liga sozinho quando você joga pelo Game Turbo",
                    prefs.getBoolean("autoMode", true)
                ) { v -> prefs.edit().putBoolean("autoMode", v).apply() }
            )
            addView(divider())
            addView(
                switchRow(
                    "Bloquear chamadas",
                    "Silencia tudo, menos alarmes. O som do jogo continua.",
                    prefs.getBoolean("strict", false)
                ) { v ->
                    prefs.edit().putBoolean("strict", v).apply()
                    GameMode.reapply(ctx)
                }
            )
            addView(divider())
            addView(
                switchRow(
                    "Detectar jogos automaticamente",
                    "Liga ao abrir qualquer jogo e desliga ao sair (usa o Assistente)",
                    prefs.getBoolean("autoDetect", false)
                ) { v ->
                    prefs.edit().putBoolean("autoDetect", v).apply()
                    if (v && !CleanerService.isEnabled(ctx)) showAssistantSetup()
                }
            )
            addView(divider())
            addView(
                switchRow(
                    "Painel flutuante no jogo",
                    "Temperatura, bateria, ping e hora por cima da partida. Arraste para mover.",
                    prefs.getBoolean("hud", false)
                ) { v ->
                    prefs.edit().putBoolean("hud", v).apply()
                    if (v && !CleanerService.isEnabled(ctx)) showAssistantSetup()
                }
            )
        })

        // Temperatura
        col.addView(section("Temperatura"))
        col.addView(card().apply {
            val top = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            tempValue = tv("—", 34f, cText, fontLight)
            top.addView(tempValue, lp(0, wrap, 1f))
            tempPill = pill("", cGood)
            top.addView(tempPill)
            addView(top)
            tempHint = tv("", 13f, cMuted).apply { setPadding(0, dp(6), 0, 0) }
            addView(tempHint)
        })

        // Dispositivo
        col.addView(section("Dispositivo"))
        col.addView(card().apply {
            infoRows().forEachIndexed { i, (k, v) ->
                if (i > 0) addView(divider())
                addView(infoRow(k, v))
            }
            val tip = displayTip()
            if (tip != null) {
                addView(divider())
                addView(settingRow(tip, "Toque para ajustar a taxa de atualização") {
                    openIntents(Intent(Settings.ACTION_DISPLAY_SETTINGS))
                })
            }
        })

        refreshGameUi()
        updateStats()
        return scroll
    }

    private fun ringColumn(ring: RingView, title: String, detail: TextView): View {
        val c = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        ring.trackColor = cTrack
        c.addView(ring, lp(dp(78), dp(78)))
        c.addView(tv(title, 12f, cMuted, fontMedium).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, 0)
        })
        detail.gravity = Gravity.CENTER
        detail.setPadding(0, dp(2), 0, 0)
        c.addView(detail)
        return c
    }

    private fun updateStats() {
        if (currentTab != 0 || !::ringRam.isInitialized) return

        val am = getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val ramUsed = mi.totalMem - mi.availMem
        val ramPct = if (mi.totalMem > 0) (ramUsed * 100 / mi.totalMem).toInt() else 0
        ringRam.set(ramPct / 100f, "$ramPct%", if (ramPct >= 85) cWarn else cAccent)
        ramDetail.text = "${fmt(ramUsed)} / ${fmt(mi.totalMem)}"

        val st = StatFs(Environment.getDataDirectory().path)
        val used = st.totalBytes - st.availableBytes
        val stPct = if (st.totalBytes > 0) (used * 100 / st.totalBytes).toInt() else 0
        ringStorage.set(stPct / 100f, "$stPct%", if (stPct >= 90) cBad else cAccent)
        storageDetail.text = "${fmt(st.availableBytes)} livres"

        val b = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (b != null) {
            val level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val pct = if (level >= 0 && scale > 0) level * 100 / scale else 0
            val charging = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            ringBattery.set(pct / 100f, "$pct%", if (pct <= 15) cBad else cGood)
            batteryDetail.text = if (charging) "Carregando" else "Na bateria"

            val temp = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
            tempValue.text = String.format("%.1f °C", temp)

            val thermal = try {
                getSystemService(PowerManager::class.java).currentThermalStatus
            } catch (e: Exception) {
                0
            }
            val tempLevel = when {
                temp >= 42f -> 2
                temp >= 38f -> 1
                else -> 0
            }
            val thermalLevel = when {
                thermal >= PowerManager.THERMAL_STATUS_MODERATE -> 2
                thermal >= PowerManager.THERMAL_STATUS_LIGHT -> 1
                else -> 0
            }
            when (max(tempLevel, thermalLevel)) {
                0 -> {
                    updatePill(tempPill, "Normal", cGood)
                    tempHint.text = "Temperatura ideal para jogar."
                }
                1 -> {
                    updatePill(tempPill, "Morno", cWarn)
                    tempHint.text = "Tire a capinha e evite jogar carregando para não perder desempenho."
                }
                else -> {
                    updatePill(tempPill, "Quente", cBad)
                    tempHint.text = "O sistema já está reduzindo o desempenho. Deixe esfriar um pouco."
                }
            }
        }
        refreshGameUi()
    }

    private fun deviceName(): String {
        val maker = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        return if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) Build.MODEL else "$maker ${Build.MODEL}"
    }

    private fun socName(): String {
        if (Build.VERSION.SDK_INT >= 31) {
            val model = Build.SOC_MODEL
            val maker = Build.SOC_MANUFACTURER
            if (model.isNotBlank() && !model.equals("unknown", true)) {
                return if (maker.isNotBlank() && !maker.equals("unknown", true)) "$maker $model" else model
            }
        }
        return Build.HARDWARE
    }

    private fun infoRows(): List<Pair<String, String>> {
        val am = getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val rows = mutableListOf(
            "Processador" to socName(),
            "Núcleos" to "${Runtime.getRuntime().availableProcessors()}",
            "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "Memória RAM" to fmt(mi.totalMem)
        )
        try {
            val d = display
            if (d != null) {
                val m = d.mode
                rows.add(
                    "Tela" to "${max(m.physicalWidth, m.physicalHeight)}×${min(m.physicalWidth, m.physicalHeight)} · ${d.refreshRate.roundToInt()} Hz"
                )
            }
        } catch (e: Exception) {
            // sem informação de tela
        }
        return rows
    }

    private fun displayTip(): String? {
        return try {
            val d = display ?: return null
            val maxHz = d.supportedModes.maxOf { it.refreshRate }
            if (maxHz > d.refreshRate + 1f) "Sua tela vai até ${maxHz.roundToInt()} Hz" else null
        } catch (e: Exception) {
            null
        }
    }

    // ---------------- Modo Jogo ----------------

    private fun isGameOn() = GameMode.isOn(this)

    private fun setGameMode(on: Boolean, askPermission: Boolean): Boolean {
        if (!GameMode.hasAccess(this)) {
            if (askPermission) {
                toast("Ative o Game Turbo na lista do Não Perturbe e volte aqui.")
                openIntents(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            }
            return false
        }
        val ok = GameMode.set(this, on)
        if (!ok) toast("Não foi possível alterar o Não Perturbe.")
        refreshGameUi()
        return ok
    }

    private fun syncGameModeState() {
        GameMode.sync(this)
        refreshGameUi()
    }

    private fun refreshGameUi() {
        if (!::gameSwitch.isInitialized) return
        val on = isGameOn()
        gameSwitch.setOnCheckedChangeListener(null)
        gameSwitch.isChecked = on
        gameSwitch.setOnCheckedChangeListener { _, checked ->
            if (!setGameMode(checked, true)) refreshGameUi()
        }
        gameStatus.text = when {
            on -> {
                val mins = (System.currentTimeMillis() - GameMode.startedAt(this)) / 60000
                if (mins < 1) "Ativo agora" else "Ativo há $mins min"
            }
            !GameMode.hasAccess(this) -> "Toque para liberar a permissão"
            else -> "Desligado"
        }
        gameStatus.setTextColor(if (on) cAccent else cMuted)
    }

    // =====================================================================
    // Jogos
    // =====================================================================

    private fun buildGames(): View {
        val (scroll, col, sub) = page("Jogos", "Carregando…")
        gamesSub = sub

        val search = EditText(ctx).apply {
            hint = "Buscar"
            setHintTextColor(cFaint)
            setTextColor(cText)
            textSize = 15f
            setSingleLine(true)
            background = surface(12, cSurface, cBorder)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setText(query)
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString() ?: ""
                renderGrid()
            }
        })
        col.addView(search, lp(match, wrap))
        col.addView(space(12))
        col.addView(segmented(listOf("Jogos", "Todos os apps"), if (showAllApps) 1 else 0) { i ->
            showAllApps = i == 1
            renderGrid()
        })

        gridBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(16), 0, 0)
        }
        col.addView(gridBox)
        col.addView(tv("Toque para jogar  ·  Segure para mais opções", 12f, cFaint).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(20), 0, 0)
        }, lp(match, wrap))

        renderGrid()
        Thread {
            val apps = loadApps()
            runOnUiThread {
                appsCache = apps
                if (currentTab == 1) renderGrid()
            }
        }.start()
        return scroll
    }

    @Suppress("DEPRECATION")
    private fun loadApps(): List<AppItem> {
        val pm = packageManager
        val favs = prefs.getStringSet("favs", emptySet()) ?: emptySet()
        val notGames = prefs.getStringSet("notGames", emptySet()) ?: emptySet()
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

        return pm.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != packageName }
            .distinctBy { it.activityInfo.packageName }
            .map { ri ->
                val ai = ri.activityInfo.applicationInfo
                val pkg = ai.packageName
                val auto = ai.category == ApplicationInfo.CATEGORY_GAME ||
                    (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0
                AppItem(
                    ri.loadLabel(pm).toString(),
                    pkg,
                    ri.loadIcon(pm),
                    (auto && pkg !in notGames) || pkg in favs,
                    prefs.getLong("last_$pkg", 0L)
                )
            }
    }

    private fun renderGrid() {
        if (!::gridBox.isInitialized) return
        gridBox.removeAllViews()

        if (appsCache.isEmpty()) {
            gamesSub.text = "Carregando…"
            return
        }
        val gamesCount = appsCache.count { it.isGame }
        gamesSub.text = if (gamesCount == 1) "1 jogo instalado" else "$gamesCount jogos instalados"

        var items = if (showAllApps) appsCache else appsCache.filter { it.isGame }
        val q = query.trim()
        if (q.isNotEmpty()) items = items.filter { it.label.contains(q, ignoreCase = true) }
        items = items.sortedWith(
            compareByDescending<AppItem> { it.isGame }
                .thenByDescending { it.lastPlayed }
                .thenBy { it.label.lowercase() }
        )

        if (items.isEmpty()) {
            gridBox.addView(
                emptyState(
                    if (q.isNotEmpty()) "Nada encontrado" else "Nenhum jogo detectado",
                    if (q.isNotEmpty()) "Tente outro nome." else "Abra \"Todos os apps\" e segure um app para marcar como jogo."
                )
            )
            return
        }

        val cols = 4
        items.chunked(cols).forEach { rowItems ->
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            rowItems.forEach { app -> row.addView(appCell(app), lp(0, wrap, 1f)) }
            repeat(cols - rowItems.size) { row.addView(View(ctx), lp(0, 1, 1f)) }
            gridBox.addView(row)
        }
    }

    private fun appCell(app: AppItem): View {
        val cell = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(4), dp(10), dp(4), dp(10))
            background = ripple(14)
            setOnClickListener { launchGame(app, prefs.getBoolean("autoMode", true)) }
            setOnLongClickListener {
                gameOptions(app)
                true
            }
        }
        cell.addView(ImageView(ctx).apply { setImageDrawable(app.icon) }, lp(dp(54), dp(54)))
        cell.addView(tv(app.label, 12f, if (app.isGame || !showAllApps) cText else cMuted).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }, lp(match, wrap))
        return cell
    }

    private fun gameOptions(app: AppItem) {
        val opts = arrayOf(
            "Jogar com Modo Jogo",
            "Jogar sem Modo Jogo",
            "Perfil do jogo",
            "Criar atalho na tela inicial",
            "Informações do app (limpar cache)",
            if (app.isGame) "Remover dos jogos" else "Marcar como jogo"
        )
        val played = formatPlayTime(GameMode.playTime(ctx, app.pkg))
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (played.isEmpty()) app.label else "${app.label} · $played")
            .setItems(opts) { _, which ->
                when (which) {
                    0 -> launchGame(app, true)
                    1 -> launchGame(app, false)
                    2 -> showProfile(app)
                    3 -> pinShortcut(app)
                    4 -> openIntents(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.pkg}"))
                    )
                    else -> toggleGame(app)
                }
            }
            .show()
    }

    private fun toggleGame(app: AppItem) {
        val favs = (prefs.getStringSet("favs", emptySet()) ?: emptySet()).toMutableSet()
        val notGames = (prefs.getStringSet("notGames", emptySet()) ?: emptySet()).toMutableSet()
        if (app.isGame) {
            favs.remove(app.pkg)
            notGames.add(app.pkg)
            toast("${app.label} saiu dos jogos")
        } else {
            favs.add(app.pkg)
            notGames.remove(app.pkg)
            toast("${app.label} agora está nos jogos")
        }
        prefs.edit().putStringSet("favs", favs).putStringSet("notGames", notGames).apply()
        appsCache = appsCache.map { if (it.pkg == app.pkg) it.copy(isGame = !app.isGame) else it }
        renderGrid()
    }

    private fun launchGame(app: AppItem, withMode: Boolean) {
        val intent = packageManager.getLaunchIntentForPackage(app.pkg)
        if (intent == null) {
            toast("Não foi possível abrir ${app.label}.")
            return
        }
        val now = System.currentTimeMillis()
        GameMode.markPlayed(this, app.pkg)
        appsCache = appsCache.map { if (it.pkg == app.pkg) it.copy(lastPlayed = now) else it }
        if (withMode) {
            if (!GameMode.hasAccess(this)) toast("Libere o Não Perturbe no Painel para silenciar notificações.")
            else if (GameMode.enterGame(this, app.pkg)) toast("Modo Jogo ativado")
        }
        if (GameMode.shouldHibernate(this, app.pkg) && hibernateNow(intent, app.pkg)) return
        startActivity(intent)
    }

    // =====================================================================
    // Limpeza
    // =====================================================================

    private fun buildCleaner(): View {
        val (scroll, col, _) = page("Limpeza", "Análise completa e limpeza automática")

        // Permissões
        val filesOk = Junk.hasFilesAccess()
        val usageOk = Junk.hasUsageAccess(ctx)
        val assistOk = CleanerService.isEnabled(ctx)
        if (!filesOk || !usageOk || !assistOk) {
            col.addView(card().apply {
                addView(tv("Libere a limpeza completa", 16f, cText, fontMedium))
                addView(tv("Cada permissão destrava uma parte da limpeza.", 13f, cMuted).apply {
                    setPadding(0, dp(2), 0, 0)
                })
                addView(divider())
                addView(permissionRow("Todos os arquivos", "Temporários, miniaturas, APKs e restos de apps", filesOk) {
                    openFilesAccess()
                })
                addView(divider())
                addView(permissionRow("Acesso ao uso", "Mede o cache de cada app", usageOk) { openUsageAccess() })
                addView(divider())
                addView(permissionRow("Assistente de limpeza", "Limpa o cache e hiberna apps sozinho", assistOk) {
                    showAssistantSetup()
                })
            })
            col.addView(space(12))
        }

        // Mapa do armazenamento
        storageBox = card()
        col.addView(storageBox)
        renderStorageMap()
        loadStorageMap()
        col.addView(space(12))

        // Análise
        analysisBox = card()
        col.addView(analysisBox)
        renderAnalysis()

        // Automática
        col.addView(section("Limpeza automática"))
        col.addView(buildAutoCard())

        // Hibernar
        col.addView(section("Hibernar apps"))
        col.addView(buildHibernateCard())

        // Apps esquecidos
        col.addView(section("Apps esquecidos"))
        forgottenBox = card()
        col.addView(forgottenBox)
        renderForgotten()

        // Fotos
        col.addView(section("Otimizar fotos"))
        photoBox = card()
        col.addView(photoBox)
        renderPhotoOptimizer()

        // Arquivos
        col.addView(section("Encontrar arquivos"))
        finderBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(finderBox)
        renderFinder()

        col.addView(card().apply {
            setPadding(dp(16), dp(6), dp(12), dp(6))
            addView(settingRow("Ferramenta de limpeza do Android", "Abre a limpeza do próprio sistema") {
                openSystemCleaner()
            })
        }.also { (it.layoutParams as LinearLayout.LayoutParams).topMargin = dp(20) })
        return scroll
    }

    // ---------------- Análise completa ----------------

    private fun renderAnalysis() {
        if (!::analysisBox.isInitialized) return
        val box = analysisBox
        box.removeAllViews()

        if (analyzing) {
            box.addView(tv(analysisTitle, 22f, cText, fontMedium))
            box.addView(tv(analysisStatus, 13f, cMuted).apply { setPadding(0, dp(4), 0, 0) })
            box.addView(ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
                isIndeterminate = true
                indeterminateTintList = ColorStateList.valueOf(cAccent)
            }, lp(match, wrap).apply { topMargin = dp(14) })
            return
        }

        if (!analyzed) {
            box.addView(tv("Análise completa", 22f, cText, fontMedium))
            box.addView(
                tv(
                    "Procura cache dos apps, temporários, miniaturas, instaladores, restos de apps " +
                        "desinstalados e pastas vazias.",
                    13f, cMuted
                ).apply { setPadding(0, dp(4), 0, 0) }
            )
            box.addView(primaryButton("Analisar agora") { startAnalysis() })
            return
        }

        val cacheTotal = cacheApps.sumOf { it.cache }
        val found = junkCats.sumOf { it.bytes } + cacheTotal
        box.addView(tv(fmt(found), 34f, cText, fontLight))
        box.addView(tv("encontrados no seu celular", 13f, cMuted))
        box.addView(divider())

        // Cache dos apps
        val usageOk = Junk.hasUsageAccess(ctx)
        val assistOk = CleanerService.isEnabled(ctx)
        val cacheDesc = when {
            !usageOk -> "Permita o acesso ao uso para medir"
            cacheApps.isEmpty() -> "Nenhum cache relevante"
            !assistOk -> "${cacheApps.size} apps · ative o Assistente para limpar"
            else -> "${cacheApps.size} apps · limpo pelo Assistente"
        }
        val cacheSetup: (() -> Unit)? = when {
            !usageOk -> { { openUsageAccess() } }
            !assistOk && cacheApps.isNotEmpty() -> { { showAssistantSetup() } }
            else -> null
        }
        box.addView(junkRow("cache", "Cache dos apps", cacheDesc, fmt(cacheTotal), assistOk && cacheApps.isNotEmpty(), cacheSetup))

        if (!Junk.hasFilesAccess()) {
            box.addView(junkRow("files", "Arquivos inúteis", "Permita o acesso a todos os arquivos", "—", false) {
                openFilesAccess()
            })
        } else {
            val visible = junkCats.filter { it.count > 0 }
            for (cat in visible) {
                val countText = if (cat.id == "empty") "${cat.dirs.size} pastas" else "${cat.files.size} arquivos"
                val sizeText = if (cat.id == "empty") "${cat.dirs.size}" else fmt(cat.bytes)
                box.addView(junkRow(cat.id, cat.title, "$countText · ${cat.desc}", sizeText, true, null))
            }
            if (visible.isEmpty()) {
                box.addView(tv("Nenhum arquivo inútil encontrado.", 13f, cGood).apply { setPadding(0, dp(8), 0, 0) })
            }
        }

        cleanBtn = primaryButton("") { cleanSelectedJunk() }
        box.addView(cleanBtn)
        updateCleanBtn()
    }

    private fun junkRow(id: String, title: String, desc: String, size: String, enabled: Boolean, setup: (() -> Unit)?): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        val cb = CheckBox(ctx).apply {
            isChecked = enabled && id in junkSelected
            isEnabled = enabled
            buttonTintList = ColorStateList(checkedStates, intArrayOf(cAccent, cFaint))
            setOnCheckedChangeListener { _, checked ->
                if (checked) junkSelected.add(id) else junkSelected.remove(id)
                updateCleanBtn()
            }
        }
        row.addView(cb)
        val texts = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), 0, dp(10), 0)
        }
        texts.addView(tv(title, 15f, if (enabled) cText else cMuted))
        texts.addView(tv(desc, 12f, cMuted).apply { setPadding(0, dp(2), 0, 0) })
        row.addView(texts, lp(0, wrap, 1f))
        if (setup != null) {
            row.addView(smallButton("Ativar", setup).apply { (layoutParams as LinearLayout.LayoutParams).topMargin = 0 })
        } else {
            row.addView(tv(size, 14f, if (enabled) cText else cMuted, fontMedium))
        }
        if (enabled) row.setOnClickListener { cb.toggle() }
        return row
    }

    private fun selectedJunkBytes(): Long {
        var total = junkCats.filter { it.id in junkSelected }.sumOf { it.bytes }
        if ("cache" in junkSelected) total += cacheApps.sumOf { it.cache }
        return total
    }

    private fun updateCleanBtn() {
        if (!::cleanBtn.isInitialized) return
        val any = junkSelected.any { id -> id == "cache" || junkCats.any { it.id == id && it.count > 0 } }
        cleanBtn.text = if (any) "Limpar ${fmt(selectedJunkBytes())}" else "Nada selecionado"
        cleanBtn.alpha = if (any) 1f else 0.4f
    }

    private fun startAnalysis() {
        if (analyzing) return
        analyzing = true
        analysisTitle = "Analisando…"
        analysisStatus = "Medindo o cache dos apps"
        renderAnalysis()
        Thread {
            val caches = try {
                Junk.appCaches(ctx)
            } catch (e: Exception) {
                emptyList()
            }
            val cats = try {
                Junk.scan(ctx) { s ->
                    runOnUiThread {
                        analysisStatus = s
                        if (analyzing) renderAnalysis()
                    }
                }
            } catch (e: Exception) {
                emptyList()
            }
            runOnUiThread {
                cacheApps = caches
                junkCats = cats
                analyzing = false
                analyzed = true
                junkSelected.clear()
                cats.filter { it.safe && it.count > 0 }.forEach { junkSelected.add(it.id) }
                if (CleanerService.isEnabled(ctx) && caches.isNotEmpty()) junkSelected.add("cache")
                renderAnalysis()
            }
        }.start()
    }

    private fun cleanSelectedJunk() {
        val cats = junkCats.filter { it.id in junkSelected && it.count > 0 }
        val doCache = "cache" in junkSelected && CleanerService.isEnabled(ctx) && cacheApps.isNotEmpty()
        if (cats.isEmpty() && !doCache) {
            toast("Selecione algo para limpar.")
            return
        }
        val apps = cacheApps.take(40)
        analyzing = true
        analysisTitle = "Limpando…"
        analysisStatus = "Apagando arquivos"
        renderAnalysis()
        Thread {
            val freed = Junk.clean(ctx, cats) + Junk.cleanOwnCache(ctx)
            AutoClean.addFreed(ctx, freed, "Limpeza completa")
            runOnUiThread {
                analyzing = false
                analyzed = false
                junkCats = emptyList()
                cacheApps = emptyList()
                junkSelected.clear()
                renderAnalysis()
                val started = doCache && CleanerService.start(
                    apps.map { CleanerService.Step(CleanerService.MODE_CACHE, it.pkg, it.label) },
                    apps.associate { it.pkg to it.cache },
                    freed,
                    null
                )
                if (!started) showRunSummary(CleanerService.RunResult(0, 0, freed, false))
            }
        }.start()
    }

    private fun showRunSummary(r: CleanerService.RunResult) {
        val lines = mutableListOf("${fmt(r.freed)} liberados")
        if (r.cacheCleared > 0) lines.add("Cache limpo em ${r.cacheCleared} ${if (r.cacheCleared == 1) "app" else "apps"}")
        if (r.stopped > 0) lines.add("${r.stopped} ${if (r.stopped == 1) "app hibernado" else "apps hibernados"}")
        if (r.cancelled) lines.add("Interrompido antes do fim")
        val msg = lines.joinToString("\n") { "• $it" } +
            "\n\nTotal liberado pelo Game Turbo: ${fmt(AutoClean.totalFreed(ctx))}"
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (r.cancelled) "Limpeza interrompida" else "Limpeza concluída")
            .setMessage(msg)
            .setPositiveButton("OK", null)
            .show()
        if (currentTab == 0) showTab(0)
    }

    private fun openFilesAccess() {
        openIntents(
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")),
            Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
        )
    }

    private fun openUsageAccess() {
        openIntents(
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:$packageName")),
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        )
    }

    private fun showAssistantSetup() {
        val msg = "O Assistente usa a Acessibilidade do Android para tocar em \"Limpar cache\" e " +
            "\"Forçar parada\" em cada app por você, como o CCleaner faz. Ele só age quando você manda " +
            "limpar ou hibernar.\n\n" +
            "Como ativar:\n" +
            "1. Toque em Abrir acessibilidade\n" +
            "2. Entre em Apps instalados (ou Serviços baixados)\n" +
            "3. Escolha Game Turbo: Assistente de limpeza e ative\n\n" +
            "Se o Android avisar que a configuração é restrita: toque em Informações do app, " +
            "abra o menu ⋮ no canto, escolha Permitir configurações restritas e tente de novo."
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Assistente de limpeza")
            .setMessage(msg)
            .setPositiveButton("Abrir acessibilidade") { _, _ ->
                openIntents(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .setNeutralButton("Informações do app") { _, _ ->
                openIntents(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
            .setNegativeButton("Agora não", null)
            .show()
    }

    // ---------------- Limpeza automática ----------------

    private fun buildAutoCard(): View = card().apply {
        addView(
            switchRow(
                "Limpeza automática",
                "Apaga lixo seguro em segundo plano e avisa quanto liberou",
                prefs.getBoolean("autoClean", false)
            ) { v -> setAutoClean(v) }
        )
        addView(space(14))
        addView(segmented(listOf("Diária", "3 dias", "Semanal"), prefs.getInt("autoFreq", 0)) { i ->
            prefs.edit().putInt("autoFreq", i).apply()
            if (prefs.getBoolean("autoClean", false)) AutoClean.schedule(ctx)
        })
        addView(divider())
        addView(
            switchRow(
                "Incluir instaladores",
                "Apaga APKs de apps que já estão instalados",
                prefs.getBoolean("autoApks", true)
            ) { v -> prefs.edit().putBoolean("autoApks", v).apply() }
        )
        addView(divider())
        val last = prefs.getLong("lastAuto", 0L)
        addView(
            infoRow(
                "Última limpeza",
                if (last == 0L) "Ainda não rodou"
                else "${DateUtils.getRelativeTimeSpanString(last)} · ${fmt(prefs.getLong("lastAutoBytes", 0L))}"
            )
        )
        addView(space(10))
        addView(infoRow("Total liberado", fmt(AutoClean.totalFreed(ctx))))
        addView(divider(8))
        addView(settingRow("Histórico de limpezas", "Veja o que foi limpo e quando") { showHistory() })
        addView(smallButton("Limpar agora") { runAutoNow() })
    }

    private fun setAutoClean(on: Boolean) {
        prefs.edit().putBoolean("autoClean", on).apply()
        if (on) {
            AutoClean.schedule(ctx)
            if (!Junk.hasFilesAccess()) {
                toast("Libere o acesso a todos os arquivos para a limpeza automática funcionar por completo.")
            }
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), reqNotif)
            }
        } else {
            AutoClean.cancel(ctx)
        }
    }

    private fun runAutoNow() {
        toast("Limpando…")
        Thread {
            val freed = AutoClean.run(ctx)
            runOnUiThread {
                toast("${fmt(freed)} liberados")
                if (currentTab == 2) showTab(2)
            }
        }.start()
    }

    // ---------------- Hibernar ----------------

    private fun hibernateList(): Set<String> = prefs.getStringSet("hibList", emptySet()) ?: emptySet()

    private fun buildHibernateCard(): View = card().apply {
        addView(
            tv(
                "Fecha apps em segundo plano antes de jogar, liberando memória, processador e internet para o jogo.",
                13f, cMuted
            )
        )
        addView(divider())
        val list = hibernateList()
        addView(
            settingRow(
                "Escolher apps",
                if (list.isEmpty()) "Nenhum app escolhido" else "${list.size} ${if (list.size == 1) "app escolhido" else "apps escolhidos"}"
            ) { pickHibernateApps() }
        )
        addView(divider(4))
        addView(
            switchRow(
                "Hibernar ao abrir um jogo",
                "Fecha os apps escolhidos antes de cada partida",
                prefs.getBoolean("hibOnLaunch", false)
            ) { v ->
                prefs.edit().putBoolean("hibOnLaunch", v).apply()
                if (v && !CleanerService.isEnabled(ctx)) showAssistantSetup()
            }
        )
        addView(smallButton("Hibernar agora") { hibernateNow(null, null) })
    }

    private fun pickHibernateApps() {
        toast("Carregando apps…")
        Thread {
            val apps = Junk.userApps(ctx)
            runOnUiThread {
                if (apps.isEmpty()) {
                    toast("Nenhum app encontrado.")
                    return@runOnUiThread
                }
                val current = hibernateList()
                val checked = BooleanArray(apps.size) { apps[it].first in current }
                val labels = Array<CharSequence>(apps.size) { apps[it].second }
                AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Apps para hibernar")
                    .setMultiChoiceItems(labels, checked) { _, which, isChecked -> checked[which] = isChecked }
                    .setPositiveButton("Salvar") { _, _ ->
                        val set = apps.filterIndexed { i, _ -> checked[i] }.map { it.first }.toSet()
                        prefs.edit().putStringSet("hibList", set).apply()
                        if (currentTab == 2) showTab(2)
                    }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
        }.start()
    }

    /** Hiberna os apps escolhidos. Com [next], abre esse app no fim (ex.: o jogo). */
    private fun hibernateNow(next: Intent?, exclude: String?): Boolean {
        val steps = CleanerService.hibernateSteps(ctx, exclude)
        if (steps.isEmpty()) {
            if (next == null) toast("Escolha os apps para hibernar primeiro.")
            return false
        }
        if (!CleanerService.isEnabled(ctx)) {
            if (next == null) showAssistantSetup()
            return false
        }
        val ok = CleanerService.start(steps, emptyMap(), 0L, next)
        if (!ok && next == null) toast("O Assistente ainda está iniciando. Tente de novo em instantes.")
        return ok
    }

    // ---------------- Otimização rápida ----------------

    private fun quickOptimize() {
        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Otimizando")
            .setMessage("Apagando arquivos temporários…")
            .setCancelable(false)
            .show()
        Thread {
            var freed = Junk.cleanOwnCache(ctx)
            if (Junk.hasFilesAccess()) {
                val includeApks = prefs.getBoolean("autoApks", true)
                freed += Junk.clean(ctx, Junk.scan(ctx).filter { it.autoSafe || (includeApks && it.id == "apks") })
            }
            AutoClean.addFreed(ctx, freed, "Otimização rápida")
            runOnUiThread { dialog.setMessage("Medindo o cache dos apps…") }
            val caches = if (CleanerService.isEnabled(ctx)) Junk.appCaches(ctx).take(30) else emptyList()
            runOnUiThread {
                dialog.dismiss()
                clearClipboard()
                val steps = caches.map { CleanerService.Step(CleanerService.MODE_CACHE, it.pkg, it.label) } +
                    CleanerService.hibernateSteps(ctx, null)
                val started = steps.isNotEmpty() &&
                    CleanerService.start(steps, caches.associate { it.pkg to it.cache }, freed, null)
                if (!started) {
                    showRunSummary(CleanerService.RunResult(0, 0, freed, false))
                    if (!CleanerService.isEnabled(ctx) || !Junk.hasFilesAccess()) {
                        toast("Libere as permissões na aba Limpeza para otimizar ainda mais.")
                    }
                }
            }
        }.start()
    }

    // ---------------- Encontrar arquivos ----------------

    private fun renderFinder() {
        if (!::finderBox.isInitialized) return
        val col = finderBox
        col.removeAllViews()
        col.addView(chips(listOf("Grandes", "Prints", "WhatsApp", "Iguais", "Parecidas", "Ruins"), cleanMode) { i ->
            if (i != cleanMode) {
                cleanMode = i
                resetResults()
                renderFinder()
            }
        })
        if (cleanMode == 0) {
            col.addView(space(10))
            col.addView(segmented(thresholds.map { "> $it MB" }, thresholdIdx) { i ->
                if (i != thresholdIdx) {
                    thresholdIdx = i
                    resetResults()
                    renderFinder()
                }
            })
        }
        col.addView(tv(modeDescription(), 13f, cMuted).apply { setPadding(dp(2), dp(14), dp(2), 0) })
        col.addView(primaryButton(if (scanned) "Procurar novamente" else "Procurar") { startScan() })

        resultBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(24), 0, 0)
        }
        col.addView(resultBox)
        renderResults()
    }

    private fun modeDescription(): String = when (cleanMode) {
        0 -> "Fotos, vídeos e áudios maiores que ${thresholds[thresholdIdx]} MB."
        1 -> "Capturas e gravações de tela acumuladas."
        2 -> "Fotos, vídeos e áudios recebidos no WhatsApp."
        3 -> "Arquivos com conteúdo idêntico, conferido arquivo por arquivo. O mais antigo de cada grupo fica marcado como original."
        4 -> "Fotos tiradas em sequência e quase iguais. A mais nítida de cada série fica marcada como a melhor."
        else -> "Fotos muito escuras ou desfocadas. Nada vem marcado: confira antes de apagar."
    }

    private fun resetResults() {
        files.clear()
        selected.clear()
        scanned = false
    }

    private fun openSystemCleaner() {
        openIntents(
            Intent(StorageManager.ACTION_MANAGE_STORAGE),
            Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
        )
    }

    private fun mediaPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    private fun startScan() {
        if (scanning) return
        val missing = mediaPermissions().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty() && !askedMedia) {
            askedMedia = true
            requestPermissions(missing.toTypedArray(), reqMedia)
            return
        }
        scan()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == reqMedia && onboardingStep >= 0) {
            showOnboarding(onboardingStep)
            return
        }
        if (requestCode == reqMedia) {
            if (grantResults.none { it == PackageManager.PERMISSION_GRANTED }) {
                toast("Sem permissão para ver seus arquivos, não dá pra analisar.")
                askedMedia = false
                mediaCallback = null
                return
            }
            val cb = mediaCallback
            mediaCallback = null
            if (cb != null) cb() else scan()
        }
    }

    private fun scan() {
        scanning = true
        selected.clear()
        renderResults()
        val mode = cleanMode
        val minBytes = thresholds[thresholdIdx] * 1024 * 1024

        Thread {
            val img = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val vid = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            val aud = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val all = listOf(img, vid, aud)
            val size = MediaStore.MediaColumns.SIZE
            val path = MediaStore.MediaColumns.RELATIVE_PATH

            val result: List<MediaFile> = when (mode) {
                0 -> queryMedia(all, "$size > ?", arrayOf(minBytes.toString()))
                    .sortedByDescending { it.size }
                1 -> queryMedia(
                    listOf(img, vid),
                    "$path LIKE ? OR $path LIKE ? OR $path LIKE ?",
                    arrayOf("%Screenshot%", "%Screenrecord%", "%Screen record%")
                ).sortedByDescending { it.size }
                2 -> queryMedia(all, "$path LIKE ?", arrayOf("%WhatsApp%"))
                    .sortedByDescending { it.size }
                3 -> findDuplicates(queryMedia(all, "$size > ?", arrayOf((100 * 1024).toString())))
                4 -> findSimilar()
                else -> findBad()
            }

            runOnUiThread {
                scanning = false
                if (mode != cleanMode) return@runOnUiThread
                files.clear()
                files.addAll(result.take(400))
                scanned = true
                if (currentTab == 2) renderFinder()
            }
        }.start()
    }

    private fun queryMedia(collections: List<Uri>, selection: String, args: Array<String>): List<MediaFile> {
        val out = mutableListOf<MediaFile>()
        val projection = arrayOf(
            BaseColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.DATE_ADDED
        )
        for (base in collections) {
            try {
                contentResolver.query(base, projection, selection, args, null)?.use { c ->
                    val iId = c.getColumnIndexOrThrow(BaseColumns._ID)
                    val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    val iPath = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
                    val iDate = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                    while (c.moveToNext()) {
                        out.add(
                            MediaFile(
                                ContentUris.withAppendedId(base, c.getLong(iId)),
                                c.getString(iName) ?: "sem nome",
                                c.getLong(iSize),
                                c.getString(iPath) ?: "",
                                c.getLong(iDate)
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                // sem permissão para esse tipo: segue para o próximo
            }
        }
        return out
    }

    private fun findDuplicates(all: List<MediaFile>): List<MediaFile> {
        val out = mutableListOf<MediaFile>()
        var g = 0
        all.groupBy { it.size }
            .values
            .filter { it.size > 1 }
            .flatMap { sameSize ->
                // Confere o conteúdo: só junta arquivos com a mesma impressão digital
                sameSize.groupBy { quickHash(it.uri, it.size) ?: it.uri.toString() }.values.filter { it.size > 1 }
            }
            .sortedByDescending { it.first().size * (it.size - 1) }
            .forEach { grp ->
                grp.sortedBy { it.date }.forEachIndexed { i, f ->
                    out.add(f.copy(group = g, original = i == 0, note = if (i == 0) "Original" else ""))
                }
                g++
            }
        return out
    }

    private fun renderResults() {
        if (!::resultBox.isInitialized) return
        thumbGen++
        resultBox.removeAllViews()

        if (scanning) {
            resultBox.addView(tv("Analisando…", 14f, cMuted).apply { gravity = Gravity.CENTER }, lp(match, wrap))
            return
        }
        if (!scanned) return
        if (files.isEmpty()) {
            resultBox.addView(emptyState("Tudo limpo por aqui", "Nada encontrado nesta categoria."))
            return
        }

        val dup = cleanMode == 3 || cleanMode == 4
        val freeable = if (dup) files.filter { !it.original }.sumOf { it.size } else files.sumOf { it.size }

        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(tv(fmt(freeable), 24f, cText, fontMedium))
        texts.addView(tv(if (dup) "em cópias que podem ser apagadas" else "em ${files.size} arquivos", 12f, cMuted))
        head.addView(texts, lp(0, wrap, 1f))
        head.addView(tv(if (dup) "Selecionar cópias" else "Selecionar tudo", 13f, cAccent, fontMedium).apply {
            setPadding(dp(10), dp(10), dp(2), dp(10))
            setOnClickListener { selectAll() }
        })
        resultBox.addView(head)

        deleteBtn = dangerButton("") { deleteSelected() }
        resultBox.addView(deleteBtn)
        updateDeleteBtn()

        val list = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        resultBox.addView(list)

        val thumbs = mutableListOf<Pair<ImageView, Uri>>()
        val groupCounts = files.groupingBy { it.group }.eachCount()
        var lastGroup = -2
        for (f in files) {
            if (dup && f.group != lastGroup) {
                lastGroup = f.group
                list.addView(
                    tv(
                        (if (cleanMode == 4) "${groupCounts[f.group] ?: 0} fotos parecidas"
                        else "${groupCounts[f.group] ?: 0} arquivos iguais · ${fmt(f.size)} cada").uppercase(),
                        11f, cFaint, fontMedium
                    )
                        .apply {
                            letterSpacing = 0.08f
                            setPadding(dp(2), dp(16), 0, dp(6))
                        }
                )
            }
            list.addView(fileRow(f, thumbs))
        }

        val gen = thumbGen
        val size = Size(dp(96), dp(96))
        Thread {
            for ((iv, uri) in thumbs) {
                if (gen != thumbGen) return@Thread
                val bmp = try {
                    contentResolver.loadThumbnail(uri, size, null)
                } catch (e: Exception) {
                    null
                }
                if (bmp != null) runOnUiThread { if (gen == thumbGen) iv.setImageBitmap(bmp) }
            }
        }.start()
    }

    private fun fileRow(f: MediaFile, thumbs: MutableList<Pair<ImageView, Uri>>): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(8), 0, dp(8))
            background = ripple(12)
        }
        val thumb = ImageView(ctx).apply {
            background = surface(10, cSurface, cBorder)
            clipToOutline = true
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        row.addView(thumb, lp(dp(48), dp(48)))
        thumbs.add(thumb to f.uri)

        val texts = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, dp(8), 0)
        }
        texts.addView(tv(f.name, 14f, cText).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MIDDLE
        })
        val folder = f.folder.trimEnd('/')
        val meta = if (f.note.isNotEmpty()) "${f.note} · ${fmt(f.size)}" else "${fmt(f.size)} · $folder"
        val metaColor = when {
            f.original -> cGood
            f.note.isNotEmpty() -> cWarn
            else -> cMuted
        }
        texts.addView(tv(meta, 12f, metaColor).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(2), 0, 0)
        })
        row.addView(texts, lp(0, wrap, 1f))

        val cb = CheckBox(ctx).apply {
            isChecked = f.uri in selected
            buttonTintList = ColorStateList(checkedStates, intArrayOf(cAccent, cFaint))
            setOnCheckedChangeListener { _, checked ->
                if (checked) selected.add(f.uri) else selected.remove(f.uri)
                updateDeleteBtn()
            }
        }
        row.addView(cb)
        row.setOnClickListener { cb.toggle() }
        return row
    }

    private fun selectAll() {
        val target = if (cleanMode == 3 || cleanMode == 4) files.filter { !it.original } else files
        val uris = target.map { it.uri }.toSet()
        if (uris.isNotEmpty() && selected.containsAll(uris)) selected.clear()
        else {
            selected.clear()
            selected.addAll(uris)
        }
        renderResults()
    }

    private fun updateDeleteBtn() {
        if (!::deleteBtn.isInitialized) return
        val total = files.filter { it.uri in selected }.sumOf { it.size }
        deleteBtn.visibility = if (selected.isEmpty()) View.GONE else View.VISIBLE
        deleteBtn.text = "Apagar ${selected.size} ${if (selected.size == 1) "arquivo" else "arquivos"} · ${fmt(total)}"
    }

    private fun deleteSelected() {
        if (selected.isEmpty()) return
        try {
            val pi = MediaStore.createDeleteRequest(contentResolver, selected.toList())
            startIntentSenderForResult(pi.intentSender, reqDelete, null, 0, 0, 0)
        } catch (e: Exception) {
            toast("Não foi possível apagar: ${e.message}")
        }
    }

    @Deprecated("Activity puro, sem AndroidX")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == reqDelete && resultCode == RESULT_OK) {
            val freed = files.filter { it.uri in selected }.sumOf { it.size }
            files.removeAll { it.uri in selected }
            selected.clear()
            toast("Pronto! ${fmt(freed)} liberados.")
            AutoClean.addFreed(ctx, freed, "Arquivos apagados")
            if (currentTab == 2) renderResults()
        }
        if (requestCode == reqUninstall) uninstallNext()
        if (requestCode == reqWrite) {
            val list = pendingPhotos
            pendingPhotos = emptyList()
            if (resultCode == RESULT_OK && list.isNotEmpty()) runPhotoOptimize(list)
        }
    }

    // =====================================================================
    // Ferramentas
    // =====================================================================

    private fun buildTools(): View {
        val (scroll, col, _) = page("Ajustes", "Teste sua conexão e ajuste o sistema")

        col.addView(section("Teste de conexão"))
        col.addView(card().apply {
            addView(segmented(pingServers.map { it.first }, pingServer) { pingServer = it })

            val center = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(22), 0, dp(4))
            }
            val numRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            pingValue = tv("—", 54f, cText, fontLight)
            numRow.addView(pingValue)
            numRow.addView(tv("ms", 16f, cMuted).apply { setPadding(dp(6), 0, 0, 0) })
            center.addView(numRow)
            pingQuality = pill("Não testado", cMuted)
            center.addView(pingQuality, lp(wrap, wrap).apply { topMargin = dp(6) })
            addView(center)

            val stats = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(18), 0, dp(2))
            }
            pingMin = statColumn(stats, "Mínimo")
            pingJitter = statColumn(stats, "Variação")
            pingLoss = statColumn(stats, "Perda")
            addView(stats)

            pingBtn = primaryButton("Iniciar teste") { startPing() }
            addView(pingBtn)
        })
        if (lastSamples.isNotEmpty()) showPing(lastSamples, !pingRunning)
        if (pingRunning) {
            pingBtn.text = "Testando…"
            pingBtn.alpha = 0.5f
        }

        col.addView(section("Atalhos do sistema"))
        val shortcuts = listOf(
            Shortcut("Taxa de atualização", "Use 90 ou 120 Hz para mais fluidez") {
                openIntents(Intent(Settings.ACTION_DISPLAY_SETTINGS))
            },
            Shortcut("Economia de bateria", "Desative antes de jogar: ela limita o processador") {
                openIntents(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
            },
            Shortcut("Wi-Fi", "Redes de 5 GHz costumam ter ping menor") {
                openIntents(Intent(Settings.Panel.ACTION_WIFI), Intent(Settings.ACTION_WIFI_SETTINGS))
            },
            Shortcut("Uso de dados", "Veja quais apps consomem sua internet") {
                openIntents(Intent(Settings.ACTION_DATA_USAGE_SETTINGS), Intent(Settings.ACTION_WIRELESS_SETTINGS))
            },
            Shortcut("Otimização de bateria", "Evite que o app de voz feche durante a partida") {
                openIntents(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            },
            Shortcut("Acesso ao Não Perturbe", "Necessário para o Modo Jogo") {
                openIntents(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            },
            Shortcut("Opções do desenvolvedor", "Para usuários avançados") {
                openIntents(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
            }
        )
        col.addView(card().apply {
            setPadding(dp(16), dp(6), dp(12), dp(6))
            shortcuts.forEachIndexed { i, s ->
                if (i > 0) addView(divider(4))
                addView(settingRow(s.title, s.subtitle, s.action))
            }
        })

        col.addView(section("Assistente de limpeza"))
        col.addView(card().apply {
            setPadding(dp(16), dp(6), dp(12), dp(6))
            addView(settingRow("Testar o Assistente", "Limpa o cache do próprio Game Turbo para ver se funciona") { testAssistant() })
            addView(divider(4))
            addView(settingRow("Relatório do Assistente", "Veja e copie onde ele falhou no seu celular") { showAssistantReport() })
        })

        col.addView(section("Aparência"))
        col.addView(card().apply {
            addView(tv("Cor de destaque", 15f, cText))
            addView(tv(GameMode.ACCENT_NAMES.getOrElse(prefs.getInt("accent", 0)) { "Lilás" }, 12.5f, cMuted).apply {
                setPadding(0, dp(2), 0, 0)
            })
            addView(accentPicker())
            addView(divider())
            addView(settingRow("Widget na tela inicial", "Números do celular, Otimizar e Modo Jogo") { addWidget() })
        })

        col.addView(section("Game Turbo"))
        col.addView(card().apply {
            setPadding(dp(16), dp(6), dp(12), dp(6))
            if (Build.VERSION.SDK_INT >= 33) {
                addView(settingRow("Bloco do painel rápido", "Ligue o Modo Jogo pela barra de notificações") { requestAddTile() })
                addView(divider(4))
            }
            addView(settingRow("Limpar área de transferência", "Apaga o texto copiado, como senhas e códigos") {
                toast(if (clearClipboard()) "Área de transferência limpa" else "Não foi possível limpar")
            })
            addView(divider(4))
            addView(settingRow("Verificar atualizações", "Versão instalada: ${appVersion()}") { checkUpdates(true) })
            addView(divider(4))
            addView(settingRow("Sobre o Game Turbo", "Como funciona e o que ele faz de verdade") { showAbout() })
            addView(divider(4))
            addView(settingRow("Ver boas-vindas de novo", "Revise permissões e dicas") { showOnboarding(0) })
        })

        col.addView(tv("Game Turbo v${appVersion()}", 12f, cFaint).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(28), 0, 0)
        }, lp(match, wrap))
        return scroll
    }

    private fun statColumn(parent: LinearLayout, title: String): TextView {
        val c = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val value = tv("—", 16f, cText, fontMedium)
        c.addView(value)
        c.addView(tv(title, 12f, cMuted).apply { setPadding(0, dp(2), 0, 0) })
        parent.addView(c, lp(0, wrap, 1f))
        return value
    }

    private fun startPing() {
        if (pingRunning) return
        pingRunning = true
        pingBtn.text = "Testando…"
        pingBtn.alpha = 0.5f
        val host = pingServers[pingServer].second
        val port = pingServers[pingServer].third

        Thread {
            val samples = mutableListOf<Long?>()
            val addr = try {
                InetAddress.getByName(host)
            } catch (e: Exception) {
                null
            }
            for (i in 0 until 10) {
                val ms: Long? = if (addr == null) null else try {
                    val t0 = System.nanoTime()
                    Socket().use { it.connect(InetSocketAddress(addr, port), 2000) }
                    (System.nanoTime() - t0) / 1_000_000
                } catch (e: Exception) {
                    null
                }
                samples.add(ms)
                val snapshot = samples.toList()
                runOnUiThread { showPing(snapshot, false) }
                try {
                    Thread.sleep(200)
                } catch (e: InterruptedException) {
                    break
                }
            }
            val finalSamples = samples.toList()
            runOnUiThread {
                pingRunning = false
                showPing(finalSamples, true)
            }
        }.start()
    }

    private fun showPing(samples: List<Long?>, done: Boolean) {
        lastSamples = samples
        if (!::pingValue.isInitialized || samples.isEmpty()) return
        val ok = samples.filterNotNull()
        val avg = if (ok.isEmpty()) null else ok.average().roundToInt()
        pingValue.text = avg?.toString() ?: "—"
        pingMin.text = ok.minOrNull()?.let { "$it ms" } ?: "—"
        pingJitter.text = if (ok.size > 1) "${ok.zipWithNext { a, b -> abs(a - b) }.average().roundToInt()} ms" else "—"
        pingLoss.text = "${(samples.size - ok.size) * 100 / samples.size}%"

        when {
            avg == null -> updatePill(pingQuality, "Sem conexão", cBad)
            avg < 50 -> updatePill(pingQuality, "Excelente", cGood)
            avg < 100 -> updatePill(pingQuality, "Bom", cGood)
            avg < 150 -> updatePill(pingQuality, "Regular", cWarn)
            else -> updatePill(pingQuality, "Ruim", cBad)
        }
        if (done) {
            pingBtn.text = "Testar novamente"
            pingBtn.alpha = 1f
        }
    }

    @Suppress("DEPRECATION")
    private fun appVersion(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    } catch (e: Exception) {
        ""
    }

    // =====================================================================
    // Boas-vindas
    // =====================================================================

    private fun showOnboarding(step: Int) {
        onboardingStep = step
        bottomBar.visibility = View.GONE
        handler.removeCallbacks(refresher)
        content.removeAllViews()
        content.addView(buildOnboarding(step))
    }

    private fun finishOnboarding() {
        prefs.edit().putBoolean("onboarded", true).apply()
        onboardingStep = -1
        bottomBar.visibility = View.VISIBLE
        syncGameModeState()
        showTab(0)
    }

    private fun buildOnboarding(step: Int): View {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(32), dp(24), dp(24))
        }

        val dots = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in 0..2) {
            dots.addView(
                View(ctx).apply { background = surface(4, if (i == step) cText else cTrack, null) },
                lp(dp(if (i == step) 22 else 8), dp(6)).apply { marginEnd = dp(6) }
            )
        }
        col.addView(dots)

        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(24), 0, dp(24))
        }
        col.addView(body, lp(match, 0, 1f))

        when (step) {
            0 -> {
                body.addView(ImageView(ctx).apply {
                    setImageResource(R.drawable.ic_bolt)
                    background = surface(26, cSurface, cBorder)
                }, lp(dp(88), dp(88)))
                body.addView(tv("Game Turbo", 34f, cText, fontMedium).apply { setPadding(0, dp(28), 0, 0) })
                body.addView(
                    tv("Seu celular pronto para jogar. Sem truques, só o que funciona de verdade.", 16f, cMuted)
                        .apply { setPadding(0, dp(8), 0, dp(28)) }
                )
                listOf(
                    "Modo Jogo sem notificações",
                    "Temperatura e desempenho em tempo real",
                    "Limpeza de arquivos com segurança",
                    "Teste de ping para servidores de jogos"
                ).forEach { body.addView(bullet(it)) }
            }
            1 -> {
                body.addView(tv("Permissões", 34f, cText, fontMedium))
                body.addView(
                    tv("O Game Turbo só pede o que usa. Você pode mudar isso depois.", 16f, cMuted)
                        .apply { setPadding(0, dp(8), 0, dp(28)) }
                )
                val mediaOk = mediaPermissions().any { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
                body.addView(card().apply {
                    addView(
                        permissionRow("Não Perturbe", "Para o Modo Jogo silenciar as notificações", GameMode.hasAccess(ctx)) {
                            openIntents(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                        }
                    )
                    addView(divider())
                    addView(
                        permissionRow("Fotos, vídeos e áudios", "Para encontrar arquivos grandes e duplicados", mediaOk) {
                            requestPermissions(mediaPermissions(), reqMedia)
                        }
                    )
                })
            }
            else -> {
                body.addView(tv("Tudo pronto", 34f, cText, fontMedium))
                body.addView(
                    tv("Duas dicas para aproveitar melhor:", 16f, cMuted)
                        .apply { setPadding(0, dp(8), 0, dp(28)) }
                )
                body.addView(card().apply {
                    addView(tv("Bloco do painel rápido", 15f, cText, fontMedium))
                    addView(
                        tv(
                            if (Build.VERSION.SDK_INT >= 33) "Ligue o Modo Jogo direto da barra de notificações."
                            else "Puxe a barra de notificações, toque no lápis e arraste o bloco Modo Jogo.",
                            13f, cMuted
                        ).apply { setPadding(0, dp(4), 0, 0) }
                    )
                    if (Build.VERSION.SDK_INT >= 33) addView(smallButton("Adicionar bloco") { requestAddTile() })
                })
                body.addView(space(12))
                body.addView(card().apply {
                    addView(tv("Atalhos na tela inicial", 15f, cText, fontMedium))
                    addView(
                        tv("Na aba Jogos, segure um jogo e escolha \"Criar atalho\". Ele abre já com o Modo Jogo.", 13f, cMuted)
                            .apply { setPadding(0, dp(4), 0, 0) }
                    )
                })
            }
        }

        val label = when (step) {
            0 -> "Começar"
            1 -> "Continuar"
            else -> "Entrar"
        }
        col.addView(primaryButton(label) { if (step < 2) showOnboarding(step + 1) else finishOnboarding() })
        if (step == 1) {
            col.addView(tv("Pular por enquanto", 14f, cMuted, fontMedium).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(16), 0, dp(4))
                setOnClickListener { showOnboarding(2) }
            }, lp(match, wrap))
        }

        return ScrollView(ctx).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(col)
        }
    }

    private fun bullet(text: String): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        row.addView(View(ctx).apply { background = surface(4, cAccent, null) }, lp(dp(7), dp(7)))
        row.addView(tv(text, 15f, cText).apply { setPadding(dp(14), 0, 0, 0) })
        return row
    }

    private fun permissionRow(title: String, subtitle: String, granted: Boolean, onAllow: () -> Unit): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(textsColumn(title, subtitle), lp(0, wrap, 1f))
        if (granted) row.addView(pill("Permitido", cGood), lp(wrap, wrap))
        else row.addView(smallButton("Permitir", onAllow), lp(wrap, wrap))
        return row
    }

    private fun smallButton(s: String, onClick: () -> Unit): TextView = tv(s, 13f, cBg, fontMedium).apply {
        gravity = Gravity.CENTER
        background = RippleDrawable(
            ColorStateList.valueOf(Color.argb(40, 0, 0, 0)),
            surface(50, cText, null),
            null
        )
        setPadding(dp(16), dp(8), dp(16), dp(8))
        layoutParams = lp(wrap, wrap).apply { topMargin = dp(14) }
        setOnClickListener { onClick() }
    }

    // ---------------- Bloco, atalhos e Sobre ----------------

    private fun requestAddTile() {
        if (Build.VERSION.SDK_INT < 33) {
            toast("Puxe a barra de notificações, toque no lápis e arraste o bloco Modo Jogo.")
            return
        }
        try {
            val sbm = getSystemService(StatusBarManager::class.java)
            sbm.requestAddTileService(
                ComponentName(this, GameTileService::class.java),
                "Modo Jogo",
                Icon.createWithResource(this, R.drawable.ic_tile),
                mainExecutor
            ) { result ->
                // 2 = adicionado, 1 = já estava adicionado
                when (result) {
                    2 -> toast("Bloco adicionado ao painel rápido")
                    1 -> toast("O bloco já está no painel rápido")
                    else -> {}
                }
            }
        } catch (e: Exception) {
            toast("Adicione pelo lápis da barra de notificações.")
        }
    }

    private fun pinShortcut(app: AppItem) {
        val sm = getSystemService(ShortcutManager::class.java)
        if (sm == null || !sm.isRequestPinShortcutSupported) {
            toast("Sua tela inicial não aceita atalhos.")
            return
        }
        try {
            val size = dp(108)
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val d = app.icon.constantState?.newDrawable()?.mutate() ?: app.icon
            d.setBounds(0, 0, size, size)
            d.draw(canvas)
            val intent = Intent(this, LaunchActivity::class.java)
                .setAction(Intent.ACTION_VIEW)
                .putExtra("pkg", app.pkg)
            val info = ShortcutInfo.Builder(this, "game_${app.pkg}")
                .setShortLabel(app.label)
                .setLongLabel("${app.label} com Modo Jogo")
                .setIcon(Icon.createWithBitmap(bmp))
                .setIntent(intent)
                .build()
            sm.requestPinShortcut(info, null)
        } catch (e: Exception) {
            toast("Não foi possível criar o atalho.")
        }
    }

    private fun showAbout() {
        val plays = prefs.getInt("playsTotal", 0)
        val msg = "O Game Turbo não usa truques de \"limpar RAM\". No Android isso deixa o celular mais lento, " +
            "porque os apps fechados reabrem e gastam mais bateria.\n\n" +
            "O que ele faz de verdade:\n" +
            "• Silencia notificações durante o jogo\n" +
            "• Mostra a temperatura e avisa antes do celular perder desempenho\n" +
            "• Ajuda a liberar espaço com segurança\n" +
            "• Mede o ping até servidores de jogos\n\n" +
            "Jogos abertos pelo Game Turbo: $plays\n\n" +
            "Sem anúncios e sem coleta de dados."
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Game Turbo v${appVersion()}")
            .setMessage(msg)
            .setPositiveButton("Entendi", null)
            .show()
    }

    // =====================================================================
    // Atualizações
    // =====================================================================

    private val downloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
            if (id != -1L && id == downloadId) installDownloaded(id)
        }
    }

    private fun savedRelease(): Updater.Release? {
        val v = prefs.getString("updVersion", null) ?: return null
        if (Updater.compare(v, appVersion()) <= 0) return null
        return Updater.Release(
            v,
            prefs.getString("updUrl", "") ?: "",
            prefs.getString("updName", "GameTurbo.apk") ?: "GameTurbo.apk",
            prefs.getString("updNotes", "") ?: ""
        )
    }

    private fun checkUpdates(manual: Boolean) {
        val last = prefs.getLong("updChecked", 0L)
        if (!manual && System.currentTimeMillis() - last < 6L * 3600 * 1000) return
        if (manual) toast("Procurando atualizações…")
        Thread {
            val r = Updater.latest()
            runOnUiThread {
                prefs.edit().putLong("updChecked", System.currentTimeMillis()).apply()
                if (r != null && Updater.compare(r.version, appVersion()) > 0) {
                    prefs.edit()
                        .putString("updVersion", r.version)
                        .putString("updUrl", r.apkUrl)
                        .putString("updName", r.apkName)
                        .putString("updNotes", r.notes)
                        .apply()
                    if (currentTab == 0 && onboardingStep < 0) showTab(0)
                    if (manual || prefs.getString("updShown", "") != r.version) {
                        prefs.edit().putString("updShown", r.version).apply()
                        showUpdateDialog(r)
                    }
                } else if (manual) {
                    toast(if (r == null) "Não foi possível verificar agora." else "Você já está na versão mais nova.")
                }
            }
        }.start()
    }

    private fun showUpdateDialog(r: Updater.Release) {
        val notes = Updater.plainNotes(r.notes).take(1500)
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Game Turbo v${r.version} disponível")
            .setMessage(if (notes.isBlank()) "Uma nova versão está pronta para instalar." else notes)
            .setPositiveButton("Atualizar") { _, _ -> downloadUpdate(r) }
            .setNeutralButton("Pelo navegador") { _, _ -> openIntents(Intent(Intent.ACTION_VIEW, Uri.parse(r.apkUrl))) }
            .setNegativeButton("Depois", null)
            .show()
    }

    private fun downloadUpdate(r: Updater.Release) {
        if (!packageManager.canRequestPackageInstalls()) {
            toast("Permita que o Game Turbo instale a atualização e toque em Atualizar de novo.")
            openIntents(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        try {
            File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), r.apkName).delete()
            val req = DownloadManager.Request(Uri.parse(r.apkUrl))
                .setTitle("Game Turbo v${r.version}")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, r.apkName)
            downloadId = getSystemService(DownloadManager::class.java).enqueue(req)
            toast("Baixando a v${r.version}…")
        } catch (e: Exception) {
            openIntents(Intent(Intent.ACTION_VIEW, Uri.parse(r.apkUrl)))
        }
    }

    private fun installDownloaded(id: Long) {
        val uri = try {
            getSystemService(DownloadManager::class.java).getUriForDownloadedFile(id)
        } catch (e: Exception) {
            null
        }
        if (uri == null) {
            toast("O download falhou. Tente pelo navegador.")
            return
        }
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        openIntents(i)
    }

    // =====================================================================
    // Perfil do jogo e Assistente
    // =====================================================================

    private fun formatPlayTime(ms: Long): String {
        val mins = ms / 60000
        return when {
            mins < 1 -> ""
            mins < 60 -> "$mins min jogados"
            else -> "${mins / 60} h ${mins % 60} min jogados"
        }
    }

    private fun showProfile(app: AppItem) {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(4), dp(20), dp(8))
        }
        fun group(title: String, opts: List<String>, key: String) {
            box.addView(tv(title, 13f, cMuted, fontMedium).apply { setPadding(dp(2), dp(14), 0, dp(8)) })
            box.addView(segmented(opts, prefs.getInt(key, 0)) { i -> prefs.edit().putInt(key, i).apply() })
        }
        group("Não Perturbe", listOf("Padrão", "Notificações", "Tudo", "Desligado"), "pDnd_${app.pkg}")
        group("Hibernar apps antes de jogar", listOf("Padrão", "Sim", "Não"), "pHib_${app.pkg}")
        group("Volume do jogo", listOf("Manter", "50%", "75%", "100%"), "pVol_${app.pkg}")
        box.addView(
            tv(
                "\"Notificações\" silencia avisos. \"Tudo\" bloqueia também as chamadas. " +
                    "\"Padrão\" segue as opções do Painel. O volume volta ao normal quando você sai do jogo.",
                12f, cFaint
            ).apply { setPadding(dp(2), dp(16), 0, 0) }
        )
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Perfil: ${app.label}")
            .setView(ScrollView(ctx).apply { addView(box) })
            .setPositiveButton("Pronto", null)
            .show()
    }

    private fun testAssistant() {
        if (!CleanerService.isEnabled(ctx)) {
            showAssistantSetup()
            return
        }
        val label = try {
            applicationInfo.loadLabel(packageManager).toString()
        } catch (e: Exception) {
            "Game Turbo"
        }
        val ok = CleanerService.start(
            listOf(CleanerService.Step(CleanerService.MODE_CACHE, packageName, label)),
            emptyMap(), 0L, null
        )
        if (!ok) toast("O Assistente ainda está iniciando. Tente de novo em instantes.")
    }

    private fun showAssistantReport() {
        val log = prefs.getString("a11yLog", "") ?: ""
        val header = "Aparelho: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} · " +
            "Game Turbo ${appVersion()}\n\n"
        val body = if (log.isBlank()) "Nenhuma falha registrada. O Assistente funcionou em todas as telas até agora." else log
        val full = header + body
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Relatório do Assistente")
            .setMessage(full)
            .setPositiveButton("Copiar") { _, _ ->
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Relatório Game Turbo", full))
                toast("Relatório copiado. É só colar na conversa.")
            }
            .setNeutralButton("Apagar") { _, _ -> prefs.edit().remove("a11yLog").apply() }
            .setNegativeButton("Fechar", null)
            .show()
    }

    // =====================================================================
    // Mapa do armazenamento e apps esquecidos
    // =====================================================================

    private fun partColor(label: String): Int = when (label) {
        "Apps" -> cAccent
        "Fotos" -> Color.parseColor("#60A5FA")
        "Vídeos" -> Color.parseColor("#F472B6")
        "Áudio" -> Color.parseColor("#FBBF24")
        else -> Color.parseColor("#5A5A64")
    }

    private fun loadStorageMap() {
        Thread {
            val m = try {
                Junk.storageMap(ctx)
            } catch (e: Exception) {
                null
            }
            runOnUiThread {
                storageMap = m
                renderStorageMap()
            }
        }.start()
    }

    private fun renderStorageMap() {
        if (!::storageBox.isInitialized) return
        val box = storageBox
        box.removeAllViews()
        val m = storageMap
        if (m == null) {
            box.addView(tv("Armazenamento", 13f, cMuted, fontMedium))
            box.addView(tv("Medindo…", 18f, cText).apply { setPadding(0, dp(4), 0, 0) })
            return
        }
        val used = m.total - m.free
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
        }
        head.addView(tv("${fmt(used)} usados", 20f, cText, fontMedium), lp(0, wrap, 1f))
        head.addView(tv("${fmt(m.free)} livres", 13f, cMuted))
        box.addView(head)
        val bar = StorageBarView(ctx).apply {
            setParts(m.parts.map { (it.second.toFloat() / m.total.coerceAtLeast(1L)) to partColor(it.first) }, cTrack)
        }
        box.addView(bar, lp(match, dp(12)).apply {
            topMargin = dp(14)
            bottomMargin = dp(8)
        })
        for ((label, bytes) in m.parts) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            row.addView(View(ctx).apply { background = surface(5, partColor(label), null) }, lp(dp(9), dp(9)))
            row.addView(tv(label, 14f, cMuted).apply { setPadding(dp(12), 0, 0, 0) }, lp(0, wrap, 1f))
            row.addView(tv(fmt(bytes), 14f, cText, fontMedium))
            box.addView(row)
        }
        if (!Junk.hasUsageAccess(ctx)) {
            box.addView(
                tv("Libere o acesso ao uso para ver quanto os apps ocupam.", 12f, cFaint)
                    .apply { setPadding(0, dp(8), 0, 0) }
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun isInstalled(pkg: String): Boolean = try {
        packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: Exception) {
        false
    }

    private fun loadForgotten() {
        if (forgottenLoading) return
        forgottenLoading = true
        renderForgotten()
        Thread {
            val list = try {
                Junk.forgottenApps(ctx)
            } catch (e: Exception) {
                emptyList()
            }
            runOnUiThread {
                forgotten = list
                forgottenLoading = false
                renderForgotten()
            }
        }.start()
    }

    private fun renderForgotten() {
        if (!::forgottenBox.isInitialized) return
        val box = forgottenBox
        box.removeAllViews()
        if (!Junk.hasUsageAccess(ctx)) {
            box.addView(
                permissionRow("Acesso ao uso", "Necessário para saber quais apps você não abre", false) {
                    openUsageAccess()
                }
            )
            return
        }
        val list = forgotten
        when {
            forgottenLoading -> box.addView(tv("Procurando…", 15f, cMuted))
            list == null -> {
                box.addView(tv("Apps que você não abre há mais de 30 dias e quanto espaço ocupam.", 13f, cMuted))
                box.addView(primaryButton("Procurar apps esquecidos") { loadForgotten() })
            }
            list.isEmpty() -> box.addView(tv("Nenhum app esquecido. Você usa tudo o que tem.", 14f, cGood))
            else -> {
                box.addView(tv(fmt(list.sumOf { it.size }), 24f, cText, fontMedium))
                box.addView(tv("em ${list.size} ${if (list.size == 1) "app" else "apps"} sem uso há mais de 30 dias", 12f, cMuted))
                box.addView(divider())
                val day = 24L * 3600 * 1000
                val now = System.currentTimeMillis()
                for (app in list.take(40)) {
                    val row = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(6), 0, dp(6))
                    }
                    val icon = try {
                        packageManager.getApplicationIcon(app.pkg)
                    } catch (e: Exception) {
                        null
                    }
                    row.addView(ImageView(ctx).apply { if (icon != null) setImageDrawable(icon) }, lp(dp(40), dp(40)))
                    val texts = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(12), 0, dp(10), 0)
                    }
                    texts.addView(tv(app.label, 15f, cText).apply {
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    })
                    val days = if (app.lastUsed > 0) (now - app.lastUsed) / day else -1L
                    val usedText = if (days in 0L..365L) "Sem uso há $days dias" else "Sem uso registrado"
                    texts.addView(tv("$usedText · ${fmt(app.size)}", 12f, cMuted).apply { setPadding(0, dp(2), 0, 0) })
                    row.addView(texts, lp(0, wrap, 1f))
                    row.addView(smallButton("Desinstalar") {
                        openIntents(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.pkg}")))
                    }.apply { (layoutParams as LinearLayout.LayoutParams).topMargin = 0 })
                    box.addView(row)
                }
            }
        }
    }

    // =====================================================================
    // Aparência e widget
    // =====================================================================

    private fun accentPicker(): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(4))
        }
        val current = prefs.getInt("accent", 0)
        GameMode.ACCENTS.forEachIndexed { i, hex ->
            val color = Color.parseColor(hex)
            val dot = View(ctx).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    if (i == current) setStroke(dp(3), cText)
                }
                contentDescription = GameMode.ACCENT_NAMES[i]
                setOnClickListener {
                    if (i != current) {
                        prefs.edit().putInt("accent", i).apply()
                        recreate()
                    }
                }
            }
            row.addView(dot, lp(dp(34), dp(34)).apply { marginEnd = dp(12) })
        }
        return row
    }

    private fun addWidget() {
        val m = AppWidgetManager.getInstance(this)
        if (m != null && m.isRequestPinAppWidgetSupported) {
            m.requestPinAppWidget(ComponentName(this, TurboWidget::class.java), null, null)
        } else {
            toast("Segure um espaço vazio da tela inicial › Widgets › Game Turbo.")
        }
    }

    private fun readFully(ins: InputStream, buf: ByteArray, max: Int): Int {
        var off = 0
        while (off < max) {
            val n = ins.read(buf, off, max - off)
            if (n < 0) break
            off += n
        }
        return off
    }

    /** Impressão digital rápida: início e fim do arquivo. */
    private fun quickHash(uri: Uri, size: Long): String? = try {
        contentResolver.openInputStream(uri)?.use { ins ->
            val md = MessageDigest.getInstance("MD5")
            val chunk = 65536
            val buf = ByteArray(chunk)
            val head = readFully(ins, buf, chunk)
            md.update(buf, 0, head)
            val tailStart = size - chunk
            if (tailStart > head) {
                var toSkip = tailStart - head
                while (toSkip > 0) {
                    val sk = ins.skip(toSkip)
                    if (sk <= 0) break
                    toSkip -= sk
                }
                val tail = readFully(ins, buf, chunk)
                md.update(buf, 0, tail)
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }
    } catch (e: Exception) {
        null
    }

    // =====================================================================
    // Gerenciador de apps
    // =====================================================================

    private fun cacheIgnore(): Set<String> = prefs.getStringSet("cacheIgnore", emptySet()) ?: emptySet()

    private fun buildApps(): View {
        val (scroll, col, sub) = page("Apps", "Carregando…")
        appsSub = sub
        if (!Junk.hasUsageAccess(ctx)) {
            col.addView(card().apply {
                addView(permissionRow("Acesso ao uso", "Para ver tamanho, tempo sem uso, tempo de tela e internet de cada app", false) {
                    openUsageAccess()
                })
            })
            col.addView(space(12))
        }
        col.addView(chips(listOf("Tamanho", "Cache", "Sem uso", "Tempo de tela", "Internet"), appSort) { i ->
            appSort = i
            renderAppList()
        })
        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(14), 0, dp(4))
        }
        bar.addView(
            tv(if (appSelectMode) "Toque para marcar os apps" else "Toque num app para ver as ações", 12f, cFaint),
            lp(0, wrap, 1f)
        )
        bar.addView(tv(if (appSelectMode) "Cancelar" else "Selecionar vários", 13f, cAccent, fontMedium).apply {
            setPadding(dp(10), dp(8), dp(2), dp(8))
            setOnClickListener {
                appSelectMode = !appSelectMode
                appSelected.clear()
                showTab(4)
            }
        })
        col.addView(bar)
        appActionBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(appActionBox)
        appListBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        col.addView(appListBox)
        renderAppList()
        if (appRows == null) loadAppRows()
        return scroll
    }

    private fun loadAppRows() {
        if (appsLoading) return
        appsLoading = true
        Thread {
            val rows = try {
                Junk.appRows(ctx)
            } catch (e: Exception) {
                emptyList()
            }
            val icons = HashMap<String, Drawable>()
            for (r in rows) {
                try {
                    icons[r.pkg] = packageManager.getApplicationIcon(r.pkg)
                } catch (e: Exception) {
                    // sem ícone
                }
            }
            runOnUiThread {
                appIcons.clear()
                appIcons.putAll(icons)
                appRows = rows
                appsLoading = false
                if (currentTab == 4) renderAppList()
            }
        }.start()
    }

    private fun lastUsedText(t: Long): String {
        if (t <= 0L) return "Sem registro"
        val days = (System.currentTimeMillis() - t) / (24L * 3600 * 1000)
        return when {
            days <= 0L -> "Hoje"
            days == 1L -> "Ontem"
            else -> "$days dias"
        }
    }

    private fun durationText(ms: Long): String {
        val mins = ms / 60000
        return when {
            mins < 1 -> "< 1 min"
            mins < 60 -> "$mins min"
            else -> "${mins / 60} h ${mins % 60} min"
        }
    }

    private fun renderAppList() {
        if (!::appListBox.isInitialized) return
        renderAppActions()
        val box = appListBox
        box.removeAllViews()
        val rows = appRows
        if (rows == null) {
            appsSub.text = "Carregando…"
            box.addView(tv("Medindo os apps…", 14f, cMuted).apply { setPadding(dp(2), dp(8), 0, 0) })
            return
        }
        appsSub.text = "${rows.size} apps · ${fmt(rows.sumOf { it.size })} no total"
        val sorted = when (appSort) {
            0 -> rows.sortedByDescending { it.size }
            1 -> rows.sortedByDescending { it.cache }
            2 -> rows.sortedBy { it.lastUsed }
            3 -> rows.sortedByDescending { it.screenTime }
            else -> rows.sortedByDescending { it.data }
        }
        val ignore = cacheIgnore()
        for (r in sorted.take(150)) {
            val (value, detail) = when (appSort) {
                0 -> fmt(r.size) to "Cache: ${fmt(r.cache)}"
                1 -> fmt(r.cache) to (if (r.pkg in ignore) "Nunca é limpo (exceção)" else "de cache")
                2 -> lastUsedText(r.lastUsed) to "Último uso · ocupa ${fmt(r.size)}"
                3 -> durationText(r.screenTime) to "de tela nos últimos 7 dias"
                else -> fmt(r.data) to "de internet nos últimos 30 dias"
            }
            box.addView(appRowView(r, value, detail))
        }
    }

    private fun appRowView(r: AppRow, value: String, detail: String): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(8), dp(2), dp(8))
            background = ripple(12)
        }
        var cb: CheckBox? = null
        if (appSelectMode) {
            cb = CheckBox(ctx).apply {
                isChecked = r.pkg in appSelected
                buttonTintList = ColorStateList(checkedStates, intArrayOf(cAccent, cFaint))
                setOnCheckedChangeListener { _, checked ->
                    if (checked) appSelected.add(r.pkg) else appSelected.remove(r.pkg)
                    renderAppActions()
                }
            }
            row.addView(cb)
        }
        row.addView(ImageView(ctx).apply { appIcons[r.pkg]?.let { setImageDrawable(it) } }, lp(dp(40), dp(40)))
        val texts = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(10), 0)
        }
        texts.addView(tv(r.label, 15f, cText).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        texts.addView(tv(detail, 12f, cMuted).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(2), 0, 0)
        })
        row.addView(texts, lp(0, wrap, 1f))
        row.addView(tv(value, 14f, cText, fontMedium))
        val box = cb
        row.setOnClickListener { if (box != null) box.toggle() else showAppActions(r) }
        return row
    }

    private fun renderAppActions() {
        if (!::appActionBox.isInitialized) return
        val box = appActionBox
        box.removeAllViews()
        if (!appSelectMode) return
        val n = appSelected.size
        val total = appRows?.filter { it.pkg in appSelected }?.sumOf { it.size } ?: 0L
        box.addView(tv(if (n == 0) "Nenhum app marcado" else "$n ${if (n == 1) "app marcado" else "apps marcados"} · ${fmt(total)}", 13f, cMuted).apply {
            setPadding(dp(2), dp(4), 0, 0)
        })
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        fun action(label: String, onClick: () -> Unit) {
            row.addView(smallButton(label, onClick).apply { alpha = if (n == 0) 0.4f else 1f }, lp(0, wrap, 1f).apply {
                marginEnd = dp(6)
                topMargin = dp(10)
            })
        }
        action("Desinstalar") { if (n > 0) uninstallMany(appSelected.toList()) }
        action("Hibernar") { if (n > 0) runAssistant(CleanerService.MODE_STOP, appSelected.toList()) }
        action("Limpar cache") { if (n > 0) runAssistant(CleanerService.MODE_CACHE, appSelected.toList()) }
        box.addView(row)
    }

    private fun labelOf(pkg: String): String =
        appRows?.firstOrNull { it.pkg == pkg }?.label ?: try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg
        }

    private fun runAssistant(mode: Int, pkgs: List<String>) {
        if (!CleanerService.isEnabled(ctx)) {
            showAssistantSetup()
            return
        }
        val steps = pkgs.map { CleanerService.Step(mode, it, labelOf(it)) }
        val est = if (mode == CleanerService.MODE_CACHE) {
            appRows?.filter { it.pkg in pkgs }?.associate { it.pkg to it.cache } ?: emptyMap()
        } else {
            emptyMap()
        }
        appSelectMode = false
        appSelected.clear()
        if (!CleanerService.start(steps, est, 0L, null)) toast("O Assistente ainda está iniciando. Tente de novo em instantes.")
    }

    private fun uninstallMany(pkgs: List<String>) {
        uninstallQueue.clear()
        uninstallQueue.addAll(pkgs)
        appSelectMode = false
        appSelected.clear()
        uninstallNext()
    }

    @Suppress("DEPRECATION")
    private fun uninstallNext() {
        val pkg = uninstallQueue.removeFirstOrNull()
        if (pkg == null) {
            appRows = appRows?.filter { isInstalled(it.pkg) }
            if (currentTab == 4) showTab(4)
            return
        }
        val i = Intent(Intent.ACTION_UNINSTALL_PACKAGE, Uri.parse("package:$pkg"))
            .putExtra(Intent.EXTRA_RETURN_RESULT, true)
        try {
            startActivityForResult(i, reqUninstall)
        } catch (e: Exception) {
            uninstallNext()
        }
    }

    private fun showAppActions(r: AppRow) {
        val hib = hibernateList()
        val ignore = cacheIgnore()
        val opts = arrayOf(
            "Abrir",
            "Limpar cache (${fmt(r.cache)})",
            "Hibernar agora",
            if (r.pkg in hib) "Tirar da lista de hibernação" else "Pôr na lista de hibernação",
            if (r.pkg in ignore) "Voltar a limpar o cache dele" else "Nunca limpar o cache dele",
            "Informações do app",
            "Desinstalar"
        )
        val extra = buildString {
            append(fmt(r.size))
            if (r.screenTime > 0) append(" · ${durationText(r.screenTime)} na semana")
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("${r.label} · $extra")
            .setItems(opts) { _, which ->
                when (which) {
                    0 -> packageManager.getLaunchIntentForPackage(r.pkg)?.let { openIntents(it) }
                    1 -> runAssistant(CleanerService.MODE_CACHE, listOf(r.pkg))
                    2 -> runAssistant(CleanerService.MODE_STOP, listOf(r.pkg))
                    3 -> {
                        val set = hib.toMutableSet()
                        if (r.pkg in set) set.remove(r.pkg) else set.add(r.pkg)
                        prefs.edit().putStringSet("hibList", set).apply()
                        toast(if (r.pkg in set) "${r.label} entrou na lista de hibernação" else "${r.label} saiu da lista de hibernação")
                    }
                    4 -> {
                        val set = ignore.toMutableSet()
                        if (r.pkg in set) set.remove(r.pkg) else set.add(r.pkg)
                        prefs.edit().putStringSet("cacheIgnore", set).apply()
                        toast(if (r.pkg in set) "O cache de ${r.label} não será mais limpo" else "O cache de ${r.label} volta a ser limpo")
                        renderAppList()
                    }
                    5 -> openIntents(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${r.pkg}")))
                    else -> uninstallMany(listOf(r.pkg))
                }
            }
            .show()
    }

    private fun chips(options: List<String>, selectedIdx: Int, onSelect: (Int) -> Unit): View {
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val items = mutableListOf<TextView>()
        fun paint(sel: Int) {
            items.forEachIndexed { i, t ->
                val on = i == sel
                t.background = if (on) surface(50, cText, null) else surface(50, cSurface, cBorder)
                t.setTextColor(if (on) cBg else cMuted)
            }
        }
        options.forEachIndexed { i, o ->
            val t = tv(o, 13f, cMuted, fontMedium).apply {
                setPadding(dp(14), dp(8), dp(14), dp(8))
                setOnClickListener {
                    paint(i)
                    onSelect(i)
                }
            }
            items.add(t)
            row.addView(t, lp(wrap, wrap).apply { marginEnd = dp(8) })
        }
        paint(selectedIdx)
        return HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    // =====================================================================
    // Fotos: otimizador, parecidas e ruins
    // =====================================================================

    private fun renderPhotoOptimizer() {
        if (!::photoBox.isInitialized) return
        val box = photoBox
        box.removeAllViews()
        box.addView(
            tv(
                "Reduz o tamanho das fotos grandes mantendo boa qualidade, a data, a orientação e a localização. " +
                    "As fotos originais são substituídas.",
                13f, cMuted
            )
        )
        box.addView(space(12))
        box.addView(segmented(listOf("Equilibrado", "Forte"), photoLevel) { i ->
            photoLevel = i
            renderPhotoOptimizer()
        })
        box.addView(
            tv(
                if (photoLevel == 0) "Até 4000 px, qualidade 85%: quase sem diferença visível."
                else "Até 2560 px, qualidade 75%: economiza mais, ótimo para fotos do dia a dia.",
                12f, cFaint
            ).apply { setPadding(dp(2), dp(8), 0, 0) }
        )
        val list = photoCandidates
        when {
            photoScanning -> box.addView(tv("Procurando fotos…", 14f, cMuted).apply { setPadding(0, dp(14), 0, 0) })
            list == null -> box.addView(primaryButton("Procurar fotos grandes") { scanPhotos() })
            list.isEmpty() -> box.addView(tv("Nenhuma foto grande para otimizar.", 14f, cGood).apply { setPadding(0, dp(14), 0, 0) })
            else -> {
                val total = list.sumOf { it.size }
                val est = (total * (if (photoLevel == 0) 0.45 else 0.65)).toLong()
                box.addView(tv("${list.size} fotos · ${fmt(total)}", 18f, cText, fontMedium).apply { setPadding(0, dp(14), 0, 0) })
                box.addView(tv("Economia estimada: cerca de ${fmt(est)}", 13f, cMuted))
                box.addView(primaryButton("Otimizar ${list.size} fotos") { requestPhotoWrite(list) })
            }
        }
    }

    private fun withMediaPermission(action: () -> Unit) {
        val missing = mediaPermissions().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty() && !askedMedia) {
            askedMedia = true
            mediaCallback = action
            requestPermissions(missing.toTypedArray(), reqMedia)
            return
        }
        action()
    }

    private fun scanPhotos() {
        withMediaPermission {
            photoScanning = true
            renderPhotoOptimizer()
            Thread {
                val list = queryMedia(
                    listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI),
                    "${MediaStore.MediaColumns.MIME_TYPE} = ? AND ${MediaStore.MediaColumns.SIZE} > ?",
                    arrayOf("image/jpeg", (1536L * 1024).toString())
                ).sortedByDescending { it.size }.take(500)
                runOnUiThread {
                    photoCandidates = list
                    photoScanning = false
                    renderPhotoOptimizer()
                }
            }.start()
        }
    }

    private fun requestPhotoWrite(list: List<MediaFile>) {
        try {
            val pi = MediaStore.createWriteRequest(contentResolver, list.map { it.uri })
            pendingPhotos = list
            startIntentSenderForResult(pi.intentSender, reqWrite, null, 0, 0, 0)
        } catch (e: Exception) {
            toast("Não foi possível pedir permissão para editar as fotos.")
        }
    }

    private fun runPhotoOptimize(list: List<MediaFile>) {
        photoCancel = false
        val (maxDim, quality) = if (photoLevel == 0) 4000 to 85 else 2560 to 75
        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Otimizando fotos")
            .setMessage("Preparando…")
            .setCancelable(false)
            .setNegativeButton("Parar") { _, _ -> photoCancel = true }
            .show()
        Thread {
            var saved = 0L
            var done = 0
            for (f in list) {
                if (photoCancel) break
                saved += try {
                    compressPhoto(f.uri, f.size, maxDim, quality)
                } catch (e: Throwable) {
                    0L
                }
                done++
                val msg = "Foto $done de ${list.size}\n${fmt(saved)} economizados"
                runOnUiThread { dialog.setMessage(msg) }
            }
            runOnUiThread {
                try {
                    dialog.dismiss()
                } catch (e: Exception) {
                    // já fechado
                }
                AutoClean.addFreed(ctx, saved, "Fotos otimizadas")
                photoCandidates = null
                renderPhotoOptimizer()
                showRunSummary(CleanerService.RunResult(0, 0, saved, photoCancel))
            }
        }.start()
    }

    private val exifTags = listOf(
        ExifInterface.TAG_ORIENTATION, ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF, ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP
    )

    /** Recomprime uma foto JPEG. Retorna quantos bytes economizou (0 se não valeu a pena). */
    private fun compressPhoto(uri: Uri, oldSize: Long, maxDim: Int, quality: Int): Long {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return 0L
        var sample = 1
        while (max(w, h) / (sample * 2) >= maxDim) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return 0L
        val longSide = max(decoded.width, decoded.height)
        val bmp = if (longSide > maxDim) {
            val s = maxDim.toFloat() / longSide
            val scaled = Bitmap.createScaledBitmap(decoded, (decoded.width * s).toInt(), (decoded.height * s).toInt(), true)
            if (scaled != decoded) decoded.recycle()
            scaled
        } else {
            decoded
        }
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
        bmp.recycle()
        val bytes = out.toByteArray()
        if (bytes.size >= oldSize * 0.85) return 0L

        val attrs = HashMap<String, String>()
        try {
            contentResolver.openInputStream(uri)?.use { ins ->
                val ex = ExifInterface(ins)
                for (tag in exifTags) ex.getAttribute(tag)?.let { attrs[tag] = it }
            }
        } catch (e: Exception) {
            // sem metadados
        }
        val written = contentResolver.openOutputStream(uri, "wt")?.use {
            it.write(bytes)
            true
        } ?: false
        if (!written) return 0L
        if (attrs.isNotEmpty()) {
            try {
                contentResolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                    val ex = ExifInterface(pfd.fileDescriptor)
                    attrs.forEach { (k, v) -> ex.setAttribute(k, v) }
                    ex.saveAttributes()
                }
            } catch (e: Exception) {
                // foto otimizada, metadados não copiados
            }
        }
        return oldSize - bytes.size
    }

    private class PhotoStats(val hash: Long, val lum: Double, val sharp: Double)

    private fun lumOf(c: Int): Double =
        0.299 * ((c shr 16) and 0xff) + 0.587 * ((c shr 8) and 0xff) + 0.114 * (c and 0xff)

    /** Brilho, nitidez e impressão visual (dHash) a partir da miniatura. */
    private fun photoStats(uri: Uri): PhotoStats? = try {
        val thumb = contentResolver.loadThumbnail(uri, Size(256, 256), null)
        val n = 128
        val small = Bitmap.createScaledBitmap(thumb, n, n, true)
        val px = IntArray(n * n)
        small.getPixels(px, 0, n, 0, 0, n, n)
        val g = DoubleArray(px.size) { lumOf(px[it]) }
        val mean = g.average()
        var sum = 0.0
        var sumSq = 0.0
        var count = 0
        for (y in 1 until n - 1) {
            for (x in 1 until n - 1) {
                val i = y * n + x
                val l = g[i - 1] + g[i + 1] + g[i - n] + g[i + n] - 4 * g[i]
                sum += l
                sumSq += l * l
                count++
            }
        }
        val variance = sumSq / count - (sum / count) * (sum / count)
        val tiny = Bitmap.createScaledBitmap(thumb, 9, 8, true)
        var hash = 0L
        var bit = 0
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                if (lumOf(tiny.getPixel(x, y)) > lumOf(tiny.getPixel(x + 1, y))) hash = hash or (1L shl bit)
                bit++
            }
        }
        if (small != thumb) small.recycle()
        if (tiny != thumb) tiny.recycle()
        thumb.recycle()
        PhotoStats(hash, mean, variance)
    } catch (e: Throwable) {
        null
    }

    private fun recentPhotos(): List<MediaFile> =
        queryMedia(
            listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI),
            "${MediaStore.MediaColumns.SIZE} > ?",
            arrayOf("0")
        ).filterNot { it.folder.contains("Screenshot", ignoreCase = true) }
            .sortedByDescending { it.date }
            .take(1500)

    /** Fotos tiradas em sequência e quase iguais. A mais nítida de cada série fica marcada como a melhor. */
    private fun findSimilar(): List<MediaFile> {
        val photos = recentPhotos().sortedBy { it.date }
        val stats = photos.map { photoStats(it.uri) }
        val groups = mutableListOf<List<Int>>()
        var current = mutableListOf<Int>()
        for (i in photos.indices) {
            val s = stats[i] ?: continue
            val last = current.lastOrNull()
            val ls = if (last != null) stats[last] else null
            val similar = last != null && ls != null &&
                abs(photos[i].date - photos[last].date) <= 600 &&
                java.lang.Long.bitCount(s.hash xor ls.hash) <= 10
            if (similar) {
                current.add(i)
            } else {
                if (current.size > 1) groups.add(current)
                current = mutableListOf(i)
            }
        }
        if (current.size > 1) groups.add(current)

        val out = mutableListOf<MediaFile>()
        groups.sortedByDescending { g -> g.sumOf { photos[it].size } }.forEachIndexed { gi, g ->
            val best = g.maxByOrNull { stats[it]?.sharp ?: 0.0 } ?: g.first()
            val ordered = listOf(best) + g.filter { it != best }
            for (i in ordered) {
                val f = photos[i]
                out.add(f.copy(group = gi, original = i == best, note = if (i == best) "Melhor da série" else ""))
            }
        }
        return out
    }

    /** Fotos muito escuras ou desfocadas (sugestões, nada vem marcado). */
    private fun findBad(): List<MediaFile> {
        val out = mutableListOf<MediaFile>()
        for (f in recentPhotos()) {
            val s = photoStats(f.uri) ?: continue
            when {
                s.lum < 22.0 -> out.add(f.copy(note = "Muito escura"))
                s.sharp < 25.0 && s.lum > 35.0 -> out.add(f.copy(note = "Desfocada"))
            }
        }
        return out.sortedByDescending { it.size }
    }

    // =====================================================================
    // Área de transferência e histórico
    // =====================================================================

    private fun clearClipboard(): Boolean = try {
        getSystemService(ClipboardManager::class.java).clearPrimaryClip()
        true
    } catch (e: Exception) {
        false
    }

    private fun showHistory() {
        val items = AutoClean.history(ctx)
        val df = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.getDefault())
        val msg = if (items.isEmpty()) {
            "Nenhuma limpeza registrada ainda."
        } else {
            items.joinToString("\n") { (t, l, b) -> "${df.format(java.util.Date(t))} · $l · ${fmt(b)}" } +
                "\n\nTotal liberado: ${fmt(AutoClean.totalFreed(ctx))}"
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Histórico de limpezas")
            .setMessage(msg)
            .setPositiveButton("OK", null)
            .show()
    }

    // =====================================================================
    // Helpers de interface
    // =====================================================================

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun fmt(bytes: Long): String = Formatter.formatShortFileSize(this, bytes)

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)

    private fun alpha(c: Int, a: Int) = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

    private fun openIntents(vararg intents: Intent) {
        for (i in intents) {
            try {
                startActivity(i)
                return
            } catch (e: Exception) {
                // tenta a próxima
            }
        }
        toast("Essa opção não existe no seu celular.")
    }

    private fun tv(s: String, size: Float, color: Int, font: Typeface = Typeface.DEFAULT): TextView =
        TextView(ctx).apply {
            text = s
            textSize = size
            setTextColor(color)
            typeface = font
        }

    private fun surface(radius: Int, fill: Int, stroke: Int?): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radius).toFloat()
            if (stroke != null) setStroke(1, stroke)
        }

    private fun ripple(radius: Int, content: Drawable? = null): RippleDrawable =
        RippleDrawable(
            ColorStateList.valueOf(Color.argb(36, 255, 255, 255)),
            content,
            surface(radius, Color.WHITE, null)
        )

    private fun page(title: String, subtitle: String): Triple<ScrollView, LinearLayout, TextView> {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(32))
        }
        col.addView(tv(title, 30f, cText, fontMedium))
        val sub = tv(subtitle, 14f, cMuted).apply { setPadding(0, dp(4), 0, dp(20)) }
        col.addView(sub)
        val scroll = ScrollView(ctx).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(col)
        }
        return Triple(scroll, col, sub)
    }

    private fun card(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = surface(18, cSurface, cBorder)
        setPadding(dp(16), dp(16), dp(16), dp(16))
        layoutParams = lp(match, wrap)
    }

    private fun section(title: String): TextView =
        tv(title.uppercase(), 11f, cFaint, fontMedium).apply {
            letterSpacing = 0.12f
            setPadding(dp(4), dp(26), 0, dp(10))
        }

    private fun divider(margin: Int = 14): View = View(ctx).apply {
        setBackgroundColor(cBorder)
        layoutParams = lp(match, 1).apply {
            topMargin = dp(margin)
            bottomMargin = dp(margin)
        }
    }

    private fun space(h: Int): View = View(ctx).apply { layoutParams = lp(match, dp(h)) }

    private fun primaryButton(s: String, onClick: () -> Unit): TextView = TextView(ctx).apply {
        text = s
        textSize = 15f
        setTextColor(cBg)
        typeface = fontMedium
        gravity = Gravity.CENTER
        background = RippleDrawable(
            ColorStateList.valueOf(Color.argb(40, 0, 0, 0)),
            surface(12, cText, null),
            null
        )
        setPadding(dp(12), dp(14), dp(12), dp(14))
        layoutParams = lp(match, wrap).apply { topMargin = dp(16) }
        setOnClickListener { onClick() }
    }

    private fun dangerButton(s: String, onClick: () -> Unit): TextView = TextView(ctx).apply {
        text = s
        textSize = 15f
        setTextColor(cBad)
        typeface = fontMedium
        gravity = Gravity.CENTER
        background = RippleDrawable(
            ColorStateList.valueOf(alpha(cBad, 50)),
            surface(12, alpha(cBad, 22), alpha(cBad, 120)),
            null
        )
        setPadding(dp(12), dp(14), dp(12), dp(14))
        layoutParams = lp(match, wrap).apply { topMargin = dp(16) }
        setOnClickListener { onClick() }
    }

    private fun pill(s: String, color: Int): TextView =
        tv(s, 11f, color, fontMedium).apply {
            letterSpacing = 0.04f
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = surface(50, alpha(color, 38), null)
        }

    private fun updatePill(p: TextView, s: String, color: Int) {
        p.text = s
        p.setTextColor(color)
        p.background = surface(50, alpha(color, 38), null)
    }

    private fun styledSwitch(): Switch = Switch(ctx).apply {
        thumbTintList = ColorStateList(checkedStates, intArrayOf(Color.WHITE, cMuted))
        trackTintList = ColorStateList(checkedStates, intArrayOf(cAccent, cTrack))
    }

    private fun textsColumn(title: String, subtitle: String): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, dp(12), 0)
            addView(tv(title, 15f, cText))
            addView(tv(subtitle, 12.5f, cMuted).apply { setPadding(0, dp(2), 0, 0) })
        }

    private fun switchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(textsColumn(title, subtitle), lp(0, wrap, 1f))
        val sw = styledSwitch().apply {
            isChecked = checked
            setOnCheckedChangeListener { _, v -> onChange(v) }
        }
        row.addView(sw)
        return row
    }

    private fun settingRow(title: String, subtitle: String, onClick: () -> Unit): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
            background = ripple(10)
            setOnClickListener { onClick() }
        }
        row.addView(textsColumn(title, subtitle), lp(0, wrap, 1f))
        row.addView(tv("›", 24f, cFaint))
        return row
    }

    private fun infoRow(key: String, value: String): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(tv(key, 14f, cMuted), lp(0, wrap, 1f))
        row.addView(tv(value, 14f, cText, fontMedium).apply {
            gravity = Gravity.END
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, lp(0, wrap, 1.4f))
        return row
    }

    private fun segmented(options: List<String>, selectedIdx: Int, onSelect: (Int) -> Unit): LinearLayout {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            background = surface(12, cSurface, cBorder)
            setPadding(dp(3), dp(3), dp(3), dp(3))
            layoutParams = lp(match, wrap)
        }
        val items = mutableListOf<TextView>()
        fun paint(sel: Int) {
            items.forEachIndexed { i, t ->
                val on = i == sel
                t.background = if (on) surface(9, cText, null) else null
                t.setTextColor(if (on) cBg else cMuted)
            }
        }
        options.forEachIndexed { i, o ->
            val t = tv(o, 13f, cMuted, fontMedium).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(4), dp(9), dp(4), dp(9))
                setOnClickListener {
                    paint(i)
                    onSelect(i)
                }
            }
            items.add(t)
            box.addView(t, lp(0, wrap, 1f))
        }
        paint(selectedIdx)
        return box
    }

    private fun emptyState(title: String, subtitle: String): View = card().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(20), dp(28), dp(20), dp(28))
        addView(tv(title, 16f, cText, fontMedium).apply { gravity = Gravity.CENTER })
        addView(tv(subtitle, 13f, cMuted).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        })
    }
}
