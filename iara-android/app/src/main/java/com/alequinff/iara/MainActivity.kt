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
        private const val NOTIF_DONE = 7002
    }

    private lateinit var web: WebView
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var cameraUri: Uri? = null
    private var resumed = false
    private var pageReady = false
    private var pendingChat: String? = null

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
        pendingChat = intent?.getStringExtra("chat")

        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                loader.shouldInterceptRequest(request.url)

            override fun onPageFinished(view: WebView, url: String) {
                pageReady = true
                pendingChat?.let { openChat(it) }
                pendingChat = null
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
        val chat = intent.getStringExtra("chat") ?: return
        if (pageReady) openChat(chat) else pendingChat = chat
    }

    private fun openChat(chat: String) {
        val safe = chat.replace("\\", "").replace("'", "")
        web.evaluateJavascript("window.iaraOpenChat && window.iaraOpenChat('$safe')", null)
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
