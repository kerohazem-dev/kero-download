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
        loading()
        cancel = Chooser.resolve(this, url) { title, thumb, opts -> show(title, thumb, opts) }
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

    private fun show(title: String, thumb: String?, opts: List<Chooser.Opt>) {
        sheet.removeAllViews(); handle()
        sheet.addView(text("تنزيل", 20f, "#111111", true))
        if (opts.isEmpty()) {
            sheet.addView(text("ماقدرتش ألقط الفيديو من الرابط ده تلقائي.", 15f, "#444444").apply { setPadding(0, dp(20), 0, dp(14)) })
            sheet.addView(button("افتح في التطبيق") {
                startActivity(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                finish()
            })
            return
        }
        val name = Chooser.nameFor(title, url)
        sheet.addView(text(name.take(70), 13f, "#888888").apply { setPadding(0, dp(4), 0, dp(6)) })
        var sel: Chooser.Opt? = null
        val radios = ArrayList<Pair<Chooser.Opt, TextView>>()
        fun refresh() { radios.forEach { (o, r) -> r.text = if (o === sel) "●" else "○"; r.setTextColor(Color.parseColor(if (o === sel) "#FF9A1F" else "#999999")) } }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun section(h: String, items: List<Chooser.Opt>) {
            if (items.isEmpty()) return
            list.addView(text(h, 13f, "#999999").apply { setPadding(0, dp(14), 0, dp(4)) })
            for (o in items) {
                val r = TextView(this).apply { textSize = 22f }
                radios.add(o to r)
                val row = LinearLayout(this).apply {
                    gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(12), 0, dp(12)); isClickable = true
                    setOnClickListener { sel = o; refresh() }
                }
                row.addView(text(o.label, 15f, "#222222").apply { }, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(r)
                list.addView(row)
            }
        }
        val vids = opts.filter { it.kind == "video" }; val auds = opts.filter { it.kind == "audio" }
        section("فيديو", vids); section("صوت", auds)
        sel = vids.firstOrNull() ?: auds.firstOrNull(); refresh()
        val sv = ScrollView(this).apply { addView(list) }
        sheet.addView(sv, LinearLayout.LayoutParams(-1, -2).apply { })
        sheet.addView(button("تنزيل") {
            sel?.let { Chooser.enqueueOpt(this, name, thumb, url, it) }
            finish()
        })
        sv.post { if (sv.height > resources.displayMetrics.heightPixels * 0.5) sv.layoutParams = LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels * 0.5).toInt()) }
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
