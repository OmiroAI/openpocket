package ai.omiro.openpocket;

import ai.omiro.openpocket.core.TranscriptPipeline;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class SavedUploadsTest {
    @Test public void preparesOneAheadAndCommitsTailInOrder() throws Exception {
        var saved=new ArrayList<String>();
        var prepared=new CountDownLatch(1);
        var tail=new CountDownLatch(1);
        var pipeline=new TranscriptPipeline((p,n)->"unused",0,
            (i,text,n)->saved.add(i+":"+text+":"+n),()->false);
        try(var uploads=new SavedUploads(pipeline,0,()->false)){
            uploads.accept(0,2,()->()->{
                if(!prepared.await(2,TimeUnit.SECONDS))throw new IOException("No overlap");
                return "first";
            });
            uploads.accept(1,2,()->{prepared.countDown();return ()->{tail.await(2,TimeUnit.SECONDS);return "second";};});
            uploads.accept(2,1,()->{
                assertEquals(List.of("0:first:2"),saved);
                tail.countDown();
                return ()->"tail";
            });
        }
        assertEquals(List.of("0:first:2","1:second:2","2:tail:1"),saved);
    }

    @Test public void failedWriteDropsPreparedRequestAndRetrySkipsCommittedPrefix() throws Exception {
        var saved=new ArrayList<String>();
        var sent=new ArrayList<Integer>();
        for(int attempt=0;attempt<2;attempt++){
            boolean failWrite=attempt==0;
            var pipeline=new TranscriptPipeline((p,n)->"unused",saved.size(),(i,text,n)->{
                if(i==1 && failWrite)throw new IOException("write");
                saved.add(text);
            },()->false);
            try(var uploads=new SavedUploads(pipeline,saved.size(),()->false)){
                for(int index:List.of(0,1,2))
                    uploads.accept(index,1,()->()->{sent.add(index);return ""+index;});
                if(failWrite)fail();
            }catch(IOException e){assertEquals("write",e.getMessage());}
        }
        assertEquals(List.of(0,1,1,2),sent);
        assertEquals(List.of("0","1","2"),saved);
    }

    @Test public void pauseDuringPreparationDrainsOnlyCurrentRequest() throws Exception {
        boolean[] paused={false};
        var saved=new ArrayList<String>();
        var pipeline=new TranscriptPipeline((p,n)->"unused",0,(i,text,n)->saved.add(text),()->false);
        try(var uploads=new SavedUploads(pipeline,0,()->paused[0])){
            uploads.accept(0,2,()->()->"first");
            assertThrows(SavedUploads.Paused.class,()->uploads.accept(1,1,()->{
                paused[0]=true;
                return ()->"unexpected";
            }));
        }
        assertEquals(List.of("first"),saved);
    }

    @Test public void cancellationInFlightDiscardsBothResponsesAndLookahead() throws Exception {
        var stopped=new java.util.concurrent.atomic.AtomicBoolean();
        var pipeline=new TranscriptPipeline((p,n)->"unused",0,(i,text,n)->fail(),stopped::get);
        try(var uploads=new SavedUploads(pipeline,0,()->false)){
            uploads.accept(0,1,()->()->{stopped.set(true);return "discard";});
            assertThrows(InterruptedException.class,()->uploads.accept(1,1,()->()->"unexpected"));
        }
    }
}
