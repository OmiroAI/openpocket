package ai.omiro.openpocket;

import android.app.*;
import android.content.Intent;
import android.media.MediaRecorder;
import android.os.*;
import android.widget.Toast;
import androidx.lifecycle.MutableLiveData;
import java.io.File;

public final class PhoneCaptureService extends Service {
    static final MutableLiveData<PhoneCaptureService> session=new MutableLiveData<>();
    private static final int NOTIFICATION=21;
    MediaRecorder mic;
    LivePhoneCapture live;
    boolean paused;
    private boolean saving;
    private File file;
    private long started,elapsed,pauseAt,pausedMillis;
    long duration(){return (paused?pauseAt:SystemClock.elapsedRealtime())-elapsed-pausedMillis;}
    private Notification notification(){
        return SessionNotification.create(this,"phone-recording",paused?"Recording paused":"Recording on this phone")
            .setWhen(System.currentTimeMillis()-duration()).setUsesChronometer(!paused)
            .addAction(SessionNotification.action(this,paused?"resume":"pause",paused?"Resume":"Pause"))
            .addAction(SessionNotification.action(this,"save","Stop and save")).build();
    }
    @Override public int onStartCommand(Intent intent,int flags,int id){
        String action=intent==null?"":intent.getAction();
        if(saving){
            if("start".equals(action))Toast.makeText(this,"Saving the previous recording",Toast.LENGTH_SHORT).show();
            return START_NOT_STICKY;
        }
        try {
            if("start".equals(action) && mic==null && live==null){
                elapsed=SystemClock.elapsedRealtime();
                startForeground(NOTIFICATION,notification());
                File dir=new File(getFilesDir(),"recordings");
                if(!dir.isDirectory()&&!dir.mkdirs())throw new java.io.IOException();
                String profile=intent.getStringExtra("liveProfile");
                if(profile!=null)live=new LivePhoneCapture(this,dir,profile);
                else {
                file=File.createTempFile("phone-",".m4a",dir);
                mic=new MediaRecorder(this);
                mic.setAudioSource(MediaRecorder.AudioSource.MIC);
                mic.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                mic.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                mic.setOutputFile(file);
                mic.prepare();mic.start();
                }
                elapsed=SystemClock.elapsedRealtime();started=System.currentTimeMillis();pausedMillis=0;paused=false;
            }else if(mic==null && live==null){stopSelf(id);return START_NOT_STICKY;}
            else if("pause".equals(action)&&!paused){if(live!=null)live.paused=true;else mic.pause();pauseAt=SystemClock.elapsedRealtime();paused=true;}
            else if("resume".equals(action)&&paused){if(live!=null)live.paused=false;else mic.resume();pausedMillis+=SystemClock.elapsedRealtime()-pauseAt;paused=false;}
            else if("save".equals(action)||"discard".equals(action)){
                finishRecording("discard".equals(action));return START_NOT_STICKY;
            }
            session.setValue(this);
            getSystemService(NotificationManager.class).notify(NOTIFICATION,notification());
        }catch(Exception e){
            if("start".equals(action)){release();if(file!=null)file.delete();stopSelf(id);}
            Toast.makeText(this,"Could not change microphone recording state",Toast.LENGTH_SHORT).show();
        }
        return START_NOT_STICKY;
    }
    private void release(){if(mic!=null){mic.release();mic=null;}session.setValue(null);}
    private void finishRecording(boolean discard){
        if(live!=null){
            LivePhoneCapture active=live;live=null;saving=true;session.setValue(null);
            getSystemService(NotificationManager.class).notify(NOTIFICATION,SessionNotification.create(this,"phone-recording","Saving recording and finishing transcription").build());
            new Thread(()->{
                try{active.finish(discard,SyncEngine.shared(this).store,started);}
                catch(Exception e){getMainExecutor().execute(()->Toast.makeText(this,"Audio retained locally; saving needs attention",Toast.LENGTH_LONG).show());}
                finally{getMainExecutor().execute(()->stopSelf());}
            },"finish-live-recording").start();
            return;
        }
        File audio=file;
        long seconds=duration()/1000;
        try{
            if(!discard)mic.stop();
        }catch(RuntimeException error){
            release();stopSelf();
            Toast.makeText(this,"Recording could not be finalized",Toast.LENGTH_LONG).show();
            return;
        }
        release();
        if(discard){
            if(!audio.delete())Toast.makeText(this,"Could not remove discarded audio",Toast.LENGTH_LONG).show();
            stopSelf();return;
        }
        saving=true;
        getSystemService(NotificationManager.class).notify(NOTIFICATION,
            SessionNotification.create(this,"phone-recording","Saving recording").build());
        new Thread(()->{
            try{SyncEngine.shared(this).store.savePhone(audio,started,seconds,null,true);}
            catch(Exception error){getMainExecutor().execute(()->Toast.makeText(this,"Audio saved locally but could not be queued",Toast.LENGTH_LONG).show());}
            finally{getMainExecutor().execute(()->{session.setValue(null);stopSelf();});}
        },"save-recording").start();
    }
    @Override public void onDestroy(){if(mic!=null || live!=null)finishRecording(false);super.onDestroy();}
    @Override public IBinder onBind(Intent i){return null;}
}
