package com.alequinff.gameturbo

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.BaseColumns
import android.provider.MediaStore
import android.util.Size
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.max

/** Um arquivo de mídia encontrado nas buscas. */
data class MediaFile(
    val uri: Uri,
    val name: String,
    val size: Long,
    val folder: String,
    val date: Long,
    val group: Int = -1,
    val original: Boolean = false,
    val note: String = ""
)

/** Buscas e operações em fotos, vídeos e áudios. Usada pelo app e pelas tarefas em segundo plano. */
class Media(private val c: Context) {

    private val contentResolver: ContentResolver get() = c.contentResolver

    companion object {
        /** Coluna com a pasta do arquivo: RELATIVE_PATH no Android 10+, caminho completo antes. */
        @Suppress("DEPRECATION")
        fun pathColumn(): String =
            if (Build.VERSION.SDK_INT >= 29) MediaStore.MediaColumns.RELATIVE_PATH else MediaStore.MediaColumns.DATA
    }

    /** No Android 9 o valor é o caminho completo: mostra só a pasta, como nas versões novas. */
    private fun folderOf(v: String): String {
        if (Build.VERSION.SDK_INT >= 29) return v
        val root = android.os.Environment.getExternalStorageDirectory().absolutePath
        return v.removePrefix(root).trimStart('/').substringBeforeLast('/', "") + "/"
    }

    /** Miniatura de uma foto ou vídeo, em qualquer versão do Android. */
    fun thumbnail(uri: Uri, size: Int): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= 29) {
            contentResolver.loadThumbnail(uri, Size(size, size), null)
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0) {
                null
            } else {
                var sample = 1
                while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= size) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            }
        }
    } catch (e: Throwable) {
        null
    }

    fun queryMedia(collections: List<Uri>, selection: String, args: Array<String>): List<MediaFile> {
        val out = mutableListOf<MediaFile>()
        val projection = arrayOf(
            BaseColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            pathColumn(),
            MediaStore.MediaColumns.DATE_ADDED
        )
        for (base in collections) {
            try {
                contentResolver.query(base, projection, selection, args, null)?.use { c ->
                    val iId = c.getColumnIndexOrThrow(BaseColumns._ID)
                    val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    val iPath = c.getColumnIndexOrThrow(pathColumn())
                    val iDate = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                    while (c.moveToNext()) {
                        out.add(
                            MediaFile(
                                ContentUris.withAppendedId(base, c.getLong(iId)),
                                c.getString(iName) ?: "sem nome",
                                c.getLong(iSize),
                                folderOf(c.getString(iPath) ?: ""),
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

    fun findDuplicates(all: List<MediaFile>): List<MediaFile> {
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
    fun quickHash(uri: Uri, size: Long): String? = try {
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

    private val exifTags = listOf(
        ExifInterface.TAG_ORIENTATION, ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF, ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP
    )

    /** Recomprime uma foto JPEG. Retorna quantos bytes economizou (0 se não valeu a pena). */
    fun compressPhoto(uri: Uri, oldSize: Long, maxDim: Int, quality: Int): Long {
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

    class PhotoStats(val hash: Long, val lum: Double, val sharp: Double)

    private fun lumOf(c: Int): Double =
        0.299 * ((c shr 16) and 0xff) + 0.587 * ((c shr 8) and 0xff) + 0.114 * (c and 0xff)

    /** Brilho, nitidez e impressão visual (dHash) a partir da miniatura. */
    fun photoStats(uri: Uri): PhotoStats? = try {
        val thumb = thumbnail(uri, 256) ?: throw IllegalStateException("sem miniatura")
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

    fun recentPhotos(): List<MediaFile> =
        queryMedia(
            listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI),
            "${MediaStore.MediaColumns.SIZE} > ?",
            arrayOf("0")
        ).filterNot { it.folder.contains("Screenshot", ignoreCase = true) }
            .sortedByDescending { it.date }
            .take(1500)

    /** Fotos tiradas em sequência e quase iguais. A mais nítida de cada série fica marcada como a melhor. */
    fun findSimilar(progress: (Int, Int) -> Unit = { _, _ -> }, cancelled: () -> Boolean = { false }): List<MediaFile> {
        val photos = recentPhotos().sortedBy { it.date }
        val stats = photos.mapIndexed { i, p ->
            if (cancelled()) {
                null
            } else {
                if (i % 10 == 0) progress(i, photos.size)
                photoStats(p.uri)
            }
        }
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
    fun findBad(progress: (Int, Int) -> Unit = { _, _ -> }, cancelled: () -> Boolean = { false }): List<MediaFile> {
        val out = mutableListOf<MediaFile>()
        val all = recentPhotos()
        for ((i, f) in all.withIndex()) {
            if (cancelled()) break
            if (i % 10 == 0) progress(i, all.size)
            val s = photoStats(f.uri) ?: continue
            when {
                s.lum < 22.0 -> out.add(f.copy(note = "Muito escura"))
                s.sharp < 25.0 && s.lum > 35.0 -> out.add(f.copy(note = "Desfocada"))
            }
        }
        return out.sortedByDescending { it.size }
    }
}
