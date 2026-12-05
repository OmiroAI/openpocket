package ai.omiro.openpocket;

import static org.junit.Assert.*;
import org.junit.Test;

public class TranscriptReaderTest {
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
