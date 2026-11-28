package com.kerohazem.kerodownload

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Step-by-step setup for the WhatsApp status saver, with live state and real buttons. */
class StatusSetupActivity : Activity() {
    private val BG = Color.parseColor("#0E1224"); private val CARD = Color.parseColor("#1A2040")
    private val ACCENT = Color.parseColor("#FF7A18"); private val SUB = Color.parseColor("#9AA3C7")
    private val OK = Color.parseColor("#3DDC84"); private val BAD = Color.parseColor("#FF5A5F")
    private lateinit var col: LinearLayout
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun bg(c: Int, r: Int) = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = BG; window.navigationBarColor = BG
        val sv = ScrollView(this).apply { setBackgroundColor(BG); layoutDirection = View.LAYOUT_DIRECTION_RTL }
        col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(22), dp(16), dp(24)) }
        sv.addView(col); setContentView(sv)
    }

    override fun onResume() { super.onResume(); render() }

    private fun tv(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color); gravity = Gravity.START
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun btn(label: String, filled: Boolean = true, click: () -> Unit) = TextView(this).apply {
        text = label; textSize = 15f; gravity = Gravity.CENTER; setTypeface(typeface, android.graphics.Typeface.BOLD)
        if (filled) { setTextColor(Color.parseColor("#2A1A00")); background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.parseColor("#FFB020"), Color.parseColor("#FF7A18"))).apply { cornerRadius = dp(22).toFloat() } }
        else { setTextColor(Color.WHITE); background = bg(Color.parseColor("#2A3260"), 22) }
        setOnClickListener { try { click() } catch (e: Exception) { Toast.makeText(this@StatusSetupActivity, "تعذر فتح الإعدادات: " + e.message, Toast.LENGTH_LONG).show() } }
    }

    private fun card(n: String, title: String, ok: Boolean, desc: String, vararg buttons: View) {
        val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = bg(CARD, 18); setPadding(dp(16), dp(14), dp(16), dp(14)) }
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(tv("$n  $title", 16f, Color.WHITE, true), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(tv(if (ok) "✅ تمام" else "❌ مش مفعّل", 14f, if (ok) OK else BAD, true))
        c.addView(head)
        c.addView(tv(desc, 13f, SUB).apply { setPadding(0, dp(6), 0, dp(10)) })
        for (b in buttons) c.addView(b, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(6) })
        col.addView(c, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
    }

    private fun render() {
        col.removeAllViews()
        val files = StatusService.filesOn(); val a11y = StatusService.a11yOn(this); val running = StatusService.inst != null
        val always = Store.prefs().getBoolean("alwaysBubble", false)
        col.addView(tv("حفظ حالات واتساب", 22f, Color.WHITE, true))
        col.addView(tv("زر ⬇ عائم يظهر فوق الحالة، تدوس عليه يفتحلك صفحة حالات الواتس تختار منها اللي عايزه وتحفظه. محتاج خطوتين مرة واحدة بس:", 13f, SUB).apply { setPadding(0, dp(6), 0, 0) })

        card("1)", "صلاحية الوصول لكل الملفات", files, "عشان التطبيق يقدر يقرأ الحالات اللي واتساب بيخزنها. هيفتحلك صفحة فيها مفتاح، شغّله ورجّع.",
            btn(if (files) "تمام (اضغط لو عايز تراجع)" else "افتح الإعداد وفعّله", !files) {
                if (Build.VERSION.SDK_INT >= 30) {
                    try { startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))) }
                    catch (_: Exception) { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
                } else requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE), 2)
            })

        val a11yDesc = when {
            running -> "الخدمة شغالة دلوقتي."
            a11y -> "الخدمة مفعّلة بس لسه مش شغالة. اقفلها وشغلها تاني من الإعدادات."
            else -> "افتح الإعداد > التطبيقات المثبتة (أو الخدمات المنزّلة) > Kero Download > شغّله ووافق."
        }
        card("2)", "خدمة الزر العائم (إمكانية الوصول)", a11y && running, a11yDesc,
            btn(if (a11y && running) "تمام" else "افتح إعدادات إمكانية الوصول", !(a11y && running)) { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
            btn("لو الخيار رمادي: افتح معلومات التطبيق", false) { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) },
            tv("في معلومات التطبيق: اضغط ⋮ (النقط الثلاثة فوق) > \"السماح بالإعدادات المقيّدة\"، وارجع لخطوة 2.", 12f, SUB))

        val ready = files && a11y && running
        col.addView(tv(if (ready) "✅ جاهز! افتح أي حالة في واتساب وهيظهر زر ⬇ على اليمين." else "⏳ كمّل الخطوات اللي فوق وهتبقى جاهزة هنا.", 15f, if (ready) OK else ACCENT, true).apply { setPadding(0, dp(16), 0, dp(4)) })

        card("3)", "تجربة الزر", running, "يظهر الزر 7 ثواني فوق أي تطبيق عشان تتأكد إنه شغال.",
            btn("اعرض الزر دلوقتي", false) {
                val sv = StatusService.inst
                if (sv == null) Toast.makeText(this, "الخدمة مش شغالة. فعّلها في خطوة 2", Toast.LENGTH_LONG).show()
                else { sv.preview(); startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            })

        card("4)", "تجربة الحفظ", running && files, "يحفظ آخر حالة واتساب نزلت على الموبايل (افتح حالة في واتساب الأول). بيظهرلك رسالة بالنتيجة أو السبب.",
            btn("احفظ آخر حالة دلوقتي", false) {
                val sv = StatusService.inst
                if (sv == null) Toast.makeText(this, "الخدمة مش شغالة. فعّلها في خطوة 2", Toast.LENGTH_LONG).show()
                else { sv.saveNow(); Toast.makeText(this, "جاري الحفظ…", Toast.LENGTH_SHORT).show() }
            },
            btn("اسمح بالإشعارات (زر احفظ في الإشعارات)", false) {
                if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 3)
            })

        card("5)", "طريقة تشتغل على كل الموبايلات", false, "لو الزر العائم ماشتغلش على موبايلك (أوبو/شاومي/سامسونج...): افتح قائمة الحالات من هنا واحفظ منها مباشرة. كمان فعّل 'العرض فوق التطبيقات' لزر أثبت.",
            btn("افتح حالات الواتس واحفظ", true) { startActivity(Intent(this, MainActivity::class.java).putExtra("tab", 3).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)) },
            btn("فعّل العرض فوق التطبيقات (زر أثبت)", false) {
                try { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) } catch (_: Exception) {}
            })

        card("⚙", "لو الزر مظهرش على الحالة", always, "فعّل ده عشان الزر يظهر في كل شاشات واتساب (مش الحالات بس).",
            btn(if (always) "شغال: اضغط لإيقافه" else "اظهر الزر في كل شاشات واتساب", !always) {
                Store.prefs().edit().putBoolean("alwaysBubble", !always).apply(); render()
            })
        val last = Store.prefs().getString("lastWaClass", null)
        col.addView(tv("آخر شاشة واتساب اتشافت: " + (last ?: "لسه مفيش (افتح واتساب بعد تفعيل الخدمة)"), 11f, SUB).apply { setPadding(0, dp(14), 0, 0) })
        col.addView(btn("رجوع", false) { finish() }, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(16) })
    }
}
