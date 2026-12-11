import {resolveAccountViewer} from "./viewer-accounts.js";
import {verifiedUser} from "./viewer-supabase.js";
import {validateCreator} from "./creators.js";
const json=(body,status=200)=>new Response(JSON.stringify(body),{status,headers:{"Content-Type":"application/json; charset=utf-8","Cache-Control":"no-store","X-Content-Type-Options":"nosniff","Referrer-Policy":"no-referrer"}});
const statusFor=(env,uid)=>env.DB.prepare("SELECT p.id,p.display_name,p.status,p.identity_confirmed,p.authority_confirmed FROM creator_viewer_applications a JOIN creator_profiles p ON p.id=a.creator_id WHERE a.viewer_id=?").bind(uid).first();
function publicStatus(row){return row?{id:row.id,displayName:row.display_name,status:row.status,verified:row.status==="verified"&&row.identity_confirmed===1&&row.authority_confirmed===1}:{status:"not_applied",verified:false};}
export function validateCreatorApplication(input,email){
 if(!input||typeof input!=="object"||Array.isArray(input))return {error:"Invalid application"};
 if(input.adult!==true||input.rights!==true||input.consent!==true)return {error:"Confirm age, authority and private review consent"};
 if(!["national_id","passport","other_id"].includes(input.documentType)||typeof input.documentLast4!=="string"||!/^[A-Za-z0-9]{4}$/.test(input.documentLast4))return {error:"Enter the document type and final four characters"};
 if(typeof input.phone!=="string"||!/^\+[1-9][0-9]{7,14}$/.test(input.phone.trim()))return {error:"Enter a phone number with country code"};
 if(typeof input.region!=="string"||input.region.trim().length<2)return {error:"Enter your city or region"};
 const parsed=validateCreator({...input,email});
 return parsed.error?parsed:{value:{...parsed.value,documentType:input.documentType,documentLast4:input.documentLast4.toUpperCase()}};
}
async function boundedBody(request){
 const reader=request.body?.getReader();if(!reader)throw Error("invalid");
 const decoder=new TextDecoder();let raw="",n=0;
 try{while(true){const {done,value}=await reader.read();if(done)break;n+=value.byteLength;if(n>8192){await reader.cancel();throw Error("invalid")}raw+=decoder.decode(value,{stream:true})}raw+=decoder.decode();return JSON.parse(raw)}finally{reader.releaseLock()}
}
export async function handleCreatorGateway(request,env){
 try{
  if(!["GET","POST"].includes(request.method))return json({error:"Method not allowed"},405);
  const session=request.method==="GET"?request.headers.get("Authorization"):request.headers.get("X-AddisReel-Viewer-Session");
  const uid=await resolveAccountViewer(new Request(request.url,{headers:{Authorization:session||""}}),env);
  if(!uid)return json({error:"Sign in to your verified viewer account"},401);
  const identity=await env.DB.prepare("SELECT supabase_user_id FROM viewer_supabase_identities WHERE viewer_id=?").bind(uid).first();
  if(!identity)return json({error:"Verified email account required"},403);
  if(request.method==="GET")return json(publicStatus(await statusFor(env,uid)));
  if(env.SUPABASE_VIEWER_ENABLED!=="1"||!env.SUPABASE_PUBLISHABLE_KEY)return json({error:"Verification temporarily unavailable"},503);
  const user=await verifiedUser(request,env);
  if(!user||user.id!==identity.supabase_user_id)return json({error:"Confirm your current account password"},401);
  // Only a recent provider-authenticated token can submit a new application.
  let issued;try{const token=request.headers.get("Authorization").split(".")[1].replace(/-/g,"+").replace(/_/g,"/");issued=JSON.parse(atob(token)).iat}catch{return json({error:"Confirm your current account"},401)}
  const now=Math.floor(Date.now()/1000);if(!Number.isSafeInteger(issued)||issued>now+30||now-issued>300)return json({error:"Confirm your current account again"},401);
  const existing=await statusFor(env,uid);if(existing)return json(publicStatus(existing));
  let input;try{input=await boundedBody(request)}catch{return json({error:"Invalid application"},400)}
  const parsed=validateCreatorApplication(input,user.email);if(parsed.error)return json({error:parsed.error},400);
  const v=parsed.value,id=crypto.randomUUID();
  // Do not link or claim an owner-created profile on email match.
  if(await env.DB.prepare("SELECT id FROM creator_profiles WHERE email=?").bind(v.email).first())return json({error:"An existing creator profile requires owner-assisted linking"},409);
  await env.DB.batch([
   env.DB.prepare("INSERT INTO creator_profiles(id,kind,display_name,legal_name,email,phone,region,portfolio_url,biography) VALUES (?,?,?,?,?,?,?,?,?)").bind(id,v.kind,v.displayName,v.legalName,v.email,v.phone,v.region,v.portfolioUrl,v.biography),
   env.DB.prepare("INSERT INTO creator_viewer_applications(viewer_id,creator_id,document_type,document_last4,adult_declared,rights_declared,consent_version) VALUES (?,?,?,?,1,1,'creator-gateway-v1')").bind(uid,id,v.documentType,v.documentLast4),
   env.DB.prepare("INSERT INTO creator_review_events(id,creator_id,event_type,next_status,note) VALUES (?,?,'submitted','pending',?)").bind(crypto.randomUUID(),id,"Self-service application. Age and production authority declared, not verified. Document reference: "+v.documentType+" ending "+v.documentLast4+". Reviewer must independently verify original identity and production authority.")
  ]);
  return json({id,displayName:v.displayName,status:"pending",verified:false},201);
 }catch{
  // Concurrent submissions can safely retry; no applicant data in logs.
  return json({error:"Could not confirm application. Refresh status before retrying."},503);
 }
}
