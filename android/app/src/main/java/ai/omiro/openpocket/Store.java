package ai.omiro.openpocket;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.time.Instant;

final class Store extends SQLiteOpenHelper {
    private static final java.util.Set<String> opened=new java.util.HashSet<>();
    @Override public void onOpen(SQLiteDatabase db){
        super.onOpen(db);
        synchronized(opened){
            if(opened.add(db.getPath()))db.execSQL("UPDATE processing SET stage='done',progress='Delivery uncertain · check Muse' WHERE stage='manual_send'");
        }
    }
    final CaptureLocation location;
    private final Context app;
    Store(Context context) { this(context,"openpocket.db"); }
    Store(Context context,String name) { super(context,name,null,15); app=context.getApplicationContext(); location = new CaptureLocation(context); }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE destinations(id TEXT PRIMARY KEY,name TEXT NOT NULL,url TEXT NOT NULL,remote_id TEXT NOT NULL)");
        db.execSQL("CREATE TABLE recordings(id TEXT PRIMARY KEY,device TEXT NOT NULL,folder TEXT NOT NULL,file TEXT NOT NULL,state TEXT NOT NULL,local_path TEXT,destination_id TEXT,error TEXT,created_at INTEGER NOT NULL,duration_seconds INTEGER NOT NULL,size INTEGER NOT NULL DEFAULT 0,delivered_at INTEGER NOT NULL DEFAULT 0,updated_at INTEGER NOT NULL,created_iso TEXT NOT NULL,sha256 TEXT,approved INTEGER NOT NULL DEFAULT 1,attempted INTEGER NOT NULL DEFAULT 0,on_pocket INTEGER NOT NULL DEFAULT 1,receipt TEXT,location TEXT)");
        db.execSQL("CREATE TABLE events(id INTEGER PRIMARY KEY AUTOINCREMENT,created_at INTEGER NOT NULL,category TEXT NOT NULL,message TEXT NOT NULL)");
        createProcessing(db);
        ProviderBook.create(db, false);
        createAgentContext(db);
        addLibraryFields(db);
        addRerunDraft(db);
        addDeliveryClock(db);
        SummaryWorker.schema(db);
        addRecordingMetadata(db);
        addTranscriptOffsets(db);
        addDeliveryIssue(db);
        addDeletionResult(db);
    }
    @Override public void onUpgrade(SQLiteDatabase db,int oldVersion,int newVersion) { if(oldVersion<2) db.execSQL("ALTER TABLE recordings ADD COLUMN location TEXT"); if(oldVersion<3)createProcessing(db); else if(oldVersion<4)db.execSQL("ALTER TABLE processing ADD COLUMN progress TEXT"); if(oldVersion<5)ProviderBook.create(db,true); if(oldVersion<6)createAgentContext(db); if(oldVersion<7)addLibraryFields(db); if(oldVersion<8)addRerunDraft(db); if(oldVersion<9)addDeliveryClock(db); if(oldVersion<10)SummaryWorker.schema(db); if(oldVersion<11)addRecordingMetadata(db); if(oldVersion<12)addTranscriptOffsets(db); if(oldVersion<13)addDeliveryIssue(db); if(oldVersion<14)addDeletionResult(db);
        if(oldVersion<15)correctPocketTimes(db);
    }

    // Rebuild from the original filename, never from the offset at upgrade time.
    private static void correctPocketTimes(SQLiteDatabase db){
        try(Cursor rows=db.rawQuery("SELECT id,file FROM recordings WHERE device!='phone' ORDER BY rowid",null)){
            while(rows.moveToNext()){
                Instant start=Protocol.pocketStart(rows.getString(1));
                if(start==null)continue;
                db.execSQL("UPDATE recordings SET created_at=?,created_iso=? WHERE id=?",
                    new Object[]{start.toEpochMilli(),start.toString(),rows.getString(0)});
            }
        }
    }
    private static void addDeletionResult(SQLiteDatabase db){
        db.execSQL("ALTER TABLE recordings ADD COLUMN deletion_message TEXT");
        db.execSQL("ALTER TABLE recordings ADD COLUMN deletion_action TEXT");
    }
    void deletionResult(String id,String message,String action){
        getWritableDatabase().execSQL("UPDATE recordings SET deletion_message=?, deletion_action=? WHERE id=?",new Object[]{message,action,id});
    }
    private static void addDeliveryIssue(SQLiteDatabase db){db.execSQL("ALTER TABLE processing ADD COLUMN delivery_issue TEXT");}
    private static void addTranscriptOffsets(SQLiteDatabase db){
        db.execSQL("ALTER TABLE processing ADD COLUMN transcript_ends TEXT");
        db.execSQL("ALTER TABLE processing ADD COLUMN draft_ends TEXT");
    }

    private static void addRecordingMetadata(SQLiteDatabase db){
        db.execSQL("ALTER TABLE recordings ADD COLUMN generated_title TEXT");
        db.execSQL("ALTER TABLE recordings ADD COLUMN category TEXT");
    }

    void saveSummary(String id,String job,String title,String category,String description){
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try{
            ContentValues v=new ContentValues();v.put("summary",description);v.putNull("summary_error");
            if(db.update("processing",v,"id=? AND summary_job=? AND stage!='transcribe'",new String[]{id,job})==1)
                db.execSQL("UPDATE recordings SET generated_title=?,category=? WHERE id=?",new Object[]{title,category,id});
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    private static void addDeliveryClock(SQLiteDatabase db){
        db.execSQL("ALTER TABLE processing ADD COLUMN transcript_sent_at INTEGER");
        db.execSQL("UPDATE processing SET transcript_sent_at=? WHERE stage='done' AND progress='Transcript delivered'",new Object[]{System.currentTimeMillis()});
        db.execSQL("CREATE TRIGGER transcript_sent AFTER UPDATE OF progress ON processing WHEN NEW.stage='done' AND NEW.progress='Transcript delivered' BEGIN UPDATE processing SET transcript_sent_at=strftime('%s','now')*1000 WHERE id=NEW.id; END");
    }
    private static final String RECORDING_ROWS =
        "SELECT r.*, CASE WHEN p.stage='transcribe' THEN 0 " +
        "WHEN r.state='delivered' AND r.receipt IS NOT NULL THEN r.delivered_at " +
        "WHEN p.stage='done' AND p.progress='Transcript delivered' THEN coalesce(p.transcript_sent_at,0) " +
        "ELSE 0 END AS confirmed_at FROM recordings r LEFT JOIN processing p ON p.id=r.id";

    synchronized List<Recording> recentRecordings(){
        ArrayList<Recording> rows=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery(RECORDING_ROWS+" ORDER BY r.created_at DESC,r.id DESC LIMIT 3",null)){
            while(c.moveToNext())rows.add(from(c));
        }
        return rows;
    }
    private static void addRerunDraft(SQLiteDatabase db){
        db.execSQL("ALTER TABLE processing ADD COLUMN rerun_draft TEXT");
    }
    void rerunTranscription(String id,String replacementProfile){
        getWritableDatabase().execSQL("UPDATE processing SET stage='transcribe',profile=coalesce(?,profile),rerun_draft='',draft_ends=NULL,chunks=0,error=NULL,progress=NULL WHERE id=? AND (stage IN ('done','review') OR (stage='transcribe' AND error IS NOT NULL)) AND EXISTS(SELECT 1 FROM recordings WHERE recordings.id=processing.id AND local_path IS NOT NULL)",new Object[]{replacementProfile,id});
        ProcessingWorker.queueReviewed(app,id);
    }
    private static void addLibraryFields(SQLiteDatabase db){
        db.execSQL("ALTER TABLE recordings ADD COLUMN title TEXT NOT NULL DEFAULT ''");
        db.execSQL("CREATE TABLE dismissed_recordings(id TEXT PRIMARY KEY)");
    }
    String title(String id){
        return android.database.DatabaseUtils.stringForQuery(getReadableDatabase(),"SELECT title FROM recordings WHERE id=?",new String[]{id});
    }
    void editRecording(String id,String title,String context){
        getWritableDatabase().execSQL("UPDATE recordings SET title=?,agent_context=? WHERE id=?",new Object[]{title,context,id});
    }
    boolean deleteFromLibrary(Recording selected,java.io.File root,boolean audioOnly){
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try{
            Recording r=recording(db,selected.id);
            if(r==null)return !audioOnly;
            if(audioOnly && r.localPath==null)return false;
            if(!audioOnly && android.database.DatabaseUtils.longForQuery(db,"SELECT count(*) FROM processing WHERE id=? AND stage IN ('route','manual_send') AND error IS NULL",new String[]{r.id})!=0)return false;
            if(r.localPath!=null){
                java.io.File audio=new java.io.File(r.localPath);
                if(!root.getCanonicalFile().equals(audio.getCanonicalFile().getParentFile()) || audio.exists()&&!audio.delete())return false;
            }
            if(audioOnly){
                db.execSQL("UPDATE recordings SET local_path=NULL,state='audio_removed',error=NULL WHERE id=?",new Object[]{r.id});
                db.execSQL("UPDATE processing SET stage='audio_removed',error=NULL,progress=NULL WHERE id=? AND stage='transcribe'",new Object[]{r.id});
                db.setTransactionSuccessful();return true;
            }
            if(!r.device.equals("phone"))db.execSQL("INSERT OR IGNORE INTO dismissed_recordings VALUES(?)",new Object[]{r.id});
            db.delete("processing","id=?",new String[]{r.id});
            db.delete("recordings","id=?",new String[]{r.id});
            db.setTransactionSuccessful();
            return true;
        }catch(java.io.IOException ex){return false;}finally{db.endTransaction();}
    }
    private static void createAgentContext(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE recordings ADD COLUMN agent_context TEXT NOT NULL DEFAULT ''");
        db.execSQL("ALTER TABLE processing ADD COLUMN route_context TEXT NOT NULL DEFAULT ''");
    }

    String recordingContext(String id) {
        return android.database.DatabaseUtils.stringForQuery(getReadableDatabase(),
            "SELECT agent_context FROM recordings WHERE id=?",new String[]{id});
    }

    void saveRecordingContext(String id,String value) {
        getWritableDatabase().execSQL("UPDATE recordings SET agent_context=? WHERE id=?",new Object[]{value,id});
    }

    void beginAgentDelivery(String id,String fromStage) {
        getWritableDatabase().execSQL("UPDATE processing SET stage='route',delivery_issue=NULL,progress=NULL,route_context=" +
            "(SELECT trim(title || char(10) || agent_context, char(10) || ' ') FROM recordings WHERE recordings.id=processing.id) WHERE id=? AND stage=?",
            new Object[]{id,fromStage});
    }

    private static void createProcessing(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE processing_config(singleton INTEGER PRIMARY KEY CHECK(singleton=1), profile TEXT NOT NULL)");
        db.execSQL("CREATE TABLE processing(id TEXT PRIMARY KEY,profile TEXT NOT NULL,stage TEXT NOT NULL DEFAULT 'transcribe',chunks INTEGER NOT NULL DEFAULT 0,transcript TEXT NOT NULL DEFAULT '',error TEXT,progress TEXT)");
        String enqueue=" INSERT OR IGNORE INTO processing(id,profile) SELECT NEW.id,profile FROM processing_config; END";
        db.execSQL("CREATE TRIGGER queue_recording AFTER INSERT ON recordings BEGIN"+enqueue);
    }
    void scheduleProcessing() {
        SummaryWorker.schedule(app,this);
        try(android.database.Cursor c=getReadableDatabase().rawQuery("SELECT p.id FROM processing p JOIN recordings r ON r.id=p.id WHERE (p.stage='route' OR (r.local_path IS NOT NULL AND p.stage='transcribe')) AND p.error IS NULL",null)){
            while(c.moveToNext()) ProcessingWorker.schedule(app,c.getString(0));
        }
    }
    void resumeTranscriptionQueue(){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT p.id FROM processing p JOIN recordings r ON r.id=p.id WHERE p.stage='transcribe' AND p.error IS NULL AND r.local_path IS NOT NULL",null)){
            while(c.moveToNext())ProcessingWorker.queueReviewed(app,c.getString(0));
        }
    }
    String processingProfile(){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT profile FROM processing_config",null)){
            return c.moveToFirst()?c.getString(0):null;
        }
    }
    boolean retryDelivery(String id,boolean uncertain,boolean waiting){
        ContentValues values=new ContentValues();
        values.put("stage","route");
        values.putNull("error");
        values.putNull("progress");
        values.putNull("delivery_issue");
        String expected=uncertain?"stage='done' AND progress='Delivery uncertain · check Muse'":
            waiting?"stage='route' AND error IS NULL AND progress='Waiting to retry agent delivery'":"stage='route' AND error IS NOT NULL";
        return getWritableDatabase().update("processing",values,"id=? AND "+expected,new String[]{id})==1;
    }

    void finishManualSend(String id,boolean sent){
        getWritableDatabase().execSQL("UPDATE processing SET stage='done',progress=? WHERE id=? AND stage='manual_send'",new Object[]{sent?"Transcript delivered":"Delivery uncertain · check Muse",id});
    }
    String processingStatus(String id){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT stage,chunks,error,progress FROM processing WHERE id=?",new String[]{id})){
            if(!c.moveToFirst())return null;
            if(!c.isNull(2))return "transcribe".equals(c.getString(0))?"Transcription needs attention":c.getString(2);
            switch(c.getString(0)){
            case "audio_removed":return "Audio removed";
            case "manual_send":return "Transcript delivery pending · check Muse";
            case "done":return "Transcript delivered".equals(c.getString(3)) || "Delivery uncertain · check Muse".equals(c.getString(3))?c.getString(3):"Transcribed";
            case "review":return "Transcribed · ready for review";
            case "route":return "Waiting to retry agent delivery".equals(c.getString(3))?c.getString(3):"Transcript saved · sending to agent";
            default:
                String progress=c.getString(3);
                if(!ProcessingWorker.isTranscribing(id) && new AppSettings(app).transcriptionPaused())return "Transcription paused";
                if(!ProcessingWorker.isTranscribing(id))
                    return "Waiting to retry transcription".equals(progress)?progress:"Queued for transcription";
                if(progress!=null && (progress.startsWith("Downloading model") || progress.startsWith("Transcribing")))return progress;
                return "Transcribing";
            }
        }
    }
    String summaryStatus(String id,boolean excerpts){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT summary_job,summary_profile IS NOT NULL,summary IS NOT NULL,summary_error IS NOT NULL,stage,rerun_draft IS NOT NULL,transcript!='' FROM processing WHERE id=?",new String[]{id})){
            if(!c.moveToFirst() || c.getInt(6)==0 || !LocalSummary.available(c.getString(4),c.getInt(5)!=0))return null;
            if(c.getInt(2)!=0)return "Summary ready";
            if(c.getInt(1)==0)return excerpts?"On-device excerpts available":null;
            if(c.getInt(3)!=0)return "Summary needs attention";
            if(SummaryWorker.isRunning(c.getString(0)))return "Summarizing";
            return new AppSettings(app).summaryPaused()?"Summary paused":"Summary queued";
        }
    }
    boolean processingNeedsAudio(String id){
        return android.database.DatabaseUtils.longForQuery(getReadableDatabase(),
            "SELECT count(*) FROM processing WHERE id=? AND stage='transcribe'",new String[]{id})!=0;
    }
    synchronized Destination saveDestination(String name,String url,String remoteId) {
        String id=UUID.randomUUID().toString();ContentValues v=new ContentValues();
        v.put("id",id);v.put("name",name);v.put("url",url);v.put("remote_id",remoteId);
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try { db.insertOrThrow("destinations",null,v);db.execSQL("UPDATE recordings SET approved=0 WHERE destination_id IS NOT NULL AND state!='delivered' AND id NOT IN (SELECT id FROM processing)");db.setTransactionSuccessful(); }
        finally { db.endTransaction(); }
        return new Destination(id,name,url,remoteId);
    }
    synchronized Destination destination(String id) {
        if(id==null)return null;
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id,name,url,remote_id FROM destinations WHERE id=?",new String[]{id})) {
            return c.moveToFirst()?new Destination(c.getString(0),c.getString(1),c.getString(2),c.getString(3)):null;
        }
    }
    synchronized void reconcilePocket(String device,java.util.List<PocketFile> files) {
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try {
            db.execSQL("UPDATE recordings SET on_pocket=0 WHERE device=? COLLATE NOCASE AND on_pocket=1",new Object[]{device});
            for(PocketFile file:files)discover(device,file,null);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }
    synchronized void discover(String device,PocketFile file,String destinationId) {
        String id=device.toLowerCase()+":"+file.folder+":"+file.name;
        if(android.database.DatabaseUtils.longForQuery(getReadableDatabase(),"SELECT count(*) FROM dismissed_recordings WHERE id=?",new String[]{id})!=0)return;
        Recording existing=recording(id);
        if(existing!=null){ContentValues v=new ContentValues();v.put("on_pocket",1);getWritableDatabase().update("recordings",v,"id=?",new String[]{id});return;}
        Instant start=Protocol.pocketStart(file.name);
        long created=start==null?0:start.toEpochMilli();
        ContentValues v=new ContentValues();v.put("id",id);v.put("device",device);v.put("folder",file.folder);v.put("file",file.name);v.put("state","pending");v.put("destination_id",destinationId);v.put("location",location.near(created));v.put("created_at",created);v.put("created_iso",Instant.ofEpochMilli(created).toString());v.put("duration_seconds",file.durationSeconds);v.put("updated_at",System.currentTimeMillis());
        getWritableDatabase().insertOrThrow("recordings",null,v);
    }
    synchronized void savePhone(java.io.File file, long started, long seconds, String destination, boolean approved) throws Exception {
        savePhone(file,started,seconds,destination,approved,null,0,"","");
    }
    synchronized void savePhone(java.io.File file,long started,long seconds,String destination,boolean approved,String profile,int chunks,String transcript,String ends) throws Exception {
        ContentValues row = new ContentValues();
        String id="phone:"+UUID.randomUUID();
        row.put("id", id);
        row.put("device", "phone");
        row.put("folder", "");
        row.put("file", file.getName());
        row.put("state", "downloaded");
        row.put("location", location.near(started));
        row.put("created_at", started);
        row.put("created_iso", Instant.ofEpochMilli(started).toString());
        row.put("duration_seconds", seconds);
        row.put("destination_id", destination);
        row.put("approved", approved ? 1 : 0);
        row.put("on_pocket", 0);
        row.put("local_path", file.getAbsolutePath());
        row.put("size", file.length());
        row.put("sha256", AgentApi.digest(file));
        row.put("updated_at", System.currentTimeMillis());
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try {
            db.insertOrThrow("recordings", null, row);
            if(profile!=null){
                db.execSQL("INSERT OR IGNORE INTO processing(id,profile) VALUES(?,?)",new Object[]{id,profile});
                db.execSQL("UPDATE processing SET profile=?,chunks=?,transcript=?,transcript_ends=? WHERE id=?",new Object[]{profile,chunks,transcript,ends.isEmpty()?null:ends,id});
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        scheduleProcessing();
    }
    synchronized void bindUnassigned(String destinationId) {
        if(destinationId==null)return;ContentValues v=new ContentValues();v.put("destination_id",destinationId);v.put("approved",1);
        getWritableDatabase().update("recordings",v,"destination_id IS NULL AND id NOT IN (SELECT id FROM processing)",null);
    }
    synchronized Recording recording(String id) {
        return recording(getReadableDatabase(),id);
    }
    // Transaction callers already hold the database connection. Avoid acquiring the Store monitor here.
    private Recording recording(SQLiteDatabase db,String id) {
        try(Cursor c=db.rawQuery(RECORDING_ROWS+" WHERE r.id=?",new String[]{id})) { return c.moveToFirst()?from(c):null; }
    }
    synchronized List<Recording> recordings() {
        ArrayList<Recording> rows=new ArrayList<>();try(Cursor c=getReadableDatabase().rawQuery(RECORDING_ROWS+" ORDER BY r.created_at DESC,r.id DESC",null)){while(c.moveToNext())rows.add(from(c));}return rows;
    }
    private String str(Cursor c,String k){return c.getString(c.getColumnIndexOrThrow(k));}
    private long num(Cursor c,String k){return c.getLong(c.getColumnIndexOrThrow(k));}
    private Recording from(Cursor c){Recording row = new Recording(str(c,"id"),str(c,"device"),str(c,"folder"),str(c,"file"),str(c,"state"),str(c,"local_path"),str(c,"destination_id"),str(c,"error"),num(c,"created_at"),num(c,"duration_seconds"),num(c,"size"),num(c,"confirmed_at"),str(c,"created_iso"),str(c,"sha256"),num(c,"approved")==1,num(c,"attempted")==1,num(c,"on_pocket")==1);row.location=str(c,"location");row.title=str(c,"title");
        String suggested=str(c,"generated_title");
        if(row.title.isBlank() && suggested!=null)row.title=suggested;
        row.category=str(c,"category");row.deletionMessage=str(c,"deletion_message");row.deletionAction=str(c,"deletion_action");
        return row;}
    synchronized void state(String id,String state,String path,long size,String error) {
        ContentValues v=new ContentValues();v.put("state",state);v.put("updated_at",System.currentTimeMillis());v.put("error",error);
        if(path!=null)v.put("local_path",path);if(size>0)v.put("size",size);if(state.equals("uploading"))v.put("attempted",1);
        getWritableDatabase().update("recordings",v,"id=?",new String[]{id});
    }
    synchronized void downloaded(String id,String path,long size,String hash) {
        ContentValues v=new ContentValues();v.put("state","downloaded");v.put("local_path",path);v.put("size",size);v.put("sha256",hash);v.putNull("error");v.put("updated_at",System.currentTimeMillis());SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try{
            db.execSQL("UPDATE processing SET error=NULL WHERE id=? AND stage='transcribe' AND EXISTS(SELECT 1 FROM recordings WHERE id=? AND local_path IS NULL)",new Object[]{id,id});
            db.update("recordings",v,"id=?",new String[]{id});
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        scheduleProcessing();
    }
    synchronized void delivered(String id,String receipt,long acceptedAt) {
        ContentValues v=new ContentValues();v.put("state","delivered");v.put("receipt",receipt);v.put("delivered_at",acceptedAt);v.putNull("error");getWritableDatabase().update("recordings",v,"id=?",new String[]{id});
    }
    boolean removeDeliveredCopy(String id,java.io.File directory,String playingPath,long cutoff){
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try{
            Recording r=recording(db,id);
            if(r==null || !r.delivered() || r.deliveredAt>cutoff)return false;
            if(r.localPath==null || r.localPath.equals(playingPath))return false;
            String name=r.device.equals("phone")?new java.io.File(r.file).getName():Protocol.remoteStem(r.device,r.file)+".mp3";
            java.io.File audio=new java.io.File(directory,name);
            if(!audio.getAbsolutePath().equals(r.localPath) || audio.exists()&&!audio.delete())return false;
            db.execSQL("UPDATE recordings SET local_path=NULL WHERE id=?",new Object[]{id});
            db.setTransactionSuccessful();
            return true;
        }finally{db.endTransaction();}
    }
    synchronized void deletedFromPocket(String id){ContentValues v=new ContentValues();v.put("on_pocket",0);getWritableDatabase().update("recordings",v,"id=?",new String[]{id});}
    synchronized void retry(String id){getWritableDatabase().execSQL("UPDATE recordings SET state=CASE WHEN local_path IS NULL THEN 'pending' ELSE 'downloaded' END,error=NULL WHERE id=? AND state='failed'",new Object[]{id});}
    synchronized void approveOriginal(String id){ContentValues v=new ContentValues();v.put("approved",1);getWritableDatabase().update("recordings",v,"id=?",new String[]{id});}
    synchronized boolean reassign(String id,String destination){ContentValues v=new ContentValues();v.put("destination_id",destination);v.put("approved",1);return getWritableDatabase().update("recordings",v,"id=? AND attempted=0 AND state!='delivered'",new String[]{id})==1;}
    synchronized void recoverActive(){getWritableDatabase().execSQL("UPDATE recordings SET state=CASE WHEN local_path IS NULL THEN 'pending' ELSE 'downloaded' END WHERE state IN ('downloading','uploading')");}
    synchronized void retryDue(){getWritableDatabase().execSQL("UPDATE recordings SET state=CASE WHEN local_path IS NULL THEN 'pending' ELSE 'downloaded' END,error=NULL WHERE state='failed' AND updated_at<? AND error IN ('Network unavailable','Transfer interrupted','Recorder disconnected','Recorder response timed out','Recorder transfer stalled','Recorder timed out: folder index','Recorder timed out: file size')",new Object[]{System.currentTimeMillis()-60000});}
    synchronized void event(String category,String message){ContentValues v=new ContentValues();v.put("created_at",System.currentTimeMillis());v.put("category",category);v.put("message",message);getWritableDatabase().insert("events",null,v);getWritableDatabase().execSQL("DELETE FROM events WHERE id NOT IN(SELECT id FROM events ORDER BY id DESC LIMIT 200)");}
    synchronized List<String> events(){List<String> rows=new ArrayList<>();java.text.DateFormat format=new java.text.SimpleDateFormat("MM-dd HH:mm",java.util.Locale.US);try(Cursor c=getReadableDatabase().rawQuery("SELECT created_at,category,message FROM events ORDER BY id DESC LIMIT 50",null)){while(c.moveToNext())rows.add(format.format(new java.util.Date(c.getLong(0)))+" · "+c.getString(1)+": "+c.getString(2));}return rows;}
}
