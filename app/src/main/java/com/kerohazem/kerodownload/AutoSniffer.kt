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
            if (url.contains("instagram.com") || url.contains("facebook.com") || url.contains("fb.watch")) { userAgentString = DESKTOP_UA; useWideViewPort = true; loadWithOverviewMode = true }
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
                if (AdBlock.shouldBlock(r.url)) return AdBlock.empty()
                val u = r.url.toString()
                if (MainActivity.MEDIA.containsMatchIn(u)) ui.post { add(u) }
                return null
            }
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = !r.url.scheme.orEmpty().startsWith("http")
        }
        holder.alpha = 0f
        val dm = act.resources.displayMetrics
        holder.addView(wv, FrameLayout.LayoutParams(dm.widthPixels, dm.heightPixels))
        (act.window.decorView as ViewGroup).addView(holder, FrameLayout.LayoutParams(dm.widthPixels, dm.heightPixels))
        wv.loadUrl(url)
        ui.postDelayed(poll, 1500)
    }

    private fun add(u: String) { if (found.add(u) && firstAt == 0L) firstAt = System.currentTimeMillis() }

    private var polls = 0
    private fun tap() {
        try {
            val x = wv.width / 2f; val y = wv.height * 0.4f
            val t = android.os.SystemClock.uptimeMillis()
            val d = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0)
            val u = MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0)
            wv.dispatchTouchEvent(d); wv.dispatchTouchEvent(u); d.recycle(); u.recycle()
        } catch (_: Exception) {}
    }

    private val poll = object : Runnable {
        override fun run() {
            if (finished) return
            polls++
            if (polls == 3 || polls == 6 || polls == 10) tap()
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
            if ((firstAt != 0L && now - firstAt > 2500) || now - startAt > 22000) finish() else ui.postDelayed(this, 800)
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
        const val DESKTOP_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        val JS = """(function(){
document.querySelectorAll('video').forEach(function(v){try{v.muted=true;v.play()}catch(e){}});
var b=document.querySelector('[aria-label="Play"]');if(b)try{b.click()}catch(e){}
var o=[];
function un(s){return s.replace(/\\u0026/g,'&').replace(/\\u002F/g,'/').replace(/\\\//g,'/').replace(/&amp;/g,'&')}
document.querySelectorAll('video,audio,source').forEach(function(e){var s=e.currentSrc||e.src;if(s&&s.indexOf('http')==0)o.push(s)});
document.querySelectorAll('meta[property="og:video"],meta[property="og:video:secure_url"]').forEach(function(m){if(m.content)o.push(m.content)});
var r1=/"(?:video_url|playable_url|playable_url_quality_hd|browser_native_hd_url|browser_native_sd_url|contentUrl|playAddr|downloadAddr|download_url|hd_src|sd_src)"\s*:\s*"(https?:[^"]+)"/g;
var r2=/"video_versions"\s*:\s*\[(.*?)\]/g;
var r3=/"url"\s*:\s*"(https?:[^"]+)"/g;
document.querySelectorAll('script').forEach(function(s){var t=s.textContent||'';if(t.length<200||t.length>6000000)return;var m;
 r1.lastIndex=0;while((m=r1.exec(t)))o.push(un(m[1]));
 var dm=/"video_dash_manifest"\s*:\s*("(?:[^"\\]|\\.)*")/.exec(t);
 if(dm){try{var x2=JSON.parse(dm[1]);var rb=/<BaseURL>([^<]+)<\/BaseURL>/g,q;while((q=rb.exec(x2)))o.push(un(q[1]))}catch(e){}}
 r2.lastIndex=0;while((m=r2.exec(t))){var x;r3.lastIndex=0;while((x=r3.exec(m[1])))o.push(un(x[1]))}});
return JSON.stringify([document.title,o.filter(function(u){return !/\.(jpg|jpeg|png|webp|gif)(\?|$)/i.test(u)})])})()"""

    }
}