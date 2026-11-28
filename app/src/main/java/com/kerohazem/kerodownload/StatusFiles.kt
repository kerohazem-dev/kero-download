package com.kerohazem.kerodownload

import android.os.Environment
import java.io.File

object StatusFiles {
    private val EXT = setOf("mp4", "jpg", "jpeg", "png", "webp", "gif", "3gp")
    fun dirs(): List<File> {
        val roots = linkedSetOf(Environment.getExternalStorageDirectory(), File("/storage/emulated/0"), File("/sdcard"))
        val rel = listOf(
            "Android/media/com.whatsapp/WhatsApp/Media/.Statuses", "WhatsApp/Media/.Statuses",
            "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses", "WhatsApp Business/Media/.Statuses",
            "Android/media/com.whatsapp/WhatsApp/Media/Statuses", "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/.Statuses"
        )
        return roots.flatMap { r -> rel.map { File(r, it) } }.distinctBy { it.absolutePath }
    }
    fun list(): List<File> = dirs().flatMap { it.listFiles()?.toList() ?: emptyList() }
        .filter { it.isFile && it.length() > 0 && it.extension.lowercase() in EXT }
        .distinctBy { it.name + it.length() }.sortedByDescending { it.lastModified() }
}
