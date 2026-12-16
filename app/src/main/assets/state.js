'use strict';
let items=[],position=0,grid=false,session=0,controller,source,ready=false,reading=false;
let complete=false,busy=false,lastCheck=0,watcher,tipTimer,holdTimer,drawTimer;
let pointers=new Map(),zoom=1,x=0,y=0,startPoint,pinch,lastTap=null;
const cache=new Map();
let autoplay=false,autoplayed=null,clipCount=0,activeClip=null,currentPanel='home',panelBeforeSettings='home';
let detailImage=null;
let savedSet=[],savedPosition=0,starting=true;
let newSetTimer=null,positionTimer=null,seekTimer=null,collectionRequest=0,collectionShown=0,arrivalPending=false;
