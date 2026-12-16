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

test('in-app privacy text matches the hostable policy',()=>{
  const panel=between(read('app/src/main/assets/index.html'),/<section id="privacy"[^>]*>([\s\S]*?)<\/section>/,
    'the privacy section in index.html');
  const withoutDone=panel.replace(/<button[^>]*id="privacyDone"[^>]*>[\s\S]*?<\/button>/,'');
  assert.notEqual(withoutDone,panel,'The privacy panel needs its Done button');
  const hosted=between(hostedPolicy(),/<main>([\s\S]*?)<\/main>/,'the main element in docs/play/privacy-policy.html');
  assert.equal(visibleText(withoutDone),visibleText(hosted));
});

test('the policy keeps the contact placeholder and no real email address',()=>{
  const policy=hostedPolicy();
  assert.ok(visibleText(policy).includes('<support email>'),'The policy must show the <support email> placeholder');
  assert.ok(!policy.includes('@'),'The policy must not contain an email address');
});
