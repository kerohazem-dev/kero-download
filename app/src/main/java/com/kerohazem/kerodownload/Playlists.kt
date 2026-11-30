package com.kerohazem.kerodownload

import android.content.Context
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.UUID

/** Download a whole YouTube playlist: list it with NewPipe, then queue one download per video. */
object Playlists {
    const val MAX = 100

    /** Playlist id of a YouTube link, or null. Auto-generated mixes (RD...) are not real playlists, so they are ignored. */
    fun listId(url: String): String? {
        val u = try { android.net.Uri.parse(url) } catch (_: Exception) { return null }
        val h = (u.host ?: "").lowercase()
        if (!(h.endsWith("youtube.com") || h == "youtu.be")) return null
        val id = u.getQueryParameter("list") ?: return null
        return if (id.length >= 10 && !id.startsWith("RD")) id else null
    }

    class Listing(val name: String, val items: List<StreamInfoItem>, val truncated: Boolean)

    fun fetch(id: String): Listing {
        val url = "https://www.youtube.com/playlist?list=$id"
        val info = PlaylistInfo.getInfo(url)
        val items = ArrayList<StreamInfoItem>(info.relatedItems)
        var page = info.nextPage
        while (page != null && items.size < MAX) {
            val more = PlaylistInfo.getMoreItems(ServiceList.YouTube, url, page)
            items.addAll(more.items)
            page = more.nextPage
        }
        return Listing(info.name ?: "playlist", items.take(MAX), page != null || items.size > MAX)
    }

    /** mode: "720" (best up to 720p), "max" (best), "audio". */
    private fun pick(opts: List<Chooser.Opt>, mode: String): Chooser.Opt? {
        if (mode == "audio") return opts.firstOrNull { it.kind == "audio" }
        val vids = opts.filter { it.kind == "video" }
        if (vids.isEmpty()) return null
        if (mode == "max") return vids.first()
        return vids.firstOrNull { Chooser.resOf(it.label) in 1..720 } ?: vids.last()
    }

    /**
     * Resolves each video and queues it (in playlist order, at the top of the downloads list).
     * [progress] is called from the worker thread with (done, total, failed).
     */
    fun queueAll(ctx: Context, items: List<StreamInfoItem>, mode: String, progress: (Int, Int, Int) -> Unit) {
        var pos = 0; var failed = 0
        for ((i, it) in items.withIndex()) {
            try {
                val info = Chooser.streamInfo(it.url)
                val opt = pick(Chooser.fromInfo(info), mode)
                if (opt == null) { failed++ } else {
                    val title = info.name ?: it.name ?: "video"
                    val job = Job(UUID.randomUUID().toString(), title, opt.label, opt.kind, opt.ext, opt.urls, it.url, info.thumbnails.firstOrNull()?.url)
                    Store.jobs.add(pos++.coerceAtMost(Store.jobs.size), job); Store.save()
                    try { DownloadService.start(ctx, job) } catch (_: Exception) { }
                }
            } catch (_: Exception) { failed++ }
            progress(i + 1, items.size, failed)
        }
    }
}
