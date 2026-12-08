package et.addisreel.studio;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PackageInstaller;
import android.app.PendingIntent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ProgressBar;
import android.widget.Button;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Locale;

final class StudioUpdater {
    private static final String ORIGIN="https://addisreel-studio-updates.eddieaman475.workers.dev";
    private static final long LIMIT=50L*1024*1024;
    private final Activity host;
    private AlertDialog dialog;
    private TextView status;
    private Button action;
    private ProgressBar progress;
    private JSONObject release;
    private File verified;
    private boolean busy;
    StudioUpdater(Activity host){this.host=host;}
    private long code(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
    private PackageInfo installed() throws Exception {return host.getPackageManager().getPackageInfo(host.getPackageName(),PackageManager.GET_SIGNATURES);}
    private void ui(Runnable task){host.runOnUiThread(()->{if(!host.isFinishing()&&!host.isDestroyed()&&dialog!=null&&dialog.isShowing())task.run();});}
    void open(){
        if(dialog!=null&&dialog.isShowing())return;
        if(busy)return;
        LinearLayout content=new LinearLayout(host);content.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(20*host.getResources().getDisplayMetrics().density);content.setPadding(pad,pad,pad,pad);
        TextView version=new TextView(host);
        try{PackageInfo p=installed();version.setText("Installed Studio "+p.versionName+" · Build "+code(p));}catch(Exception e){version.setText("Installed Studio");}
        content.addView(version);
        status=new TextView(host);status.setPadding(0,pad/2,0,pad/2);status.setText("Check for a signed Studio update.");content.addView(status);
        progress=new ProgressBar(host,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);progress.setVisibility(android.view.View.GONE);content.addView(progress);
        action=new Button(host);action.setAllCaps(false);action.setText("Check for updates");content.addView(action);
        action.setOnClickListener(v->{if(busy)return;if(verified!=null&&verified.isFile())install();else if(release!=null)download();else check();});
        dialog=new AlertDialog.Builder(host).setTitle("Studio app updates").setView(content).setNegativeButton("Close",null).create();
        dialog.show();
        release=null;verified=null;check();
    }
    private HttpURLConnection connect(String path) throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(ORIGIN+path).openConnection();
        c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setInstanceFollowRedirects(false);return c;
    }
    private void lock(String message){busy=true;action.setEnabled(false);status.setText(message);}
    private void unlock(String message,String label){busy=false;status.setText(message);action.setText(label);action.setEnabled(true);}
    private void check(){
        lock("Checking for Studio updates…");
        new Thread(()->{
            HttpURLConnection c=null;
            try{
                c=connect("/v1/latest");int response=c.getResponseCode();
                if(response==404){ui(()->unlock("No Studio release has been published yet.","Check again"));return;}
                if(response!=200)throw new IOException("Update service HTTP "+response);
                ByteArrayOutputStream buffer=new ByteArrayOutputStream();
                try(InputStream in=c.getInputStream()){byte[] bytes=new byte[4096];int n;while((n=in.read(bytes))!=-1){if(buffer.size()+n>16384)throw new IOException("Invalid release manifest");buffer.write(bytes,0,n);}}
                JSONObject j=new JSONObject(buffer.toString("UTF-8"));
                String version=j.getString("version"),hash=j.getString("sha256");
                if(!host.getPackageName().equals(j.getString("packageName"))||!version.matches("[0-9]+\\.[0-9]+\\.[0-9]+")||!hash.matches("[a-fA-F0-9]{64}"))throw new IOException("Invalid Studio release");
                if(j.getLong("versionCode")<=code(installed())){ui(()->unlock("Studio is up to date.","Check again"));return;}
                ui(()->{release=j;unlock("Studio "+version+" available. "+j.optString("notes"),"Download and install");});
            }catch(Exception e){ui(()->unlock("Update check failed. "+e.getMessage(),"Check again"));}
            finally{if(c!=null)c.disconnect();host.runOnUiThread(()->busy=false);}
        },"studio-update-check").start();
    }
    private void download(){
        final JSONObject target=release;lock("Downloading signed Studio update…");progress.setVisibility(android.view.View.VISIBLE);
        new Thread(()->{
            HttpURLConnection c=null;File file=new File(host.getCacheDir(),"studio-update.apk");
            try{
                c=connect("/v1/apk/"+target.getString("version"));if(c.getResponseCode()!=200)throw new IOException("Download unavailable");
                long total=c.getContentLengthLong(),received=0;if(total>LIMIT)throw new IOException("Update too large");
                MessageDigest sha=MessageDigest.getInstance("SHA-256");
                try(InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(file)){byte[] bytes=new byte[32768];int n;while((n=in.read(bytes))!=-1){received+=n;if(received>LIMIT)throw new IOException("Update too large");out.write(bytes,0,n);sha.update(bytes,0,n);final int pct=total>0?(int)Math.min(99,received*100/total):0;ui(()->progress.setProgress(pct));}}
                StringBuilder actual=new StringBuilder();for(byte b:sha.digest())actual.append(String.format(Locale.ROOT,"%02x",b&255));
                if(!actual.toString().equalsIgnoreCase(target.getString("sha256")))throw new IOException("SHA-256 verification failed");
                PackageInfo archive=host.getPackageManager().getPackageArchiveInfo(file.getAbsolutePath(),PackageManager.GET_SIGNATURES);
                PackageInfo current=installed();
                if(archive==null||!current.packageName.equals(archive.packageName)||code(archive)<=code(current)||code(archive)!=target.getLong("versionCode")||archive.signatures==null||current.signatures==null||!Arrays.equals(archive.signatures,current.signatures))throw new IOException("Package, version or signing certificate mismatch");
                ui(()->{verified=file;progress.setProgress(100);unlock("Download verified. Confirm the installation in Android.","Install update");install();});
            }catch(Exception e){file.delete();ui(()->unlock("Download failed: "+e.getMessage(),"Retry download"));}
            finally{if(c!=null)c.disconnect();host.runOnUiThread(()->busy=false);}
        },"studio-update-download").start();
    }
    private void install(){
        if(verified==null||!verified.isFile())return;
        try{
            JSONObject transfer=UploadStore.read(host);
            if(transfer!=null&&("running".equals(transfer.optString("state"))||"queued".equals(transfer.optString("state")))){status.setText("Pause or finish your current upload before installing.");return;}
            if(Build.VERSION.SDK_INT>=26&&!host.getPackageManager().canRequestPackageInstalls()){
                host.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+host.getPackageName())));
                status.setText("Allow installs from Studio, then return and tap Install update.");return;
            }
            PackageInstaller installer=host.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(host.getPackageName());params.setSize(verified.length());
            int id=installer.createSession(params);
            try(PackageInstaller.Session session=installer.openSession(id)){
                try(InputStream in=new FileInputStream(verified);OutputStream out=session.openWrite("base.apk",0,verified.length())){
                    byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1)out.write(b,0,n);session.fsync(out);
                }
                Intent result=new Intent(host,StudioInstallReceiver.class).setAction("et.addisreel.studio.INSTALL_RESULT");
                int flags=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0);
                session.commit(PendingIntent.getBroadcast(host,id,result,flags).getIntentSender());
            }catch(Exception e){installer.abandonSession(id);throw e;}
            status.setText("Follow Android's installation confirmation.");
        }catch(Exception e){status.setText("Installation could not start: "+e.getMessage());}
    }
}
