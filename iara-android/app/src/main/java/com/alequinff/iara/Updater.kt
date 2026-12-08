package com.alequinff.iara

import android.content.Context
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/** Procura versões novas da Iara nas Releases do GitHub (tags iara-vX.Y.Z). */
object Updater {

    private const val API = "https://api.github.com/repos/Alequinff-beep/Meu-apk/releases?per_page=30"
    private val TAG = Regex("iara-v\\d+\\.\\d+\\.\\d+")
    private const val PREFS = "iara_updater"

    data class Release(val version: String, val apkUrl: String, val notes: String)

    /** Confere no máximo uma vez a cada 12 horas, fora da thread principal. */
    fun checkLater(activity: MainActivity) {
        val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("last", 0L) < 12 * 60 * 60 * 1000L) return
        prefs.edit().putLong("last", now).apply()
        Thread {
            val r = latest() ?: return@Thread
            if (compare(r.version, BuildConfig.VERSION_NAME) > 0) {
                activity.runOnUiThread { activity.showUpdate(r) }
            }
        }.start()
    }

    private fun latest(): Release? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(API).openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "Iara-Android")
            if (conn.responseCode != 200) return null
            val arr = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
            var best: Release? = null
            for (i in 0 until arr.length()) {
                val r = arr.getJSONObject(i)
                if (r.optBoolean("draft") || r.optBoolean("prerelease")) continue
                val tag = r.optString("tag_name")
                if (!TAG.matches(tag)) continue
                val assets = r.optJSONArray("assets") ?: continue
                var url: String? = null
                for (j in 0 until assets.length()) {
                    val a = assets.getJSONObject(j)
                    val n = a.optString("name")
                    if (n.startsWith("Iara") && n.endsWith(".apk")) url = a.optString("browser_download_url")
                }
                if (url == null) continue
                val v = tag.removePrefix("iara-v")
                val cur = best
                if (cur == null || compare(v, cur.version) > 0) {
                    best = Release(v, url, plain(r.optString("body")))
                }
            }
            best
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    fun compare(a: String, b: String): Int {
        val pa = a.split('.').map { it.toIntOrNull() ?: 0 }
        val pb = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until 3) {
            val d = pa.getOrElse(i) { 0 } - pb.getOrElse(i) { 0 }
            if (d != 0) return d
        }
        return 0
    }

    private fun plain(md: String): String =
        md.lines().joinToString("\n") {
            it.replace("**", "").replace(Regex("^#+\\s*"), "").replace(Regex("^- "), "• ")
        }.replace(Regex("\n{3,}"), "\n\n").trim()
}
