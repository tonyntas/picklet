'use strict';
const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs'),path=require('node:path');
const siteDirectory=path.join(__dirname,'..','site');
// Screenshots will be added later, and binary image bytes can contain any character, so only text files are scanned.
const textExtensions=new Set(['.html','.css','.svg','.txt','.xml','.json','.md']);

function siteFiles(directory=siteDirectory) {
  return fs.readdirSync(directory,{withFileTypes:true}).flatMap(entry=>{
    const fullPath=path.join(directory,entry.name);
    return entry.isDirectory()?siteFiles(fullPath):[fullPath];
  });
}
const relativeName=file=>path.relative(siteDirectory,file);
const textFiles=()=>siteFiles().filter(file=>textExtensions.has(path.extname(file).toLowerCase()));
const htmlFiles=()=>textFiles().filter(file=>path.extname(file).toLowerCase()==='.html');
const read=file=>fs.readFileSync(file,'utf8');
const addresses=html=>[...html.matchAll(/\b(?:src|href|srcset|poster)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))/gi)]
  .map(match=>match[1]??match[2]??match[3]);
const isRelative=address=>!/^[a-z][a-z0-9+.-]*:/i.test(address.trim()) && !address.trim().startsWith('//');

test('the site has an index page and a privacy policy',()=>{
  const names=htmlFiles().map(relativeName);
  assert.ok(names.includes('index.html'),'site/index.html is missing');
  assert.ok(names.includes('privacy-policy.html'),'site/privacy-policy.html is missing');
});

test('every address in the site is relative, so a visit makes no request to another server',()=>{
  for (const file of htmlFiles()) {
    const found=addresses(read(file));
    assert.ok(found.length>0,relativeName(file)+' should link to at least one page or stylesheet');
    for (const address of found)
      assert.ok(isRelative(address),relativeName(file)+' must use a relative address, not '+address);
  }
  for (const file of textFiles().filter(file=>path.extname(file).toLowerCase()==='.css'))
    for (const [,address] of read(file).matchAll(/url\(\s*['"]?([^'")]*)/gi))
      assert.ok(isRelative(address),relativeName(file)+' must use a relative address, not '+address);
});

test('the site runs no scripts',()=>{
  for (const file of htmlFiles()) {
    const html=read(file);
    assert.ok(!/<script/i.test(html),relativeName(file)+' must not contain a script');
    assert.ok(!/\son[a-z]+\s*=/i.test(html),relativeName(file)+' must not contain an inline event handler');
  }
});

test('no site file holds an at sign, so no email address or stylesheet import can slip in',()=>{
  for (const file of textFiles())
    assert.ok(!read(file).includes('@'),relativeName(file)+' must not contain the @ character');
});

test('the index page links to the privacy policy',()=>{
  assert.ok(addresses(read(path.join(siteDirectory,'index.html'))).includes('privacy-policy.html'),
    'site/index.html must link to privacy-policy.html');
});
