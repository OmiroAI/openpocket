package ai.omiro.openpocket;

import android.content.Context;
import android.media.MediaExtractor;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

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
    private volatile int pendingDeletions;
    private synchronized void interruptDownload(){
        if(transferring){
            transferring=false;
            PocketWifiClient w=wifi;
            if(w!=null)w.close();
            PocketBleClient p=pocket;
            if(p!=null)p.close();
            transferStatus.postValue("");
        }
    }
    synchronized void pauseDownloads(boolean stopCurrent){
        settings.downloadsPaused(true);
        if(stopCurrent)interruptDownload();
        changed("Pocket downloads paused");
    }
    void resumeDownloads(){
        settings.downloadsPaused(false);
        changed("Pocket downloads resumed");
        syncNow();
    }
    private synchronized boolean beginTransfer(){
        if(!screenVisible || pendingDeletions>0 || settings.downloadsPaused())return false;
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
        visible=false;foregroundVersion++;
        PocketWifiClient w=wifi;if(w!=null)w.close();
        PocketBleClient p=pocket;if(p!=null)p.close();pocket=null;clearCaptureState();
    }
    static final int MAX_ATTEMPTS=3;
    private volatile int failedConnections;
    private volatile boolean connecting;
    boolean connecting(){return connecting;}
    int connectionAttempt(){return Math.min(MAX_ATTEMPTS,failedConnections+1);}
    boolean retriesPaused(){return failedConnections>=MAX_ATTEMPTS;}
    void syncNow(){
        if(!worker.isShutdown())worker.execute(()->{failedConnections=0;cycle();});
    }
    void playing(String path){playingPath=path;}
    void retry(String id){worker.execute(()->{store.retry(id);failedConnections=0;cycle();});}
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
                failedConnections=0;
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
            failedConnections=0;
            result.done(null);cycle();
        }catch(Exception e){if(pocket!=null)pocket.close();pocket=null;result.done(safe(e));}});
    }
    private synchronized void submitDeletion(Runnable action){
        pendingDeletions++;
        interruptDownload();
        worker.execute(()->{
            try{action.run();}
            finally{
                synchronized(this){
                    pendingDeletions--;
                    if(pendingDeletions==0 && !settings.downloadsPaused())worker.execute(this::cycle);
                }
            }
        });
    }
    private void connectForDeletion(Recording r) throws Exception {
        String address=settings.device();
        if(!screenVisible || address.isBlank() || !address.equalsIgnoreCase(r.device))
            throw new AgentApi.Failure("Connect to this recorder first");
        connectPocket(address);
    }
    private static String deletionIssue(Exception failure){
        return switch(safe(failure)){
            case "Recorder connection timed out", "Recorder disconnected" ->
                "Could not reach Pocket. Bring it near your phone, check Bluetooth, and try again.";
            case "Recorder response timed out" -> "Pocket did not finish replying. Reconnect to check whether the original is still there.";
            case "BLE command write failed" -> "The phone could not send the request to Pocket. Reconnect and try again.";
            case "Recorder reported an error" -> "Pocket reported a storage or communication problem. Check the recorder and reconnect.";
            default -> safe(failure);
        };
    }
    void deleteFromPocket(Recording r,boolean checkOnly,Result result){
        Runnable operation=()->{
            String error=null;
            try{
                connectForDeletion(r);
                PocketFile file=new PocketFile(r.folder,r.file,r.durationSeconds);
                if(checkOnly)pocket.verifyAbsent(file);else pocket.delete(file);
                store.deletedFromPocket(r.id);
                settings.invalidateStorage();
            }catch(Exception failure){
                error=deletionIssue(failure);
            }
            String message=error==null?(checkOnly?"Confirmed absent from Pocket":"Deleted from Pocket"):"Deletion unconfirmed: "+error;
            store.event("recorder",message);
            changed(message);
            result.done(error);
        };
        if(checkOnly)worker.execute(operation);else submitDeletion(operation);
    }
    void deleteLibrary(Recording r,boolean audioOnly,java.util.function.Consumer<Boolean> result){
        submitDeletion(()->{
            if(store.processingNeedsAudio(r.id)){
                try{androidx.work.WorkManager.getInstance(context).cancelUniqueWork("process:"+r.id).getResult().get();}
                catch(Exception e){result.accept(false);return;}
            }
            String summaryJob=null;
            if(!audioOnly){
                try(android.database.Cursor row=store.getReadableDatabase().rawQuery("SELECT summary_job FROM processing WHERE id=?",new String[]{r.id})){
                    if(row.moveToFirst())summaryJob=row.getString(0);
                }
            }
            boolean deleted=store.deleteFromLibrary(r,new File(context.getFilesDir(),"recordings"),audioOnly);
            if(deleted && summaryJob!=null)
                androidx.work.WorkManager.getInstance(context).cancelUniqueWork("summary:"+summaryJob);
            result.accept(deleted);
        });
    }
    void cleanOne(Recording r){submitDeletion(()->{if(removeLocal(r,Long.MAX_VALUE))changed("Delivered local copy removed");});}
    void bulk(String action,List<String> ids,java.util.function.Consumer<String> completion){
        long requestedVersion=foregroundVersion;yieldDownloads=true;
        Runnable operation=()->{int completed=0;String error=null;
            try{
                if(!screenVisible||foregroundVersion!=requestedVersion)throw new AgentApi.Failure("Action cancelled after leaving the app");
                for(String id:ids){
                    if(!screenVisible||foregroundVersion!=requestedVersion)throw new AgentApi.Failure("Action stopped because the app closed");
                    Recording r=store.recording(id);if(r==null)continue;
                    if(action.equals("retry")){if(r.state.equals("failed")){store.retry(id);completed++;}}
                    else if(action.equals("clean")){if(removeLocal(r,Long.MAX_VALUE))completed++;}
                    else if(action.equals("delete")){
                        if(!r.onPocket)continue;
                        connectForDeletion(r);
                        pocket.delete(new PocketFile(r.folder,r.file,r.durationSeconds));store.deletedFromPocket(id);settings.invalidateStorage();completed++;
                        changed("Deleting from Pocket · "+completed+" of "+ids.size());
                    }
                }
            }catch(Exception e){error=action.equals("delete")?deletionIssue(e):safe(e);}finally{
                yieldDownloads=false;
                String summary=(action+": "+completed+" completed")+(error==null?"":" · stopped: "+error);
                store.event("bulk",summary);changed(summary);
                if(completion!=null)completion.accept(completed+" of "+ids.size()+" originals confirmed removed."+
                    (error==null?"":" Remaining deletions stopped. "+error));
            }
        };
        if(action.equals("retry")){worker.execute(operation);syncNow();}
        else submitDeletion(operation);
    }
    private void cycle(){if(pendingDeletions>0||!screenVisible||!visible||worker.isShutdown())return;store.retryDue();cleanup();
        try{String address=settings.device();if(!address.isBlank() && (!retriesPaused() || connected()))syncPocket(address);}catch(Protocol.IncompleteInventory incomplete){
            if(visible){store.event("recorder",incomplete.getMessage());changed(incomplete.getMessage());}
            return;
        }catch(Exception e){PocketBleClient p=pocket;if(p!=null)p.close();pocket=null;if(visible){store.event("recorder",safe(e));changed(safe(e));}}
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
        if(connected())return;
        clearCaptureState();
        connecting=true;
        changed("Connecting to Pocket");
        PocketBleClient client=new PocketBleClient(context);
        pocket=client;
        long session=foregroundVersion;
        try{
            client.connect(address);
            client.authenticate(recorderKey(address));
            failedConnections=0;
        }catch(Exception failure){
            client.close();
            if(screenVisible && foregroundVersion==session)failedConnections++;
            throw failure;
        }finally{connecting=false;}
        store.event("recorder","Pocket connected");
    }
    private void syncPocket(String address)throws Exception{
        connectPocket(address);
        recorderBusy = !pocket.idle();
        if (recorderBusy) { changed("Pocket is recording or paused"); return; }
        clearCaptureState();
        wifiThisCycle=System.currentTimeMillis()>=wifiRetryAfter&&settings.preferWifi()&&context.checkSelfPermission(android.Manifest.permission.NEARBY_WIFI_DEVICES)==android.content.pm.PackageManager.PERMISSION_GRANTED;
        if(wifiThisCycle){try{wifiThisCycle=pocket.battery()>10;}catch(Exception unavailable){wifiThisCycle=false;}}
        if(!visible)return;try{long[] space=pocket.storage();settings.storage(address,space[0],space[1]);}catch(Exception unavailable){settings.invalidateStorage();}
        if(!visible)return;changed("Discovering recordings");List<PocketFile> files=pocket.listIdleRecorder();store.reconcilePocket(address,files);changed("Found "+files.size()+" recordings");
        List<Recording> pending=store.recordings().stream().filter(r->r.pendingDownloadFrom(address)).collect(java.util.stream.Collectors.toList());
        if(pending.isEmpty()||yieldDownloads||!beginTransfer())return;
        android.os.PowerManager.WakeLock awake=context.getSystemService(android.os.PowerManager.class)
            .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK,"OpenPocket:download");
        awake.setReferenceCounted(false);
        try{
            batchTotal=pending.size(); batchIndex=0;
            for(Recording r:pending){
                batchIndex++;
                if(!transferring||yieldDownloads||settings.downloadsPaused())return;
                awake.acquire(30*60*1000L);
                try{download(r);}finally{if(awake.isHeld())awake.release();}
            }
        }finally{batchIndex=0;batchTotal=0;endTransfer();}

    }
    private void download(Recording r){File directory=new File(context.getFilesDir(),"recordings");if(!directory.isDirectory()&&!directory.mkdirs()){fail(r,"Private storage unavailable");return;}
        String stem=Protocol.remoteStem(r.device,r.file);File temp=new File(directory,"."+stem+".part"),target=new File(directory,stem+".mp3");
        switchMessage=null;
        try{if(directory.getUsableSpace()<110_000_000)throw new AgentApi.Failure("Phone storage is low");store.state(r.id,"downloading",null,0,null);activeDownload=new DownloadProgress(r.id,wifiThisCycle?Transport.PREPARING_WIFI:Transport.BLUETOOTH,"");
            changed("Downloading recording");
            long size=downloadAudio(r.id,new PocketFile(r.folder,r.file,r.durationSeconds),temp);
            MediaExtractor extractor=new MediaExtractor();try{extractor.setDataSource(temp.getAbsolutePath());if(extractor.getTrackCount()==0)throw new IOException();}finally{extractor.release();}
            String hash=AgentApi.digest(temp);java.nio.file.Files.move(temp.toPath(),target.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING,java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            store.downloaded(r.id,target.getAbsolutePath(),size,hash);store.event("download","Recording saved and checked");changed("Recording downloaded");
        }catch(Exception e){temp.delete();if(!transferring)store.state(r.id,"pending",null,0,null);else fail(r,safe(e));}finally{activeDownload=null;switchRequested=null;}
    }
    enum Transport {
        WIFI("Wi-Fi"), BLUETOOTH("Bluetooth"), PREPARING_WIFI("Preparing Wi-Fi");
        final String label;
        Transport(String label){this.label=label;}
    }
    record DownloadProgress(String id,Transport transport,String percent){}
    private volatile DownloadProgress activeDownload;
    private volatile String switchRequested, switchMessage;
    private volatile int batchIndex, batchTotal;
    DownloadProgress activeDownload(){return activeDownload;}
    String batchLabel(){
        int total=batchTotal;
        return total>1?"Recording "+batchIndex+" of "+total:"1 recording";
    }
    String switchMessage(){return switchMessage;}
    synchronized String switchToWifi(String id){
        DownloadProgress current=downloadProgress(id);
        if(current==null || current.transport()!=Transport.BLUETOOTH)return "This download is no longer using Bluetooth.";
        if(context.checkSelfPermission(android.Manifest.permission.NEARBY_WIFI_DEVICES)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
            return "Allow Nearby devices access in Android settings, then try again.";
        if(switchRequested!=null || "Preparing Wi-Fi. The download will restart.".equals(switchMessage))return "Wi-Fi is already being prepared.";
        switchMessage="Preparing Wi-Fi. The download will restart.";
        switchRequested=id;
        activeDownload=new DownloadProgress(id,Transport.PREPARING_WIFI,"");
        changed("Preparing Wi-Fi");
        return null;
    }
    private static final class SwitchTransport extends RuntimeException {}
    DownloadProgress downloadProgress(String id){
        DownloadProgress update=activeDownload;
        return update!=null && update.id().equals(id)?update:null;
    }

    private long downloadAudio(String id,PocketFile file,File temp)throws Exception{
        if(wifiThisCycle){
            activeDownload=new DownloadProgress(id,Transport.PREPARING_WIFI,"");
            PocketWifiClient client=new PocketWifiClient(context);wifi=client;
            try{if(!visible || !transferring)throw new InterruptedException();changed("Joining Pocket Wi-Fi · approve Android’s connection prompt");
                long size=client.download(pocket,file,temp,(done,total)->progress(id,Transport.WIFI,done,total));
                store.event("download","Wi-Fi transfer completed");return size;
            }catch(Exception e){if(!transferring)throw e;wifiThisCycle=false;wifiRetryAfter=System.currentTimeMillis()+TimeUnit.MINUTES.toMillis(5);if(!visible)throw e;
                switchRequested=null;
                android.net.wifi.WifiManager wifiManager=context.getSystemService(android.net.wifi.WifiManager.class);
                switchMessage=wifiFailureMessage(safe(e),wifiManager!=null && !wifiManager.isWifiEnabled());
                store.event("download",safe(e)+" · retrying over Bluetooth");changed("Wi-Fi unavailable · using Bluetooth");
                PocketBleClient prior=pocket;if(prior!=null)prior.close();
                PocketBleClient replacement=new PocketBleClient(context);pocket=replacement;replacement.connect(settings.device());replacement.authenticate(recorderKey(settings.device()));store.reconcilePocket(settings.device(),replacement.list());
            }finally{client.close();wifi=null;}
        }
        if(!visible || !transferring)throw new InterruptedException();
        progress(id,Transport.BLUETOOTH,0,0);
        try {
            return pocket.download(file,temp,(done,total)->{
                synchronized(this){
                    if(id.equals(switchRequested))throw new SwitchTransport();
                    progress(id,Transport.BLUETOOTH,done,total);
                }
            });
        } catch(SwitchTransport requested) {
            switchRequested=null;
            if(!visible || !transferring)throw new InterruptedException();
            PocketBleClient prior=pocket;if(prior!=null)prior.close();
            PocketBleClient replacement=new PocketBleClient(context);pocket=replacement;
            replacement.connect(settings.device());replacement.authenticate(recorderKey(settings.device()));store.reconcilePocket(settings.device(),replacement.list());
            int battery;
            try { battery=replacement.battery(); }
            catch(Exception unavailable) {
                switchMessage="Could not check Pocket battery. Reconnect Pocket and try again.";
                return downloadAudio(id,file,temp);
            }
            if(battery<=10){
                switchMessage="Pocket battery is low. Charge Pocket above 10% and try again.";
                return downloadAudio(id,file,temp);
            }
            wifiThisCycle=true;switchMessage=null;
            return downloadAudio(id,file,temp);
        }
    }
    static String wifiFailureMessage(String reason,boolean wifiDisabled){
        if(wifiDisabled)return "Phone Wi-Fi is off. Turn it on, then try again. Bluetooth will continue.";
        if(reason.contains("socket binding") && (reason.contains("EPERM") || reason.contains("EACCES")))
            return "A VPN or phone network restriction may be blocking Pocket Wi-Fi. Check your VPN settings, then try again. Bluetooth will continue.";
        return "Pocket Wi-Fi could not connect. Check Wi-Fi and try again. Bluetooth will continue.";
    }
    private synchronized void progress(String id,Transport transport,long done,long total){
        if(!transferring)throw new IllegalStateException("Download stopped");
        long now=System.currentTimeMillis();
        if(now-lastProgress<=300 && done!=total && activeDownload!=null && activeDownload.id().equals(id) && activeDownload.transport()==transport)return;
        lastProgress=now;
        String percent=total>0?Math.min(100,done*100/total)+"%":"";
        activeDownload=new DownloadProgress(id,transport,percent);
        changed("Downloading over "+transport.label+(percent.isEmpty()?"":" · "+percent));
    }
    private void fail(Recording r,String error){store.state(r.id,"failed",null,0,error);if(visible){String stage=r.localPath==null?"Download":"Upload";store.event(stage.toLowerCase(java.util.Locale.US),stage+": "+error);changed(stage+": "+error);}}
    static String safe(Exception e){if(e instanceof AgentApi.Failure)return ((AgentApi.Failure)e).safe;if(e instanceof SecurityException)return "Bluetooth permission is required";if(e instanceof javax.net.ssl.SSLException)return "Server certificate could not be verified";if(e instanceof java.net.SocketException||e instanceof java.net.UnknownHostException||e instanceof java.net.SocketTimeoutException)return "Network unavailable";if(e instanceof InterruptedException||e instanceof IOException)return "Transfer interrupted";if(e instanceof IllegalStateException){String m=e.getMessage();if(m!=null&&m.length()<100)return m;}return "Operation failed; check configuration and retry";}
    private void cleanup(){long before=System.currentTimeMillis()-TimeUnit.DAYS.toMillis(7);for(Recording r:store.recordings())if(r.localPath!=null)removeLocal(r,before);}
    private boolean removeLocal(Recording r,long cutoff){
        if(!store.removeDeliveredCopy(r.id,new File(context.getFilesDir(),"recordings"),playingPath,cutoff))return false;
        store.event("storage","Delivered local copy removed");
        return true;
    }
    private void changed(String status){Listener target=listener;if(target!=null)target.changed(status);if(transferring)transferStatus.postValue(status);}
}
