package com.kerohazem.kerodownload

import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Fast path for Instagram: the public embed page carries the video file (with sound) in its HTML. No WebView. */
object IgFast {
    private val codeRe = Regex("instagram\\.com/(?:[^/?#]+/)?(?:p|reel|reels|tv)/([A-Za-z0-9_-]+)")
    private const val DESK = "Mozilla/5.0 (iPhone; CPU iPhone OS 16_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/16.0 Mobile/15E148 Safari/604.1"
    private val http by lazy { App.client.newBuilder().callTimeout(8, TimeUnit.SECONDS).build() }

    fun isIg(url: String) = url.contains("instagram.com") || url.contains("instagr.am")

    private fun clean(s: String) = s.replace(Regex("\\\\+u0026"), "&").replace(Regex("\\\\+/"), "/").replace("\\", "").replace("&amp;", "&")

    private fun get(u: String): Pair<String, String>? = try {
        val r = Request.Builder().url(u).header("User-Agent", DESK).header("Accept", "text/html,application/xhtml+xml,*/*;q=0.8").header("Accept-Language", "en-US,en;q=0.9").header("Sec-Fetch-Dest", "iframe").header("Sec-Fetch-Mode", "navigate").header("Sec-Fetch-Site", "cross-site").build()
        http.newCall(r).execute().use { if (it.isSuccessful) Pair(it.request.url.toString(), it.body?.string() ?: "") else null }
    } catch (_: Exception) { null }

    /** Returns (title, options) or null. */
    fun resolve(url: String): Pair<String, List<Chooser.Opt>>? {
        var code = codeRe.find(url)?.groupValues?.get(1)
        if (code == null) { code = get(url)?.first?.let { codeRe.find(it)?.groupValues?.get(1) } }
        if (code == null) return null
        for (path in listOf("reel", "p")) {
            val page = get("https://www.instagram.com/$path/$code/embed/captioned/")?.second ?: continue
            val m = Regex("video_url\\\\*\"\\s*:\\s*\\\\*\"(https:.*?)\\\\*\"").find(page) ?: continue
            val v = clean(m.groupValues[1])
            if (!v.startsWith("http")) continue
            val user = Regex("username\\\\*\"\\s*:\\s*\\\\*\"([A-Za-z0-9._]+)").find(page)?.groupValues?.get(1)
            val size = try {
                val r = Request.Builder().url(v).head().header("User-Agent", DESK).build()
                http.newCall(r).execute().use { it.header("Content-Length")?.toLongOrNull() ?: -1L }
            } catch (_: Exception) { -1L }
            val sz = if (size > 0) " • %.1f MB".format(size / 1048576.0) else ""
            return Pair("Instagram" + (user?.let { " $it" } ?: "") + " $code", listOf(Chooser.Opt("MP4 • فيديو + صوت$sz", listOf(v), "mp4", "video")))
        }
        return null
    }
}
