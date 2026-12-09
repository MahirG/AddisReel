package et.addisreel.studio;

import android.app.Activity;
import android.app.Dialog;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.core.content.FileProvider;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.DefaultEncoderFactory;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.ProgressHolder;
import androidx.media3.transformer.Transformer;
import androidx.media3.transformer.VideoEncoderSettings;
import java.io.File;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Local, foreground-only optimizer. Original URIs are never overwritten or deleted. */
@UnstableApi
final class HyperCompress {
    private final Activity activity;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private Transformer transformer;
    private Dialog sheet;
    private File output;
    private int generation;
    private boolean closed,busy;
    private Runnable progressTick;
    private Uri[] batch;
    private Consumer<Uri[]> completion;
    private int index;
    private long uploadLimit;

    HyperCompress(Activity activity){this.activity=activity;}

    private static final class Info {
        String name,mime;
        long size,duration;
        int width,height,rotation,audioTracks,videoTracks,otherTracks,audioRate,channels,audioBitrate;
        double fps;
        boolean hdr;
        int displayWidth(){return rotation%180==0?width:height;}
        int displayHeight(){return rotation%180==0?height:width;}
    }
    private static int integer(MediaFormat f,String key,int fallback){
        try{return f.containsKey(key)?f.getInteger(key):fallback;}catch(Exception ex){return fallback;}
    }
    private static long number(String v,long fallback){
        try{return Long.parseLong(v);}catch(Exception ex){return fallback;}
    }
    private Info inspect(Uri uri) throws Exception {
        Info i=new Info();i.name="episode.mp4";i.mime=activity.getContentResolver().getType(uri);
        if(!"content".equals(uri.getScheme()))throw new IllegalArgumentException("Not a local document");
        try(Cursor c=activity.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){
            if(c!=null&&c.moveToFirst()){if(!c.isNull(0))i.name=c.getString(0);if(!c.isNull(1))i.size=c.getLong(1);}
        }
        if(i.size<=0)try(android.content.res.AssetFileDescriptor fd=activity.getContentResolver().openAssetFileDescriptor(uri,"r")){if(fd!=null)i.size=fd.getLength();}
        if(i.size<HyperCompressPolicy.MIN_BYTES&& !uri.getAuthority().equals(activity.getPackageName()+".optimized"))return i;
        MediaMetadataRetriever retriever=new MediaMetadataRetriever();
        try{
            retriever.setDataSource(activity,uri);
            i.duration=number(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION),0);
            i.rotation=(int)number(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION),0);
        }finally{retriever.release();}
        MediaExtractor extractor=new MediaExtractor();
        try{
            extractor.setDataSource(activity,uri,null);
            for(int t=0;t<extractor.getTrackCount();t++){
                MediaFormat f=extractor.getTrackFormat(t);String mime=f.getString(MediaFormat.KEY_MIME);
                if(mime==null){i.otherTracks++;continue;}
                if(mime.startsWith("video/")){
                    i.videoTracks++;i.mime=mime;i.width=integer(f,MediaFormat.KEY_WIDTH,0);i.height=integer(f,MediaFormat.KEY_HEIGHT,0);
                    i.fps=integer(f,MediaFormat.KEY_FRAME_RATE,0);
                    int transfer=integer(f,MediaFormat.KEY_COLOR_TRANSFER,-1);
                    i.hdr=transfer==MediaFormat.COLOR_TRANSFER_ST2084||transfer==MediaFormat.COLOR_TRANSFER_HLG||integer(f,MediaFormat.KEY_COLOR_STANDARD,-1)==MediaFormat.COLOR_STANDARD_BT2020;
                    if(!MimeTypes.VIDEO_H264.equals(mime))i.otherTracks++;
                }else if(mime.startsWith("audio/")){
                    i.audioTracks++;i.audioRate=integer(f,MediaFormat.KEY_SAMPLE_RATE,0);i.channels=integer(f,MediaFormat.KEY_CHANNEL_COUNT,0);
                    i.audioBitrate=integer(f,MediaFormat.KEY_BIT_RATE,192000);
                    if(!MimeTypes.AUDIO_AAC.equals(mime))i.otherTracks++;
                }else i.otherTracks++;
            }
        }finally{extractor.release();}
        return i;
    }
    void prepare(Uri[] originals,long maxUploadBytes,Consumer<Uri[]> done){
        if(closed||originals==null||originals.length==0){done.accept(originals);return;}
        if(busy){done.accept(originals);return;}
        busy=true;batch=originals.clone();completion=done;index=0;uploadLimit=maxUploadBytes;
        next();
    }
    private void next(){
        if(closed)return;
        if(index>=batch.length){
            Uri[] result=batch;Consumer<Uri[]> callback=completion;
            busy=false;batch=null;completion=null;callback.accept(result);return;
        }
        final Uri original=batch[index];final int ticket=++generation;
        io.execute(()->{
            Info info=null;int target=0;
            try{
                info=inspect(original);
                if(info.videoTracks==1&&info.audioTracks<=1&&info.otherTracks==0&&!info.hdr)
                    target=HyperCompressPolicy.targetVideoBitrate(info.size,info.duration,info.width,info.height,info.fps,info.audioBitrate);
            }catch(Exception ignored){}
            final Info candidate=info;final int bitrate=target;
            ui.post(()->{
                if(closed||ticket!=generation)return;
                if(bitrate<=0||candidate==null){index++;next();return;}
                begin(original,candidate,bitrate,ticket);
            });
        });
    }
    private void begin(Uri original,Info info,int bitrate,int ticket){
        File root=new File(activity.getFilesDir(),"hypercompress");
        if(!root.exists()&&!root.mkdirs()){index++;next();return;}
        // Avoid filling the device; store accepted files for resumable uploads.
        if(root.getUsableSpace()<info.size*2+128*HyperCompressPolicy.MIB){index++;next();return;}
        File folder=new File(root,UUID.randomUUID().toString());
        if(!folder.mkdir()){index++;next();return;}
        String base=info.name==null?"episode":info.name.replaceAll("[^\\p{L}\\p{N}._ -]","_").replaceFirst("(?i)\\.[^.]+$","");
        if(base.length()>100)base=base.substring(0,100);
        if(base.isEmpty()||base.equals(".")||base.equals(".."))base="episode";
        output=new File(folder,base+".mp4");
        final File candidate=output;
        try{
            LinearLayout panel=showSheet("Optimizing video","Keeping your original resolution and audio. "+mb(info.size)+" selected.");
            ProgressBar bar=new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(100);bar.setIndeterminate(true);panel.addView(bar);
            TextView progress=label("Preparing local encoder…",13,0xffb1bac9);panel.addView(progress);
            Button keep=button("Use original",false);panel.addView(keep);
            keep.setOnClickListener(v->finish(ticket,null));
            DefaultEncoderFactory factory=new DefaultEncoderFactory.Builder(activity)
                .setEnableFallback(false)
                .setRequestedVideoEncoderSettings(new VideoEncoderSettings.Builder().setBitrate(bitrate).build())
                .build();
            transformer=new Transformer.Builder(activity).setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC).setEncoderFactory(factory)
                .addListener(new Transformer.Listener(){
                    @Override public void onCompleted(Composition composition,ExportResult result){
                        if(ticket!=generation||closed)return;
                        stopProgress();transformer=null;
                        progress.setText("Checking video quality and file size…");bar.setIndeterminate(true);
                        io.execute(()->{
                            Uri ready=null;
                            try{
                                Uri candidateUri=FileProvider.getUriForFile(activity,activity.getPackageName()+".optimized",candidate);
                                Info actual=inspect(candidateUri);
                                if(HyperCompressPolicy.acceptSize(info.size,candidate.length(),uploadLimit)&&
                                   HyperCompressPolicy.acceptDuration(info.duration,actual.duration)&&
                                   actual.videoTracks==1&&actual.otherTracks==0&&actual.audioTracks==info.audioTracks&&
                                   actual.displayWidth()==info.displayWidth()&&actual.displayHeight()==info.displayHeight()&&
                                   actual.fps>0&&Math.abs(actual.fps-info.fps)<=1.0&&
                                   (actual.audioTracks==0||(actual.audioRate==info.audioRate&&actual.channels==info.channels)))ready=candidateUri;
                            }catch(Exception ignored){}
                            Uri verified=ready;
                            ui.post(()->{
                                if(closed||ticket!=generation)return;
                                if(verified==null){finish(ticket,null);return;}
                                showResult(info,candidate,verified,ticket);
                            });
                        });
                    }
                    @Override public void onError(Composition composition,ExportResult result,ExportException error){
                        if(ticket==generation&&!closed)finish(ticket,null);
                    }
                }).build();
            transformer.start(new EditedMediaItem.Builder(MediaItem.fromUri(original)).build(),candidate.getAbsolutePath());
            ProgressHolder holder=new ProgressHolder();
            progressTick=new Runnable(){public void run(){
                if(ticket!=generation||closed||transformer==null)return;
                if(transformer.getProgress(holder)==Transformer.PROGRESS_STATE_AVAILABLE){
                    bar.setIndeterminate(false);bar.setProgress(holder.progress);progress.setText("Optimizing · "+holder.progress+"%");
                }
                ui.postDelayed(this,400);
            }};ui.post(progressTick);
        }catch(Exception ex){finish(ticket,null);}
    }
    private void showResult(Info info,File candidate,Uri verified,int ticket){
        closeSheet();
        int saving=(int)Math.round(100*(1-candidate.length()/(double)info.size));
        LinearLayout panel=showSheet("Video optimized",mb(info.size)+" → "+mb(candidate.length())+"  ·  "+saving+"% smaller\nResolution and duration checked. Compression can change visual detail; original remains on your device.");
        Button use=button("Use optimized video",true);panel.addView(use);use.setOnClickListener(v->finish(ticket,verified));
        Button keep=button("Keep original",false);panel.addView(keep);keep.setOnClickListener(v->finish(ticket,null));
    }
    private void finish(int ticket,Uri chosen){
        if(ticket!=generation||closed)return;
        generation++;stopProgress();
        if(transformer!=null){Transformer old=transformer;transformer=null;try{old.cancel();}catch(Exception ignored){}}
        closeSheet();
        if(chosen!=null)batch[index]=chosen;
        else if(output!=null){File parent=output.getParentFile();output.delete();if(parent!=null)parent.delete();}
        output=null;index++;next();
    }
    private void stopProgress(){if(progressTick!=null){ui.removeCallbacks(progressTick);progressTick=null;}}
    private void closeSheet(){if(sheet!=null){sheet.dismiss();sheet=null;}}
    void close(){
        closed=true;generation++;stopProgress();if(transformer!=null){try{transformer.cancel();}catch(Exception ignored){}transformer=null;}
        closeSheet();io.shutdownNow();if(output!=null){File p=output.getParentFile();output.delete();if(p!=null)p.delete();output=null;}
        completion=null;batch=null;
    }
    private int dp(int n){return Math.round(n*activity.getResources().getDisplayMetrics().density);}
    private static String mb(long size){return String.format(java.util.Locale.US,"%.1f MB",size/1048576.0);}
    private TextView label(String text,int size,int color){TextView v=new TextView(activity);v.setText(text);v.setTextSize(size);v.setTextColor(color);v.setPadding(0,dp(6),0,dp(6));return v;}
    private Button button(String text,boolean primary){Button b=new Button(activity);b.setText(text);b.setAllCaps(false);b.setTextColor(Color.WHITE);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(primary?0xffe92531:0xff343c49));b.setMinHeight(dp(48));return b;}
    private LinearLayout showSheet(String title,String detail){
        Dialog d=new Dialog(activity);sheet=d;d.requestWindowFeature(Window.FEATURE_NO_TITLE);d.setCancelable(false);
        LinearLayout panel=new LinearLayout(activity);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(22),dp(18),dp(22),dp(24));
        GradientDrawable bg=new GradientDrawable();bg.setColor(0xff1b2029);bg.setCornerRadii(new float[]{dp(24),dp(24),dp(24),dp(24),0,0,0,0});panel.setBackground(bg);
        TextView brand=label("ADDISREEL  /  HYPERCOMPRESS",11,0xffff747a);panel.addView(brand);
        TextView head=label(title,23,0xfff4f5f7);head.setTypeface(null,android.graphics.Typeface.BOLD);panel.addView(head);
        panel.addView(label(detail,14,0xffc4cad4));
        d.setContentView(panel);d.show();Window w=d.getWindow();
        if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);w.setGravity(Gravity.BOTTOM);w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);w.setDimAmount(.55f);}
        return panel;
    }
}
