'use strict';
const item=n=>['item-'+n,['https://lh3.googleusercontent.com/pw/p'+n,2560,1440],1700000000,'value',0,1710000000];
function first(rows,token=null) {
  return '<script>var AF_dataServiceRequests={"ds:9":{id:"snAcKc",ext:5,request:["book",null,null,"share_key"]}};<\/script>'+
    '<script>AF_initDataCallback({key:"ds:3",data:[null,[[1]],null]});<\/script>'+
    '<script>AF_initDataCallback({key:"ds:9",hash:"9",data:'+JSON.stringify([null,rows,token])+',sideChannel:{}});<\/script>';
}
function next(rows,token=null) {
  const payload=JSON.stringify([null,rows,token]);
  return ")]}'\n\n910\n"+JSON.stringify([['wrb.fr','snAcKc',payload,null,null,'generic']])+'\n';
}
function album(count) {
  return req=>{
    let offset=0;
    if (req.body) {
      const record=JSON.parse(new URLSearchParams(req.body).get('f.req'))[0][0];
      const [id,token,blank,key]=JSON.parse(record[1]);
      if (id!=='book'||key!=='share_key'||blank!==null||record[0]!=='snAcKc'||!req.url.endsWith('%2Fbook')) throw Error('wrong request');
      offset=Number(token.split(':')[1]);
    }
    const rows=Array.from({length:Math.min(300,count-offset)},(_,i)=>item(i+offset));
    return (offset?next:first)(rows,offset+300<count?'at:'+(offset+300):null);
  };
}
module.exports={item,first,next,album,url:'https://photos.app.goo.gl/FakeAlbum_123'};
