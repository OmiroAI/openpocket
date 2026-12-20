package ai.omiro.openpocket.core;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.ArrayList;

public class TranscriptPipelineTest {
    @Test public void interruptionAfterInferenceDoesNotAdvanceCheckpoint() throws Exception {
        var saved=new ArrayList<String>();
        boolean[] stopped={false};
        var pipeline=new TranscriptPipeline((pcm,n)->{stopped[0]=true;return "words";},0,
            (index,text,count)->saved.add(text),()->stopped[0]);
        assertThrows(InterruptedException.class,()->pipeline.accept(0,new float[2],2));
        assertTrue(saved.isEmpty());
        stopped[0]=false;
        var retry=new TranscriptPipeline((pcm,n)->"words",0,
            (index,text,count)->saved.add(text),()->false);
        retry.accept(0,new float[2],2);
        retry.accept(0,new float[2],2);
        assertEquals(java.util.List.of("words"),saved);
    }
    @Test public void restartAfterCommittedCheckpointSkipsRepeatedChunk() throws Exception {
        var saved=new ArrayList<String>();
        int[] cursor={0};
        int[] calls={0};
        var first=new TranscriptPipeline((pcm,n)->{calls[0]++;return "first";},cursor[0],
            (index,text,count)->{saved.add(text);cursor[0]=index+1;},()->false);
        first.accept(0,new float[2],2);
        var resumed=new TranscriptPipeline((pcm,n)->{calls[0]++;return "last";},cursor[0],
            (index,text,count)->{saved.add(text);cursor[0]=index+1;},()->false);
        resumed.accept(0,new float[2],2);
        resumed.accept(1,new float[1],1);
        assertEquals(java.util.List.of("first","last"),saved);
        assertEquals(2,calls[0]);
    }
    @Test public void interruptedCheckpointCanRetrySameChunk() throws Exception {
        var saved=new ArrayList<String>();
        boolean[] fail={true};
        var pipeline=new TranscriptPipeline((pcm,n)->"words",0,(index,text,count)->{
            if(fail[0]){fail[0]=false;throw new java.io.IOException("checkpoint interrupted");}
            saved.add(text);
        },()->false);
        assertThrows(java.io.IOException.class,()->pipeline.accept(0,new float[2],2));
        assertTrue(saved.isEmpty());
        pipeline.accept(0,new float[2],2);
        pipeline.accept(0,new float[2],2);
        assertEquals(java.util.List.of("words"),saved);
    }
    @Test public void failedResponseRetryAndDuplicateInputCommitEachChunkOnce() throws Exception {
        var saved=new ArrayList<String>();
        int[] calls={0};
        var pipeline=new TranscriptPipeline((pcm,n)->{
            if(++calls[0]==1)throw new java.io.IOException("response lost");
            return n==2?"first":"last";
        },0,(index,text,count)->saved.add(text),()->false);
        assertThrows(java.io.IOException.class,()->pipeline.accept(0,new float[2],2));
        assertTrue(saved.isEmpty());
        pipeline.accept(0,new float[2],2);
        pipeline.accept(0,new float[2],2);
        pipeline.accept(1,new float[1],1);
        assertEquals(java.util.List.of("first","last"),saved);
        assertEquals(3,calls[0]);
    }
    @Test public void mossTurnsKeepTimingAndChunkIdentity() throws Exception {
        var commits=new ArrayList<String>();
        var pipeline=new TranscriptPipeline((pcm,n)->"[0.48][S01]Hello.[1.66][2.00][S02]Hi.[3.25]",1,
            (index,text,count)->commits.add(text),()->false);
        pipeline.accept(1,new float[0],0);
        assertEquals("\n\nChunk 2 (starts at 0:30; speaker labels and times are local to this chunk)\n"+
            "[0.48–1.66] S01: Hello.\n[2.00–3.25] S02: Hi.",commits.get(0));
    }
    @Test public void longerChunksUseTheirActualStart() throws Exception {
        var commits=new ArrayList<String>();
        var pipeline=new TranscriptPipeline((pcm,n)->"[0.1][S01]Hello[1.0]",1,
            (index,text,count)->commits.add(text),()->false,180);
        pipeline.accept(1,new float[16000],16000);
        assertTrue(commits.get(0).contains("starts at 3:00"));
    }
    @Test public void incompleteMossTextIsNotDiscarded() {
        assertEquals("[0.1][S01]unfinished",MossTranscript.format("[0.1][S01]unfinished",0));
        assertEquals("plain words",MossTranscript.format("plain words",0));
    }
    @Test public void restartSkipsCommittedAudio() throws Exception {
        var commits=new ArrayList<Integer>();
        var pipeline=new TranscriptPipeline((pcm,n)->"words",1,(index,text,count)->commits.add(index),()->false);
        pipeline.accept(0,new float[0],0);
        pipeline.accept(1,new float[0],0);
        assertEquals(java.util.List.of(1),commits);
    }
    @Test public void interruptedLongChunkRetriesOnceAtSamePosition() throws Exception {
        var commits=new ArrayList<Integer>();
        boolean[] stopped={false};
        int[] calls={0};
        var interrupted=new TranscriptPipeline((pcm,n)->{calls[0]++; stopped[0]=true; return "words";},1,
            (index,text,count)->commits.add(index),()->stopped[0],180);
        interrupted.accept(0,new float[0],0);
        assertThrows(InterruptedException.class,()->interrupted.accept(1,new float[0],0));
        assertTrue(commits.isEmpty());
        var resumed=new TranscriptPipeline((pcm,n)->{calls[0]++; return "words";},1,
            (index,text,count)->commits.add(index),()->false,180);
        resumed.accept(0,new float[0],0);
        resumed.accept(1,new float[16000],16000);
        resumed.accept(1,new float[16000],16000);
        assertEquals(2,calls[0]);
        assertEquals(java.util.List.of(1),commits);
    }
    @Test public void partialSamplesReachCheckpoint() throws Exception {
        var counts=new ArrayList<Integer>();
        var pipeline=new TranscriptPipeline((pcm,n)->"last",1,
            (index,text,count)->counts.add(count),()->false,180);
        pipeline.accept(1,new float[320000],320000);
        assertEquals(java.util.List.of(320000),counts);
    }
    @Test public void cancellationDuringInferencePreservesCursor() {
        boolean[] stopped={false};
        var pipeline=new TranscriptPipeline((pcm,n)->{stopped[0]=true;return "words";},0,
            (index,text,count)->fail("Cancelled chunk committed"),()->stopped[0]);
        assertThrows(InterruptedException.class,()->pipeline.accept(0,new float[0],0));
    }
}
