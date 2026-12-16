'use strict';
function clipClosed(clip) {
  if(activeClip===clip) activeClip=null;
}
// Each native clip carries an id so a late stop request cannot close the clip that replaced it.
function stopNativeClip() {
  if(activeClip===null) return;
  Native.stopClip(activeClip);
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
function mediaControls() {
  const item=items[position];
  $('playClip').hidden=true;
  if(item.video || item.paired || item.motion) {
    $('playClip').textContent=item.video?'▶  Play video':item.paired?'▶  Paired clip':'▶  Motion';
    $('playClip').hidden=false;
    autoplayCurrent(item);
  } else if(Native.onDevice && item.local!=null && !item.checked) {
    item.checked=true;
    Native.isMotion(item).then(motion=>{
      item.motion=motion;
      if(item.motion && items[position]===item && !grid) mediaControls();
    }).catch(()=>{});
  }
}
function autoplayCurrent(item) {
  if(!Native.onDevice || !autoplay || !ready || grid || autoplayed===item || items[position]!==item) return;
  autoplayed=item;
  playCurrent();
}
function playCurrent() {
  const item=items[position],clip=item.paired||item;
  if(Native.onDevice) {
    stopNativeClip();
    activeClip=String(++clipCount);
    Native.play(clip,item.video?'video':'motion',activeClip);
    return;
  }
  const player=$('movie');
  player.hidden=false;$('movieClose').hidden=false;
  player.src=imageURL(clip);
  player.play().catch(()=>{closeVideo();tip('Video format unavailable in this browser');});
}
function detail() {
  if(!Native.onDevice || zoom<=1 || detailImage || !ready || items[position]?.video) return;
  const item=items[position], full=new Image();
  detailImage=full;
  full.onload=()=>{
    if(detailImage===full && zoom>1 && items[position]===item && !grid) {
      $('frame').replaceChildren(full);transform();
    }
  };
  full.src=imageURL(item,false)+'&size=detail';
}
function begin(start=0) {
  if(!items.length) return;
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
function pictureNumber(index) {
  return count(index+1)+' / '+count(items.length)+(complete?'':'…');
}
function counter() {
  $('index').textContent=grid?itemCount(items.length)+(complete?'':'…'):pictureNumber(position);
  $('seek').max=String(items.length);$('seek').value=String(position+1);
  $('prev').disabled=position===0;$('next').disabled=position===items.length-1;
}
// Loading a full picture for every step of a drag would stall a large set, so only a pause or release loads one.
function dragSeek(event) {
  const index=+event.target.value-1;
  $('index').textContent=pictureNumber(index);
  clearTimeout(seekTimer);
  seekTimer=setTimeout(()=>{seekTimer=null;go(index);},150);
}
function releaseSeek(event) {
  clearTimeout(seekTimer);seekTimer=null;
  go(+event.target.value-1);
}
function transform() {
  detail();
  const image=$('frame').firstChild;if(!image) return;
  const frame=$('frame'),width=frame.clientWidth,height=frame.clientHeight;
  const imageWidth=image.naturalWidth||width,imageHeight=image.naturalHeight||height;
  const fit=Math.min(width/imageWidth,height/imageHeight);
  const limitX=Math.max(0,(imageWidth*fit*zoom-width)/2),limitY=Math.max(0,(imageHeight*fit*zoom-height)/2);
  x=Math.min(limitX,Math.max(-limitX,x));y=Math.min(limitY,Math.max(-limitY,y));
  image.style.transform='translate('+x+'px,'+y+'px) scale('+zoom+')';
}
function paint() {
  detailImage=null;closeVideo();autoplayed=null;
  rememberPosition();
  zoom=1;x=y=0;counter();mediaControls();
  for (const [key,image] of cache) if(Math.abs(key-position)>1) {
    image.removeAttribute('src');cache.delete(key);
  }
  $('missing').hidden=true;
  for (const index of [position,position+1,position-1]) {
    if(!items[index]) continue;
    let image=cache.get(index);
    if(!image) {
      image=new Image();image.alt='Picture '+(index+1);image.decoding='async';
      image.onerror=()=>{if(cache.get(index)===image && position===index && !items[index].video) showMissing();};
      image.onload=()=>{if(position===index) transform();};
      if(!(items[index].file && items[index].video)) image.src=imageURL(items[index]);
      else image.alt='';
      cache.set(index,image);
    }
    if(index===position) {
      $('frame').replaceChildren(image);transform();
      if(image.complete && !image.naturalWidth && !items[index].video) showMissing();
    }
  }
}
// Album sessions are online and re-read each time, so only the saved set keeps its place.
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
  if(Native.onDevice) Native.savePosition(savedPosition);
}
function showMissing() {
  $('missing').textContent=navigator.onLine===false?'Not available offline':'Picture unavailable';
  $('missing').hidden=false;
}
function go(index) { if(ready && index>=0 && index<items.length && index!==position){position=index;paint();} }
function startGesture(event) {
  if (!ready) return;
  $('stage').setPointerCapture(event.pointerId);
  const point={x:event.clientX,y:event.clientY};pointers.set(event.pointerId,point);
  if(pointers.size===1) startPoint={...point,panX:x,panY:y};
  else {
    startPoint=null;lastTap=null;
    const [first,second]=pointers.values();pinch=zoom/Math.max(1,Math.hypot(first.x-second.x,first.y-second.y));
  }
}
function moveGesture(event) {
  if(!pointers.has(event.pointerId)) return;
  pointers.set(event.pointerId,{x:event.clientX,y:event.clientY});
  if(pointers.size>=2) {
    const [first,second]=pointers.values();
    zoom=Math.min(4,Math.max(1,pinch*Math.hypot(first.x-second.x,first.y-second.y)));transform();
  } else if(startPoint && zoom>1) {
    x=startPoint.panX+event.clientX-startPoint.x;y=startPoint.panY+event.clientY-startPoint.y;transform();
  }
}
function cancelGesture(event) {
  pointers.delete(event.pointerId);startPoint=null;
}
function endGesture(event) {
  pointers.delete(event.pointerId);
  if(!ready || !startPoint) return;
  const deltaX=event.clientX-startPoint.x,deltaY=event.clientY-startPoint.y;
  startPoint=null;
  if(zoom===1 && Math.abs(deltaX)>38 && Math.abs(deltaX)>Math.abs(deltaY)) {lastTap=null;go(position-Math.sign(deltaX));return;}
  if(Math.hypot(deltaX,deltaY)>12) return;
  if(lastTap && Date.now()-lastTap.time<330 && Math.hypot(lastTap.x-event.clientX,lastTap.y-event.clientY)<50) {
    zoom=zoom>1?1:2.5;x=(innerWidth/2-event.clientX)*(zoom-1);y=(innerHeight/2-event.clientY)*(zoom-1);
    transform();lastTap=null;
  } else lastTap={time:Date.now(),x:event.clientX,y:event.clientY};
  $('reader').classList.toggle('clean');
}
function startExitHold(event) {
  clearTimeout(holdTimer);$('exit').setPointerCapture(event.pointerId);
  $('exit').classList.add('holding');tip('Hold for 2 seconds to finish');
  holdTimer=setTimeout(()=>{ $('exit').classList.remove('holding');end(); },2000);
}
function cancelExitHold() {
  clearTimeout(holdTimer);$('exit').classList.remove('holding');
}
