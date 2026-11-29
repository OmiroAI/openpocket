package ai.omiro.openpocket;

import ai.omiro.openpocket.core.Transcriber;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import androidx.work.*;
import org.json.JSONObject;

public final class ProcessingWorker extends Worker {
    private static final Object MODEL_SLOT=new Object();
    public ProcessingWorker(Context context,WorkerParameters params){super(context,params);}
    static void schedule(Context app,String id){
        OneTimeWorkRequest work=new OneTimeWorkRequest.Builder(ProcessingWorker.class)
            .setInputData(new Data.Builder().putString("id",id).build()).build();
        WorkManager.getInstance(app).enqueueUniqueWork("process:"+id,ExistingWorkPolicy.KEEP,work);
    }
    @Override public Result doWork(){
        String id=getInputData().getString("id");
        try(Store store=new Store(getApplicationContext())){
            SQLiteDatabase db=store.getWritableDatabase();
            String stage,profile;int completed;
            try(Cursor c=db.rawQuery("SELECT stage,profile,chunks FROM processing WHERE id=? AND error IS NULL",new String[]{id})){
                if(!c.moveToFirst())return Result.success();
                stage=c.getString(0);profile=c.getString(1);completed=c.getInt(2);
            }
            try {
                JSONObject config=new JSONObject(new SecureStore(getApplicationContext()).get("processing:"+profile));
                Recording r=store.recording(id);
                if(stage.equals("transcribe")){
                    synchronized(MODEL_SLOT){
                        if(isStopped())return Result.retry();
                        try(Transcriber provider=config.getBoolean("local")?
                            new LocalWhisper(getApplicationContext().getFilesDir(),config.getString("model")):ProcessingHttp.whisper(config)){
                            AudioChunks.read(r.localPath,(index,samples,count)->{
                                if(isStopped())throw new InterruptedException();
                                if(index<completed)return;
                                String text=provider.transcribe(samples,count);
                                if(isStopped())throw new InterruptedException();
                                db.execSQL("UPDATE processing SET chunks=chunks+1,transcript=trim(transcript || ' ' || ?) WHERE id=? AND chunks=?",
                                    new Object[]{text,id,index});
                            });
                        }
                    }
                    stage=config.optString("agent").equals("None")?"done":"route";
                    db.execSQL("UPDATE processing SET stage=? WHERE id=?",new Object[]{stage,id});
                }
                if(stage.equals("route")){
                    String transcript=android.database.DatabaseUtils.stringForQuery(db,"SELECT transcript FROM processing WHERE id=?",new String[]{id});
                    ProcessingHttp.send(config,r,transcript);
                    db.execSQL("UPDATE processing SET stage='done' WHERE id=?",new Object[]{id});
                }
                return Result.success();
            } catch(Exception failure){
                if(isStopped() || getRunAttemptCount()<4)return Result.retry();
                db.execSQL("UPDATE processing SET error=? WHERE id=?",new Object[]{
                    stage.equals("route")?"Agent delivery needs attention":"Transcription needs attention",id});
                return Result.failure();
            }
        }
    }
}
