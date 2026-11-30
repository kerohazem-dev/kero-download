package com.kerohazem.kerodownload

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Update check against the public GitHub releases. It only opens the download link in the browser; the system handles installation. */
object Updater {
    private const val API = "https://api.github.com/repos/kerohazem-dev/kero-download/releases/latest"
    private const val PAGE = "https://github.com/kerohazem-dev/kero-download/releases/latest"

    private fun ver(s: String): List<Int> = Regex("\\d+").findAll(s).map { it.value.toInt() }.toList()
    private fun newer(a: String, b: String): Boolean {
        val x = ver(a); val y = ver(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val p = x.getOrElse(i) { 0 }; val q = y.getOrElse(i) { 0 }
            if (p != q) return p > q
        }
        return false
    }

    private fun open(act: Activity, url: String) {
        try { act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {}
    }

    fun check(act: Activity) {
        Toast.makeText(act, "جاري البحث عن تحديث...", Toast.LENGTH_SHORT).show()
        Thread {
            var tag = ""; var apk = ""; var notes = ""; var ok = false
            try {
                val c = URL(API).openConnection() as HttpURLConnection
                c.connectTimeout = 10000; c.readTimeout = 10000
                c.setRequestProperty("Accept", "application/vnd.github+json")
                c.setRequestProperty("User-Agent", "KeroDownload")
                if (c.responseCode == 200) {
                    val j = JSONObject(c.inputStream.bufferedReader().readText())
                    tag = j.optString("tag_name"); notes = j.optString("body")
                    val a = j.optJSONArray("assets")
                    if (a != null) for (i in 0 until a.length()) {
                        val o = a.getJSONObject(i)
                        if (o.optString("name").endsWith(".apk")) { apk = o.optString("browser_download_url"); break }
                    }
                    ok = tag.isNotEmpty()
                }
            } catch (_: Exception) {}
            val cur = try { act.packageManager.getPackageInfo(act.packageName, 0).versionName ?: "" } catch (_: Exception) { "" }
            act.runOnUiThread {
                if (act.isFinishing) return@runOnUiThread
                when {
                    !ok -> Toast.makeText(act, "تعذر الاتصال بـ GitHub. جرب تاني.", Toast.LENGTH_LONG).show()
                    !newer(tag, cur) -> Toast.makeText(act, "إنت على آخر نسخة ($cur)", Toast.LENGTH_LONG).show()
                    else -> AlertDialog.Builder(act).setTitle("تحديث جديد: $tag")
                        .setMessage("النسخة الحالية: $cur\n" + notes.take(400))
                        .setPositiveButton("تحميل التحديث") { _, _ -> open(act, if (apk.isEmpty()) PAGE else apk) }
                        .setNeutralButton("صفحة الإصدار") { _, _ -> open(act, PAGE) }
                        .setNegativeButton("لاحقاً", null).show()
                }
            }
        }.start()
    }
}
