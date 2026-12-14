/* The transport is supplied by the caller. Remote markup is data, never rendered or evaluated.
   Shared-page format researched by google-photos-album-image-url-fetch. See NOTICE.txt. */
'use strict';
const Album = (() => {
  const rpc = 'snAcKc';
  const endpoint = 'https://photos.google.com/u/0/_/PhotosUi/data/batchexecute';
  function fail() { throw new Error('FORMAT'); }
  function link(text) {
    const matches = String(text).match(/https?:\/\/[^\s<>"']+/gi) || [];
    if (matches.length !== 1 || matches[0].length > 4096 || /[\\@#]/.test(matches[0])) throw Error('LINK');
    let url;
    try { url = new URL(matches[0]); } catch { throw Error('LINK'); }
    const ok = url.hostname === 'photos.app.goo.gl' ? /^\/[\w-]+\/?$/.test(url.pathname)
      : url.hostname === 'photos.google.com' && /^\/(?:u\/\d+\/)?share\/[\w-]+\/?$/.test(url.pathname);
    if (!ok || url.protocol !== 'https:' || url.port || url.username || url.password) throw Error('LINK');
    return url.href;
  }
  function media(value) {
    if (typeof value !== 'string' || value.length > 4096 ||
        !/^https:\/\/lh[0-9]+\.googleusercontent\.com\/[^?#\\\s]+$/.test(value)) fail();
    return value;
  }
  // Read just the JSON array inside an AF_initDataCallback object. The surrounding
  // object contains JavaScript syntax. Never pass that object to a JS evaluator.
  function dataArray(s, start) {
    let depth = 0, quote = false;
    for (let i = start; i < s.length; i++) {
      const c = s[i];
      if (quote && c === '\\') { i++; continue; }
      if (c === '"') quote = !quote;
      else if (!quote && c === '[') depth++;
      else if (!quote && c === ']' && --depth === 0) return JSON.parse(s.slice(start, i+1));
    }
    fail();
  }
  function first(html) {
    const req = /snAcKc[^}]{0,4096}?request\s*:\s*\[\s*"([\w-]+)"\s*,\s*null\s*,\s*null\s*,\s*"([\w-]+)"/.exec(html);
    // Prefer the callback matching the album request over unrelated callback data.
    const key = /['"]([^'"]+)['"]\s*:\s*\{\s*id\s*:\s*['"]snAcKc['"]/.exec(html)?.[1];
    const candidates = [];
    for (const block of html.split('AF_initDataCallback(').slice(1)) {
      const hit = /(?:^|[,{]\s*)["']?data["']?\s*:\s*(?=\[)/.exec(block);
      if (!hit) continue;
      const header = block.slice(0,hit.index);
      const bound = /key\s*:\s*['"]([^'"]+)['"]/.exec(header)?.[1];
      if (key && bound && key !== bound) continue;
      try {
        const data = dataArray(block, hit.index + hit[0].length);
        if (!Array.isArray(data[1])) continue;
        const rows = data[1];
        if (!rows.length && key && bound === key) throw Error('EMPTY');
        if (rows.length && Array.isArray(rows[0]?.[1]) && typeof rows[0][0] === 'string' &&
            /^https:\/\/lh\d+\.googleusercontent\.com\//.test(rows[0][1][0])) candidates.push(data);
      } catch(e) {
        if (e.message === 'EMPTY') throw e;
        if (key && bound === key) fail();
      }
    }
    if (candidates.length !== 1) fail();
    return {data:candidates[0], keys:req && [req[1],req[2]]};
  }
  function next(text) {
    for (const line of text.split('\n')) {
      if (!line.trim().startsWith('[[')) continue;
      for (const entry of JSON.parse(line)) {
        if (entry?.[0] === 'wrb.fr' && entry[1] === rpc && typeof entry[2] === 'string') return JSON.parse(entry[2]);
      }
    }
    fail();
  }
  function more(keys, token) {
    if (!keys) fail();
    const [id,auth] = keys;
    const payload = JSON.stringify([id,token,null,auth]);
    return {
      url:endpoint + '?rpcids=' + rpc + '&source-path=' + encodeURIComponent('/share/'+id),
      referer:'https://photos.google.com/share/'+id+'?key='+auth,
      body:'f.req='+encodeURIComponent(JSON.stringify([[[rpc,payload,null,'generic']]]))
    };
  }
  async function* pages(input, transport, signal) {
    const seen = new Set(), tokens = new Set();
    let request = {url:link(input)}, keys;
    for (let page=1; page<=100; page++) {
      if (signal?.aborted) throw Error('CANCELLED');
      const raw = await transport(request,signal);
      if (signal?.aborted) throw Error('CANCELLED');
      let data;
      try {
        if (page === 1) ({data,keys}=first(raw));
        else data = next(raw);
      } catch(e) { if (e.message==='EMPTY') throw e; fail(); }
      if (!Array.isArray(data) || !Array.isArray(data[1])) fail();
      const token = data[2];
      if (token != null && (typeof token !== 'string' || token.length>4096 || tokens.has(token))) fail();
      const items = [];
      for (const row of data[1]) {
        if (!Array.isArray(row) || !Array.isArray(row[1]) || typeof row[0] !== 'string' ||
            !row[0] || row[0].length>1024) fail();
        const id = row[0];
        if (seen.has(id)) continue;
        seen.add(id);
        if (seen.size > 20000) fail();
        items.push({id,src:media(row[1][0]),video:row[9]?.['76647426'] != null});
      }
      if (token) {
        tokens.add(token);
        request=more(keys,token);
      }
      yield {items, page, done:!token, total:seen.size};
      if (!token) return;
    }
    fail();
  }
  return {link,media,pages,first,next};
})();
if (typeof module !== 'undefined') module.exports=Album;
