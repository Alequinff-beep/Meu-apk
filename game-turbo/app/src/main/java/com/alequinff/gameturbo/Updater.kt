package com.alequinff.gameturbo

import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/** Procura versões novas do Overdrive nas Releases do GitHub. */
object Updater {

    private const val API = "https://api.github.com/repos/Alequinff-beep/Meu-apk/releases?per_page=30"
    private val TAG = Regex("v\\d+\\.\\d+\\.\\d+")

    data class Release(val version: String, val apkUrl: String, val apkName: String, val notes: String)

    /** Rede: chame fora da thread principal. */
    fun latest(): Release? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(API).openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "GameTurbo-Android")
            if (conn.responseCode != 200) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONArray(body)
            var best: Release? = null
            for (i in 0 until arr.length()) {
                val r = arr.getJSONObject(i)
                if (r.optBoolean("draft") || r.optBoolean("prerelease")) continue
                val tag = r.optString("tag_name")
                if (!TAG.matches(tag)) continue
                val assets = r.optJSONArray("assets") ?: continue
                var url: String? = null
                var name = ""
                for (j in 0 until assets.length()) {
                    val a = assets.getJSONObject(j)
                    val n = a.optString("name")
                    if ((n.startsWith("GameTurbo") || n.startsWith("Overdrive")) && n.endsWith(".apk")) {
                        url = a.optString("browser_download_url")
                        name = n
                    }
                }
                if (url == null) continue
                val v = tag.removePrefix("v")
                val current = best
                if (current == null || compare(v, current.version) > 0) {
                    best = Release(v, url, name, r.optString("body"))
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

    /** Deixa as notas da release legíveis num diálogo simples. */
    fun plainNotes(md: String): String =
        md.lines()
            .filterNot { it.startsWith("Baixe o arquivo") }
            .joinToString("\n") { line ->
                line.replace("**", "")
                    .replace(Regex("^#+\\s*"), "")
                    .replace(Regex("^- "), "• ")
            }
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
}
