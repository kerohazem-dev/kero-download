package com.kerohazem.kerodownload

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

object Saver {
    fun mime(ext: String) = when (ext.lowercase()) {
        "mp4" -> "video/mp4"; "webm" -> "video/webm"; "m4a" -> "audio/mp4"; "mp3" -> "audio/mpeg"
        "ts" -> "video/mp2t"; "ogg", "opus" -> "audio/ogg"; "mkv" -> "video/x-matroska"; "3gp" -> "video/3gpp"
        else -> "application/octet-stream"
    }

    /** Copies a finished temp file into the public Downloads/Kero Download folder. Returns the uri string. */
    fun save(ctx: Context, src: File, name: String, ext: String): String {
        val safe = name.replace(Regex("[\\\\/:*?\"<>|\\n\\r]"), "_").trim().take(80).ifEmpty { "video" }
        val display = "$safe.$ext"
        if (Build.VERSION.SDK_INT >= 29) {
            val cv = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, display)
                put(MediaStore.Downloads.MIME_TYPE, mime(ext))
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Kero Download")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)
                ?: throw RuntimeException("تعذر إنشاء الملف")
            ctx.contentResolver.openOutputStream(uri)!!.use { out -> src.inputStream().use { it.copyTo(out, 256 * 1024) } }
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            ctx.contentResolver.update(uri, done, null, null)
            src.delete()
            return uri.toString()
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Kero Download")
            dir.mkdirs()
            var f = File(dir, display); var i = 1
            while (f.exists()) f = File(dir, "$safe ($i).$ext").also { i++ }
            src.copyTo(f, true); src.delete()
            android.media.MediaScannerConnection.scanFile(ctx, arrayOf(f.absolutePath), null, null)
            return Uri.fromFile(f).toString()
        }
    }
}
