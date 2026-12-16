'use strict';
if (!Element.prototype.replaceChildren) Element.prototype.replaceChildren=function(...nodes){ this.textContent=""; this.append(...nodes); };
const $=id=>document.getElementById(id);
const count=number=>number.toLocaleString('en-GB');
const itemCount=number=>count(number)+' item'+(number===1?'':'s');
const nextFrame=()=>new Promise(resolve=>requestAnimationFrame(resolve));
const say=text=>{$('notice').textContent=text;$('notice').hidden=!text;};
function setSafeArea(top,right,bottom,left) {
  const style=document.documentElement.style;
  style.setProperty('--safe-top',top+'px');style.setProperty('--safe-right',right+'px');
  style.setProperty('--safe-bottom',bottom+'px');style.setProperty('--safe-left',left+'px');
}
function tip(text) {
  clearTimeout(tipTimer);
  $('hint').textContent=text;$('hint').hidden=!text;
  if(text) tipTimer=setTimeout(()=>$('hint').hidden=true,2200);
}
