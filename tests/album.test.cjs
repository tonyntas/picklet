'use strict';
const {test}=require('node:test');
const assert=require('node:assert/strict');
const Album=require('../app/src/main/assets/album.js');
const {first,next,item,album,url}=require('./fixtures.cjs');
async function collect(fn) {
  const rows=[];
  for await(const batch of Album.pages(url,fn)) rows.push(...batch.items);
  return rows;
}
test('accept a single album link with optional share text',()=>{
  assert.equal(Album.link('Our trip\n'+url),url);
  const long='https://photos.google.com/share/Test_ABC?key=abc-de';
  assert.equal(Album.link(long),long);
  for (const v of ['https://photos.app.goo.gl.example.org/book','http://photos.app.goo.gl/b','https://photos.google.com/album/abc','https://example.com@photos.app.goo.gl/book',url+' '+url]) assert.throws(()=>Album.link(v));
});
for(const count of [1,299,300,301,1212,5000,20000]) test('progressive load '+count, async()=>{
  const serve=album(count);
  let pages=0,n=0,requests=0;
  for await(const page of Album.pages(url,req=>{requests++;return serve(req);})){
    pages++;
    assert.equal(requests,pages);
    assert.equal(page.page,pages);
    assert.ok(page.items.length<=300);
    for(const entry of page.items) assert.equal(entry.id,'item-'+n++);
    assert.equal(page.done,count===n);
    assert.equal(page.total,n);
  }
  assert.equal(n,count);
  assert.equal(pages,Math.ceil(count/300));
});
const failures=[
  ['repeated token, first page',()=>first([item(0)],'same'),'FORMAT'],
  ['repeated token, continuation',request=>request.body?next([item(1)],'same'):first([item(0)],'same'),'FORMAT'],
  ['unexpected host',()=>first([item(0),['id',['https://example.com/download']]]),'FORMAT'],
  ['bad row',()=>first([item(1),{}]),'FORMAT'],
  ['sign-in page',()=>'<html>sign in</html>','FORMAT'],
  ['broken continuation',request=>request.body?'error':first([item(0)],'next'),'FORMAT'],
  ['denial',()=>{throw Error('ACCESS');},'ACCESS'],
  ['empty album',()=>first([]),'EMPTY'],
  ['more than 20,000 items',album(20001),'FORMAT']
];
for(const [name,serve,expectedError] of failures) test('reject '+name,async()=>{
  await assert.rejects(collect(serve),{message:expectedError});
});
test('ignore repeated photos and retain video',async()=>{
  const movie=item(1);movie[9]={'76647426':[1]};
  const rows=await collect(req=>req.body?next([item(0),item(2)]):first([item(0),movie],'next'));
  assert.deepEqual(rows.map(x=>x.id),['item-0','item-1','item-2']);
  assert.equal(rows[1].video,true);
});
test('never execute script from page',async()=>{
  const html=first([item(3)]).replace('sideChannel:{}','sideChannel:(globalThis.BAD=1)');
  assert.equal((await collect(()=>html)).length,1);
  assert.equal(globalThis.BAD,undefined);
});
test('abort halts load before next request',async()=>{
  const abort=new AbortController();
  const iter=Album.pages(url,album(5000),abort.signal);
  await iter.next();abort.abort();
  await assert.rejects(iter.next(),/CANCELLED/);
});
