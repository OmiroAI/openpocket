package ai.omiro.openpocket.core;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.ArrayList;

public class TranscriptPipelineTest {
    @Test public void restartSkipsCommittedAudio() throws Exception {
        var commits=new ArrayList<Integer>();
        var pipeline=new TranscriptPipeline((pcm,n)->"words",1,(index,text)->commits.add(index),()->false);
        pipeline.accept(0,new float[0],0);
        pipeline.accept(1,new float[0],0);
        assertEquals(java.util.List.of(1),commits);
    }
    @Test public void cancellationDuringInferencePreservesCursor() {
        boolean[] stopped={false};
        var pipeline=new TranscriptPipeline((pcm,n)->{stopped[0]=true;return "words";},0,
            (index,text)->fail("Cancelled chunk committed"),()->stopped[0]);
        assertThrows(InterruptedException.class,()->pipeline.accept(0,new float[0],0));
    }
}
