// Server-owned publication identities, never trusted from browser filenames.
export const titleKey = title => title.normalize("NFKC").toLowerCase().trim().replace(/\s+/gu," ");
export const seriesClaim = (db,id,title) => db.prepare(
  "INSERT INTO publication_series_keys(title_key,series_id) SELECT ?,? WHERE NOT EXISTS (SELECT 1 FROM publication_series_keys WHERE title_key=? AND series_id=?)"
).bind(titleKey(title),id,titleKey(title),id);
export const videoClaim = (db,id,n,digest) => db.prepare(
  "INSERT INTO publication_video_keys(digest,series_id,episode_number) SELECT ?,?,? WHERE NOT EXISTS (SELECT 1 FROM publication_video_keys WHERE digest=? AND series_id=? AND episode_number=?)"
).bind(digest,id,n,digest,id,n);
export const duplicateError = error => /UNIQUE constraint failed: publication_(series|video)_keys/i.test(String(error?.message||error));
const hex = bytes => Array.from(new Uint8Array(bytes),b=>b.toString(16).padStart(2,"0")).join("");
async function objectDigest(media,key) {
  const file=await media.get(key);
  if(!file?.body)return null;
  const stream=new crypto.DigestStream("SHA-256");
  await file.body.pipeTo(stream);
  return hex(await stream.digest);
}
export async function videoDigests(env,id,n,prefix,verifiedOptimized=false) {
  const hashes=new Set();
  for(const key of [`ingest/${id}/${n}/source.bin`,prefix+"/video.mp4",...(verifiedOptimized?[prefix+"/optimized.mp4"]:[])]) {
    const digest=await objectDigest(env.MEDIA,key);
    if(digest)hashes.add(digest);
  }
  // HLS-only episodes: hash sorted playlist/segment contents as one bundle identity.
  if(!hashes.size && await env.MEDIA.head(prefix+"/master.m3u8")) {
    const page=await env.MEDIA.list({prefix:prefix+"/",limit:30});
    if(page.truncated)throw Error("Publication identity requires review of this large HLS bundle");
    const entries=[];
    for(const object of page.objects.sort((a,b)=>a.key.localeCompare(b.key))) {
      const relative=object.key.slice(prefix.length+1);
      if(!/\.(m3u8|ts|m4s|mp4|aac)$/i.test(relative))continue;
      const digest=await objectDigest(env.MEDIA,object.key);
      if(!digest)throw Error("Media changed during publication verification");
      entries.push([relative,digest]);
    }
    if(!entries.length)throw Error("Empty HLS bundle");
    hashes.add(hex(await crypto.subtle.digest("SHA-256",new TextEncoder().encode(JSON.stringify(entries)))));
  }
  if(!hashes.size)throw Error("No video identity could be verified");
  return [...hashes];
}
