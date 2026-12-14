// Optional one-shot live read. Never prints URLs, keys or media identifiers.
// Pipe ONE link you control on stdin. No account sign-in or cookies.
'use strict';
const Album=require('../app/src/main/assets/album.js');
const fs=require('node:fs');
async function get({url,body,referer}) {
  for(let i=0;i<6;i++) {
    const r=await fetch(url,{
      method:body?'POST':'GET',redirect:'manual',signal:AbortSignal.timeout(20000),
      headers:body?{'content-type':'application/x-www-form-urlencoded;charset=UTF-8',referer,origin:'https://photos.google.com'}:{},body
    });
    if(!body && r.status>=300 && r.status<400 && r.headers.get('location')){
      url=Album.link(new URL(r.headers.get('location'),url).href);
      await r.body?.cancel();continue;
    }
    if(!r.ok) throw Error('REQUEST');
    let n=0;const parts=[];
    for await(const chunk of r.body) {
      n+=chunk.length;if (n>12*1024*1024) throw Error('SIZE');
      parts.push(chunk);
    }
    return Buffer.concat(parts).toString('utf8');
  }
  throw Error('LINK');
}
(async()=>{
  const input=fs.readFileSync(0,'utf8').trim();
  let photos=0,videos=0;
  for await(const batch of Album.pages(input,get)) {
    const clips=batch.items.filter(item=>item.video).length;
    videos+=clips;photos+=batch.items.length-clips;
    console.log('Page',batch.page,'·',photos,'photos ·',videos,'videos ·',batch.total,'total items');
  }
  console.log('End of returned pages. Compare the total with Google Photos.');
})().catch(e=>{
  const known=['REQUEST','SIZE','LINK','FORMAT','EMPTY'];
  console.error('Incomplete read.',known.includes(e.message)?e.message:'Connection error.');
  process.exitCode=1;
});
