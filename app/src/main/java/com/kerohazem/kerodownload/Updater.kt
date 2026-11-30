package com.kerohazem.kerodownload

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Manual update check against the public GitHub releases. No server, no secrets. */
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
                        .setPositiveButton("تحميل وتثبيت") { _, _ -> if (apk.isEmpty()) openPage(act) else download(act, apk, tag) }
                        .setNeutralButton("صفحة الإصدار") { _, _ -> openPage(act) }
                        .setNegativeButton("لاحقاً", null).show()
                }
            }
        }.start()
    }

    private fun openPage(act: Activity) {
        try { act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PAGE))) } catch (_: Exception) {}
    }

    private fun download(act: Activity, url: String, tag: String) {
        try {
            if (Build.VERSION.SDK_INT >= 26 && !act.packageManager.canRequestPackageInstalls()) {
                Toast.makeText(act, "اسمح للتطبيق بتثبيت التحديثات ثم اضغط تحديث تاني", Toast.LENGTH_LONG).show()
                act.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + act.packageName)))
                return
            }
            val dm = act.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val req = DownloadManager.Request(Uri.parse(url)).setTitle("Kero Download $tag")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(act, Environment.DIRECTORY_DOWNLOADS, "KeroDownload-update.apk")
            val id = dm.enqueue(req)
            val app = act.applicationContext
            val rc = object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    if (i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) != id) return
                    try { app.unregisterReceiver(this) } catch (_: Exception) {}
                    val u = dm.getUriForDownloadedFile(id)
                    if (u == null) { Toast.makeText(app, "فشل تحميل التحديث", Toast.LENGTH_LONG).show(); return }
                    try {
                        app.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    } catch (_: Exception) {
                        Toast.makeText(app, "افتح الملف من إشعار التحميل لتثبيته", Toast.LENGTH_LONG).show()
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(rc, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), Context.RECEIVER_EXPORTED)
            else app.registerReceiver(rc, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE))
            Toast.makeText(act, "بدأ تحميل التحديث، هيفتح التثبيت أول ما يخلص", Toast.LENGTH_LONG).show()
        } catch (_: Exception) { openPage(act) }
    }
}
