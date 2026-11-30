package com.kerohazem.kerodownload

/** Generic quality picker for HTML5 videos on any site (not YouTube, which has its own HD button). */
object VideoQ {
    val JS = """
(function(){
 if(window.__kdq)return; window.__kdq=1;
 var btn=document.createElement('div'), panel=document.createElement('div'), cur=null;
 btn.textContent='HD'; panel.style.display='none';
 var bs='position:fixed;z-index:2147483647;background:rgba(0,0,0,.65);color:#fff;font:bold 13px sans-serif;padding:6px 10px;border-radius:14px;display:none;direction:rtl;';
 btn.style.cssText=bs; panel.style.cssText=bs+'padding:6px;border-radius:10px;max-height:60vh;overflow:auto;min-width:140px;font-weight:normal;';
 function host(){return document.fullscreenElement||document.webkitFullscreenElement||document.body}
 function pickVideo(){var best=null,ba=0;document.querySelectorAll('video').forEach(function(v){var r=v.getBoundingClientRect();var a=r.width*r.height;if(r.width>=160&&r.height>=90&&r.bottom>0&&r.top<innerHeight&&a>ba){ba=a;best=v}});return best}
 function lab(u){var m=u.match(/(?:^|[^0-9])(2160|1440|1080|720|480|360|240|144)p?(?:[^0-9]|${'$'})/);return m?m[1]+'p':null}
 function norm(l){if(!l)return null;l=String(l).trim();return /^\d{3,4}${'$'}/.test(l)?l+'p':l}
 function add(out,n,u){if(!u||u.indexOf('blob:')===0)return;for(var i=0;i<out.length;i++)if(out[i].u===u)return;out.push({n:n,u:u})}
 async function variants(v){
  var out=[];
  v.querySelectorAll('source').forEach(function(s){var l=norm(s.getAttribute('label')||s.getAttribute('title')||s.getAttribute('res')||s.getAttribute('data-res')||s.getAttribute('size'))||lab(s.src||'');add(out,l||'مصدر '+(out.length+1),s.src)});
  var res=[];try{res=performance.getEntriesByType('resource').map(function(e){return e.name})}catch(e){}
  var all=[v.currentSrc,v.src].concat(res).filter(Boolean);
  var m3=[];all.forEach(function(u){if(/\.m3u8(\?|#|${'$'})/.test(u)&&m3.indexOf(u)<0)m3.push(u)});
  for(var k=0;k<m3.length&&k<4;k++){
   try{var t=await (await fetch(m3[k])).text();
    if(t.indexOf('#EXT-X-STREAM-INF')<0)continue;
    var L=t.split(/\r?\n/);var vs=[];
    for(var i=0;i<L.length;i++){if(L[i].indexOf('#EXT-X-STREAM-INF')===0){var rs=L[i].match(/RESOLUTION=(\d+)x(\d+)/);var bw=L[i].match(/BANDWIDTH=(\d+)/);var nx=L[i+1];if(nx&&nx.charAt(0)!=='#'){vs.push({h:rs?parseInt(rs[2]):0,bw:bw?parseInt(bw[1]):0,u:new URL(nx.trim(),m3[k]).href})}}}
    vs.sort(function(a,b){return b.h-a.h||b.bw-a.bw});
    if(vs.length){out.push({n:'تلقائي',u:m3[k]});vs.forEach(function(x){add(out,x.h?x.h+'p':Math.round(x.bw/1000)+'kbps',x.u)})}
   }catch(e){}
  }
  res.forEach(function(u){if(/\.(mp4|webm|m4v)(\?|#|${'$'})/.test(u)){var l=lab(u);if(l)add(out,l,u)}});
  return out;
 }
 function switchTo(v,o){var t=v.currentTime,p=v.paused;v.src=o.u;v.load();v.addEventListener('loadedmetadata',function(){try{if(t>0)v.currentTime=t}catch(e){}if(!p){var pr=v.play();if(pr&&pr.catch)pr.catch(function(){})}},{once:true})}
 function row(txt,fn,on){var d=document.createElement('div');d.textContent=(on?'● ':'○ ')+txt;d.style.cssText='padding:8px 10px;white-space:nowrap';d.addEventListener('click',function(e){e.stopPropagation();e.preventDefault();fn()});return d}
 btn.addEventListener('click',async function(e){
  e.stopPropagation();e.preventDefault();
  if(panel.style.display==='block'){panel.style.display='none';return}
  var v=cur;if(!v)return;panel.textContent='...';panel.style.display='block';
  var vs=await variants(v);panel.textContent='';
  if(!vs.length){var d=document.createElement('div');d.textContent='الفيديو ده ملف واحد بجودة ثابتة، مفيش جودات تانية';d.style.cssText='padding:8px 10px;max-width:220px;white-space:normal';panel.appendChild(d);return}
  vs.forEach(function(o){panel.appendChild(row(o.n,function(){switchTo(v,o);panel.style.display='none'},v.currentSrc===o.u||v.src===o.u))});
 });
 function tick(){
  try{
   if(location.hostname.indexOf('youtube.com')>=0){btn.style.display='none';return}
   var v=pickVideo();cur=v;var h=host();
   if(btn.parentNode!==h){h.appendChild(btn);h.appendChild(panel)}
   if(!v){btn.style.display='none';panel.style.display='none';return}
   var r=v.getBoundingClientRect();
   btn.style.display='block';btn.style.top=Math.max(8,r.top+8)+'px';btn.style.left=Math.max(8,r.left+8)+'px';
   panel.style.top=Math.max(8,r.top+44)+'px';panel.style.left=Math.max(8,r.left+8)+'px';
  }catch(e){}
 }
 setInterval(tick,700);tick();
})();
""".trimIndent()
}
