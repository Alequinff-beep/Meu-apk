package com.alequinff.gameturbo

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.NotificationManager
import android.content.ContentUris
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.BaseColumns
import android.provider.MediaStore
import android.provider.Settings
import android.text.TextUtils
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private data class AppItem(val label: String, val pkg: String, val icon: Drawable, val isGame: Boolean)
    private data class BigFile(val uri: Uri, val name: String, val size: Long, val folder: String)

    // ---------- Cores ----------
    private val bgColor = Color.parseColor("#0B0F1A")
    private val cardColor = Color.parseColor("#161C2C")
    private val trackColor = Color.parseColor("#262F45")
    private val accent = Color.parseColor("#00E5FF")
    private val accent2 = Color.parseColor("#FF2E88")
    private val textColor = Color.parseColor("#F2F5FA")
    private val muted = Color.parseColor("#8A93A6")
    private val okColor = Color.parseColor("#3DDC84")
    private val warnColor = Color.parseColor("#FFB020")
    private val hotColor = Color.parseColor("#FF4D4D")

    private val match = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

    private val reqMedia = 10
    private val reqDelete = 11
    private val bigFileBytes = 50L * 1024 * 1024

    private val prefs by lazy { getSharedPreferences("turbo", MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var content: FrameLayout
    private val tabs = mutableListOf<TextView>()
    private var currentTab = 0

    // Painel
    private lateinit var ramText: TextView
    private lateinit var ramBar: ProgressBar
    private lateinit var storageText: TextView
    private lateinit var storageBar: ProgressBar
    private lateinit var batteryText: TextView
    private lateinit var tempText: TextView
    private lateinit var gameBtn: TextView

    // Jogos
    private var showAll = false

    // Limpeza
    private lateinit var cleanList: LinearLayout
    private lateinit var deleteBtn: TextView
    private val bigFiles = mutableListOf<BigFile>()
    private val selected = mutableSetOf<Uri>()
    private var scanned = false
    private var askedMedia = false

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

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgColor)
        }
        root.addView(label("⚡ GAME TURBO", 24f, accent, true).apply {
            setPadding(dp(20), dp(18), dp(20), dp(10))
            letterSpacing = 0.08f
        })

        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(match, 0, 1f))

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(cardColor)
        }
        listOf("Painel", "Jogos", "Limpeza").forEachIndexed { i, name ->
            val t = label(name, 15f, muted, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(16), 0, dp(16))
                setOnClickListener { showTab(i) }
            }
            tabs.add(t)
            nav.addView(t, LinearLayout.LayoutParams(0, wrap, 1f))
        }
        root.addView(nav, LinearLayout.LayoutParams(match, wrap))

        setContentView(root)
        showTab(0)
    }

    override fun onResume() {
        super.onResume()
        syncGameModeState()
        if (currentTab == 0) startRefresh()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refresher)
    }

    private fun showTab(i: Int) {
        currentTab = i
        tabs.forEachIndexed { j, t -> t.setTextColor(if (j == i) accent else muted) }
        handler.removeCallbacks(refresher)
        content.removeAllViews()
        content.addView(
            when (i) {
                0 -> buildDashboard()
                1 -> buildGames()
                else -> buildCleaner()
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
        val (scroll, col) = page()

        col.addView(card().apply {
            addView(label("Memória RAM", 13f, muted))
            ramText = label("…", 18f, textColor, true)
            addView(ramText)
            ramBar = bar()
            addView(ramBar)
        })

        col.addView(card().apply {
            addView(label("Armazenamento", 13f, muted))
            storageText = label("…", 18f, textColor, true)
            addView(storageText)
            storageBar = bar()
            addView(storageBar)
        })

        col.addView(card().apply {
            addView(label("Bateria e temperatura", 13f, muted))
            batteryText = label("…", 18f, textColor, true)
            addView(batteryText)
            tempText = label("", 14f, muted).apply { setPadding(0, dp(6), 0, 0) }
            addView(tempText)
        })

        gameBtn = button("", accent) { setGameMode(!prefs.getBoolean("gameMode", false), true) }
        col.addView(gameBtn)

        col.addView(
            label(
                "O Modo Jogo liga o Não Perturbe para nenhuma notificação atrapalhar a partida " +
                    "(chamadas de favoritos continuam passando). Na aba Jogos, tocar num jogo " +
                    "já abre ele com o modo ligado.",
                13f, muted
            ).apply { setPadding(dp(4), dp(12), dp(4), 0) }
        )

        updateGameModeButton()
        updateStats()
        return scroll
    }

    private fun updateStats() {
        if (currentTab != 0 || !::ramText.isInitialized) return

        // RAM
        val am = getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val ramUsed = mi.totalMem - mi.availMem
        val ramPct = if (mi.totalMem > 0) (ramUsed * 100 / mi.totalMem).toInt() else 0
        ramText.text = "${fmt(ramUsed)} de ${fmt(mi.totalMem)} em uso"
        ramBar.progress = ramPct
        ramBar.progressTintList = ColorStateList.valueOf(if (ramPct >= 85) warnColor else accent)

        // Armazenamento
        val st = StatFs(Environment.getDataDirectory().path)
        val used = st.totalBytes - st.availableBytes
        val stPct = if (st.totalBytes > 0) (used * 100 / st.totalBytes).toInt() else 0
        storageText.text = "${fmt(st.availableBytes)} livres de ${fmt(st.totalBytes)}"
        storageBar.progress = stPct
        storageBar.progressTintList = ColorStateList.valueOf(if (stPct >= 90) hotColor else accent)

        // Bateria
        val b = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else 0
        val temp = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
        val charging = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        batteryText.text = "$pct%  •  ${String.format("%.1f", temp)} °C" + (if (charging) "  •  carregando" else "")

        val (msg, color) = when {
            temp >= 42f -> "Quente! Deixe o celular esfriar antes de jogar — o sistema já está reduzindo o desempenho." to hotColor
            temp >= 38f -> "Morno: o desempenho pode cair. Tire a capinha e evite jogar carregando." to warnColor
            else -> "Temperatura boa para jogar." to okColor
        }
        tempText.text = msg
        tempText.setTextColor(color)
    }

    // ---------- Modo Jogo (Não Perturbe) ----------

    private fun nm(): NotificationManager = getSystemService(NotificationManager::class.java)

    private fun setGameMode(on: Boolean, askPermission: Boolean): Boolean {
        val nm = nm()
        if (!nm.isNotificationPolicyAccessGranted) {
            if (askPermission) {
                toast("Ative o Game Turbo na lista de acesso ao Não Perturbe e volte aqui.")
                try {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                } catch (e: Exception) {
                    toast("Não consegui abrir as configurações.")
                }
            }
            return false
        }
        if (on) {
            if (!prefs.getBoolean("gameMode", false)) {
                prefs.edit().putInt("prevFilter", nm.currentInterruptionFilter).apply()
            }
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        } else {
            var prev = prefs.getInt("prevFilter", NotificationManager.INTERRUPTION_FILTER_ALL)
            if (prev !in 1..4 || prev == NotificationManager.INTERRUPTION_FILTER_PRIORITY) {
                prev = NotificationManager.INTERRUPTION_FILTER_ALL
            }
            nm.setInterruptionFilter(prev)
        }
        prefs.edit().putBoolean("gameMode", on).apply()
        updateGameModeButton()
        return true
    }

    /** Se o usuário desligou o Não Perturbe por fora, o botão acompanha. */
    private fun syncGameModeState() {
        if (prefs.getBoolean("gameMode", false) &&
            nm().currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
        ) {
            prefs.edit().putBoolean("gameMode", false).apply()
        }
        updateGameModeButton()
    }

    private fun updateGameModeButton() {
        if (!::gameBtn.isInitialized) return
        val on = prefs.getBoolean("gameMode", false)
        gameBtn.text = if (on) "🎮 MODO JOGO LIGADO  •  tocar para desligar" else "🎮 ATIVAR MODO JOGO"
        gameBtn.background = rounded(if (on) accent2 else accent, 14)
        gameBtn.setTextColor(if (on) Color.WHITE else Color.BLACK)
    }

    // =====================================================================
    // Jogos
    // =====================================================================

    private fun buildGames(): View {
        val (scroll, col) = page()
        col.addView(
            label("Toque num jogo para abrir com o Modo Jogo. Segure para marcar ou desmarcar como jogo.", 13f, muted)
                .apply { setPadding(dp(4), 0, dp(4), dp(10)) }
        )
        col.addView(
            label(if (showAll) "◀ Ver só os jogos" else "Mostrar todos os apps ▶", 14f, accent, true).apply {
                setPadding(dp(4), dp(4), dp(4), dp(14))
                setOnClickListener {
                    showAll = !showAll
                    showTab(1)
                }
            }
        )
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(list)
        list.addView(label("Carregando…", 14f, muted))

        Thread {
            val apps = loadApps()
            runOnUiThread { if (currentTab == 1) fillGames(list, apps) }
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
            .mapNotNull { ri ->
                val ai = ri.activityInfo.applicationInfo
                val pkg = ai.packageName
                val auto = ai.category == ApplicationInfo.CATEGORY_GAME ||
                    (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0
                val isGame = (auto && pkg !in notGames) || pkg in favs
                if (!showAll && !isGame) {
                    null
                } else {
                    AppItem(ri.loadLabel(pm).toString(), pkg, ri.loadIcon(pm), isGame)
                }
            }
            .sortedWith(compareByDescending<AppItem> { it.isGame }.thenBy { it.label.lowercase() })
    }

    private fun fillGames(list: LinearLayout, apps: List<AppItem>) {
        list.removeAllViews()
        if (apps.isEmpty()) {
            list.addView(
                label(
                    "Nenhum jogo encontrado. Toque em \"Mostrar todos os apps\" e segure um app para marcar como jogo.",
                    14f, muted
                )
            )
            return
        }
        for (app in apps) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(cardColor, 14)
                setPadding(dp(12), dp(10), dp(14), dp(10))
                layoutParams = LinearLayout.LayoutParams(match, wrap).apply { bottomMargin = dp(8) }
            }
            row.addView(ImageView(this).apply { setImageDrawable(app.icon) }, LinearLayout.LayoutParams(dp(44), dp(44)))
            row.addView(
                label(app.label, 16f, textColor, true).apply {
                    setPadding(dp(14), 0, dp(8), 0)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                },
                LinearLayout.LayoutParams(0, wrap, 1f)
            )
            if (app.isGame) row.addView(label("JOGO", 11f, accent, true))
            row.setOnClickListener { launchGame(app) }
            row.setOnLongClickListener {
                toggleGame(app)
                true
            }
            list.addView(row)
        }
    }

    private fun toggleGame(app: AppItem) {
        val favs = (prefs.getStringSet("favs", emptySet()) ?: emptySet()).toMutableSet()
        val notGames = (prefs.getStringSet("notGames", emptySet()) ?: emptySet()).toMutableSet()
        if (app.isGame) {
            favs.remove(app.pkg)
            notGames.add(app.pkg)
            toast("${app.label} saiu da lista de jogos")
        } else {
            favs.add(app.pkg)
            notGames.remove(app.pkg)
            toast("${app.label} agora é um jogo ⚡")
        }
        prefs.edit().putStringSet("favs", favs).putStringSet("notGames", notGames).apply()
        showTab(1)
    }

    private fun launchGame(app: AppItem) {
        val intent = packageManager.getLaunchIntentForPackage(app.pkg)
        if (intent == null) {
            toast("Não foi possível abrir ${app.label}.")
            return
        }
        if (setGameMode(true, false)) {
            toast("Modo Jogo ligado ⚡ Bom jogo!")
        } else {
            toast("Dica: libere o Não Perturbe no Painel para silenciar as notificações.")
        }
        startActivity(intent)
    }

    // =====================================================================
    // Limpeza
    // =====================================================================

    private fun buildCleaner(): View {
        val (scroll, col) = page()

        col.addView(card().apply {
            addView(label("Limpeza do sistema", 18f, textColor, true))
            addView(
                label(
                    "Abre a limpeza do próprio Android, que apaga cache dos apps, arquivos " +
                        "temporários e downloads antigos. Só o sistema tem permissão pra isso.",
                    13f, muted
                ).apply { setPadding(0, dp(6), 0, 0) }
            )
            addView(button("Liberar espaço", accent) { openSystemCleaner() })
        })

        col.addView(card().apply {
            addView(label("Arquivos grandes", 18f, textColor, true))
            addView(
                label("Fotos, vídeos e áudios com mais de 50 MB. Você escolhe o que apagar.", 13f, muted)
                    .apply { setPadding(0, dp(6), 0, 0) }
            )
            addView(button("Procurar arquivos grandes", accent) { startScan() })
        })

        deleteBtn = button("", accent2) { deleteSelected() }.apply {
            setTextColor(Color.WHITE)
            visibility = View.GONE
        }
        col.addView(deleteBtn)

        cleanList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        col.addView(cleanList)

        renderBigFiles()
        return scroll
    }

    private fun openSystemCleaner() {
        val options = listOf(
            Intent(StorageManager.ACTION_MANAGE_STORAGE),
            Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
        )
        for (i in options) {
            try {
                startActivity(i)
                return
            } catch (e: Exception) {
                // tenta a próxima opção
            }
        }
        toast("Seu celular não tem a tela de limpeza. Abra Configurações > Armazenamento.")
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
        if (requestCode == reqMedia) {
            if (grantResults.none { it == PackageManager.PERMISSION_GRANTED }) {
                toast("Sem permissão para ver seus arquivos, não dá pra procurar.")
                askedMedia = false
                return
            }
            scan()
        }
    }

    private fun scan() {
        cleanList.removeAllViews()
        cleanList.addView(label("Procurando…", 14f, muted))
        deleteBtn.visibility = View.GONE

        Thread {
            val found = mutableListOf<BigFile>()
            val collections = listOf(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            )
            val projection = arrayOf(
                BaseColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.RELATIVE_PATH
            )
            for (base in collections) {
                try {
                    contentResolver.query(
                        base, projection,
                        "${MediaStore.MediaColumns.SIZE} > ?", arrayOf(bigFileBytes.toString()),
                        "${MediaStore.MediaColumns.SIZE} DESC"
                    )?.use { c ->
                        val iId = c.getColumnIndexOrThrow(BaseColumns._ID)
                        val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                        val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                        val iPath = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
                        while (c.moveToNext()) {
                            found.add(
                                BigFile(
                                    ContentUris.withAppendedId(base, c.getLong(iId)),
                                    c.getString(iName) ?: "sem nome",
                                    c.getLong(iSize),
                                    c.getString(iPath) ?: ""
                                )
                            )
                        }
                    }
                } catch (e: Exception) {
                    // sem permissão para esse tipo de arquivo: segue para o próximo
                }
            }
            found.sortByDescending { it.size }
            runOnUiThread {
                bigFiles.clear()
                bigFiles.addAll(found.take(200))
                selected.clear()
                scanned = true
                if (currentTab == 2) renderBigFiles()
            }
        }.start()
    }

    private fun renderBigFiles() {
        cleanList.removeAllViews()
        if (!scanned) return
        if (bigFiles.isEmpty()) {
            cleanList.addView(label("Nenhum arquivo acima de 50 MB encontrado. 👍", 14f, okColor))
            updateDeleteBtn()
            return
        }
        cleanList.addView(
            label("${bigFiles.size} arquivos  •  ${fmt(bigFiles.sumOf { it.size })} no total", 13f, muted)
                .apply { setPadding(dp(4), 0, 0, dp(8)) }
        )
        for (f in bigFiles) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(cardColor, 14)
                setPadding(dp(6), dp(8), dp(14), dp(8))
                layoutParams = LinearLayout.LayoutParams(match, wrap).apply { bottomMargin = dp(8) }
            }
            val cb = CheckBox(this).apply {
                isChecked = f.uri in selected
                buttonTintList = ColorStateList.valueOf(accent)
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selected.add(f.uri) else selected.remove(f.uri)
                    updateDeleteBtn()
                }
            }
            row.addView(cb)
            val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            info.addView(label(f.name, 15f, textColor, true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
            })
            info.addView(label("${fmt(f.size)}  •  ${f.folder}", 12f, muted).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            row.addView(info, LinearLayout.LayoutParams(0, wrap, 1f))
            row.setOnClickListener { cb.toggle() }
            cleanList.addView(row)
        }
        updateDeleteBtn()
    }

    private fun updateDeleteBtn() {
        val total = bigFiles.filter { it.uri in selected }.sumOf { it.size }
        deleteBtn.visibility = if (selected.isEmpty()) View.GONE else View.VISIBLE
        deleteBtn.text = "🗑 Apagar ${selected.size} selecionado(s)  •  ${fmt(total)}"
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
            val freed = bigFiles.filter { it.uri in selected }.sumOf { it.size }
            bigFiles.removeAll { it.uri in selected }
            selected.clear()
            toast("Pronto! ${fmt(freed)} liberados.")
            if (currentTab == 2) renderBigFiles()
        }
    }

    // =====================================================================
    // Helpers de interface
    // =====================================================================

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun fmt(bytes: Long): String = Formatter.formatShortFileSize(this, bytes)

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun label(s: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = s
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    private fun rounded(color: Int, radius: Int = 18): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(cardColor)
        setPadding(dp(16), dp(14), dp(16), dp(16))
        layoutParams = LinearLayout.LayoutParams(match, wrap).apply { bottomMargin = dp(12) }
    }

    private fun button(s: String, color: Int, onClick: () -> Unit): TextView = TextView(this).apply {
        text = s
        textSize = 16f
        setTextColor(Color.BLACK)
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        background = rounded(color, 14)
        setPadding(dp(12), dp(14), dp(12), dp(14))
        layoutParams = LinearLayout.LayoutParams(match, wrap).apply { topMargin = dp(12) }
        setOnClickListener { onClick() }
    }

    private fun bar(): ProgressBar =
        ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(accent)
            progressBackgroundTintList = ColorStateList.valueOf(trackColor)
            layoutParams = LinearLayout.LayoutParams(match, dp(10)).apply { topMargin = dp(10) }
        }

    private fun page(): Pair<ScrollView, LinearLayout> {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(6), dp(16), dp(24))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(col)
        }
        return scroll to col
    }
}
