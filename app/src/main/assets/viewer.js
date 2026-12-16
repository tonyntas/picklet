'use strict';
if (!Element.prototype.replaceChildren) Element.prototype.replaceChildren=function(...nodes){ this.textContent=""; this.append(...nodes); };
const $=id=>document.getElementById(id);
const android=location.origin==='https://appassets.androidplatform.net';
const count=n=>n.toLocaleString('en-GB');
const nextFrame=()=>new Promise(resolve=>requestAnimationFrame(resolve));
const say=s=>{$('notice').textContent=s;$('notice').hidden=!s;};
let items=[],position=0,grid=false,session=0,controller,source,ready=false,reading=false;
let complete=false,busy=false,lastCheck=0,watcher,tipTimer,holdTimer,drawTimer;
let pointers=new Map(), zoom=1,x=0,y=0,startPoint,pinch,lastTap=null;
const cache=new Map();
const launch=new URLSearchParams(location.search);
const appVersion=launch.get('version');
if(appVersion) $('version').textContent='v'+appVersion;
let autoplay=false,autoplayed=null,clipCount=0,activeClip=null,currentPanel='home',panelBeforeSettings='home';
function setSafeArea(top,right,bottom,left) {
  const style=document.documentElement.style;
  style.setProperty('--safe-top',top+'px');style.setProperty('--safe-right',right+'px');
  style.setProperty('--safe-bottom',bottom+'px');style.setProperty('--safe-left',left+'px');
}
function showSystemBars(visible) {
  if(android) fetch('/system-bars?visible='+(visible?'1':'0')).catch(()=>{});
}
function show(panel) {
  currentPanel=panel;
  $('landing').hidden=panel==='reader';
  $('reader').hidden=panel!=='reader';
  for(const name of ['home','guide','review','settings']) $(name).hidden=name!==panel;
  $('help').hidden=panel!=='home';
  $('settingsButton').hidden=!android || (panel!=='home' && panel!=='review');
  showSystemBars(panel!=='reader');
  say('');window.scrollTo(0,0);
}
function openSettings() {
  panelBeforeSettings=currentPanel;
  $('autoplay').checked=autoplay;
  show('settings');
}
$('settingsButton').onclick=openSettings;
$('settingsDone').onclick=()=>show(panelBeforeSettings);
$('autoplay').onchange=e=>{
  autoplay=e.target.checked;
  fetch('/preferences?autoplay='+(autoplay?'1':'0'),{cache:'no-store'}).catch(()=>{});
};
async function loadPreferences() {
  try {
    const preferences=await (await fetch('/preferences',{cache:'no-store'})).json();
    autoplay=preferences.autoplay===true;
  } catch { autoplay=false; }
}
function tip(s) {
  clearTimeout(tipTimer);
  $('hint').textContent=s;$('hint').hidden=!s;
  if(s) tipTimer=setTimeout(()=>$('hint').hidden=true,2200);
}
function imageURL(item,tile=false) {
  if (item.file) {
    if (!item.objectUrl) item.objectUrl=URL.createObjectURL(item.file);
    return item.objectUrl;
  }
  const params=new URLSearchParams(item.src?{url:item.src}:{index:item.local});
  if(item.video && item.local!=null)params.set('video','1');
  // Positions are reused by the next set, and the WebView may reuse a loaded picture for an identical address.
  if(item.local!=null)params.set('set',String(item.generation||0));
  if (tile) params.set('size','tile');
  return '/image?'+params;
}
function classify(files) {
  const pairs=new Map();
  const list=files.map((f,id)=>{
    const name=f.name||'', mime=f.mime||'';
    const video=mime.startsWith('video/') || /\.(mp4|mov|3gp|webm|mkv|m4v|avi)$/i.test(name);
    const stem=name.toLowerCase().replace(/\.[^.]+$/,'');
    const result={...f,id,video};
    if(stem && /\.(mov|heic|heif|jpe?g)$/i.test(name)) {
      if(!pairs.has(stem)) pairs.set(stem,[]);
      pairs.get(stem).push(result);
    }
    return result;
  });
  // Never hide either file. Matching names are a hint, not a verified Live Photo ID.
  for (const group of pairs.values()) {
    if(group.length!==2 || group[0].video===group[1].video) continue;
    const clip=group.find(a=>a.video);
    if(/\.mov$/i.test(clip.name))group.find(a=>!a.video).paired=clip;
  }
  return list;
}
let detailImage=null;
function chooseSet(list){
  if(list.length<2) return direct(list);
  clear();items=list;complete=true;show('review');updateReview();
}
function clipClosed(clip) {
  if(activeClip===clip) activeClip=null;
}
// Each native clip carries an id so a late stop request cannot close the clip that replaced it.
function stopNativeClip() {
  if(activeClip===null) return;
  fetch('/stop?clip='+encodeURIComponent(activeClip)).catch(()=>{});
  activeClip=null;
}
function closeVideo() {
  stopNativeClip();
  const player=$('movie');
  if(!player.hidden) {
    player.pause();player.removeAttribute('src');player.load();
    player.hidden=true;$('movieClose').hidden=true;
  }
}
function mediaControls(){
  const item=items[position];
  $('playClip').hidden=true;
  if(item.video || item.paired || item.motion) {
    $('playClip').textContent=item.video?'▶  Play video':item.paired?'▶  Paired clip':'▶  Motion';
    $('playClip').hidden=false;
    autoplayCurrent(item);
  } else if(android && item.local!=null && !item.checked){
    item.checked=true;
    fetch('/motion?index='+item.local+'&set='+(item.generation||0)).then(r=>r.text()).then(t=>{
      item.motion=t==='1';
      if(item.motion && items[position]===item && !grid)mediaControls();
    }).catch(()=>{});
  }
}
function autoplayCurrent(item) {
  if(!android || !autoplay || !ready || grid || autoplayed===item || items[position]!==item) return;
  autoplayed=item;
  playCurrent();
}
function playCurrent() {
  const item=items[position],clip=item.paired||item;
  if(android) {
    stopNativeClip();
    activeClip=String(++clipCount);
    const request=new URLSearchParams(clip.src?{url:clip.src}:{index:clip.local});
    if(!clip.src)request.set('set',String(clip.generation||0));
    request.set('mode',item.video?'video':'motion');
    request.set('clip',activeClip);
    location.href='/play?'+request;
    return;
  }
  const player=$('movie');
  player.hidden=false;$('movieClose').hidden=false;
  player.src=imageURL(clip);
  player.play().catch(()=>{closeVideo();tip('Video format unavailable in this browser');});
}
$('playClip').onclick=playCurrent;
$('movieClose').onclick=closeVideo;$('movie').onended=closeVideo;
function detail(){
  if(!android || zoom<=1 || detailImage || !ready || items[position]?.video)return;
  const item=items[position], full=new Image();
  detailImage=full;
  full.onload=()=>{
    if(detailImage===full && zoom>1 && items[position]===item && !grid) {
      $('frame').replaceChildren(full);transform();
    }
  };
  full.src=imageURL(item,false)+'&size=detail';
}

function clearImages() {
  $('frame').replaceChildren();$('samples').replaceChildren();$('rail').replaceChildren();
  for (const img of cache.values()) img.removeAttribute('src');
  cache.clear();
  for (const item of items) if(item.objectUrl) URL.revokeObjectURL(item.objectUrl);
}
function clear() {
  closeVideo();detailImage=null;autoplayed=null;
  $('playClip').hidden=$('preparing').hidden=$('visitOnly').hidden=$('addMore').hidden=true;
  session++;
  controller?.abort();clearInterval(watcher);clearTimeout(holdTimer);cancelAnimationFrame(drawTimer);
  $('exit').classList.remove('holding');clearImages();items=[];source=null;complete=busy=reading=grid=ready=false;
  $('url').value='';$('files').value='';lastTap=null;pointers.clear();tip('');
  $('reader').classList.remove('clean');$('tiles').hidden=true;$('bottom').hidden=false;$('stage').hidden=false;
  $('viewIcon').setAttribute('href','#gridIcon');$('toggle').setAttribute('aria-label','All pictures');
}
let savedSet=[],savedPosition=0;
const itemCount=n=>count(n)+' item'+(n===1?'':'s');
function home() { clear();show('home');renderResume(); }
function renderResume() {
  const hasSet=savedSet.length>0;
  $('continue').hidden=$('newSet').hidden=!hasSet;
  $('openLabel').textContent=hasSet?'Add photos and videos':'Choose photos and videos';
  resetNewSet();
  if(hasSet) $('continueViewing').textContent='Continue viewing · '+itemCount(savedSet.length)+' · picture '+count(savedPosition+1);
  $('open').classList.toggle('primary',!hasSet);
}
function reviewSet(list,visitOnly) {
  clear();items=list;complete=true;show('review');updateReview();
  $('visitOnly').hidden=!visitOnly;
  $('visitOnly').textContent=visitOnly===1?'1 shared item will need sharing again next time':
    count(visitOnly)+' shared items will need sharing again next time';
  $('addMore').hidden=!android;
}
// A share or a pick lands on review so the parent can add more. A plain launch offers to continue.
function showCollection(data,picked) {
  savedSet=classify(data.media||[]);
  for(const item of savedSet) item.generation=data.generation||0;
  savedPosition=Math.max(0,Math.min(data.position||0,savedSet.length-1));
  const arrived=picked || data.shared>0;
  if(arrived && savedSet.length) reviewSet(savedSet,data.visitOnly||0);
  else {
    home();
    if(arrived) say('No supported media were found in this selection.');
  }
  if(data.lost>0) say(data.lost===1?'1 item is no longer available and was removed from the set.':
    count(data.lost)+' items are no longer available and were removed from the set.');
}
async function collectionChanged(picked) {
  try {
    const data=await (await fetch('/init',{cache:'no-store'})).json();
    if(data.error) throw Error('FORMAT');
    if(data.text) { home();$('url').value=Album.link(data.text);$('album').open=true;return; }
    showCollection(data,picked);
  } catch(e) { fail(e); }
}
function continueViewing() {
  clear();items=savedSet;complete=true;begin(savedPosition);
}
let newSetTimer=null;
function resetNewSet() {
  clearTimeout(newSetTimer);newSetTimer=null;
  $('newSet').textContent='Start a new set';
}
// Clearing hands every item's access back to Android and cannot be undone, so it takes a second tap.
function startNewSet() {
  if(!newSetTimer) {
    $('newSet').textContent='Tap again to remove all '+itemCount(savedSet.length);
    newSetTimer=setTimeout(resetNewSet,4000);
    return;
  }
  resetNewSet();
  if(!android) { savedSet=[];savedPosition=0;home();return; }
  fetch('/clear',{cache:'no-store'}).then(()=>collectionChanged(false)).then(()=>{location.href='/pick';}).catch(()=>{});
}
// The batch is saved as soon as it arrives, so cancelling the review must take it out again.
function cancelReview() {
  if(!android || items!==savedSet) return home();
  fetch('/discard',{cache:'no-store'}).then(()=>collectionChanged(false)).catch(()=>home());
}
function end() {
  if(android) location.href='/finish';
  else home();
}
function fail(e) {
  const locked=reading;
  if(locked && android) fetch('/stop').catch(()=>{});
  clear();
  const message = {
    LINK:'Use a single Google Photos shared album link.',
    ACCESS:'This album is no longer available. Check link sharing in Google Photos.',
    EMPTY:'No supported media were found in this selection.',
    CHANGE:'The album has changed. Ask a parent to open it again.',
    NETWORK:'Could not check this album. Check your connection and open it again.',
    FORMAT:'The full album could not be verified. Try sharing the pictures directly.'
  }[e.message] || 'Could not open this selection. Please try again.';
  if(locked) {
    reading=true;show('reader');$('bottom').hidden=true;$('toggle').hidden=true;$('index').textContent='Viewing paused';
    $('missing').textContent=message;$('missing').hidden=false;return;
  }
  show('home');say(message);
}
async function transport(req,signal) {
  if(!android) throw Error('NETWORK');
  const r=await fetch('/data?'+new URLSearchParams(req),{signal,cache:'no-store'}).catch(()=>{throw Error('NETWORK');});
  if (!r.ok) throw Error(r.status===403?'ACCESS':'NETWORK');
  return r.text();
}
function updateReview() {
  $('total').textContent=items.length?count(items.length)+' item'+(items.length===1?'':'s'):'Opening album…';
  $('details').textContent=complete?'This set is ready. Only these items will appear.':
    'More photos are loading. You can start now or wait for the whole album.';
  $('start').disabled=!items.length;
  $('refresh').hidden=!complete||!source;
  $('preparing').hidden=true;
  if(!$('samples').childElementCount) for(const item of items.slice(0,3)) $('samples').append(sample(item));
}
function videoLabel() {
  const label=document.createElement('span');label.textContent='▶ Video';
  return label;
}
function sample(item) {
  if(item.video && item.file) return videoLabel();
  const img=new Image();img.alt='';
  if(item.video) img.onerror=()=>img.replaceWith(videoLabel());
  img.src=imageURL(item,true);
  return img;
}
async function loadAlbum(input) {
  const before=items.map(item=>item.id);
  clear();
  const sid=session;controller=new AbortController();source=input;
  show('review');updateReview();
  try {
    for await(const batch of Album.pages(input,transport,controller.signal)) {
      if (sid!==session) return;
      items.push(...batch.items);complete=batch.done;
      if (complete && !items.length) throw Error('EMPTY');
      if (reading) { counter();if(grid) renderGrid(); }
      else updateReview();
      if (batch.page===1) await nextFrame();
    }
    if (sid!==session) return;
    if(!reading && before.length) {
      const old=new Set(before), now=new Set(items.map(a=>a.id));
      const added=items.filter(a=>!old.has(a.id)).length,removed=before.filter(id=>!now.has(id)).length;
      $('details').textContent=count(added)+' added · '+count(removed)+' removed. Check the selection before handing over.';
    }
    lastCheck=Date.now();
  } catch(e) { if(sid===session) fail(e); }
}
// Re-check access on return and periodically. Changed or unverifiable sessions stop.
// Only the parent's initial load can extend an album as pages arrive.
async function verify() {
  if(!reading || !source || !complete || busy || document.hidden) return;
  const sid=session;
  busy=true;
  try {
    let index=0;
    for await(const batch of Album.pages(source,transport,controller.signal)) {
      if (sid!==session) return;
      for (const item of batch.items) {
        if (items[index]?.id!==item.id) throw Error('CHANGE');
        items[index++].src=item.src;
      }
    }
    if(index!==items.length) throw Error('CHANGE');
    lastCheck=Date.now();
  } catch(e) { if(sid===session) fail(e); }
  finally { if(sid===session) busy=false; }
}
// The WebView can drop decoded tiles while the screen is locked, so rebuild them on return.
document.addEventListener('visibilitychange',()=>{
  if(document.hidden) return sendPosition();
  if(grid) { $('rail').replaceChildren();renderGrid(); }
  if(Date.now()-lastCheck>15000) verify();
});
function begin(start=0) {
  if(!items.length)return;
  reading=ready=true;position=Math.max(0,Math.min(start,items.length-1));
  $('samples').replaceChildren();
  $('missing').textContent='Picture unavailable';$('toggle').hidden=false;
  show('reader');paint();
  if(source) watcher=setInterval(verify,180000);
}
function direct(list) {
  clear();items=list;complete=true;
  if(!items.length) return fail(Error('EMPTY'));
  begin();
}
function counter() {
  const total=count(items.length)+(complete?'':'…');
  $('index').textContent=grid?total+' items':count(position+1)+' / '+total;
  $('seek').max=String(items.length);$('seek').value=String(position+1);
  $('prev').disabled=position===0;$('next').disabled=position===items.length-1;
}
function transform() {
  detail();
  const img=$('frame').firstChild;if(!img)return;
  const f=$('frame'),w=f.clientWidth,h=f.clientHeight;
  const iw=img.naturalWidth||w,ih=img.naturalHeight||h, fit=Math.min(w/iw,h/ih);
  const mx=Math.max(0,(iw*fit*zoom-w)/2),my=Math.max(0,(ih*fit*zoom-h)/2);
  x=Math.min(mx,Math.max(-mx,x));y=Math.min(my,Math.max(-my,y));
  img.style.transform='translate('+x+'px,'+y+'px) scale('+zoom+')';
}
function paint() {
  detailImage=null;closeVideo();autoplayed=null;
  rememberPosition();
  zoom=1;x=y=0;counter();mediaControls();
  for (const [key,img] of cache) if(Math.abs(key-position)>1) {
    img.removeAttribute('src');cache.delete(key);
  }
  $('missing').hidden=true;
  for (const i of [position,position+1,position-1]) {
    if(!items[i])continue;
    let img=cache.get(i);
    if(!img) {
      img=new Image();img.alt='Picture '+(i+1);img.decoding='async';
      img.onerror=()=>{if(cache.get(i)===img && position===i && !items[i].video) showMissing();};
      img.onload=()=>{if(position===i)transform();};
      if(!(items[i].file && items[i].video))img.src=imageURL(items[i]);
      else img.alt='';
      cache.set(i,img);
    }
    if(i===position) {
      $('frame').replaceChildren(img);transform();
      if(img.complete && !img.naturalWidth && !items[i].video) showMissing();
    }
  }
}
// Album sessions are online and re-read each time, so only the saved set keeps its place.
let positionTimer=null;
function rememberPosition() {
  if(items!==savedSet) return;
  savedPosition=position;
  clearTimeout(positionTimer);
  // Scrubbing through a large set would otherwise rewrite the saved file for every step.
  positionTimer=setTimeout(sendPosition,800);
}
function sendPosition() {
  if(positionTimer===null) return;
  clearTimeout(positionTimer);positionTimer=null;
  if(android) fetch('/position?index='+savedPosition,{cache:'no-store'}).catch(()=>{});
}
function showMissing() {
  $('missing').textContent=navigator.onLine===false?'Not available offline':'Picture unavailable';
  $('missing').hidden=false;
}
function go(n) { if(ready && n>=0 && n<items.length && n!==position){position=n;paint();} }
function geometry() {
  const width=$('tiles').clientWidth-8,cols=Math.max(3,Math.floor(width/125));
  return {cols,step:width/cols};
}
function renderGrid() {
  if(!grid || !ready) return;
  const {cols,step}=geometry(), tiles=$('tiles'),rail=$('rail');
  if(step<=0)return;
  const start=Math.max(0,Math.floor(tiles.scrollTop/step)-1)*cols;
  const stop=Math.min(items.length,(Math.ceil((tiles.scrollTop+tiles.clientHeight)/step)+1)*cols);
  rail.style.height=Math.ceil(items.length/cols)*step+'px';
  const visible=new Map();
  for (const b of [...rail.children]) {
    const i=Number(b.dataset.i);
    if(i<start || i>=stop) b.remove();
    else visible.set(i,b);
  }
  for(let i=start;i<stop;i++){
    let b=visible.get(i);
    if(!b){
      b=document.createElement('button');b.dataset.i=i;
      const img=new Image(),num=document.createElement('span');
      img.alt='';if(!(items[i].video && items[i].file))img.src=imageURL(items[i],true);num.textContent=(items[i].video?'▶  ':'')+count(i+1);
      b.append(img,num);b.className=i===position?'active':'';
      b.onclick=()=>{position=i;toggleGrid();};
      rail.append(b);
    }
    b.style.cssText='width:'+(step-5)+'px;height:'+(step-5)+'px;left:'+(i%cols*step)+'px;top:'+Math.floor(i/cols)*step+'px';
  }
}
function toggleGrid(){
  if(!ready)return;
  grid=!grid;if(grid){closeVideo();$('playClip').hidden=true;detailImage=null;}$('reader').classList.remove('clean');$('tiles').hidden=!grid;$('stage').hidden=grid;$('bottom').hidden=grid;
  $('viewIcon').setAttribute('href',grid?'#photoIcon':'#gridIcon');
  $('toggle').setAttribute('aria-label',grid?'Back to picture':'All pictures');
  if(grid) {
    counter();renderGrid();const {cols,step}=geometry();
    $('tiles').scrollTop=Math.floor(position/cols)*step;renderGrid();
  } else { $('rail').replaceChildren();paint(); }
}
$('tiles').onscroll=()=>{ cancelAnimationFrame(drawTimer);drawTimer=requestAnimationFrame(renderGrid); };
window.onresize=()=>grid?renderGrid():transform();
$('toggle').onclick=toggleGrid;
$('next').onclick=()=>go(position+1);$('prev').onclick=()=>go(position-1);
$('seek').oninput=e=>go(+e.target.value-1);
$('stage').onpointerdown=e=>{
  if (!ready)return;
  $('stage').setPointerCapture(e.pointerId);
  const p={x:e.clientX,y:e.clientY};pointers.set(e.pointerId,p);
  if(pointers.size===1) startPoint={...p,ox:x,oy:y};
  else {
    startPoint=null;lastTap=null;
    const [a,b]=pointers.values();pinch=zoom/Math.max(1,Math.hypot(a.x-b.x,a.y-b.y));
  }
};
$('stage').onpointermove=e=>{
  if(!pointers.has(e.pointerId))return;
  pointers.set(e.pointerId,{x:e.clientX,y:e.clientY});
  if(pointers.size>=2){
    const [a,b]=pointers.values();zoom=Math.min(4,Math.max(1,pinch*Math.hypot(a.x-b.x,a.y-b.y)));transform();
  } else if(startPoint && zoom>1) {
    x=startPoint.ox+e.clientX-startPoint.x;y=startPoint.oy+e.clientY-startPoint.y;transform();
  }
};
$('stage').onpointercancel=e=>{pointers.delete(e.pointerId);startPoint=null;};
$('stage').onpointerup=e=>{
  pointers.delete(e.pointerId);
  if(!ready || !startPoint)return;
  const dx=e.clientX-startPoint.x,dy=e.clientY-startPoint.y;
  startPoint=null;
  if(zoom===1 && Math.abs(dx)>38 && Math.abs(dx)>Math.abs(dy)) {lastTap=null;go(position-Math.sign(dx));return;}
  if(Math.hypot(dx,dy)>12)return;
  if(lastTap && Date.now()-lastTap.time<330 && Math.hypot(lastTap.x-e.clientX,lastTap.y-e.clientY)<50) {
    zoom=zoom>1?1:2.5;x=(innerWidth/2-e.clientX)*(zoom-1);y=(innerHeight/2-e.clientY)*(zoom-1);
    transform();lastTap=null;
  } else lastTap={time:Date.now(),x:e.clientX,y:e.clientY};
  $('reader').classList.toggle('clean');
};
$('exit').onpointerdown=e=>{
  clearTimeout(holdTimer);$('exit').setPointerCapture(e.pointerId);
  $('exit').classList.add('holding');tip('Hold for 2 seconds to finish');
  holdTimer=setTimeout(()=>{ $('exit').classList.remove('holding');end(); },2000);
};
$('exit').onpointerup=$('exit').onpointercancel=$('exit').onlostpointercapture=()=>{
  clearTimeout(holdTimer);$('exit').classList.remove('holding');
};
function handleBack(){
  if(!$('movie').hidden)closeVideo();
  else if(grid) toggleGrid();
  else if(reading) { $('reader').classList.remove('clean');tip('Hold the padlock to finish'); }
  else if(!$('home').hidden) end();
  else home();
}
document.onkeydown=e=>{
  if(e.key==='Escape') handleBack();
  if (!ready || grid || e.target.id==='seek') return;
  if(e.key==='ArrowLeft') go(position-1);
  if(e.key==='ArrowRight')go(position+1);
  if(e.key==='Home')go(0);
  if(e.key==='End')go(items.length-1);
};
$('help').onclick=()=>show('guide');$('done').onclick=home;$('cancel').onclick=cancelReview;
$('refresh').onclick=()=>loadAlbum(source);
$('start').onclick=()=>begin(items===savedSet?savedPosition:0);
$('continueViewing').onclick=continueViewing;
$('newSet').onclick=startNewSet;
$('addMore').onclick=()=>{location.href='/pick';};
$('open').onclick=()=>{ if(android) location.href='/pick'; else $('files').click(); };
$('openAlbum').onclick=()=>loadAlbum($('url').value);
$('files').onchange=e=>chooseSet(classify([...e.target.files].filter(f=>/^(image|video)\//i.test(f.type)).map(file=>({file,name:file.name,mime:file.type}))));
function showPreparing(total) {
  show('review');
  $('preparing').hidden=false;
  $('total').textContent='Preparing '+count(total)+' item'+(total===1?'':'s')+'…';
  $('details').textContent='Reading your selection. Large selections can take a moment.';
  $('start').disabled=true;$('refresh').hidden=true;
}
async function init() {
  if(!android) {
    $('guide').innerHTML='<h2>Offline preview</h2><p>Pick photos or videos from your device. This preview needs no connection. Google Photos links and Android sharing are available in the Android project only.</p><h3>While viewing</h3><p>Swipe to move, double-tap to zoom or tap the yellow grid to jump to any picture. Use the arrows or the slider for large selections.</p><p>Hold the padlock for two seconds to return. This preview does not lock your device.</p><button class="primary" id="returnHome">Got it</button>';
    $('returnHome').onclick=home;
    $('intro').textContent='Browse photos and videos from this device in a read-only viewer.';
    $('note').textContent='Offline preview · Your pictures stay on this device.';
    return;
  }
  $('intro').textContent='Show a child only the photos and videos you pick.';
  $('shareTip').hidden=$('album').hidden=false;
  $('note').textContent='Glimpse keeps a list of what you choose, never copies of your photos.';
  const shared=Number(launch.get('shared'));
  if(shared>0) showPreparing(shared);
  await loadPreferences();
  await collectionChanged(false);
}
init();
