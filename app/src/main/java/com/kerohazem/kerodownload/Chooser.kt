package com.kerohazem.kerodownload

import android.app.Activity
import android.app.AlertDialog
import android.app.ProgressDialog
import android.os.Build
import android.widget.Toast
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.util.UUID

object Chooser {
    class Opt(val label: String, val urls: List<String>, val ext: String, val kind: String)

    private val cache = java.util.concurrent.ConcurrentHashMap<String, Triple<Long, String, List<Opt>>>()

    /** Canonical YouTube watch URL for any youtube link form (m., music., shorts, live, embed, youtu.be). Others unchanged. */
    fun canon(url: String): String {
        val u = try { android.net.Uri.parse(url) } catch (_: Exception) { return url }
        val h = (u.host ?: "").lowercase()
        val seg = u.pathSegments
        val id: String? = when {
            h == "youtu.be" -> seg.firstOrNull()
            h.endsWith("youtube.com") || h.endsWith("youtube-nocookie.com") ->
                u.getQueryParameter("v") ?: if (seg.size >= 2 && seg[0] in setOf("shorts", "live", "embed", "v")) seg[1] else null
            else -> null
        }
        return if (id != null && Regex("[\\w-]{11}").matches(id)) "https://www.youtube.com/watch?v=$id" else url
    }

    /** StreamInfo with the canonical URL first, then the original, with one retry for transient failures. */
    internal fun streamInfo(url: String): StreamInfo {
        val c = canon(url)
        var last: Exception? = null
        for (u in if (c == url) listOf(c, c) else listOf(c, c, url)) {
            try { return StreamInfo.getInfo(u) } catch (e: Exception) { last = e }
        }
        throw last ?: Exception("no info")
    }

    fun resOf(label: String?) = resNum(label)
    private fun resNum(r: String?) = Regex("\\d+").find(r ?: "")?.value?.toIntOrNull() ?: 0

    /**
     * Shows the quality list for [url]. Uses the built-in extractor for supported sites (YouTube, SoundCloud,
     * Bandcamp, PeerTube...). Otherwise falls back to the media links the browser sniffed on the page.
     * [onUnsupported] is called when nothing is found.
     */
    fun open(act: Activity, url: String, sniffed: List<String>, pageTitle: String? = null, auto: Boolean = false, onUnsupported: (() -> Unit)? = null) {
        val pd = ProgressDialog(act).apply { setMessage("جاري تحليل الرابط..."); setCancelable(true); show() }
        var sniffer: AutoSniffer? = null
        pd.setOnCancelListener { sniffer?.cancel() }
        Thread {
            var title = ""; var thumb: String? = null
            var opts: List<Opt> = emptyList()
            try {
                val info = streamInfo(url)
                title = info.name ?: "video"
                thumb = info.thumbnails.firstOrNull()?.url
                opts = fromInfo(info)
            } catch (e: Exception) { /* unsupported or failed: fall back to sniffed */ }
            if (opts.isEmpty() && sniffed.isNotEmpty()) {
                title = pageTitle ?: ""; opts = Cands.build(sniffed, url)
            }
            if (opts.isEmpty() && auto) {
                act.runOnUiThread {
                    pd.setMessage("جاري البحث عن الفيديو في الصفحة...")
                    sniffer = AutoSniffer(act, url) { found, t ->
                        Thread {
                            val o = if (found.isEmpty()) emptyList() else Cands.build(found, url)
                            act.runOnUiThread { try { pd.dismiss() } catch (_: Exception) {}; present(act, url, t ?: "", null, o, onUnsupported) }
                        }.start()
                    }.also { it.start() }
                }
                return@Thread
            }
            val t = title; val th = thumb; val o = opts
            act.runOnUiThread { try { pd.dismiss() } catch (_: Exception) {}; present(act, url, t, th, o, onUnsupported) }
        }.start()
    }

    /** Resolves [url] into options without any UI. Calls [cb] on the main thread. Returns a cancel handle. */
    fun resolve(act: Activity, url: String, cb: (String, String?, List<Opt>) -> Unit): () -> Unit {
        var sniffer: AutoSniffer? = null
        var cancelled = false
        cache[url]?.let { c -> if (System.currentTimeMillis() - c.first < 600000) { act.runOnUiThread { cb(c.second, null, c.third) }; return { } } }
        Thread {
            var title = ""; var thumb: String? = null
            var opts: List<Opt> = emptyList()
            if (IgFast.isIg(url)) {
                try { IgFast.resolve(url)?.let { title = it.first; opts = it.second } } catch (_: Exception) {}
            } else if (FbFast.isFb(url)) {
                try { FbFast.resolve(url)?.let { title = it.first; opts = it.second } } catch (_: Exception) {}
                if (opts.isEmpty()) { act.runOnUiThread { if (!cancelled) cb("", null, emptyList()) }; return@Thread }
            } else if (Regex("youtu|soundcloud|bandcamp|media\\.ccc|peertube|nicovideo").containsMatchIn(url)) {
                try {
                    val info = streamInfo(url)
                    title = info.name ?: "video"
                    thumb = info.thumbnails.firstOrNull()?.url
                    opts = fromInfo(info)
                } catch (e: Exception) {}
            }
            if (opts.isNotEmpty()) cache[url] = Triple(System.currentTimeMillis(), title, opts)
            if (opts.isNotEmpty() || cancelled) { val t = title; val th = thumb; val o = opts; act.runOnUiThread { if (!cancelled) cb(t, th, o) }; return@Thread }
            act.runOnUiThread {
                if (cancelled) return@runOnUiThread
                sniffer = AutoSniffer(act, url) { found, t ->
                    Thread {
                        val o = if (found.isEmpty()) emptyList() else Cands.build(found, url)
                        act.runOnUiThread { if (!cancelled) cb(t ?: "", null, o) }
                    }.start()
                }.also { it.start() }
            }
        }.start()
        return { cancelled = true; sniffer?.cancel() }
    }

    fun enqueueOpt(act: Activity, title: String, thumb: String?, referer: String, o: Opt) = enqueue(act, title, thumb, referer, o)
    fun nameFor(title: String, url: String) = title.ifEmpty { guessTitle(url) }

    private fun present(act: Activity, url: String, title: String, thumb: String?, opts: List<Opt>, onUnsupported: (() -> Unit)?) {
        if (opts.isEmpty()) {
            if (onUnsupported != null) { Toast.makeText(act, "ماقدرتش ألقط الفيديو تلقائي. شغّله هنا واضغط زر التحميل", Toast.LENGTH_LONG).show(); onUnsupported() }
            else Toast.makeText(act, "مفيش فيديو متعرف عليه. شغّل الفيديو الأول وجرب تاني", Toast.LENGTH_LONG).show()
            return
        }
        val name = title.ifEmpty { guessTitle(url) }
        AlertDialog.Builder(act).setTitle(name.take(60))
            .setItems(opts.map { it.label }.toTypedArray()) { _, i -> enqueue(act, name, thumb, url, opts[i]) }
            .setNegativeButton("إلغاء", null).show()
    }

    private fun guessTitle(url: String) =
        android.net.Uri.parse(url).lastPathSegment?.substringBeforeLast('.')?.ifEmpty { null } ?: "video_" + System.currentTimeMillis() / 1000

    private fun enqueue(act: Activity, title: String, thumb: String?, referer: String, o: Opt) {
        val job = Job(UUID.randomUUID().toString(), title, o.label, o.kind, o.ext, o.urls, referer, thumb)
        Store.jobs.add(0, job); Store.save()
        DownloadService.start(act, job)
        Toast.makeText(act, "بدأ التحميل", Toast.LENGTH_SHORT).show()
    }

    private fun fromSniffed(u: String): Opt {
        val path = android.net.Uri.parse(u).path ?: ""
        val e = path.substringAfterLast('.', "mp4").lowercase().take(5)
        val ext = if (e == "m3u8") "ts" else e
        val kind = if (ext in setOf("mp3", "m4a", "aac", "ogg", "opus")) "audio" else "video"
        val file = path.substringAfterLast('/').take(40)
        val tag = if (e == "m3u8") "HLS" else ext.uppercase()
        return Opt("$tag • $file", listOf(u), ext, kind)
    }

    internal fun fromInfo(info: StreamInfo): List<Opt> {
        val out = ArrayList<Opt>()
        val audios = info.audioStreams
        val bestM4a = audios.filter { it.format?.suffix == "m4a" }.maxByOrNull { it.averageBitrate }
        val bestWebm = audios.filter { it.format?.suffix == "webm" }.maxByOrNull { it.averageBitrate }

        val vids = ArrayList<Triple<Int, String, Opt>>()
        // progressive: video + audio together
        for (v in info.videoStreams) {
            val suf = v.format?.suffix ?: "mp4"
            vids.add(Triple(resNum(v.resolution), suf, Opt("${v.resolution} ${suf.uppercase()} • فيديو + صوت", listOf(v.content), suf, "video")))
        }
        // adaptive: video only, merged with the best audio on the phone
        val seen = HashSet<String>()
        for (v in info.videoOnlyStreams.sortedByDescending { it.bitrate }) {
            val suf = v.format?.suffix ?: continue
            val key = "${v.resolution}|$suf"
            if (!seen.add(key)) continue
            val a = when (suf) { "mp4" -> bestM4a; "webm" -> if (Build.VERSION.SDK_INT >= 26) bestWebm else null; else -> null } ?: continue
            vids.add(Triple(resNum(v.resolution), suf, Opt("${v.resolution} ${suf.uppercase()} • جودة عالية (دمج تلقائي)", listOf(v.content, a.content), suf, "video")))
        }
        vids.sortedWith(compareByDescending<Triple<Int, String, Opt>> { it.first }.thenBy { if (it.second == "mp4") 0 else 1 })
            .forEach { out.add(it.third) }

        val seenA = HashSet<String>()
        for (a in audios.sortedByDescending { it.averageBitrate }) {
            val suf = a.format?.suffix ?: continue
            if (!seenA.add("$suf${a.averageBitrate}")) continue
            if (seenA.size > 4) break
            out.add(Opt("صوت فقط • ${suf.uppercase()} ${if (a.averageBitrate > 0) "${a.averageBitrate}kbps" else ""}", listOf(a.content), suf, "audio"))
        }
        return out
    }
}
