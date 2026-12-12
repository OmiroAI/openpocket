package ai.omiro.openpocket;

import android.app.*;
import android.content.Intent;
import android.os.IBinder;

public final class PocketTransferService extends Service {
    private static final int NOTIFICATION=22;
    private SyncEngine engine;
    private Notification notification(String progress){
        String title=engine.activeDownload()==null?"Downloading from Pocket":engine.batchLabel()+" · Pocket";
        return SessionNotification.create(this,"pocket-transfers",title)
            .setContentText(progress).addAction(SessionNotification.action(this,"cancel","Stop downloads now")).build();
    }
    private final androidx.lifecycle.Observer<String> observer=progress->{
        if(!engine.transferring())stopSelf();
        else getSystemService(NotificationManager.class).notify(NOTIFICATION,notification(progress));
    };
    @Override public void onCreate(){super.onCreate();engine=SyncEngine.shared(this);}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        startForeground(NOTIFICATION,notification("Transfer in progress"));
        if(intent!=null && "cancel".equals(intent.getAction()))engine.pauseDownloads(true);
        if(engine.transferring())engine.transferStatus.observeForever(observer);
        else stopSelf(id);
        return START_NOT_STICKY;
    }
    @Override public void onDestroy(){engine.transferStatus.removeObserver(observer);super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
}
