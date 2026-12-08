package et.addisreel.studio;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;
public final class StudioInstallReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent result){
        int state=result.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
        if(state==PackageInstaller.STATUS_PENDING_USER_ACTION){
            Intent confirm=result.getParcelableExtra(Intent.EXTRA_INTENT);
            if(confirm!=null){confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);context.startActivity(confirm);}
        }else if(state!=PackageInstaller.STATUS_SUCCESS)Toast.makeText(context,"Studio update was not installed. Open App updates to retry.",Toast.LENGTH_LONG).show();
    }
}
