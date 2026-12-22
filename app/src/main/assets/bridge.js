'use strict';
// Native applies only the newest panel change, because each request is served on its own thread and can overtake another.
let systemBarsSequence=0;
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
    systemBarsSequence++;
    fetch('/system-bars?visible='+(visible?'1':'0')+'&sequence='+systemBarsSequence).catch(()=>{});
  },
  async isMotion(item) {
    const response=await fetch('/motion?index='+item.local+'&set='+(item.generation||0));
    return await response.text()==='1';
  },
  play(clip,mode,clipId) {
    const request=new URLSearchParams({index:clip.local,set:String(clip.generation||0),mode,clip:clipId});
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
  pick() {
    location.href='/pick';
  },
  finish() {
    location.href='/finish';
  }
};
