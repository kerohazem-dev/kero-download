package com.kerohazem.kerodownload

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.media.MediaMetadataRetriever
import java.io.File

/** Finds which cached status file is the one currently on screen by comparing the screenshot with each file's frames. */
object StatusMatcher {
    private const val N = 24

    private fun gray(b: Bitmap, src: Rect): FloatArray {
        val out = Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(b, src, Rect(0, 0, N, N), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        val px = IntArray(N * N); out.getPixels(px, 0, N, 0, 0, N, N); out.recycle()
        val v = FloatArray(N * N) { val c = px[it]; 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c) }
        val m = v.average().toFloat()
        for (i in v.indices) v[i] -= m
        return v
    }

    private fun corr(a: FloatArray, b: FloatArray): Float {
        var s = 0f; var na = 0f; var nb = 0f
        for (i in a.indices) { s += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i] }
        if (na < 1f || nb < 1f) return 0f
        return (s / Math.sqrt((na * nb).toDouble())).toFloat()
    }

    /** Central part of a frame (fraction rect) */
    private fun region(w: Int, h: Int) = Rect((w * 0.15f).toInt(), (h * 0.25f).toInt(), (w * 0.85f).toInt(), (h * 0.70f).toInt())

    private fun scoreFrame(shot: Bitmap, frame: Bitmap): Float {
        val sw = shot.width; val sh = shot.height; val vw = frame.width; val vh = frame.height
        val s = Math.min(sw.toFloat() / vw, sh.toFloat() / vh)
        val dw = vw * s; val dh = vh * s; val ox = (sw - dw) / 2f; val oy = (sh - dh) / 2f
        val r = region(vw, vh)
        val sr = Rect((ox + r.left * s).toInt(), (oy + r.top * s).toInt(), (ox + r.right * s).toInt(), (oy + r.bottom * s).toInt())
        sr.intersect(0, 0, sw, sh)
        if (sr.width() < 8 || sr.height() < 8) return 0f
        return corr(gray(shot, sr), gray(frame, r))
    }

    fun score(shot: Bitmap, f: File): Float {
        return try {
            if (f.extension.lowercase() in setOf("mp4", "3gp")) {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(f.absolutePath)
                    val durMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    var best = -1f
                    for (p in listOf(0.0, 0.15, 0.3, 0.45, 0.6, 0.75, 0.9)) {
                        val fr = r.getFrameAtTime((durMs * 1000 * p).toLong(), MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: continue
                        best = Math.max(best, scoreFrame(shot, fr)); fr.recycle()
                    }
                    best
                } finally { r.release() }
            } else {
                val bmp = BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = 2 }) ?: return -1f
                val sc = scoreFrame(shot, bmp); bmp.recycle(); sc
            }
        } catch (_: Throwable) { -1f }
    }

    /** Returns the best file and its score, or null if there are no candidates. */
    fun match(shot: Bitmap, cands: List<File>): Pair<File, Float>? =
        cands.map { it to score(shot, it) }.maxByOrNull { it.second }
}
