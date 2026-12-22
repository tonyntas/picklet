// These tests exercise the actual DOM, decoder and event handlers. No network.
// Generated landscapes give the viewer real image data without any files.
function scene(i) {
  const palettes=[['#86c6cc','#fff1c7','#fff6b0','#719f91','#376e61','#134a45'],
    ['#ffb997','#ffebbc','#ffef9b','#c58166','#9a554a','#563b49'],
    ['#9bbcd3','#f3d6c9','#fff5d9','#8b85a0','#465b80','#18394d'],
    ['#ffc781','#fff2c4','#fff2b9','#a6a769','#527956','#214c45']];
  const [sky,light,sun,far,mid,near]=palettes[i%4], shift=Math.sin(i*2.6)*64;
  const cx=410+shift*2.9, cy=185+Math.cos(i)*65;
  let trees='';
  for(let n=0;n<16;n++) {
    let px=(n<8?n*37:800-(n-8)*34), py=500+Math.sin(n)*25, h=95+Math.cos(n*3.8+i)*45;
    trees+='<path fill="'+near+'" d="M'+px+' '+(py-h)+'l-37 '+h+'h74Z"/>';
  }
  const vector='<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 800 600" width="1200" height="900">'+
   '<defs><linearGradient id="sky" x2="0" y2="1"><stop stop-color="'+sky+'"/><stop offset="1" stop-color="'+light+'"/></linearGradient></defs>'+
   '<rect width="800" height="600" fill="url(#sky)"/><circle cx="'+cx+'" cy="'+cy+'" r="84" fill="'+sun+'"/>'+
   '<path d="M0 340L144 173L300 336L'+(502+shift)+' 208L640 314L800 217V450H0" fill="'+far+'"/>'+
   '<path d="M0 250Q200 '+(256+shift)+' 421 387Q600 315 800 330V440H0" fill="'+mid+'"/>'+
   '<path d="M0 398H800V600H0" fill="'+sky+'"/><path d="M0 396H800L423 410L555 421L239 437L481 416Z" fill="'+light+'"/>'+
   '<path d="M0 458Q160 427 396 540Q581 '+(485+shift)+' 800 440V600H0" fill="'+near+'"/>'+trees+
   '<path transform="translate('+shift+' 0)" d="M197 140q18 -1 24 9q6 -10 24 -11M235 105q12 0 17 7q6 -8 16 -9M278 132q10 -2 13 5q4 -6 14 -7" fill="none" stroke="'+near+'" stroke-width="5" stroke-linecap="round"/></svg>';
  return 'data:image/svg+xml;charset=utf-8,'+encodeURIComponent(vector);
}
const nextFrame=()=>new Promise(resolve=>requestAnimationFrame(resolve));
const productionImageURL=imageURL;
imageURL=(item,tile)=>item.demo!=null?scene(item.demo):productionImageURL(item,tile);
// Pretends to be on the phone, recording each native call. Every fake answers the way the real method does.
function onDevice(overrides={}) {
  const original={...Native},calls=[];
  const fakes={
    initialise:async()=>({media:[],position:0,visitOnly:0,shared:0}),
    preferences:async()=>({autoplay:false}),
    savePreferences:()=>{},
    setSystemBarsVisible:()=>{},
    isMotion:async()=>false,
    play:()=>{},
    stopClip:()=>{},
    stopAll:()=>{},
    savePosition:()=>{},
    clearSet:async()=>({ok:true}),
    discardBatch:async()=>({ok:true}),
    pick:()=>{},
    finish:()=>{},
    ...overrides
  };
  for(const name of Object.keys(original)) {
    if(typeof original[name]==='function') Native[name]=(...parameters)=>{calls.push(name);return fakes[name](...parameters);};
  }
  Native.onDevice=true;
  return {calls,restore:()=>Object.assign(Native,original)};
}
async function run() {
  const results=[];
  function check(ok,title) {
    if(!ok) throw Error(title);
    results.push('PASS  '+title);
  }
  const bridgeNames=['collectionChanged','clipClosed','setSafeArea','move','showTip','canAcceptShare','handleBack'];
  check(typeof PickletBridge==='object' && Object.isFrozen(PickletBridge) &&
    bridgeNames.every(name=>typeof PickletBridge[name]==='function'),'Native bridge is complete and frozen');
  check($('album')===null && $('url')===null && $('refresh')===null && typeof Album==='undefined',
    'No album link controls remain');
  direct(Array.from({length:3},(_,i)=>({id:'bridge'+i,demo:i})));
  PickletBridge.move(1);
  const bridgeMovedWhileReading=position===1 && !PickletBridge.canAcceptShare();
  home();
  check(bridgeMovedWhileReading && PickletBridge.canAcceptShare(),'Bridge calls reach the viewer');
  const productionFetch=window.fetch,systemBarsRequests=[];
  window.fetch=address=>{systemBarsRequests.push(new URL(address,location.href).searchParams);return Promise.resolve(new Response(''));};
  try { Native.setSystemBarsVisible(false);Native.setSystemBarsVisible(true);Native.setSystemBarsVisible(false); }
  finally { window.fetch=productionFetch; }
  const sequences=systemBarsRequests.map(request=>Number(request.get('sequence')));
  check(systemBarsRequests.map(request=>request.get('visible')).join()==='0,1,0' &&
    sequences.every((sequence,index)=>Number.isInteger(sequence) && sequence>0 && (index===0 || sequence>sequences[index-1])),
    'System bar requests carry an increasing sequence');
  direct(Array.from({length:5000},(_,i)=>({id:'sample'+i,demo:i})));
  await $('frame').firstChild.decode();
  check(items.length===5000 && $('frame').offsetWidth>0,'5,000-item sample opened');
  $('next').click();check(position===1, 'Next');
  $('prev').click();check(position===0, 'Previous');
  for(let i=0;i<50;i++)go(i*99);
  go(4999);await $('frame').firstChild.decode();
  check($('next').disabled && position===4999 && cache.size===2, 'Last picture reached');
  go(2500);check(cache.size===3,'Three full-size image elements');
  $('toggle').click();await nextFrame();
  check(grid && $('rail').childElementCount<240 && document.querySelector('#rail .active'), 'Windowed grid');
  handleBack();check(!grid && position===2500 && reading, 'Back stays in viewer');
  const press=(x,y)=>({clientX:x,clientY:y,pointerId:2});
  $('stage').setPointerCapture=()=>{};
  $('stage').onpointerdown(press(200,200));$('stage').onpointerup(press(20,201));
  check(position===2501,'Swipe');
  for(let i=0;i<2;i++){
    $('stage').onpointerdown(press(100,200));$('stage').onpointerup(press(100,200));
  }
  check(zoom>1,'Double tap');
  home();
  check(!cache.size && !items.length && !$('frame').firstChild,'Session cleared');
  const pair=classify([{name:'IMG_1.HEIC',local:0},{name:'IMG_1.MOV',local:1},{name:'trip.mp4',local:2}]);
  check(pair[0].paired===pair[1] && pair.length===3 && pair[2].video,'Pair recognised and originals retained');
  const video=new File([Uint8Array.from(atob(sampleVideo),c=>c.charCodeAt(0))],'demo.webm',{type:'video/webm'});
  chooseSet([{id:0,demo:0},{id:1,file:video,video:true},{id:2,demo:2}]);
  begin();
  check(position===0 && $('index').textContent==='1 / 3','Mixed selection opens normally');
  go(1);
  check(position===1 && !$('playClip').hidden,'Video in mixed selection');
  const started=new Promise(resolve=>{
    $('movie').onplaying=()=>resolve(true);
    setTimeout(()=>resolve(false),1500);
  });
  $('movie').muted=true;
  $('playClip').click();
  check(await started,'WebM test clip playing');
  $('movieClose').click();
  check($('movie').hidden && !$('movie').hasAttribute('src'),'Playback cleared');
  home();
  const tiny=scene(4);
  imageURL=()=>tiny;
  const media=count=>Array.from({length:count},(_,local)=>({local,name:'photo'+local+'.jpg',mime:'image/jpeg'}));
  showCollection({media:media(3),position:1,visitOnly:0,shared:0},false);
  check(!$('home').hidden && !$('continue').hidden && $('continue').textContent.includes('3 items') &&
    $('continue').textContent.includes('picture 2'),'Saved set offers to continue');
  showCollection({media:media(5),position:0,visitOnly:2,shared:2},false);
  check(!$('review').hidden && $('total').textContent==='5 items' &&
    $('visitOnly').textContent==='2 shared items will need sharing again next time','Shared items are flagged as this visit only');
  showCollection({media:[],position:0,visitOnly:0,shared:0},false);
  check(!$('home').hidden && $('continue').hidden,'Empty set hides continue');
  Object.defineProperty(navigator,'onLine',{configurable:true,get:()=>false});
  imageURL=()=>'data:image/png;base64,AAAA';
  direct([{id:'offline',local:0}]);
  await new Promise(resolve=>$('frame').firstChild.addEventListener('error',resolve,{once:true}));
  check(!$('missing').hidden && $('missing').textContent==='Not available offline','Offline picture explains why');
  delete navigator.onLine;home();
  showCollection({media:media(2),position:0,visitOnly:0,shared:0,generation:1},false);
  const firstSetPicture=productionImageURL(savedSet[0]);
  showCollection({media:media(2),position:0,visitOnly:0,shared:0,generation:2},false);
  check(firstSetPicture.includes('set=1') && productionImageURL(savedSet[0]).includes('set=2'),
    'A new set never reuses the previous set\'s picture addresses');
  showCollection({media:media(2),position:0,visitOnly:0,shared:0,lost:2},false);
  check(!$('notice').hidden && $('notice').textContent==='2 items are no longer available and were removed from the set.',
    'Items that lost access are reported');
  showCollection({media:media(4),position:0,visitOnly:3,shared:3},false);
  clear();
  check($('visitOnly').hidden && $('addMore').hidden,'Review notices do not leak into the next review');
  showCollection({media:media(4),position:0,visitOnly:0,shared:0},false);
  $('newSet').click();
  check(savedSet.length===4 && $('newSet').textContent==='Tap again to remove all 4 items','Start a new set asks for a second tap');
  $('newSet').click();
  check(!savedSet.length && $('continue').hidden,'Second tap clears the set');
  const collection=(count,extra={})=>({media:media(count),position:0,visitOnly:0,shared:0,...extra});
  let device=onDevice();
  showCollection(collection(5,{visitOnly:2,shared:2}),false);
  handleBack();await nextFrame();
  check(device.calls.includes('discardBatch'),'Back on review discards the batch');
  device.restore();home();
  device=onDevice();
  showCollection(collection(5,{shared:2}),false);
  openSettings();handleBack();
  check(!$('review').hidden && $('settings').hidden,'Back from settings returns to review');
  device.restore();home();
  device=onDevice({discardBatch:async()=>({ok:false})});
  showCollection(collection(5,{shared:2}),false);
  $('cancel').click();await nextFrame();
  check(!$('review').hidden && savedSet.length===5 && !device.calls.includes('initialise') &&
    $('notice').textContent==='Could not cancel this batch. Please try again.','A failed discard keeps the review');
  device.restore();home();
  device=onDevice({clearSet:async()=>({ok:false})});
  showCollection(collection(4),false);
  $('newSet').click();$('newSet').click();
  await nextFrame();await nextFrame();
  check(!device.calls.includes('pick') && savedSet.length===4 &&
    $('notice').textContent==='Could not clear the set. Please try again.','A failed clear does not open the picker');
  device.restore();savedSet=[];home();
  direct(Array.from({length:5000},(_,i)=>({id:'drag'+i,demo:i})));
  const seek=$('seek');
  for(let value=2;value<=31;value++) { seek.value=String(value);seek.dispatchEvent(new Event('input')); }
  const draggedWithoutLoading=position===0 && $('index').textContent==='31 / 5,000';
  seek.dispatchEvent(new Event('change'));
  check(draggedWithoutLoading && position===30,'Dragging the slider waits before loading pictures');
  home();
  let releaseFirstReply;
  const firstReplyHeld=new Promise(resolve=>{releaseFirstReply=resolve;});
  let replies=0;
  device=onDevice({initialise:()=>++replies===1?
    firstReplyHeld.then(()=>collection(2,{shared:2})):Promise.resolve(collection(3))});
  const slowReply=collectionChanged(true),fastReply=collectionChanged(true);
  await fastReply;releaseFirstReply();await slowReply;
  check(savedSet.length===3,'The latest set reply wins');
  device.restore();savedSet=[];home();
  let releaseSharedReply;
  const sharedReplyHeld=new Promise(resolve=>{releaseSharedReply=resolve;});
  replies=0;
  device=onDevice({initialise:()=>++replies===1?
    sharedReplyHeld.then(()=>collection(2,{shared:2})):Promise.resolve(collection(2))});
  const supersededReply=collectionChanged(false),winningReply=collectionChanged(false);
  await winningReply;releaseSharedReply();await supersededReply;
  check(!$('review').hidden && savedSet.length===2,'A superseded reply keeps the arrival');
  device.restore();savedSet=[];home();
  direct([{id:'only',demo:0}]);toggleGrid();
  check($('index').textContent==='1 item','One grid item is singular');
  home();
  direct(Array.from({length:3},(_,i)=>({id:'capture'+i,demo:i})));
  $('stage').onpointerdown({clientX:200,clientY:200,pointerId:7});
  $('stage').dispatchEvent(new PointerEvent('lostpointercapture',{pointerId:7}));
  $('stage').onpointerdown(press(200,200));$('stage').onpointerup(press(20,201));
  check(position===1,'A lost pointer capture is forgotten');
  home();
  direct([{id:'photo',demo:0},{id:'clip',demo:1,video:true}]);toggleGrid();
  check(document.querySelector('#rail [data-index="0"]').getAttribute('aria-label')==='Picture 1' &&
    document.querySelector('#rail [data-index="1"]').getAttribute('aria-label')==='Video 2','Grid buttons are named');
  home();
  $('files').onchange({target:{files:[new File(['picture'],'a.heic',{type:''})]}});
  check(reading && items.length===1,'Preview keeps files named as photos or videos');
  home();
  device=onDevice({initialise:async()=>({error:true})});
  await collectionChanged(false);
  check(!$('home').hidden && !$('notice').hidden &&
    $('notice').textContent==='This share could not be read. Try choosing the photos and videos in Picklet instead.',
    'An unreadable share explains itself');
  device.restore();savedSet=[];home();
  $('help').click();$('guidePrivacy').click();
  const privacyOpenedFromGuide=!$('privacy').hidden && $('guide').hidden &&
    $('privacy').textContent.includes('16 December 2026');
  $('privacyDone').click();
  const doneReturnedToGuide=!$('guide').hidden && $('privacy').hidden;
  $('guidePrivacy').click();handleBack();
  check(privacyOpenedFromGuide && doneReturnedToGuide && !$('guide').hidden && $('privacy').hidden,
    'Privacy policy opens from the guide and returns');
  home();
  device=onDevice();
  showCollection(collection(5,{shared:2}),false);
  openSettings();$('settingsPrivacy').click();
  const privacyOpenedFromSettings=!$('privacy').hidden && $('settings').hidden;
  handleBack();
  const backReturnedToSettings=!$('settings').hidden && $('privacy').hidden;
  $('settingsDone').click();
  check(privacyOpenedFromSettings && backReturnedToSettings && !$('review').hidden,
    'Privacy policy opens from settings and returns');
  device.restore();savedSet=[];home();
  const deviceCopy={intro:$('intro').textContent,note:$('note').textContent,shareTip:$('shareTip').hidden};
  launch.set('resume','1');
  device=onDevice({initialise:async()=>collection(3,{position:2})});
  await init();
  check(reading && position===2,'Resume reopens the saved set');
  device.restore();savedSet=[];home();
  let releaseResume;
  const resumeHeld=new Promise(resolve=>{releaseResume=resolve;});
  device=onDevice({initialise:()=>resumeHeld.then(()=>collection(3))});
  starting=true;
  const resuming=init();
  await nextFrame();
  PickletBridge.handleBack();
  releaseResume();await resuming;
  check(!device.calls.includes('finish') && reading,'Back during a resume never finishes');
  launch.delete('resume');device.restore();savedSet=[];home();
  $('intro').textContent=deviceCopy.intro;$('note').textContent=deviceCopy.note;
  $('shareTip').hidden=deviceCopy.shareTip;
  console.log('PICKLET PASS '+results.length);
  return results.join('\n');
}
run().catch(e=>{console.log('PICKLET FAIL '+e.message);return 'FAIL '+e.message+' '+e.stack;}).then(result=>{
  document.body.textContent=result;document.body.style.cssText='white-space:pre-line;font:15px/1.8 sans-serif;padding:18px';
});
