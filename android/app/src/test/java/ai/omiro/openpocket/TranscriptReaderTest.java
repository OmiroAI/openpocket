package ai.omiro.openpocket;

import static org.junit.Assert.*;
import org.junit.Test;

public class TranscriptReaderTest {
    @Test public void longerChunksAndPartialFinalChunkUseAudioOffsets() {
        assertEquals("0:00\nFirst\n\n3:00\nLast",TranscriptReader.format("First Last","180;5,10"));
    }
    @Test public void partialChunkCheckpointUsesDecodedSamples() {
        String ends="180;5:2880000,10:3200000";
        assertEquals(200,TranscriptReader.completedSeconds(ends,2,180));
        assertEquals("0:00\nFirst\n\n3:00\nLast",TranscriptReader.format("First Last",ends));
        assertEquals(60,TranscriptReader.completedSeconds("5,10",2,30));
        assertEquals(80,RecordingPresentation.transcriptionPercentSeconds(200,250));
    }
    @Test public void realOffsetsRespectUnicodeAndSilentChunks(){
        assertEquals("0:00\nFirst 🎵\n\n1:00\nLater.",TranscriptReader.format("First 🎵 Later.","7,7,14"));
    }
    @Test public void historicalAndIncompleteMetadataKeepAllText(){
        for(String offsets:new String[]{null,"2","bad","200"})
            assertEquals("First line.\n\nSecond line.",TranscriptReader.format("First line.\nSecond line.",offsets));
    }
    @Test public void longLegacyParagraphBreaksBetweenSentences(){
        String first="This is a complete sentence. ".repeat(11);
        String display=TranscriptReader.format(first+"Final sentence.",null);
        assertTrue(display.contains(".\n\n"));
        assertEquals(first+"Final sentence.",display.replace("\n\n"," "));
    }
}
