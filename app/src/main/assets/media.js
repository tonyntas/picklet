'use strict';
function imageURL(item,tile=false) {
  if (item.file) {
    if (!item.objectUrl) item.objectUrl=URL.createObjectURL(item.file);
    return item.objectUrl;
  }
  const parameters=new URLSearchParams(item.src?{url:item.src}:{index:item.local});
  if(item.video && item.local!=null) parameters.set('video','1');
  // Positions are reused by the next set, and the WebView may reuse a loaded picture for an identical address.
  if(item.local!=null) parameters.set('set',String(item.generation||0));
  if (tile) parameters.set('size','tile');
  return '/image?'+parameters;
}
const videoName=/\.(mp4|mov|3gp|webm|mkv|m4v|avi)$/i;
const pictureName=/\.(heic|heif|jpe?g|png|gif|webp)$/i;
// Some browsers leave the type empty for formats they cannot decode themselves, such as HEIC.
function isMediaFile(file) {
  return /^(image|video)\//i.test(file.type) || videoName.test(file.name) || pictureName.test(file.name);
}
function classify(files) {
  const pairs=new Map();
  const list=files.map((entry,id)=>{
    const name=entry.name||'', mime=entry.mime||'';
    const video=mime.startsWith('video/') || videoName.test(name);
    const stem=name.toLowerCase().replace(/\.[^.]+$/,'');
    const result={...entry,id,video};
    if(stem && /\.(mov|heic|heif|jpe?g)$/i.test(name)) {
      if(!pairs.has(stem)) pairs.set(stem,[]);
      pairs.get(stem).push(result);
    }
    return result;
  });
  // Never hide either file. Matching names are a hint, not a verified Live Photo ID.
  for (const group of pairs.values()) {
    if(group.length!==2 || group[0].video===group[1].video) continue;
    const clip=group.find(member=>member.video);
    if(/\.mov$/i.test(clip.name)) group.find(member=>!member.video).paired=clip;
  }
  return list;
}
