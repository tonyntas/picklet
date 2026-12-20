'use strict';
const launch=new URLSearchParams(location.search);
const appVersion=launch.get('version');
if(appVersion) $('version').textContent='v'+appVersion;
$('settingsButton').onclick=openSettings;
$('settingsDone').onclick=()=>show(panelBeforeSettings);
$('settingsPrivacy').onclick=$('guidePrivacy').onclick=openPrivacy;
$('privacyDone').onclick=()=>show(panelBeforePrivacy);
$('autoplay').onchange=changeAutoplay;
$('playClip').onclick=playCurrent;
$('movieClose').onclick=closeVideo;$('movie').onended=closeVideo;
// The WebView can drop decoded tiles while the screen is locked, so rebuild them on return.
document.addEventListener('visibilitychange',()=>{
  if(document.hidden) return sendPosition();
  if(grid) { $('rail').replaceChildren();renderGrid(); }
});
$('tiles').onscroll=()=>{ cancelAnimationFrame(drawTimer);drawTimer=requestAnimationFrame(renderGrid); };
window.onresize=()=>grid?renderGrid():transform();
$('toggle').onclick=toggleGrid;
$('next').onclick=()=>go(position+1);$('prev').onclick=()=>go(position-1);
$('seek').oninput=dragSeek;
$('seek').onchange=releaseSeek;
$('stage').onpointerdown=startGesture;
$('stage').onpointermove=moveGesture;
$('stage').onpointercancel=$('stage').onlostpointercapture=cancelGesture;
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
$('start').onclick=()=>begin(items===savedSet?savedPosition:0);
$('continueViewing').onclick=continueViewing;
$('newSet').onclick=startNewSet;
$('addMore').onclick=()=>Native.pick();
$('open').onclick=()=>{ if(Native.onDevice) Native.pick(); else $('files').click(); };
$('files').onchange=event=>chooseFiles(event.target.files);
async function init() {
  try { await startUp(); }
  finally { starting=false; }
}
async function startUp() {
  if(!Native.onDevice) {
    $('guide').innerHTML='<h2>Offline preview</h2><p>Pick photos or videos from your device. This preview needs no connection. Sharing from other apps is available in the Android app only.</p><h3>While viewing</h3><p>Swipe to move, double-tap to zoom or tap the yellow grid to jump to any picture. Use the arrows or the slider for large selections.</p><p>Hold the padlock for two seconds to return. This preview does not lock your device.</p><button class="primary" id="returnHome">Got it</button><button class="quiet" id="guidePrivacy">Privacy policy</button>';
    $('returnHome').onclick=home;$('guidePrivacy').onclick=openPrivacy;
    $('intro').textContent='Browse photos and videos from this device in a read-only viewer.';
    $('note').textContent='Offline preview · Your pictures stay on this device.';
    return;
  }
  $('intro').textContent='Show a child only the photos and videos you pick.';
  $('shareTip').hidden=false;
  $('note').textContent='Picklet never goes online. It keeps a list of what you choose, never copies of your photos.';
  const shared=Number(launch.get('shared'));
  if(shared>0) showPreparing(shared);
  await loadPreferences();
  const shown=await collectionChanged(false);
  // Native reloads the page with resume=1 after it was torn down mid-viewing, so the child is not left on the home screen.
  // Items that have just arrived land on review instead, and a reply that was overtaken leaves the choice to the winner.
  if(shown && launch.get('resume')==='1' && currentPanel==='home' && savedSet.length) continueViewing();
}
// Native calls the page only through this object, so freezing it keeps that surface fixed.
window.PickletBridge=Object.freeze({
  collectionChanged:picked=>collectionChanged(picked),
  clipClosed:clip=>clipClosed(clip),
  setSafeArea:(top,right,bottom,left)=>setSafeArea(top,right,bottom,left),
  move:direction=>go(position+direction),
  showTip:text=>tip(text),
  canAcceptShare:()=>!reading,
  handleBack:()=>handleBack()
});
init();
