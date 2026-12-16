'use strict';
function geometry() {
  const width=$('tiles').clientWidth-8,columns=Math.max(3,Math.floor(width/125));
  return {columns,step:width/columns};
}
function renderGrid() {
  if(!grid || !ready) return;
  const {columns,step}=geometry(), tiles=$('tiles'),rail=$('rail');
  if(step<=0) return;
  const start=Math.max(0,Math.floor(tiles.scrollTop/step)-1)*columns;
  const stop=Math.min(items.length,(Math.ceil((tiles.scrollTop+tiles.clientHeight)/step)+1)*columns);
  rail.style.height=Math.ceil(items.length/columns)*step+'px';
  const visible=new Map();
  for (const button of [...rail.children]) {
    const index=Number(button.dataset.index);
    if(index<start || index>=stop) button.remove();
    else visible.set(index,button);
  }
  for(let index=start;index<stop;index++) {
    let button=visible.get(index);
    if(!button) {
      button=document.createElement('button');button.dataset.index=index;
      button.setAttribute('aria-label',(items[index].video?'Video ':'Picture ')+count(index+1));
      const image=new Image(),label=document.createElement('span');
      image.alt='';if(!(items[index].video && items[index].file)) image.src=imageURL(items[index],true);
      label.textContent=(items[index].video?'▶  ':'')+count(index+1);
      button.append(image,label);button.className=index===position?'active':'';
      button.onclick=()=>{position=index;toggleGrid();};
      rail.append(button);
    }
    button.style.cssText='width:'+(step-5)+'px;height:'+(step-5)+'px;left:'+(index%columns*step)+'px;top:'+Math.floor(index/columns)*step+'px';
  }
}
function toggleGrid() {
  if(!ready) return;
  grid=!grid;
  if(grid) {closeVideo();$('playClip').hidden=true;detailImage=null;}
  $('reader').classList.remove('clean');$('tiles').hidden=!grid;$('stage').hidden=grid;$('bottom').hidden=grid;
  $('viewIcon').setAttribute('href',grid?'#photoIcon':'#gridIcon');
  $('toggle').setAttribute('aria-label',grid?'Back to picture':'All pictures');
  if(grid) {
    counter();renderGrid();const {columns,step}=geometry();
    $('tiles').scrollTop=Math.floor(position/columns)*step;renderGrid();
  } else { $('rail').replaceChildren();paint(); }
}
