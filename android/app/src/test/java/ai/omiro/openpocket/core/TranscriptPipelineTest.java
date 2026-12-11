package ai.omiro.openpocket.core;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.ArrayList;

public class TranscriptPipelineTest {
    @Test public void mossTurnsKeepTimingAndChunkIdentity() throws Exception {
        var commits=new ArrayList<String>();
        var pipeline=new TranscriptPipeline((pcm,n)->"[0.48][S01]Hello.[1.66][2.00][S02]Hi.[3.25]",1,
            (index,text)->commits.add(text),()->false);
        pipeline.accept(1,new float[0],0);
        assertEquals("\n\nChunk 2 (starts at 0:30; speaker labels and times are local to this chunk)\n"+
            "[0.48–1.66] S01: Hello.\n[2.00–3.25] S02: Hi.",commits.get(0));
    }
    @Test public void incompleteMossTextIsNotDiscarded() {
        assertEquals("[0.1][S01]unfinished",MossTranscript.format("[0.1][S01]unfinished",0));
        assertEquals("plain words",MossTranscript.format("plain words",0));
    }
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
