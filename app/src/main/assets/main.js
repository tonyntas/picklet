'use strict';
const launch=new URLSearchParams(location.search);
const appVersion=launch.get('version');
if(appVersion) $('version').textContent='v'+appVersion;
function setSafeArea(top,right,bottom,left) {
  const style=document.documentElement.style;
  style.setProperty('--safe-top',top+'px');style.setProperty('--safe-right',right+'px');
  style.setProperty('--safe-bottom',bottom+'px');style.setProperty('--safe-left',left+'px');
}
function handleBack() {
  if(!$('movie').hidden) closeVideo();
  else if(grid) toggleGrid();
  else if(reading) { $('reader').classList.remove('clean');tip('Hold the padlock to finish'); }
  else if(!$('home').hidden) end();
  else home();
}
$('settingsButton').onclick=openSettings;
$('settingsDone').onclick=()=>show(panelBeforeSettings);
$('autoplay').onchange=changeAutoplay;
$('playClip').onclick=playCurrent;
$('movieClose').onclick=closeVideo;$('movie').onended=closeVideo;
// The WebView can drop decoded tiles while the screen is locked, so rebuild them on return.
document.addEventListener('visibilitychange',()=>{
  if(document.hidden) return sendPosition();
  if(grid) { $('rail').replaceChildren();renderGrid(); }
  if(Date.now()-lastCheck>15000) verify();
});
$('tiles').onscroll=()=>{ cancelAnimationFrame(drawTimer);drawTimer=requestAnimationFrame(renderGrid); };
window.onresize=()=>grid?renderGrid():transform();
$('toggle').onclick=toggleGrid;
$('next').onclick=()=>go(position+1);$('prev').onclick=()=>go(position-1);
$('seek').oninput=event=>go(+event.target.value-1);
$('stage').onpointerdown=startGesture;
$('stage').onpointermove=moveGesture;
$('stage').onpointercancel=cancelGesture;
$('stage').onpointerup=endGesture;
$('exit').onpointerdown=startExitHold;
$('exit').onpointerup=$('exit').onpointercancel=$('exit').onlostpointercapture=cancelExitHold;
document.onkeydown=event=>{
  if(event.key==='Escape') handleBack();
  if (!ready || grid || event.target.id==='seek') return;
  if(event.key==='ArrowLeft') go(position-1);
  if(event.key==='ArrowRight') go(position+1);
  if(event.key==='Home') go(0);
  if(event.key==='End') go(items.length-1);
};
$('help').onclick=()=>show('guide');$('done').onclick=home;$('cancel').onclick=cancelReview;
$('refresh').onclick=()=>loadAlbum(source);
$('start').onclick=()=>begin(items===savedSet?savedPosition:0);
$('continueViewing').onclick=continueViewing;
$('newSet').onclick=startNewSet;
$('addMore').onclick=()=>Native.pick();
$('open').onclick=()=>{ if(Native.onDevice) Native.pick(); else $('files').click(); };
$('openAlbum').onclick=()=>loadAlbum($('url').value);
$('files').onchange=event=>chooseFiles(event.target.files);
async function init() {
  if(!Native.onDevice) {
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
// Native calls the page only through this object, so freezing it keeps that surface fixed.
window.GlimpseBridge=Object.freeze({
  collectionChanged:picked=>collectionChanged(picked),
  clipClosed:clip=>clipClosed(clip),
  setSafeArea:(top,right,bottom,left)=>setSafeArea(top,right,bottom,left),
  move:direction=>go(position+direction),
  showTip:text=>tip(text),
  canAcceptShare:()=>!reading && !source,
  handleBack:()=>handleBack()
});
init();
