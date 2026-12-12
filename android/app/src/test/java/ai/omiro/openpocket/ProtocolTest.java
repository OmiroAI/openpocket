package ai.omiro.openpocket;

import static org.junit.Assert.*;
import org.junit.Test;

public class ProtocolTest {
    @Test public void pocketStartIsIndependentOfImportZone(){
        java.util.TimeZone original=java.util.TimeZone.getDefault();
        try{
            for(String zone:new String[]{"Asia/Singapore","America/New_York","UTC"}){
                java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(zone));
                assertEquals(java.time.Instant.parse("2026-03-08T02:30:00Z"),Protocol.pocketStart("20260308023000"));
                assertEquals(java.time.Instant.parse("2026-11-01T01:30:00Z"),Protocol.pocketStart("20261101013000"));
            }
        }finally{java.util.TimeZone.setDefault(original);}
        assertNull(Protocol.pocketStart("20260230000000"));
        assertNull(Protocol.pocketStart("not-a-timestamp"));
    }

    @Test public void parsesBothListShapesAndRejectsPaths() {
        assertEquals(9, Protocol.listed("MCU&F&2026-10-06&20261006112010&9", "2026-10-06").durationSeconds);
        assertEquals("20261006112010", Protocol.listed("MCU&F&20261006112010&9", "2026-10-06").name);
        assertNull(Protocol.listed("MCU&F&../../tmp&20261006112010&9", "2026-10-06"));
        assertEquals(-1, Protocol.size("MCU&U&WIFI"));
        assertEquals(36894, Protocol.size("MCU&U&36894&0"));
    }
    @Test public void deletionWaitsForItsOwnAcknowledgment(){
        assertTrue(Protocol.deletionReply("MCU&D"));
        assertTrue(Protocol.deletionReply("MCU&D&ERR"));
        assertFalse(Protocol.deletionReply("MCU&DIRS&2026-10-06"));
        assertFalse(Protocol.deletionReply("MCU&DIRS_SUM"));
        assertFalse(Protocol.deletionReply("MCU&DISK&ERR"));
    }
    @Test public void deletionVerificationRequiresCompleteMatchingFolder(){
        var check=new Protocol.FolderCheck("2026-10-06");
        assertFalse(check.accept("MCU&F&20261006112010&9"));
        assertTrue(check.accept("MCU&LIST&001"));
        assertTrue(check.contains("20261006112010"));
        assertFalse(check.contains("20261006112011"));
        assertThrows(IllegalStateException.class,()->check.accept("MCU&LIST&002"));
        var wrongFolder=new Protocol.FolderCheck("2026-10-06");
        wrongFolder.accept("MCU&F&2026-10-07&20261007112010&9");
        assertThrows(IllegalStateException.class,()->wrongFolder.accept("MCU&LIST&000"));
    }
    @Test public void monthlyInventoryAcceptsRepeatedDatedEntryWithoutDuration(){
        var check=new Protocol.FolderCheck("2026-10");
        String entry="MCU&F&2026-10-06&20261006112010";
        assertFalse(check.accept(entry));
        assertFalse(check.accept(entry));
        assertTrue(check.accept("MCU&LIST&001"));
        assertTrue(check.contains("20261006112010"));
        assertFalse(Protocol.coversFolder("2026-10","2026-11-01"));
    }
    @Test public void recognizesBothStartAcknowledgments(){
        assertTrue(Protocol.recordingReply("MCU&STA","MCU&STA"));
        assertTrue(Protocol.recordingReply("MCU&STA","MCU&STA&20260101000000"));
        assertFalse(Protocol.recordingReply("MCU&STA","MCU&STA&ERR"));
        assertFalse(Protocol.recordingReply("MCU&STO","MCU&STA"));
    }
    @Test public void countsRecorderPHEntriesWithoutExposingThemAsRecordings(){
        var check=new Protocol.FolderCheck("2026-01-01");
        String extra="MCU&F&2026-01-01&PH123456789012&0";
        assertNull(Protocol.listed(extra,"2026-01-01"));
        assertFalse(check.accept(extra));
        assertFalse(check.accept("MCU&F&2026-01-01&20260101000000&5"));
        assertTrue(check.accept("MCU&LIST&002"));
        assertThrows(Protocol.IncompleteInventory.class,()->check.accept("MCU&LIST&003"));
    }
    @Test public void storageRejectsMalformedAndImpossibleValues(){
        assertArrayEquals(new long[]{10,100},Protocol.space("MCU&SPA&10&100"));
        assertArrayEquals(new long[]{0,1},Protocol.space("MCU&SPA&0&1"));
        for(String value:new String[]{"MCU&SPA&-1&100","MCU&SPA&101&100","MCU&SPA&0&0","MCU&SPA&x&100","MCU&SPA&1&9223372036854775807","MCU&SPA&1&2&3"})assertNull(Protocol.space(value));
    }
    @Test public void storageUsesMebibytesRatherThanKilobytes(){
        long[] space=Protocol.space("MCU&SPA&059000&060000");
        assertNotNull(space);
        assertEquals(1048576000L,(space[1]-space[0])*Protocol.STORAGE_UNIT_BYTES);
        assertEquals(62914560000L,space[1]*Protocol.STORAGE_UNIT_BYTES);
        assertEquals(1.66667,100.0*(space[1]-space[0])/space[1],0.00001);
    }
    @Test public void buildsStableSafeRemoteName() {
        assertEquals("aabbccddeeff_20261006112010", Protocol.remoteStem("AA:BB:CC:DD:EE:FF", "20261006112010"));
    }
    @Test public void directoryCompletionHandlesEmptyAndPopulatedInventories(){
        assertTrue(Protocol.directoryListComplete("MCU&DIRS_SUM&000",0));
        assertTrue(Protocol.directoryListComplete("MCU&DIRS_SUM&002",2));
        assertFalse(Protocol.directoryListComplete("MCU&DIRS&2026-06",1));
        assertThrows(IllegalStateException.class,()->Protocol.directoryListComplete("MCU&DIRS_SUM&002",1));
    }
}
