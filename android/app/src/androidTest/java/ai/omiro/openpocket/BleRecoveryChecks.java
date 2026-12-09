package ai.omiro.openpocket;

import android.content.Context;
import android.os.SystemClock;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Read-only checks on a provisioned physical recorder; each wait has a deadline. */
final class BleRecoveryChecks {
    interface Operation { void run(PocketBleClient client) throws Exception; }

    static void run(Context context,String address,String key) throws Exception {
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try{
            Set<String> baseline=inventory(pool,context,address,key);
            interrupt(pool,context,address,key,"connect",false,client->client.connect(address));
            interrupt(pool,context,address,key,"authenticate",true,client->client.authenticate(key));
            interrupt(pool,context,address,key,"idle",true,PocketBleClient::idle);
            interrupt(pool,context,address,key,"battery",true,PocketBleClient::battery);
            interrupt(pool,context,address,key,"storage",true,PocketBleClient::storage);
            interrupt(pool,context,address,key,"listIdleRecorder",true,PocketBleClient::list);
            if(!baseline.equals(inventory(pool,context,address,key)))
                throw new AssertionError("Inventory changed during read-only recovery checks");
        }finally{pool.shutdownNow();}
    }

    /** Opt-in lifecycle and transfer check. Delete only the new recording identified by the inventory delta. */
    static void recordingFixture(Context context,String address,String key) throws Exception {
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try{
            Set<String> baseline=inventory(pool,context,address,key);
            bounded(pool,()->{
                PocketFile fixture;
                try(PocketBleClient client=new PocketBleClient(context)){
                    client.connect(address);client.authenticate(key);
                    if(!client.idle())throw new AssertionError("Recorder is busy");
                    client.control(PocketBleClient.Control.START);
                    try{
                        Thread.sleep(3000);
                        client.control(PocketBleClient.Control.PAUSE);
                        expectBusy(client::list);
                        expectBusy(client::startWifi);
                        client.control(PocketBleClient.Control.RESUME);
                        Thread.sleep(3000);
                    }finally{client.control(PocketBleClient.Control.STOP);}
                    Thread.sleep(1200);
                    Set<String> observed=new HashSet<>();
                    PocketFile added=null;
                    for(PocketFile f:client.list()){
                        String id=f.folder+"/"+f.name;
                        observed.add(id);
                        if(!baseline.contains(id))added=f;
                    }
                    if(!observed.containsAll(baseline) || observed.size()!=baseline.size()+1 ||
                            added==null || added.durationSeconds<3 || added.durationSeconds>15)
                        throw new AssertionError("Cannot uniquely identify the test recording");
                    fixture=added;
                }
                java.io.File audio=java.io.File.createTempFile("ble-recovery-", ".mp3",context.getCacheDir());
                try{
                    try(PocketBleClient transfer=new PocketBleClient(context)){
                        transfer.connect(address);transfer.authenticate(key);
                        boolean[] cancelled={false};
                        try{
                            transfer.download(fixture,audio,(done,total)->{
                                if(done<total && !cancelled[0]){cancelled[0]=true;transfer.close();}
                            });
                            throw new AssertionError("Interrupted audio download reported success");
                        }catch(IllegalStateException expected){
                            if(!cancelled[0] || transfer.isConnected())throw expected;
                        }
                    }
                    try(PocketBleClient retry=new PocketBleClient(context)){
                        retry.connect(address);retry.authenticate(key);
                        long size=retry.download(fixture,audio,null);
                        if(size<=0 || size!=audio.length())throw new AssertionError("Incomplete restarted download");
                        android.media.MediaExtractor media=new android.media.MediaExtractor();
                        try{media.setDataSource(audio.getPath());if(media.getTrackCount()==0)throw new AssertionError("No audio track");}
                        finally{media.release();}
                    }
                }finally{
                    audio.delete();
                    try(PocketBleClient cleanup=new PocketBleClient(context)){
                        cleanup.connect(address);cleanup.authenticate(key);cleanup.delete(fixture);
                    }
                }
                return null;
            },120);
            if(!baseline.equals(inventory(pool,context,address,key)))
                throw new AssertionError("Inventory differs after fixture cleanup");
        }finally{pool.shutdownNow();}
    }

    private static void expectBusy(Callable<?> command) throws Exception {
        try{command.call();throw new AssertionError("Busy recorder accepted command");}
        catch(IllegalStateException expected){
            if(!expected.getMessage().contains("busy"))throw expected;
        }
    }

    private static Set<String> inventory(ExecutorService pool,Context ctx,String address,String key) throws Exception {
        return bounded(pool,()->{
            try(PocketBleClient client=new PocketBleClient(ctx)){
                client.connect(address);client.authenticate(key);
                client.battery();client.storage();
                List<PocketFile> files=client.list();
                Set<String> keys=new HashSet<>();
                for(PocketFile f:files)keys.add(f.folder+"/"+f.name);
                return keys;
            }
        },60);
    }

    private static void interrupt(ExecutorService pool,Context ctx,String address,String key,String stage,
                                  boolean connectFirst,Operation operation) throws Exception {
        PocketBleClient client=new PocketBleClient(ctx);
        try{
            if(connectFirst)bounded(pool,()->{
                client.connect(address);
                if(!stage.equals("authenticate"))client.authenticate(key);
                return null;
            },45);
            AtomicReference<Thread> worker=new AtomicReference<>();
            Future<?> pending=pool.submit(()->{
                worker.set(Thread.currentThread());
                operation.run(client);
                return null;
            });
            long deadline=SystemClock.elapsedRealtime()+5000;
            boolean waiting=false;
            while(!pending.isDone() && SystemClock.elapsedRealtime()<deadline){
                Thread t=worker.get();
                if(t!=null && (t.getState()==Thread.State.WAITING || t.getState()==Thread.State.TIMED_WAITING)){
                    for(StackTraceElement frame:t.getStackTrace()){
                        if(frame.getClassName().equals(PocketBleClient.class.getName()) && frame.getMethodName().equals(stage))
                            waiting=true;
                    }
                }
                if(waiting)break;
                Thread.sleep(2);
            }
            if(!waiting)throw new AssertionError("Did not reach Bluetooth wait: "+stage);
            bounded(pool,()->{client.close();return null;},3);
            try{
                pending.get(3,TimeUnit.SECONDS);
                throw new AssertionError("Cancelled operation reported success: "+stage);
            }catch(ExecutionException failed){
                if(!(failed.getCause() instanceof IllegalStateException))
                    throw new AssertionError("Unexpected failure after closing "+stage,failed.getCause());
            }catch(java.util.concurrent.TimeoutException stalled){
                throw new AssertionError("Worker still blocked after closing "+stage,stalled);
            }
            if(client.isConnected())throw new AssertionError("Closed client still connected: "+stage);
        }finally{bounded(pool,()->{client.close();return null;},3);}
    }

    private static <T> T bounded(ExecutorService pool,Callable<T> action,int seconds) throws Exception {
        return pool.submit(action).get(seconds,TimeUnit.SECONDS);
    }
}
