'use strict';
const Native={
  onDevice:location.origin==='https://appassets.androidplatform.net',
  async initialise() {
    return (await fetch('/init',{cache:'no-store'})).json();
  },
  async preferences() {
    return (await fetch('/preferences',{cache:'no-store'})).json();
  },
  savePreferences(autoplay) {
    fetch('/preferences?autoplay='+(autoplay?'1':'0'),{cache:'no-store'}).catch(()=>{});
  },
  setSystemBarsVisible(visible) {
    fetch('/system-bars?visible='+(visible?'1':'0')).catch(()=>{});
  },
  async isMotion(item) {
    const response=await fetch('/motion?index='+item.local+'&set='+(item.generation||0));
    return await response.text()==='1';
  },
  play(clip,mode,clipId) {
    const request=new URLSearchParams(clip.src?{url:clip.src}:{index:clip.local});
    if(!clip.src) request.set('set',String(clip.generation||0));
    request.set('mode',mode);
    request.set('clip',clipId);
    location.href='/play?'+request;
  },
  stopClip(clipId) {
    fetch('/stop?clip='+encodeURIComponent(clipId)).catch(()=>{});
  },
  stopAll() {
    fetch('/stop').catch(()=>{});
  },
  savePosition(index) {
    fetch('/position?index='+index,{cache:'no-store'}).catch(()=>{});
  },
  clearSet() {
    return fetch('/clear',{cache:'no-store'});
  },
  discardBatch() {
    return fetch('/discard',{cache:'no-store'});
  },
  async fetchAlbumData(request,signal) {
    const response=await fetch('/data?'+new URLSearchParams(request),{signal,cache:'no-store'}).catch(()=>{throw Error('NETWORK');});
    if(!response.ok) throw Error(response.status===403?'ACCESS':'NETWORK');
    return response.text();
  },
  pick() {
    location.href='/pick';
  },
  finish() {
    location.href='/finish';
  }
};
