package ai.omiro.openpocket;

import org.junit.Test;
import static org.junit.Assert.*;

public class TranscriptFileTest {
    @Test public void includesDetailsAndCompleteShortOrLongTranscript() {
        for (String transcript : new String[]{"Short transcript.", "Long transcript. ".repeat(10000) + "THE END"}) {
            String result = TranscriptFile.content("Planning", "2025-03-04 10:30", "Project context", "Decisions made", transcript);
            assertTrue(result.contains("Planning"));
            assertTrue(result.contains("2025-03-04 10:30"));
            assertTrue(result.contains("Project context"));
            assertTrue(result.contains("Decisions made"));
            assertTrue(result.endsWith(transcript));
        }
    }

    @Test public void missingOptionalDetailsStillSharesAndFilenameIdentifiesRecording() {
        String result = TranscriptFile.content("Meeting", "2025-03-04", "", null, "Words");
        assertTrue(result.endsWith("Words"));
        assertFalse(result.contains("null"));
        String name = TranscriptFile.filename("Meeting / plans", "2025-03-04_103000");
        assertTrue(name.contains("Meeting _ plans"));
        assertTrue(name.contains("2025-03-04_103000"));
        assertTrue(name.endsWith(".txt"));
    }
}
