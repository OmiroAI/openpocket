package ai.omiro.openpocket;

import org.junit.Test;
import static org.junit.Assert.*;

public class LocalSummaryTest {
    @Test public void shortTranscriptProducesOneOriginalSentence(){
        String text="The meeting starts tomorrow. Bring the project drawings.";
        String summary=LocalSummary.extract(text);
        assertFalse(summary.isEmpty());
        assertTrue(text.contains(summary));
        assertTrue(summary.length()<text.length());
    }

    @Test public void unpunctuatedSpeechStaysShareable(){
        String summary=LocalSummary.extract("spoken words ".repeat(10000));
        assertTrue(summary.length()<=301);
        assertTrue(summary.endsWith("…"));
    }

    @Test public void firstPassWaitsForCompletion(){
        assertFalse(LocalSummary.available("transcribe",false));
        assertTrue(LocalSummary.available("transcribe",true));
        assertTrue(LocalSummary.available("review",false));
        assertEquals("",LocalSummary.extract("   "));
    }
}
