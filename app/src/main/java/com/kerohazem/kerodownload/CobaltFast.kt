package com.kerohazem.kerodownload

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Fallback resolver: our own cobalt server (Railway free plan, API-key protected).
 * Used when the on-device paths found nothing. The key is baked in at build time from a GitHub secret
 * (BuildConfig.COBALT_KEY), so it is NOT in the repo, but anyone can extract it from the APK.
 */
object CobaltFast {
    private val hostRe = Regex("(youtube\\.com|youtu\\.be|tiktok\\.com|instagram\\.com|facebook\\.com|fb\\.watch|x\\.com|twitter\\.com|reddit\\.com|redd\\.it|pinterest\\.com|pin\\.it|snapchat\\.com|soundcloud\\.com|twitch\\.tv|vimeo\\.com|dailymotion\\.com|bsky\\.app|streamable\\.com|loom\\.com|tumblr\\.com|vk\\.com|ok\\.ru|bilibili\\.com|rutube\\.ru)")
    private val http by lazy { App.client.newBuilder().callTimeout(30, TimeUnit.SECONDS).build() }

    fun enabled() = BuildConfig.COBALT_KEY.isNotBlank() && BuildConfig.COBALT_URL.isNotBlank()
    fun supports(url: String) = enabled() && hostRe.containsMatchIn(url)

    private fun call(url: String, mode: String): JSONObject? = try {
        val body = JSONObject().put("url", url).put("videoQuality", "1080").put("downloadMode", mode)
            .put("filenameStyle", "basic").put("youtubeVideoCodec", "h264").toString()
        val r = Request.Builder().url(BuildConfig.COBALT_URL.trimEnd('/') + "/")
            .header("Accept", "application/json").header("Authorization", "Api-Key " + BuildConfig.COBALT_KEY)
            .post(body.toRequestBody("application/json".toMediaType())).build()
        http.newCall(r).execute().use { JSONObject(it.body?.string() ?: "{}") }
    } catch (_: Exception) { null }

    /** Returns (title, options) or null. */
    fun resolve(url: String): Pair<String, List<Chooser.Opt>>? {
        if (!supports(url)) return null
        val v = call(url, "auto")
        val opts = ArrayList<Chooser.Opt>()
        var title = ""
        fun addTunnel(d: JSONObject, audio: Boolean) {
            val u = d.optString("url"); if (!u.startsWith("https://")) return
            val fn = d.optString("filename")
            if (title.isEmpty()) title = fn.substringBeforeLast('.')
            val ext = fn.substringAfterLast('.', if (audio) "mp3" else "mp4").lowercase().ifEmpty { if (audio) "mp3" else "mp4" }
            opts.add(Chooser.Opt(if (audio) "صوت فقط (" + ext.uppercase() + ")" else "فيديو + صوت (" + ext.uppercase() + ") • أعلى جودة", listOf(u), ext, if (audio) "audio" else "video"))
        }
        when (v?.optString("status")) {
            "tunnel", "redirect" -> addTunnel(v, false)
            "picker" -> {
                val arr = v.optJSONArray("picker")
                if (arr != null) for (i in 0 until minOf(arr.length(), 10)) {
                    val p = arr.optJSONObject(i) ?: continue
                    val u = p.optString("url"); if (!u.startsWith("https://")) continue
                    val isV = p.optString("type") == "video"
                    opts.add(Chooser.Opt((if (isV) "فيديو " else "صورة ") + (i + 1), listOf(u), if (isV) "mp4" else "jpg", if (isV) "video" else "image"))
                }
            }
        }
        if (v?.optString("status") != "picker") {
            val a = call(url, "audio")
            if (a?.optString("status") == "tunnel" || a?.optString("status") == "redirect") addTunnel(a, true)
        }
        return if (opts.isEmpty()) null else Pair(title.ifEmpty { "video" }, opts)
    }
}
