package com.alequinff.gameturbo

import android.os.Handler
import android.os.Looper

/** Estado compartilhado das tarefas em segundo plano (entradas, progresso e resultados). */
object Tasks {

    // Tarefa em andamento
    @Volatile var running: String? = null
    @Volatile var title = ""
    @Volatile var status = ""
    @Volatile var value = 0
    @Volatile var max = 0
    @Volatile var cancel = false
    @Volatile var appVisible = false

    // Entradas
    var cleanCats: List<JunkCategory> = emptyList()
    var cleanCacheApps: List<AppCache> = emptyList()
    var photoList: List<MediaFile> = emptyList()
    var photoMaxDim = 4000
    var photoQuality = 85
    var findMode = 0
    var findMinBytes = 0L

    // Resultados (o app consome e zera)
    @Volatile var analysis: Pair<List<JunkCategory>, List<AppCache>>? = null
    @Volatile var found: Pair<Int, List<MediaFile>>? = null
    @Volatile var summary: CleanerService.RunResult? = null

    private val main = Handler(Looper.getMainLooper())
    private val listeners = mutableListOf<() -> Unit>()

    fun addListener(l: () -> Unit) {
        listeners.add(l)
    }

    fun removeListener(l: () -> Unit) {
        listeners.remove(l)
    }

    /** Avisa a tela (na thread principal) que algo mudou. */
    fun changed() {
        main.post { listeners.toList().forEach { it() } }
    }
}
