package ai.omiro.openpocket;

import java.nio.file.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class UploadAudioTest {
    @Test public void legacyAndUnknownUseWavAndCompressedTailExcludesStaleSamples() throws Exception {
        float[] samples=new float[480000];
        java.util.Arrays.fill(samples,16000,samples.length,1f);
        for(String choice:new String[]{"","wav","unknown"}){
            var wav=UploadAudio.saved(choice,"test.wav",0,samples,16000);
            assertEquals("audio/wav",wav.mime());
            assertEquals(32044,wav.bytes().length);
        }
        var tail=UploadAudio.saved("flac","test.wav",2,samples,16000);
        assertEquals("audio/flac",tail.mime());
        assertTrue(tail.bytes().length<32044);
        assertArrayEquals(Flac.encode(new float[16000],16000),tail.bytes());
        assertEquals("wav",UploadAudio.encode(samples,1,true).extension());
    }

    @Test public void reuseOnlyWholeMatchingUntaggedMp3() throws Exception {
        Path path=Files.createTempFile("fixture",".mp3");
        try{
            byte[] frame=new byte[144];
            frame[0]=-1;frame[1]=(byte)0xf3;frame[2]=0x48;frame[3]=(byte)0xc0;
            Files.write(path,frame);
            float[] pcm=new float[576];
            assertArrayEquals(frame,UploadAudio.saved("mp3",path.toString(),0,pcm,576).bytes());
            assertEquals("flac",UploadAudio.saved("flac",path.toString(),0,pcm,576).extension());
            assertEquals("flac",UploadAudio.saved("mp3",path.toString(),0,pcm,575).extension());
            Files.write(path,new byte[]{1},StandardOpenOption.APPEND);
            assertEquals("flac",UploadAudio.saved("mp3",path.toString(),0,pcm,576).extension());
        }finally{Files.delete(path);}
    }
}
