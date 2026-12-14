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
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.media.ExifInterface
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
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
import android.widget.SeekBar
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


    private class Shortcut(val title: String, val subtitle: String, val action: () -> Unit)

    // ---------------- Paleta ----------------
    private val cBg = Color.parseColor("#0B0B0D")
    private val cSurface = Color.parseColor("#1C1D22")
    private val cBorder = Color.parseColor("#2A2B31")
    private val cTrack = Color.parseColor("#2E2F36")
    private val cText = Color.parseColor("#F4F4F5")
    private val cMuted = Color.parseColor("#8B8B94")
    private val cFaint = Color.parseColor("#5A5A64")
    private var cAccent = Color.parseColor("#8B5CF6")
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
    private val media by lazy { Media(applicationContext) }
    private val prefs by lazy { getSharedPreferences("turbo", MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var content: FrameLayout
    private lateinit var bottomBar: LinearLayout
    private var onboardingStep = -1
    private var downloadId = -1L
    private val navIcons = mutableListOf<ImageView>()
    private val navItems = mutableListOf<View>()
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

    // Painel novo
    private lateinit var gauge: GaugeView
    private lateinit var dashPing: TextView
    private lateinit var dashTemp: TextView
    private var wifiViews: NetViews? = null
    private var cellViews: NetViews? = null
    private lateinit var launcherGrid: LinearLayout
    private var subPage: String? = null
    private var gfx: GfxInfo? = null
    private var gfxRunning = false
    private lateinit var gfxBox: LinearLayout

    // Tarefas em segundo plano
    private val taskListener: () -> Unit = { onTasksChanged() }
    private var lastTask: String? = null
    private lateinit var taskBanner: LinearLayout
    private lateinit var bannerTitle: TextView
    private lateinit var bannerStatus: TextView
    private lateinit var bannerBar: ProgressBar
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
        root.addView(buildTaskBanner(), lp(match, wrap))
        bottomBar = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        val nav = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = surface(26, Color.parseColor("#16171B"), cBorder)
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        val defs = listOf(
            Triple("Painel", R.drawable.ic_nav_dash, 0),
            Triple("Jogos", R.drawable.ic_nav_games, 1),
            Triple("Apps", R.drawable.ic_nav_apps, 4),
            Triple("Limpeza", R.drawable.ic_nav_clean, 2),
            Triple("Ajustes", R.drawable.ic_nav_tools, 3)
        )
        defs.forEach { (name, icon, i) ->
            val item = FrameLayout(ctx).apply {
                contentDescription = name
                setOnClickListener { showTab(i) }
            }
            val iv = ImageView(ctx).apply { setImageResource(icon) }
            item.addView(iv, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
            navIcons.add(iv)
            navItems.add(item)
            navTabs.add(i)
            nav.addView(item, lp(0, dp(46), 1f).apply {
                marginStart = dp(3)
                marginEnd = dp(3)
            })
        }
        bottomBar.addView(nav, lp(match, wrap).apply {
            setMargins(dp(14), dp(4), dp(14), dp(10))
        })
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
            val tab = intent?.getIntExtra("openTab", -1) ?: -1
            showTab(if (intent?.getBooleanExtra("openClean", false) == true) 2 else if (tab >= 0) tab else 0)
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
        val tab = intent.getIntExtra("openTab", -1)
        if (onboardingStep < 0 && tab >= 0) showTab(tab)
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
        if (currentTab == 0 && subPage == null) {
            startRefresh()
            startNetLoop()
        } else if (subPage == "options") {
            startRefresh()
        }
        Tasks.appVisible = true
        Tasks.addListener(taskListener)
        onTasksChanged()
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
        Tasks.appVisible = false
        Tasks.removeListener(taskListener)
        stopNetLoop()
    }

    private fun showTab(i: Int) {
        currentTab = i
        subPage = null
        if (::bottomBar.isInitialized && onboardingStep < 0) bottomBar.visibility = View.VISIBLE
        stopNetLoop()
        navIcons.forEachIndexed { j, iv ->
            val c = if (navTabs[j] == i) cAccent else cFaint
            iv.imageTintList = ColorStateList.valueOf(c)
            navItems[j].background = if (navTabs[j] == i) {
                RippleDrawable(ColorStateList.valueOf(alpha(cAccent, 60)), surface(18, alpha(cAccent, 34), null), null)
            } else {
                ripple(18)
            }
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
        if (i == 0) {
            startRefresh()
            startNetLoop()
        }
    }

    private fun startRefresh() {
        handler.removeCallbacks(refresher)
        handler.post(refresher)
    }

    // =====================================================================
    // Painel
    // =====================================================================

    private fun buildDashboard(): View {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(6))
        }

        val upd = savedRelease()
        if (upd != null) {
            col.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = surface(16, alpha(cAccent, 30), alpha(cAccent, 120))
                setPadding(dp(14), dp(9), dp(10), dp(9))
                addView(tv("Versão ${upd.version} disponível", 13f, cText, fontMedium), lp(0, wrap, 1f))
                addView(tv("ATUALIZAR", 12f, cAccent, Typeface.DEFAULT_BOLD).apply { setPadding(dp(8), dp(2), dp(4), dp(2)) })
                setOnClickListener { showUpdateDialog(upd) }
            }, lp(match, wrap).apply { bottomMargin = dp(10) })
        }

        // Painel de controle
        val hero = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = surface(28, cSurface, null)
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(View(ctx), lp(dp(26), 1))
        head.addView(tv("PAINEL DE CONTROLE", 15f, cText, Typeface.DEFAULT_BOLD).apply {
            letterSpacing = 0.2f
            gravity = Gravity.CENTER
            maxLines = 1
        }, lp(0, wrap, 1f))
        head.addView(icon(R.drawable.ic_settings, cAccent).apply {
            contentDescription = "Opções"
            setOnClickListener { openSub("options") }
        }, lp(dp(26), dp(26)))
        hero.addView(head)
        val stats = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        dashPing = tv("--", 18f, cText, Typeface.DEFAULT_BOLD)
        stats.addView(statBubble(R.drawable.ic_speed, dashPing, "PING"), lp(0, wrap, 1f))
        val mid = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        gauge = GaugeView(ctx).apply { track = cTrack }
        mid.addView(gauge, lp(dp(124), dp(124)))
        mid.addView(tv("MEMÓRIA", 12f, cMuted, Typeface.DEFAULT_BOLD).apply {
            letterSpacing = 0.2f
            setPadding(0, dp(2), 0, 0)
        })
        stats.addView(mid, lp(wrap, wrap))
        dashTemp = tv("--", 18f, cText, Typeface.DEFAULT_BOLD)
        stats.addView(statBubble(R.drawable.ic_flame, dashTemp, "TEMP"), lp(0, wrap, 1f))
        hero.addView(stats)
        col.addView(hero, lp(match, wrap))

        // Modo Jogo em destaque: otimiza tudo e liga com 1 toque
        col.addView(gameModeButton(), lp(match, wrap).apply { topMargin = dp(10) })

        // Atalhos
        val tiles = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        tiles.addView(tile(R.drawable.ic_nav_clean, "LIMPAR", false) { quickOptimize() }, tileLp())
        tiles.addView(tile(R.drawable.ic_crosshair, "MIRA", prefs.getBoolean("xhair", false)) { openSub("xhair") }, tileLp())
        tiles.addView(tile(R.drawable.ic_hud, "HUD", prefs.getBoolean("hud", false)) { openSub("hud") }, tileLp())
        tiles.addView(tile(R.drawable.ic_tune, "GFX", false) { openSub("gfx") }, tileLp())
        tiles.addView(tile(R.drawable.ic_wifi, "REDE", false) { openSub("network") }, tileLp())
        col.addView(tiles)

        // Redes
        val nets = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val w = netCard(R.drawable.ic_wifi, "Wi-Fi")
        val m = netCard(R.drawable.ic_signal, "Móvel")
        wifiViews = w
        cellViews = m
        w.root.setOnClickListener { openSub("network") }
        m.root.setOnClickListener { openSub("network") }
        nets.addView(w.root, lp(0, wrap, 1f).apply { marginEnd = dp(5) })
        nets.addView(m.root, lp(0, wrap, 1f).apply { marginStart = dp(5) })
        col.addView(nets)

        // Lançador de jogos: ocupa o espaço que sobrar
        val launcher = FrameLayout(ctx)
        val lcard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = surface(28, cSurface, null)
            setPadding(dp(8), dp(22), dp(8), dp(6))
        }
        launcherGrid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        lcard.addView(launcherGrid)
        launcher.addView(lcard, FrameLayout.LayoutParams(match, match).apply { topMargin = dp(16) })
        launcher.addView(tv("LANÇADOR DE JOGOS", 12f, cBg, Typeface.DEFAULT_BOLD).apply {
            letterSpacing = 0.15f
            background = surface(14, cAccent, null)
            setPadding(dp(24), dp(8), dp(24), dp(8))
        }, FrameLayout.LayoutParams(wrap, wrap, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        launcher.addView(tv("Ver todos", 12f, cAccent, Typeface.DEFAULT_BOLD).apply {
            setPadding(dp(10), dp(6), dp(10), dp(6))
            setOnClickListener { showTab(1) }
        }, FrameLayout.LayoutParams(wrap, wrap, Gravity.TOP or Gravity.END).apply {
            topMargin = dp(22)
            marginEnd = dp(10)
        })
        col.addView(launcher, lp(match, 0, 1f).apply { topMargin = dp(4) })
        renderLauncher()
        if (appsCache.isEmpty()) {
            Thread {
                val apps = loadApps()
                runOnUiThread {
                    appsCache = apps
                    if (currentTab == 0 && subPage == null) renderLauncher()
                }
            }.start()
        }

        // Controles rápidos
        val quick = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            background = surface(28, cSurface, null)
            setPadding(dp(4), dp(12), dp(4), dp(10))
        }
        quick.addView(quickToggle(R.drawable.ic_dnd, "NÃO PERTURBE", isGameOn()) {
            setGameMode(!isGameOn(), true)
            showTab(0)
        }, lp(0, wrap, 1f))
        quick.addView(quickToggle(R.drawable.ic_brightness, "BRILHO", false) { showBrightness() }, lp(0, wrap, 1f))
        quick.addView(quickToggle(R.drawable.ic_wifi, "WI-FI", false) {
            openIntents(Intent(Settings.Panel.ACTION_WIFI), Intent(Settings.ACTION_WIFI_SETTINGS))
        }, lp(0, wrap, 1f))
        quick.addView(quickToggle(R.drawable.ic_battery, "BATERIA", false) {
            openIntents(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        }, lp(0, wrap, 1f))
        col.addView(quick, lp(match, wrap).apply { topMargin = dp(10) })

        refreshGameUi()
        updateStats()
        return col
    }

    /** Opções do Painel: Modo Jogo, temperatura e dispositivo (antes ficavam no fim do Painel). */
    private fun buildOptions(): View {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(32))
        }
        col.addView(subHeader("OPÇÕES"))
        col.addView(section("Recursos"))
        col.addView(card().apply {
            setPadding(dp(16), dp(6), dp(12), dp(6))
            addView(settingRow("Histórico de partidas", "Resumo de cada partida") { openSub("sessions") })
            addView(divider(4))
            addView(settingRow("HUD de jogo", "Temperatura, bateria, ping e mais por cima do jogo") { openSub("hud") })
            addView(divider(4))
            addView(settingRow("Mira na tela", "Estilo, cor, tamanho e posição") { openSub("xhair") })
            addView(divider(4))
            addView(settingRow("Central de rede", "Velocidade da internet e DNS mais rápido") { openSub("network") })
            addView(divider(4))
            addView(settingRow("Ferramenta GFX", "Recomendações e teste de estabilidade") { openSub("gfx") })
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
                    "Liga sozinho quando você joga pelo Overdrive",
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
        return ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
            addView(col)
        }
    }

    private fun subHeader(title: String): View {
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(22), dp(4), dp(8))
        }
        head.addView(icon(R.drawable.ic_back, cAccent).apply { setOnClickListener { closeSub() } }, lp(dp(30), dp(30)))
        head.addView(tv(title, 20f, cText, Typeface.DEFAULT_BOLD).apply {
            letterSpacing = 0.14f
            setPadding(dp(16), 0, 0, 0)
        })
        return head
    }

    private fun updateStats() {
        if (currentTab != 0 || subPage == "gfx") return
        val dash = subPage == null && ::gauge.isInitialized
        val card = ::tempValue.isInitialized

        val am = getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val ramUsed = mi.totalMem - mi.availMem
        val ramPct = if (mi.totalMem > 0) (ramUsed * 100 / mi.totalMem).toInt() else 0
        if (dash) gauge.set(
            ramPct / 100f, "$ramPct%",
            String.format("%.1fG/%.0fG", ramUsed / 1e9, Math.ceil(mi.totalMem / 1e9)),
            if (ramPct >= 85) cWarn else cAccent
        )

        val b = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (b != null) {
            val temp = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
            if (card) tempValue.text = String.format("%.1f °C", temp)
            if (dash) dashTemp.text = String.format("%.0f°C", temp)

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
                    if (card) {
                        updatePill(tempPill, "Normal", cGood)
                        tempHint.text = "Temperatura ideal para jogar."
                    }
                    if (dash) dashTemp.setTextColor(cText)
                }
                1 -> {
                    if (card) {
                        updatePill(tempPill, "Morno", cWarn)
                        tempHint.text = "Tire a capinha e evite jogar carregando para não perder desempenho."
                    }
                    if (dash) dashTemp.setTextColor(cWarn)
                }
                else -> {
                    if (card) {
                        updatePill(tempPill, "Quente", cBad)
                        tempHint.text = "O sistema já está reduzindo o desempenho. Deixe esfriar um pouco."
                    }
                    if (dash) dashTemp.setTextColor(cBad)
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
                toast("Ative o Overdrive na lista do Não Perturbe e volte aqui.")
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
        val sessions = GameMode.sessions(ctx)
        col.addView(card().apply {
            setPadding(dp(16), dp(6), dp(12), dp(6))
            addView(settingRow(
                "Histórico de partidas",
                if (sessions.isEmpty()) "Tempo, bateria, temperatura e ping de cada partida"
                else "${sessions.size} partidas · última: ${sessions.first().optString("label")}"
            ) { openSub("sessions") })
        })
        col.addView(space(12))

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
            box.addView(backgroundHint())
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
        if (Tasks.running != null) {
            toast("Espere a tarefa atual terminar.")
            return
        }
        ensureNotifPermission()
        if (TaskService.start(ctx, TaskService.ANALYZE)) {
            analyzed = false
            analyzing = true
            analysisTitle = "Analisando…"
            analysisStatus = "Preparando…"
            renderAnalysis()
        }
    }

    private fun cleanSelectedJunk() {
        val cats = junkCats.filter { it.id in junkSelected && it.count > 0 }
        val doCache = "cache" in junkSelected && CleanerService.isEnabled(ctx) && cacheApps.isNotEmpty()
        if (cats.isEmpty() && !doCache) {
            toast("Selecione algo para limpar.")
            return
        }
        if (Tasks.running != null) {
            toast("Espere a tarefa atual terminar.")
            return
        }
        Tasks.cleanCats = cats
        Tasks.cleanCacheApps = if (doCache) cacheApps.take(40) else emptyList()
        ensureNotifPermission()
        if (TaskService.start(ctx, TaskService.CLEAN)) {
            analyzing = true
            analyzed = false
            analysisTitle = "Limpando…"
            analysisStatus = "Apagando arquivos"
            junkCats = emptyList()
            cacheApps = emptyList()
            junkSelected.clear()
            renderAnalysis()
        }
    }

    private fun showRunSummary(r: CleanerService.RunResult) {
        val lines = mutableListOf("${fmt(r.freed)} liberados")
        if (r.cacheCleared > 0) lines.add("Cache limpo em ${r.cacheCleared} ${if (r.cacheCleared == 1) "app" else "apps"}")
        if (r.stopped > 0) lines.add("${r.stopped} ${if (r.stopped == 1) "app hibernado" else "apps hibernados"}")
        if (r.cancelled) lines.add("Interrompido antes do fim")
        val msg = lines.joinToString("\n") { "• $it" } +
            "\n\nTotal liberado pelo Overdrive: ${fmt(AutoClean.totalFreed(ctx))}"
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (r.cancelled) "Interrompido" else if (isGameOn()) "Pronto para jogar" else "Limpeza concluída")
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
            "3. Escolha Overdrive: Assistente de limpeza e ative\n\n" +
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
        if (!CleanerService.isRunning()) {
            if (next == null) showAssistantNotRunning()
            return false
        }
        val ok = CleanerService.start(steps, emptyMap(), 0L, next)
        if (!ok && next == null) toast("O Assistente já está trabalhando. Espere terminar.")
        return ok
    }

    // ---------------- Otimização rápida ----------------

    private fun quickOptimize() {
        if (Tasks.running != null) {
            toast("Espere a tarefa atual terminar.")
            return
        }
        clearClipboard()
        ensureNotifPermission()
        if (TaskService.start(ctx, TaskService.QUICK)) {
            toast("Otimizando em segundo plano. Pode sair do app: eu aviso quando terminar.")
        }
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
        if (requestCode == reqNotif) {
            if (onboardingStep >= 0) showOnboarding(onboardingStep) else if (currentTab == 3) showTab(3)
            return
        }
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
        if (Tasks.running != null) {
            toast("Espere a tarefa atual terminar.")
            return
        }
        Tasks.findMode = cleanMode
        Tasks.findMinBytes = thresholds[thresholdIdx] * 1024 * 1024
        ensureNotifPermission()
        if (TaskService.start(ctx, TaskService.FIND)) {
            scanning = true
            selected.clear()
            renderResults()
        }
    }

    private fun renderResults() {
        if (!::resultBox.isInitialized) return
        thumbGen++
        resultBox.removeAllViews()

        if (scanning) {
            resultBox.addView(tv(if (Tasks.running == TaskService.FIND) Tasks.status else "Procurando…", 14f, cMuted).apply {
                gravity = Gravity.CENTER
            }, lp(match, wrap))
            resultBox.addView(backgroundHint())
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
            addView(settingRow("Testar o Assistente", "Limpa o cache do próprio Overdrive para ver se funciona") { testAssistant() })
            addView(divider(4))
            addView(settingRow("Relatório do Assistente", "Veja e copie onde ele falhou no seu celular") { showAssistantReport() })
        })

        col.addView(section("Notificações"))
        col.addView(card().apply {
            if (!Notifs.canPost(ctx)) {
                addView(permissionRow("Permitir notificações", "Para mostrar o progresso e avisar quando as tarefas terminarem", false) {
                    requestNotifications()
                })
                addView(divider())
            }
            addView(
                switchRow(
                    "Avisar quando terminar",
                    "Análises, limpezas e otimizações continuam com o app fechado e avisam no fim",
                    prefs.getBoolean("notifyDone", true)
                ) { v -> prefs.edit().putBoolean("notifyDone", v).apply() }
            )
            addView(divider())
            addView(
                switchRow(
                    "Alerta de temperatura no jogo",
                    "Avisa se o celular passar de 43 °C durante a partida (usa o Assistente)",
                    prefs.getBoolean("tempAlert", true)
                ) { v ->
                    prefs.edit().putBoolean("tempAlert", v).apply()
                    if (v && !CleanerService.isEnabled(ctx)) showAssistantSetup()
                }
            )
            addView(divider())
            addView(
                switchRow(
                    "Resumo da partida",
                    "Ao sair de um jogo, mostra tempo, bateria gasta, temperatura e ping",
                    prefs.getBoolean("sessionReport", true)
                ) { v -> prefs.edit().putBoolean("sessionReport", v).apply() }
            )
            addView(divider(4))
            addView(settingRow("Testar notificação", "Envia um aviso de exemplo agora") { testNotification() })
            addView(divider(4))
            addView(settingRow("Som e estilo dos avisos", "Abre as configurações de notificação do Overdrive") {
                openIntents(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                )
            })
        })

        col.addView(section("Aparência"))
        col.addView(card().apply {
            addView(tv("Cor de destaque", 15f, cText))
            addView(tv(GameMode.ACCENT_NAMES.getOrElse(GameMode.ACCENTS.indexOf(GameMode.accentHex(ctx))) { "Roxo" }, 12.5f, cMuted).apply {
                setPadding(0, dp(2), 0, 0)
            })
            addView(accentPicker())
            addView(divider())
            addView(settingRow("Widget na tela inicial", "Números do celular, Otimizar e Modo Jogo") { addWidget() })
        })

        col.addView(section("Overdrive"))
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
            addView(settingRow("Sobre o Overdrive", "Como funciona e o que ele faz de verdade") { showAbout() })
            addView(divider(4))
            addView(settingRow("Ver boas-vindas de novo", "Revise permissões e dicas") { showOnboarding(0) })
        })

        col.addView(tv("Overdrive v${appVersion()}", 12f, cFaint).apply {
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
                body.addView(tv("Overdrive", 34f, cText, fontMedium).apply { setPadding(0, dp(28), 0, 0) })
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
                    tv("O Overdrive só pede o que usa. Você pode mudar isso depois.", 16f, cMuted)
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
                    if (Build.VERSION.SDK_INT >= 33) {
                        addView(divider())
                        addView(
                            permissionRow("Notificações", "Para avisar quando análises e limpezas terminarem", Notifs.canPost(ctx)) {
                                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), reqNotif)
                            }
                        )
                    }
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

    private fun smallButton(s: String, onClick: () -> Unit): TextView = tv(s, 13f, cBg, Typeface.DEFAULT_BOLD).apply {
        gravity = Gravity.CENTER
        background = RippleDrawable(
            ColorStateList.valueOf(Color.argb(40, 0, 0, 0)),
            surface(50, cAccent, null),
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
        val msg = "O Overdrive não usa truques de \"limpar RAM\". No Android isso deixa o celular mais lento, " +
            "porque os apps fechados reabrem e gastam mais bateria.\n\n" +
            "O que ele faz de verdade:\n" +
            "• Silencia notificações durante o jogo\n" +
            "• Mostra a temperatura e avisa antes do celular perder desempenho\n" +
            "• Ajuda a liberar espaço com segurança\n" +
            "• Mede o ping até servidores de jogos\n\n" +
            "Jogos abertos pelo Overdrive: $plays\n\n" +
            "Sem anúncios e sem coleta de dados."
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Overdrive v${appVersion()}")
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
            .setTitle("Overdrive v${r.version} disponível")
            .setMessage(if (notes.isBlank()) "Uma nova versão está pronta para instalar." else notes)
            .setPositiveButton("Atualizar") { _, _ -> downloadUpdate(r) }
            .setNeutralButton("Pelo navegador") { _, _ -> openIntents(Intent(Intent.ACTION_VIEW, Uri.parse(r.apkUrl))) }
            .setNegativeButton("Depois", null)
            .show()
    }

    private fun downloadUpdate(r: Updater.Release) {
        if (!packageManager.canRequestPackageInstalls()) {
            toast("Permita que o Overdrive instale a atualização e toque em Atualizar de novo.")
            openIntents(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        try {
            File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), r.apkName).delete()
            val req = DownloadManager.Request(Uri.parse(r.apkUrl))
                .setTitle("Overdrive v${r.version}")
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
        group("Brilho da tela", listOf("Manter", "75%", "100%"), "pBright_${app.pkg}")
        if (!Settings.System.canWrite(ctx)) {
            box.addView(tv("Para o brilho funcionar, toque aqui e permita alterar as configurações do sistema.", 12f, cAccent).apply {
                setPadding(dp(2), dp(8), 0, 0)
                setOnClickListener {
                    openIntents(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
                }
            })
        }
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
            "Overdrive"
        }
        if (!CleanerService.isRunning()) {
            showAssistantNotRunning()
            return
        }
        val ok = CleanerService.start(
            listOf(CleanerService.Step(CleanerService.MODE_CACHE, packageName, label)),
            emptyMap(), 0L, null
        )
        if (!ok) toast("O Assistente já está trabalhando. Espere terminar.")
    }

    private fun showAssistantReport() {
        val log = prefs.getString("a11yLog", "") ?: ""
        val connectedAt = prefs.getLong("a11yConnectedAt", 0L)
        val df = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.getDefault())
        val header = "Aparelho: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} · " +
            "Overdrive ${appVersion()}\n" +
            "Assistente: ${if (CleanerService.isEnabled(ctx)) "ativado" else "desativado"} · " +
            "${if (CleanerService.isRunning()) "rodando" else "parado"} · último início: " +
            "${if (connectedAt > 0) df.format(java.util.Date(connectedAt)) else "nunca"}\n\n"
        val body = if (log.isBlank()) "Nenhuma falha registrada. O Assistente funcionou em todas as telas até agora." else log
        val full = header + body
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Relatório do Assistente")
            .setMessage(full)
            .setPositiveButton("Copiar") { _, _ ->
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Relatório Overdrive", full))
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
        val current = GameMode.ACCENTS.indexOf(GameMode.accentHex(ctx))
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
                        prefs.edit().putString("accentHex", hex).apply()
                        TurboWidget.refreshAll(ctx)
                        recreate()
                    }
                }
            }
            row.addView(dot, lp(dp(32), dp(32)).apply { marginEnd = dp(10) })
        }
        return row
    }

    private fun addWidget() {
        val m = AppWidgetManager.getInstance(this)
        if (m != null && m.isRequestPinAppWidgetSupported) {
            m.requestPinAppWidget(ComponentName(this, TurboWidget::class.java), null, null)
        } else {
            toast("Segure um espaço vazio da tela inicial › Widgets › Overdrive.")
        }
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
        if (!CleanerService.isRunning()) {
            showAssistantNotRunning()
            return
        }
        if (!CleanerService.start(steps, est, 0L, null)) toast("O Assistente já está trabalhando. Espere terminar.")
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
                t.background = if (on) surface(50, cAccent, null) else surface(50, cSurface, cBorder)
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
            Tasks.running == TaskService.PHOTOS -> {
                box.addView(tv(Tasks.status, 15f, cText, fontMedium).apply { setPadding(0, dp(14), 0, 0) })
                box.addView(ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
                    progressTintList = ColorStateList.valueOf(cAccent)
                    progressBackgroundTintList = ColorStateList.valueOf(cTrack)
                    max = maxOf(1, Tasks.max)
                    progress = Tasks.value
                }, lp(match, dp(6)).apply { topMargin = dp(12) })
                box.addView(backgroundHint())
            }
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
                val list = media.queryMedia(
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
        if (Tasks.running != null) {
            toast("Espere a tarefa atual terminar.")
            return
        }
        val (maxDim, quality) = if (photoLevel == 0) 4000 to 85 else 2560 to 75
        Tasks.photoList = list
        Tasks.photoMaxDim = maxDim
        Tasks.photoQuality = quality
        ensureNotifPermission()
        if (TaskService.start(ctx, TaskService.PHOTOS)) {
            photoCandidates = null
            renderPhotoOptimizer()
        }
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
    // Tarefas em segundo plano e notificações
    // =====================================================================

    private fun buildTaskBanner(): View {
        taskBanner = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(cSurface)
            setPadding(dp(16), dp(10), dp(12), dp(8))
            visibility = View.GONE
            setOnClickListener { Tasks.running?.let { showTab(TaskService.tabOf(it)) } }
        }
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        bannerTitle = tv("", 13f, cText, fontMedium)
        bannerStatus = tv("", 12f, cMuted).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        texts.addView(bannerTitle)
        texts.addView(bannerStatus)
        row.addView(texts, lp(0, wrap, 1f))
        row.addView(tv("Parar", 13f, cAccent, fontMedium).apply {
            setPadding(dp(12), dp(6), dp(4), dp(6))
            setOnClickListener {
                Tasks.cancel = true
                Tasks.status = "Parando…"
                onTasksChanged()
            }
        })
        taskBanner.addView(row)
        bannerBar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(cAccent)
            progressTintList = ColorStateList.valueOf(cAccent)
            progressBackgroundTintList = ColorStateList.valueOf(cTrack)
        }
        taskBanner.addView(bannerBar, lp(match, dp(4)).apply { topMargin = dp(8) })
        return taskBanner
    }

    private fun updateTaskBanner() {
        if (!::taskBanner.isInitialized) return
        val r = Tasks.running
        if (r == null || onboardingStep >= 0) {
            taskBanner.visibility = View.GONE
            return
        }
        taskBanner.visibility = View.VISIBLE
        bannerTitle.text = "${Tasks.title} em segundo plano"
        bannerStatus.text = Tasks.status
        if (Tasks.max > 0) {
            bannerBar.isIndeterminate = false
            bannerBar.max = Tasks.max
            bannerBar.progress = Tasks.value
        } else {
            bannerBar.isIndeterminate = true
        }
    }

    private fun backgroundHint(): View =
        tv("Pode sair do app ou usar o celular normalmente: eu aviso quando terminar.", 12f, cFaint).apply {
            setPadding(0, dp(10), 0, 0)
        }

    private fun onTasksChanged() {
        updateTaskBanner()
        val running = Tasks.running
        if (running != null) {
            lastTask = running
            if (currentTab == 2) {
                when (running) {
                    TaskService.ANALYZE, TaskService.CLEAN -> {
                        if (!analyzing) {
                            analyzing = true
                            analysisTitle = if (running == TaskService.CLEAN) "Limpando…" else "Analisando…"
                        }
                        analysisStatus = Tasks.status
                        renderAnalysis()
                    }
                    TaskService.PHOTOS -> renderPhotoOptimizer()
                    TaskService.FIND -> {
                        scanning = true
                        renderResults()
                    }
                }
            }
            return
        }
        consumeResults()
    }

    private fun consumeResults() {
        val finished = lastTask
        lastTask = null
        Tasks.analysis?.let { (cats, caches) ->
            Tasks.analysis = null
            junkCats = cats
            cacheApps = caches
            analyzed = true
            junkSelected.clear()
            cats.filter { it.safe && it.count > 0 }.forEach { junkSelected.add(it.id) }
            if (CleanerService.isEnabled(ctx) && caches.isNotEmpty()) junkSelected.add("cache")
        }
        Tasks.found?.let { (mode, list) ->
            Tasks.found = null
            if (mode == cleanMode) {
                files.clear()
                files.addAll(list)
                selected.clear()
                scanned = true
            }
        }
        analyzing = false
        scanning = false
        if (finished == TaskService.PHOTOS) photoCandidates = null
        if (currentTab == 2) {
            renderAnalysis()
            renderPhotoOptimizer()
            renderFinder()
        }
        if (currentTab == 0 && finished == TaskService.QUICK) showTab(0)
        Tasks.summary?.let {
            Tasks.summary = null
            showRunSummary(it)
        }
    }

    private fun ensureNotifPermission() {
        if (Build.VERSION.SDK_INT >= 33 && !Notifs.canPost(ctx) && !prefs.getBoolean("askedNotif", false)) {
            prefs.edit().putBoolean("askedNotif", true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), reqNotif)
        }
    }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT < 33) {
            openIntents(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            return
        }
        val firstTime = !prefs.getBoolean("askedNotif", false)
        if (firstTime || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
            prefs.edit().putBoolean("askedNotif", true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), reqNotif)
        } else {
            toast("Ative as notificações do Overdrive nesta tela.")
            openIntents(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
    }

    private fun testNotification() {
        if (!Notifs.canPost(ctx)) {
            requestNotifications()
            return
        }
        Notifs.done(
            ctx, "Tudo certo!",
            "É assim que o Overdrive avisa quando termina uma tarefa em segundo plano.",
            3, force = true
        )
        toast("Notificação enviada. Puxe a barra de notificações para ver.")
    }

    // =====================================================================
    // Peças do Painel
    // =====================================================================

    private class NetViews(
        val root: FrameLayout,
        val badge: TextView,
        val iconBox: FrameLayout,
        val iconView: ImageView,
        val quality: TextView,
        val value: TextView,
        val chart: PingChartView
    )

    private fun icon(res: Int, color: Int): ImageView = ImageView(ctx).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(color)
    }

    private fun oval(fill: Int, stroke: Int?, strokeDp: Int = 2): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fill)
        if (stroke != null) setStroke(dp(strokeDp), stroke)
    }

    private fun statBubble(res: Int, value: TextView, label: String): View {
        val c = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val circle = FrameLayout(ctx).apply { background = oval(alpha(cAccent, 40), null) }
        circle.addView(icon(res, cAccent), FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        c.addView(circle, lp(dp(48), dp(48)))
        value.gravity = Gravity.CENTER
        value.setPadding(0, dp(8), 0, 0)
        c.addView(value)
        c.addView(tv(label, 12f, cMuted, Typeface.DEFAULT_BOLD).apply {
            letterSpacing = 0.2f
            setPadding(0, dp(4), 0, 0)
        })
        return c
    }

    private fun tileLp(): LinearLayout.LayoutParams = lp(0, dp(76), 1f).apply {
        marginStart = dp(3)
        marginEnd = dp(3)
    }

    private fun tile(res: Int, label: String, highlight: Boolean, onClick: () -> Unit): View {
        val t = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(10), dp(2), dp(8))
            background = RippleDrawable(
                ColorStateList.valueOf(alpha(cAccent, 60)),
                GradientDrawable().apply {
                    setColor(if (highlight) alpha(cAccent, 34) else cSurface)
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(1), alpha(cAccent, 150))
                },
                null
            )
            setOnClickListener { onClick() }
        }
        t.addView(icon(res, if (highlight) cAccent else cText), lp(dp(24), dp(24)))
        t.addView(tv(label, 10f, cText, Typeface.DEFAULT_BOLD).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(0, dp(7), 0, 0)
        })
        return t
    }

    private fun quickToggle(res: Int, label: String, on: Boolean, onClick: () -> Unit): View {
        val c = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setOnClickListener { onClick() }
        }
        val circle = FrameLayout(ctx).apply {
            background = RippleDrawable(
                ColorStateList.valueOf(alpha(cAccent, 70)),
                oval(if (on) cAccent else cSurface, cAccent),
                null
            )
        }
        circle.addView(icon(res, if (on) cBg else cText), FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        c.addView(circle, lp(dp(48), dp(48)))
        c.addView(tv(label, 9.5f, if (on) cAccent else cMuted, Typeface.DEFAULT_BOLD).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            letterSpacing = 0.04f
            setPadding(0, dp(6), 0, 0)
        })
        return c
    }

    private fun netCard(res: Int, title: String): NetViews {
        val root = FrameLayout(ctx)
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = surface(24, cSurface, null)
            setPadding(dp(12), dp(14), dp(12), dp(10))
        }
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val iconBox = FrameLayout(ctx).apply { background = oval(cSurface, cMuted) }
        val iv = icon(res, cMuted)
        iconBox.addView(iv, FrameLayout.LayoutParams(dp(17), dp(17), Gravity.CENTER))
        head.addView(iconBox, lp(dp(34), dp(34)))
        val texts = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), 0, dp(4), 0)
        }
        texts.addView(tv(title, 14f, cText, Typeface.DEFAULT_BOLD).apply { maxLines = 1 })
        val quality = tv("…", 10f, cMuted, Typeface.DEFAULT_BOLD).apply {
            letterSpacing = 0.08f
            maxLines = 1
        }
        texts.addView(quality)
        head.addView(texts, lp(0, wrap, 1f))
        val value = tv("--", 19f, cText, Typeface.DEFAULT_BOLD)
        head.addView(value)
        head.addView(tv(" ms", 10f, cMuted, Typeface.DEFAULT_BOLD))
        card.addView(head)
        val chart = PingChartView(ctx)
        card.addView(chart, lp(match, dp(38)).apply { topMargin = dp(10) })
        root.addView(card, FrameLayout.LayoutParams(match, wrap).apply { topMargin = dp(12) })
        val badge = tv("PRINCIPAL", 10f, cBg, Typeface.DEFAULT_BOLD).apply {
            background = surface(8, cAccent, null)
            setPadding(dp(8), dp(3), dp(8), dp(3))
            visibility = View.GONE
        }
        root.addView(badge, FrameLayout.LayoutParams(wrap, wrap).apply { marginStart = dp(16) })
        return NetViews(root, badge, iconBox, iv, quality, value, chart)
    }

    private fun toggleHud() {
        val on = !prefs.getBoolean("hud", false)
        prefs.edit().putBoolean("hud", on).apply()
        toast(if (on) "HUD de jogo ligado: aparece por cima das partidas" else "HUD de jogo desligado")
        if (on && !CleanerService.isEnabled(ctx)) showAssistantSetup()
        showTab(0)
    }

    // ---------------- Ping das redes ----------------

    @Volatile private var netGen = 0
    @Volatile private var cellNetwork: Network? = null
    private var cellCallback: ConnectivityManager.NetworkCallback? = null

    private fun startNetLoop() {
        val gen = ++netGen
        requestCellular()
        Thread {
            val addr = try {
                InetAddress.getByName("1.1.1.1")
            } catch (e: Exception) {
                null
            }
            while (gen == netGen) {
                val snap = netSnapshot()
                val wPing = pingVia(snap.first, addr)
                val cPing = pingVia(snap.second, addr)
                runOnUiThread {
                    if (gen == netGen) updateNet(snap.first != null, wPing, snap.second != null, cPing, snap.third)
                }
                try {
                    Thread.sleep(2000)
                } catch (e: InterruptedException) {
                    break
                }
            }
        }.start()
    }

    private fun stopNetLoop() {
        netGen++
        releaseCellular()
    }

    /** Rede Wi-Fi, rede móvel e se o Wi-Fi é a principal. */
    @Suppress("DEPRECATION")
    private fun netSnapshot(): Triple<Network?, Network?, Boolean> {
        val cm = getSystemService(ConnectivityManager::class.java)
        var wifi: Network? = null
        var cell: Network? = cellNetwork
        try {
            for (n in cm.allNetworks) {
                val caps = cm.getNetworkCapabilities(n) ?: continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) wifi = n
                if (cell == null && caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) cell = n
            }
        } catch (e: Exception) {
            // sem acesso às redes
        }
        val active = cm.activeNetwork
        val wifiMain = active != null && cm.getNetworkCapabilities(active)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        return Triple(wifi, cell, wifiMain)
    }

    private fun requestCellular() {
        if (cellCallback != null) return
        try {
            val cm = getSystemService(ConnectivityManager::class.java)
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    cellNetwork = network
                }

                override fun onLost(network: Network) {
                    if (cellNetwork == network) cellNetwork = null
                }
            }
            cm.requestNetwork(
                NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                    .build(),
                cb
            )
            cellCallback = cb
        } catch (e: Exception) {
            // sem dados móveis
        }
    }

    private fun releaseCellular() {
        val cb = cellCallback ?: return
        try {
            getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(cb)
        } catch (e: Exception) {
            // já liberado
        }
        cellCallback = null
        cellNetwork = null
    }

    private fun pingVia(net: Network?, addr: InetAddress?): Long? {
        if (net == null || addr == null) return null
        return try {
            Socket().use { s ->
                net.bindSocket(s)
                val t0 = System.nanoTime()
                s.connect(InetSocketAddress(addr, 443), 1500)
                (System.nanoTime() - t0) / 1_000_000
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun updateNet(hasWifi: Boolean, wifiMs: Long?, hasCell: Boolean, cellMs: Long?, wifiMain: Boolean) {
        wifiViews?.let { applyNet(it, hasWifi, wifiMs, hasWifi && wifiMain) }
        cellViews?.let { applyNet(it, hasCell, cellMs, hasCell && !wifiMain) }
        val main = if (wifiMain) wifiMs else cellMs ?: wifiMs
        if (::dashPing.isInitialized) dashPing.text = if (main != null) "${main}MS" else "--"
    }

    private fun applyNet(v: NetViews, connected: Boolean, ms: Long?, principal: Boolean) {
        v.badge.visibility = if (principal) View.VISIBLE else View.GONE
        if (!connected) {
            v.quality.text = "OFFLINE"
            v.quality.setTextColor(cMuted)
            v.value.text = "--"
            v.value.setTextColor(cText)
            v.iconView.imageTintList = ColorStateList.valueOf(cMuted)
            v.iconBox.background = oval(cSurface, cMuted)
            v.chart.setOffline()
            return
        }
        val (label, color) = when {
            ms == null -> "SEM RESPOSTA" to cBad
            ms < 50 -> "EXCELENTE" to cGood
            ms < 100 -> "BOM" to cGood
            ms < 150 -> "REGULAR" to cWarn
            else -> "RUIM" to cBad
        }
        v.quality.text = label
        v.quality.setTextColor(color)
        v.value.text = ms?.toString() ?: "--"
        v.value.setTextColor(color)
        v.iconView.imageTintList = ColorStateList.valueOf(color)
        v.iconBox.background = oval(alpha(color, 30), color)
        v.chart.push(ms, color)
    }

    // ---------------- Lançador de jogos ----------------

    private fun renderLauncher() {
        if (!::launcherGrid.isInitialized) return
        val grid = launcherGrid
        grid.removeAllViews()
        val games = appsCache.filter { it.isGame }
            .sortedWith(compareByDescending<AppItem> { it.lastPlayed }.thenBy { it.label.lowercase() })
            .take(3)
        val cells = mutableListOf<View>()
        cells.add(launcherCell(null))
        games.forEach { cells.add(launcherCell(it)) }
        cells.chunked(4).forEach { rowCells ->
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            rowCells.forEach { row.addView(it, lp(0, wrap, 1f)) }
            repeat(4 - rowCells.size) { row.addView(View(ctx), lp(0, 1, 1f)) }
            grid.addView(row)
        }
        if (appsCache.isNotEmpty() && games.isEmpty()) {
            grid.addView(tv("Nenhum jogo ainda. Toque em Adicionar jogo.", 13f, cMuted).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, 0)
            }, lp(match, wrap))
        }
    }

    private fun launcherCell(app: AppItem?): View {
        val cell = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(2), dp(8), dp(2), dp(8))
        }
        val box = FrameLayout(ctx).apply {
            background = RippleDrawable(
                ColorStateList.valueOf(alpha(cAccent, 60)),
                GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(Color.parseColor("#141519"), Color.parseColor("#0E0F12"))
                ).apply { cornerRadius = dp(20).toFloat() },
                null
            )
        }
        if (app == null) {
            box.addView(icon(R.drawable.ic_add, cAccent), FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER))
            box.setOnClickListener { showAddGame() }
        } else {
            box.addView(ImageView(ctx).apply { setImageDrawable(app.icon) }, FrameLayout.LayoutParams(dp(50), dp(50), Gravity.CENTER))
            box.setOnClickListener { launchGame(app, prefs.getBoolean("autoMode", true)) }
            box.setOnLongClickListener {
                gameOptions(app)
                true
            }
        }
        cell.addView(box, lp(dp(60), dp(60)))
        cell.addView(tv(app?.label ?: "Adicionar jogo", 12f, cText, fontMedium).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(8), 0, 0)
        }, lp(match, wrap))
        return cell
    }

    private fun showAddGame() {
        if (appsCache.isEmpty()) {
            toast("Carregando seus apps…")
            return
        }
        val others = appsCache.filter { !it.isGame }.sortedBy { it.label.lowercase() }
        if (others.isEmpty()) {
            toast("Todos os seus apps já estão nos jogos.")
            return
        }
        val checked = BooleanArray(others.size)
        val labels = Array<CharSequence>(others.size) { others[it].label }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Adicionar jogos")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton("Adicionar") { _, _ ->
                val chosen = others.filterIndexed { i, _ -> checked[i] }.map { it.pkg }.toSet()
                if (chosen.isEmpty()) return@setPositiveButton
                val favs = (prefs.getStringSet("favs", emptySet()) ?: emptySet()).toMutableSet()
                val notGames = (prefs.getStringSet("notGames", emptySet()) ?: emptySet()).toMutableSet()
                favs.addAll(chosen)
                notGames.removeAll(chosen)
                prefs.edit().putStringSet("favs", favs).putStringSet("notGames", notGames).apply()
                appsCache = appsCache.map { if (it.pkg in chosen) it.copy(isGame = true) else it }
                renderLauncher()
                toast(if (chosen.size == 1) "Jogo adicionado" else "${chosen.size} jogos adicionados")
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ---------------- Brilho ----------------

    private fun showBrightness() {
        if (!Settings.System.canWrite(ctx)) {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Brilho")
                .setMessage("Para ajustar o brilho por aqui, permita que o Overdrive altere as configurações do sistema.")
                .setPositiveButton("Permitir") { _, _ ->
                    openIntents(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
                }
                .setNegativeButton("Agora não", null)
                .show()
            return
        }
        val cr = contentResolver
        val current = try {
            Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS)
        } catch (e: Exception) {
            128
        }
        val auto = try {
            Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        } catch (e: Exception) {
            false
        }
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), dp(8))
        }
        val label = tv("${current * 100 / 255}%", 30f, cText, Typeface.DEFAULT_BOLD).apply { gravity = Gravity.CENTER }
        box.addView(label, lp(match, wrap))
        var autoSwitch: Switch? = null
        fun setBright(v: Int) {
            try {
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, v.coerceIn(1, 255))
            } catch (e: Exception) {
                // sem permissão
            }
            label.text = "${v * 100 / 255}%"
            autoSwitch?.isChecked = false
        }
        val seek = SeekBar(ctx).apply {
            max = 255
            progress = current.coerceIn(0, 255)
            progressTintList = ColorStateList.valueOf(cAccent)
            thumbTintList = ColorStateList.valueOf(cAccent)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) setBright(p)
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        box.addView(seek, lp(match, wrap).apply { topMargin = dp(12) })
        val presets = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(50, 75, 100).forEach { pct ->
            presets.addView(smallButton("$pct%") {
                val v = 255 * pct / 100
                seek.progress = v
                setBright(v)
            }, lp(0, wrap, 1f).apply {
                marginEnd = dp(6)
                topMargin = dp(12)
            })
        }
        box.addView(presets)
        box.addView(divider())
        val row = switchRow("Brilho automático", "O sistema ajusta conforme a luz do ambiente", auto) { v ->
            try {
                Settings.System.putInt(
                    cr, Settings.System.SCREEN_BRIGHTNESS_MODE,
                    if (v) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                )
            } catch (e: Exception) {
                // sem permissão
            }
        }
        autoSwitch = (row as? LinearLayout)?.let { r -> (0 until r.childCount).map { r.getChildAt(it) }.filterIsInstance<Switch>().firstOrNull() }
        box.addView(row)
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Brilho")
            .setView(box)
            .setPositiveButton("Pronto", null)
            .show()
    }

    // =====================================================================
    // Ferramenta GFX
    // =====================================================================

    private class GfxInfo(
        val cores: Int,
        val ramBytes: Long,
        val maxHz: Int,
        val longSide: Int,
        val shortSide: Int,
        val gpu: String,
        val soc: String,
        val cpuScore: Long,
        val ready: Int,
        val tier: Int,
        val vulkan: Boolean,
        val temp: Float
    )

    private val mono: Typeface = Typeface.MONOSPACE
    private val monoBold: Typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)

    private fun openSub(name: String) {
        subPage = name
        handler.removeCallbacks(refresher)
        stopNetLoop()
        content.removeAllViews()
        content.addView(
            when (name) {
                "gfx" -> buildGfx()
                "sessions" -> buildSessions()
                "xhair" -> buildCrosshair()
                "network" -> buildNetwork()
                "hud" -> buildHudPage()
                else -> buildOptions()
            }
        )
        bottomBar.visibility = View.GONE
        if (name == "gfx" && gfx == null && !gfxRunning) runGfxBench()
        if (name == "options") startRefresh()
    }

    private fun closeSub() {
        subPage = null
        bottomBar.visibility = View.VISIBLE
        showTab(currentTab)
    }

    @Deprecated("Activity puro, sem AndroidX")
    override fun onBackPressed() {
        if (subPage != null) closeSub() else super.onBackPressed()
    }

    private fun buildGfx(): View {
        val root = FrameLayout(ctx)
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(110))
        }
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(22), dp(4), dp(18))
        }
        head.addView(icon(R.drawable.ic_back, cAccent).apply { setOnClickListener { closeSub() } }, lp(dp(30), dp(30)))
        head.addView(View(ctx).apply { background = oval(cAccent, null) }, lp(dp(10), dp(10)).apply { marginStart = dp(18) })
        head.addView(tv("FERRAMENTA GFX", 18f, cText, monoBold).apply {
            letterSpacing = 0.12f
            maxLines = 1
            setPadding(dp(12), 0, 0, 0)
        })
        col.addView(head)
        gfxBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(gfxBox)
        root.addView(ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
            addView(col)
        }, FrameLayout.LayoutParams(match, match))

        val btn = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = RippleDrawable(ColorStateList.valueOf(Color.argb(50, 0, 0, 0)), surface(22, cAccent, null), null)
            setPadding(dp(16), dp(18), dp(16), dp(18))
            setOnClickListener { runGfxBench() }
        }
        btn.addView(icon(R.drawable.ic_refresh, cBg), lp(dp(22), dp(22)))
        btn.addView(tv("VERIFICAR DISPOSITIVO NOVAMENTE", 13.5f, cBg, monoBold).apply {
            letterSpacing = 0.08f
            setPadding(dp(12), 0, 0, 0)
        })
        root.addView(btn, FrameLayout.LayoutParams(match, wrap, Gravity.BOTTOM).apply {
            setMargins(dp(16), 0, dp(16), dp(16))
        })
        renderGfx()
        return root
    }

    private fun gfxCard(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = surface(26, cSurface, null)
        setPadding(dp(18), dp(18), dp(18), dp(18))
        layoutParams = lp(match, wrap).apply { bottomMargin = dp(14) }
    }

    private fun renderGfx() {
        if (!::gfxBox.isInitialized) return
        val box = gfxBox
        box.removeAllViews()
        val g = gfx
        if (gfxRunning || g == null) {
            box.addView(gfxCard().apply {
                addView(tv("ANALISANDO O HARDWARE…", 16f, cAccent, monoBold))
                addView(tv("Medindo processador, gráficos, memória e tela", 13f, cMuted).apply { setPadding(0, dp(6), 0, 0) })
                addView(ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
                    isIndeterminate = true
                    indeterminateTintList = ColorStateList.valueOf(cAccent)
                }, lp(match, wrap).apply { topMargin = dp(14) })
            })
            return
        }
        val tierNames = listOf("BÁSICO", "INTERMEDIÁRIO", "ALTO DESEMPENHO", "ULTRA HIGH-END")
        val t = g.tier

        box.addView(gfxCard().apply {
            val top = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            top.addView(icon(R.drawable.ic_cpu, cAccent), lp(dp(24), dp(24)))
            top.addView(tv("HARDWARE", 17f, cText, monoBold).apply {
                letterSpacing = 0.1f
                setPadding(dp(12), 0, 0, 0)
            }, lp(0, wrap, 1f))
            top.addView(tv("SÓ RECOMENDA", 11f, cBad, mono).apply {
                background = surface(8, alpha(cBad, 20), alpha(cBad, 160))
                setPadding(dp(10), dp(5), dp(10), dp(5))
            })
            addView(top)
            addView(tv("NÍVEL RECOMENDADO", 12f, cMuted, mono).apply { setPadding(0, dp(18), 0, 0) })
            val tierRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.BOTTOM
            }
            tierRow.addView(tv(tierNames[t], 22f, cAccent, monoBold), lp(0, wrap, 1f))
            tierRow.addView(tv("${g.ready}% PRONTO", 13f, cAccent, monoBold))
            addView(tierRow)
            val seg = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(14), 0, dp(6))
            }
            val filled = (g.ready + 2) / 5
            for (i in 0 until 20) {
                seg.addView(View(ctx).apply {
                    background = surface(3, if (i < filled) cAccent else Color.parseColor("#111216"), null)
                }, lp(0, dp(11), 1f).apply {
                    marginEnd = if (i < 19) dp(3) else 0
                })
            }
            addView(seg)
            val tilesRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(10), 0, 0)
            }
            fun hw(res: Int, title: String, value: String) {
                val c = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    background = surface(16, Color.parseColor("#15161A"), null)
                    setPadding(dp(4), dp(14), dp(4), dp(14))
                }
                c.addView(icon(res, cAccent), lp(dp(26), dp(26)))
                c.addView(tv(title, 11f, cText, mono).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(8), 0, 0)
                })
                c.addView(tv(value, 15f, cAccent, monoBold).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(4), 0, 0)
                })
                tilesRow.addView(c, lp(0, wrap, 1f).apply {
                    marginStart = dp(3)
                    marginEnd = dp(3)
                })
            }
            hw(R.drawable.ic_cpu, "NÚCLEOS", "${g.cores} Cores")
            hw(R.drawable.ic_speed, "RAM", String.format("%.1f GB", g.ramBytes / 1e9))
            hw(R.drawable.ic_phone, "TELA", "${g.maxHz} Hz")
            addView(tilesRow)
            addView(space(12))
            addView(infoRow("GPU", g.gpu))
            addView(divider(8))
            addView(infoRow("Processador", g.soc))
            addView(divider(8))
            addView(infoRow("Pontuação da CPU", "${g.cpuScore} pts"))
            addView(divider(8))
            addView(infoRow("API gráfica", if (g.vulkan) "Vulkan disponível" else "OpenGL ES"))
        })

        box.addView(gfxCard().apply {
            val top = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            top.addView(icon(R.drawable.ic_warning, Color.parseColor("#F49A8A")), lp(dp(22), dp(22)))
            top.addView(tv("CONFIGURAÇÕES MANUAIS NO JOGO", 13.5f, Color.parseColor("#F49A8A"), monoBold).apply {
                setPadding(dp(10), 0, 0, 0)
            })
            addView(top)
            addView(tv(
                "Esta ferramenta só recomenda configurações gráficas. Ela não altera arquivos do jogo: " +
                    "aplique os valores abaixo nas opções gráficas de cada jogo.",
                14f, cText
            ).apply { setPadding(0, dp(10), 0, 0) })
            if (g.temp >= 40f) {
                addView(tv(
                    String.format("Seu celular está a %.0f °C agora. Comece um nível abaixo do recomendado.", g.temp),
                    13f, cWarn
                ).apply { setPadding(0, dp(10), 0, 0) })
            }
        })

        val targetShort = listOf(720, 900, 1080, 1440)[t]
        val short = minOf(targetShort, g.shortSide)
        val long = if (g.shortSide > 0) short * g.longSide / g.shortSide else 0
        val resName = when {
            short >= 1440 -> "QHD"
            short >= 1080 -> "FHD"
            short >= 900 -> "HD+"
            else -> "HD"
        }
        val fps = minOf(g.maxHz, listOf(30, 60, 90, 120)[t])
        recRow(R.drawable.ic_display, "RESOLUÇÃO", "Resolução de tela recomendada", if (long > 0) "${long}x$short ($resName)" else resName)
        recRow(R.drawable.ic_speed, "ALVO DE FPS", "Taxa de quadros ideal para a tela e o processador", "$fps FPS")
        recRow(R.drawable.ic_tune, "GRÁFICOS", "Qualidade de textura ideal para estabilidade térmica", listOf("Suave", "Médio", "Alto", "Ultra HDR")[t])
        recRow(R.drawable.ic_layers, "SOMBRAS", "As sombras são o que mais pesa na GPU", listOf("Desligadas", "Baixas", "Médias", "Altas")[t])
        recRow(R.drawable.ic_sparkle, "ANTI-SERRILHADO", "Suaviza as bordas dos objetos", listOf("Desligado", "Desligado", "2x", "4x")[t])
        recRow(R.drawable.ic_cpu, "API DE RENDERIZAÇÃO", "Se o jogo deixar escolher", if (g.vulkan && t >= 2) "Vulkan" else "OpenGL ES")
        recRow(R.drawable.ic_battery, "MODO DE ENERGIA", "Para manter o desempenho estável", if (t >= 2) "Desempenho" else "Equilibrado")
        gfxBox.addView(stabilityCard())
    }

    private fun recRow(res: Int, title: String, desc: String, value: String) {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = surface(26, cSurface, null)
            setPadding(dp(16), dp(18), dp(16), dp(18))
        }
        val iconBox = FrameLayout(ctx).apply {
            background = GradientDrawable().apply {
                setColor(alpha(cAccent, 22))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), alpha(cAccent, 140))
            }
        }
        iconBox.addView(icon(res, cAccent), FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        row.addView(iconBox, lp(dp(50), dp(50)))
        val texts = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, dp(10), 0)
        }
        texts.addView(tv(title, 13.5f, cText, monoBold).apply { letterSpacing = 0.08f })
        texts.addView(tv(desc, 12.5f, cMuted).apply { setPadding(0, dp(3), 0, 0) })
        row.addView(texts, lp(0, wrap, 1f))
        row.addView(tv(value, 13.5f, cAccent, monoBold).apply {
            background = surface(12, Color.parseColor("#15161A"), null)
            setPadding(dp(12), dp(9), dp(12), dp(9))
        })
        gfxBox.addView(row, lp(match, wrap).apply { bottomMargin = dp(12) })
    }

    private fun runGfxBench() {
        if (gfxRunning) return
        gfxRunning = true
        renderGfx()
        Thread {
            val info = try {
                measureGfx()
            } catch (e: Throwable) {
                null
            }
            runOnUiThread {
                gfx = info
                gfxRunning = false
                if (subPage == "gfx") renderGfx()
                if (info == null) toast("Não foi possível analisar o hardware.")
            }
        }.start()
    }

    private fun measureGfx(): GfxInfo {
        val cores = Runtime.getRuntime().availableProcessors()
        val am = getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        var maxHz = 60
        var longSide = 0
        var shortSide = 0
        try {
            val d = display
            if (d != null) {
                maxHz = d.supportedModes.maxOf { it.refreshRate }.roundToInt()
                val m = d.mode
                longSide = max(m.physicalWidth, m.physicalHeight)
                shortSide = min(m.physicalWidth, m.physicalHeight)
            }
        } catch (e: Exception) {
            // sem dados da tela
        }
        val gpu = glRenderer()

        // CPU: todos os núcleos fazendo conta por 1,2 s
        val counts = LongArray(cores)
        val end = System.nanoTime() + 1_200_000_000L
        val threads = (0 until cores).map { i ->
            Thread {
                var x = 1.0
                var c = 0L
                while (System.nanoTime() < end) {
                    for (k in 0 until 1000) {
                        x = Math.sqrt(x * 1.0000001 + 0.5)
                    }
                    c++
                }
                counts[i] = c + (if (x < 0) 1 else 0)
            }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        val cpuScore = counts.sum() / 1000

        val ramGb = mi.totalMem / 1e9
        val ramPts = when {
            ramGb >= 11 -> 25
            ramGb >= 7.5 -> 21
            ramGb >= 5.5 -> 15
            ramGb >= 3.5 -> 9
            else -> 4
        }
        val corePts = when {
            cores >= 8 -> 15
            cores >= 6 -> 10
            else -> 5
        }
        val hzPts = when {
            maxHz >= 120 -> 15
            maxHz >= 90 -> 11
            else -> 6
        }
        val cpuPts = minOf(30L, cpuScore * 30 / 1000).toInt()
        val gpuPts = gpuPoints(gpu)
        val ready = (ramPts + corePts + hzPts + cpuPts + gpuPts).coerceIn(5, 100)
        val tier = when {
            ready >= 85 -> 3
            ready >= 65 -> 2
            ready >= 45 -> 1
            else -> 0
        }
        val vulkan = try {
            packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, 0x401000)
        } catch (e: Exception) {
            false
        }
        val b = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val temp = (b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        return GfxInfo(cores, mi.totalMem, maxHz, longSide, shortSide, gpu, socName(), cpuScore, ready, tier, vulkan, temp)
    }

    private fun gpuPoints(gpu: String): Int {
        val g = gpu.lowercase()
        Regex("adreno[^0-9]*(\\d{3})").find(g)?.let {
            val n = it.groupValues[1].toInt()
            return when {
                n >= 700 -> 15
                n >= 640 -> 11
                n >= 600 -> 8
                else -> 5
            }
        }
        if (g.contains("immortalis") || g.contains("xclipse")) return 15
        Regex("mali-g(\\d+)").find(g)?.let {
            val n = it.groupValues[1].toInt()
            return when {
                n >= 100 || n >= 77 -> 14
                n >= 57 -> 9
                else -> 5
            }
        }
        return 6
    }

    /** Nome da GPU, lido de um contexto OpenGL temporário. */
    private fun glRenderer(): String = try {
        val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val ver = IntArray(2)
        EGL14.eglInitialize(dpy, ver, 0, ver, 1)
        val attribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val num = IntArray(1)
        EGL14.eglChooseConfig(dpy, attribs, 0, configs, 0, 1, num, 0)
        val eglCtx = EGL14.eglCreateContext(dpy, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        val surf = EGL14.eglCreatePbufferSurface(dpy, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        EGL14.eglMakeCurrent(dpy, surf, surf, eglCtx)
        val r = GLES20.glGetString(GLES20.GL_RENDERER) ?: "Desconhecida"
        EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(dpy, surf)
        EGL14.eglDestroyContext(dpy, eglCtx)
        r
    } catch (e: Throwable) {
        "Desconhecida"
    }

    // =====================================================================
    // Modo Jogo com otimização máxima
    // =====================================================================

    private fun gameModeButton(): View {
        val on = isGameOn()
        val r = Color.red(cAccent)
        val g = Color.green(cAccent)
        val b = Color.blue(cAccent)
        val light = Color.rgb(minOf(255, r + 25), minOf(255, g + 45), minOf(255, b + 20))
        val bg: Drawable = if (on) {
            GradientDrawable().apply {
                setColor(alpha(cAccent, 28))
                cornerRadius = dp(22).toFloat()
                setStroke(dp(2), cAccent)
            }
        } else {
            GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(cAccent, light)).apply {
                cornerRadius = dp(22).toFloat()
            }
        }
        val btn = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = RippleDrawable(ColorStateList.valueOf(Color.argb(50, 0, 0, 0)), bg, null)
            setPadding(dp(14), dp(11), dp(16), dp(11))
            setOnClickListener {
                if (isGameOn()) {
                    setGameMode(false, true)
                    showTab(0)
                } else {
                    turboMax()
                }
            }
            setOnLongClickListener {
                openSub("options")
                true
            }
        }
        val circle = FrameLayout(ctx).apply { background = oval(if (on) cAccent else Color.argb(40, 0, 0, 0), null) }
        circle.addView(icon(R.drawable.ic_nav_games, if (on) cBg else cBg), FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        btn.addView(circle, lp(dp(42), dp(42)))
        val texts = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
        }
        texts.addView(tv(if (on) "MODO JOGO ATIVO" else "ATIVAR MODO JOGO", 15f, if (on) cAccent else cBg, Typeface.DEFAULT_BOLD).apply {
            letterSpacing = 0.1f
        })
        val mins = (System.currentTimeMillis() - GameMode.startedAt(ctx)) / 60000
        val sub = if (on) {
            (if (mins < 1) "Ligado agora" else "Ligado há $mins min") + " · toque para desligar"
        } else {
            "Otimiza o celular ao máximo com 1 toque"
        }
        texts.addView(tv(sub, 11.5f, if (on) cMuted else Color.argb(200, 11, 11, 13)).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        btn.addView(texts, lp(0, wrap, 1f))
        btn.addView(tv(if (on) "ON" else "›", if (on) 13f else 26f, if (on) cAccent else cBg, Typeface.DEFAULT_BOLD))
        return btn
    }

    /** Um toque: liga o Não Perturbe e otimiza tudo (arquivos, cache dos apps, apps em segundo plano). */
    private fun turboMax() {
        if (Tasks.running != null) {
            toast("Espere a tarefa atual terminar.")
            return
        }
        if (!prefs.getBoolean("maxIntroSeen", false)) {
            val missing = mutableListOf<String>()
            if (!GameMode.hasAccess(ctx)) missing.add("Não Perturbe")
            if (!CleanerService.isEnabled(ctx)) missing.add("Assistente de limpeza")
            if (!Junk.hasUsageAccess(ctx)) missing.add("Acesso ao uso")
            if (!Junk.hasFilesAccess()) missing.add("Todos os arquivos")
            val msg = "Com um toque o Overdrive:\n" +
                "• Liga o Não Perturbe\n" +
                "• Apaga arquivos temporários, miniaturas e restos\n" +
                "• Limpa o cache dos apps\n" +
                "• Hiberna os apps abertos em segundo plano (menos WhatsApp, Telegram, Discord e apps de música)\n" +
                "• Limpa a área de transferência\n\n" +
                (if (missing.isEmpty()) "Tudo pronto para funcionar no máximo."
                else "Para otimizar no máximo, libere: ${missing.joinToString(", ")}. Sem isso ele faz só o que der.")
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Modo Jogo")
                .setMessage(msg)
                .setPositiveButton("Ativar") { _, _ ->
                    prefs.edit().putBoolean("maxIntroSeen", true).apply()
                    turboMax()
                }
                .setNeutralButton(if (missing.isEmpty()) null else "Liberar") { _, _ ->
                    prefs.edit().putBoolean("maxIntroSeen", true).apply()
                    showTab(2)
                }
                .setNegativeButton("Agora não", null)
                .show()
            return
        }
        if (!GameMode.hasAccess(ctx)) {
            setGameMode(true, true)
            return
        }
        clearClipboard()
        setGameMode(true, false)
        ensureNotifPermission()
        if (TaskService.start(ctx, TaskService.MAX)) toast("Modo Jogo ligado. Otimizando tudo…")
        showTab(0)
    }

    /** Ativado na Acessibilidade, mas o sistema não deixou rodar (comum em Xiaomi, Redmi e Poco). */
    private fun showAssistantNotRunning() {
        val brand = Build.MANUFACTURER.lowercase()
        val xiaomi = brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco")
        val msg = if (xiaomi) {
            "O Assistente está ativado, mas a HyperOS não deixou ele iniciar.\n\n" +
                "Para resolver:\n" +
                "1. Toque em Início automático e ative o Overdrive\n" +
                "2. Toque em Bateria e escolha Sem restrições\n" +
                "3. Toque em Acessibilidade, desligue e ligue de novo o Assistente do Overdrive\n\n" +
                "Depois disso ele continua funcionando mesmo com o app fechado."
        } else {
            "O Assistente está ativado, mas o sistema não deixou ele iniciar.\n\n" +
                "Para resolver:\n" +
                "1. Toque em Bateria e escolha Sem restrições (ou desative a otimização)\n" +
                "2. Toque em Acessibilidade, desligue e ligue de novo o Assistente do Overdrive"
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("O Assistente não está rodando")
            .setMessage(msg)
            .setPositiveButton("Acessibilidade") { _, _ -> openIntents(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .setNeutralButton("Bateria") { _, _ -> openBatteryExemption() }
            .setNegativeButton(if (xiaomi) "Início automático" else "Fechar") { _, _ ->
                if (xiaomi) openAutostart()
            }
            .show()
    }

    private fun openAutostart() {
        val miui = Intent().setClassName(
            "com.miui.securitycenter",
            "com.miui.permcenter.autostart.AutoStartManagementActivity"
        )
        openIntents(miui, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    @android.annotation.SuppressLint("BatteryLife")
    private fun openBatteryExemption() {
        val pm = getSystemService(PowerManager::class.java)
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            openIntents(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")),
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            )
        } else {
            openIntents(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }

    // =====================================================================
    // v2: Partidas
    // =====================================================================

    private fun statCol(parent: LinearLayout, title: String, value: String, color: Int) {
        val c = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        c.addView(tv(value, 16f, color, Typeface.DEFAULT_BOLD).apply { gravity = Gravity.CENTER })
        c.addView(tv(title, 11f, cMuted).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, 0)
        })
        parent.addView(c, lp(0, wrap, 1f))
    }

    private fun tempColor(t: Double): Int = when {
        t >= 42 -> cBad
        t >= 38 -> cWarn
        else -> cGood
    }

    private fun buildSessions(): View {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(32))
        }
        col.addView(subHeader("PARTIDAS"))
        val all = GameMode.sessions(ctx)
        val weekAgo = System.currentTimeMillis() - 7L * 24 * 3600 * 1000
        val week = all.filter { it.optLong("start") >= weekAgo }

        col.addView(card().apply {
            addView(tv("ÚLTIMOS 7 DIAS", 11f, cMuted, Typeface.DEFAULT_BOLD).apply { letterSpacing = 0.12f })
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(12), 0, 0)
            }
            statCol(row, "Partidas", "${week.size}", cText)
            statCol(row, "Tempo jogado", durationText(week.sumOf { it.optLong("dur") }), cAccent)
            val tMax = week.maxOfOrNull { it.optDouble("tMax") } ?: 0.0
            statCol(row, "Temp. máxima", if (week.isEmpty()) "—" else String.format("%.0f °C", tMax), if (week.isEmpty()) cText else tempColor(tMax))
            addView(row)
        })

        if (!prefs.getBoolean("autoDetect", false) || !CleanerService.isEnabled(ctx)) {
            col.addView(space(12))
            col.addView(card().apply {
                addView(tv("Para registrar as partidas sozinho", 15f, cText, fontMedium))
                addView(tv(
                    "Ative a detecção automática de jogos. O Overdrive anota tempo, bateria, temperatura e ping de cada partida " +
                        "e manda um resumo quando você sai do jogo.",
                    13f, cMuted
                ).apply { setPadding(0, dp(4), 0, 0) })
                addView(primaryButton("Ativar detecção") {
                    prefs.edit().putBoolean("autoDetect", true).apply()
                    if (!CleanerService.isEnabled(ctx)) showAssistantSetup() else toast("Detecção automática ligada")
                    openSub("sessions")
                })
            })
        }

        if (all.isEmpty()) {
            col.addView(space(12))
            col.addView(emptyState("Nenhuma partida ainda", "Jogue por mais de 2 minutos e o resumo aparece aqui."))
        } else {
            col.addView(section("Histórico"))
            val df = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.getDefault())
            for (s in all.take(40)) {
                val pkg = s.optString("pkg")
                col.addView(card().apply {
                    val head = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    val icon = try {
                        packageManager.getApplicationIcon(pkg)
                    } catch (e: Exception) {
                        null
                    }
                    head.addView(ImageView(ctx).apply { if (icon != null) setImageDrawable(icon) }, lp(dp(40), dp(40)))
                    val texts = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(12), 0, 0, 0)
                    }
                    texts.addView(tv(s.optString("label", pkg), 15f, cText, fontMedium).apply {
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    })
                    texts.addView(tv("${df.format(java.util.Date(s.optLong("start")))} · ${durationText(s.optLong("dur"))}", 12f, cMuted))
                    head.addView(texts, lp(0, wrap, 1f))
                    addView(head)
                    val stats = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        setPadding(0, dp(14), 0, 0)
                    }
                    val b0 = s.optInt("bat0", -1)
                    val b1 = s.optInt("bat1", -1)
                    val bat = if (b0 >= 0 && b1 >= 0) {
                        if (b1 <= b0) "-${b0 - b1}%" else "+${b1 - b0}%"
                    } else {
                        "—"
                    }
                    statCol(stats, "Bateria", bat, cText)
                    val tm = s.optDouble("tMax")
                    statCol(stats, "Temp. máx.", String.format("%.0f °C", tm), tempColor(tm))
                    val pa = s.optLong("pAvg", -1L)
                    statCol(stats, "Ping médio", if (pa >= 0) "$pa ms" else "—", if (pa < 0) cText else if (pa < 80) cGood else if (pa < 150) cWarn else cBad)
                    addView(stats)
                }.also { (it.layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(10) })
            }
        }
        return ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
            addView(col)
        }
    }

    // =====================================================================
    // v2: Mira
    // =====================================================================

    private var xhPreview: CrosshairView? = null

    private fun seekRow(title: String, min: Int, max: Int, value: Int, suffix: String, onChange: (Int) -> Unit): View {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        head.addView(tv(title, 14f, cText), lp(0, wrap, 1f))
        val label = tv("$value$suffix", 14f, cAccent, Typeface.DEFAULT_BOLD)
        head.addView(label)
        box.addView(head)
        box.addView(SeekBar(ctx).apply {
            this.max = max - min
            progress = (value - min).coerceIn(0, max - min)
            progressTintList = ColorStateList.valueOf(cAccent)
            thumbTintList = ColorStateList.valueOf(cAccent)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = p + min
                    label.text = "$v$suffix"
                    if (fromUser) onChange(v)
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    CleanerService.refreshCrosshair()
                }
            })
        }, lp(match, wrap).apply { topMargin = dp(4) })
        return box
    }

    private fun updateXhPreview() {
        val v = xhPreview ?: return
        v.setup(
            prefs.getInt("xhStyle", 0),
            prefs.getString("xhColor", CrosshairView.COLORS[0]) ?: CrosshairView.COLORS[0],
            prefs.getInt("xhAlpha", 90)
        )
        val size = dp(prefs.getInt("xhSize", 36))
        v.layoutParams = FrameLayout.LayoutParams(size, size, Gravity.CENTER).apply {
            leftMargin = dp(prefs.getInt("xhX", 0)) / 2
            topMargin = dp(prefs.getInt("xhY", 0)) / 2
        }
    }

    private fun buildCrosshair(): View {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(32))
        }
        col.addView(subHeader("MIRA"))
        col.addView(card().apply {
            addView(
                switchRow(
                    "Mostrar mira nos jogos",
                    "Aparece no centro da tela durante as partidas. É só visual: não mexe no jogo.",
                    prefs.getBoolean("xhair", false)
                ) { v ->
                    prefs.edit().putBoolean("xhair", v).apply()
                    if (v && !CleanerService.isEnabled(ctx)) showAssistantSetup()
                    if (v && !prefs.getBoolean("autoDetect", false)) {
                        toast("Dica: ligue a detecção automática para a mira aparecer em qualquer jogo")
                    }
                }
            )
        })
        col.addView(space(12))
        val previewBox = FrameLayout(ctx).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#2A2F3A"), Color.parseColor("#14161B"))
            ).apply { cornerRadius = dp(24).toFloat() }
        }
        val pv = CrosshairView(ctx)
        xhPreview = pv
        previewBox.addView(pv)
        previewBox.addView(tv("PRÉVIA", 10f, cMuted, Typeface.DEFAULT_BOLD).apply { letterSpacing = 0.15f },
            FrameLayout.LayoutParams(wrap, wrap, Gravity.TOP or Gravity.START).apply {
                topMargin = dp(12)
                leftMargin = dp(14)
            })
        col.addView(previewBox, lp(match, dp(170)))
        updateXhPreview()

        col.addView(section("Estilo"))
        col.addView(chips(CrosshairView.STYLES, prefs.getInt("xhStyle", 0)) { i ->
            prefs.edit().putInt("xhStyle", i).apply()
            updateXhPreview()
            CleanerService.refreshCrosshair()
        })

        col.addView(section("Cor"))
        val colors = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val currentColor = prefs.getString("xhColor", CrosshairView.COLORS[0])
        CrosshairView.COLORS.forEach { hex ->
            val dot = View(ctx).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor(hex))
                    if (hex == currentColor) setStroke(dp(3), cText)
                }
                setOnClickListener {
                    prefs.edit().putString("xhColor", hex).apply()
                    CleanerService.refreshCrosshair()
                    openSub("xhair")
                }
            }
            colors.addView(dot, lp(dp(34), dp(34)).apply { marginEnd = dp(12) })
        }
        col.addView(colors)

        col.addView(section("Ajustes"))
        col.addView(card().apply {
            addView(seekRow("Tamanho", 16, 96, prefs.getInt("xhSize", 36), " dp") { v ->
                prefs.edit().putInt("xhSize", v).apply()
                updateXhPreview()
            })
            addView(seekRow("Opacidade", 30, 100, prefs.getInt("xhAlpha", 90), "%") { v ->
                prefs.edit().putInt("xhAlpha", v).apply()
                updateXhPreview()
            })
            addView(seekRow("Horizontal", -60, 60, prefs.getInt("xhX", 0), "") { v ->
                prefs.edit().putInt("xhX", v).apply()
                updateXhPreview()
            })
            addView(seekRow("Vertical", -60, 60, prefs.getInt("xhY", 0), "") { v ->
                prefs.edit().putInt("xhY", v).apply()
                updateXhPreview()
            })
            addView(smallButton("Centralizar") {
                prefs.edit().putInt("xhX", 0).putInt("xhY", 0).apply()
                CleanerService.refreshCrosshair()
                openSub("xhair")
            })
        })
        col.addView(primaryButton("Testar na tela por 5 segundos") {
            when {
                !CleanerService.isEnabled(ctx) -> showAssistantSetup()
                !CleanerService.previewCrosshair(5000) -> showAssistantNotRunning()
                else -> toast("Olhe o centro da tela")
            }
        })
        return ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
            addView(col)
        }
    }

    // =====================================================================
    // v2: Central de rede
    // =====================================================================

    @Volatile private var speedRunning = false
    private var speedGauge: GaugeView? = null
    private var speedDl: TextView? = null
    private var speedUl: TextView? = null
    private var speedPing: TextView? = null
    private var speedStatus: TextView? = null
    private var speedBtn: TextView? = null
    private var dnsBox: LinearLayout? = null
    private var dnsResults: List<Pair<Triple<String, String, String>, Long?>> = emptyList()
    private var dnsRunning = false

    private val dnsServers = listOf(
        Triple("Cloudflare", "one.one.one.one", "1.1.1.1"),
        Triple("Google", "dns.google", "8.8.8.8"),
        Triple("Quad9", "dns.quad9.net", "9.9.9.9"),
        Triple("AdGuard", "dns.adguard-dns.com", "94.140.14.14")
    )

    private fun mbpsText(v: Double): String = if (v >= 100) String.format("%.0f", v) else String.format("%.1f", v)

    private fun setSpeedGauge(mbps: Double, label: String) {
        val frac = (Math.log10(1 + mbps) / Math.log10(1001.0)).toFloat()
        speedGauge?.set(frac, mbpsText(mbps), label, cAccent)
    }

    @Suppress("DEPRECATION")
    private fun wifiDetails(): String? = try {
        val wm = applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)
        val info = wm.connectionInfo
        if (info == null || info.networkId == -1) {
            null
        } else {
            val rssi = info.rssi
            val quality = when {
                rssi >= -55 -> "ótimo"
                rssi >= -67 -> "bom"
                rssi >= -75 -> "regular"
                else -> "fraco"
            }
            val band = if (info.frequency >= 4900) "5 GHz" else "2,4 GHz"
            "Sinal $quality ($rssi dBm) · $band · conexão de ${info.linkSpeed} Mbps"
        }
    } catch (e: Exception) {
        null
    }

    private fun buildNetwork(): View {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(32))
        }
        col.addView(subHeader("REDE"))
        val wifi = wifiDetails()
        if (wifi != null) {
            col.addView(card().apply {
                addView(tv("WI-FI CONECTADO", 11f, cMuted, Typeface.DEFAULT_BOLD).apply { letterSpacing = 0.12f })
                addView(tv(wifi, 14f, cText).apply { setPadding(0, dp(4), 0, 0) })
                if (wifi.contains("2,4 GHz")) {
                    addView(tv("Dica: se o roteador tiver rede 5 GHz, ela costuma dar ping menor.", 12.5f, cWarn).apply {
                        setPadding(0, dp(6), 0, 0)
                    })
                }
            })
            col.addView(space(12))
        }

        col.addView(card().apply {
            addView(tv("TESTE DE VELOCIDADE", 11f, cMuted, Typeface.DEFAULT_BOLD).apply { letterSpacing = 0.12f })
            val g = GaugeView(ctx).apply { track = cTrack }
            speedGauge = g
            addView(LinearLayout(ctx).apply {
                gravity = Gravity.CENTER
                addView(g, lp(dp(180), dp(180)))
            }, lp(match, wrap).apply { topMargin = dp(8) })
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(8), 0, 0)
            }
            fun stat(title: String): TextView {
                val c = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                }
                val v = tv("—", 17f, cText, Typeface.DEFAULT_BOLD)
                c.addView(v)
                c.addView(tv(title, 11f, cMuted).apply { setPadding(0, dp(2), 0, 0) })
                row.addView(c, lp(0, wrap, 1f))
                return v
            }
            speedDl = stat("Download (Mbps)")
            speedUl = stat("Upload (Mbps)")
            speedPing = stat("Ping (ms)")
            addView(row)
            val status = tv("Mede a velocidade real da sua internet agora.", 12.5f, cMuted).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, 0)
            }
            speedStatus = status
            addView(status, lp(match, wrap))
            val btn = primaryButton(if (speedRunning) "Parar" else "Iniciar teste") {
                if (speedRunning) speedRunning = false else startSpeedTest()
            }
            speedBtn = btn
            addView(btn)
            addView(tv("Usa de 50 a 300 MB de dados. Prefira testar no Wi-Fi.", 11.5f, cFaint).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, 0)
            }, lp(match, wrap))
        })
        val last = prefs.getString("lastSpeed", null)
        if (last != null && !speedRunning) {
            val p = last.split(";")
            if (p.size == 3) {
                speedDl?.text = p[0]
                speedUl?.text = p[1]
                speedPing?.text = p[2]
                setSpeedGauge(p[0].replace(",", ".").toDoubleOrNull() ?: 0.0, "Último teste")
            }
        } else {
            setSpeedGauge(0.0, "Mbps")
        }

        col.addView(section("DNS mais rápido"))
        col.addView(card().apply {
            addView(tv(
                "O DNS é quem encontra o endereço dos servidores. Um DNS rápido faz os jogos e sites conectarem mais rápido. " +
                    "O Overdrive mede os principais e indica o melhor para o DNS privado do Android.",
                13f, cMuted
            ))
            val current = try {
                Settings.Global.getString(contentResolver, "private_dns_specifier")
            } catch (e: Exception) {
                null
            }
            if (!current.isNullOrBlank()) {
                addView(tv("DNS privado atual: $current", 12.5f, cText).apply { setPadding(0, dp(8), 0, 0) })
            }
            val box = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(8), 0, 0)
            }
            dnsBox = box
            addView(box)
            addView(primaryButton(if (dnsRunning) "Medindo…" else "Medir DNS") { startDnsTest() })
        })
        renderDns()
        return ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
            addView(col)
        }
    }

    private fun startSpeedTest() {
        if (speedRunning) return
        speedRunning = true
        speedBtn?.text = "Parar"
        speedDl?.text = "—"
        speedUl?.text = "—"
        speedPing?.text = "—"
        speedStatus?.text = "Medindo o ping…"
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Thread {
            val pings = ArrayList<Long>()
            try {
                val addr = InetAddress.getByName("speed.cloudflare.com")
                repeat(8) {
                    if (!speedRunning) return@repeat
                    try {
                        Socket().use { s ->
                            val t0 = System.nanoTime()
                            s.connect(InetSocketAddress(addr, 443), 2000)
                            pings.add((System.nanoTime() - t0) / 1_000_000)
                        }
                    } catch (e: Exception) {
                        // perdeu um
                    }
                    Thread.sleep(120)
                }
            } catch (e: Exception) {
                // sem DNS
            }
            val ping = if (pings.isEmpty()) "—" else "${pings.sorted()[pings.size / 2]}"
            runOnUiThread {
                speedPing?.text = ping
                speedStatus?.text = "Medindo o download…"
            }
            var dl = 0.0
            if (speedRunning) {
                dl = measureThroughput(true, 8) { v ->
                    runOnUiThread {
                        setSpeedGauge(v, "Download")
                        speedDl?.text = mbpsText(v)
                    }
                }
            }
            runOnUiThread { speedStatus?.text = "Medindo o upload…" }
            var ul = 0.0
            if (speedRunning) {
                ul = measureThroughput(false, 6) { v ->
                    runOnUiThread {
                        setSpeedGauge(v, "Upload")
                        speedUl?.text = mbpsText(v)
                    }
                }
            }
            val ok = speedRunning
            speedRunning = false
            runOnUiThread {
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                speedBtn?.text = "Testar de novo"
                if (ok && dl > 0) {
                    speedDl?.text = mbpsText(dl)
                    speedUl?.text = if (ul > 0) mbpsText(ul) else "—"
                    setSpeedGauge(dl, "Mbps de download")
                    prefs.edit().putString("lastSpeed", "${mbpsText(dl)};${if (ul > 0) mbpsText(ul) else "—"};$ping").apply()
                    speedStatus?.text = when {
                        dl >= 50 -> "Excelente para jogar e fazer stream."
                        dl >= 15 -> "Boa para jogar online."
                        dl >= 5 -> "Dá para jogar, mas downloads e atualizações vão demorar."
                        else -> "Internet lenta. Tente outra rede ou chegue mais perto do roteador."
                    }
                } else {
                    speedStatus?.text = if (ok) "Não foi possível concluir. Confira a conexão." else "Teste interrompido."
                }
            }
        }.start()
    }

    /** Mede Mbps por alguns segundos, ignorando o primeiro 1,5 s (aceleração da conexão). */
    private fun measureThroughput(download: Boolean, seconds: Int, onProgress: (Double) -> Unit): Double {
        val total = java.util.concurrent.atomic.AtomicLong(0)
        val start = System.nanoTime()
        val end = start + seconds * 1_000_000_000L
        val threadCount = if (download) 4 else 3
        val workers = (0 until threadCount).map {
            Thread {
                val buf = ByteArray(64 * 1024)
                while (System.nanoTime() < end && speedRunning) {
                    var conn: java.net.HttpURLConnection? = null
                    try {
                        if (download) {
                            conn = java.net.URL("https://speed.cloudflare.com/__down?bytes=25000000").openConnection() as java.net.HttpURLConnection
                            conn.connectTimeout = 5000
                            conn.readTimeout = 5000
                            conn.inputStream.use { ins ->
                                while (System.nanoTime() < end && speedRunning) {
                                    val n = ins.read(buf)
                                    if (n < 0) break
                                    total.addAndGet(n.toLong())
                                }
                            }
                        } else {
                            val size = 4_000_000
                            conn = java.net.URL("https://speed.cloudflare.com/__up").openConnection() as java.net.HttpURLConnection
                            conn.connectTimeout = 5000
                            conn.readTimeout = 5000
                            conn.doOutput = true
                            conn.requestMethod = "POST"
                            conn.setFixedLengthStreamingMode(size)
                            conn.setRequestProperty("Content-Type", "application/octet-stream")
                            conn.outputStream.use { out ->
                                var sent = 0
                                while (sent < size && System.nanoTime() < end && speedRunning) {
                                    val n = minOf(buf.size, size - sent)
                                    out.write(buf, 0, n)
                                    sent += n
                                    total.addAndGet(n.toLong())
                                }
                            }
                            conn.responseCode
                        }
                    } catch (e: Exception) {
                        try {
                            Thread.sleep(150)
                        } catch (ie: InterruptedException) {
                            break
                        }
                    } finally {
                        conn?.disconnect()
                    }
                }
            }
        }
        workers.forEach { it.start() }
        var baseBytes = -1L
        var baseTime = 0L
        var result = 0.0
        while (System.nanoTime() < end && speedRunning) {
            try {
                Thread.sleep(250)
            } catch (e: InterruptedException) {
                break
            }
            val now = System.nanoTime()
            if (baseBytes < 0 && now - start >= 1_500_000_000L) {
                baseBytes = total.get()
                baseTime = now
            }
            if (baseBytes >= 0 && now > baseTime) {
                result = (total.get() - baseBytes) * 8.0 / ((now - baseTime) / 1e9) / 1e6
                onProgress(result)
            } else {
                val el = (now - start) / 1e9
                if (el > 0) onProgress(total.get() * 8.0 / el / 1e6)
            }
        }
        workers.forEach {
            try {
                it.join(3000)
            } catch (e: InterruptedException) {
                // segue
            }
        }
        return result
    }

    private fun startDnsTest() {
        if (dnsRunning) return
        dnsRunning = true
        dnsResults = emptyList()
        renderDns()
        Thread {
            val results = dnsServers.map { s ->
                val times = ArrayList<Long>()
                repeat(5) {
                    try {
                        Socket().use { sock ->
                            val t0 = System.nanoTime()
                            sock.connect(InetSocketAddress(InetAddress.getByName(s.third), 853), 2000)
                            times.add((System.nanoTime() - t0) / 1_000_000)
                        }
                    } catch (e: Exception) {
                        // sem resposta
                    }
                }
                s to (if (times.isEmpty()) null else times.sorted()[times.size / 2])
            }.sortedBy { it.second ?: Long.MAX_VALUE }
            runOnUiThread {
                dnsResults = results
                dnsRunning = false
                if (subPage == "network") openSub("network")
            }
        }.start()
    }

    private fun renderDns() {
        val box = dnsBox ?: return
        box.removeAllViews()
        if (dnsRunning) {
            box.addView(tv("Medindo Cloudflare, Google, Quad9 e AdGuard…", 13f, cMuted).apply { setPadding(0, dp(6), 0, 0) })
            return
        }
        if (dnsResults.isEmpty()) return
        val best = dnsResults.firstOrNull { it.second != null }
        dnsResults.forEachIndexed { i, (s, ms) ->
            if (i > 0) box.addView(divider(8))
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(tv(s.first, 15f, cText, fontMedium))
            texts.addView(tv(s.second, 12f, cMuted))
            row.addView(texts, lp(0, wrap, 1f))
            if (best != null && s == best.first) {
                row.addView(pill("MAIS RÁPIDO", cGood), lp(wrap, wrap).apply { marginEnd = dp(10) })
            }
            row.addView(tv(if (ms != null) "$ms ms" else "sem resposta", 14f, if (ms == null) cBad else cText, Typeface.DEFAULT_BOLD))
            box.addView(row)
        }
        if (best != null) {
            box.addView(primaryButton("Usar ${best.first.first}") { useDns(best.first.second) })
        }
    }

    private fun useDns(host: String) {
        try {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("DNS", host))
        } catch (e: Exception) {
            // sem área de transferência
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Configurar DNS privado")
            .setMessage(
                "O endereço \"$host\" já foi copiado.\n\n" +
                    "1. Toque em Abrir configurações\n" +
                    "2. Entre em Rede e internet (ou Conexões) › DNS privado\n" +
                    "3. Escolha \"Nome do host do provedor\" e cole o endereço\n" +
                    "4. Salve\n\n" +
                    "Na Xiaomi fica em Conexão e compartilhamento › DNS privado."
            )
            .setPositiveButton("Abrir configurações") { _, _ ->
                openIntents(Intent(Settings.ACTION_WIRELESS_SETTINGS), Intent(Settings.ACTION_SETTINGS))
            }
            .setNegativeButton("Fechar", null)
            .show()
    }

    // =====================================================================
    // v2: Teste de estabilidade (throttling)
    // =====================================================================

    @Volatile private var stabRunning = false
    private var stabScores: List<Long> = emptyList()
    private var stabTemps: List<Float> = emptyList()

    private fun cpuBurst(ms: Long): Long {
        val cores = Runtime.getRuntime().availableProcessors()
        val counts = LongArray(cores)
        val end = System.nanoTime() + ms * 1_000_000L
        val threads = (0 until cores).map { i ->
            Thread {
                var x = 1.0
                var c = 0L
                while (System.nanoTime() < end && stabRunning) {
                    for (k in 0 until 1000) x = Math.sqrt(x * 1.0000001 + 0.5)
                    c++
                }
                counts[i] = c + (if (x < 0) 1 else 0)
            }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        return counts.sum()
    }

    private fun startStability() {
        if (stabRunning) return
        stabRunning = true
        stabScores = emptyList()
        stabTemps = listOf(GameMode.batteryTemp(ctx))
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        renderGfx()
        Thread {
            for (i in 0 until 12) {
                if (!stabRunning) break
                val score = cpuBurst(10_000) / 10
                val temp = GameMode.batteryTemp(ctx)
                runOnUiThread {
                    stabScores = stabScores + score
                    stabTemps = stabTemps + temp
                    if (subPage == "gfx") renderGfx()
                }
            }
            runOnUiThread {
                stabRunning = false
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                if (subPage == "gfx") renderGfx()
            }
        }.start()
    }

    private fun stabilityCard(): View = gfxCard().apply {
        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(icon(R.drawable.ic_flame, cAccent), lp(dp(22), dp(22)))
        top.addView(tv("TESTE DE ESTABILIDADE", 15f, cText, monoBold).apply {
            letterSpacing = 0.08f
            setPadding(dp(10), 0, 0, 0)
        })
        addView(top)
        addView(tv(
            "Força o processador por 2 minutos e mostra quanto desempenho ele perde quando esquenta, " +
                "como acontece numa partida longa.",
            13f, cMuted
        ).apply { setPadding(0, dp(8), 0, 0) })

        val scores = stabScores
        if (scores.isNotEmpty()) {
            val maxS = scores.maxOrNull()?.coerceAtLeast(1L) ?: 1L
            val chart = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.BOTTOM
                setPadding(0, dp(14), 0, 0)
            }
            for (i in 0 until 12) {
                val s = scores.getOrNull(i)
                val h = if (s == null) 4 else (8 + 82 * s / maxS).toInt()
                val ratio = if (s == null) 1.0 else s.toDouble() / maxS
                val color = when {
                    s == null -> cTrack
                    ratio >= 0.9 -> cAccent
                    ratio >= 0.75 -> cWarn
                    else -> cBad
                }
                chart.addView(View(ctx).apply { background = surface(4, color, null) }, lp(0, dp(h), 1f).apply {
                    marginEnd = if (i < 11) dp(4) else 0
                })
            }
            addView(chart, lp(match, dp(104)))
            val first = scores.take(2).maxOrNull() ?: 1L
            val lastAvg = scores.takeLast(3).average()
            val stab = if (scores.size >= 4) (lastAvg * 100 / first).toInt().coerceIn(0, 100) else -1
            val t0 = stabTemps.firstOrNull() ?: 0f
            val t1 = stabTemps.lastOrNull() ?: 0f
            val res = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(14), 0, 0)
            }
            statCol(res, "Estabilidade", if (stab >= 0) "$stab%" else "…", if (stab >= 90) cGood else if (stab >= 75) cWarn else if (stab >= 0) cBad else cText)
            statCol(res, "Temperatura", String.format("%.0f → %.0f °C", t0, t1), tempColor(t1.toDouble()))
            statCol(res, "Tempo", "${scores.size * 10} s", cText)
            addView(res)
            if (!stabRunning && stab >= 0) {
                addView(tv(
                    when {
                        stab >= 90 -> "Excelente: mantém o desempenho mesmo quente."
                        stab >= 75 -> "Bom: perde um pouco quando esquenta."
                        stab >= 60 -> "Regular: perde desempenho em partidas longas. Use gráficos um nível abaixo."
                        else -> "Fraco: esquenta e reduz bastante. Use gráficos leves e tire a capinha."
                    },
                    13.5f, cText
                ).apply { setPadding(0, dp(12), 0, 0) })
            }
        }
        addView(primaryButton(if (stabRunning) "Parar teste" else if (scores.isEmpty()) "Iniciar teste (2 min)" else "Testar de novo") {
            if (stabRunning) stabRunning = false else startStability()
        })
    }

    // =====================================================================
    // HUD de jogo
    // =====================================================================

    private fun buildHudPage(): View {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(32))
        }
        col.addView(subHeader("HUD DE JOGO"))
        col.addView(card().apply {
            addView(
                switchRow(
                    "Mostrar HUD nos jogos",
                    "Aparece por cima de qualquer jogo marcado como jogo. Arraste para mudar de lugar.",
                    prefs.getBoolean("hud", false)
                ) { v ->
                    prefs.edit().putBoolean("hud", v).apply()
                    if (v) {
                        when {
                            !CleanerService.isEnabled(ctx) -> showAssistantSetup()
                            !CleanerService.isRunning() -> showAssistantNotRunning()
                        }
                    }
                }
            )
        })

        if (prefs.getBoolean("hud", false) && CleanerService.isEnabled(ctx) && !CleanerService.isRunning()) {
            col.addView(space(12))
            col.addView(card().apply {
                background = surface(24, alpha(cBad, 26), alpha(cBad, 120))
                addView(tv("O Assistente não está rodando", 15f, cText, fontMedium))
                addView(tv("Sem ele o HUD não aparece. Na Xiaomi e no Poco, ative o Início automático do Overdrive.", 13f, cMuted).apply {
                    setPadding(0, dp(4), 0, 0)
                })
                addView(smallButton("Resolver") { showAssistantNotRunning() })
            })
        }

        col.addView(section("O que mostrar"))
        col.addView(card().apply {
            val items = listOf(
                Triple("hudTemp", "Temperatura", "Fica amarela a partir de 38 °C e vermelha a partir de 42 °C"),
                Triple("hudBat", "Bateria", "Porcentagem atual"),
                Triple("hudPing", "Ping", "Medido a cada 4 segundos"),
                Triple("hudRam", "Memória RAM", "Quanto da memória está em uso"),
                Triple("hudWatt", "Consumo", "Quantos watts o celular está gastando agora"),
                Triple("hudHz", "Taxa da tela", "Em Hz, como a tela está atualizando agora"),
                Triple("hudClock", "Hora", "Relógio para não perder a hora")
            )
            items.forEachIndexed { i, (key, title, sub) ->
                if (i > 0) addView(divider(10))
                addView(switchRow(title, sub, prefs.getBoolean(key, true)) { v ->
                    prefs.edit().putBoolean(key, v).apply()
                    CleanerService.refreshHud()
                })
            }
        })

        col.addView(primaryButton("Testar na tela por 8 segundos") {
            when {
                !CleanerService.isEnabled(ctx) -> showAssistantSetup()
                !CleanerService.previewHud(8000) -> showAssistantNotRunning()
                else -> toast("O HUD aparece no topo da tela. Arraste para mover.")
            }
        })

        col.addView(section("E o FPS?"))
        col.addView(card().apply {
            addView(tv(
                "O Android não deixa um app comum ler o FPS de outro app: só o próprio sistema ou um celular com root. " +
                    "Apps que mostram FPS sem root inventam o número ou mostram só a taxa da tela.\n\n" +
                    "Para ver o FPS real no Xiaomi ou Poco: abra o jogo, deslize da borda da tela para abrir o Game Turbo " +
                    "da Xiaomi e ative o monitor de desempenho. Dá para usar junto com o HUD do Overdrive.",
                13f, cMuted
            ))
        })
        return ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
            addView(col)
        }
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
        col.addView(tv(title.uppercase(), 22f, cText, Typeface.DEFAULT_BOLD).apply { letterSpacing = 0.14f })
        val sub = tv(subtitle, 14f, cMuted).apply { setPadding(0, dp(6), 0, dp(20)) }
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
        background = surface(24, cSurface, null)
        setPadding(dp(18), dp(18), dp(18), dp(18))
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
            surface(16, cAccent, null),
            null
        )
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(12), dp(15), dp(12), dp(15))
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
                t.background = if (on) surface(9, cAccent, null) else null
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
