package com.kerohazem.kerodownload

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

object Muxer {
    /** Merges a video-only file and an audio-only file into one container. */
    /** Returns true if audio was merged, false if only video could be written. */
    fun mux(video: File, audio: File, out: File, webm: Boolean): Boolean {
        var vDoneOnly = false
        val ve = MediaExtractor().apply { setDataSource(video.absolutePath) }
        val ae = MediaExtractor().apply { setDataSource(audio.absolutePath) }
        val vt = firstTrack(ve, "video/") ?: throw RuntimeException("ملف الفيديو غير صالح")
        val at = firstTrack(ae, "audio/") ?: throw RuntimeException("ملف الصوت غير صالح")
        ve.selectTrack(vt); ae.selectTrack(at)
        val fmt = if (webm) MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM else MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
        val mx = MediaMuxer(out.absolutePath, fmt)
        val vi = mx.addTrack(ve.getTrackFormat(vt))
        val ai = try { mx.addTrack(ae.getTrackFormat(at)) } catch (e: Exception) { -1 }
        if (ai < 0) { vDoneOnly = true }
        mx.start()
        val buf = ByteBuffer.allocate(4 * 1024 * 1024)
        val info = MediaCodec.BufferInfo()
        var vDone = false; var aDone = vDoneOnly
        while (!vDone || !aDone) {
            val vTime = if (vDone) Long.MAX_VALUE else ve.sampleTime.also { if (it < 0) vDone = true }
            val aTime = if (aDone) Long.MAX_VALUE else ae.sampleTime.also { if (it < 0) aDone = true }
            if (vDone && aDone) break
            val useV = !vDone && (aDone || vTime <= aTime)
            val ex = if (useV) ve else ae
            if ((useV && vDone) || (!useV && aDone)) continue
            buf.clear()
            val n = ex.readSampleData(buf, 0)
            if (n < 0) { if (useV) vDone = true else aDone = true; continue }
            info.set(0, n, ex.sampleTime, if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
            mx.writeSampleData(if (useV) vi else ai, buf, info)
            ex.advance()
        }
        mx.stop(); mx.release(); ve.release(); ae.release()
        return !vDoneOnly
    }

    private fun firstTrack(e: MediaExtractor, prefix: String): Int? {
        for (i in 0 until e.trackCount) {
            if (e.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME)?.startsWith(prefix) == true) return i
        }
        return null
    }
}
