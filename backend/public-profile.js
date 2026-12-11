import {resolveAccountViewer} from "./viewer-accounts.js";
const json=(v,status=200)=>new Response(JSON.stringify(v),{status,headers:{"Content-Type":"application/json; charset=utf-8","Cache-Control":"no-store","X-Content-Type-Options":"nosniff"}});
const avatars=new Set(["","cinema","family","pet","solo","strong","cute","hero","romance","music","mystery","photo"]);
export function validatePublicProfile(data){
 if(!data||typeof data!=="object"||Array.isArray(data))return null;
 const name=typeof data.display_name==="string"?data.display_name.trim().normalize("NFC"):"";
 if(!/^[\p{L}\p{M}\p{N} _.-]{1,60}$/u.test(name)||!/[\p{L}\p{N}]/u.test(name))return null;
 const avatar=data.avatar_id;
 if(!avatars.has(avatar))return null;
 let photo=null;
 if(avatar==="photo"){
  if(typeof data.photo_base64!=="string"||data.photo_base64.length>174764||!/^[A-Za-z0-9+/]+={0,2}$/.test(data.photo_base64))return null;
  try{const bytes=atob(data.photo_base64);if(bytes.length<4||bytes.length>131072||bytes.charCodeAt(0)!==255||bytes.charCodeAt(1)!==216||bytes.charCodeAt(bytes.length-2)!==255||bytes.charCodeAt(bytes.length-1)!==217)return null;photo=btoa(bytes);}catch{return null;}
 }else if(data.photo_base64!=null)return null;
 return {name,avatar,photo};
}
async function bounded(request){
 const reader=request.body?.getReader();if(!reader)throw Error("Missing body");
 const chunks=[];let size=0;
 try{while(true){const {done,value}=await reader.read();if(done)break;size+=value.byteLength;if(size>180000){await reader.cancel();throw Error("Too large");}chunks.push(value);}}finally{reader.releaseLock();}
 const bytes=new Uint8Array(size);let offset=0;for(const c of chunks){bytes.set(c,offset);offset+=c.length;}
 return JSON.parse(new TextDecoder().decode(bytes));
}
const publicFields=r=>r?{display_name:r.display_name,avatar_id:r.avatar_id,photo_token:r.photo_token}:null;
export async function handlePublicProfile(request,env,url){
 const match=/^\/v1\/viewer\/profile-photo\/([a-f0-9-]{36})$/.exec(url.pathname);
 if(match&&request.method==="GET"){
  const row=await env.DB.prepare("SELECT photo_base64 FROM viewer_public_profiles WHERE photo_token=?").bind(match[1]).first();
  if(!row)return json({error:"Not found"},404);
  return new Response(Uint8Array.from(atob(row.photo_base64),c=>c.charCodeAt(0)),{headers:{"Content-Type":"image/jpeg","Cache-Control":"no-store","X-Content-Type-Options":"nosniff"}});
 }
 if(url.pathname!=="/v1/viewer/profile")return json({error:"Not found"},404);
 const uid=await resolveAccountViewer(request,env);
 if(!uid)return json({error:"Sign in required"},401);
 if(request.method==="GET")return json({profile:publicFields(await env.DB.prepare("SELECT display_name,avatar_id,photo_token FROM viewer_public_profiles WHERE viewer_id=?").bind(uid).first())});
 if(request.method==="DELETE"){await env.DB.prepare("DELETE FROM viewer_public_profiles WHERE viewer_id=?").bind(uid).run();return json({ok:true});}
 if(request.method!=="PUT")return json({error:"Not allowed"},405);
 let data;try{data=validatePublicProfile(await bounded(request));}catch{return json({error:"Invalid profile"},400);}
 if(!data)return json({error:"Invalid profile"},400);
 const token=data.photo?crypto.randomUUID():null;
 // One atomic row update; old photo token ceases to resolve immediately.
 const row=await env.DB.prepare("INSERT INTO viewer_public_profiles(viewer_id,display_name,avatar_id,photo_token,photo_base64) VALUES(?,?,?,?,?) ON CONFLICT(viewer_id) DO UPDATE SET display_name=excluded.display_name,avatar_id=excluded.avatar_id,photo_token=excluded.photo_token,photo_base64=excluded.photo_base64,updated_at=unixepoch() WHERE viewer_public_profiles.updated_at<=unixepoch()-5 RETURNING display_name,avatar_id,photo_token").bind(uid,data.name,data.avatar,token,data.photo).first();
 return row?json({profile:publicFields(row)}):json({error:"Please wait before changing your profile"},429);
}
