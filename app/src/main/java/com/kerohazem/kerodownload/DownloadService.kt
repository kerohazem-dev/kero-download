package com.kerohazem.kerodownload

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import java.io.File
import java.util.concurrent.Executors

class DownloadService : Service() {
    private val pool = Executors.newFixedThreadPool(2)
    private val nm by lazy { getSystemService(NOTIFICATION_SERVICE) as NotificationManager }
    private var lastNotify = 0L

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel("dl", "التحميلات", NotificationManager.IMPORTANCE_LOW))
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = buildNotif("Kero Download", "جاري التحميل...", -1)
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(1, n)
        val id = intent?.getStringExtra("id")
        val job = Store.jobs.firstOrNull { it.id == id }
        if (job != null && job.status != "running") {
            job.cancel = false; job.status = "queued"; job.error = null
            Store.save()
            pool.execute { run(job) }
        }
        return START_NOT_STICKY
    }

    private fun buildNotif(title: String, text: String, pct: Int): Notification {
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).putExtra("tab", 2),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "dl") else Notification.Builder(this)
        b.setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle(title).setContentText(text)
            .setContentIntent(pi).setOngoing(true).setOnlyAlertOnce(true)
        if (pct >= 0) b.setProgress(100, pct, false)
        return b.build()
    }

    private fun refreshNotif() {
        val now = System.currentTimeMillis()
        if (now - lastNotify < 800) return
        lastNotify = now
        val active = Store.jobs.filter { it.status == "running" }
        if (active.isEmpty()) return
        val j = active.first()
        val pct = if (j.total > 0) (j.done * 100 / j.total).toInt().coerceIn(0, 100) else -1
        nm.notify(1, buildNotif(j.title, "${active.size} تحميل شغال", pct))
    }

    private fun run(job: Job) {
        job.status = "running"
        val dir = File(cacheDir, "dl").apply { mkdirs() }
        val parts = job.urls.indices.map { File(dir, "${job.id}_$it.part") }
        try {
            val totals = LongArray(job.urls.size)
            job.done = parts.sumOf { if (it.exists()) it.length() else 0L }
            var idx = 0
            for (i in job.urls.indices) {
                idx = i
                Engine.download(job, job.urls[i], parts[i],
                    { d -> job.done = (job.done + d).coerceAtLeast(0); refreshNotif() },
                    { t -> totals[i] = t; job.total = totals.sum() })
            }
            if (job.cancel) throw Cancelled()
            job.status = "running"
            val out: File
            if (parts.size == 2) {
                val webm = job.ext == "webm"
                out = File(dir, "${job.id}.${job.ext}")
                var ok = false
                try { ok = Muxer.mux(parts[0], parts[1], out, webm) } catch (e: Exception) { ok = false; try { out.delete() } catch (_: Exception) {} }
                if (!ok) {
                    // merge failed: keep the video file so the download never fails outright
                    val raw = File(dir, "${job.id}.v.${job.ext}")
                    if (!out.exists() || out.length() < 1000) { parts[0].copyTo(raw, true); raw.copyTo(out, true); raw.delete() }
                }
                parts.forEach { it.delete() }
            } else out = parts[0]
            job.savedUri = Saver.save(this, out, job.title, job.ext)
            job.done = job.total.coerceAtLeast(job.done)
            job.status = "done"
        } catch (c: Cancelled) {
            if (job.deleteRequested) { parts.forEach { it.delete() }; Store.jobs.remove(job) }
            else job.status = "paused"
        } catch (e: Exception) {
            job.status = "error"; job.error = e.message ?: e.javaClass.simpleName
        }
        Store.save()
        if (Store.jobs.none { it.status == "running" || it.status == "queued" }) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            val done = Store.jobs.count { it.status == "done" }
            val nb = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "dl") else Notification.Builder(this)
            nm.notify(2, nb.setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle("Kero Download")
                .setContentText("خلص التحميل (${done} ملف)").setAutoCancel(true).build())
            stopSelf()
        }
    }

    companion object {
        fun start(ctx: Context, job: Job) {
            val i = Intent(ctx, DownloadService::class.java).putExtra("id", job.id)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }
    }
}
