package ai.omiro.openpocket.core;

import static org.junit.Assert.*;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class PcmChunksTest {
    @Test public void finalizedHeaderDoesNotShiftResumeBoundary() throws Exception {
        var file=Files.createTempFile("capture", ".wav");
        try {
            byte[] bytes=new byte[50];bytes[46]=0;bytes[47]=64;bytes[48]=0;bytes[49]=32;
            Files.write(file,bytes);
            var chunks=new ArrayList<String>();
            PcmChunks.read(file.toString(),2,1,true,44,(index,samples,count)->chunks.add(index+":"+count+":"+samples[0]));
            assertEquals(List.of("1:1:0.25"),chunks);
        } finally {Files.deleteIfExists(file);}
    }

    @Test public void finalizedTruncatedSampleFailsInsteadOfLosingAudio() throws Exception {
        var file=Files.createTempFile("capture", ".pcm");
        try {
            Files.write(file,new byte[]{0,0,1});
            assertThrows(java.io.EOFException.class,()->PcmChunks.read(file.toString(),2,0,true,(i,s,n)->fail()));
        } finally {Files.deleteIfExists(file);}
    }
    @Test public void snapshotDefersTailAndConcurrentAppendUntilNextRead() throws Exception {
        var file=Files.createTempFile("capture", ".pcm");
        try {
            Files.write(file,new byte[]{0,0,0,64,0,(byte)128,(byte)255,127,0,32});
            var chunks=new ArrayList<String>();
            PcmChunks.read(file.toString(),2,0,false,(index,samples,count)->{
                chunks.add(index+":"+count+":"+samples[0]);
                if(index==0)Files.write(file,new byte[]{0,16},StandardOpenOption.APPEND);
            });
            assertEquals(List.of("0:2:0.0","1:2:-1.0"),chunks);
            chunks.clear();
            PcmChunks.read(file.toString(),2,2,true,(index,samples,count)->chunks.add(index+":"+count+":"+samples[0]));
            assertEquals(List.of("2:2:0.25"),chunks);
        } finally {Files.deleteIfExists(file);}
    }
    @Test public void finalTailCanBeRetriedAfterConsumerInterruption() throws Exception {
        var file=Files.createTempFile("capture", ".pcm");
        try {
            Files.write(file,new byte[]{0,0,0,64,0,32});
            var chunks=new ArrayList<Integer>();
            assertThrows(InterruptedException.class,()->PcmChunks.read(file.toString(),2,0,true,(index,samples,count)->{
                if(index==1)throw new InterruptedException();
                chunks.add(index);
            }));
            PcmChunks.read(file.toString(),2,1,true,(index,samples,count)->{
                assertEquals(1,count);
                chunks.add(index);
            });
            assertEquals(List.of(0,1),chunks);
        } finally {Files.deleteIfExists(file);}
    }
}
