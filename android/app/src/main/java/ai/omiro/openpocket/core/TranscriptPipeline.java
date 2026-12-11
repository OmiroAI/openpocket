package ai.omiro.openpocket.core;

/** Resume from the first uncommitted chunk. Platform storage commits text and cursor together. */
public final class TranscriptPipeline {
    public interface Checkpoint { void commit(int index,String text) throws Exception; }
    public interface Cancellation { boolean stopped(); }
    private final Transcriber provider;
    private final Checkpoint checkpoint;
    private final Cancellation cancellation;
    private int next;

    public TranscriptPipeline(Transcriber provider,int next,Checkpoint checkpoint,Cancellation cancellation){
        this.provider=provider;
        this.next=next;
        this.checkpoint=checkpoint;
        this.cancellation=cancellation;
    }
    public void accept(int index,float[] pcm,int count) throws Exception {
        if(cancellation.stopped())throw new InterruptedException();
        if(index<next)return;
        if(index!=next)throw new IllegalStateException("Out-of-order audio");
        String text=provider.transcribe(pcm,count);
        if(cancellation.stopped())throw new InterruptedException();
        checkpoint.commit(index,MossTranscript.format(text,index));
        next++;
    }
}
