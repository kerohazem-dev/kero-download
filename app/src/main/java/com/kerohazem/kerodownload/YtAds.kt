package com.kerohazem.kerodownload

import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * YouTube ad handling for the in-app browser. A WebView cannot load browser extensions (AdGuard, uBlock...),
 * so this does what those extensions do for YouTube, inside the page:
 *  1. removes the ad fields (adPlacements, playerAds, adSlots) from YouTube's player/next JSON before the player reads them,
 *  2. skips any video ad that still starts, and clicks "Skip",
 *  3. hides ad containers.
 * It is injected at document start when the WebView supports it, and again on page start as a fallback.
 */
object YtAds {
    val JS = """
(function(){
 if(window.__kdYt)return; var H=location.hostname;
 if(!/(^|\.)youtube(-nocookie)?\.com$/.test(H))return; window.__kdYt=1;
 var K=['adPlacements','playerAds','adSlots'];
 function prune(o){
  if(!o||typeof o!=='object')return o;
  if(Array.isArray(o)){for(var j=0;j<o.length;j++)prune(o[j]);return o}
  for(var i=0;i<K.length;i++){ if(K[i] in o){ try{delete o[K[i]]}catch(e){} } }
  if(o.playerResponse)prune(o.playerResponse);
  return o;
 }
 try{ var _ipr; Object.defineProperty(window,'ytInitialPlayerResponse',{configurable:true,get:function(){return _ipr},set:function(v){_ipr=prune(v)}}); }catch(e){}
 try{ var jp=JSON.parse; JSON.parse=function(){ var r=jp.apply(this,arguments); try{ if(r&&typeof r==='object')prune(r) }catch(e){} return r }; }catch(e){}
 try{ var rj=Response.prototype.json; Response.prototype.json=function(){ return rj.apply(this,arguments).then(function(r){ try{prune(r)}catch(e){} return r }); }; }catch(e){}
 var wasMuted=null;
 function tick(){ try{
  var pl=document.querySelector('.html5-video-player'); var v=document.querySelector('video.html5-main-video')||document.querySelector('video');
  if(pl&&pl.classList.contains('ad-showing')){
   if(v){ if(wasMuted===null)wasMuted=v.muted; v.muted=true; if(isFinite(v.duration)&&v.duration>0&&v.currentTime<v.duration-0.1)v.currentTime=v.duration; }
   var b=document.querySelector('.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button,.ytp-ad-skip-button-container button');
   if(b)b.click();
  } else if(wasMuted!==null){ if(v)v.muted=wasMuted; wasMuted=null; }
 }catch(e){} }
 setInterval(tick,300);
 var css='ytm-promoted-sticky-content-renderer,ytm-companion-ad-renderer,ytm-promoted-video-renderer,ytm-ad-slot-renderer,ad-slot-renderer,ytd-ad-slot-renderer,ytd-display-ad-renderer,ytd-promoted-sparkles-web-renderer,ytm-statement-banner-renderer,.ytp-ad-overlay-container,.ytp-ad-module,.video-ads,#player-ads,#masthead-ad,ytm-brand-video-singleton-renderer{display:none!important}';
 function addCss(){ try{ var s=document.createElement('style'); s.textContent=css; (document.head||document.documentElement).appendChild(s); }catch(e){} }
 if(document.documentElement)addCss(); else document.addEventListener('DOMContentLoaded',addCss);
})();
"""

    @Volatile var docStart = false

    fun install(web: WebView) {
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(web, JS, setOf("*"))
                docStart = true
            }
        } catch (_: Throwable) { docStart = false }
    }
}
