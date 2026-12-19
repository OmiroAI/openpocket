package ai.omiro.openpocket;
import static org.junit.Assert.*;
import org.junit.Test;
public class RecordingPresentationTest {
    @Test public void agentDeliveryExplainsAccessAndConnectionFailuresWithoutExposingPrivateMessages(){
        assertTrue(ProcessingHttp.deliveryIssue(new ProcessingHttp.Rejected(403),false).contains("key"));
        assertTrue(ProcessingHttp.deliveryIssue(new ProcessingHttp.Rejected(404),false).contains("address"));
        assertTrue(ProcessingHttp.deliveryIssue(new java.io.IOException(),true).contains("offline"));
        assertFalse(ProcessingHttp.deliveryIssue(new java.io.IOException("private response"),false).contains("private response"));
    }

    @Test public void processingFailuresExplainCauseWithoutLeakingPrivateMessages(){
        assertTrue(ProcessingHttp.processingIssue(new java.net.SocketTimeoutException(), "transcription").contains("time"));
        assertTrue(ProcessingHttp.processingIssue(new ProcessingHttp.Rejected(403), "summary").contains("settings"));
        assertFalse(ProcessingHttp.processingIssue(new java.io.IOException("private response"), "summary").contains("private response"));
    }

    @Test public void durationRollsOverWithExplicitUnits(){
        assertEquals("0 sec",RecordingPresentation.duration(0));
        assertEquals("59 sec",RecordingPresentation.duration(59));
        assertEquals("1 min 0 sec",RecordingPresentation.duration(60));
        assertEquals("59 min 59 sec",RecordingPresentation.duration(3599));
        assertEquals("1 hr 0 min 0 sec",RecordingPresentation.duration(3600));
        assertEquals("25 hr 2 min 3 sec",RecordingPresentation.duration(90123));
    }
    @Test public void tileDurationDistinguishesElapsedTimeFromClockTime(){
        assertEquals("0s",RecordingPresentation.compactDuration(-1));
        assertEquals("12m 18s",RecordingPresentation.compactDuration(738));
        assertEquals("1h 0m 2s",RecordingPresentation.compactDuration(3602));
    }
    @Test public void percentageUsesCommittedAudioAndReservesCompletion(){
        assertEquals(90,RecordingPresentation.transcriptionPercent(1,200,180));
        assertEquals(99,RecordingPresentation.transcriptionPercent(2,200,180));
        assertEquals(-1,RecordingPresentation.transcriptionPercent(1,0));
        assertEquals(0,RecordingPresentation.transcriptionPercent(0,10));
        assertEquals(42,RecordingPresentation.transcriptionPercent(1,70));
        assertEquals(99,RecordingPresentation.transcriptionPercent(3,70));
    }
    private Recording record(String state,String path,String dest,boolean approved){return new Recording("id","device","folder","file",state,path,dest,null,0,10,100,state.equals("delivered")?123:0,"date","hash",approved,false,true);}
    @Test public void resumingDownloadsSkipsDeletedPocketOriginals(){
        assertTrue(record("pending",null,null,true).pendingDownloadFrom("device"));
        Recording removed = new Recording("id","device","folder","file","pending",null,null,null,
            0,10,100,0,"date",null,true,false,false);
        assertFalse(removed.pendingDownloadFrom("device"));
        assertFalse(record("pending",null,null,true).pendingDownloadFrom("other"));
    }
    @Test public void missingAudioTakesPriorityOverDownstreamJobs(){
        var states=TileStatus.forRecording(record("failed",null,null,true),
            "Queued for transcription","Summary queued",false);
        assertEquals(1,states.size());
        assertEquals(R.drawable.ic_download,states.get(0).icon());
        assertEquals(TileStatus.Phase.FAILED,states.get(0).phase());
    }
    @Test public void transcriptionAndSummaryHaveIndependentPhases(){
        Recording r=record("downloaded","local",null,true);
        for(String summary:new String[]{"Summary queued","Summarizing","Summary ready","Summary needs attention"}){
            var states=TileStatus.forRecording(r,"Transcribed",summary,false);
            assertEquals(new TileStatus(R.drawable.ic_text,TileStatus.Phase.DONE,"Transcript ready"),states.get(0));
            assertEquals(R.drawable.ic_summary,states.get(1).icon());
            assertEquals(switch(summary){
                case "Summary queued" -> TileStatus.Phase.QUEUED;
                case "Summarizing" -> TileStatus.Phase.ACTIVE;
                case "Summary ready" -> TileStatus.Phase.DONE;
                default -> TileStatus.Phase.FAILED;
            },states.get(1).phase());
        }
    }
    @Test public void manualReviewDoesNotImplyQueuedDelivery(){
        Recording r=record("downloaded","local",null,true);
        assertEquals(TileStatus.Phase.IDLE,TileStatus.forRecording(r,
            "Transcribed · ready for review",null,false).get(1).phase());
        assertEquals(TileStatus.Phase.QUEUED,TileStatus.forRecording(r,
            "Waiting to retry agent delivery",null,false).get(1).phase());
        assertEquals(TileStatus.Phase.ACTIVE,TileStatus.forRecording(r,
            "Transcript saved · sending to agent",null,true).get(1).phase());
    }
    @Test public void bulkUploadDoesNotRedirectOrApprovePausedRecordings(){
        assertTrue(RecordingPresentation.readyToUpload(record("downloaded","local","original",true)));
        assertFalse(RecordingPresentation.readyToUpload(record("downloaded","local","original",false)));
        assertFalse(RecordingPresentation.readyToUpload(record("downloaded","local",null,true)));
        assertFalse(RecordingPresentation.readyToUpload(record("failed","local","original",true)));
        assertFalse(RecordingPresentation.readyToUpload(record("delivered","local","original",true)));
    }
    @Test public void downloadAndUploadFailuresAreDistinct(){
        Recording download=record("failed",null,"dest",true),upload=record("failed","local","dest",true);
        assertEquals("Download failed · Pocket → phone",RecordingPresentation.failureLabel(download,"Example Agent"));
        assertEquals("Audio upload to Example Agent failed",RecordingPresentation.failureLabel(upload,"Example Agent"));
        Recording offline=new Recording("id","device","folder","file","failed","local","dest","Network unavailable",0,10,100,0,"date","hash",true,true,true);
        assertEquals("Audio upload waiting · Example Agent unreachable",RecordingPresentation.failureLabel(offline,"Example Agent"));
        assertTrue(RecordingPresentation.failureHelp(offline).contains("Audio is safe on this phone"));
        assertTrue(RecordingPresentation.failureHelp(offline).contains("Tailscale"));
    }
    @Test public void deletionSelectionKeepsDeviceAndDeliveryScope(){
        Recording pending=record("pending",null,"dest",true), delivered=record("delivered","local","dest",true);
        assertFalse(RecordingPresentation.pocketDeletion(pending,"other device",false));
        assertFalse(RecordingPresentation.pocketDeletion(pending,"device",true));
        assertTrue(RecordingPresentation.pocketDeletion(delivered,"DEVICE",true));
        assertTrue(RecordingPresentation.pocketDeletion(pending,"device",false));
    }
    @Test public void failedDownloadsDoNotCountAsCompleted(){
        assertFalse(RecordingPresentation.downloaded(record("failed",null,"dest",true)));
        assertFalse(RecordingPresentation.downloaded(record("downloading",null,"dest",true)));
        assertTrue(RecordingPresentation.downloaded(record("delivered",null,"dest",true)));
        assertTrue(RecordingPresentation.downloaded(record("failed","local","dest",true)));
    }
}
