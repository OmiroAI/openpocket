package ai.omiro.openpocket;

import ai.omiro.openpocket.core.Transcriber;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import androidx.work.*;
import org.json.JSONObject;

public final class ProcessingWorker extends Worker {
    static final androidx.lifecycle.MutableLiveData<String> updates=new androidx.lifecycle.MutableLiveData<>();
    static final Object MODEL_SLOT=new Object();
    private static volatile String activeRecording;
    private static final java.util.Set<String> agentDeliveries=java.util.concurrent.ConcurrentHashMap.newKeySet();
    // A later manual send can arrive while a previously requested summary is already running.
    private static final java.util.Set<String> postProcessing=java.util.concurrent.ConcurrentHashMap.newKeySet();
    static boolean claimPostProcessing(String id){return postProcessing.add(id);}
    static void releasePostProcessing(String id){postProcessing.remove(id);}
    static boolean isSending(String id){return agentDeliveries.contains(id);}
    static boolean isTranscribing(String id){return id.equals(activeRecording);}
    public ProcessingWorker(Context context,WorkerParameters params){super(context,params);}
    static void schedule(Context app,String id){
        enqueue(app,id,ExistingWorkPolicy.KEEP);
    }
    static void retryWaitingDelivery(Context app,String id){enqueue(app,id,ExistingWorkPolicy.REPLACE);}
    static void queueReviewed(Context app,String id){
        enqueue(app,id,ExistingWorkPolicy.APPEND_OR_REPLACE);
    }
    private static void enqueue(Context app,String id,ExistingWorkPolicy policy){
        OneTimeWorkRequest work=new OneTimeWorkRequest.Builder(ProcessingWorker.class)
            .setInputData(new Data.Builder().putString("id",id).build()).build();
        WorkManager.getInstance(app).enqueueUniqueWork("process:"+id,policy,work);
    }
    static Transcriber transcriber(Context context,JSONObject config, java.util.function.IntConsumer progress) throws Exception {
        if (!config.getBoolean("local")) return ProcessingHttp.whisper(config);
        String model = config.getString("model");
        if (LocalSenseVoice.ID.equals(model)) return new LocalSenseVoice(context, progress);
        return new LocalWhisper(context, model, config.optBoolean("gpu"), config.optString("phrases"), progress);
    }

    @Override public Result doWork(){
        String id=getInputData().getString("id");
        try(Store store=new Store(getApplicationContext())){
            SQLiteDatabase db=store.getWritableDatabase();
            String stage,profile;int completed;boolean rerun;
            try(Cursor c=db.rawQuery("SELECT stage,profile,chunks,rerun_draft IS NOT NULL FROM processing WHERE id=? AND error IS NULL",new String[]{id})){
                if(!c.moveToFirst())return Result.success();
                stage=c.getString(0);profile=c.getString(1);completed=c.getInt(2);rerun=c.getInt(3)!=0;
            }
            try {
                JSONObject config=new JSONObject(new SecureStore(getApplicationContext()).get("processing:"+profile));
                Recording r=store.recording(id);
                if(stage.equals("transcribe")){
                    if(r==null || r.localPath==null)return Result.success();
                    int chunkSeconds=uploadSeconds(config);
                    AppSettings settings=new AppSettings(getApplicationContext());
                    if(settings.transcriptionPaused())return Result.success();
                    synchronized(MODEL_SLOT){
                        if(settings.transcriptionPaused())return Result.success();
                        if(isStopped())return Result.retry();
                        activeRecording=id;
                        updates.postValue(id);
                        java.util.function.IntConsumer downloading = percent -> progress(db,id,"Downloading model · "+percent+"%");
                        try(Transcriber provider=transcriber(getApplicationContext(),config,downloading)){
                            String column=rerun?"rerun_draft":"transcript";
                            String ends=rerun?"draft_ends":"transcript_ends";
                            String joined="trim("+column+" || ' ' || ?1)";
                            // Commit code-point offsets with the text. A resumed pre-upgrade
                            // transcript keeps NULL offsets because its earlier boundaries are unknown.
                            String checkpoint="UPDATE processing SET chunks=chunks+1,"+column+"="+joined+
                                ","+ends+"=(CASE WHEN chunks=0 THEN '"+chunkSeconds+";' ELSE "+ends+" || ',' END) || length("+joined+") || ':' || ?4"+
                                " WHERE id=?2 AND chunks=?3 AND stage='transcribe'";
                            var pipeline=new ai.omiro.openpocket.core.TranscriptPipeline(provider,completed,
                                (index,text,count)->db.execSQL(checkpoint,new Object[]{text,id,index,(index*(long)chunkSeconds*16000)+count}),this::isStopped,chunkSeconds);
                            boolean local=config.getBoolean("local");
                            String format=config.optString("uploadFormat");
                            try(var uploads=local?null:new SavedUploads(pipeline,completed,settings::transcriptionPaused)){
                                AudioChunks.read(r.localPath,chunkSeconds,(index,samples,count)->{
                                    if(isStopped())throw new InterruptedException();
                                    if(settings.transcriptionPaused())throw new SavedUploads.Paused();
                                    if(index<completed)return;
                                    Runnable report=()->progress(db,id,"Transcribing · "+Math.min(r.durationSeconds,index*(long)chunkSeconds)+" of "+r.durationSeconds+" sec");
                                    if(local){
                                        report.run();
                                        pipeline.accept(index,samples,count);
                                    }else{
                                        uploads.accept(index,count,()->{
                                            UploadAudio audio=UploadAudio.saved(format,r.localPath,index,samples,count);
                                            return ()->{report.run();return ProcessingHttp.upload(config,audio);};
                                        });
                                    }
                                });
                            }
                        }finally{activeRecording=null;updates.postValue(id);}
                    }
                    if(isStopped())return Result.success();
                    if(rerun){
                        db.execSQL("UPDATE processing SET transcript=rerun_draft,transcript_ends=draft_ends,draft_ends=NULL,rerun_draft=NULL,stage='done',progress=NULL WHERE id=? AND stage='transcribe'",new Object[]{id});
                        SummaryWorker.schedule(getApplicationContext(),store);
                        updates.postValue(id);
                        return Result.success();
                    }
                    stage=config.optString("agent","None").equals("None") ? "done" :
                        config.optBoolean("reviewBeforeSend") ? "review" : "route";
                    if(stage.equals("route")) store.beginAgentDelivery(id,"transcribe");
                    else db.execSQL("UPDATE processing SET stage=? WHERE id=? AND stage='transcribe'",new Object[]{stage,id});
                    updates.postValue(id);
                    SummaryWorker.schedule(getApplicationContext(),store);
                }
                if(stage.equals("route") && !isStopped()){
                    if(!claimPostProcessing(id))return Result.retry();
                    agentDeliveries.add(id);
                    try{
                        android.content.ContentValues starting=new android.content.ContentValues();
                        starting.putNull("progress");
                        if(isStopped() || db.update("processing",starting,"id=? AND profile=? AND stage='route' AND error IS NULL",new String[]{id,profile})==0)return Result.success();
                        updates.postValue(id);
                        try(Cursor c=db.rawQuery("SELECT transcript,route_context FROM processing WHERE id=? AND stage='route'",new String[]{id})){
                            if(!c.moveToFirst())return Result.success();
                            if (ProviderBook.PAIRED_MUSE.equals(config.optString("agent"))) {
                                Context app=getApplicationContext();
                                if (!config.getString("museIdentity").equals(MuseTranscript.verifiedIdentity(app)))
                                    throw new IllegalStateException("Muse pairing changed");
                                if (app.getSystemService(android.net.ConnectivityManager.class).getActiveNetwork()==null)
                                    throw new java.io.IOException("Offline");
                                android.content.ContentValues claim=new android.content.ContentValues();
                                claim.put("stage","manual_send");
                                if(db.update("processing",claim,"id=? AND stage='route'",new String[]{id})==0)return Result.success();
                                try {
                                    MuseTranscript.send(app,r.localStartWithOffset(),c.getString(0),c.getString(1),config.optString("agentInstructions"));
                                    store.finishManualSend(id,true);
                                } catch(MuseTranscript.BeforeSend beforeSend){
                                    db.execSQL("UPDATE processing SET stage='route',error='Agent delivery needs attention',delivery_issue=? WHERE id=? AND stage='manual_send'",
                                        new Object[]{beforeSend.getMessage()+" The transcript was not sent.",id});
                                    return Result.failure();
                                } catch(Exception uncertain){
                                    store.finishManualSend(id,false);
                                    return Result.failure();
                                }
                                return Result.success();
                            }
                            ProcessingHttp.send(config,r,c.getString(0),c.getString(1));
                            db.execSQL("UPDATE processing SET stage='done',progress='Transcript delivered' WHERE id=?",new Object[]{id});
                        }
                    }finally{
                        agentDeliveries.remove(id);
                        releasePostProcessing(id);
                        SummaryWorker.schedule(getApplicationContext(),store);
                        updates.postValue(id);
                    }
                }
                updates.postValue(id);
                return Result.success();
            } catch(SavedUploads.Paused paused){
                return Result.success();
            } catch(Exception failure){
                if(isStopped())return Result.retry();
                boolean networkFailure=failure instanceof java.io.IOException &&
                    getApplicationContext().getSystemService(android.net.ConnectivityManager.class).getActiveNetwork()==null;
                if(stage.equals("route"))db.execSQL("UPDATE processing SET delivery_issue=? WHERE id=? AND stage='route'",
                    new Object[]{ProcessingHttp.deliveryIssue(failure,networkFailure),id});
                if(networkFailure||getRunAttemptCount()<4){
                    progress(db,id,"Waiting to retry "+(stage.equals("route")?"agent delivery":"transcription"));
                    return Result.retry();
                }
                db.execSQL("UPDATE processing SET error=? WHERE id=? AND stage=? AND error IS NULL",new Object[]{
                    stage.equals("route")?"Agent delivery needs attention":ProcessingHttp.processingIssue(failure,"transcription"),id,stage});
                if(stage.equals("route"))SummaryWorker.schedule(getApplicationContext(),store);
                updates.postValue(id);
                return Result.failure();
            }
        }
    }
    static int uploadSeconds(JSONObject config){
        return !config.optBoolean("local") && config.optInt("uploadSeconds",30)==180 ? 180 : 30;
    }
    private static void progress(SQLiteDatabase db,String id,String value){
        db.execSQL("UPDATE processing SET progress=? WHERE id=?",new Object[]{value,id});
        updates.postValue(id);
    }
}
