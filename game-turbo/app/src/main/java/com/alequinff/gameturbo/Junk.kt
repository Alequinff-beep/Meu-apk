package com.alequinff.gameturbo

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStats
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.Settings
import android.os.Process
import android.os.storage.StorageManager
import java.io.File

/** Uma categoria de lixo encontrada na análise. */
class JunkCategory(
    val id: String,
    val title: String,
    val desc: String,
    /** Marcada por padrão na análise manual. */
    val safe: Boolean,
    /** Pode ser apagada pela limpeza automática sem perguntar. */
    val autoSafe: Boolean
) {
    val files = mutableListOf<File>()
    val dirs = mutableListOf<File>()
    var bytes = 0L

    val count: Int get() = files.size + dirs.size

    fun addFile(f: File) {
        files.add(f)
        bytes += f.length()
    }
}

data class AppCache(val pkg: String, val label: String, val cache: Long)

data class StorageMap(val total: Long, val free: Long, val parts: List<Pair<String, Long>>)

data class ForgottenApp(val pkg: String, val label: String, val lastUsed: Long, val size: Long)

data class AppRow(
    val pkg: String,
    val label: String,
    val size: Long,
    val cache: Long,
    val lastUsed: Long,
    val screenTime: Long,
    val data: Long,
    val installed: Long
)

object Junk {

    private val protectedTop = setOf(
        "android", "dcim", "download", "downloads", "pictures", "music", "movies", "documents",
        "alarms", "notifications", "podcasts", "ringtones", "audiobooks", "recordings"
    )

    /** Pastas de mídia que nunca entram como "resto", mesmo se o app não for encontrado. */
    private val neverResidual = setOf("com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger")

    /** Android 11+: "Acesso a todos os arquivos". Android 9 e 10: permissão de gravar no armazenamento. */
    fun hasFilesAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else Environment.getExternalStorageDirectory().canWrite()

    fun hasUsageAccess(c: Context): Boolean {
        val ops = c.getSystemService(AppOpsManager::class.java)
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
        } else {
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
        }
        return if (mode == AppOpsManager.MODE_DEFAULT) {
            c.checkSelfPermission("android.permission.PACKAGE_USAGE_STATS") == PackageManager.PERMISSION_GRANTED
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    }

    // ------------------------------------------------------------------
    // Análise de arquivos
    // ------------------------------------------------------------------

    fun scan(c: Context, progress: (String) -> Unit = {}): List<JunkCategory> {
        val thumbs = JunkCategory("thumbs", "Miniaturas", "Prévias de fotos que o sistema recria sozinho", true, true)
        val temp = JunkCategory("temp", "Temporários e logs", "Arquivos .tmp e .log deixados pelos apps", true, true)
        val empty = JunkCategory("empty", "Pastas vazias", "Pastas sem nenhum arquivo dentro", true, true)
        val apks = JunkCategory("apks", "Instaladores já usados", "APKs de apps que já estão instalados", true, false)
        val residual = JunkCategory("residual", "Restos de apps desinstalados", "Arquivos de apps que não estão mais no celular", true, false)
        val trash = JunkCategory("trash", "Lixeira", "Fotos e vídeos que você já mandou para a lixeira", false, false)
        val otherApks = JunkCategory("otherApks", "Outros instaladores", "APKs de apps que não estão instalados", false, false)
        val oldDl = JunkCategory("oldDl", "Downloads antigos", "Arquivos da pasta Download com mais de 90 dias", false, false)
        val result = listOf(thumbs, temp, empty, apks, residual, trash, otherApks, oldDl)
        if (!hasFilesAccess()) return result

        val root = Environment.getExternalStorageDirectory()
        val pm = c.packageManager

        // Restos de apps em Android/media (só se a lista de apps estiver visível)
        progress("Procurando restos de apps")
        @Suppress("DEPRECATION")
        val visibleApps = try {
            pm.getInstalledApplications(0).size
        } catch (e: Exception) {
            0
        }
        if (visibleApps >= 30) {
            File(root, "Android/media").listFiles()?.forEach { d ->
                if (d.isDirectory && d.name.contains('.') && d.name !in neverResidual && !isInstalled(pm, d.name)) {
                    collectTree(d, residual)
                }
            }
        }

        val androidDir = File(root, "Android").absolutePath
        val downloadDir = File(root, Environment.DIRECTORY_DOWNLOADS).absolutePath
        val oldLimit = System.currentTimeMillis() - 90L * 24 * 3600 * 1000
        val allDirs = ArrayList<File>()
        val stack = ArrayDeque<Pair<File, Boolean>>()
        stack.addLast(root to false)
        var seen = 0

        progress("Analisando arquivos")
        while (stack.isNotEmpty() && seen < 300_000) {
            val (dir, inThumbs) = stack.removeLast()
            val children = dir.listFiles() ?: continue
            for (f in children) {
                seen++
                if (f.isDirectory) {
                    if (f.absolutePath == androidDir) continue
                    allDirs.add(f)
                    stack.addLast(f to (inThumbs || f.name.equals(".thumbnails", ignoreCase = true)))
                } else {
                    val name = f.name.lowercase()
                    val ext = name.substringAfterLast('.', "")
                    when {
                        inThumbs -> thumbs.addFile(f)
                        name.startsWith(".trashed-") -> trash.addFile(f)
                        ext == "tmp" || ext == "temp" || ext == "log" -> temp.addFile(f)
                        ext == "apk" -> if (apkInstalled(pm, f)) apks.addFile(f) else otherApks.addFile(f)
                        f.absolutePath.startsWith(downloadDir) && f.lastModified() in 1L until oldLimit -> oldDl.addFile(f)
                    }
                }
            }
        }

        // Pastas vazias (das mais fundas para as de cima)
        progress("Procurando pastas vazias")
        val emptySet = HashSet<String>()
        allDirs.sortByDescending { it.absolutePath.length }
        for (d in allDirs) {
            val kids = d.listFiles() ?: continue
            if (kids.all { it.isDirectory && it.absolutePath in emptySet }) {
                emptySet.add(d.absolutePath)
                val isTop = d.parentFile?.absolutePath == root.absolutePath
                if (!(isTop && d.name.lowercase() in protectedTop)) empty.dirs.add(d)
            }
        }
        return result
    }

    private fun collectTree(dir: File, cat: JunkCategory) {
        val stack = ArrayDeque<File>()
        stack.addLast(dir)
        cat.dirs.add(dir)
        while (stack.isNotEmpty()) {
            val d = stack.removeLast()
            d.listFiles()?.forEach { f ->
                if (f.isDirectory) {
                    cat.dirs.add(f)
                    stack.addLast(f)
                } else {
                    cat.addFile(f)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun isInstalled(pm: PackageManager, pkg: String): Boolean = try {
        pm.getPackageInfo(pkg, 0)
        true
    } catch (e: Exception) {
        false
    }

    @Suppress("DEPRECATION")
    private fun apkInstalled(pm: PackageManager, f: File): Boolean = try {
        val archive = pm.getPackageArchiveInfo(f.absolutePath, 0)
        if (archive == null) {
            false
        } else {
            val installed = pm.getPackageInfo(archive.packageName, 0)
            archive.longVersionCode <= installed.longVersionCode
        }
    } catch (e: Exception) {
        false
    }

    // ------------------------------------------------------------------
    // Limpeza
    // ------------------------------------------------------------------

    fun clean(c: Context, cats: List<JunkCategory>): Long {
        var freed = 0L
        val removed = ArrayList<String>()
        for (cat in cats) {
            for (f in cat.files) {
                val len = f.length()
                if (f.delete()) {
                    freed += len
                    if (removed.size < 1000) removed.add(f.absolutePath)
                }
            }
            for (d in cat.dirs.sortedByDescending { it.absolutePath.length }) d.delete()
        }
        if (removed.isNotEmpty()) {
            try {
                MediaScannerConnection.scanFile(c, removed.toTypedArray(), null, null)
            } catch (e: Exception) {
                // a galeria se atualiza sozinha depois
            }
        }
        return freed
    }

    fun cleanOwnCache(c: Context): Long {
        var freed = 0L
        listOfNotNull(c.cacheDir, c.externalCacheDir).forEach { dir ->
            dir.listFiles()?.forEach { f ->
                val size = sizeOf(f)
                if (f.deleteRecursively()) freed += size
            }
        }
        return freed
    }

    private fun sizeOf(f: File): Long =
        if (f.isDirectory) f.listFiles()?.sumOf { sizeOf(it) } ?: 0L else f.length()

    // ------------------------------------------------------------------
    // Cache e uso dos apps
    // ------------------------------------------------------------------

    @Suppress("DEPRECATION")
    fun appCaches(c: Context): List<AppCache> {
        if (!hasUsageAccess(c)) return emptyList()
        val ssm = c.getSystemService(StorageStatsManager::class.java)
        val pm = c.packageManager
        val user = Process.myUserHandle()
        val ignore = GameMode.prefs(c).getStringSet("cacheIgnore", emptySet()) ?: emptySet()
        return pm.getInstalledApplications(0)
            .filter { it.packageName != c.packageName && it.enabled && it.packageName !in ignore }
            .mapNotNull { ai ->
                try {
                    val st = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, ai.packageName, user)
                    if (st.cacheBytes >= 1024L * 1024L) AppCache(ai.packageName, ai.loadLabel(pm).toString(), st.cacheBytes)
                    else null
                } catch (e: Exception) {
                    null
                }
            }
            .sortedByDescending { it.cache }
    }

    /** Apps do usuário (com ícone na tela inicial), os usados recentemente primeiro. */
    @Suppress("DEPRECATION")
    fun userApps(c: Context): List<Pair<String, String>> {
        val pm = c.packageManager
        val recent = HashMap<String, Long>()
        if (hasUsageAccess(c)) {
            try {
                val usm = c.getSystemService(UsageStatsManager::class.java)
                val now = System.currentTimeMillis()
                usm.queryUsageStats(UsageStatsManager.INTERVAL_WEEKLY, now - 7L * 24 * 3600 * 1000, now)
                    ?.forEach { s -> recent[s.packageName] = maxOf(recent[s.packageName] ?: 0L, s.lastTimeUsed) }
            } catch (e: Exception) {
                // sem estatísticas
            }
        }
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { ai ->
                val system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val updated = (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                ai.packageName != c.packageName && (!system || updated)
            }
            .map { Triple(it.packageName, it.loadLabel(pm).toString(), recent[it.packageName] ?: 0L) }
            .sortedWith(compareByDescending<Triple<String, String, Long>> { it.third }.thenBy { it.second.lowercase() })
            .map { it.first to it.second }
    }

    // ------------------------------------------------------------------
    // Mapa do armazenamento
    // ------------------------------------------------------------------

    fun storageMap(c: Context): StorageMap {
        val st = StatFs(Environment.getDataDirectory().path)
        val total = st.totalBytes
        val free = st.availableBytes
        val used = total - free
        var images = 0L
        var videos = 0L
        var audio = 0L
        var apps = 0L
        var known = false
        if (hasUsageAccess(c)) {
            try {
                val ssm = c.getSystemService(StorageStatsManager::class.java)
                val user = Process.myUserHandle()
                val ext = ssm.queryExternalStatsForUser(StorageManager.UUID_DEFAULT, user)
                images = ext.imageBytes
                videos = ext.videoBytes
                audio = ext.audioBytes
                val us = ssm.queryStatsForUser(StorageManager.UUID_DEFAULT, user)
                apps = us.appBytes + us.dataBytes
                known = true
            } catch (e: Exception) {
                // cai para a contagem pela galeria
            }
        }
        if (!known) {
            images = mediaSum(c, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
            videos = mediaSum(c, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            audio = mediaSum(c, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
        }
        val other = maxOf(0L, used - images - videos - audio - apps)
        val parts = listOf(
            "Apps" to apps,
            "Fotos" to images,
            "Vídeos" to videos,
            "Áudio" to audio,
            "Sistema e outros" to other
        ).filter { it.second > 0 }
        return StorageMap(total, free, parts)
    }

    private fun mediaSum(c: Context, uri: Uri): Long {
        var sum = 0L
        try {
            c.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)?.use { cur ->
                val i = cur.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                while (cur.moveToNext()) sum += cur.getLong(i)
            }
        } catch (e: Exception) {
            // sem permissão
        }
        return sum
    }

    // ------------------------------------------------------------------
    // Apps esquecidos
    // ------------------------------------------------------------------

    @Suppress("DEPRECATION")
    fun forgottenApps(c: Context, days: Int = 30): List<ForgottenApp> {
        if (!hasUsageAccess(c)) return emptyList()
        val pm = c.packageManager
        val day = 24L * 3600 * 1000
        val now = System.currentTimeMillis()
        val limit = now - days * day
        val usage = try {
            c.getSystemService(UsageStatsManager::class.java).queryAndAggregateUsageStats(now - 365L * day, now)
        } catch (e: Exception) {
            emptyMap()
        }
        val ssm = c.getSystemService(StorageStatsManager::class.java)
        val user = Process.myUserHandle()
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { ai ->
                val system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val updated = (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                ai.packageName != c.packageName && (!system || updated)
            }
            .mapNotNull { ai ->
                val installed = try {
                    pm.getPackageInfo(ai.packageName, 0).firstInstallTime
                } catch (e: Exception) {
                    return@mapNotNull null
                }
                if (installed > limit) return@mapNotNull null
                val last = usage[ai.packageName]?.lastTimeUsed ?: 0L
                if (last > limit) return@mapNotNull null
                val size = try {
                    val s = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, ai.packageName, user)
                    s.appBytes + s.dataBytes
                } catch (e: Exception) {
                    0L
                }
                ForgottenApp(ai.packageName, ai.loadLabel(pm).toString(), last, size)
            }
            .sortedByDescending { it.size }
    }

    // ------------------------------------------------------------------
    // Gerenciador de apps
    // ------------------------------------------------------------------

    @Suppress("DEPRECATION")
    fun appRows(c: Context): List<AppRow> {
        val pm = c.packageManager
        val day = 24L * 3600 * 1000
        val now = System.currentTimeMillis()
        val usageOk = hasUsageAccess(c)
        val usm = c.getSystemService(UsageStatsManager::class.java)
        val year = if (usageOk) usageMap(usm, now - 365L * day, now) else emptyMap()
        val week = if (usageOk) usageMap(usm, now - 7L * day, now) else emptyMap()
        val data = if (usageOk) networkByUid(c, now - 30L * day, now) else emptyMap()
        val ssm = c.getSystemService(StorageStatsManager::class.java)
        val user = Process.myUserHandle()
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { ai ->
                val system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val updated = (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                ai.packageName != c.packageName && (!system || updated)
            }
            .map { ai ->
                var size = 0L
                var cache = 0L
                if (usageOk) {
                    try {
                        val s = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, ai.packageName, user)
                        size = s.appBytes + s.dataBytes
                        cache = s.cacheBytes
                    } catch (e: Exception) {
                        // sem estatística
                    }
                }
                if (size == 0L) size = try {
                    File(ai.sourceDir).length()
                } catch (e: Exception) {
                    0L
                }
                val installed = try {
                    pm.getPackageInfo(ai.packageName, 0).firstInstallTime
                } catch (e: Exception) {
                    0L
                }
                AppRow(
                    ai.packageName,
                    ai.loadLabel(pm).toString(),
                    size,
                    cache,
                    year[ai.packageName]?.lastTimeUsed ?: 0L,
                    week[ai.packageName]?.totalTimeInForeground ?: 0L,
                    data[ai.uid] ?: 0L,
                    installed
                )
            }
    }

    private fun usageMap(usm: UsageStatsManager, start: Long, end: Long): Map<String, UsageStats> = try {
        usm.queryAndAggregateUsageStats(start, end)
    } catch (e: Exception) {
        emptyMap()
    }

    @Suppress("DEPRECATION")
    private fun networkByUid(c: Context, start: Long, end: Long): Map<Int, Long> {
        val out = HashMap<Int, Long>()
        val nsm = c.getSystemService(NetworkStatsManager::class.java) ?: return out
        for (type in intArrayOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE)) {
            try {
                val stats = nsm.querySummary(type, null, start, end)
                val b = NetworkStats.Bucket()
                while (stats.hasNextBucket()) {
                    stats.getNextBucket(b)
                    out[b.uid] = (out[b.uid] ?: 0L) + b.rxBytes + b.txBytes
                }
                stats.close()
            } catch (e: Exception) {
                // sem dados de rede
            }
        }
        return out
    }

    /** Apps que nunca são hibernados automaticamente (mensagens, voz e música). */
    private val keepAlive = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "com.discord",
        "com.spotify.music", "com.google.android.apps.youtube.music", "com.deezer.android.app",
        "com.amazon.mp3", "com.instagram.android.lite"
    )

    /** Apps (não jogos) usados nos últimos 3 dias que ainda podem estar rodando em segundo plano. */
    @Suppress("DEPRECATION")
    fun recentBackgroundApps(c: Context, max: Int = 15): List<Pair<String, String>> {
        if (!hasUsageAccess(c)) return emptyList()
        val pm = c.packageManager
        val day = 24L * 3600 * 1000
        val now = System.currentTimeMillis()
        val usage = usageMap(c.getSystemService(UsageStatsManager::class.java), now - 3L * day, now)
        val ime = (Settings.Secure.getString(c.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: "").substringBefore('/')
        val home = try {
            pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName ?: ""
        } catch (e: Exception) {
            ""
        }
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { ai ->
                val system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val updated = (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                val pkg = ai.packageName
                pkg != c.packageName && (!system || updated) && pkg !in keepAlive && pkg != ime && pkg != home &&
                    !GameMode.isGame(c, pkg)
            }
            .mapNotNull { ai ->
                val last = usage[ai.packageName]?.lastTimeUsed ?: 0L
                if (last <= 0L) null else Triple(ai.packageName, ai.loadLabel(pm).toString(), last)
            }
            .sortedByDescending { it.third }
            .take(max)
            .map { it.first to it.second }
    }
}
