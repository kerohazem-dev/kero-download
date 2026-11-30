package com.kerohazem.kerodownload

import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/** Blocks requests to known ad / tracker / popup hosts and hides leftover ad boxes. */
object AdBlock {
    @Volatile var enabled = true
    @Volatile var pageHost: String = ""
    private val big = HashSet<String>(80000)
    private val allow = HashSet<String>()
    private var subs: List<String> = emptyList()
    private var generic: String = "[]"
    private val dom = HashMap<String, ArrayList<String>>()
    @Volatile var loaded = false
    @Volatile var ruleCount = 0

    fun load(ctx: android.content.Context) {
        Thread {
            try {
                fun lines(n: String) = ctx.assets.open(n).bufferedReader().readLines()
                for (l in lines("ab_hosts.txt")) if (l.isNotBlank()) big.add(l.trim())
                for (l in lines("ab_allow.txt")) if (l.isNotBlank()) allow.add(l.trim())
                subs = lines("ab_sub.txt").filter { it.isNotBlank() }
                generic = org.json.JSONArray(lines("ab_css.txt").filter { it.isNotBlank() }).toString()
                for (l in lines("ab_dom.txt")) { val i = l.indexOf('\t'); if (i > 0) dom.getOrPut(l.substring(0, i)) { ArrayList() }.add(l.substring(i + 1)) }
                ruleCount = big.size + subs.size
                loaded = true
            } catch (_: Exception) {}
        }.start()
    }

    private fun suffixIn(h0: String, set: Set<String>): Boolean {
        var h = h0.lowercase()
        while (true) { if (h in set) return true; val i = h.indexOf('.'); if (i < 0) return false; h = h.substring(i + 1) }
    }
    private fun site(h: String): String { val p = h.split('.'); return if (p.size <= 2) h else p.takeLast(2).joinToString(".") }

    /** Request-level decision with page context (call from the WebView request thread). */
    fun block(url: android.net.Uri, isMain: Boolean): Boolean {
        if (!enabled || isMain) return false
        val host = url.host?.lowercase() ?: return false
        val ph = pageHost
        if ((host == "youtube.com" || host.endsWith(".youtube.com")) && ytAdPath.containsMatchIn(url.encodedPath ?: "")) return true
        if (ph.isNotEmpty() && site(host) == site(ph)) return false
        if (suffixIn(host, allow)) return false
        if (blockedHost(host)) return true
        if (loaded) {
            if (suffixIn(host, big)) return true
            val u = (host + (url.encodedPath ?: "") + (url.encodedQuery?.let { "?$it" } ?: "")).lowercase()
            for (p in subs) if (u.contains(p)) return true
        }
        return false
    }

    /** JS that hides ads on [host] (generic + site-specific cosmetic rules). */
    fun cosmeticJs(host: String): String {
        if (!enabled || !loaded) return CSS_JS
        val sp = ArrayList<String>()
        var h = host.lowercase()
        while (true) { dom[h]?.let { sp.addAll(it) }; val i = h.indexOf('.'); if (i < 0) break; h = h.substring(i + 1) }
        val specific = org.json.JSONArray(sp).toString()
        return "(function(){if(window.__kdCos===location.href)return;window.__kdCos=location.href;var st=document.createElement('style');(document.head||document.documentElement).appendChild(st);var sh=st.sheet;" +
            "function ap(a,i){var e=Math.min(a.length,i+600);for(;i<e;i++){try{sh.insertRule(a[i]+'{display:none!important}',sh.cssRules.length)}catch(x){}}if(i<a.length)setTimeout(function(){ap(a,i)},30)}" +
            "ap($specific,0);ap($generic,0);window.open=function(){return null}})()"
    }

    private val hosts = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com", "googletagmanager.com", "googletagservices.com",
        "adservice.google.com", "pagead2.googlesyndication.com", "adsystem.com", "adnxs.com", "adsrvr.org", "advertising.com", "rubiconproject.com",
        "pubmatic.com", "openx.net", "criteo.com", "criteo.net", "taboola.com", "outbrain.com", "revcontent.com", "mgid.com", "smartadserver.com",
        "amazon-adsystem.com", "moatads.com", "scorecardresearch.com", "quantserve.com", "casalemedia.com", "yieldmo.com", "adform.net", "bidswitch.net",
        "popads.net", "popcash.net", "propellerads.com", "propellerclick.com", "onclickads.net", "onclkds.com", "clickadu.com", "exoclick.com", "exosrv.com",
        "juicyads.com", "trafficjunky.net", "adcash.com", "hilltopads.net", "adsterra.com", "adsterratools.com", "highperformanceformat.com",
        "profitablegatecpm.com", "profitableratecpm.com", "effectivegatecpm.com", "highrevenuegate.com", "revenuecpmgate.com", "wpadmngr.com",
        "a-ads.com", "ad-maven.com", "admaven.com", "monetag.com", "richpartners.com", "tsyndicate.com", "trafmag.com", "bidvertiser.com", "yllix.com",
        "zedo.com", "ads.yahoo.com", "adtech.com", "adition.com", "lijit.com", "sharethrough.com", "teads.tv", "33across.com", "indexww.com",
        "facebook.net", "connect.facebook.net", "hotjar.com", "mixpanel.com", "branch.io", "appsflyer.com", "adjust.com", "unityads.unity3d.com",
        "applovin.com", "mopub.com", "inmobi.com", "vungle.com", "chartboost.com", "ironsrc.com", "supersonicads.com", "tapjoy.com",
        "ads.twitter.com", "ads.tiktok.com", "analytics.tiktok.com", "ads.linkedin.com", "adsco.re", "clk.sh", "pushwhy.com", "pushnami.com",
        "notix.io", "onesignal.com", "pushengage.com", "dolohen.com", "acscdn.com", "afcdn.net", "ero-advertising.com", "tubecorporate.com",
        "realsrv.com", "syndication.realsrv.com", "mc.yandex.ru", "an.yandex.ru", "yandexadexchange.net", "adskeeper.com", "lentainform.com"
    )

    private val ytAdPath = Regex("^/(api/stats/ads|pagead/|ptracking|pcs/activeview|get_midroll_info)")
    private val pathHint = Regex("/(ads?|adserver|banner|popunder|pop-under|adframe)[/._?-]", RegexOption.IGNORE_CASE)

    fun blockedHost(host: String?): Boolean {
        if (!enabled || host == null) return false
        var h = host.lowercase()
        while (true) {
            if (h in hosts) return true
            val i = h.indexOf('.'); if (i < 0) return false
            h = h.substring(i + 1)
        }
    }

    fun shouldBlock(url: android.net.Uri): Boolean = blockedHost(url.host)

    fun empty() = WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

    /** Hides common ad containers. */
    const val CSS_JS = "(function(){if(window.__kdAd)return;window.__kdAd=1;var s=document.createElement('style');s.textContent='ins.adsbygoogle,.adsbygoogle,[id^=\"google_ads\"],[id*=\"ad-container\"],[class*=\"ad-banner\"],[class*=\"advert\"],[id^=\"div-gpt-ad\"],iframe[src*=\"doubleclick\"],iframe[src*=\"googlesyndication\"],iframe[src*=\"adsterra\"],[class*=\"popup-ad\"],[class*=\"sponsored\"]{display:none!important}';(document.head||document.documentElement).appendChild(s);window.open=function(){return null}})()"
}
