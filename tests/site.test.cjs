'use strict';
const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs'),path=require('node:path');
const siteDirectory=path.join(__dirname,'..','site');
// Binary image bytes can contain any character, so only text files are scanned.
const textExtensions=new Set(['.html','.htm','.svg','.css']);
const imageExtensions=new Set(['.png','.jpg','.jpeg','.webp','.ico']);
// A file the checks cannot read, such as a script or a document of an unknown type, could slip past them.
const allowedExtensions=new Set([...textExtensions,...imageExtensions]);
const publishingGuide=path.join(__dirname,'..','docs','play','github-pages.md');
const markupExtensions=new Set(['.html','.htm','.svg']);
const addressAttributes=new Set(['src','href','xlink:href','srcset','imagesrcset','poster','data','action','formaction','background','ping']);
const storeAddressPrefix='https://play.google.com/';

function siteFiles(directory=siteDirectory) {
  return fs.readdirSync(directory,{withFileTypes:true}).flatMap(entry=>{
    const fullPath=path.join(directory,entry.name);
    return entry.isDirectory()?siteFiles(fullPath):[fullPath];
  });
}
const extension=file=>path.extname(file).toLowerCase();
const relativeName=file=>path.relative(siteDirectory,file);
const read=file=>fs.readFileSync(file,'utf8');
const textFiles=()=>siteFiles().filter(file=>textExtensions.has(extension(file)));
const markupFiles=()=>textFiles().filter(file=>markupExtensions.has(extension(file)));
const styleFiles=()=>textFiles().filter(file=>extension(file)==='.css');

function decodeCharacterReferences(value) {
  const named={colon:':',sol:'/',bsol:'\\',Tab:'\t',NewLine:'\n',period:'.',amp:'&',quot:'"',apos:"'",lt:'<',gt:'>'};
  return value
    .replace(/&#x([0-9a-f]+);?/gi,(_,hexadecimal)=>String.fromCodePoint(parseInt(hexadecimal,16)))
    .replace(/&#([0-9]+);?/g,(_,decimal)=>String.fromCodePoint(parseInt(decimal,10)))
    .replace(/&([a-z]+);/gi,(reference,name)=>named[name]??reference);
}
// Browsers drop tabs and line breaks inside addresses and trim spaces and control characters around them, so "java\nscript:" still runs.
const normaliseAddress=address=>decodeCharacterReferences(address).replace(/[\t\n\r]/g,'').replace(/^[\u0000-\u0020]+|[\u0000-\u0020]+$/g,'');
const hasScheme=address=>/^[a-z][a-z0-9+.-]*:/i.test(address);
// Project sites are served from /<repository>/, so a root address would also break, besides "//" and "/\" reaching other servers.
const startsAtRoot=address=>/^[\/\\]/.test(address);
const isRelative=address=>!hasScheme(address) && !startsAtRoot(address);
function isStoreAddress(address) {
  if(!address.startsWith(storeAddressPrefix)) return false;
  const parsed=new URL(address);
  return parsed.protocol==='https:' && parsed.hostname==='play.google.com' && !parsed.username && !parsed.password && !parsed.port;
}

function tags(markup) {
  return [...markup.matchAll(/<([a-z][\w:-]*)((?:[^>"']|"[^"]*"|'[^']*')*)>/gi)].map(match=>({
    name:match[1].toLowerCase(),
    attributes:[...match[2].matchAll(/([^\s"'>\/=]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))/g)]
      .map(attribute=>({name:attribute[1].toLowerCase(),value:attribute[2]??attribute[3]??attribute[4]}))
  }));
}
function addresses(markup) {
  return tags(markup).flatMap(tag=>tag.attributes.filter(attribute=>addressAttributes.has(attribute.name)).flatMap(attribute=>{
    const values=attribute.name.endsWith('srcset')
      ?decodeCharacterReferences(attribute.value).split(',').map(candidate=>candidate.trim().split(/\s+/)[0]).filter(Boolean)
      :attribute.name==='ping'
        ?decodeCharacterReferences(attribute.value).split(/\s+/).filter(Boolean)
        :[attribute.value];
    return values.map(value=>({tag:tag.name,attribute:attribute.name,address:normaliseAddress(value)}));
  }));
}
function styleSheets(file) {
  const text=read(file);
  if(extension(file)==='.css') return [text];
  const blocks=[...text.matchAll(/<style\b[^>]*>([\s\S]*?)<\/style\s*>/gi)].map(match=>match[1]);
  const inline=tags(text).flatMap(tag=>tag.attributes.filter(attribute=>attribute.name==='style')
    .map(attribute=>decodeCharacterReferences(attribute.value)));
  return [...blocks,...inline];
}
const styleAddresses=css=>[...css.matchAll(/url\(\s*(?:"([^"]*)"|'([^']*)'|([^)]*))\s*\)/gi)]
  .map(match=>normaliseAddress(match[1]??match[2]??match[3]));

test('every site file has an allowed type',()=>{
  for (const file of siteFiles())
    assert.ok(allowedExtensions.has(extension(file)),relativeName(file)+' has a file type the site checks do not allow');
});

test('the publishing guide lists exactly the files in the site folder',()=>{
  const commands=[...read(publishingGuide).matchAll(/^\s*git add (.+)$/gm)].map(match=>match[1].trim().split(/\s+/));
  assert.equal(commands.length,1,'docs/play/github-pages.md must have exactly one git add command');
  assert.deepEqual([...commands[0]].sort(),siteFiles().map(relativeName).sort(),
    'the git add command in docs/play/github-pages.md must list every file in site/ and nothing else');
});

test('the site has an index page and a privacy policy',()=>{
  const names=markupFiles().map(relativeName);
  assert.ok(names.includes('index.html'),'site/index.html is missing');
  assert.ok(names.includes('privacy-policy.html'),'site/privacy-policy.html is missing');
});

test('every markup address is relative, except links to the Play Store',()=>{
  for (const file of markupFiles())
    for (const {tag,attribute,address} of addresses(read(file))) {
      if(tag==='a' && attribute==='href' && isStoreAddress(address)) continue;
      assert.ok(isRelative(address),relativeName(file)+' must use a relative address in <'+tag+' '+attribute+'>, not '+address);
    }
});

test('every url() in any text file is relative',()=>{
  for (const file of textFiles()) {
    const sources=markupExtensions.has(extension(file))?[read(file),...styleSheets(file)]:[read(file)];
    for (const address of sources.flatMap(styleAddresses))
      assert.ok(isRelative(address),relativeName(file)+' must use a relative address in url(), not '+address);
  }
});

test('styles hold no absolute or protocol-relative address',()=>{
  for (const file of [...styleFiles(),...markupFiles()])
    for (const css of styleSheets(file))
      assert.ok(!/[\/\\]{2}|[a-z][a-z0-9+.-]*:[\/\\]/i.test(css),relativeName(file)+' must not reference another server from its styles');
});

test('the site runs no scripts, redirects nowhere and embeds no other documents',()=>{
  for (const file of markupFiles()) {
    const markup=read(file);
    assert.ok(!/<script/i.test(markup),relativeName(file)+' must not contain a script');
    for (const tag of tags(markup)) {
      assert.ok(!['iframe','frame','object','embed','portal'].includes(tag.name),relativeName(file)+' must not embed <'+tag.name+'>');
      for (const attribute of tag.attributes) {
        assert.ok(!/^on/.test(attribute.name),relativeName(file)+' must not contain the inline event handler '+attribute.name);
        assert.ok(!(attribute.name==='http-equiv' && /refresh/i.test(attribute.value)),relativeName(file)+' must not redirect with a refresh');
      }
    }
  }
});

test('no site file holds an at sign, so no email address or stylesheet import can slip in',()=>{
  for (const file of textFiles())
    assert.ok(!read(file).includes('@'),relativeName(file)+' must not contain the @ character');
});

test('the index page links to the privacy policy',()=>{
  assert.ok(addresses(read(path.join(siteDirectory,'index.html'))).some(({tag,address})=>tag==='a' && address==='privacy-policy.html'),
    'site/index.html must link to privacy-policy.html');
});
