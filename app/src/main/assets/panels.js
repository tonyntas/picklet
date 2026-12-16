'use strict';
function show(panel) {
  currentPanel=panel;
  $('landing').hidden=panel==='reader';
  $('reader').hidden=panel!=='reader';
  for(const name of ['home','guide','review','settings']) $(name).hidden=name!==panel;
  $('help').hidden=panel!=='home';
  $('settingsButton').hidden=!Native.onDevice || (panel!=='home' && panel!=='review');
  if(Native.onDevice) Native.setSystemBarsVisible(panel!=='reader');
  say('');window.scrollTo(0,0);
}
function openSettings() {
  panelBeforeSettings=currentPanel;
  $('autoplay').checked=autoplay;
  show('settings');
}
function changeAutoplay(event) {
  autoplay=event.target.checked;
  Native.savePreferences(autoplay);
}
async function loadPreferences() {
  try {
    const preferences=await Native.preferences();
    autoplay=preferences.autoplay===true;
  } catch { autoplay=false; }
}
function chooseSet(list) {
  if(list.length<2) return direct(list);
  clear();items=list;complete=true;show('review');updateReview();
}
function chooseFiles(files) {
  chooseSet(classify([...files].filter(isMediaFile).map(file=>({file,name:file.name,mime:file.type}))));
}
function clearImages() {
  $('frame').replaceChildren();$('samples').replaceChildren();$('rail').replaceChildren();
  for (const image of cache.values()) image.removeAttribute('src');
  cache.clear();
  for (const item of items) if(item.objectUrl) { URL.revokeObjectURL(item.objectUrl);delete item.objectUrl; }
}
function clear() {
  closeVideo();detailImage=null;autoplayed=null;
  $('playClip').hidden=$('preparing').hidden=$('visitOnly').hidden=$('addMore').hidden=true;
  session++;
  controller?.abort();clearInterval(watcher);clearTimeout(holdTimer);cancelAnimationFrame(drawTimer);
  clearTimeout(seekTimer);seekTimer=null;
  $('exit').classList.remove('holding');clearImages();items=[];source=null;complete=busy=reading=grid=ready=false;
  $('url').value='';$('files').value='';lastTap=null;pointers.clear();tip('');
  $('reader').classList.remove('clean');$('tiles').hidden=true;$('bottom').hidden=false;$('stage').hidden=false;
  $('viewIcon').setAttribute('href','#gridIcon');$('toggle').setAttribute('aria-label','All pictures');
}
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
  $('addMore').hidden=!Native.onDevice;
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
// Replies can arrive out of order, and an older one would bring back a set that has since changed.
// Only the reply that took a share reports it, so an ignored reply hands that arrival to the winner, or asks again
// when the winner is already showing because it may have been read before the share was added.
async function collectionChanged(picked) {
  const request=++collectionRequest;
  if(picked) arrivalPending=true;
  try {
    const data=await Native.initialise();
    if(data.shared>0) arrivalPending=true;
    if(request!==collectionRequest)
      return arrivalPending && collectionShown===collectionRequest?collectionChanged(false):false;
    const arrived=takeArrival(request);
    if(data.error) throw Error('FORMAT');
    if(data.text) { home();$('url').value=Album.link(data.text);$('album').open=true;return true; }
    showCollection(data,arrived);
    return true;
  } catch(error) {
    if(request!==collectionRequest) return false;
    takeArrival(request);fail(error);
    return true;
  }
}
function takeArrival(request) {
  const arrived=arrivalPending;
  arrivalPending=false;collectionShown=request;
  return arrived;
}
function continueViewing() {
  clear();items=savedSet;complete=true;begin(savedPosition);
}
function resetNewSet() {
  clearTimeout(newSetTimer);newSetTimer=null;
  $('newSet').textContent='Start a new set';
}
// Clearing hands every item's access back to Android and cannot be undone, so it takes a second tap.
async function startNewSet() {
  if(!newSetTimer) {
    $('newSet').textContent='Tap again to remove all '+itemCount(savedSet.length);
    newSetTimer=setTimeout(resetNewSet,4000);
    return;
  }
  resetNewSet();
  if(!Native.onDevice) { savedSet=[];savedPosition=0;home();return; }
  if(!await succeeded(Native.clearSet())) return say('Could not clear the set. Please try again.');
  await collectionChanged(false);
  Native.pick();
}
// The batch is saved as soon as it arrives, so cancelling the review must take it out again.
async function cancelReview() {
  if(!Native.onDevice || items!==savedSet) return home();
  if(!await succeeded(Native.discardBatch())) return say('Could not cancel this batch. Please try again.');
  await collectionChanged(false);
}
// Native changes nothing when it cannot save, so a failed request leaves the page where it is.
function succeeded(request) {
  return request.then(response=>response.ok,()=>false);
}
function end() {
  if(Native.onDevice) Native.finish();
  else home();
}
// Until start-up settles the page shows home even when it is about to resume viewing, so Back must not end the session.
function handleBack() {
  if(starting) return tip('Hold the padlock to finish');
  if(!$('movie').hidden) return closeVideo();
  if(grid) return toggleGrid();
  switch(currentPanel) {
    case 'reader': $('reader').classList.remove('clean');tip('Hold the padlock to finish');break;
    case 'settings': show(panelBeforeSettings);break;
    case 'review': cancelReview();break;
    case 'guide': home();break;
    case 'home': end();break;
  }
}
function fail(error) {
  const locked=reading,link=source;
  if(locked && Native.onDevice) Native.stopAll();
  clear();
  const message = {
    LINK:'Use a single Google Photos shared album link.',
    ACCESS:'This album is no longer available. Check link sharing in Google Photos.',
    EMPTY:'No supported media were found in this selection.',
    CHANGE:'The album has changed. Ask a parent to open it again.',
    NETWORK:'Could not check this album. Check your connection and open it again.',
    FORMAT:'The full album could not be verified. Try sharing the pictures directly.'
  }[error.message] || 'Could not open this selection. Please try again.';
  if(locked) {
    reading=true;show('reader');$('bottom').hidden=true;$('toggle').hidden=true;$('index').textContent='Viewing paused';
    $('missing').textContent=message;$('missing').hidden=false;return;
  }
  if(link) $('url').value=link;
  show('home');say(message);
}
async function transport(request,signal) {
  if(!Native.onDevice) throw Error('NETWORK');
  return Native.fetchAlbumData(request,signal);
}
function updateReview() {
  $('total').textContent=items.length?itemCount(items.length):'Opening album…';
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
  const image=new Image();image.alt='';
  if(item.video) image.onerror=()=>image.replaceWith(videoLabel());
  image.src=imageURL(item,true);
  return image;
}
function showPreparing(total) {
  show('review');
  $('preparing').hidden=false;
  $('total').textContent='Preparing '+itemCount(total)+'…';
  $('details').textContent='Reading your selection. Large selections can take a moment.';
  $('start').disabled=true;$('refresh').hidden=true;
}
async function loadAlbum(input) {
  const before=items.map(item=>item.id);
  clear();
  const loadSession=session;controller=new AbortController();source=input;
  show('review');updateReview();
  try {
    for await(const batch of Album.pages(input,transport,controller.signal)) {
      if (loadSession!==session) return;
      items.push(...batch.items);complete=batch.done;
      if (complete && !items.length) throw Error('EMPTY');
      if (reading) { counter();if(grid) renderGrid(); }
      else updateReview();
      if (batch.page===1) await nextFrame();
    }
    if (loadSession!==session) return;
    if(!reading && before.length) {
      const previous=new Set(before), current=new Set(items.map(item=>item.id));
      const added=items.filter(item=>!previous.has(item.id)).length,removed=before.filter(id=>!current.has(id)).length;
      $('details').textContent=count(added)+' added · '+count(removed)+' removed. Check the selection before handing over.';
    }
    lastCheck=Date.now();
  } catch(error) { if(loadSession===session) fail(error); }
}
// Re-check access on return and periodically. Changed or unverifiable sessions stop.
// Only the parent's initial load can extend an album as pages arrive.
async function verify() {
  if(!reading || !source || !complete || busy || document.hidden) return;
  const verifySession=session;
  busy=true;
  try {
    let index=0;
    for await(const batch of Album.pages(source,transport,controller.signal)) {
      if (verifySession!==session) return;
      for (const item of batch.items) {
        if (items[index]?.id!==item.id) throw Error('CHANGE');
        items[index++].src=item.src;
      }
    }
    if(index!==items.length) throw Error('CHANGE');
    lastCheck=Date.now();
  } catch(error) { if(verifySession===session) fail(error); }
  finally { if(verifySession===session) busy=false; }
}
