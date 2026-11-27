package com.kerohazem.kerodownload

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList

class Job(
    val id: String,
    var title: String,
    var label: String,
    var kind: String,          // video | audio
    var ext: String,
    var urls: List<String>,    // 1 url, or 2 (video-only + audio) to mux
    var referer: String?,
    var thumb: String?
) {
    var status = "queued"      // queued | running | paused | done | error
    var done = 0L
    var total = 0L
    var error: String? = null
    var savedUri: String? = null
    var createdAt = System.currentTimeMillis()
    @Volatile var cancel = false
    @Volatile var deleteRequested = false

    fun toJson() = JSONObject().apply {
        put("id", id); put("title", title); put("label", label); put("kind", kind); put("ext", ext)
        put("urls", JSONArray(urls)); put("referer", referer ?: ""); put("thumb", thumb ?: "")
        put("status", status); put("done", done); put("total", total); put("error", error ?: "")
        put("savedUri", savedUri ?: ""); put("createdAt", createdAt)
    }

    companion object {
        fun fromJson(o: JSONObject): Job {
            val u = o.getJSONArray("urls")
            val j = Job(o.getString("id"), o.getString("title"), o.getString("label"), o.getString("kind"),
                o.getString("ext"), (0 until u.length()).map { u.getString(it) },
                o.optString("referer").ifEmpty { null }, o.optString("thumb").ifEmpty { null })
            j.status = o.optString("status", "queued")
            if (j.status == "running" || j.status == "queued") j.status = "paused"
            j.done = o.optLong("done"); j.total = o.optLong("total")
            j.error = o.optString("error").ifEmpty { null }
            j.savedUri = o.optString("savedUri").ifEmpty { null }
            j.createdAt = o.optLong("createdAt")
            return j
        }
    }
}

object Store {
    val jobs = CopyOnWriteArrayList<Job>()
    private lateinit var ctx: Context
    private val lock = Any()

    fun init(c: Context) {
        ctx = c.applicationContext
        val s = ctx.getSharedPreferences("kd", 0).getString("jobs", "[]") ?: "[]"
        try {
            val a = JSONArray(s)
            for (i in 0 until a.length()) jobs.add(Job.fromJson(a.getJSONObject(i)))
        } catch (_: Exception) {}
    }

    fun save() = synchronized(lock) {
        val a = JSONArray()
        jobs.forEach { a.put(it.toJson()) }
        ctx.getSharedPreferences("kd", 0).edit().putString("jobs", a.toString()).apply()
    }

    fun prefs() = ctx.getSharedPreferences("kd", 0)
}
