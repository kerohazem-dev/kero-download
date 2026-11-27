package com.kerohazem.kerodownload

import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Base64
import android.webkit.CookieManager
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Turns raw sniffed media URLs into a clean option list. Every file is probed so we know if it has sound. */
object Cands {
    private class C(val url: String, val hasV: Boolean, val hasA: Boolean, val height: Int, val size: Long, val hls: Boolean)

    fun normalize(u: String): String {
        val uri = Uri.parse(u)
        if (uri.queryParameterNames.none { it == "bytestart" || it == "byteend" }) return u
        val b = uri.buildUpon().clearQuery()
        for (n in uri.queryParameterNames) if (n != "bytestart" && n != "byteend") for (v in uri.getQueryParameters(n)) b.appendQueryParameter(n, v)
        return b.build().toString()
    }

    private fun tag(u: String): String {
        val efg = Uri.parse(u).getQueryParameter("efg") ?: return ""
        return try {
            val raw = Base64.decode(efg, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
            JSONObject(String(raw)).optString("vencode_tag")
        } catch (_: Exception) { "" }
    }

    private fun size(u: String, referer: String): Long = try {
        val r = Request.Builder().url(u).head().header("User-Agent", App.UA).header("Referer", referer).build()
        App.client.newBuilder().callTimeout(5, TimeUnit.SECONDS).build().newCall(r).execute().use {
            if (it.isSuccessful) (it.header("Content-Length")?.toLongOrNull() ?: -1L) else -1L
        }
    } catch (_: Exception) { -1L }

    /** Returns (hasVideo, hasAudio, height) read from the file's own track list, or null if it can't be read. */
    private fun probe(u: String, referer: String): Triple<Boolean, Boolean, Int>? {
        val me = MediaExtractor()
        return try {
            val h = HashMap<String, String>()
            h["User-Agent"] = App.UA; h["Referer"] = referer
            try { CookieManager.getInstance().getCookie(u)?.let { h["Cookie"] = it } } catch (_: Exception) {}
            me.setDataSource(u, h)
            var v = false; var a = false; var ht = 0
            for (i in 0 until me.trackCount) {
                val f = me.getTrackFormat(i)
                val m = f.getString(MediaFormat.KEY_MIME).orEmpty()
                if (m.startsWith("video/")) { v = true; if (f.containsKey(MediaFormat.KEY_HEIGHT)) ht = maxOf(ht, f.getInteger(MediaFormat.KEY_HEIGHT)) }
                if (m.startsWith("audio/")) a = true
            }
            Triple(v, a, ht)
        } catch (_: Throwable) { null } finally { try { me.release() } catch (_: Throwable) {} }
    }

    private fun fmt(b: Long) = when {
        b <= 0 -> ""
        b >= 1L shl 20 -> String.format(" • %.1f MB", b / 1048576.0)
        else -> " • ${b / 1024} KB"
    }

    /** Blocking (network): call off the main thread. */
    fun build(raw: List<String>, referer: String): List<Chooser.Opt> {
        val urls = raw.map { normalize(it) }.distinct().filter { !it.contains(".ts?") && !it.endsWith(".ts") && !it.contains("/ads/") }.take(14)
        val pool = Executors.newFixedThreadPool(5)
        val cs = ArrayList<C>()
        try {
            val futures = urls.map { u ->
                u to pool.submit(Callable {
                    val path = Uri.parse(u).path.orEmpty().lowercase()
                    val hls = path.endsWith(".m3u8")
                    if (hls) return@Callable C(u, true, true, 0, -1L, true)
                    val pr = probe(u, referer)
                    val sz = size(u, referer)
                    if (pr != null) {
                        if (!pr.first && !pr.second) return@Callable null   // not media at all
                        C(u, pr.first, pr.second, pr.third, sz, false)
                    } else {
                        // could not read tracks: guess from the url
                        val t = tag(u).lowercase()
                        val ext = path.substringAfterLast('.', "")
                        val audio = t.contains("audio") || t.contains("heaac") || u.contains("mime_type=audio") || ext in setOf("mp3", "m4a", "aac", "ogg", "opus")
                        val h = Regex("(\\d{3,4})p").find(t)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                        C(u, !audio, audio || !t.contains("video"), h, sz, false)
                    }
                })
            }
            for ((_, f) in futures) try { f.get(12, TimeUnit.SECONDS)?.let { cs.add(it) } } catch (_: Exception) {}
        } finally { pool.shutdownNow() }

        val full = cs.filter { it.hasV && it.hasA }
        val vOnly = cs.filter { it.hasV && !it.hasA }
        val aOnly = cs.filter { !it.hasV && it.hasA }.sortedByDescending { it.size }
        val bestA = aOnly.firstOrNull()

        class Row(val h: Int, val pref: Int, val opt: Chooser.Opt)
        val rows = ArrayList<Row>()
        for (f in full) {
            val res = if (f.height > 0) "${f.height}p • " else ""
            rows.add(Row(f.height, 1, if (f.hls) Chooser.Opt("HLS • فيديو + صوت (.ts)", listOf(f.url), "ts", "video")
            else Chooser.Opt("MP4 • ${res}فيديو + صوت${fmt(f.size)}", listOf(f.url), "mp4", "video")))
        }
        for (v in vOnly) {
            val res = if (v.height > 0) "${v.height}p • " else ""
            if (bestA != null) rows.add(Row(v.height, 2, Chooser.Opt("MP4 • ${res}فيديو + صوت (دمج)${fmt(v.size + bestA.size.coerceAtLeast(0))}", listOf(v.url, bestA.url), "mp4", "video")))
            else rows.add(Row(v.height, 0, Chooser.Opt("MP4 • ${res}فيديو بدون صوت${fmt(v.size)}", listOf(v.url), "mp4", "video")))
        }
        val out = ArrayList<Chooser.Opt>()
        // sound first: with-sound options sorted by quality, silent ones last
        rows.filter { it.pref > 0 }.sortedWith(compareByDescending<Row> { it.h }.thenByDescending { it.pref }).forEach { out.add(it.opt) }
        rows.filter { it.pref == 0 }.sortedByDescending { it.h }.forEach { out.add(it.opt) }
        for (a in aOnly) out.add(Chooser.Opt("صوت فقط${fmt(a.size)}", listOf(a.url), "m4a", "audio"))
        return out
    }
}
