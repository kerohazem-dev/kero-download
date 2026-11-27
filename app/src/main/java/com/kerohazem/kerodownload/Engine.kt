package com.kerohazem.kerodownload

import android.webkit.CookieManager
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.URI

class Cancelled : Exception()

object Engine {
    private const val CHUNK = 4L * 1024 * 1024

    private fun req(url: String, referer: String?, range: String?): Request {
        val b = Request.Builder().url(url).header("User-Agent", App.UA)
        if (!referer.isNullOrEmpty()) b.header("Referer", referer)
        try {
            val c = CookieManager.getInstance().getCookie(url)
            if (!c.isNullOrEmpty()) b.header("Cookie", c)
        } catch (_: Exception) {}
        if (range != null) b.header("Range", range)
        return b.build()
    }

    /** Downloads [url] into [file], resuming if the file already has bytes. Returns the final size. */
    fun download(job: Job, url: String, file: File, onBytes: (Long) -> Unit, onTotal: (Long) -> Unit): Long {
        if (url.contains(".m3u8")) return hls(job, url, file, onBytes, onTotal)
        file.parentFile?.mkdirs()
        var total = -1L
        val isYt = url.contains("googlevideo.com")
        while (true) {
            if (job.cancel) throw Cancelled()
            var pos = file.length()
            if (total in 0..pos) return pos
            val range = if (isYt || pos > 0) "bytes=$pos-${pos + CHUNK - 1}" else null
            App.client.newCall(req(url, job.referer, range)).execute().use { r ->
                when {
                    r.code == 416 -> { total = pos; return pos }
                    r.code == 206 -> {
                        val cr = r.header("Content-Range")
                        total = cr?.substringAfter('/')?.toLongOrNull() ?: -1L
                        if (total > 0) onTotal(total)
                        FileOutputStream(file, true).use { out -> copy(job, r.body!!.byteStream(), out, onBytes) }
                    }
                    r.code == 200 -> {
                        val len = r.body!!.contentLength()
                        if (len > 0) onTotal(len)
                        // server ignored range: restart from scratch, single pass
                        if (pos > 0) { onBytes(-pos); file.delete() }
                        FileOutputStream(file, false).use { out -> copy(job, r.body!!.byteStream(), out, onBytes) }
                        return file.length()
                    }
                    else -> throw RuntimeException("خطأ من السيرفر (${r.code})")
                }
            }
            if (total < 0) return file.length()
        }
    }

    private fun copy(job: Job, ins: java.io.InputStream, out: FileOutputStream, onBytes: (Long) -> Unit) {
        val buf = ByteArray(64 * 1024)
        while (true) {
            if (job.cancel) throw Cancelled()
            val n = ins.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            onBytes(n.toLong())
        }
    }

    private fun text(url: String, referer: String?): String =
        App.client.newCall(req(url, referer, null)).execute().use { r ->
            if (!r.isSuccessful) throw RuntimeException("تعذر قراءة قائمة التشغيل (${r.code})")
            r.body!!.string()
        }

    private fun resolve(base: String, ref: String): String = URI(base).resolve(ref).toString()

    private fun hls(job: Job, url: String, file: File, onBytes: (Long) -> Unit, onTotal: (Long) -> Unit): Long {
        var pl = text(url, job.referer)
        var base = url
        // master playlist: pick the highest bandwidth variant
        if (pl.contains("#EXT-X-STREAM-INF")) {
            var best = -1L; var bestUrl: String? = null
            val lines = pl.lines()
            for (i in lines.indices) {
                if (lines[i].startsWith("#EXT-X-STREAM-INF")) {
                    val bw = Regex("BANDWIDTH=(\\d+)").find(lines[i])?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                    val u = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }
                    if (u != null && bw > best) { best = bw; bestUrl = resolve(base, u.trim()) }
                }
            }
            if (bestUrl == null) throw RuntimeException("قائمة تشغيل غير مفهومة")
            base = bestUrl; pl = text(bestUrl, job.referer)
        }
        if (Regex("#EXT-X-KEY:METHOD=(?!NONE)").containsMatchIn(pl)) throw RuntimeException("الفيديو ده مشفّر ومش مدعوم")
        val segs = pl.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.map { resolve(base, it) }
        if (segs.isEmpty()) throw RuntimeException("مفيش مقاطع في الفيديو")
        file.delete(); file.parentFile?.mkdirs()
        onTotal(segs.size.toLong())
        FileOutputStream(file, false).use { out ->
            for (s in segs) {
                if (job.cancel) throw Cancelled()
                App.client.newCall(req(s, job.referer, null)).execute().use { r ->
                    if (!r.isSuccessful) throw RuntimeException("فشل مقطع (${r.code})")
                    val b = ByteArray(64 * 1024); val ins = r.body!!.byteStream()
                    while (true) { val n = ins.read(b); if (n < 0) break; out.write(b, 0, n) }
                }
                onBytes(1)
            }
        }
        return file.length()
    }
}
