package com.kerohazem.kerodownload

import android.os.FileObserver
import java.io.File

/**
 * Tracks which cached status WhatsApp is READING right now. Pre-cached neighbours are only written,
 * the one being shown gets opened/read, so the most recent read event identifies the open status.
 * Runs fully on the device and only sees file names, never contents.
 */
object StatusWatcher {
    private val observers = HashMap<String, FileObserver>()
    private val lastRead = HashMap<String, Long>()
    @Volatile var ignoreUntil = 0L
    @Volatile var paused = false

    @Suppress("DEPRECATION")
    @Synchronized fun ensure() {
        for (d in StatusFiles.dirs()) {
            val p = d.absolutePath
            if (observers.containsKey(p) || !d.isDirectory) continue
            val o = object : FileObserver(p, ACCESS or OPEN or CLOSE_NOWRITE) {
                override fun onEvent(event: Int, path: String?) {
                    if (path == null || paused || System.currentTimeMillis() < ignoreUntil) return
                    synchronized(this@StatusWatcher) { lastRead[File(p, path).absolutePath] = System.currentTimeMillis() }
                }
            }
            try { o.startWatching(); observers[p] = o } catch (_: Throwable) {}
        }
    }

    @Synchronized fun stop() { observers.values.forEach { try { it.stopWatching() } catch (_: Throwable) {} }; observers.clear() }

    /** The file read most recently within maxAgeMs, if any and it still exists. */
    @Synchronized fun current(maxAgeMs: Long): File? {
        val now = System.currentTimeMillis()
        return lastRead.entries.filter { now - it.value <= maxAgeMs }.sortedByDescending { it.value }
            .map { File(it.key) }.firstOrNull { it.isFile && it.length() > 0 }
    }
}
