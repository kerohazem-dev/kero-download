package com.kerohazem.kerodownload

import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Facebook: reads only the shared post's own og:video from the page head, never the feed videos around it. */
object FbFast {
    private const val UA = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
    private val http by lazy { App.client.newBuilder().callTimeout(9, TimeUnit.SECONDS).build() }

    fun isFb(url: String) = Regex("facebook\\.com|fb\\.watch|fb\\.com").containsMatchIn(url)

    private fun unesc(s: String) = s.replace("&amp;", "&").replace("&#38;", "&").replace("&quot;", "\"").replace("&#x2F;", "/")

    private fun meta(page: String, prop: String): String? {
        val m = Regex("<meta[^>]+property=\"" + Regex.escape(prop) + "\"[^>]+content=\"([^\"]*)\"").find(page)
            ?: Regex("<meta[^>]+content=\"([^\"]*)\"[^>]+property=\"" + Regex.escape(prop) + "\"").find(page)
        return m?.groupValues?.get(1)?.let { unesc(it) }
    }

    fun resolve(url: String): Pair<String, List<Chooser.Opt>>? {
        val r = Request.Builder().url(url).header("User-Agent", UA)
            .header("Accept", "text/html,application/xhtml+xml,*/*;q=0.8").header("Accept-Language", "en-US,en;q=0.9")
            .header("Sec-Fetch-Mode", "navigate").build()
        val page = try { http.newCall(r).execute().use { if (it.isSuccessful) it.body?.string() ?: "" else "" } } catch (_: Exception) { "" }
        if (page.isEmpty()) return null
        val v = meta(page, "og:video:secure_url") ?: meta(page, "og:video:url") ?: meta(page, "og:video") ?: return null
        if (!v.startsWith("http")) return null
        val title = (meta(page, "og:title") ?: "Facebook video").replace(" | Facebook", "").trim().ifEmpty { "Facebook video" }
        val h = meta(page, "og:video:height")?.toIntOrNull()
        val size = try {
            val q = Request.Builder().url(v).head().header("User-Agent", UA).build()
            http.newCall(q).execute().use { it.header("Content-Length")?.toLongOrNull() ?: -1L }
        } catch (_: Exception) { -1L }
        val sz = if (size > 0) " • %.1f MB".format(size / 1048576.0) else ""
        return Pair(title, listOf(Chooser.Opt("MP4 • فيديو + صوت$sz", listOf(v), "mp4", "video")))
    }
}
