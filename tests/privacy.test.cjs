'use strict';
const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs'),path=require('node:path');
const read=relativePath=>fs.readFileSync(path.join(__dirname,'..',relativePath),'utf8');
const hostedPolicy=()=>read('docs/play/privacy-policy.html');

function between(html,pattern,description) {
  const match=html.match(pattern);
  assert.ok(match,'Could not find '+description);
  return match[1];
}
function visibleText(html) {
  return html.replace(/<[^>]*>/g,' ')
    .replaceAll('&lt;','<').replaceAll('&gt;','>').replaceAll('&quot;','"').replaceAll('&#39;',"'").replaceAll('&amp;','&')
    .replace(/\s+/g,' ').trim();
}

const inAppPolicy=()=>between(read('app/src/main/assets/index.html'),/(<section id="privacy"[^>]*>[\s\S]*?<\/section>)/,
  'the privacy section in index.html');

test('in-app privacy text matches the hostable policy',()=>{
  const panel=inAppPolicy();
  const withoutDone=panel.replace(/<button[^>]*id="privacyDone"[^>]*>[\s\S]*?<\/button>/,'');
  assert.notEqual(withoutDone,panel,'The privacy panel needs its Done button');
  const hosted=between(hostedPolicy(),/<main>([\s\S]*?)<\/main>/,'the main element in docs/play/privacy-policy.html');
  assert.equal(visibleText(withoutDone),visibleText(hosted));
});

test('neither policy copy holds personal details or placeholders for them',()=>{
  for (const [description,policy] of [['The in-app policy',inAppPolicy()],['The hosted policy',hostedPolicy()]]) {
    assert.ok(!policy.includes('@'),description+' must not contain an email address');
    assert.ok(!/mailto:/i.test(policy),description+' must not link to an email address');
    for (const placeholder of ['<developer name>','<support email>'])
      assert.ok(!visibleText(policy).includes(placeholder),description+' must not contain the '+placeholder+' placeholder');
  }
});

test('policy claims match the manifest',()=>{
  const manifest=read('app/src/main/AndroidManifest.xml');
  const usesPermissions=name=>manifest.match(
    new RegExp('<uses-permission[^>]*android:name="'+name.replaceAll('.','\\.')+'"[^>]*>','g'))||[];
  const assertOnlyRemoved=(name,reason)=>{
    const elements=usesPermissions(name);
    assert.ok(elements.length>0,'The manifest must remove '+name+' with tools:node="remove": '+reason);
    for (const element of elements)
      assert.match(element,/tools:node="remove"/,'The manifest must not ask for '+name+': '+reason);
  };
  assertOnlyRemoved('android.permission.INTERNET',
    'the policy says Picklet never goes online, and removing it stops a library from adding it back');
  assertOnlyRemoved('android.permission.ACCESS_NETWORK_STATE','Media3 adds it, but Picklet never goes online');
  assert.match(manifest,/<meta-data[^>]*android:name="android\.webkit\.WebView\.MetricsOptOut"[^>]*android:value="true"[^>]*>/,
    'The policy says WebView usage statistics are off, so MetricsOptOut must be true');
});
