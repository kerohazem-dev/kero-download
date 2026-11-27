package com.kerohazem.kerodownload

import android.net.Uri
import android.util.Base64
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/** Turns raw sniffed media URLs into a clean, de-duplicated option list with sizes. */
object Cands {
    private class C(val url: String, val audio: Boolean, val height: Int, val size: Long, val hls: Boolean)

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

    private fun size(u: String): Long = try {
        val r = Request.Builder().url(u).head().header("User-Agent", App.UA).build()
        App.client.newBuilder().callTimeout(5, java.util.concurrent.TimeUnit.SECONDS).build().newCall(r).execute().use {
            if (it.isSuccessful) (it.header("Content-Length")?.toLongOrNull() ?: -1L) else -1L
        }
    } catch (_: Exception) { -1L }

    private fun fmt(b: Long) = when {
        b <= 0 -> ""
        b >= 1L shl 20 -> String.format(" • %.1f MB", b / 1048576.0)
        else -> " • ${b / 1024} KB"
    }

    /** Blocking (does HEAD requests): call off the main thread. */
    fun build(raw: List<String>): List<Chooser.Opt> {
        val urls = raw.map { normalize(it) }.distinct().filter { !it.contains(".ts?") && !it.endsWith(".ts") && !it.contains("/ads/") }
        val pool = Executors.newFixedThreadPool(4)
        val cs = try {
            pool.invokeAll(urls.map { u -> Callable {
                val path = Uri.parse(u).path.orEmpty().lowercase()
                val t = tag(u).lowercase()
                val ext = path.substringAfterLast('.', "")
                val audio = t.contains("audio") || t.contains("heaac") || u.contains("mime_type=audio") || ext in setOf("mp3", "m4a", "aac", "ogg", "opus")
                val h = Regex("(\\d{3,4})p").find(t)?.groupValues?.get(1)?.toIntOrNull()
                    ?: Regex("[._](\\d{3,4})[._]").find(t)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val hls = ext == "m3u8"
                C(u, audio, h, if (hls) -1L else size(u), hls)
            } }).map { it.get() }
        } finally { pool.shutdown() }

        val out = ArrayList<Chooser.Opt>()
        val vids = cs.filter { !it.audio }.sortedWith(compareByDescending<C> { it.height }.thenByDescending { it.size })
        val auds = cs.filter { it.audio }.sortedByDescending { it.size }
        val mp4Vids = vids.filter { !it.hls }
        if (mp4Vids.isNotEmpty() && auds.isNotEmpty()) {
            val v = mp4Vids.first(); val a = auds.first()
            out.add(Chooser.Opt("أفضل جودة • فيديو + صوت (دمج)${fmt(v.size + a.size.coerceAtLeast(0))}", listOf(v.url, a.url), "mp4", "video"))
        }
        for (v in vids) {
            val res = if (v.height > 0) "${v.height}p • " else ""
            out.add(if (v.hls) Chooser.Opt("HLS • فيديو (.ts)", listOf(v.url), "ts", "video")
            else Chooser.Opt("MP4 • ${res}فيديو${fmt(v.size)}", listOf(v.url), "mp4", "video"))
        }
        for (a in auds) out.add(Chooser.Opt("صوت فقط${fmt(a.size)}", listOf(a.url), "m4a", "audio"))
        return out
    }
}
