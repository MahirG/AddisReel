package et.addisreel.studio;

import android.content.Context;
import android.net.Uri;
import android.webkit.CookieManager;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import java.util.Locale;

/**
 * Native streaming R2 multipart uploader. Only the owner-picked persisted
 * content:// URI is read. Never serializes files or login cookies to preferences.
 * Every confirmed 8 MiB part has its R2 ETag durably checkpointed.
 */
final class UploadEngine {
    interface Progress {
        boolean interrupted();
        void report(String text,int percent);
    }
    private static final int EIGHT_MB = 8*1024*1024;
    private static final long MAX_BYTES=1024L*1024*1024;
    static boolean supportedMovie(String name){return name!=null&&name.toLowerCase(Locale.ROOT).matches(".*\\.(mp4|mov|mkv|avi|webm|m4v|mpeg|mpg|wmv|flv|3gp|ts|mts|m2ts|vob|ogv|asf)$");}
    private static String sha256(byte[] data) throws IOException {
        try{StringBuilder result=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(data))result.append(String.format(Locale.ROOT,"%02x",b&255));return result.toString();}
        catch(Exception error){throw new IOException("Cannot verify upload checksum",error);}
    }
    private final Context app;
    private final Progress listener;

    UploadEngine(Context context,Progress progress){this.app=context.getApplicationContext();this.listener=progress;}
    private static String url(String value) {
        return URLEncoder.encode(value,StandardCharsets.UTF_8).replace("+","%20");
    }
    private void ensureActive() throws IOException {
        JSONObject state=UploadStore.read(app);
        if(Thread.currentThread().isInterrupted()||listener.interrupted()||state==null||
           "paused".equals(state.optString("state")))
            throw new InterruptedIOException("Upload paused or stopped");
    }
    private void status(String text,int percent){
        UploadStore.updateProgress(app,text,percent);
        listener.report(text,percent);
    }
    private JSONObject request(String path,String method,JSONObject payload,byte[] raw)
            throws IOException {
        return request(path,method,payload,raw,-1,0);
    }
    private JSONObject request(String path,String method,JSONObject payload,byte[] raw,
                               long chunkOffset,long videoSize) throws IOException {
        ensureActive();
        HttpURLConnection http=(HttpURLConnection)new URL(UploadController.URL+path).openConnection();
        http.setConnectTimeout(30000);
        http.setReadTimeout(600000);
        http.setInstanceFollowRedirects(false);
        http.setRequestMethod(method);
        http.setRequestProperty("Accept","application/json");
        http.setRequestProperty("Cache-Control","no-store");
        String cookie=CookieManager.getInstance().getCookie(UploadController.URL);
        if(cookie!=null&&!cookie.isEmpty())http.setRequestProperty("Cookie",cookie);
        if(!"GET".equals(method))http.setRequestProperty("Origin",UploadController.URL);
        try {
            byte[] bytes=payload!=null?payload.toString().getBytes(StandardCharsets.UTF_8):raw;
            if(bytes!=null){
                http.setDoOutput(true);
                http.setRequestProperty("Content-Type",payload!=null?"application/json":"application/octet-stream");
                if(raw!=null)http.setRequestProperty("X-Upload-SHA256",sha256(raw));
                http.setFixedLengthStreamingMode(bytes.length);
                try(OutputStream out=http.getOutputStream()){
                    if(raw!=null && chunkOffset>=0 && videoSize>0){
                        int sent=0;
                        long lastReport=0L;
                        while(sent<bytes.length){
                            ensureActive();
                            int count=Math.min(64*1024,bytes.length-sent);
                            out.write(bytes,sent,count);
                            sent+=count;
                            long now=System.currentTimeMillis();
                            if(now-lastReport>=600L||sent==bytes.length){
                                long provisional=chunkOffset+sent;
                                // A write is not an R2 acknowledgment. UI labels these bytes
                                // "sending"; only the returned ETag increments confirmed bytes.
                                UploadStore.updateSendingBytes(app,provisional);
                                listener.report("Sending "+(provisional/1048576)+" MB · pending R2 verification",
                                    (int)Math.min(100,100*provisional/videoSize));
                                lastReport=now;
                            }
                        }
                    }else out.write(bytes);
                }
            }
            int status=http.getResponseCode();
            if(status>=300&&status<400)throw new HttpError(status,"Unexpected HTTP redirect");
            InputStream body=(status>=400)?http.getErrorStream():http.getInputStream();
            byte[] buffer=new byte[8192];
            ByteArrayOutputStream response=new ByteArrayOutputStream();
            if(body!=null)try(InputStream in=body){
                int n;
                while((n=in.read(buffer))!=-1){
                    if(response.size()>32*1024)throw new IOException("Unexpected oversized API response");
                    response.write(buffer,0,n);
                }
            }
            JSONObject result;
            try{result=new JSONObject(new String(response.toByteArray(),StandardCharsets.UTF_8));}
            catch(Exception error){throw new IOException("Invalid server reply",error);}
            if(status<200||status>=300)
                throw new HttpError(status,result.optString("error","Server refused upload"));
            return result;
        } finally {http.disconnect();}
    }
    private static JSONObject data(Object... pairs){
        JSONObject json=new JSONObject();
        try{for(int i=0;i<pairs.length;i+=2)json.put((String)pairs[i],pairs[i+1]);}
        catch(Exception error){throw new IllegalStateException(error);}
        return json;
    }
    private static JSONArray parts(JSONObject current){
        JSONArray value=current.optJSONArray("parts");
        return value==null?new JSONArray():value;
    }
    private static boolean hasPart(JSONArray list,int number){
        for(int i=0;i<list.length();i++)if(list.optJSONObject(i)!=null &&
                list.optJSONObject(i).optInt("partNumber")==number)return true;
        return false;
    }
    private static void skipFully(InputStream input,int count) throws IOException{
        long remaining=count;
        while(remaining>0){
            long skipped=input.skip(remaining);
            if(skipped<=0){
                if(input.read()==-1)throw new IOException("Video ended before saved chunk");
                skipped=1;
            }
            remaining-=skipped;
        }
    }
    private static byte[] readFully(InputStream input,int size) throws IOException {
        byte[] bytes=new byte[size];
        int pos=0;
        while(pos<size){
            int n=input.read(bytes,pos,size-pos);
            if(n<0)throw new IOException("Selected video is incomplete or changed");
            if(n==0)continue;
            pos+=n;
        }
        return bytes;
    }
    /** Returns true if the OS should retry later, false for success/permanent failure. */
    boolean run(){
        JSONObject state=UploadStore.read(app);
        if(state==null)return false;
        if("paused".equals(state.optString("state"))||"done".equals(state.optString("state")))return false;
        try{
            UploadStore.changeState(app,"running","Preparing your video");
            UploadStore.stage(app,"preparing","Checking file and upload session");
            String series=state.getString("seriesId");
            int episode=state.getInt("episodeNumber");
            String title=state.getString("title");
            String filename=state.getString("fileName");
            long size=state.getLong("size");
            if(!series.matches("[a-z0-9][a-z0-9-]{0,63}")||
                episode<1||episode>10000||title.length()>150||title.isEmpty()||
                size<1||size>MAX_BYTES||!supportedMovie(filename))
                throw new IOException("Invalid saved episode details");
            JSONObject auth=request("/v1/auth/session","GET",null,null);
            if(!auth.optBoolean("authenticated"))throw new HttpError(401,"Sign in to Studio first");

            String protocol=state.optString("protocol","");
            if(protocol.isEmpty()){
                // Existing transfers stay on their original protocol. Never switch a saved multipart session.
                protocol="legacy";
                if(!state.optBoolean("episodeCreated")&&state.optString("uploadId","").isEmpty()){
                    try{
                        JSONObject cap=request("/v1/admin/upload-capabilities","GET",null,null);
                        if("titanium-v2".equals(cap.optString("protocol"))&&cap.optBoolean("privateSources"))protocol="titanium-v2";
                    }catch(HttpError error){if(error.status!=404)throw error;}
                }
                state.put("protocol",protocol);
                state.put("requestId",UUID.randomUUID().toString());
                UploadStore.checkpoint(app,state);
            }
            boolean advanced="titanium-v2".equals(protocol);
            if(advanced&&size>512L*1024*1024)throw new HttpError(413,"Titanium supports files up to 512 MB");
            if(!advanced&&!filename.toLowerCase(Locale.ROOT).endsWith(".mp4"))
                throw new HttpError(415,"This server still supports MP4 only. Other formats require the Titanium backend.");
            if(!state.optBoolean("episodeCreated")){
                UploadStore.stage(app,"saving","Saving episode details");
                status("Saving episode details…",0);
                if(advanced){
                    JSONObject draft=request("/v1/admin/upload-drafts","POST",data("seriesId",series,"title",title,"requestId",state.getString("requestId")),null);
                    episode=draft.getInt("number");
                    if(episode<1||episode>10000)throw new IOException("Invalid allocated episode");
                    state.put("episodeNumber",episode);
                }else request("/v1/admin/episodes","POST",data("seriesId",series,"number",episode,
                        "title",title,"durationSeconds",0,"status","draft","licensed",false),null);
                state.put("episodeCreated",true);
                UploadStore.checkpoint(app,state);
            }
            String base=(advanced?"/v1/admin/multipart/":"/v1/admin/uploads/")+url(series)+"/"+episode;
            String sourceMode=advanced?"&source=1":"";
            String session=state.optString("uploadId","");
            if(session.isEmpty()){
                JSONObject begun=request(base+(advanced?"?action=create":"?action=start")+sourceMode,"POST",
                        data("size",size,"name",filename),null);
                session=begun.getString("uploadId");
                if(session.isEmpty())throw new IOException("Cloudflare did not return an upload session");
                state.put("uploadId",session);
                state.put("partSize",begun.getInt("partSize"));
                state.put("parts",new JSONArray());
                UploadStore.checkpoint(app,state);
            }
            int partBytes=state.optInt("partSize",EIGHT_MB);
            if(partBytes!=EIGHT_MB)throw new IOException("Server upload chunk size mismatch");
            JSONArray existing=parts(state);
            UploadStore.stage(app,"uploading","Uploading securely to R2");
            int total=(int)((size+partBytes-1)/partBytes);
            Uri uri=Uri.parse(state.getString("fileUri"));
            try(InputStream input=app.getContentResolver().openInputStream(uri)){
                if(input==null)throw new IOException("Cannot open the selected video file");
                for(int n=1;n<=total;n++){
                    ensureActive();
                    long offset=(long)(n-1)*partBytes;
                    int length=(int)Math.min(partBytes,size-offset);
                    if(hasPart(existing,n)){
                        skipFully(input,length);
                        UploadStore.updateConfirmedBytes(app,offset+length);
                        status("Resuming saved video chunks…",(int)((offset+length)*100/size));
                        continue;
                    }
                    status("Sending part "+n+"/"+total+" to storage · "+(offset/1048576)+" MB verified",
                        (int)(offset*100/size));
                    UploadStore.updateSendingBytes(app,offset);
                    byte[] chunk=readFully(input,length);
                    String partUrl=base+"?action=part"+sourceMode+(advanced?"&part="+n+"&size="+size:"&partNumber="+n)+"&uploadId="+url(session);
                    JSONObject done=null;
                    for(int attempt=1;attempt<=4;attempt++){
                        ensureActive();
                        try{done=request(partUrl,"PUT",null,chunk,offset,size);break;}
                        catch(HttpError e){
                            UploadStore.updateSendingBytes(app,offset);
                            if(e.status==409)throw e;
                            if(e.status<500 && e.status!=408 && e.status!=429)throw e;
                            if(attempt==4)throw e;
                        }catch(IOException e){
                            UploadStore.updateSendingBytes(app,offset);
                            if(attempt==4)throw e;
                        }
                        status("Retrying part "+n+"/"+total+" · attempt "+(attempt+1)+"/4",
                            (int)(offset*100/size));
                        try{Thread.sleep(attempt*1500L);}catch(InterruptedException e){
                            Thread.currentThread().interrupt();
                            throw new InterruptedIOException("Upload interrupted");
                        }
                    }
                    if(done==null||done.optInt("partNumber")!=n||done.optString("etag").isEmpty())
                        throw new IOException("Invalid confirmed upload chunk");
                    existing.put(data("partNumber",n,"etag",done.getString("etag")));
                    state.put("parts",existing);
                    UploadStore.checkpoint(app,state);
                    UploadStore.updateConfirmedBytes(app,offset+length);
                    status("Episode "+episode+" · "+((offset+length)/(1024*1024))+" / "+(size/(1024*1024))+
                        " MB confirmed · Part "+n+"/"+total,(int)((offset+length)*100/size));
                }
            }
            ensureActive();
            UploadStore.stage(app,"verifying","Verifying uploaded video");
            status("Finalizing and verifying the uploaded file…",99);
            JSONObject finalParts=new JSONObject();
            finalParts.put("size",size);finalParts.put("parts",existing);
            try{
                if(advanced)finalParts.put("uploadId",session);
                JSONObject finished=request(base+(advanced?"?action=complete":"?action=finish")+sourceMode+"&uploadId="+url(session),
                    "POST",finalParts,null);
                if(!finished.optBoolean("uploaded")||finished.optLong(advanced?"bytes":"sizeBytes")!=size)
                    throw new IOException("Final video size verification failed");
            }catch(IOException error){
                if(advanced)throw error; // Never infer completion from size alone on the new protocol.
                // Cloudflare may have finished but the acknowledgment was lost.
                JSONObject media=request("/v1/admin/media-status/"+url(series)+"/"+episode,
                    "GET",null,null);
                if(!media.optBoolean("ready")||media.optLong("sizeBytes")!=size)throw error;
            }
            if(advanced){
                try{request("/v1/admin/processing-jobs","POST",data("seriesId",series,"episode",episode),null);}
                catch(IOException queueError){UploadStore.stage(app,"uploaded","Upload verified; queue processing from Media uploads");UploadStore.changeState(app,"done","Video stored; processing queue needs manual retry");return false;}
            }
            UploadStore.stage(app,"uploaded","Upload verified; queued for external optimization");
            UploadStore.changeState(app,"done","Episode uploaded — awaiting FFmpeg optimization");
            status("Video uploaded successfully",100);
            return false;
        }catch(InterruptedIOException error){
            // JobScheduler can resume from completed R2 part receipts.
            return true;
        }catch(HttpError error){
            String reason=error.getMessage()==null?"":error.getMessage().toLowerCase(java.util.Locale.ROOT);
            if((error.status==400||error.status==409) &&
               (reason.contains("upload session")||reason.contains("expired"))){
                // The session is no longer usable. Do not silently retry
                // the same bad uploadId or reuse its old part receipts.
                // Keep the episode and URI so one explicit Resume creates a fresh R2 session.
                UploadStore.resetMultipartSession(app);
                UploadStore.changeState(app,"error",
                    "Upload session reset. Tap Resume to retry this video safely.");
                UploadNotice.update(app,
                    "Upload session reset · Reopen Studio and tap Resume",0,false);
                return false;
            }
            JSONObject persisted=UploadStore.read(app);
            if(persisted!=null)UploadStore.updateSendingBytes(app,persisted.optLong("confirmedBytes"));
            UploadStore.changeState(app,error.status==401?"signin":"error",error.getMessage());
            UploadNotice.update(app,"Upload stopped: "+error.getMessage(),0,false);
            return error.status>=500||error.status==408||error.status==429;
        }catch(Exception error){
            JSONObject persisted=UploadStore.read(app);
            if(persisted!=null)UploadStore.updateSendingBytes(app,persisted.optLong("confirmedBytes"));
            UploadStore.changeState(app,"interrupted",error.getMessage()==null?"Connection interrupted":error.getMessage());
            UploadNotice.update(app,"Upload interrupted — tap Resume in Studio",0,false);
            return true;
        }
    }
    static final class HttpError extends IOException {
        final int status;
        HttpError(int status,String message){super(message);this.status=status;}
    }
    static final class InterruptedIOException extends IOException{
        InterruptedIOException(String message){super(message);}
    }
}
