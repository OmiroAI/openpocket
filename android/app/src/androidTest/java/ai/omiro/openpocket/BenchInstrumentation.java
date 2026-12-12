package ai.omiro.openpocket;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.media.MediaExtractor;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/** Explicitly invoked bench runner. Never packaged in the application release. */
public class BenchInstrumentation extends Instrumentation {
    private Bundle args;
    @Override public void onCreate(Bundle arguments){super.onCreate(arguments);args=arguments;start();}
    private void check(boolean condition,String description){if(!condition)throw new AssertionError(description);}
    @Override public void onStart(){Bundle result=new Bundle();try{
        Context context=getTargetContext();
        if("summary".equals(args.getString("mode"))){summary(context);result.putString("stream","PASS: completed transcript queued and summary persisted with original provider");}
        else if("muse-import".equals(args.getString("mode"))){museImport(context);result.putString("stream","PASS: desktop pairing file reached verification and a rejected grant was discarded");}
        else if("licenses".equals(args.getString("mode"))){
            licenses(context);
            result.putString("stream","PASS: every bundled notice is indexed and readable offline");
        }
        else if("capture-times".equals(args.getString("mode"))){
            captureTimes(context);
            result.putString("stream","PASS: Pocket time upgrade, mixed-source ordering and time zone changes");
        }
        else if("recent".equals(args.getString("mode"))){
            recent(context);
            result.putString("stream","PASS: latest three include older and delivered recordings");
        }
        else if("models".equals(args.getString("mode"))){modelConcurrency(context);result.putString("stream","PASS: independent model verification during a blocked download");}
        else if("share".equals(args.getString("mode"))){share(context);result.putString("stream","PASS: audio-only restart, read-only audio URI, short and long transcript sharing");}
        else if("concurrent-delete".equals(args.getString("mode"))){concurrentDelete(context);result.putString("stream","PASS: six delete/cleanup contention scenarios completed and preserved recording state");}
        else if("library-delete".equals(args.getString("mode"))){libraryDelete(context);result.putString("stream","PASS: both deletion scopes");}
        else if("paused-delete".equals(args.getString("mode"))){pausedDelete(context);result.putString("stream","PASS: deleting a paused recording clears its pending processing before resume");}
        else if("standalone".equals(args.getString("mode"))){standalone(context);result.putString("stream","PASS: local transcript committed by background worker");}
        else if("providers".equals(args.getString("mode"))){providers(context);result.putString("stream","PASS: upgrade, provider defaults, spelling hints and queued job isolation");}
        else if("wifi".equals(args.getString("mode"))){wifi(context,result);}
        else if("provision".equals(args.getString("mode"))){provision(context);result.putString("stream","PASS: binding key saved encrypted, read back, and staging file removed\n");}
        else if("ble-recovery".equals(args.getString("mode")) || "ble-fixture-recovery".equals(args.getString("mode"))){
            File input=new File(context.getFilesDir(),"bench-input.json");
            try{
                JSONObject config=new JSONObject(new String(Files.readAllBytes(input.toPath()),StandardCharsets.UTF_8));
                if("ble-recovery".equals(args.getString("mode")))
                    BleRecoveryChecks.run(context,config.getString("device"),config.getString("binding"));
                else BleRecoveryChecks.recordingFixture(context,config.getString("device"),config.getString("binding"));
                result.putString("stream","PASS: Bluetooth recovery checks and inventory verification");
            }finally{Files.deleteIfExists(input.toPath());}
        }
        else if("device".equals(args.getString("mode"))){device(context,result);}
        else {state(context);result.putString("stream","PASS: persistent state, destination isolation, immutable attempted delivery, retry, and Keystore storage\n");}
        finish(-1,result);
    }catch(Throwable e){result.putString("stream","FAIL: "+e.getClass().getSimpleName()+" "+safe(e)+"\n");finish(0,result);}}
    private void licenses(Context context) throws IOException {
        var assets=context.getAssets();
        Set<String> remaining=new HashSet<>(Arrays.asList(assets.list("licenses")));
        check(!remaining.isEmpty(),"Missing license directory");
        for(var notice:LicenseDialog.NOTICES){
            check(remaining.remove(notice.asset()),"Missing or duplicate notice: "+notice.asset());
            List<String> blocks=LicenseDialog.read(assets,notice);
            check(!blocks.isEmpty() && !blocks.get(0).isBlank(),"Empty notice: "+notice.asset());
            if(notice.asset().equals("ONNX-ThirdPartyNotices.txt"))
                check(blocks.size()>1,"Long notices should be split for scrolling");
        }
        check(remaining.isEmpty(),"Unlisted licenses: "+remaining);
    }

    private void captureTimes(Context context){
        String name="capture-times-"+UUID.randomUUID()+".db";
        TimeZone original=TimeZone.getDefault();
        long start=java.time.Instant.parse("2026-07-01T16:30:00Z").toEpochMilli();
        try{
            try(Store store=new Store(context,name)){
                var db=store.getWritableDatabase();
                for(String id:List.of("old","phone","invalid")){
                    db.execSQL("INSERT INTO recordings(id,device,folder,file,state,created_at,duration_seconds,updated_at,created_iso,on_pocket) "+
                        "VALUES(?,?,'2026-07-01',?,'downloaded',?,1,1,'legacy',0)",
                        new Object[]{id,id.equals("phone")?"phone":"pocket",id.equals("invalid")?"20260230000000":"20260701163000",
                            id.equals("phone")?start-1000:start-28800000});
                }
                db.setVersion(14);
            }
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
            try(Store store=new Store(context,name)){
                Recording old=store.recording("old");
                check(old.createdAt==start && old.createdIso.equals("2026-07-01T16:30:00Z") && !old.onPocket,"Upgrade lost Pocket time or location");
                check(old.localStartWithOffset().equals("2026-07-01T12:30:00-04:00"),"Summer offset");
                check(store.recording("invalid").createdIso.equals("legacy"),"Invalid name changed");
                check(store.recording("phone").createdAt==start-1000 && store.recording("phone").createdIso.equals("legacy"),"Phone time changed");
                TimeZone.setDefault(TimeZone.getTimeZone("Asia/Singapore"));
                store.discover("pocket",new PocketFile("2026-07-01","20260701163001",5),null);
                List<Recording> rows=store.recentRecordings();
                check(rows.get(0).createdAt==start+1000 && rows.get(1).id.equals("old") && rows.get(2).id.equals("phone"),"Mixed-source ordering");
                check(old.localStartWithOffset().equals("2026-07-02T00:30:00+08:00"),"Local midnight");
            }
        }finally{TimeZone.setDefault(original);context.deleteDatabase(name);}
    }

    private void recent(Context context){
        String name="recent-"+UUID.randomUUID()+".db";
        try(Store store=new Store(context,name)){
            check(store.recentRecordings().isEmpty(),"Empty library should show an empty recent list");
            for(int i=1;i<=4;i++){
                store.getWritableDatabase().execSQL("INSERT INTO recordings(id,device,folder,file,state,created_at,duration_seconds,updated_at,created_iso,receipt,delivered_at) "+
                    "VALUES(?,?,'','sample','delivered',?,1,1,'','receipt',1)",
                    new Object[]{"row"+i,i%2==0?"phone":"pocket",i});
            }
            List<Recording> rows=store.recentRecordings();
            check(rows.size()==3,"Recent limit");
            for(int i=0;i<3;i++)check(rows.get(i).id.equals("row"+(4-i)),"Recent order");
            check(store.recordings().size()==4,"Library must keep every recording");
        }finally{context.deleteDatabase(name);}
    }

    private void museImport(Context context) throws Exception {
        check(context.getPackageName().endsWith(".standalonebench"), "Use isolated bench");
        MuseVault vault = new MuseVault(context);
        check(vault.state().getCredentials() == null, "Use an unpaired bench");
        File fixture = new File(context.getFilesDir(), "synthetic.musepair");
        byte[] contents = Files.readAllBytes(fixture.toPath());
        check(MusePairToken.INSTANCE.decode(new String(contents, StandardCharsets.UTF_8).trim())
            .getCredentials().getAccessToken().equals("offline-fixture"), "Requires synthetic grant");
        var values = new android.content.ContentValues();
        values.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "synthetic-" + UUID.randomUUID() + ".musepair");
        var resolver = context.getContentResolver();
        var uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        var activity = (MusePairActivity) startActivitySync(new android.content.Intent(context, MusePairActivity.class)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            try (var output = resolver.openOutputStream(uri)) { output.write(contents); }
            var prefs = context.getSharedPreferences("muse-pair-screen", Context.MODE_PRIVATE);
            prefs.edit().remove("status").commit();
            runOnMainSync(() -> activity.onActivityResult(71, android.app.Activity.RESULT_OK, new android.content.Intent().setData(uri)));
            long deadline = android.os.SystemClock.elapsedRealtime() + 30000;
            while (!prefs.getString("status", "").startsWith("Muse could not verify")) {
                check(android.os.SystemClock.elapsedRealtime() < deadline, "Timed out verifying synthetic file");
                Thread.sleep(100);
            }
            check(vault.state().getCredentials() == null && vault.read("pending-import") == null, "Rejected grant retained");
        } finally {
            resolver.delete(uri, null, null);
            Files.deleteIfExists(fixture.toPath());
            runOnMainSync(activity::finish);
        }
    }
    private String safe(Throwable e){if(e instanceof AssertionError)return e.getMessage();if(e instanceof AgentApi.Failure)return e.getMessage();return "Inspect app behavior; private configuration withheld";}
    private void summary(Context context)throws Exception{
        check(context.getPackageName().endsWith(".standalonebench"),"Use an isolated benchmark installation");
        String port=args.getString("fixturePort");
        String kind=args.containsKey("gemma")?Gemma.NAME:args.getString("kind",SummaryWorker.API);
        boolean api=kind.equals(SummaryWorker.API);
        String id=UUID.randomUUID().toString();
        try(Store store=new Store(context)){
            var db=store.getWritableDatabase();
            String previous=SummaryWorker.profile(store);
            try{
                JSONObject config=new JSONObject().put("kind",kind).put("model","fixture-model")
                    .put("url","http://127.0.0.1:"+port+(api?"/v1":"/summary")).put("token","synthetic-fixture-key");
                SummaryWorker.configure(context,store,config);
                db.execSQL("INSERT INTO recordings(id,device,folder,file,state,created_at,duration_seconds,updated_at,created_iso,on_pocket) VALUES(?,'phone','','fixture','downloaded',0,1,0,'fixture',0)",new Object[]{id});
                db.execSQL("INSERT OR REPLACE INTO processing(id,profile,transcript) VALUES(?,'fixture','Alex agreed to send the mockup by Friday.')",new Object[]{id});
                db.execSQL("UPDATE processing SET stage='route' WHERE id=?",new Object[]{id});
                check(android.database.DatabaseUtils.longForQuery(db,
                    "SELECT count(*) FROM processing WHERE id=? AND "+SummaryWorker.AFTER_DELIVERY,
                    new String[]{id})==0,"Summary started before agent delivery");
                db.execSQL("UPDATE processing SET stage='done' WHERE id=?",new Object[]{id});
                SummaryWorker.configure(context,store,null);
                store.scheduleProcessing();
                long deadline=android.os.SystemClock.elapsedRealtime()+150000;
                while(android.os.SystemClock.elapsedRealtime()<deadline){
                    try(var c=db.rawQuery("SELECT summary,summary_error FROM processing WHERE id=?",new String[]{id})){
                        c.moveToFirst();
                        check(c.isNull(1),"Summary job failed");
                        if(!c.isNull(0)){
                            String summary=c.getString(0).toLowerCase(Locale.ROOT);
                            check(!summary.isBlank() && !store.recording(id).title.isBlank(),"Missing description or generated title");
                            check(java.util.Set.of("meeting","discussion","note").contains(store.recording(id).category),"Invalid category");
                            store.editRecording(id,"My title","");
                            check(store.recording(id).title.equals("My title"),"Manual title did not take precedence");
                            return;
                        }
                    }
                    Thread.sleep(200);
                }
                throw new AssertionError("Summary job timed out");
            }finally{
                db.delete("processing","id=?",new String[]{id});
                db.delete("recordings","id=?",new String[]{id});
                db.delete("summary_config",null,null);
                if(previous!=null)db.execSQL("INSERT INTO summary_config VALUES(1,?)",new Object[]{previous});
            }
        }
    }

    private void modelConcurrency(Context context) throws Exception {
        File directory=Files.createTempDirectory(context.getCacheDir().toPath(),"model-test").toFile();
        Context fixture=new android.content.ContextWrapper(context){
            @Override public File getFilesDir(){return directory;}
            @Override public android.content.res.AssetManager getAssets(){return BenchInstrumentation.this.getContext().getAssets();}
        };
        String cached="bench-whisper-a", downloading="bench-whisper-b";
        var executor=java.util.concurrent.Executors.newFixedThreadPool(3);
        var started=new java.util.concurrent.CountDownLatch(1);
        var release=new java.util.concurrent.CountDownLatch(1);
        byte[] weights={1,2,3};
        try(var server=new java.net.ServerSocket(39047,1,java.net.InetAddress.getByName("127.0.0.1"))){
            Files.write(new File(directory,cached+".bin").toPath(),weights);
            var serverTask=executor.submit(()->{
                try(var client=server.accept()){
                    client.setSoTimeout(5000);
                    var reader=new BufferedReader(new InputStreamReader(client.getInputStream(),StandardCharsets.US_ASCII));
                    check(reader.readLine().startsWith("GET /ggml-"+downloading+".bin "),"Unexpected fixture request");
                    for(String header; (header=reader.readLine())!=null && !header.isEmpty();){}
                    var out=client.getOutputStream();
                    out.write("HTTP/1.1 200 OK\r\nContent-Length: 3\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                    out.flush();
                    started.countDown();
                    release.await();
                    out.write(weights);
                }
                return true;
            });
            var first=executor.submit(()->LocalWhisper.model(fixture,downloading,p->{}));
            check(started.await(5,java.util.concurrent.TimeUnit.SECONDS),"Whisper download did not start");
            var second=executor.submit(()->LocalWhisper.model(fixture,cached,p->{}));
            check(second.get(5,java.util.concurrent.TimeUnit.SECONDS).length()==3,"Cached Whisper variant blocked");
            release.countDown();
            first.get(5,java.util.concurrent.TimeUnit.SECONDS);
            serverTask.get(5,java.util.concurrent.TimeUnit.SECONDS);
        }finally{
            release.countDown();
            executor.shutdownNow();
            executor.awaitTermination(5,java.util.concurrent.TimeUnit.SECONDS);
            for(String id:List.of(cached,downloading)){
                new File(directory,id+".bin").delete();
                context.getSharedPreferences("verified_models",Context.MODE_PRIVATE).edit().remove(id).apply();
            }
            directory.delete();
        }
    }

    private void share(Context context) throws Exception {
        String db="share-test-"+UUID.randomUUID()+".db";
        File directory=new File(context.getFilesDir(),"recordings");
        Files.createDirectories(directory.toPath());
        File audio=File.createTempFile("share-test-",".m4a",directory);
        try {
            try(Store store=new Store(context,db)){new ProviderBook(context,store).finishSetup();}
            try(Store store=new Store(context,db)){
                check(!new ProviderBook(context,store).needsSetup(),"onboarding reopened");
                Files.write(audio.toPath(),new byte[]{1,2,3});
                store.savePhone(audio,System.currentTimeMillis(),1,null,true);
                Recording recording=store.recordings().get(0);
                check(store.processingStatus(recording.id)==null,"audio-only recording queued");
                var send=RecordingShare.audio(context,recording);
                check("audio/mp4".equals(send.getType()) && (send.getFlags() & android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0 &&
                    (send.getFlags() & android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)==0,"audio grant or type incorrect");
                try(var input=context.getContentResolver().openInputStream(send.getClipData().getItemAt(0).getUri())){
                    check(Arrays.equals(input.readAllBytes(),new byte[]{1,2,3}),"wrong shared audio");
                }
                var text=RecordingShare.transcript(context,recording,"Synthetic text");
                check("Synthetic text".equals(text.getStringExtra(android.content.Intent.EXTRA_TEXT)),"missing transcript");
                String longText="Synthetic transcript ".repeat(5000);
                var file=RecordingShare.transcript(context,recording,longText);
                try(var input=context.getContentResolver().openInputStream(file.getClipData().getItemAt(0).getUri())){
                    check(longText.equals(new String(input.readAllBytes(),StandardCharsets.UTF_8)),"long transcript truncated");
                }
            }
        } finally {audio.delete();context.deleteDatabase(db);}
    }

    private void pausedDelete(Context context) throws Exception {
        check(context.getPackageName().endsWith(".standalonebench"),"Use an isolated benchmark installation");
        AppSettings settings = new AppSettings(context);
        boolean transcription = settings.transcriptionPaused(), summary = settings.summaryPaused();
        SyncEngine engine = SyncEngine.shared(context);
        Store store = engine.store;
        File root = new File(context.getFilesDir(),"recordings");
        root.mkdirs();
        File audio = File.createTempFile("synthetic-", ".m4a", root);
        try {
            settings.transcriptionPaused(true);
            settings.summaryPaused(true);
            store.savePhone(audio,System.currentTimeMillis(),15*60*60,null,false);
            Recording recording = store.recordings().stream().filter(r -> audio.getPath().equals(r.localPath)).findFirst().orElseThrow();
            store.getWritableDatabase().execSQL("INSERT OR REPLACE INTO processing(id,profile,transcript,chunks) VALUES(?,'fixture','saved checkpoint',1)", new Object[]{recording.id});
            check("Transcription paused".equals(store.processingStatus(recording.id)), "Missing paused state");
            var deleted = new java.util.concurrent.CompletableFuture<Boolean>();
            engine.deleteLibrary(recording,false,deleted::complete);
            check(deleted.get(15,java.util.concurrent.TimeUnit.SECONDS),"Could not delete paused recording");
            settings.transcriptionPaused(false);
            store.resumeTranscriptionQueue();
            check(new AppSettings(context).summaryPaused(), "Resuming transcription resumed summaries");
            check(!audio.exists() && store.recording(recording.id)==null && store.processingStatus(recording.id)==null,
                "Deleted recording survived queue resume");
        } finally {
            settings.transcriptionPaused(transcription);
            settings.summaryPaused(summary);
            audio.delete();
        }
    }

    private enum Removal { FULL, AUDIO_ONLY, DELIVERED_COPY }

    private void concurrentDelete(Context context) throws Exception {
        check(context.getPackageName().endsWith(".standalonebench"),"Use an isolated benchmark installation");
        for(Removal removal:Removal.values()){
            exerciseContention(context,removal,false);
            exerciseContention(context,removal,true);
        }
    }

    private void exerciseContention(Context context,Removal removal,boolean refreshInventory) throws Exception {
        String scenario=removal+" during "+(refreshInventory?"Pocket inventory reconciliation":"library and detail reads");
        String database="concurrent-delete-"+UUID.randomUUID()+".db";
        Store store=new Store(context,database);
        File root=Files.createTempDirectory(context.getCacheDir().toPath(),"concurrent-delete").toFile();
        String device="02:00:00:00:00:01";
        List<PocketFile> inventory=new ArrayList<>();
        for(int i=0;i<80;i++){
            String name=String.format(Locale.ROOT,"2000010100%02d%02d",i/60,i%60);
            inventory.add(new PocketFile("2000-01-01",name,1));
        }
        store.reconcilePocket(device,inventory);
        var rows=store.recordings();
        check(rows.size()==inventory.size(),"Missing synthetic recordings");
        for(Recording row:rows){
            File audio=new File(root,Protocol.remoteStem(device,row.file)+".mp3");
            Files.write(audio.toPath(),new byte[]{1});
            store.state(row.id,"downloaded",audio.getPath(),1,null);
            store.delivered(row.id,"fixture",1);
        }
        var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try{
            var db=store.getWritableDatabase();
            var writer=new java.util.concurrent.atomic.AtomicReference<Thread>();
            var contender=new java.util.concurrent.atomic.AtomicReference<Thread>();
            java.util.concurrent.Future<?> deletes,refreshes;
            // Line up both production operations at the database before releasing the connection.
            db.beginTransaction();
            try{
                deletes=pool.submit(()->{
                    writer.set(Thread.currentThread());
                    for(Recording row:rows){
                        boolean removed=removal==Removal.DELIVERED_COPY
                            ?store.removeDeliveredCopy(row.id,root,null,Long.MAX_VALUE)
                            :store.deleteFromLibrary(row,root,removal==Removal.AUDIO_ONLY);
                        check(removed,"Fixture removal failed: "+scenario);
                    }
                });
                awaitDatabaseWait(writer);
                refreshes=pool.submit(()->{
                    contender.set(Thread.currentThread());
                    if(refreshInventory){
                        for(int i=0;i<10;i++)store.reconcilePocket(device,inventory);
                    }else{
                        for(int i=0;i<400;i++){
                            store.recordings();
                            store.recording(rows.get(i%rows.size()).id);
                        }
                    }
                });
                awaitDatabaseWait(contender);
            }finally{db.endTransaction();}
            try{
                deletes.get(15,java.util.concurrent.TimeUnit.SECONDS);
                refreshes.get(15,java.util.concurrent.TimeUnit.SECONDS);
            }catch(java.util.concurrent.TimeoutException timeout){
                throw new AssertionError("Timed out: "+scenario,timeout);
            }
            store.reconcilePocket(device,inventory);
            var remaining=store.recordings();
            check(remaining.size()==(removal==Removal.FULL?0:rows.size()),"Unexpected library size: "+scenario);
            for(Recording row:remaining)check(row.localPath==null && row.onPocket,"Incorrect storage state: "+scenario);
            check(Objects.requireNonNull(root.list()).length==0,"Audio still on phone: "+scenario);
        }finally{
            pool.shutdownNow();
            if(pool.awaitTermination(1,java.util.concurrent.TimeUnit.SECONDS)){
                store.close();context.deleteDatabase(database);root.delete();
            }
        }
    }
    private void awaitDatabaseWait(java.util.concurrent.atomic.AtomicReference<Thread> worker) throws Exception {
        long deadline=android.os.SystemClock.elapsedRealtime()+5000;
        while(android.os.SystemClock.elapsedRealtime()<deadline){
            Thread thread=worker.get();
            if(thread!=null)for(StackTraceElement frame:thread.getStackTrace())
                if(frame.getClassName().equals("android.database.sqlite.SQLiteConnectionPool")
                    && frame.getMethodName().equals("waitForConnection"))return;
            Thread.sleep(5);
        }
        throw new AssertionError("Worker did not queue for the database");
    }
    private void libraryDelete(Context context) throws Exception {
        String database="delete-test-"+UUID.randomUUID()+".db";
        File root=Files.createTempDirectory(context.getCacheDir().toPath(),"delete-test").toFile();
        File audio=new File(root,"fixture.m4a");
        try(Store store=new Store(context,database)){
            Files.write(audio.toPath(),new byte[]{1,2,3});
            store.savePhone(audio,System.currentTimeMillis(),1,null,true);
            Recording r=store.recordings().get(0);
            store.editRecording(r.id,"Test title","Test context");
            store.getWritableDatabase().execSQL("INSERT INTO processing(id,profile,transcript) VALUES(?,'fixture','partial text')",new Object[]{r.id});
            for(String stage : List.of("review","route","manual_send","done")){
                store.getWritableDatabase().execSQL("UPDATE processing SET stage=?, progress=NULL WHERE id=?",new Object[]{stage,r.id});
                check(!store.removeDeliveredCopy(r.id,root,null,Long.MAX_VALUE) && audio.exists(),"Undelivered audio removed");
            }
            store.getWritableDatabase().execSQL("UPDATE processing SET progress='Transcript delivered' WHERE id=?",new Object[]{r.id});
            long delivery=store.recording(r.id).deliveredAt;
            check(delivery>0 && !store.removeDeliveredCopy(r.id,root,null,delivery-1),"Cleanup before retention expired");
            check(!store.removeDeliveredCopy(r.id,root,audio.getPath(),delivery),"Playing audio removed");
            check(store.removeDeliveredCopy(r.id,root,null,delivery) && !audio.exists(),"Delivered cleanup failed");
            Files.write(audio.toPath(),new byte[]{1,2,3});
            store.downloaded(r.id,audio.getPath(),3,"fixture");
            check(store.deleteFromLibrary(r,root,true),"audio-only delete failed");
            check(!audio.exists() && store.recording(r.id).localPath==null,"audio still present");
            check(store.title(r.id).equals("Test title") && store.recordingContext(r.id).equals("Test context"),"metadata missing");
            check(android.database.DatabaseUtils.stringForQuery(store.getReadableDatabase(),"SELECT transcript FROM processing WHERE id=?",new String[]{r.id}).equals("partial text"),"transcript missing");
            check(store.deleteFromLibrary(r,root,false) && store.recording(r.id)==null,"record still present");
            check(store.processingStatus(r.id)==null,"processing row still present");
        }finally{audio.delete();root.delete();context.deleteDatabase(database);}
    }
    private void freshProviderRouting(Context context) throws Exception {
        String database = "fresh-provider-" + UUID.randomUUID() + ".db";
        try (Store store = new Store(context, database)) {
            ProviderBook book = new ProviderBook(context, store);
            check("None".equals(book.options().getString("agent")), "Unexpected fresh destination");
            book.save(null, new JSONObject().put("local", true).put("model", "base-q5_1"), true);
            store.discover("fixture", new PocketFile("2000-01-01", "20000101000000", 10), null);
            String first = store.recordings().get(0).id;

            book.saveOptions(book.options().put("agent", ProviderBook.PAIRED_MUSE).put("museIdentity", "test-identity"));
            store.discover("fixture", new PocketFile("2000-01-01", "20000101000100", 10), null);
            String second = store.recordings().stream().filter(r -> !r.id.equals(first)).findFirst().orElseThrow().id;
            JSONObject route = book.recordingOptions(second);
            check("Paired Muse".equals(route.getString("agent")) && "test-identity".equals(route.getString("museIdentity")),
                "New recording did not inherit the direct Muse destination");
            JSONObject original = book.recordingOptions(first);
            check("None".equals(original.getString("agent")) && original.getString("agentUrl").isEmpty()
                && original.getString("agentToken").isEmpty(), "First recording did not retain its local-only route");
        } finally {
            context.deleteDatabase(database);
        }
    }

    private void providers(Context context) throws Exception {
        freshProviderRouting(context);
        String database = "providers-" + UUID.randomUUID() + ".db";
        var secrets = new SecureStore(context);
        String legacyId = UUID.randomUUID().toString();
        JSONObject legacy = new JSONObject().put("local",false).put("model","whisper-1")
            .put("agent","Generic webhook").put("agentUrl","https://agent.example/transcript")
            .put("whisperUrl","https://voice.example/transcribe");
        secrets.put("processing:"+legacyId,legacy.toString());
        try {
            // Exercise the actual legacy schema, independently of future Store migrations.
            try (var db = context.openOrCreateDatabase(database, Context.MODE_PRIVATE, null);
                 var schema = new BufferedReader(new InputStreamReader(
                     getContext().getAssets().open("schema-v4.sql"), StandardCharsets.UTF_8))) {
                for (String statement; (statement = schema.readLine()) != null;) db.execSQL(statement);
                db.execSQL("INSERT INTO processing_config VALUES(1,?)",new Object[]{legacyId});
                db.execSQL("INSERT INTO processing(id,profile) VALUES('existing',?)",new Object[]{legacyId});
                db.setVersion(4);
            }
            try (Store store = new Store(context,database)) {
                ProviderBook book = new ProviderBook(context,store);
                check(!book.needsSetup() && book.choices().get(0).active(),"Upgrade lost default");
                var api = book.choices().get(0);
                JSONObject phone = new JSONObject().put("name","Offline").put("local",true).put("model","base-q5_1");
                book.save(null,phone,false);
                check(legacyId.equals(store.processingProfile()),"Adding a provider changed the default");
                book.select(book.choices().get(1),true);
                book.saveOptions(book.options().put("phrases","Lake Wānaka").put("agentInstructions","List actions").put("reviewBeforeSend",true));
                JSONObject snapshot = new JSONObject(secrets.get("processing:"+store.processingProfile()));
                check(snapshot.getBoolean("local") && "Lake Wānaka".equals(snapshot.getString("phrases"))
                    && "Generic webhook".equals(snapshot.getString("agent")),"Default snapshot missing options");
                check(snapshot.getBoolean("reviewBeforeSend") && "List actions".equals(snapshot.getString("agentInstructions")),"Missing delivery preferences");
                store.discover("fixture",new PocketFile("2000-01-01","20000101000000",10),null);
                String id=store.recordings().get(0).id;
                store.state(id,"failed",null,0,"Network unavailable");
                store.getWritableDatabase().execSQL("UPDATE processing SET error='Transcription needs attention' WHERE id=?",new Object[]{id});
                store.retry(id);
                check("pending".equals(store.recording(id).state),"Pocket download did not requeue");
                store.downloaded(id,"/synthetic/test-only",3,"fixture");
                check("Queued for transcription".equals(store.processingStatus(id)),"Download retained an obsolete transcription failure");
                store.saveRecordingContext(id,"Planning meeting");
                store.getWritableDatabase().execSQL("UPDATE processing SET stage='review' WHERE id=?",new Object[]{id});
                store.beginAgentDelivery(id,"review");
                store.saveRecordingContext(id,"Local revision");
                store.beginAgentDelivery(id,"review");
                check("Planning meeting".equals(android.database.DatabaseUtils.stringForQuery(store.getReadableDatabase(),
                    "SELECT route_context FROM processing WHERE id=? AND stage='route'",new String[]{id})),"Retry lost original context");
                store.getWritableDatabase().execSQL("UPDATE processing SET stage='done' WHERE id=?",new Object[]{id});
                book.routeExisting(id,new JSONObject().put("agent","Generic webhook").put("agentUrl","https://new.example"));
                check(book.hasTranscriptionProfile(id),"Sending the transcript lost its transcription provider");
                check("Local revision".equals(android.database.DatabaseUtils.stringForQuery(store.getReadableDatabase(),
                    "SELECT route_context FROM processing WHERE id=?",new String[]{id})),"Manual delivery changed context formatting");
                store.getWritableDatabase().execSQL("UPDATE processing SET stage='done' WHERE id=?",new Object[]{id});
                store.rerunTranscription(id,null);
                check(store.processingNeedsAudio(id) && book.hasTranscriptionProfile(id),"Manual send broke retranscription");
                book.remove(api.id());
                check(legacyId.equals(android.database.DatabaseUtils.stringForQuery(store.getReadableDatabase(),
                    "SELECT profile FROM processing WHERE id='existing'",null)),"Queued job moved");
                check(new JSONObject(secrets.get("processing:"+legacyId)).getString("whisperUrl").equals(legacy.getString("whisperUrl")),
                    "Old provider unavailable");
                book.pause();
                check(store.processingProfile()==null && book.choices().size()==1 && book.choices().get(0).active(),"Pause discarded saved providers");
            }
        } finally { context.deleteDatabase(database); }
    }
    private void standalone(Context context)throws Exception{
        check(context.getPackageName().endsWith(".standalonebench"),"Use an isolated benchmark installation");
        boolean remote=args.containsKey("fixturePort");
        String key=remote?"synthetic-remote":"synthetic-local";
        int port=Integer.parseInt(args.getString("fixturePort","0"));
        String fixture="http://127.0.0.1:"+port;
        new SecureStore(context).put("processing:"+key,new JSONObject().put("local",!remote)
            .put("gpu",args.containsKey("gpu")).put("phrases","Lake Wānaka").put("model",args.getString("model","base-q5_1")).put("agent",remote?"Hermes":"None")
            .put("agentInstructions","List decisions").put("reviewBeforeSend",remote)
            .put("whisperUrl",fixture+"/whisper").put("agentUrl",fixture+"/agent").put("agentToken","fixture-secret").toString());
        try(Store store=new Store(context)){
            store.getWritableDatabase().execSQL("INSERT OR REPLACE INTO processing_config VALUES(1,?)",new Object[]{key});
            File audio=new File(context.getFilesDir(),"bench.m4a");
            store.savePhone(audio,System.currentTimeMillis(),11,null,true);
            String id=store.recordings().get(0).id;
            long deadline=android.os.SystemClock.elapsedRealtime()+180000;
            while(android.os.SystemClock.elapsedRealtime()<deadline){
                try(android.database.Cursor c=store.getReadableDatabase().rawQuery(
                    "SELECT stage,transcript FROM processing WHERE id=?",new String[]{id})){
                    if(!c.moveToFirst())throw new AssertionError("Missing job");
                    if(c.getString(0).equals("review")){
                        store.saveRecordingContext(id,"Trail planning");
                        store.beginAgentDelivery(id,"review");
                        store.saveRecordingContext(id,"Edited after approval");
                        ProcessingWorker.queueReviewed(context,id);
                    }
                    if(c.getString(0).equals("done")){
                        check(c.getString(1).toLowerCase(Locale.ROOT).contains("country"),"Reference words missing");
                        return;
                    }
                }
                Thread.sleep(500);
            }
            throw new AssertionError("Background transcription timed out");
        }
    }
    private void wifi(Context context,Bundle result)throws Exception{
        android.app.Activity activity=startActivitySync(new android.content.Intent(context,MainActivity.class).putExtra("bench",true).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        PocketBleClient ble=new PocketBleClient(context);PocketWifiClient wifi=new PocketWifiClient(context);
        File first=new File(context.getFilesDir(),"bench-wifi.mp3"),second=new File(context.getFilesDir(),"bench-wifi-repeat.mp3"),bluetooth=new File(context.getFilesDir(),"bench-wifi-ble.mp3");
        try{
            ble.connect(new AppSettings(context).device());ble.authenticate(new SecureStore(context).get("pocket_binding"));check(ble.battery()>10,"Battery too low for Wi-Fi bench");
            List<PocketFile> files=ble.list();files.sort(Comparator.comparingLong(f->f.durationSeconds));PocketFile chosen=null;
            for(PocketFile f:files)if(f.durationSeconds>=10){chosen=f;break;}check(chosen!=null,"No suitable recording");
            Bundle step=new Bundle();step.putString("stream","Joining Pocket Wi-Fi; approve Android prompt if shown\n");sendStatus(1,step);
            long bytes=wifi.download(ble,chosen,first,null);String hash=AgentApi.digest(first);
            wifi=new PocketWifiClient(context);wifi.download(ble,chosen,second,null);check(hash.equals(AgentApi.digest(second)),"Repeated Wi-Fi payload differs");
            ble.close();ble=new PocketBleClient(context);ble.connect(new AppSettings(context).device());ble.authenticate(new SecureStore(context).get("pocket_binding"));ble.list();
            ble.download(chosen,bluetooth,null);check(hash.equals(AgentApi.digest(bluetooth)),"Wi-Fi differs from Bluetooth");
            MediaExtractor extractor=new MediaExtractor();try{extractor.setDataSource(first.getAbsolutePath());check(extractor.getTrackCount()>0,"Wi-Fi audio unrecognized");}finally{extractor.release();}
            result.putString("stream","PASS: Wi-Fi bytes="+bytes+", two fresh Wi-Fi sessions match Bluetooth SHA256, Android media recognized\n");
        }finally{wifi.close();ble.close();runOnMainSync(activity::finish);}
    }
    private void provision(Context context)throws Exception{
        File input=new File(context.getFilesDir(),"binding-input");
        try{
            String key=new String(Files.readAllBytes(input.toPath()),StandardCharsets.UTF_8).trim();
            check(key.matches("[0-9a-fA-F]{16}"),"Invalid binding key format");
            SecureStore secrets=new SecureStore(context);secrets.put("pocket_binding",key);
            check(key.equals(secrets.get("pocket_binding")),"Protected key verification failed");
            String prefs=new String(Files.readAllBytes(new File(context.getApplicationInfo().dataDir,"shared_prefs/protected.xml").toPath()),StandardCharsets.UTF_8);
            check(!prefs.contains(key),"Plaintext key found in preferences");
        }finally{Files.deleteIfExists(input.toPath());}
        check(!input.exists(),"Staging file remains");
    }
    private void state(Context context)throws Exception{
        String dbName="bench-"+UUID.randomUUID()+".db";String id;
        try(Store store=new Store(context,dbName)){
            Destination a=store.saveDestination("A","https://a.invalid","a");
            store.discover("AA:BB:CC:DD:EE:FF",new PocketFile("2000-01-01","20000101000000",1),a.id);
            Recording r=store.recordings().get(0);id=r.id;store.downloaded(id,"/private/synthetic",12,"hash");
            Destination b=store.saveDestination("B","https://b.invalid","b");r=store.recording(id);
            check(r.destinationId.equals(a.id)&&!r.approved,"Destination changed silently");
            check(store.reassign(id,b.id),"Unattempted delivery could not move");
            store.state(id,"uploading",null,0,null);store.recoverActive();r=store.recording(id);
            check(r.state.equals("downloaded")&&r.attempted,"Restart lost upload history");
            check(!store.reassign(id,a.id),"Uncertain delivery redirected");
            store.state(id,"failed",null,0,"Network unavailable");store.retry(id);
            check(store.recording(id).localPath.equals("/private/synthetic"),"Retry lost local audio");
            store.getWritableDatabase().execSQL("INSERT INTO processing(id,profile,stage) VALUES(?,'fixture','done')",new Object[]{id});
            check(!store.recording(id).delivered(),"Local transcription counted as delivery");
            store.getWritableDatabase().execSQL("UPDATE processing SET progress='Transcript delivered' WHERE id=?",new Object[]{id});
            store.getWritableDatabase().execSQL("UPDATE recordings SET local_path=NULL WHERE id=?",new Object[]{id});
            r=store.recordings().get(0);
            check(r.delivered() && RecordingPresentation.downloaded(r),"Cleaned transcript delivery missing from Library or progress");
            check(RecordingPresentation.pocketDeletion(r,r.device,true),"Confirmed Pocket recording excluded from bulk deletion");
            check(!RecordingPresentation.pocketDeletion(r,"other",true),"Bulk deletion included another recorder");
            store.getWritableDatabase().execSQL("DELETE FROM processing WHERE id=?",new Object[]{id});
            store.delivered(id,"receipt",100);r=store.recording(id);
            check(r.state.equals("delivered")&&r.delivered()&&r.deliveredAt==100,"Cleanup lost durable delivery");
        }
        try(Store reopened=new Store(context,dbName)){check(reopened.recording(id).state.equals("delivered"),"State did not survive reopening");}
        SecureStore secrets=new SecureStore(context);String name="bench-"+UUID.randomUUID();secrets.put(name,"synthetic-test-secret");check("synthetic-test-secret".equals(secrets.get(name)),"Keystore round trip failed");String prefs=new String(Files.readAllBytes(new File(context.getApplicationInfo().dataDir,"shared_prefs/protected.xml").toPath()),StandardCharsets.UTF_8);check(!prefs.contains("synthetic-test-secret"),"Secret stored in plaintext");secrets.remove(name);
        context.deleteDatabase(dbName);
    }
    private void device(Context context,Bundle result)throws Exception{
        File input=new File(context.getFilesDir(),"bench-input.json");JSONObject config=new JSONObject(new String(Files.readAllBytes(input.toPath()),StandardCharsets.UTF_8));
        PocketBleClient client=new PocketBleClient(context);File first=new File(context.getFilesDir(),"bench-first.mp3"),second=new File(context.getFilesDir(),"bench-second.mp3");
        try{
            client.connect(config.getString("device"));client.authenticate(config.getString("binding"));
            List<PocketFile> recordings=client.list();check(!recordings.isEmpty(),"No recordings discovered");
            recordings.sort(Comparator.comparingLong(r->r.durationSeconds));PocketFile selected=recordings.get(0);for(PocketFile f:recordings){if(f.durationSeconds>=10){selected=f;break;}}
            long size=client.download(selected,first,null);client.download(selected,second,null);String hash=AgentApi.digest(first);
            check(size==first.length()&&hash.equals(AgentApi.digest(second)),"Repeated downloads differ");
            MediaExtractor extractor=new MediaExtractor();try{extractor.setDataSource(first.getAbsolutePath());check(extractor.getTrackCount()>0,"Audio is not recognized");}finally{extractor.release();}
            result.putString("stream","PASS: recorder discovery count="+recordings.size()+", repeated download bytes="+size+", SHA256 match, Android media recognition\n");
        }finally{client.close();input.delete();}
    }
}
