package com.alequinff.iara

import android.app.Activity
import android.Manifest
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.webkit.WebViewAssetLoader
import java.io.File
import java.util.Locale
import org.json.JSONObject

/**
 * A Iara inteira roda aqui dentro: o HTML vem embutido no APK (pasta assets),
 * servido num endereço https interno. Não depende de Netlify nem de site nenhum.
 */
class MainActivity : Activity() {

    companion object {
        private const val HOST = "appassets.androidplatform.net"
        private const val HOME = "https://$HOST/assets/index.html"
        private const val REQ_FILE = 10
        private const val REQ_CAMERA = 11
        private const val REQ_NOTIFY = 12
        private const val REQ_VOICE = 13
        private const val NOTIF_DONE = 7002
    }

    private lateinit var web: WebView
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var cameraUri: Uri? = null
    private var resumed = false
    private var pageReady = false
    private val pendingJs = mutableListOf<String>()
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var ttsQueue: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val loader = WebViewAssetLoader.Builder()
            .setDomain(HOST)
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        web = WebView(this)
        web.setBackgroundColor(Color.parseColor("#0A0710"))
        setContentView(web)

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = true
            mediaPlaybackRequiresUserGesture = false
            textZoom = 100
            userAgentString = "$userAgentString IaraAndroid/${BuildConfig.VERSION_NAME}"
        }
        web.addJavascriptInterface(Bridge(), "IaraAndroid")

        WorkService.channels(this)
        WorkService.onCancel = {
            runOnUiThread { web.evaluateJavascript("window.iaraStop && window.iaraStop()", null) }
        }
        handleIntent(intent)

        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                loader.shouldInterceptRequest(request.url)

            override fun onPageFinished(view: WebView, url: String) {
                pageReady = true
                pendingJs.forEach { web.evaluateJavascript(it, null) }
                pendingJs.clear()
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (url.host == HOST) return false
                openExternal(url)
                return true
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                return if (params.isCaptureEnabled) openCamera() else openPicker(params)
            }
        }

        if (savedInstanceState != null) web.restoreState(savedInstanceState) else web.loadUrl(HOME)

        Updater.checkLater(this)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        web.evaluateJavascript("(window.iaraBack && window.iaraBack()) ? 1 : 0") { handled ->
            if (handled != "1") {
                if (web.canGoBack()) web.goBack() else moveTaskToBack(true)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** Roda JS na página (espera ela carregar, se preciso). */
    private fun runJs(js: String) {
        runOnUiThread { if (pageReady) web.evaluateJavascript(js, null) else pendingJs.add(js) }
    }

    private fun q(s: String?): String = JSONObject.quote(s ?: "")

    /** Notificação tocada, atalho do ícone ou "Compartilhar → Iara". */
    private fun handleIntent(i: Intent?) {
        if (i == null) return
        i.getStringExtra("chat")?.let { runJs("window.iaraOpenChat && window.iaraOpenChat(${q(it)})") }
        when (i.action) {
            "com.alequinff.iara.NEW" -> runJs("window.iaraAction && window.iaraAction('new')")
            "com.alequinff.iara.TERM" -> runJs("window.iaraAction && window.iaraAction('term')")
            "com.alequinff.iara.VOICE" -> runJs("window.iaraAction && window.iaraAction('voice')")
            Intent.ACTION_SEND -> receiveShare(i)
        }
        // não repetir a mesma ação se a tela girar
        i.action = Intent.ACTION_MAIN
        i.removeExtra("chat")
    }

    private fun receiveShare(i: Intent) {
        val text = listOfNotNull(i.getStringExtra(Intent.EXTRA_SUBJECT), i.getStringExtra(Intent.EXTRA_TEXT))
            .filter { it.isNotBlank() }.distinct().joinToString("\n")
        @Suppress("DEPRECATION")
        val uri = i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        var dataUrl = ""
        var name = ""
        var extraText = ""
        if (uri != null) {
            try {
                val mime = contentResolver.getType(uri) ?: i.type ?: "application/octet-stream"
                name = uri.lastPathSegment?.substringAfterLast('/')?.take(60) ?: "compartilhado"
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                if (bytes != null && bytes.size <= 15_000_000) {
                    if (mime.startsWith("image/")) {
                        dataUrl = "data:$mime;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                        if (!name.contains('.')) name += ".jpg"
                    } else if (mime.startsWith("text/") || mime.contains("json") || mime.contains("xml") || mime.contains("javascript")) {
                        extraText = String(bytes, Charsets.UTF_8).take(200_000)
                    }
                } else if (bytes != null) toast("Arquivo grande demais (máx. 15 MB)")
            } catch (_: Exception) {
                toast("Não consegui abrir o que foi compartilhado")
            }
        }
        val all = listOf(text, extraText).filter { it.isNotBlank() }.joinToString("\n\n")
        if (all.isBlank() && dataUrl.isBlank()) return
        runJs("window.iaraShared && window.iaraShared(${q(all)}, ${q(dataUrl)}, ${q(name)})")
    }

    // ---------- Voz: ouvir (falar com a Iara) ----------
    private fun listen() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Fale com a Iara")
        }
        try {
            startActivityForResult(i, REQ_VOICE)
        } catch (e: ActivityNotFoundException) {
            toast("Este celular não tem reconhecimento de voz. Instale o app Google.")
            runJs("window.iaraVoice && window.iaraVoice('', true)")
        }
    }

    // ---------- Voz: falar (botão Ouvir) ----------
    private fun speak(text: String) {
        val t = tts
        if (t == null) {
            ttsQueue = text
            tts = TextToSpeech(applicationContext) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) {
                    tts?.language = Locale("pt", "BR")
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) {}
                        override fun onDone(id: String?) { if (id == "fim") runJs("window.iaraSpeakEnd && window.iaraSpeakEnd()") }
                        @Deprecated("Deprecated in Java")
                        override fun onError(id: String?) { runJs("window.iaraSpeakEnd && window.iaraSpeakEnd()") }
                    })
                    ttsQueue?.let { speakNow(it) }
                } else {
                    toast("Sem voz instalada no celular")
                    runJs("window.iaraSpeakEnd && window.iaraSpeakEnd()")
                }
                ttsQueue = null
            }
            return
        }
        if (ttsReady) speakNow(text) else ttsQueue = text
    }

    private fun speakNow(text: String) {
        val t = tts ?: return
        val max = (TextToSpeech.getMaxSpeechInputLength() - 100).coerceAtLeast(500)
        val parts = mutableListOf<String>()
        var rest = text.trim()
        while (rest.length > max) {
            var cut = rest.lastIndexOfAny(charArrayOf('.', '!', '?', '\n'), max)
            if (cut < max / 2) cut = rest.lastIndexOf(' ', max)
            if (cut <= 0) cut = max
            parts.add(rest.substring(0, cut + 1))
            rest = rest.substring(cut + 1).trim()
        }
        if (rest.isNotEmpty()) parts.add(rest)
        t.stop()
        parts.forEachIndexed { idx, p ->
            t.speak(p, if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, if (idx == parts.lastIndex) "fim" else "p$idx")
        }
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        // Se a Iara está trabalhando, não pausa: ela continua em segundo plano.
        if (!WorkService.running) web.onPause()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        web.onResume()
        getSystemService(NotificationManager::class.java).cancel(NOTIF_DONE)
    }

    override fun onDestroy() {
        WorkService.onCancel = null
        try { tts?.shutdown() } catch (_: Exception) { }
        super.onDestroy()
    }

    private fun canNotify(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    // ---------- Galeria / arquivos ----------
    private fun openPicker(params: WebChromeClient.FileChooserParams): Boolean {
        val types = params.acceptTypes.orEmpty()
            .flatMap { it.split(',') }
            .map { it.trim() }
            .filter { it.contains('/') }
            .distinct()
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = if (types.size == 1) types[0] else "*/*"
            if (types.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, types.toTypedArray())
            if (params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
        }
        return try {
            startActivityForResult(Intent.createChooser(intent, "Escolher arquivo"), REQ_FILE)
            true
        } catch (e: ActivityNotFoundException) {
            fileCallback?.onReceiveValue(null)
            fileCallback = null
            false
        }
    }

    // ---------- Câmera ----------
    private fun openCamera(): Boolean {
        return try {
            val dir = File(cacheDir, "camera").apply { mkdirs() }
            val photo = File(dir, "foto_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(this, "$packageName.files", photo)
            cameraUri = uri
            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivityForResult(intent, REQ_CAMERA)
            true
        } catch (e: Exception) {
            fileCallback?.onReceiveValue(null)
            fileCallback = null
            toast("Não consegui abrir a câmera")
            false
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val result: Array<Uri>? = when (requestCode) {
            REQ_FILE -> if (resultCode == RESULT_OK && data != null) {
                val clip = data.clipData
                when {
                    clip != null -> Array(clip.itemCount) { clip.getItemAt(it).uri }
                    data.data != null -> arrayOf(data.data!!)
                    else -> null
                }
            } else null
            REQ_CAMERA -> if (resultCode == RESULT_OK) cameraUri?.let { arrayOf(it) } else null
            REQ_VOICE -> {
                val txt = if (resultCode == RESULT_OK)
                    data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: "" else ""
                runJs("window.iaraVoice && window.iaraVoice(${q(txt)}, true)")
                return
            }
            else -> return
        }
        fileCallback?.onReceiveValue(result)
        fileCallback = null
    }

    // ---------- Utilidades ----------
    private fun openExternal(url: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, url))
        } catch (e: Exception) {
            toast("Não tenho como abrir esse link")
        }
    }

    private fun toast(msg: String) = runOnUiThread {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    /** Ponte JavaScript → Android (window.IaraAndroid no app). */
    inner class Bridge {

        @JavascriptInterface
        fun version(): String = BuildConfig.VERSION_NAME

        // ----- Voz -----
        @JavascriptInterface
        fun listen() { runOnUiThread { this@MainActivity.listen() } }

        @JavascriptInterface
        fun speak(text: String) { runOnUiThread { this@MainActivity.speak(text) } }

        @JavascriptInterface
        fun stopSpeak() { runOnUiThread { try { tts?.stop() } catch (_: Exception) { } } }

        // ----- Segundo plano + notificações -----
        @JavascriptInterface
        fun askNotify() {
            if (Build.VERSION.SDK_INT >= 33 && !canNotify()) {
                runOnUiThread { requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFY) }
            }
        }

        @JavascriptInterface
        fun workStart(title: String, text: String) {
            runOnUiThread {
                try {
                    val i = Intent(this@MainActivity, WorkService::class.java)
                        .setAction(WorkService.ACTION_START)
                        .putExtra("title", title)
                        .putExtra("text", text)
                    if (WorkService.running) startService(i) else startForegroundService(i)
                } catch (_: Exception) { }
            }
        }

        @JavascriptInterface
        fun workProgress(text: String) {
            if (!WorkService.running) return
            runOnUiThread {
                try {
                    startService(
                        Intent(this@MainActivity, WorkService::class.java)
                            .setAction(WorkService.ACTION_UPDATE)
                            .putExtra("text", text)
                    )
                } catch (_: Exception) { }
            }
        }

        @JavascriptInterface
        fun workEnd() {
            if (!WorkService.running) return
            runOnUiThread {
                try {
                    startService(Intent(this@MainActivity, WorkService::class.java).setAction(WorkService.ACTION_STOP_WORK))
                } catch (_: Exception) { }
            }
        }

        /** Aviso de "terminei" — só aparece se você não estiver olhando o app. */
        @JavascriptInterface
        fun notifyDone(title: String, body: String, chat: String) {
            if (resumed || !canNotify()) return
            runOnUiThread {
                val n = Notification.Builder(this@MainActivity, WorkService.CH_DONE)
                    .setSmallIcon(R.drawable.ic_stat_iara)
                    .setColor(0xFFA78BFA.toInt())
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(Notification.BigTextStyle().bigText(body))
                    .setAutoCancel(true)
                    .setCategory(Notification.CATEGORY_MESSAGE)
                    .setContentIntent(WorkService.openAppIntent(this@MainActivity, chat))
                    .build()
                getSystemService(NotificationManager::class.java).notify(NOTIF_DONE, n)
            }
        }

        @JavascriptInterface
        fun copy(text: String) {
            runOnUiThread {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Iara", text))
            }
        }

        @JavascriptInterface
        fun share(title: String, text: String) {
            runOnUiThread {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, title)
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                try {
                    startActivity(Intent.createChooser(send, "Compartilhar"))
                } catch (e: Exception) {
                    toast("Não deu pra compartilhar")
                }
            }
        }

        @JavascriptInterface
        fun openUrl(url: String) {
            runOnUiThread { openExternal(Uri.parse(url)) }
        }

        /** Salva um arquivo (zip, código, conversa) na pasta Downloads. */
        @JavascriptInterface
        fun saveFile(name: String, base64: String, mime: String): Boolean {
            return try {
                val bytes = Base64.decode(base64, Base64.DEFAULT)
                val safe = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "arquivo" }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, safe)
                        put(MediaStore.Downloads.MIME_TYPE, mime.ifBlank { "application/octet-stream" })
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Iara")
                    }
                    val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: return false
                    contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return false
                } else {
                    val dir = File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "Iara").apply { mkdirs() }
                    File(dir, safe).writeBytes(bytes)
                }
                true
            } catch (e: Exception) {
                false
            }
        }
    }

    /** Usado pelo Updater para mostrar o aviso de versão nova. */
    fun showUpdate(release: Updater.Release) {
        if (isFinishing) return
        AlertDialog.Builder(this)
            .setTitle("Iara ${release.version} disponível")
            .setMessage(release.notes.ifBlank { "Tem uma versão nova da Iara." })
            .setPositiveButton("Baixar") { _, _ -> openExternal(Uri.parse(release.apkUrl)) }
            .setNegativeButton("Depois", null)
            .show()
    }
}
