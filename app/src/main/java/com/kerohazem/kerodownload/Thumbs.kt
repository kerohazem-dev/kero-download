package com.kerohazem.kerodownload

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import okhttp3.Request
import java.util.concurrent.Executors

object Thumbs {
    private val cache = object : LruCache<String, Bitmap>(40) {}
    private val pool = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())

    fun load(url: String?, iv: ImageView) {
        iv.tag = url
        iv.setImageDrawable(null)
        if (url.isNullOrEmpty()) return
        cache.get(url)?.let { iv.setImageBitmap(it); return }
        pool.execute {
            try {
                App.client.newCall(Request.Builder().url(url).header("User-Agent", App.UA).build()).execute().use { r ->
                    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                    val bmp = BitmapFactory.decodeStream(r.body!!.byteStream(), null, opts) ?: return@use
                    cache.put(url, bmp)
                    main.post { if (iv.tag == url) iv.setImageBitmap(bmp) }
                }
            } catch (_: Exception) {}
        }
    }
}
