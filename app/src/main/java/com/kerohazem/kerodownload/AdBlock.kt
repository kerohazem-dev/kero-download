package com.kerohazem.kerodownload

import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/** Blocks requests to known ad / tracker / popup hosts and hides leftover ad boxes. */
object AdBlock {
    @Volatile var enabled = true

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
