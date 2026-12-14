'use strict';
const fs=require('node:fs'),path=require('node:path');
const assets=path.join(__dirname,'../app/src/main/assets');
const read=name=>fs.readFileSync(path.join(assets,name),'utf8');
const test=name=>fs.readFileSync(path.join(__dirname,name),'utf8');
let html=read('index.html').replace('<link rel="stylesheet" href="style.css">',()=>'<style>'+read('style.css')+'</style>')
.replace("script-src 'self';","script-src 'unsafe-inline';").replace("connect-src 'self'","connect-src 'none'");
for(const file of ['album.js','viewer.js']) html=html.replace('<script src="'+file+'"></script>',()=>'<script>\n'+read(file)+'\n</script>');
if(process.argv[2]==='--test'){
  const injected='const sampleVideo="'+fs.readFileSync(path.join(__dirname,'sample.webm')).toString('base64')+'";const module={};\n'+test('fixtures.cjs')+'\n'+test('browser.js');
  html=html.replace('</body>',()=>'<script>\n'+injected+'\n</script></body>');
}
fs.writeFileSync(process.argv[2]==='--test'?'Browser-tests.html':'Glimpse-Preview.html',html);
