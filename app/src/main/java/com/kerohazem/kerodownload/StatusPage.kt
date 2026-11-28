package com.kerohazem.kerodownload

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.widget.*
import java.io.File

/** "حالات الواتس" tab: all cached WhatsApp statuses, split into videos and photos, pick what to save. */
class StatusPage(private val act: Activity) : LinearLayout(act) {
    private val TXT = Color.WHITE; private val SUB = Color.parseColor("#9AA3C7"); private val CARD = Color.parseColor("#1A2040")
    private val ACCENT = Color.parseColor("#FF7A18"); private val OK = Color.parseColor("#3DDC84")
    private val ui = Handler(Looper.getMainLooper())
    private val cache = LruCache<String, Bitmap>(60)
    private val body = LinearLayout(act).apply { orientation = VERTICAL }
    private var showVideos = true
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun bg(c: Int, r: Int) = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }
    private fun saved(): MutableSet<String> = Store.prefs().getStringSet("savedStatuses", emptySet())!!.toMutableSet()

    init {
        orientation = VERTICAL; setPadding(dp(14), dp(14), dp(14), 0)
        addView(TextView(act).apply { text = "حالات الواتس"; setTextColor(TXT); textSize = 22f; setTypeface(null, android.graphics.Typeface.BOLD) })
        addView(TextView(act).apply { text = "افتح الحالة في واتساب لحد ما تحمل، وبعدين اختارها من هنا واحفظها."; setTextColor(SUB); textSize = 12f; setPadding(0, dp(4), 0, dp(8)) })
        val sv = ScrollView(act); sv.addView(body)
        addView(sv, LayoutParams(-1, 0, 1f))
    }

    fun refresh() {
        body.removeAllViews()
        if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
            body.addView(TextView(act).apply {
                text = "⚠ لازم تفعّل صلاحية الوصول لكل الملفات عشان أقرأ الحالات. اضغط هنا."; setTextColor(Color.WHITE); textSize = 14f
                background = bg(Color.parseColor("#C0392B"), 12); setPadding(dp(14), dp(12), dp(14), dp(12))
                setOnClickListener {
                    try { act.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + act.packageName))) }
                    catch (_: Exception) { act.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
                }
            })
            return
        }
        val all = try { StatusFiles.list() } catch (_: Exception) { emptyList() }
        val vids = all.filter { it.extension.lowercase() in setOf("mp4", "3gp") }
        val pics = all.filter { it !in vids }
        val bar = LinearLayout(act).apply { orientation = HORIZONTAL; setPadding(0, 0, 0, dp(8)) }
        fun seg(label: String, on: Boolean, click: () -> Unit) = TextView(act).apply {
            text = label; gravity = Gravity.CENTER; textSize = 15f; setTextColor(if (on) Color.WHITE else SUB); setTypeface(null, android.graphics.Typeface.BOLD)
            background = bg(if (on) ACCENT else CARD, 12); setPadding(0, dp(11), 0, dp(11)); setOnClickListener { click() }
        }
        bar.addView(seg("🎬 فيديوهات (${vids.size})", showVideos) { showVideos = true; refresh() }, LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        bar.addView(seg("🖼 صور (${pics.size})", !showVideos) { showVideos = false; refresh() }, LayoutParams(0, -2, 1f))
        body.addView(bar)
        val list = if (showVideos) vids else pics
        if (all.isEmpty()) {
            body.addView(TextView(act).apply { text = "مفيش حالات لسه. افتح حالات واتساب (استنى كل حالة تحمل) وارجع هنا."; setTextColor(SUB); textSize = 14f; setPadding(0, dp(30), 0, 0); gravity = Gravity.CENTER })
        } else if (list.isEmpty()) {
            body.addView(TextView(act).apply { text = if (showVideos) "مفيش فيديوهات" else "مفيش صور"; setTextColor(SUB); setPadding(0, dp(30), 0, 0); gravity = Gravity.CENTER })
        } else {
            body.addView(TextView(act).apply {
                text = "حفظ الكل (${list.size})"; gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 14f
                background = bg(CARD, 12); setPadding(0, dp(11), 0, dp(11)); setOnClickListener { saveAll(list) }
            }, LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            val done = saved()
            list.chunked(3).forEach { row ->
                val r = LinearLayout(act).apply { orientation = HORIZONTAL }
                row.forEach { f -> r.addView(cell(f, f.name in done), LayoutParams(0, dp(170), 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }) }
                repeat(3 - row.size) { r.addView(View(act), LayoutParams(0, dp(170), 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }) }
                body.addView(r)
            }
        }
        body.addView(View(act), LayoutParams(-1, dp(16)))
    }

    private fun cell(f: File, done: Boolean): View {
        val isVideo = f.extension.lowercase() in setOf("mp4", "3gp")
        val fl = FrameLayout(act).apply { background = bg(Color.BLACK, 10); clipToOutline = true }
        val img = ImageView(act).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        fl.addView(img, FrameLayout.LayoutParams(-1, -1))
        if (isVideo) fl.addView(TextView(act).apply { text = "▶"; setTextColor(Color.WHITE); textSize = 22f; gravity = Gravity.CENTER; setShadowLayer(6f, 0f, 0f, Color.BLACK) }, FrameLayout.LayoutParams(-1, -1))
        val btn = TextView(act).apply {
            text = if (done) "✅ اتحفظت" else "حفظ"; gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 13f; setTypeface(null, android.graphics.Typeface.BOLD)
            setBackgroundColor(if (done) Color.parseColor("#CC1E7B46") else Color.parseColor("#E6FF7A18")); setPadding(0, dp(9), 0, dp(9))
            setOnClickListener { saveOne(f, this) }
        }
        fl.addView(btn, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        fl.setOnClickListener { preview(f, isVideo) }
        val key = f.absolutePath
        val c = cache.get(key)
        if (c != null) img.setImageBitmap(c) else Thread {
            val bmp: Bitmap? = try {
                if (isVideo) MediaMetadataRetriever().let { r -> try { r.setDataSource(f.absolutePath); r.getFrameAtTime(0) } finally { r.release() } }
                else BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = 4 })
            } catch (_: Throwable) { null }
            if (bmp != null) { cache.put(key, bmp); ui.post { img.setImageBitmap(bmp) } }
        }.start()
        return fl
    }

    private fun preview(f: File, isVideo: Boolean) {
        if (isVideo) act.startActivity(Intent(act, PlayerActivity::class.java).setData(Uri.fromFile(f)))
        else {
            val iv = ImageView(act).apply { setImageBitmap(BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = 2 })); adjustViewBounds = true }
            AlertDialog.Builder(act).setView(iv).setPositiveButton("حفظ") { _, _ -> saveOne(f, null) }.setNegativeButton("إغلاق", null).show()
        }
    }

    private fun copyOut(f: File): Boolean {
        if (f.name in saved()) return false
        val ext = f.extension.lowercase().ifEmpty { "mp4" }
        val tmp = File(act.cacheDir, "st_${System.nanoTime()}.$ext")
        f.copyTo(tmp, true)
        Saver.save(act, tmp, "WhatsApp Status " + java.text.SimpleDateFormat("MMdd_HHmmss", java.util.Locale.US).format(java.util.Date(f.lastModified())) + "_" + (f.name.hashCode() and 0xfff), ext)
        val s = saved(); s.add(f.name); Store.prefs().edit().putStringSet("savedStatuses", s).apply()
        return true
    }

    private fun saveOne(f: File, b: TextView?) {
        b?.text = "…"
        Thread {
            val msg = try { if (copyOut(f)) "اتحفظت في Downloads/Kero Download ✅" else "اتحفظت قبل كده ✅" } catch (e: Exception) { "فشل الحفظ: " + (e.message ?: e.javaClass.simpleName) }
            ui.post { Toast.makeText(act, msg, Toast.LENGTH_SHORT).show(); b?.text = if (msg.startsWith("اتحفظت")) "✅ اتحفظت" else "حفظ" }
        }.start()
    }

    private fun saveAll(list: List<File>) {
        Toast.makeText(act, "جاري حفظ ${list.size}…", Toast.LENGTH_SHORT).show()
        Thread {
            var ok = 0
            list.forEach { try { if (copyOut(it)) ok++ } catch (_: Exception) {} }
            ui.post { Toast.makeText(act, "اتحفظ $ok جديد (والباقي كان محفوظ قبل كده) ✅", Toast.LENGTH_LONG).show(); refresh() }
        }.start()
    }
}
