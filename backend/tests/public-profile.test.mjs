import test from "node:test";
import assert from "node:assert/strict";
import {validatePublicProfile,handlePublicProfile} from "../public-profile.js";
test("public identity excludes email and arbitrary avatar identifiers",()=>{
 assert.equal(validatePublicProfile({display_name:"person@example.com",avatar_id:"cinema"}),null);
 assert.equal(validatePublicProfile({display_name:"Mahi",avatar_id:"https://evil.example"}),null);
 assert.deepEqual(validatePublicProfile({display_name:"ማሂ",avatar_id:"cinema"}),{name:"ማሂ",avatar:"cinema",photo:null});
});
test("photo payload must be bounded and JPEG framed",()=>{
 assert.equal(validatePublicProfile({display_name:"Mahi",avatar_id:"photo",photo_base64:"PGh0bWw+"}),null);
 assert.equal(validatePublicProfile({display_name:"Mahi",avatar_id:"cinema",photo_base64:"/9j/2Q=="}),null);
 assert.equal(validatePublicProfile({display_name:"Mahi",avatar_id:"photo",photo_base64:"/9j/2Q=="}).photo,"/9j/2Q==");
});
test("anonymous profile mutation is rejected before touching storage",async()=>{
 const r=new Request("https://example.test/v1/viewer/profile",{method:"PUT",body:"{}"});
 assert.equal((await handlePublicProfile(r,{VIEWER_ACCOUNTS_ENABLED:"1"},new URL(r.url))).status,401);
});
