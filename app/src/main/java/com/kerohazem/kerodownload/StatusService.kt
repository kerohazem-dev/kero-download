package com.kerohazem.kerodownload

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView
import android.widget.Toast
import java.io.File

/** Shows a floating download button over WhatsApp statuses and saves the status that is currently open. */
class StatusService : AccessibilityService() {
    private val ui = Handler(Looper.getMainLooper())
    private var bubble: TextView? = null
    private var busy = false

    override fun onInterrupt() {}

    override fun onServiceConnected() {
        super.onServiceConnected()
        inst = this; connectedAt = System.currentTimeMillis()
    }

    override fun onUnbind(intent: Intent?): Boolean { inst = null; hide(); return super.onUnbind(intent) }

    fun preview() { ui.post { show(); ui.postDelayed({ hide() }, 7000) } }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        e ?: return
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        val cls = e.className?.toString() ?: ""
        if (pkg == packageName) return
        if (pkg in WA) {
            val l = cls.lowercase()
            if (cls.isNotEmpty()) Store.prefs().edit().putString("lastWaClass", cls).putLong("lastWaAt", System.currentTimeMillis()).apply()
            if (Store.prefs().getBoolean("alwaysBubble", false)) { show(); return }
            if (l.contains("status") && (l.contains("playback") || l.contains("viewer") || l.contains("story"))) show()
            else if (l.startsWith("com.whatsapp")) hide()
        } else if (!pkg.contains("systemui") && !pkg.contains("inputmethod") && !pkg.contains("keyboard")) hide()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun show() {
        if (bubble != null) return
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val tv = TextView(this).apply {
            text = "⬇"; textSize = 26f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; elevation = dp(8).toFloat()
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#FF9A1F"), Color.parseColor("#E5239D"))).apply { shape = GradientDrawable.OVAL }
        }
        val lp = WindowManager.LayoutParams(dp(58), dp(58), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            val dm = resources.displayMetrics
            x = Store.prefs().getInt("bx", dm.widthPixels - dp(70)); y = Store.prefs().getInt("by", dm.heightPixels / 2)
        }
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        tv.setOnTouchListener { v, ev ->
            when (ev.action) {
                android.view.MotionEvent.ACTION_DOWN -> { sx = ev.rawX; sy = ev.rawY; ox = lp.x; oy = lp.y; moved = false; true }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - sx; val dy = ev.rawY - sy
                    if (moved || Math.abs(dx) > dp(8) || Math.abs(dy) > dp(8)) {
                        moved = true
                        lp.x = (ox + dx).toInt(); lp.y = (oy + dy).toInt()
                        try { wm.updateViewLayout(v, lp) } catch (_: Exception) {}
                    }
                    true
                }
                android.view.MotionEvent.ACTION_UP -> {
                    if (moved) Store.prefs().edit().putInt("bx", lp.x).putInt("by", lp.y).apply() else saveCurrent()
                    true
                }
                else -> true
            }
        }
        try { wm.addView(tv, lp); bubble = tv } catch (_: Exception) {}
    }

    private fun hide() {
        val b = bubble ?: return
        try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(b) } catch (_: Exception) {}
        bubble = null
    }

    override fun onDestroy() { hide(); super.onDestroy() }

    private fun toast(s: String) = ui.post { Toast.makeText(this, s, Toast.LENGTH_LONG).show() }

    private fun saveCurrent() {
        if (busy) { toast("لسه بيحفظ، ثواني…"); return }
        busy = true
        toast("جاري الحفظ…")
        Thread {
            try {
                val root = Environment.getExternalStorageDirectory()
                val dirs = listOf(
                    "Android/media/com.whatsapp/WhatsApp/Media/.Statuses", "WhatsApp/Media/.Statuses",
                    "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses", "WhatsApp Business/Media/.Statuses"
                ).map { File(root, it) }
                if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
                    toast("لازم تفعّل صلاحية الوصول لكل الملفات")
                    startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return@Thread
                }
                val existing = dirs.filter { it.exists() }
                if (existing.isEmpty()) { toast("مش لاقي فولدر .Statuses بتاع واتساب (الجهاز مش بيسمح أو واتساب لسه ماحملش حالات)"); return@Thread }
                if (existing.none { it.canRead() && it.listFiles() != null }) { toast("فولدر .Statuses مقفول ومش قادر أقرأه. فعّل الوصول لكل الملفات"); return@Thread }
                val files = dirs.flatMap { it.listFiles()?.toList() ?: emptyList() }
                    .filter { it.isFile && it.length() > 0 && (it.extension.lowercase() in setOf("mp4", "jpg", "jpeg", "png", "webp", "gif")) }
                val newest = files.maxByOrNull { it.lastModified() }
                if (newest == null || System.currentTimeMillis() - newest.lastModified() > 6 * 3600 * 1000) {
                    toast("مفيش حالة محفوظة مؤقتاً لسه. استنى الحالة تحمل وجرب تاني"); return@Thread
                }
                // wait until the file stops growing (video still loading)
                var last = -1L; var tries = 0
                while (tries < 8) { val n = newest.length(); if (n == last && n > 0) break; last = n; tries++; Thread.sleep(500) }
                val ext = newest.extension.lowercase().ifEmpty { "mp4" }
                val tmp = File(cacheDir, "st_${System.currentTimeMillis()}.$ext")
                newest.copyTo(tmp, true)
                Saver.save(this, tmp, "WhatsApp Status " + java.text.SimpleDateFormat("MMdd_HHmmss", java.util.Locale.US).format(java.util.Date()), ext)
                toast("اتحفظت الحالة في Downloads/Kero Download ✅")
            } catch (e: Exception) {
                toast("فشل الحفظ: " + (e.message ?: e.javaClass.simpleName))
            } finally { busy = false }
        }.start()
    }

    companion object {
        @Volatile var inst: StatusService? = null
        @Volatile var connectedAt = 0L
        val WA = setOf("com.whatsapp", "com.whatsapp.w4b")
        fun a11yOn(ctx: android.content.Context): Boolean {
            val s = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return s.contains(ctx.packageName + "/" + StatusService::class.java.name) || s.contains(ctx.packageName + "/.StatusService")
        }
        fun filesOn(): Boolean = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager() else true
    }
}
