package com.alequinff.gameturbo

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import android.text.format.Formatter

/**
 * Roda análises, limpezas e otimizações em segundo plano, com o progresso na notificação,
 * e avisa quando termina, mesmo com o app fechado.
 */
class TaskService : Service() {

    companion object {
        const val ACTION_CANCEL = "com.alequinff.gameturbo.CANCEL"
        const val ANALYZE = "analyze"
        const val CLEAN = "clean"
        const val PHOTOS = "photos"
        const val FIND = "find"
        const val QUICK = "quick"
        const val MAX = "max"

        /** Começa uma tarefa. Retorna false se já houver outra rodando. */
        fun start(c: Context, task: String): Boolean {
            if (Tasks.running != null) return false
            return try {
                c.startForegroundService(Intent(c, TaskService::class.java).setAction(task))
                true
            } catch (e: Exception) {
                false
            }
        }

        fun titleOf(task: String): String = when (task) {
            ANALYZE -> "Analisando o celular"
            CLEAN -> "Limpando"
            PHOTOS -> "Otimizando fotos"
            FIND -> "Procurando arquivos"
            MAX -> "Preparando o Modo Jogo"
            else -> "Otimizando"
        }

        fun tabOf(task: String): Int = if (task == QUICK || task == MAX) 0 else 2
    }

    private val main = Handler(Looper.getMainLooper())
    private var lastPost = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_CANCEL) {
            if (Tasks.running != null) {
                Tasks.cancel = true
                Tasks.status = "Parando…"
                Tasks.changed()
            }
            return START_NOT_STICKY
        }
        val busy = Tasks.running
        val shown = busy ?: action ?: ""
        try {
            val n = Notifs.progress(this, titleOf(shown), if (busy != null) Tasks.status else "Preparando…", 0, 0, tabOf(shown))
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(Notifs.ID_PROGRESS, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(Notifs.ID_PROGRESS, n)
            }
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (busy != null) return START_NOT_STICKY
        if (action == null) {
            finish()
            return START_NOT_STICKY
        }

        Tasks.running = action
        Tasks.title = titleOf(action)
        Tasks.status = "Preparando…"
        Tasks.value = 0
        Tasks.max = 0
        Tasks.cancel = false
        Tasks.changed()

        Thread {
            try {
                run(action)
            } catch (e: Throwable) {
                Notifs.done(this, "Não foi possível concluir", e.message ?: "Erro inesperado", tabOf(action))
            } finally {
                Tasks.running = null
                Tasks.cancel = false
                Tasks.changed()
                main.post { finish() }
            }
        }.start()
        return START_NOT_STICKY
    }

    private fun finish() {
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (e: Exception) {
            // já removida
        }
        stopSelf()
    }

    private fun fmt(bytes: Long): String = Formatter.formatShortFileSize(this, bytes)

    private fun update(status: String, value: Int = 0, max: Int = 0, force: Boolean = false) {
        Tasks.status = status
        Tasks.value = value
        Tasks.max = max
        val now = System.currentTimeMillis()
        if (force || now - lastPost > 700) {
            lastPost = now
            val task = Tasks.running ?: return
            Notifs.updateProgress(this, Tasks.title, status, value, max, tabOf(task))
            Tasks.changed()
        }
    }

    private fun run(task: String) {
        val media = Media(this)
        when (task) {
            ANALYZE -> {
                update("Medindo o cache dos apps", force = true)
                val caches = Junk.appCaches(this)
                if (Tasks.cancel) return
                val cats = Junk.scan(this) { s -> update(s, force = true) }
                if (Tasks.cancel) return
                Tasks.analysis = cats to caches
                val total = cats.sumOf { it.bytes } + caches.sumOf { it.cache }
                Notifs.done(
                    this, "Análise concluída",
                    "${fmt(total)} podem ser liberados. Toque para escolher o que limpar.", 2
                )
            }

            CLEAN -> {
                val cats = Tasks.cleanCats
                val apps = Tasks.cleanCacheApps
                var freed = 0L
                for ((i, cat) in cats.withIndex()) {
                    if (Tasks.cancel) break
                    update("Apagando: ${cat.title}", i, cats.size, force = true)
                    freed += Junk.clean(this, listOf(cat))
                }
                freed += Junk.cleanOwnCache(this)
                AutoClean.addFreed(this, freed, "Limpeza completa")
                // O Assistente abre telas do sistema: só roda se você estiver no app
                val started = apps.isNotEmpty() && !Tasks.cancel && Tasks.appVisible && CleanerService.start(
                    apps.map { CleanerService.Step(CleanerService.MODE_CACHE, it.pkg, it.label) },
                    apps.associate { it.pkg to it.cache },
                    freed,
                    null
                )
                if (!started) {
                    Tasks.summary = CleanerService.RunResult(0, 0, freed, Tasks.cancel)
                    val extra = if (apps.isNotEmpty() && !Tasks.appVisible) " Abra o app para limpar também o cache dos apps." else ""
                    Notifs.done(this, "Limpeza concluída", "${fmt(freed)} liberados.$extra", 2)
                }
            }

            PHOTOS -> {
                val list = Tasks.photoList
                var saved = 0L
                var done = 0
                for (f in list) {
                    if (Tasks.cancel) break
                    update("Foto ${done + 1} de ${list.size} · ${fmt(saved)} economizados", done, list.size)
                    saved += try {
                        media.compressPhoto(f.uri, f.size, Tasks.photoMaxDim, Tasks.photoQuality)
                    } catch (e: Throwable) {
                        0L
                    }
                    done++
                }
                AutoClean.addFreed(this, saved, "Fotos otimizadas")
                Tasks.summary = CleanerService.RunResult(0, 0, saved, Tasks.cancel)
                Notifs.done(
                    this,
                    if (Tasks.cancel) "Otimização de fotos interrompida" else "Fotos otimizadas",
                    "$done ${if (done == 1) "foto" else "fotos"} · ${fmt(saved)} economizados.", 2
                )
            }

            FIND -> {
                val mode = Tasks.findMode
                update("Procurando…", force = true)
                val img = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                val vid = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                val aud = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                val all = listOf(img, vid, aud)
                val size = MediaStore.MediaColumns.SIZE
                val path = Media.pathColumn()
                val photoProgress: (Int, Int) -> Unit = { i, n -> update("Analisando foto $i de $n", i, n) }
                val cancelled: () -> Boolean = { Tasks.cancel }
                val result: List<MediaFile> = when (mode) {
                    0 -> media.queryMedia(all, "$size > ?", arrayOf(Tasks.findMinBytes.toString()))
                        .sortedByDescending { it.size }
                    1 -> media.queryMedia(
                        listOf(img, vid),
                        "$path LIKE ? OR $path LIKE ? OR $path LIKE ?",
                        arrayOf("%Screenshot%", "%Screenrecord%", "%Screen record%")
                    ).sortedByDescending { it.size }
                    2 -> media.queryMedia(all, "$path LIKE ?", arrayOf("%WhatsApp%"))
                        .sortedByDescending { it.size }
                    3 -> {
                        update("Conferindo o conteúdo dos arquivos", force = true)
                        media.findDuplicates(media.queryMedia(all, "$size > ?", arrayOf((100 * 1024).toString())))
                    }
                    4 -> media.findSimilar(photoProgress, cancelled)
                    else -> media.findBad(photoProgress, cancelled)
                }
                if (Tasks.cancel) return
                val list = result.take(400)
                Tasks.found = mode to list
                val grouped = mode == 3 || mode == 4
                val extra = if (grouped) list.filter { !it.original } else list
                val what = when (mode) {
                    0 -> "arquivos grandes"
                    1 -> "prints e gravações"
                    2 -> "arquivos do WhatsApp"
                    3 -> "cópias"
                    4 -> "fotos parecidas"
                    else -> "fotos para revisar"
                }
                Notifs.done(
                    this, "Busca concluída",
                    if (extra.isEmpty()) "Nada encontrado em $what."
                    else "${extra.size} $what · ${fmt(extra.sumOf { it.size })}. Toque para revisar.",
                    2
                )
            }

            MAX -> {
                update("Apagando arquivos temporários", force = true)
                var freed = Junk.cleanOwnCache(this)
                if (Junk.hasFilesAccess() && !Tasks.cancel) {
                    val includeApks = GameMode.prefs(this).getBoolean("autoApks", true)
                    val cats = Junk.scan(this) { s -> update(s, force = true) }
                        .filter { it.autoSafe || (includeApks && it.id == "apks") }
                    if (!Tasks.cancel) freed += Junk.clean(this, cats)
                }
                AutoClean.addFreed(this, freed, "Modo Jogo (otimização máxima)")
                var started = false
                if (!Tasks.cancel && Tasks.appVisible && CleanerService.isEnabled(this)) {
                    update("Medindo o cache dos apps", force = true)
                    val caches = Junk.appCaches(this).take(30)
                    update("Escolhendo apps para hibernar", force = true)
                    val hib = (CleanerService.hibernateSteps(this, null).map { it.pkg to it.label } +
                        Junk.recentBackgroundApps(this)).distinctBy { it.first }.take(20)
                    val steps = caches.map { CleanerService.Step(CleanerService.MODE_CACHE, it.pkg, it.label) } +
                        hib.map { CleanerService.Step(CleanerService.MODE_STOP, it.first, it.second) }
                    started = steps.isNotEmpty() &&
                        CleanerService.start(steps, caches.associate { it.pkg to it.cache }, freed, null)
                }
                if (!started) {
                    Tasks.summary = CleanerService.RunResult(0, 0, freed, Tasks.cancel)
                    Notifs.done(this, "Modo Jogo pronto", "${fmt(freed)} liberados. Bom jogo!", 0)
                }
            }

            QUICK -> {
                update("Apagando arquivos temporários", force = true)
                var freed = Junk.cleanOwnCache(this)
                if (Junk.hasFilesAccess() && !Tasks.cancel) {
                    val includeApks = GameMode.prefs(this).getBoolean("autoApks", true)
                    val cats = Junk.scan(this) { s -> update(s, force = true) }
                        .filter { it.autoSafe || (includeApks && it.id == "apks") }
                    if (!Tasks.cancel) freed += Junk.clean(this, cats)
                }
                AutoClean.addFreed(this, freed, "Otimização rápida")
                var started = false
                if (!Tasks.cancel && Tasks.appVisible && CleanerService.isEnabled(this)) {
                    update("Medindo o cache dos apps", force = true)
                    val caches = Junk.appCaches(this).take(30)
                    val steps = caches.map { CleanerService.Step(CleanerService.MODE_CACHE, it.pkg, it.label) } +
                        CleanerService.hibernateSteps(this, null)
                    started = steps.isNotEmpty() &&
                        CleanerService.start(steps, caches.associate { it.pkg to it.cache }, freed, null)
                }
                if (!started) {
                    Tasks.summary = CleanerService.RunResult(0, 0, freed, Tasks.cancel)
                    Notifs.done(this, "Otimização concluída", "${fmt(freed)} liberados.", 0)
                }
            }
        }
    }
}
