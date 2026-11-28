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
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.os.VibrationEffect
import android.os.Vibrator

/** Shows a floating download button over WhatsApp statuses and saves the status that is currently open. */
class StatusService : AccessibilityService() {
    private val ui = Handler(Looper.getMainLooper())
    private var bubble: TextView? = null
    private var busy = false

    override fun onInterrupt() {}

    override fun onServiceConnected() {
        super.onServiceConnected()
        inst = this; connectedAt = System.currentTimeMillis()
        try {
            val f = IntentFilter(ACT_SAVE)
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(rcv, f, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(rcv, f)
        } catch (_: Exception) {}
    }

    private val rcv = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { saveCurrent(900) } }
    private var msgView: TextView? = null

    private fun notif(on: Boolean) {
        try {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            if (!on) { nm.cancel(7); return }
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("st", "حفظ الحالات", NotificationManager.IMPORTANCE_DEFAULT))
            val pi = PendingIntent.getBroadcast(this, 7, Intent(ACT_SAVE).setPackage(packageName), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "st") else Notification.Builder(this)
            b.setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle("حفظ حالة واتساب").setContentText("دوس هنا لحفظ الحالة المفتوحة")
                .setContentIntent(pi).setOngoing(true).setAutoCancel(false)
            nm.notify(7, b.build())
        } catch (_: Exception) {}
    }

    private fun buzz() {
        try { (getSystemService(VIBRATOR_SERVICE) as Vibrator).vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE)) } catch (_: Exception) {}
    }

    /** In-app message pill, independent of Toast (some phones hide toasts from background services). */
    private fun pill(t: String) = ui.post {
        try {
            val wm = getSystemService(WINDOW_SERVICE) as WindowManager
            msgView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
            val v = TextView(this).apply {
                text = t; textSize = 15f; setTextColor(Color.WHITE); setPadding(dp(16), dp(10), dp(16), dp(10)); gravity = Gravity.CENTER
                background = GradientDrawable().apply { setColor(Color.parseColor("#E6202030")); cornerRadius = dp(20).toFloat() }
            }
            val lp = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, ovType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = dp(110) }
            wm.addView(v, lp); msgView = v
            ui.postDelayed({ if (msgView === v) { try { wm.removeView(v) } catch (_: Exception) {}; msgView = null } }, 4500)
        } catch (_: Exception) {}
    }

    fun saveNow() = saveCurrent(600)

    override fun onUnbind(intent: Intent?): Boolean { inst = null; hide(); try { unregisterReceiver(rcv) } catch (_: Exception) {}; return super.onUnbind(intent) }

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

    private fun ovType() = if (Build.VERSION.SDK_INT >= 26 && Settings.canDrawOverlays(this)) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun show() {
        if (bubble != null) return
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val tv = TextView(this).apply {
            text = "⬇"; textSize = 26f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; elevation = dp(8).toFloat()
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#FF9A1F"), Color.parseColor("#E5239D"))).apply { shape = GradientDrawable.OVAL }
        }
        val lp = WindowManager.LayoutParams(dp(64), dp(64), ovType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            val dm = resources.displayMetrics
            x = Store.prefs().getInt("bx", dm.widthPixels - dp(70)); y = Store.prefs().getInt("by", dm.heightPixels / 2)
        }
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        tv.setOnTouchListener { v, ev ->
            when (ev.action) {
                android.view.MotionEvent.ACTION_DOWN -> { v.alpha = 0.6f; buzz(); sx = ev.rawX; sy = ev.rawY; ox = lp.x; oy = lp.y; moved = false; true }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - sx; val dy = ev.rawY - sy
                    if (moved || Math.abs(dx) > dp(8) || Math.abs(dy) > dp(8)) {
                        moved = true
                        lp.x = (ox + dx).toInt(); lp.y = (oy + dy).toInt()
                        try { wm.updateViewLayout(v, lp) } catch (_: Exception) {}
                    }
                    true
                }
                android.view.MotionEvent.ACTION_CANCEL -> { v.alpha = 1f; true }
                android.view.MotionEvent.ACTION_UP -> {
                    v.alpha = 1f
                    if (moved) Store.prefs().edit().putInt("bx", lp.x).putInt("by", lp.y).apply() else saveCurrent()
                    true
                }
                else -> true
            }
        }
        try { wm.addView(tv, lp); bubble = tv; notif(true) } catch (_: Exception) {}
    }

    private fun hide() {
        val b = bubble ?: return
        try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(b) } catch (_: Exception) {}
        bubble = null; notif(false)
    }

    override fun onDestroy() { hide(); super.onDestroy() }

    private fun toast(s: String) { pill(s); ui.post { try { Toast.makeText(this, s, Toast.LENGTH_LONG).show() } catch (_: Exception) {} } }

    private fun saveCurrent(delayMs: Long = 250) {
        if (busy) { toast("لسه بيحفظ، ثواني…"); return }
        busy = true
        buzz()
        if (Build.VERSION.SDK_INT >= 30) {
            // hide our own views so they are not in the screenshot, then grab the screen to find the exact status
            bubble?.visibility = android.view.View.INVISIBLE
            msgView?.visibility = android.view.View.INVISIBLE
            ui.postDelayed({
                try {
                    takeScreenshot(android.view.Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                        override fun onSuccess(r: ScreenshotResult) {
                            val bmp = try { android.graphics.Bitmap.wrapHardwareBuffer(r.hardwareBuffer, r.colorSpace)?.copy(android.graphics.Bitmap.Config.ARGB_8888, false) } catch (_: Throwable) { null }
                            try { r.hardwareBuffer.close() } catch (_: Throwable) {}
                            bubble?.visibility = android.view.View.VISIBLE
                            doSave(bmp)
                        }
                        override fun onFailure(code: Int) { bubble?.visibility = android.view.View.VISIBLE; doSave(null) }
                    })
                } catch (_: Throwable) { bubble?.visibility = android.view.View.VISIBLE; doSave(null) }
            }, delayMs)
        } else doSave(null)
    }

    private fun doSave(shot: android.graphics.Bitmap?) {
        toast("جاري التعرف على الحالة…")
        Thread {
            try {
                val dirs = StatusFiles.dirs()
                if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
                    toast("لازم تفعّل صلاحية الوصول لكل الملفات")
                    startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return@Thread
                }
                val existing = dirs.filter { it.exists() }
                if (existing.isEmpty()) { toast("مش لاقي فولدر .Statuses بتاع واتساب (الجهاز مش بيسمح أو واتساب لسه ماحملش حالات)"); return@Thread }
                if (existing.none { it.canRead() && it.listFiles() != null }) { toast("فولدر .Statuses مقفول ومش قادر أقرأه. فعّل الوصول لكل الملفات"); return@Thread }
                val files = StatusFiles.list().filter { System.currentTimeMillis() - it.lastModified() < 26 * 3600 * 1000 }
                if (files.isEmpty()) { toast("مفيش حالة محفوظة مؤقتاً لسه. استنى الحالة تحمل وجرب تاني"); return@Thread }
                val pick: File
                if (shot != null) {
                    val m = StatusMatcher.match(shot, files.take(14))
                    if (m == null || m.second < 0.45f) {
                        toast("مش متأكد أنهي حالة دي. اختارها من القائمة")
                        startActivity(Intent(this, StatusListActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        return@Thread
                    }
                    pick = m.first
                } else pick = files.first()
                var last = -1L; var tries = 0
                while (tries < 8) { val n = pick.length(); if (n == last && n > 0) break; last = n; tries++; Thread.sleep(500) }
                val ext = pick.extension.lowercase().ifEmpty { "mp4" }
                val tmp = File(cacheDir, "st_${System.currentTimeMillis()}.$ext")
                pick.copyTo(tmp, true)
                Saver.save(this, tmp, "WhatsApp Status " + java.text.SimpleDateFormat("MMdd_HHmmss", java.util.Locale.US).format(java.util.Date()), ext)
                toast("اتحفظت الحالة دي بالظبط ✅ Downloads/Kero Download")
            } catch (e: Exception) {
                toast("فشل الحفظ: " + (e.message ?: e.javaClass.simpleName))
            } finally { busy = false }
        }.start()
    }

    companion object {
        @Volatile var inst: StatusService? = null
        @Volatile var connectedAt = 0L
        const val ACT_SAVE = "com.kerohazem.kerodownload.SAVE_STATUS"
        val WA = setOf("com.whatsapp", "com.whatsapp.w4b")
        fun a11yOn(ctx: android.content.Context): Boolean {
            val s = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return s.contains(ctx.packageName + "/" + StatusService::class.java.name) || s.contains(ctx.packageName + "/.StatusService")
        }
        fun filesOn(): Boolean = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager() else true
    }
}
