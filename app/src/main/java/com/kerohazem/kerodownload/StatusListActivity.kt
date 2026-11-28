package com.kerohazem.kerodownload

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File

/** Works on every Android/skin: lists the statuses WhatsApp cached and saves the one you tap. */
class StatusListActivity : Activity() {
    private val BG = Color.parseColor("#0E1224"); private val CARD = Color.parseColor("#1A2040")
    private val ACCENT = Color.parseColor("#FF7A18"); private val SUB = Color.parseColor("#9AA3C7")
    private val ui = Handler(Looper.getMainLooper())
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private lateinit var col: LinearLayout

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = BG; window.navigationBarColor = BG
        val sv = ScrollView(this).apply { setBackgroundColor(BG); layoutDirection = View.LAYOUT_DIRECTION_RTL }
        col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(22), dp(16), dp(24)) }
        sv.addView(col); setContentView(sv)
    }

    override fun onResume() { super.onResume(); StatusWatcher.paused = true; render() }
    override fun onPause() { super.onPause(); StatusWatcher.ignoreUntil = System.currentTimeMillis() + 2500; StatusWatcher.paused = false }

    private fun render() {
        col.removeAllViews()
        col.addView(TextView(this).apply { text = "الحالات المتاحة للحفظ"; textSize = 22f; setTextColor(Color.WHITE); typeface = android.graphics.Typeface.DEFAULT_BOLD })
        col.addView(TextView(this).apply { text = "افتح الحالة في واتساب الأول لحد ما تحمل، وبعدين ارجع هنا واضغط حفظ."; textSize = 13f; setTextColor(SUB); setPadding(0, dp(6), 0, dp(8)) })
        if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
            col.addView(TextView(this).apply { text = "⚠ فعّل صلاحية الوصول لكل الملفات من صفحة الإعداد الأول."; textSize = 14f; setTextColor(Color.parseColor("#FF5A5F")) })
        }
        val files = try { StatusFiles.list() } catch (_: Exception) { emptyList() }
        if (files.isEmpty()) {
            col.addView(TextView(this).apply { text = "مفيش حالات لسه (أو الفولدر مقفول). افتح حالات واتساب وارجع."; textSize = 14f; setTextColor(SUB); setPadding(0, dp(20), 0, 0) })
        }
        val fmt = java.text.SimpleDateFormat("MM/dd HH:mm", java.util.Locale.US)
        for (f in files.take(60)) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), dp(10), dp(10), dp(10))
                background = GradientDrawable().apply { setColor(CARD); cornerRadius = dp(14).toFloat() }
            }
            val img = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(Color.BLACK) }
            row.addView(img, LinearLayout.LayoutParams(dp(72), dp(72)))
            val isVideo = f.extension.lowercase() in setOf("mp4", "3gp")
            val info = TextView(this).apply {
                text = (if (isVideo) "🎬 فيديو" else "🖼 صورة") + "\n" + fmt.format(java.util.Date(f.lastModified())) + " · " + (f.length() / 1024) + " KB"
                textSize = 13f; setTextColor(Color.WHITE); setPadding(dp(12), 0, dp(12), 0)
            }
            row.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
            val btn = TextView(this).apply {
                text = "حفظ"; textSize = 14f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; typeface = android.graphics.Typeface.DEFAULT_BOLD
                background = GradientDrawable().apply { setColor(ACCENT); cornerRadius = dp(12).toFloat() }
                setOnClickListener { save(f, this) }
            }
            row.addView(btn, LinearLayout.LayoutParams(dp(72), dp(44)))
            col.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
            Thread {
                val bmp: Bitmap? = try {
                    if (isVideo) MediaMetadataRetriever().let { r -> try { r.setDataSource(f.absolutePath); r.getFrameAtTime(0) } finally { r.release() } }
                    else BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = 4 })
                } catch (_: Throwable) { null }
                if (bmp != null) ui.post { img.setImageBitmap(bmp) }
            }.start()
        }
    }

    private fun save(f: File, b: TextView) {
        b.text = "…"; b.isEnabled = false
        Thread {
            var msg: String
            try {
                val ext = f.extension.lowercase().ifEmpty { "mp4" }
                val tmp = File(cacheDir, "st_${System.currentTimeMillis()}.$ext")
                f.copyTo(tmp, true)
                Saver.save(this, tmp, "WhatsApp Status " + java.text.SimpleDateFormat("MMdd_HHmmss", java.util.Locale.US).format(java.util.Date()), ext)
                msg = "اتحفظت في Downloads/Kero Download ✅"
            } catch (e: Exception) { msg = "فشل الحفظ: " + (e.message ?: e.javaClass.simpleName) }
            ui.post { b.text = "حفظ"; b.isEnabled = true; Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }
        }.start()
    }
}
