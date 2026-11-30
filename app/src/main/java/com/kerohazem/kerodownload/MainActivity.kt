package com.kerohazem.kerodownload

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.widget.Toast
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

class MainActivity : Activity() {
    private val BG = Color.parseColor("#0E1224")
    private val CARD = Color.parseColor("#1A2040")
    private val ACCENT = Color.parseColor("#FF7A18")
    private val TXT = Color.WHITE
    private val SUB = Color.parseColor("#9AA3C7")

    private lateinit var content: FrameLayout
    private lateinit var homeView: View
    private lateinit var browserView: View
    private lateinit var dlView: View
    private lateinit var devView: View
    private lateinit var statusPage: StatusPage
    private lateinit var tabs: List<TextView>
    private var tab = 0

    private lateinit var searchBox: EditText
    private lateinit var resultsList: ListView
    private lateinit var web: WebView

    private val QUALITIES = listOf("تلقائي (YouTube يختار)" to "auto", "144p" to "tiny", "240p" to "small", "360p" to "medium", "480p" to "large", "720p HD" to "hd720", "1080p Full HD" to "hd1080", "1440p" to "hd1440", "2160p 4K" to "hd2160")

    private fun pickQuality() {
        val cur = Store.prefs().getString("ytq", "auto") ?: "auto"
        val names = QUALITIES.map { (n, c) -> (if (c == cur || (cur.isEmpty() && c == "auto")) "● " else "○ ") + n }.toTypedArray()
        AlertDialog.Builder(this).setTitle("جودة تشغيل يوتيوب في المتصفح").setItems(names) { _, i ->
            val c = QUALITIES[i].second
            Store.prefs().edit().putString("ytq", if (c == "auto") "" else c).apply()
            applyQuality(c, true)
        }.show()
    }

    private fun applyQuality(q: String, toast: Boolean) {
        if (!(web.url ?: "").contains("youtube.com")) { if (toast) Toast.makeText(this, "الجودة بتتطبق على فيديوهات يوتيوب في المتصفح. حدد الجودة وافتح فيديو.", Toast.LENGTH_LONG).show(); return }
        val js = "(function(){try{var p=document.getElementById('movie_player')||document.querySelector('.html5-video-player');if(!p)return 'noplayer';" +
            (if (q == "auto") "if(p.setPlaybackQualityRange)p.setPlaybackQualityRange('auto');return 'ok';" else
            "var a=p.getAvailableQualityLevels?p.getAvailableQualityLevels():[];var order=['highres','hd2160','hd1440','hd1080','hd720','large','medium','small','tiny'];var i=order.indexOf('$q');var pick='$q';if(a.length&&a.indexOf(pick)<0){for(var k=i+1;k<order.length;k++){if(a.indexOf(order[k])>=0){pick=order[k];break}}}" +
            "if(p.setPlaybackQualityRange)p.setPlaybackQualityRange(pick,pick);if(p.setPlaybackQuality)p.setPlaybackQuality(pick);return pick;") + "}catch(e){return 'err'}})()"
        web.evaluateJavascript(js) { r ->
            if (toast) Toast.makeText(this, if (r.contains("noplayer")) "افتح فيديو الأول وبعدين اختار الجودة" else if (r.contains("err")) "تعذر ضبط الجودة" else "تم ضبط الجودة", Toast.LENGTH_SHORT).show()
        }
    }
    private lateinit var urlBox: EditText
    private lateinit var progress: ProgressBar
    private lateinit var fab: TextView
    private lateinit var dlList: ListView
    private lateinit var dlEmpty: TextView
    private lateinit var dlAdapter: DlAdapter
    private val sniffed = LinkedHashSet<String>()
    private val ui = Handler(Looper.getMainLooper())
    private var customView: View? = null
    private var customCb: WebChromeClient.CustomViewCallback? = null
    private var lastClip = ""

    private fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()
    private fun bg(c: Int, r: Int = 12) = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = BG; window.navigationBarColor = BG
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }
        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        homeView = buildHome(); browserView = buildBrowser(); dlView = buildDownloads(); devView = buildDev(); statusPage = StatusPage(this)
        content.addView(homeView); content.addView(browserView); content.addView(dlView); content.addView(devView); content.addView(statusPage)
        val nav = LinearLayout(this).apply { setBackgroundColor(CARD); orientation = LinearLayout.HORIZONTAL }
        val names = listOf("الرئيسية", "المتصفح", "التحميلات", "حالات الواتس", "المطور")
        tabs = names.mapIndexed { i, n ->
            TextView(this).apply {
                text = n; gravity = Gravity.CENTER; textSize = 12f; setPadding(0, dp(14), 0, dp(14))
                setOnClickListener { showTab(i) }
            }.also { nav.addView(it, LinearLayout.LayoutParams(0, -2, 1f)) }
        }
        root.addView(nav, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
        if (Build.VERSION.SDK_INT < 29) requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 2)
        showTab(intent.getIntExtra("tab", 0))
        handleIntent(intent)
        ui.post(ticker)
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i); setIntent(i)
        if (i.hasExtra("tab")) showTab(i.getIntExtra("tab", 0))
        handleIntent(i)
    }

    private fun handleIntent(i: Intent) {
        if (i.action == Intent.ACTION_SEND) {
            val t = i.getStringExtra(Intent.EXTRA_TEXT) ?: return
            val u = Regex("https?://\\S+").find(t)?.value ?: return
            i.action = null
            if (i.getBooleanExtra("browse", false)) { i.removeExtra("browse"); loadUrl(u); showTab(1) } else open(u)
        }
    }

    override fun onWindowFocusChanged(has: Boolean) {
        super.onWindowFocusChanged(has)
        if (!has) return
        try {
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            val t = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() ?: return
            val u = Regex("^https?://\\S+$").find(t.trim())?.value ?: return
            if (u == lastClip || u == Store.prefs().getString("lastClip", "")) return
            lastClip = u; Store.prefs().edit().putString("lastClip", u).apply()
            AlertDialog.Builder(this).setTitle("لينك منسوخ").setMessage(u.take(120))
                .setPositiveButton("تحميل") { _, _ -> open(u) }.setNegativeButton("لا", null).show()
        } catch (_: Exception) {}
    }

    override fun onActivityResult(rc: Int, res: Int, data: Intent?) {
        super.onActivityResult(rc, res, data)
        if (rc == StatusPage.REQ_TREE) statusPage.onTree(res, data)
    }
    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r)
        if (rc == StatusPage.REQ_READ && tab == 3) statusPage.refresh()
    }

    private fun showTab(i: Int) {
        tab = i
        homeView.visibility = if (i == 0) View.VISIBLE else View.GONE
        browserView.visibility = if (i == 1) View.VISIBLE else View.GONE
        dlView.visibility = if (i == 2) View.VISIBLE else View.GONE
        statusPage.visibility = if (i == 3) View.VISIBLE else View.GONE
        devView.visibility = if (i == 4) View.VISIBLE else View.GONE
        if (i == 3) statusPage.refresh()
        tabs.forEachIndexed { k, t -> t.setTextColor(if (k == i) ACCENT else SUB) }
    }

    /** A pasted or shared link: show the quality list, or open it in the browser if nothing is detected. */
    private fun open(u: String) {
        // Same flow as sharing a link to the app: the bottom sheet with the quality list.
        startActivity(Intent(this, ShareActivity::class.java).putExtra(Intent.EXTRA_TEXT, u))
    }

    private fun loadUrl(u: String) {
        val full = if (u.startsWith("http")) u else "https://$u"
        urlBox.setText(full); web.loadUrl(full)
    }

    // ---------------- Home ----------------
    private fun buildHome(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(18), dp(14), dp(8)) }
        col.addView(TextView(this).apply { text = "Kero Download"; setTextColor(ACCENT); textSize = 24f; setTypeface(null, android.graphics.Typeface.BOLD) })
        col.addView(TextView(this).apply { text = "حمّل فيديو وصوت من أي موقع"; setTextColor(SUB); textSize = 13f; setPadding(0, 0, 0, dp(10)) })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = bg(CARD, 24); setPadding(dp(14), 0, dp(6), 0) }
        searchBox = EditText(this).apply {
            hint = "ابحث أو الصق لينك"; setHintTextColor(SUB); setTextColor(TXT); background = null
            maxLines = 1; inputType = android.text.InputType.TYPE_CLASS_TEXT; imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, _, _ -> go(); true }
        }
        row.addView(searchBox, LinearLayout.LayoutParams(0, dp(48), 1f))
        row.addView(TextView(this).apply { text = "⌕"; textSize = 24f; setTextColor(ACCENT); setPadding(dp(12), 0, dp(12), 0); setOnClickListener { go() } })
        col.addView(row, LinearLayout.LayoutParams(-1, -2))

        val sites = listOf(
            "YouTube" to "https://m.youtube.com", "Facebook" to "https://m.facebook.com", "Instagram" to "https://www.instagram.com",
            "TikTok" to "https://www.tiktok.com", "X" to "https://x.com", "Vimeo" to "https://vimeo.com",
            "Dailymotion" to "https://www.dailymotion.com", "SoundCloud" to "https://m.soundcloud.com", "Bandcamp" to "https://bandcamp.com"
        )
        val colors = listOf("#E62117", "#1877F2", "#C13584", "#111111", "#222222", "#1AB7EA", "#0066DC", "#FF5500", "#1DA0C3")
        val grid = GridLayout(this).apply { columnCount = 3; setPadding(0, dp(14), 0, dp(6)) }
        sites.forEachIndexed { i, (n, u) ->
            val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(4), dp(6), dp(4), dp(6)) }
            cell.addView(TextView(this).apply {
                text = n.take(1); gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 22f; setTypeface(null, android.graphics.Typeface.BOLD)
                background = bg(Color.parseColor(colors[i]), 18)
            }, LinearLayout.LayoutParams(dp(56), dp(56)))
            cell.addView(TextView(this).apply { text = n; setTextColor(TXT); textSize = 12f; gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0) })
            cell.setOnClickListener { loadUrl(u); showTab(1) }
            val lp = GridLayout.LayoutParams().apply { width = resources.displayMetrics.widthPixels / 3 - dp(10); height = -2 }
            grid.addView(cell, lp)
        }
        col.addView(grid)
        col.addView(TextView(this).apply {
            text = "💬  حالات واتساب"; setTextColor(TXT); textSize = 14f; background = bg(CARD, 16); setPadding(dp(16), dp(14), dp(16), dp(14))
            setOnClickListener { showTab(3) }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(4) })
        resultsList = ListView(this).apply { divider = null; dividerHeight = dp(8) }
        col.addView(resultsList, LinearLayout.LayoutParams(-1, 0, 1f))
        col.addView(TextView(this).apply {
            text = "creat by KeRo Hazem"; setTextColor(ACCENT); alpha = 0.7f; textSize = 12f; gravity = Gravity.CENTER
            letterSpacing = 0.08f; setPadding(0, dp(8), 0, dp(6))
        }, LinearLayout.LayoutParams(-1, -2))
        return col
    }

    private fun buildDev(): View {
        val sv = android.widget.ScrollView(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(18), dp(22), dp(18), dp(24)) }
        col.addView(TextView(this).apply { text = "معلومات المطور"; setTextColor(TXT); textSize = 22f; setTypeface(null, android.graphics.Typeface.BOLD); gravity = Gravity.CENTER })
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; background = bg(CARD, 20); setPadding(dp(18), dp(18), dp(18), dp(18)) }
        card.addView(ImageView(this).apply { try { setImageBitmap(android.graphics.BitmapFactory.decodeStream(assets.open("ic_launcher_src.png"))) } catch (_: Exception) {} }, LinearLayout.LayoutParams(dp(72), dp(72)))
        card.addView(TextView(this).apply { text = "Kero Download"; setTextColor(ACCENT); textSize = 20f; setTypeface(null, android.graphics.Typeface.BOLD); setPadding(0, dp(8), 0, 0) })
        card.addView(TextView(this).apply { text = "creat by KeRo Hazem"; setTextColor(TXT); textSize = 16f; setPadding(0, dp(4), 0, dp(2)); letterSpacing = 0.05f })
        card.addView(TextView(this).apply { text = "النسخة " + (try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Exception) { "" }); setTextColor(SUB); textSize = 12f })
        card.addView(TextView(this).apply {
            text = "صفحة الإصدارات (تحديث يدوي)"; setTextColor(Color.parseColor("#2A1A00")); textSize = 15f; gravity = Gravity.CENTER; setTypeface(null, android.graphics.Typeface.BOLD)
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.parseColor("#FFB020"), Color.parseColor("#FF7A18"))).apply { cornerRadius = dp(22).toFloat() }
            setPadding(dp(24), dp(10), dp(24), dp(10))
            setOnClickListener { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/kerohazem-dev/kero-download/releases/latest"))) } catch (_: Exception) {} }
        }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(12); gravity = Gravity.CENTER_HORIZONTAL })
        col.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })

        val sup = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; background = bg(CARD, 20); setPadding(dp(18), dp(18), dp(18), dp(18)) }
        sup.addView(TextView(this).apply { text = "ادعم المطور"; setTextColor(TXT); textSize = 18f; setTypeface(null, android.graphics.Typeface.BOLD) })
        sup.addView(TextView(this).apply { text = "لو التطبيق عجبك تقدر تدعمه عن طريق InstaPay"; setTextColor(SUB); textSize = 13f; gravity = Gravity.CENTER; setPadding(0, dp(4), 0, dp(12)) })
        val qrBox = FrameLayout(this).apply { background = bg(Color.WHITE, 16); setPadding(dp(8), dp(8), dp(8), dp(8)) }
        qrBox.addView(ImageView(this).apply {
            adjustViewBounds = true
            try { setImageBitmap(android.graphics.BitmapFactory.decodeStream(assets.open("instapay_qr.jpg"))) } catch (_: Exception) {}
        }, FrameLayout.LayoutParams(-1, -2))
        sup.addView(qrBox, LinearLayout.LayoutParams(dp(250), -2))
        val handle = "kerohaz@instapay"
        sup.addView(TextView(this).apply { text = handle; setTextColor(ACCENT); textSize = 17f; setTypeface(null, android.graphics.Typeface.BOLD); setPadding(0, dp(14), 0, dp(6)); setTextIsSelectable(true) })
        sup.addView(TextView(this).apply {
            text = "نسخ العنوان"; setTextColor(Color.parseColor("#2A1A00")); textSize = 15f; gravity = Gravity.CENTER; setTypeface(null, android.graphics.Typeface.BOLD)
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.parseColor("#FFB020"), Color.parseColor("#FF7A18"))).apply { cornerRadius = dp(22).toFloat() }
            setOnClickListener {
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("instapay", handle))
                Toast.makeText(this@MainActivity, "اتنسخ: $handle", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(dp(180), dp(44)))
        col.addView(sup, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        col.addView(TextView(this).apply { text = "شكرا لاستخدامك التطبيق ❤"; setTextColor(SUB); textSize = 12f; gravity = Gravity.CENTER; setPadding(0, dp(16), 0, 0) })
        sv.addView(col)
        return sv
    }

    private fun go() {
        val q = searchBox.text.toString().trim()
        if (q.isEmpty()) return
        (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(searchBox.windowToken, 0)
        if (Regex("^https?://\\S+$").matches(q)) { open(q); return }
        if (!q.contains(' ') && q.contains('.') && !q.endsWith(".")) { loadUrl(q); showTab(1); return }
        Toast.makeText(this, "جاري البحث...", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val yt = ServiceList.YouTube
                val info = SearchInfo.getInfo(yt, yt.searchQHFactory.fromQuery(q))
                val items = info.relatedItems.filterIsInstance<StreamInfoItem>()
                runOnUiThread { resultsList.adapter = ResultsAdapter(items) }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "فشل البحث: ${e.message}", Toast.LENGTH_LONG).show() }
            }
        }.start()
    }

    inner class ResultsAdapter(private val items: List<StreamInfoItem>) : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(p: Int) = items[p]
        override fun getItemId(p: Int) = p.toLong()
        override fun getView(p: Int, cv: View?, parent: ViewGroup?): View {
            val it = items[p]
            val row = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL; background = bg(CARD); setPadding(dp(8), dp(8), dp(8), dp(8)); gravity = Gravity.CENTER_VERTICAL }
            val iv = ImageView(this@MainActivity).apply { scaleType = ImageView.ScaleType.CENTER_CROP; background = bg(Color.BLACK, 8) }
            Thumbs.load(it.thumbnails.firstOrNull()?.url, iv)
            row.addView(iv, LinearLayout.LayoutParams(dp(110), dp(62)))
            val col = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, 0, 0) }
            col.addView(TextView(this@MainActivity).apply { text = it.name; setTextColor(TXT); textSize = 14f; maxLines = 2 })
            col.addView(TextView(this@MainActivity).apply { text = it.uploaderName ?: ""; setTextColor(SUB); textSize = 12f; maxLines = 1 })
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            row.setOnClickListener { _ -> open(it.url) }
            return row
        }
    }

    // ---------------- Browser ----------------
    private fun buildBrowser(): View {
        val frame = FrameLayout(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(CARD); gravity = Gravity.CENTER_VERTICAL; setPadding(dp(6), dp(4), dp(6), dp(4)) }
        fun btn(t: String, a: () -> Unit) = TextView(this).apply { text = t; textSize = 20f; setTextColor(TXT); setPadding(dp(10), dp(6), dp(10), dp(6)); setOnClickListener { a() } }
        bar.addView(btn("⌂") { showTab(0) })
        bar.addView(btn("‹") { if (web.canGoBack()) web.goBack() })
        urlBox = EditText(this).apply {
            setTextColor(TXT); textSize = 13f; maxLines = 1; background = bg(BG, 18); setPadding(dp(12), 0, dp(12), 0)
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI; imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, _, _ ->
                val t = text.toString().trim()
                if (t.contains(' ') || !t.contains('.')) web.loadUrl("https://www.google.com/search?q=" + Uri.encode(t)) else loadUrl(t); true
            }
        }
        bar.addView(urlBox, LinearLayout.LayoutParams(0, dp(40), 1f))
        bar.addView(btn("⟳") { web.reload() })
        bar.addView(btn("HD") { pickQuality() })
        col.addView(bar, LinearLayout.LayoutParams(-1, -2))
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; visibility = View.GONE }
        col.addView(progress, LinearLayout.LayoutParams(-1, dp(3)))

        web = WebView(this)
        YtAds.install(web)
        web.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true; mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true; useWideViewPort = true; builtInZoomControls = false
            javaScriptCanOpenWindowsAutomatically = false; setSupportMultipleWindows(false)
            mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
                if (AdBlock.block(r.url, r.isForMainFrame)) return AdBlock.empty()
                val u = r.url.toString()
                if (MEDIA.containsMatchIn(u) && !u.contains("googlevideo.com")) ui.post { addSniffed(u) }
                return null
            }
            override fun onPageStarted(v: WebView, url: String, f: android.graphics.Bitmap?) {
                sniffed.clear(); updateFab(); urlBox.setText(url)
                AdBlock.pageHost = android.net.Uri.parse(url).host ?: ""
                v.evaluateJavascript(AdBlock.cosmeticJs(AdBlock.pageHost), null)
                if (!YtAds.docStart) v.evaluateJavascript(YtAds.JS, null)
            }
            override fun doUpdateVisitedHistory(v: WebView, url: String, isReload: Boolean) {
                AdBlock.pageHost = android.net.Uri.parse(url).host ?: ""; urlBox.setText(url); sniffed.clear(); updateFab() }
            override fun onPageFinished(v: WebView, url: String) {
                urlBox.setText(url)
                v.evaluateJavascript(AdBlock.cosmeticJs(android.net.Uri.parse(url).host ?: ""), null)
                v.evaluateJavascript(PAGE_JS) { res -> res?.let { collect(it) } }
                if (!url.contains("youtube.com")) v.evaluateJavascript(VideoQ.JS, null)
                val q = Store.prefs().getString("ytq", "") ?: ""
                if (q.isNotEmpty() && (v.url ?: "").contains("youtube.com")) {
                    v.postDelayed({ applyQuality(q, false) }, 2500)
                    v.postDelayed({ applyQuality(q, false) }, 6000)
                }
            }
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean = !r.url.scheme.orEmpty().startsWith("http") || AdBlock.shouldBlock(r.url)
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView, p: Int) { progress.visibility = if (p < 100) View.VISIBLE else View.GONE; progress.progress = p }
            override fun onShowCustomView(v: View, cb: CustomViewCallback) {
                customView = v; customCb = cb
                (window.decorView as FrameLayout).addView(v, FrameLayout.LayoutParams(-1, -1))
            }
            override fun onHideCustomView() {
                customView?.let { (window.decorView as FrameLayout).removeView(it) }
                customCb?.onCustomViewHidden(); customView = null
            }
        }
        web.setDownloadListener { url, _, _, mime, _ ->
            val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"
            addSniffed(url); Toast.makeText(this, "اتعرف ملف ($ext). اضغط زر التحميل", Toast.LENGTH_SHORT).show()
        }
        col.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        frame.addView(col, FrameLayout.LayoutParams(-1, -1))

        fab = TextView(this).apply {
            text = "⬇"; textSize = 26f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; elevation = dp(8).toFloat()
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#FF9A1F"), Color.parseColor("#E5239D"))).apply { shape = GradientDrawable.OVAL }
            setOnClickListener { chooseFromPage() }
        }
        frame.addView(fab, FrameLayout.LayoutParams(dp(60), dp(60), Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(18), dp(24)) })
        web.loadUrl("https://m.youtube.com")
        return frame
    }

    private fun chooseFromPage() {
        val u = web.url ?: return
        Chooser.open(this, u, sniffed.toList(), web.title)
    }

    private fun addSniffed(u: String) { if (sniffed.add(u)) updateFab() }
    private fun updateFab() { fab.text = if (sniffed.isEmpty()) "⬇" else "⬇${sniffed.size}" ; fab.textSize = if (sniffed.isEmpty()) 26f else 18f }

    private fun collect(json: String) {
        try {
            val a = org.json.JSONArray(if (json.startsWith("\"")) org.json.JSONTokener(json).nextValue() as String else json)
            for (i in 0 until a.length()) { val u = a.getString(i); if (u.startsWith("http")) addSniffed(u) }
        } catch (_: Exception) {}
    }

    // ---------------- Downloads ----------------
    private fun buildDownloads(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(18), dp(14), dp(8)) }
        col.addView(TextView(this).apply { text = "التحميلات"; setTextColor(TXT); textSize = 22f; setTypeface(null, android.graphics.Typeface.BOLD); setPadding(0, 0, 0, dp(10)) })
        dlEmpty = TextView(this).apply { text = "لسه مفيش تحميلات"; setTextColor(SUB); gravity = Gravity.CENTER; setPadding(0, dp(60), 0, 0) }
        col.addView(dlEmpty)
        dlAdapter = DlAdapter()
        dlList = ListView(this).apply { divider = null; dividerHeight = dp(8); adapter = dlAdapter }
        dlList.setOnItemClickListener { _, _, p, _ -> jobMenu(Store.jobs[p]) }
        col.addView(dlList, LinearLayout.LayoutParams(-1, 0, 1f))
        return col
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (tab == 2) { dlAdapter.notifyDataSetChanged(); dlEmpty.visibility = if (Store.jobs.isEmpty()) View.VISIBLE else View.GONE }
            ui.postDelayed(this, 700)
        }
    }

    inner class DlAdapter : BaseAdapter() {
        override fun getCount() = Store.jobs.size
        override fun getItem(p: Int) = Store.jobs[p]
        override fun getItemId(p: Int) = p.toLong()
        override fun getView(p: Int, cv: View?, parent: ViewGroup?): View {
            val j = Store.jobs[p]
            val row = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL; background = bg(CARD); setPadding(dp(8), dp(8), dp(8), dp(8)); gravity = Gravity.CENTER_VERTICAL }
            val iv = ImageView(this@MainActivity).apply { scaleType = ImageView.ScaleType.CENTER_CROP; background = bg(Color.BLACK, 8) }
            Thumbs.load(j.thumb, iv)
            row.addView(iv, LinearLayout.LayoutParams(dp(84), dp(56)))
            val col = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, 0, 0) }
            col.addView(TextView(this@MainActivity).apply { text = j.title; setTextColor(TXT); textSize = 14f; maxLines = 1 })
            val st = when (j.status) {
                "running" -> if (j.total > 0 && j.urls.size == 1 && j.label.startsWith("HLS")) "${j.done}/${j.total} مقطع" else if (j.total > 0) "${fmt(j.done)} / ${fmt(j.total)}" else fmt(j.done)
                "queued" -> "في الانتظار"; "paused" -> "متوقف"; "done" -> "تم ✓"; else -> "فشل: ${j.error ?: ""}"
            }
            col.addView(TextView(this@MainActivity).apply { text = "${j.label.take(40)}  •  $st"; setTextColor(if (j.status == "error") Color.parseColor("#FF6B6B") else SUB); textSize = 11f; maxLines = 2 })
            if (j.status == "running" || j.status == "paused") {
                col.addView(ProgressBar(this@MainActivity, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 1000; progress = if (j.total > 0) (j.done * 1000 / j.total).toInt().coerceIn(0, 1000) else 0
                }, LinearLayout.LayoutParams(-1, dp(6)).apply { topMargin = dp(6) })
            }
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            return row
        }
    }

    private fun fmt(b: Long): String = when {
        b >= 1L shl 30 -> String.format("%.2f GB", b / 1073741824.0)
        b >= 1L shl 20 -> String.format("%.1f MB", b / 1048576.0)
        else -> "${b / 1024} KB"
    }

    private fun jobMenu(j: Job) {
        val items = when (j.status) {
            "done" -> arrayOf("تشغيل", "مشاركة", "حذف من القائمة", "حذف الملف")
            "running", "queued" -> arrayOf("إيقاف مؤقت", "إلغاء وحذف")
            else -> arrayOf("استكمال", "حذف")
        }
        AlertDialog.Builder(this).setTitle(j.title.take(50)).setItems(items) { _, i ->
            when (items[i]) {
                "تشغيل" -> j.savedUri?.let { startActivity(Intent(this, PlayerActivity::class.java).setData(Uri.parse(it))) }
                "مشاركة" -> j.savedUri?.let {
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(Saver.mime(j.ext)).putExtra(Intent.EXTRA_STREAM, Uri.parse(it)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "مشاركة"))
                }
                "حذف من القائمة" -> { Store.jobs.remove(j); Store.save() }
                "حذف الملف" -> {
                    try { j.savedUri?.let { u -> if (u.startsWith("content")) contentResolver.delete(Uri.parse(u), null, null) else java.io.File(Uri.parse(u).path!!).delete() } } catch (_: Exception) {}
                    Store.jobs.remove(j); Store.save()
                }
                "إيقاف مؤقت" -> j.cancel = true
                "إلغاء وحذف" -> { j.deleteRequested = true; j.cancel = true; if (j.status != "running") { Store.jobs.remove(j); Store.save() } }
                "استكمال" -> DownloadService.start(this, j)
                "حذف" -> { Store.jobs.remove(j); Store.save(); java.io.File(cacheDir, "dl").listFiles()?.filter { it.name.startsWith(j.id) }?.forEach { it.delete() } }
            }
        }.show()
    }

    override fun onBackPressed() {
        when {
            customView != null -> web.webChromeClient?.onHideCustomView()
            tab == 1 && web.canGoBack() -> web.goBack()
            tab != 0 -> showTab(0)
            else -> super.onBackPressed()
        }
    }

    override fun onDestroy() { ui.removeCallbacks(ticker); super.onDestroy() }

    companion object {
        val MEDIA = Regex("\\.(mp4|m3u8|webm|mp3|m4a|mov|mkv|3gp)(\\?|#|$)|mime_type=(video|audio)_|/video/tos/|video_dash|/v/t\\d+\\.\\d+-2/.+\\.mp4", RegexOption.IGNORE_CASE)
        const val PAGE_JS = "(function(){var o=[];document.querySelectorAll('video,audio,source').forEach(function(e){var s=e.currentSrc||e.src;if(s&&s.indexOf('http')==0)o.push(s)});return JSON.stringify(o)})()"
    }
}
