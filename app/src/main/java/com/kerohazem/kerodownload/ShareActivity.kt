package com.kerohazem.kerodownload

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView

/** Floating bottom sheet shown over the current app when a link is shared to Kero Download. */
class ShareActivity : Activity() {
    private lateinit var sheet: LinearLayout
    private var cancel: (() -> Unit)? = null
    private var url = ""
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.parseColor("#88000000")))
        val t = intent.getStringExtra(Intent.EXTRA_TEXT) ?: run { finish(); return }
        url = Regex("https?://\\S+").find(t)?.value ?: run { finish(); return }
        if (Build.VERSION.SDK_INT < 29) requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 2)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 3)
        val root = FrameLayout(this)
        root.setOnClickListener { cancel?.invoke(); finish() }
        sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(20), dp(14), dp(20), dp(20))
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadii = floatArrayOf(dp(22).toFloat(), dp(22).toFloat(), dp(22).toFloat(), dp(22).toFloat(), 0f, 0f, 0f, 0f) }
            isClickable = true
        }
        root.addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        setContentView(root)
        val pl = Playlists.listId(url)
        if (pl != null) playlistLoading(pl, Chooser.canon(url).contains("watch?v=")) else startSingle()
    }

    private fun startSingle() {
        loading()
        cancel = Chooser.resolve(this, url) { title, thumb, opts -> show(title, thumb, opts) }
    }

    private fun playlistLoading(id: String, hasVideo: Boolean) {
        sheet.removeAllViews(); handle()
        sheet.addView(text("رابط فيه قائمة تشغيل", 20f, "#111111", true))
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(24), 0, dp(24)) }
        row.addView(ProgressBar(this), LinearLayout.LayoutParams(dp(28), dp(28)))
        row.addView(text("  جاري قراءة القائمة...", 15f, "#666666"))
        sheet.addView(row)
        Thread {
            val l = try { Playlists.fetch(id) } catch (e: Exception) { null }
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                if (l == null || l.items.isEmpty()) { if (hasVideo) startSingle() else playlistFailed(); return@runOnUiThread }
                playlistChoice(l, hasVideo)
            }
        }.start()
    }

    private fun playlistFailed() {
        sheet.removeAllViews(); handle()
        sheet.addView(text("ماقدرتش أقرا القائمة دي (ممكن تكون خاصة أو فاضية).", 15f, "#444444").apply { setPadding(0, dp(20), 0, dp(14)) })
        sheet.addView(button("إغلاق") { finish() })
    }

    private fun playlistChoice(l: Playlists.Listing, hasVideo: Boolean) {
        sheet.removeAllViews(); handle()
        sheet.addView(text(l.name.take(60), 18f, "#111111", true))
        val n = l.items.size
        sheet.addView(text(if (l.truncated) "أول $n فيديو من القائمة" else "$n فيديو في القائمة", 13f, "#888888").apply { setPadding(0, dp(4), 0, dp(6)) })
        sheet.addView(button("القائمة كاملة: فيديو حتى 720p") { playlistRun(l, "720") })
        sheet.addView(button("القائمة كاملة: أعلى جودة") { playlistRun(l, "max") })
        sheet.addView(button("القائمة كاملة: صوت فقط") { playlistRun(l, "audio") })
        if (hasVideo) sheet.addView(button("الفيديو ده بس") { startSingle() })
    }

    private fun playlistRun(l: Playlists.Listing, mode: String) {
        sheet.removeAllViews(); handle()
        sheet.addView(text("تحميل القائمة", 20f, "#111111", true))
        val st = text("جاري تجهيز 0/${l.items.size}...", 15f, "#666666").apply { setPadding(0, dp(18), 0, dp(6)) }
        sheet.addView(st)
        sheet.addView(text("التحميل بيبدأ لكل فيديو أول ما يتجهز، وتقدر تقفل الشاشة دي وتتابع من تبويب التحميلات.", 12f, "#999999"))
        sheet.addView(button("إغلاق") { finish() })
        val app = applicationContext
        Thread {
            Playlists.queueAll(app, l.items, mode) { d, t, f ->
                runOnUiThread { st.text = if (d < t) "جاري تجهيز $d/$t..." else "تمت إضافة ${t - f} فيديو للتحميل" + if (f > 0) " ($f فشلوا)" else "" }
            }
        }.start()
    }

    private fun text(s: String, size: Float, color: String, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(Color.parseColor(color)); gravity = Gravity.START
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun handle() = View(this).apply {
        background = GradientDrawable().apply { setColor(Color.parseColor("#DDDDDD")); cornerRadius = dp(3).toFloat() }
    }.also { sheet.addView(it, LinearLayout.LayoutParams(dp(40), dp(5)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(14) }) }

    private fun loading() {
        sheet.removeAllViews(); handle()
        sheet.addView(text("تنزيل", 20f, "#111111", true))
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(24), 0, dp(24)) }
        row.addView(ProgressBar(this), LinearLayout.LayoutParams(dp(28), dp(28)))
        row.addView(text("  جاري تجهيز الفيديو...", 15f, "#666666"))
        sheet.addView(row)
    }

    private var resolved: Triple<String, String?, List<Chooser.Opt>>? = null
    private fun show(title: String, thumb: String?, opts: List<Chooser.Opt>) {
        resolved = Triple(title, thumb, opts)
        sheet.removeAllViews(); handle()
        sheet.addView(text("تنزيل", 20f, "#111111", true))
        if (opts.isEmpty()) {
            sheet.addView(text("ماقدرتش ألقط الفيديو من الرابط ده تلقائي.", 15f, "#444444").apply { setPadding(0, dp(20), 0, dp(14)) })
            sheet.addView(button("افتح في التطبيق") {
                startActivity(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url).putExtra("browse", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                finish()
            })
            return
        }
        val name = Chooser.nameFor(title, url)
        val vids = opts.filter { it.kind == "video" }; val auds = opts.filter { it.kind == "audio" }
        sheet.addView(text(name.take(70), 13f, "#888888").apply { setPadding(0, dp(4), 0, dp(6)) })
        if (vids.isNotEmpty() && auds.isNotEmpty()) {
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            fun typeRow(label: String, sub: String, items: List<Chooser.Opt>) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(4), dp(14), dp(4), dp(14)); isClickable = true; setOnClickListener { qualities(name, thumb, label, items) } }
                row.addView(text(label, 17f, "#222222", true)); row.addView(text(sub, 12f, "#999999"))
                box.addView(row)
            }
            typeRow("فيديو MP4", "${vids.size} جودة • بصوت", vids)
            typeRow("صوت فقط", "${auds.size} خيار", auds)
            sheet.addView(box)
        } else qualities(name, thumb, if (vids.isNotEmpty()) "فيديو" else "صوت", vids.ifEmpty { auds }, false, opts)
    }

    private fun qualities(name: String, thumb: String?, head: String, items: List<Chooser.Opt>, back: Boolean = true, all: List<Chooser.Opt> = emptyList()) {
        sheet.removeAllViews(); handle()
        sheet.addView(text("$head - اختار الجودة", 18f, "#111111", true))
        var sel: Chooser.Opt? = items.firstOrNull()
        val radios = ArrayList<Pair<Chooser.Opt, TextView>>()
        fun refresh() { radios.forEach { (o, r) -> r.text = if (o === sel) "●" else "○"; r.setTextColor(Color.parseColor(if (o === sel) "#FF9A1F" else "#999999")) } }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (o in items) {
            val r = TextView(this).apply { textSize = 22f }
            radios.add(o to r)
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(12), 0, dp(12)); isClickable = true; setOnClickListener { sel = o; refresh() } }
            row.addView(text(o.label, 15f, "#222222"), LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(r)
            list.addView(row)
        }
        refresh()
        val sv = ScrollView(this).apply { addView(list) }
        sheet.addView(sv, LinearLayout.LayoutParams(-1, -2))
        sheet.addView(button("تنزيل") { sel?.let { Chooser.enqueueOpt(this, name, thumb, url, it) }; finish() })
        if (back) sheet.addView(text("رجوع", 14f, "#888888").apply { gravity = Gravity.CENTER; setPadding(0, dp(14), 0, 0); setOnClickListener { cancel = cancel; resolved?.let { r -> show(r.first, r.second, r.third) } } })
        sv.post { if (sv.height > resources.displayMetrics.heightPixels * 0.45) sv.layoutParams = LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels * 0.45).toInt()) }
    }

    private fun button(label: String, click: () -> Unit) = TextView(this).apply {
        text = label; textSize = 17f; setTextColor(Color.parseColor("#2A1A00")); gravity = Gravity.CENTER
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.parseColor("#FFB020"), Color.parseColor("#FF9A1F"))).apply { cornerRadius = dp(28).toFloat() }
        setOnClickListener { click() }
        layoutParams = LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(18) }
    }

    override fun onDestroy() { cancel?.invoke(); super.onDestroy() }
}
