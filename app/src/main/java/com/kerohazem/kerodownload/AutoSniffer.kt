package com.kerohazem.kerodownload

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import org.json.JSONArray

/**
 * Opens a link in an invisible WebView, auto-plays the video (muted) and collects the media
 * requests the page makes. This is how a shared link gets its quality list without the user
 * browsing and pressing play first.
 */
class AutoSniffer(private val act: Activity, private val url: String, private val done: (List<String>, String?) -> Unit) {
    private val found = LinkedHashSet<String>()
    private val ui = Handler(Looper.getMainLooper())
    private var finished = false
    private var firstAt = 0L
    private val startAt = System.currentTimeMillis()
    private var title: String? = null
    private lateinit var wv: WebView
    private val holder = object : FrameLayout(act) {
        override fun dispatchTouchEvent(e: MotionEvent?) = false
    }

    fun start() {
        wv = WebView(act)
        wv.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true; mediaPlaybackRequiresUserGesture = false
            mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
                val u = r.url.toString()
                if (MainActivity.MEDIA.containsMatchIn(u)) ui.post { add(u) }
                return null
            }
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = !r.url.scheme.orEmpty().startsWith("http")
        }
        holder.alpha = 0f
        holder.addView(wv, FrameLayout.LayoutParams(360, 640))
        (act.window.decorView as ViewGroup).addView(holder, FrameLayout.LayoutParams(360, 640))
        wv.loadUrl(url)
        ui.postDelayed(poll, 1500)
    }

    private fun add(u: String) { if (found.add(u) && firstAt == 0L) firstAt = System.currentTimeMillis() }

    private val poll = object : Runnable {
        override fun run() {
            if (finished) return
            try {
                wv.evaluateJavascript(JS) { res ->
                    try {
                        if (res != null && res != "null") {
                            val s = org.json.JSONTokener(res).nextValue() as String
                            val a = JSONArray(s)
                            a.optString(0).takeIf { it.isNotBlank() }?.let { title = it }
                            val l = a.getJSONArray(1)
                            for (i in 0 until l.length()) { val u = l.getString(i); if (u.startsWith("http")) add(u) }
                        }
                    } catch (_: Exception) {}
                }
            } catch (_: Exception) {}
            val now = System.currentTimeMillis()
            if ((firstAt != 0L && now - firstAt > 2500) || now - startAt > 15000) finish() else ui.postDelayed(this, 800)
        }
    }

    fun finish() {
        if (finished) return
        finished = true
        ui.removeCallbacks(poll)
        try { (holder.parent as? ViewGroup)?.removeView(holder); wv.stopLoading(); wv.destroy() } catch (_: Exception) {}
        done(found.toList(), title)
    }

    fun cancel() {
        if (finished) return
        finished = true
        ui.removeCallbacks(poll)
        try { (holder.parent as? ViewGroup)?.removeView(holder); wv.stopLoading(); wv.destroy() } catch (_: Exception) {}
    }

    companion object {
        const val JS = "(function(){document.querySelectorAll('video').forEach(function(v){try{v.muted=true;v.play()}catch(e){}});" +
            "var b=document.querySelector('[aria-label=\"Play\"]');if(b)try{b.click()}catch(e){};" +
            "var o=[];document.querySelectorAll('video,audio,source').forEach(function(e){var s=e.currentSrc||e.src;if(s&&s.indexOf('http')==0)o.push(s)});" +
            "document.querySelectorAll('meta[property=\"og:video\"],meta[property=\"og:video:secure_url\"]').forEach(function(m){if(m.content)o.push(m.content)});" +
            "return JSON.stringify([document.title,o])})()"
    }
}
