package ai.omiro.openpocket;

import android.content.Context;
import android.media.MediaExtractor;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

final class SyncEngine {
    interface Listener { void changed(String status); }
    interface Result { void done(String error); }
    private final Context context; final Store store;private final AppSettings settings;private final SecureStore secrets;private volatile Listener listener;
    private static SyncEngine shared;
    static synchronized SyncEngine shared(Context context){
        if(shared==null){
            Context app=context.getApplicationContext();
            shared=new SyncEngine(app,new Store(app),new AppSettings(app),new SecureStore(app),null);
        }
        return shared;
    }
    void listener(Listener value){listener=value;}
    final androidx.lifecycle.MutableLiveData<String> transferStatus=new androidx.lifecycle.MutableLiveData<>();
    private volatile boolean transferring;
    private volatile boolean screenVisible;
    boolean transferring(){return transferring;}
    synchronized void cancelTransfer(){
        if(transferring){transferring=false;disconnect();transferStatus.postValue("");}
    }
    private synchronized boolean beginTransfer(){
        if(!screenVisible)return false;
        try{context.startForegroundService(new android.content.Intent(context,PocketTransferService.class));}
        catch(IllegalStateException | SecurityException unavailable){return false;}
        transferring=true;
        transferStatus.postValue("Starting download");
        return true;
    }
    private synchronized void endTransfer(){
        transferring=false;
        transferStatus.postValue("");
        if(!screenVisible)disconnect();
    }
    private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor();
    private final AgentApi api=new AgentApi();
    private volatile PocketWifiClient wifi;private boolean wifiThisCycle;private long wifiRetryAfter;
    private volatile boolean yieldDownloads;private volatile long foregroundVersion;
    private volatile PocketBleClient pocket;private volatile boolean visible;private volatile String playingPath;private long lastProgress;
    SyncEngine(Context context,Store store,AppSettings settings,SecureStore secrets,Listener listener){this.context=context.getApplicationContext();this.store=store;this.settings=settings;this.secrets=secrets;this.listener=listener;worker.execute(store::recoverActive);worker.scheduleWithFixedDelay(this::cycle,2,30,TimeUnit.SECONDS);}
    synchronized void visible(boolean value){
        screenVisible=value;
        if(value){visible=true;syncNow();}
        else{foregroundVersion++;if(!transferring)disconnect();}
    }
    private void disconnect(){
        visible=false;foregroundVersion++;api.cancel();
        PocketWifiClient w=wifi;if(w!=null)w.close();
        PocketBleClient p=pocket;if(p!=null)p.close();pocket=null;clearCaptureState();
    }
    void syncNow(){if(!worker.isShutdown())worker.execute(this::cycle);}
    void playing(String path){playingPath=path;}
    void retry(String id){worker.execute(()->{store.retry(id);cycle();});}
    void destination(String name,String url,String token,Result result){api.cancel();worker.execute(()->{try{
        urlCheck(name,url,token);String normalized=AgentApi.validUrl(url);JSONObject info=api.info(normalized,token);
        if(info.getInt("api_version")!=1)throw new AgentApi.Failure("Unsupported service API");
        Destination current=store.destination(settings.destinationId());
        if(current!=null && current.name.equals(name) && current.url.equals(normalized) && current.remoteId.equals(info.getString("destination_id"))){secrets.put("upload:"+current.id,token);}
        else{Destination d=store.saveDestination(name,normalized,info.getString("destination_id"));secrets.put("upload:"+d.id,token);settings.destinationId(d.id);store.bindUnassigned(d.id);}
        store.event("settings","Agent destination verified");result.done(null);changed("Agent destination saved");
    }catch(Exception e){result.done(safe(e));}});}
    private void urlCheck(String name,String url,String token)throws Exception{if(name.isBlank()||name.length()>80||token.length()<32)throw new AgentApi.Failure("Enter an agent name and its upload token");AgentApi.validUrl(url);}
    private String recorderKey(String address)throws Exception{
        String key=secrets.get("binding:"+address);
        if(key==null&&address.equalsIgnoreCase(settings.device())){
            key=secrets.get("pocket_binding");
            if(key!=null)secrets.put("binding:"+address,key);
        }
        return key;
    }
    void enroll(String address,Result result){
        worker.execute(()->{
            try{
                if(!visible)throw new AgentApi.Failure("Open the app to pair");
                if(!settings.device().isBlank())recorderKey(settings.device());
                if(pocket!=null)pocket.close();
                pocket=new PocketBleClient(context);
                pocket.connect(address);
                String key=secrets.get("enrollment:"+address);
                if(key==null){
                    byte[] bytes=new byte[8];
                    new java.security.SecureRandom().nextBytes(bytes);
                    StringBuilder hex=new StringBuilder();
                    for(byte b:bytes)hex.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
                    key=hex.toString();
                    secrets.put("enrollment:"+address,key);
                }
                pocket.enroll(key);
                secrets.put("binding:"+address,key);
                settings.device(address);
                result.done(null);
                cycle();
            }catch(Exception e){
                if(pocket!=null)pocket.close();
                pocket=null;
                store.event("pairing",safe(e));
                result.done(safe(e));
            }
        });
    }
    void recorder(String address,String key,Result result){
        worker.execute(()->{try{
            if(!android.bluetooth.BluetoothAdapter.checkBluetoothAddress(address))throw new AgentApi.Failure("Choose a valid recorder address");
            if(!settings.device().isBlank())recorderKey(settings.device());
            String credential=key.isBlank()?recorderKey(address):key;
            if(credential==null||!credential.matches("[0-9a-fA-F]{16}"))throw new AgentApi.Failure("Enter this recorder’s 16-character binding key");
            if(pocket!=null)pocket.close();
            pocket=new PocketBleClient(context);
            pocket.connect(address);pocket.authenticate(credential);
            secrets.put("binding:"+address,credential);settings.device(address);
            result.done(null);cycle();
        }catch(Exception e){if(pocket!=null)pocket.close();pocket=null;result.done(safe(e));}});
    }
    void approveOriginal(String id){worker.execute(()->{store.approveOriginal(id);cycle();});}
    void reassign(String id){worker.execute(()->{String active=settings.destinationId();if(active!=null&&store.reassign(id,active))changed("Destination assignment updated");else changed("An attempted delivery must finish at its original destination");});}
    void deleteFromPocket(Recording r){worker.execute(()->{try{if(pocket==null||!pocket.isConnected()||!settings.device().equalsIgnoreCase(r.device))throw new AgentApi.Failure("Connect to this recorder first");pocket.delete(new PocketFile(r.folder,r.file,r.durationSeconds));store.deletedFromPocket(r.id);settings.invalidateStorage();store.event("recorder","Confirmed deletion completed");changed("Deleted from Pocket");}catch(Exception e){changed("Deletion failed: "+safe(e));}});}
    void deleteLibrary(Recording r,boolean audioOnly,java.util.function.Consumer<Boolean> result){
        worker.execute(()->{
            if(store.processingNeedsAudio(r.id)){
                try{androidx.work.WorkManager.getInstance(context).cancelUniqueWork("process:"+r.id).getResult().get();}
                catch(Exception e){result.accept(false);return;}
            }
            result.accept(store.deleteFromLibrary(r,new File(context.getFilesDir(),"recordings"),audioOnly));
        });
    }
    void cleanOne(Recording r){worker.execute(()->{if(("delivered".equals(r.state)||store.canRemoveAudio(r.id))&&removeLocal(r))changed("Delivered local copy removed");});}
    void bulk(String action,List<String> ids){
        long requestedVersion=foregroundVersion;yieldDownloads=true;
        worker.execute(()->{int completed=0;String error=null;
            try{
                if(!screenVisible||foregroundVersion!=requestedVersion)throw new AgentApi.Failure("Action cancelled after leaving the app");
                for(String id:ids){
                    if(!screenVisible||foregroundVersion!=requestedVersion)throw new AgentApi.Failure("Action stopped because the app closed");
                    Recording r=store.recording(id);if(r==null)continue;
                    if(action.equals("retry")){if(r.state.equals("failed")){store.retry(id);completed++;}}
                    else if(action.equals("clean")){if(r.state.equals("delivered")&&removeLocal(r))completed++;}
                    else if(action.equals("delete")){
                        if(!r.onPocket)continue;
                        if(pocket==null||!pocket.isConnected()||!settings.device().equalsIgnoreCase(r.device))throw new AgentApi.Failure("Connect to this recorder first");
                        pocket.delete(new PocketFile(r.folder,r.file,r.durationSeconds));store.deletedFromPocket(id);settings.invalidateStorage();completed++;
                        changed("Deleting from Pocket · "+completed+" of "+ids.size());
                    }
                }
            }catch(Exception e){error=safe(e);}finally{
                yieldDownloads=false;
                String summary=(action.equals("upload")?"Upload action finished · check recording statuses":action+": "+completed+" completed")+(error==null?"":" · stopped: "+error);
                store.event("bulk",summary);changed(summary);
            }
        });
    }
    private void cycle(){if(!screenVisible||!visible||worker.isShutdown())return;store.retryDue();cleanup();
        try{String address=settings.device();if(!address.isBlank())syncPocket(address);}catch(Exception e){PocketBleClient p=pocket;if(p!=null)p.close();pocket=null;if(visible){store.event("recorder",safe(e));changed(safe(e));}}
        if(visible){long downloads=store.recordings().stream().filter(r->"failed".equals(r.state)&&r.localPath==null).count();changed(downloads>0?downloads+" downloads need attention":pocket!=null&&pocket.isConnected()?"Pocket connected · queue checked":"Pocket disconnected · local queue checked");}
    }
    private volatile boolean recorderBusy;
    volatile PocketBleClient.Control lastControl;
    private volatile long captureBase, pausedAt;

    long captureDurationMillis() {
        long base = captureBase;
        long end = pausedAt;
        return base == 0 ? -1 : (end == 0 ? android.os.SystemClock.elapsedRealtime() : end) - base;
    }

    private void clearCaptureState() {
        captureBase = pausedAt = 0;
        lastControl = null;
        recorderBusy = false;
    }
    boolean connected() { PocketBleClient p = pocket; return p != null && p.isConnected(); }
    boolean recordingActive() { return connected() && recorderBusy; }

    void control(PocketBleClient.Control action, Result result) {
        long session = foregroundVersion;
        long requested = android.os.SystemClock.elapsedRealtime();
        String address = settings.device();
        worker.execute(() -> {
            try {
                if (!visible || session != foregroundVersion || !address.equals(settings.device()))
                    throw new IllegalStateException("Recorder selection changed");
                if (android.os.SystemClock.elapsedRealtime() - requested > 3000)
                    throw new IllegalStateException("Transfer busy. Try the recording control again.");
                connectPocket(address);
                if (action == PocketBleClient.Control.START && !pocket.idle()) {
                    recorderBusy = true;
                    throw new IllegalStateException("Pocket is already active");
                }
                pocket.control(action);
                long now = android.os.SystemClock.elapsedRealtime();
                switch (action) {
                    case START: captureBase = now; pausedAt = 0; break;
                    case PAUSE: if (pausedAt == 0) pausedAt = now; break;
                    case RESUME: if (captureBase != 0 && pausedAt != 0) captureBase += now - pausedAt;
                        pausedAt = 0; break;
                    case STOP: clearCaptureState(); break;
                }
                lastControl = action;
                recorderBusy = action != PocketBleClient.Control.STOP;
                result.done(null);
                if (action == PocketBleClient.Control.STOP) cycle();
            } catch (Exception error) { result.done(safe(error)); }
        });
    }
    private void connectPocket(String address) throws Exception {
        if(pocket==null||!pocket.isConnected()){clearCaptureState();changed("Connecting to Pocket");PocketBleClient p=new PocketBleClient(context);pocket=p;p.connect(address);p.authenticate(recorderKey(address));store.event("recorder","Pocket connected");}
    }
    private void syncPocket(String address)throws Exception{
        connectPocket(address);
        recorderBusy = !pocket.idle();
        if (recorderBusy) { changed("Pocket is recording or paused"); return; }
        clearCaptureState();
        wifiThisCycle=System.currentTimeMillis()>=wifiRetryAfter&&settings.preferWifi()&&context.checkSelfPermission(android.Manifest.permission.NEARBY_WIFI_DEVICES)==android.content.pm.PackageManager.PERMISSION_GRANTED;
        if(wifiThisCycle){try{wifiThisCycle=pocket.battery()>10;}catch(Exception unavailable){wifiThisCycle=false;}}
        if(!visible)return;try{long[] space=pocket.storage();settings.storage(address,space[0],space[1]);}catch(Exception unavailable){settings.invalidateStorage();}
        if(!visible)return;changed("Discovering recordings");List<PocketFile> files=pocket.listIdleRecorder();for(PocketFile file:files)store.discover(address,file,null);changed("Found "+files.size()+" recordings");
        List<Recording> pending=store.recordings().stream().filter(r->address.equalsIgnoreCase(r.device)&&"pending".equals(r.state)).collect(java.util.stream.Collectors.toList());
        if(pending.isEmpty()||yieldDownloads||!beginTransfer())return;
        android.os.PowerManager.WakeLock awake=context.getSystemService(android.os.PowerManager.class)
            .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK,"OpenPocket:download");
        awake.setReferenceCounted(false);
        try{
            for(Recording r:pending){
                if(!transferring||yieldDownloads)return;
                awake.acquire(30*60*1000L);
                try{download(r);}finally{if(awake.isHeld())awake.release();}
            }
        }finally{endTransfer();}

    }
    private void download(Recording r){File directory=new File(context.getFilesDir(),"recordings");if(!directory.isDirectory()&&!directory.mkdirs()){fail(r,"Private storage unavailable");return;}
        String stem=Protocol.remoteStem(r.device,r.file);File temp=new File(directory,"."+stem+".part"),target=new File(directory,stem+".mp3");
        try{if(directory.getUsableSpace()<110_000_000)throw new AgentApi.Failure("Phone storage is low");store.state(r.id,"downloading",null,0,null);changed("Downloading recording");long size=downloadAudio(new PocketFile(r.folder,r.file,r.durationSeconds),temp);
            MediaExtractor extractor=new MediaExtractor();try{extractor.setDataSource(temp.getAbsolutePath());if(extractor.getTrackCount()==0)throw new IOException();}finally{extractor.release();}
            String hash=AgentApi.digest(temp);java.nio.file.Files.move(temp.toPath(),target.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING,java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            store.downloaded(r.id,target.getAbsolutePath(),size,hash);store.event("download","Recording saved and checked");changed("Recording downloaded");
        }catch(Exception e){temp.delete();fail(r,safe(e));}
    }
    private long downloadAudio(PocketFile file,File temp)throws Exception{
        if(wifiThisCycle){
            PocketWifiClient client=new PocketWifiClient(context);wifi=client;
            try{if(!visible)throw new InterruptedException();changed("Joining Pocket Wi-Fi · approve Android’s connection prompt");
                long size=client.download(pocket,file,temp,(done,total)->progress("Downloading over Wi-Fi",done,total));
                store.event("download","Wi-Fi transfer completed");return size;
            }catch(Exception e){wifiThisCycle=false;wifiRetryAfter=System.currentTimeMillis()+TimeUnit.MINUTES.toMillis(5);if(!visible)throw e;
                store.event("download",safe(e)+" · retrying over Bluetooth");changed("Wi-Fi unavailable · using Bluetooth");
                PocketBleClient prior=pocket;if(prior!=null)prior.close();
                PocketBleClient replacement=new PocketBleClient(context);pocket=replacement;replacement.connect(settings.device());replacement.authenticate(recorderKey(settings.device()));replacement.list();
            }finally{client.close();wifi=null;}
        }
        if(!visible)throw new InterruptedException();
        return pocket.download(file,temp,(done,total)->progress("Downloading over Bluetooth",done,total));
    }
    private void progress(String stage,long done,long total){long now=System.currentTimeMillis();if(now-lastProgress>300||done==total){lastProgress=now;changed(stage+" · "+(done*100/Math.max(1,total))+"%");}}
    private void fail(Recording r,String error){store.state(r.id,"failed",null,0,error);if(visible){String stage=r.localPath==null?"Download":"Upload";store.event(stage.toLowerCase(java.util.Locale.US),stage+": "+error);changed(stage+": "+error);}}
    static String safe(Exception e){if(e instanceof AgentApi.Failure)return ((AgentApi.Failure)e).safe;if(e instanceof SecurityException)return "Bluetooth permission is required";if(e instanceof javax.net.ssl.SSLException)return "Server certificate could not be verified";if(e instanceof java.net.SocketException||e instanceof java.net.UnknownHostException||e instanceof java.net.SocketTimeoutException)return "Network unavailable";if(e instanceof InterruptedException||e instanceof IOException)return "Transfer interrupted";if(e instanceof IllegalStateException){String m=e.getMessage();if(m!=null&&m.length()<100)return m;}return "Operation failed; check configuration and retry";}
    private void cleanup(){long before=System.currentTimeMillis()-TimeUnit.DAYS.toMillis(7);for(Recording r:store.recordings())if("delivered".equals(r.state)&&r.deliveredAt>0&&r.deliveredAt<=before)removeLocal(r);}
    private boolean removeLocal(Recording r){if(store.processingNeedsAudio(r.id)||r.localPath==null||r.localPath.equals(playingPath))return false;File expected=new File(new File(context.getFilesDir(),"recordings"),r.device.equals("phone")?new File(r.file).getName():Protocol.remoteStem(r.device,r.file)+".mp3");if(!expected.getAbsolutePath().equals(r.localPath))return false;if(expected.exists()&&!expected.delete())return false;store.clearLocal(r.id);store.event("storage","Delivered local copy removed");return true;}
    private void changed(String status){Listener target=listener;if(target!=null)target.changed(status);if(transferring)transferStatus.postValue(status);}
}
