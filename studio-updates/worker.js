export default {async fetch(request,env){
 const url=new URL(request.url);
 if(request.method!=="GET" && request.method!=="HEAD")return new Response("Method not allowed",{status:405});
 const headers={"X-Content-Type-Options":"nosniff","Cache-Control":"no-store"};
 if(url.pathname==="/v1/latest"){
  const object=await env.RELEASES.get("studio-releases/latest.json");
  if(!object)return new Response("No Studio release",{status:404,headers});
  const data=await object.json();
  if(data.packageName!=="et.addisreel.studio"||!/^\d+\.\d+\.\d+$/.test(data.version)||!Number.isSafeInteger(data.versionCode)||! /^[a-f0-9]{64}$/.test(data.sha256))return new Response("Invalid release",{status:503,headers});
  return Response.json(data,{headers});
 }
 const match=/^\/v1\/apk\/(\d+\.\d+\.\d+)$/.exec(url.pathname);
 if(!match)return new Response("Not found",{status:404,headers});
 const object=await env.RELEASES.get("studio-releases/"+match[1]+"/AddisReel-Studio.apk");
 if(!object)return new Response("Not found",{status:404,headers});
 return new Response(request.method==="HEAD"?null:object.body,{headers:{...headers,"Content-Type":"application/vnd.android.package-archive","Content-Length":String(object.size),"Content-Disposition":'attachment; filename="AddisReel-Studio.apk"'}});
}};
