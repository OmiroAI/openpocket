package ai.omiro.openpocket.core;

/** Resume from the first uncommitted chunk. Platform storage commits text and cursor together. */
public final class TranscriptPipeline {
    public interface Checkpoint { void commit(int index,String text,int count) throws Exception; }
    public interface Cancellation { boolean stopped(); }
    private final Transcriber provider;
    private final Checkpoint checkpoint;
    private final Cancellation cancellation;
    private int next;
    private final int seconds;

    public TranscriptPipeline(Transcriber provider,int next,Checkpoint checkpoint,Cancellation cancellation){
        this(provider,next,checkpoint,cancellation,30);
    }
    public TranscriptPipeline(Transcriber provider,int next,Checkpoint checkpoint,Cancellation cancellation,int seconds){
        this.seconds=seconds;
        this.provider=provider;
        this.next=next;
        this.checkpoint=checkpoint;
        this.cancellation=cancellation;
    }
    public void accept(int index,float[] pcm,int count) throws Exception {
        accept(index,count,()->provider.transcribe(pcm,count));
    }
    public void accept(int index,int count,java.util.concurrent.Callable<String> request) throws Exception {
        if(cancellation.stopped())throw new InterruptedException();
        if(index<next)return;
        if(index!=next)throw new IllegalStateException("Out-of-order audio");
        String text=request.call();
        if(cancellation.stopped())throw new InterruptedException();
        checkpoint.commit(index,MossTranscript.format(text,index,seconds),count);
        next++;
    }
}
