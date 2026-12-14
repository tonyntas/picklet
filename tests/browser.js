// These tests exercise the actual DOM, decoder and event handlers. No network.
async function run() {
  const results=[];
  function check(ok,title) {
    if(!ok) throw Error(title);
    results.push('PASS  '+title);
  }
  $('demo').click();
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
  $('stackStart').click();
  check(stack && $('strip').childElementCount===3,'Stack strip');
  $('strip').children[1].click();
  check(position===1 && !$('playClip').hidden,'Video in mixed stack');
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
  let release;
  const barrier=new Promise(resolve=>{release=resolve;});
  transport=async req=>{if(req.body) await barrier;return album(5000)(req);};
  const load=loadAlbum(module.exports.url);
  await nextFrame();await nextFrame();
  check(items.length===300 && !complete && !$('start').disabled,'First page available early');
  begin();release();await load;
  check(ready && items.length===5000 && complete,'Background pages while viewing');
  home();
  transport=async req=>album(5000)(req);
  await loadAlbum(module.exports.url);
  check(items.length===5000 && complete && !$('start').disabled,'17-page album ready');
  transport=async req=>album(5001)(req);
  await loadAlbum(module.exports.url);
  check($('details').textContent.includes('1 added'),'Parent refresh detects additions');
  transport=async req=>album(5000)(req);
  await loadAlbum(module.exports.url);
  check($('details').textContent.includes('1 removed'),'Parent refresh detects removals');
  begin();await verify();
  check(ready && items.length===5000,'Unchanged session continues');
  transport=async req=>album(4999)(req);
  await verify();
  check(!items.length && !cache.size && reading && !$('missing').hidden && $('landing').hidden, 'Changed album stops viewing');
  home();transport=async req=>album(400)(req);
  await loadAlbum(module.exports.url);begin();transport=async()=>{throw Error('ACCESS');};await verify();
  check(!cache.size && !$('missing').hidden && $('landing').hidden,'Revoked permission clears photos');
  home();transport=async req=>req.body?'bad page':album(400)(req);
  await loadAlbum(module.exports.url);
  check(!items.length && !$('notice').hidden,'Broken continuation clears partial results');
  console.log('GLIMPSE PASS '+results.length);
  return results.join('\n');
}
run().catch(e=>'FAIL '+e.message+' '+e.stack).then(result=>{
  document.body.textContent=result;document.body.style.cssText='white-space:pre-line;font:15px/1.8 sans-serif;padding:18px';
});
