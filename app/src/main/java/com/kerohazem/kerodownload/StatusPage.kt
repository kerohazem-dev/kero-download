package com.kerohazem.kerodownload

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.widget.*
import java.io.File
import java.io.InputStream

/**
 * "حالات الواتس" tab. No broad storage permission:
 * Android 11+ reads the WhatsApp .Statuses folder through a one-time folder grant (system folder picker),
 * Android 10 and below read it directly (asks for the normal read permission only then).
 * Saving goes through MediaStore into Downloads, which needs no permission on Android 10+.
 */
class StatusPage(private val act: Activity) : LinearLayout(act) {
    companion object { const val REQ_TREE = 7701; const val REQ_READ = 7702 }

    class Item(val name: String, val size: Long, val time: Long, val isVideo: Boolean, val uri: Uri?, val file: File?)

    private val TXT = Color.WHITE; private val SUB = Color.parseColor("#9AA3C7"); private val CARD = Color.parseColor("#1A2040")
    private val ACCENT = Color.parseColor("#FF7A18")
    private val ui = Handler(Looper.getMainLooper())
    private val cache = LruCache<String, Bitmap>(60)
    private val body = LinearLayout(act).apply { orientation = VERTICAL }
    private var showVideos = true
    private val VID = setOf("mp4", "3gp", "mkv", "webm")
    private val IMG = setOf("jpg", "jpeg", "png", "webp", "gif")
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun bg(c: Int, r: Int) = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }
    private fun saved(): MutableSet<String> = Store.prefs().getStringSet("savedStatuses", emptySet())!!.toMutableSet()
    private fun trees(): MutableSet<String> = Store.prefs().getStringSet("waTrees", emptySet())!!.toMutableSet()

    init {
        orientation = VERTICAL; setPadding(dp(14), dp(14), dp(14), 0)
        addView(TextView(act).apply { text = "حالات الواتس"; setTextColor(TXT); textSize = 22f; setTypeface(null, android.graphics.Typeface.BOLD) })
        addView(TextView(act).apply { text = "افتح الحالة في واتساب لحد ما تحمل، وبعدين اختارها من هنا واحفظها."; setTextColor(SUB); textSize = 12f; setPadding(0, dp(4), 0, dp(8)) })
        val sv = ScrollView(act); sv.addView(body)
        addView(sv, LayoutParams(-1, 0, 1f))
    }

    // ---------- finding the files ----------
    private fun query(tree: Uri, docId: String): List<Array<String?>> {
        val out = ArrayList<Array<String?>>()
        val u = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        act.contentResolver.query(u, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)?.use { c ->
            while (c.moveToNext()) out.add(arrayOf(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4)))
        }
        return out
    }

    private fun collect(tree: Uri, docId: String, into: MutableList<Item>) {
        for (r in query(tree, docId)) {
            val name = r[1] ?: continue
            if (r[2] == DocumentsContract.Document.MIME_TYPE_DIR) continue
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext !in VID && ext !in IMG) continue
            val size = r[3]?.toLongOrNull() ?: 0L
            if (size <= 0) continue
            into.add(Item(name, size, r[4]?.toLongOrNull() ?: 0L, ext in VID, DocumentsContract.buildDocumentUriUsingTree(tree, r[0]!!), null))
        }
    }

    private fun walk(tree: Uri, docId: String, depth: Int, into: MutableList<Item>) {
        val keep = setOf("Media", "WhatsApp", "WhatsApp Business", "com.whatsapp", "com.whatsapp.w4b", "media")
        for (r in query(tree, docId)) {
            if (r[2] != DocumentsContract.Document.MIME_TYPE_DIR) continue
            val n = r[1] ?: continue
            if (n == ".Statuses") collect(tree, r[0]!!, into)
            else if (depth < 5 && n in keep) walk(tree, r[0]!!, depth + 1, into)
        }
    }

    private fun load(): List<Item> {
        val items = ArrayList<Item>()
        if (Build.VERSION.SDK_INT >= 30) {
            for (t in trees()) {
                try {
                    val tree = Uri.parse(t); val root = DocumentsContract.getTreeDocumentId(tree)
                    if (root.endsWith(".Statuses")) collect(tree, root, items) else walk(tree, root, 0, items)
                } catch (_: Exception) {}
            }
        } else {
            for (f in try { StatusFiles.list() } catch (_: Exception) { emptyList() })
                items.add(Item(f.name, f.length(), f.lastModified(), f.extension.lowercase() in VID, null, f))
        }
        return items.distinctBy { it.name }.sortedByDescending { it.time }
    }

    // ---------- UI ----------
    private fun pickFolder(business: Boolean) {
        val pkg = if (business) "com.whatsapp.w4b/WhatsApp Business" else "com.whatsapp/WhatsApp"
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        try { i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri.parse("content://com.android.externalstorage.documents/document/primary%3AAndroid%2Fmedia%2F" + Uri.encode(pkg + "/Media/.Statuses"))) } catch (_: Exception) {}
        act.startActivityForResult(i, REQ_TREE)
    }

    fun onTree(res: Int, data: Intent?) {
        val u = data?.data
        if (res != Activity.RESULT_OK || u == null) return
        try { act.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
        val t = trees(); t.add(u.toString()); Store.prefs().edit().putStringSet("waTrees", t).apply()
        refresh()
    }

    private fun accessCard(msg: String) {
        body.addView(TextView(act).apply { text = msg; setTextColor(TXT); textSize = 14f; background = bg(CARD, 14); setPadding(dp(14), dp(14), dp(14), dp(14)) })
        fun b(label: String, filled: Boolean, click: () -> Unit) = TextView(act).apply {
            text = label; gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 15f; setTypeface(null, android.graphics.Typeface.BOLD)
            background = bg(if (filled) ACCENT else CARD, 12); setPadding(0, dp(12), 0, dp(12)); setOnClickListener { click() }
        }
        body.addView(b("اختار فولدر حالات واتساب", true) { pickFolder(false) }, LayoutParams(-1, -2).apply { topMargin = dp(10) })
        body.addView(b("واتساب بيزنس", false) { pickFolder(true) }, LayoutParams(-1, -2).apply { topMargin = dp(8) })
    }

    fun refresh() {
        body.removeAllViews()
        if (Build.VERSION.SDK_INT < 30 && Build.VERSION.SDK_INT >= 23 && act.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            act.requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), REQ_READ); return
        }
        if (Build.VERSION.SDK_INT >= 30 && trees().isEmpty()) {
            accessCard("مرة واحدة بس: اضغط الزر، وهيفتحلك مختار الملفات على فولدر حالات واتساب. اضغط \"استخدام هذا المجلد\" وبعدين \"السماح\". كده التطبيق بيشوف الحالات بس، من غير أي صلاحية ملفات عامة.")
            return
        }
        val all = load()
        val vids = all.filter { it.isVideo }; val pics = all.filter { !it.isVideo }
        val bar = LinearLayout(act).apply { orientation = HORIZONTAL; setPadding(0, 0, 0, dp(8)) }
        fun seg(label: String, on: Boolean, click: () -> Unit) = TextView(act).apply {
            text = label; gravity = Gravity.CENTER; textSize = 15f; setTextColor(if (on) Color.WHITE else SUB); setTypeface(null, android.graphics.Typeface.BOLD)
            background = bg(if (on) ACCENT else CARD, 12); setPadding(0, dp(11), 0, dp(11)); setOnClickListener { click() }
        }
        bar.addView(seg("🎬 فيديوهات (${vids.size})", showVideos) { showVideos = true; refresh() }, LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        bar.addView(seg("🖼 صور (${pics.size})", !showVideos) { showVideos = false; refresh() }, LayoutParams(0, -2, 1f))
        body.addView(bar)
        val list = if (showVideos) vids else pics
        if (all.isEmpty()) {
            body.addView(TextView(act).apply { text = "مفيش حالات لسه. افتح حالات واتساب (استنى كل حالة تحمل) وارجع هنا، أو اختار الفولدر تاني لو غلط."; setTextColor(SUB); textSize = 14f; setPadding(0, dp(30), 0, dp(10)); gravity = Gravity.CENTER })
            if (Build.VERSION.SDK_INT >= 30) accessCard("تغيير الفولدر:")
        } else if (list.isEmpty()) {
            body.addView(TextView(act).apply { text = if (showVideos) "مفيش فيديوهات" else "مفيش صور"; setTextColor(SUB); setPadding(0, dp(30), 0, 0); gravity = Gravity.CENTER })
        } else {
            body.addView(TextView(act).apply {
                text = "حفظ الكل (${list.size})"; gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 14f
                background = bg(CARD, 12); setPadding(0, dp(11), 0, dp(11)); setOnClickListener { saveAll(list) }
            }, LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            val done = saved()
            list.chunked(3).forEach { row ->
                val r = LinearLayout(act).apply { orientation = HORIZONTAL }
                row.forEach { f -> r.addView(cell(f, f.name in done), LayoutParams(0, dp(170), 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }) }
                repeat(3 - row.size) { r.addView(View(act), LayoutParams(0, dp(170), 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }) }
                body.addView(r)
            }
        }
        body.addView(View(act), LayoutParams(-1, dp(16)))
    }

    private fun input(i: Item): InputStream = i.file?.inputStream() ?: act.contentResolver.openInputStream(i.uri!!)!!

    private fun cell(f: Item, done: Boolean): View {
        val fl = FrameLayout(act).apply { background = bg(Color.BLACK, 10); clipToOutline = true }
        val img = ImageView(act).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        fl.addView(img, FrameLayout.LayoutParams(-1, -1))
        if (f.isVideo) fl.addView(TextView(act).apply { text = "▶"; setTextColor(Color.WHITE); textSize = 22f; gravity = Gravity.CENTER; setShadowLayer(6f, 0f, 0f, Color.BLACK) }, FrameLayout.LayoutParams(-1, -1))
        val btn = TextView(act).apply {
            text = if (done) "✅ اتحفظت" else "حفظ"; gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 13f; setTypeface(null, android.graphics.Typeface.BOLD)
            setBackgroundColor(if (done) Color.parseColor("#CC1E7B46") else Color.parseColor("#E6FF7A18")); setPadding(0, dp(9), 0, dp(9))
            setOnClickListener { saveOne(f, this) }
        }
        fl.addView(btn, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        fl.setOnClickListener { preview(f) }
        val key = f.name
        val c = cache.get(key)
        if (c != null) img.setImageBitmap(c) else Thread {
            val bmp: Bitmap? = try {
                if (f.isVideo) MediaMetadataRetriever().let { r -> try { if (f.file != null) r.setDataSource(f.file.absolutePath) else r.setDataSource(act, f.uri!!); r.getFrameAtTime(0) } finally { r.release() } }
                else input(f).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 4 }) }
            } catch (_: Throwable) { null }
            if (bmp != null) { cache.put(key, bmp); ui.post { img.setImageBitmap(bmp) } }
        }.start()
        return fl
    }

    private fun preview(f: Item) {
        if (f.isVideo) act.startActivity(Intent(act, PlayerActivity::class.java).setData(f.uri ?: Uri.fromFile(f.file)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        else {
            val bmp = try { input(f).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 }) } } catch (_: Throwable) { null } ?: return
            val iv = ImageView(act).apply { setImageBitmap(bmp); adjustViewBounds = true }
            AlertDialog.Builder(act).setView(iv).setPositiveButton("حفظ") { _, _ -> saveOne(f, null) }.setNegativeButton("إغلاق", null).show()
        }
    }

    /** true = saved now, false = it was already saved before (no duplicate). */
    private fun copyOut(f: Item): Boolean {
        if (f.name in saved()) return false
        val ext = f.name.substringAfterLast('.', "mp4").lowercase()
        val tmp = File(act.cacheDir, "st_${System.nanoTime()}.$ext")
        input(f).use { i -> tmp.outputStream().use { i.copyTo(it, 256 * 1024) } }
        Saver.save(act, tmp, "WhatsApp Status " + java.text.SimpleDateFormat("MMdd_HHmmss", java.util.Locale.US).format(java.util.Date(f.time)) + "_" + (f.name.hashCode() and 0xfff), ext)
        val s = saved(); s.add(f.name); Store.prefs().edit().putStringSet("savedStatuses", s).apply()
        return true
    }

    private fun saveOne(f: Item, b: TextView?) {
        b?.text = "…"
        Thread {
            val msg = try { if (copyOut(f)) "اتحفظت في Downloads/Kero Download ✅" else "اتحفظت قبل كده ✅" } catch (e: Exception) { "فشل الحفظ: " + (e.message ?: e.javaClass.simpleName) }
            ui.post { Toast.makeText(act, msg, Toast.LENGTH_SHORT).show(); b?.text = if (msg.startsWith("اتحفظت")) "✅ اتحفظت" else "حفظ" }
        }.start()
    }

    private fun saveAll(list: List<Item>) {
        Toast.makeText(act, "جاري حفظ ${list.size}…", Toast.LENGTH_SHORT).show()
        Thread {
            var ok = 0
            list.forEach { try { if (copyOut(it)) ok++ } catch (_: Exception) {} }
            ui.post { Toast.makeText(act, "اتحفظ $ok جديد (والباقي كان محفوظ قبل كده) ✅", Toast.LENGTH_LONG).show(); refresh() }
        }.start()
    }
}
