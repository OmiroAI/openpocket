package ai.omiro.openpocket;

import ai.omiro.openpocket.core.TranscriptPipeline;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

/** The decoder prepares one independent payload while the previous request runs. */
final class SavedUploads implements AutoCloseable {
    static final class Paused extends Exception {}
    private final ExecutorService sender=Executors.newSingleThreadExecutor();
    private final TranscriptPipeline pipeline;
    private final BooleanSupplier paused;
    private Future<Void> pending;
    private int next;

    SavedUploads(TranscriptPipeline pipeline,int completed,BooleanSupplier paused){
        this.pipeline=pipeline;
        this.next=completed;
        this.paused=paused;
    }

    void accept(int index,int count,Callable<Callable<String>> prepare) throws Exception {
        if(paused.getAsBoolean())throw new Paused();
        if(index<next)return;
        Callable<String> request=prepare.call();
        finish();
        if(paused.getAsBoolean())throw new Paused();
        pending=sender.submit(()->{
            pipeline.accept(index,count,request);
            return null;
        });
        next++;
    }

    private void finish() throws Exception {
        if(pending==null)return;
        try {
            pending.get();
            pending=null;
        } catch(ExecutionException failure){
            pending=null;
            if(failure.getCause() instanceof Exception e)throw e;
            throw failure;
        }
    }

    @Override public void close() throws Exception {
        sender.shutdown();
        try {finish();}
        finally {
            // Never release the job's store while a checkpoint can still run.
            boolean interrupted=false;
            while(!sender.isTerminated()){
                try {sender.awaitTermination(1,TimeUnit.SECONDS);}
                catch(InterruptedException e){interrupted=true;}
            }
            if(interrupted)Thread.currentThread().interrupt();
        }
    }
}
