package ai.omiro.openpocket;

import java.time.LocalDateTime;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.ResolverStyle;
import java.time.format.DateTimeFormatter;
import java.util.regex.Pattern;

final class Protocol {
    static final String SERVICE = "001120a0-2233-4455-6677-889912345678";
    static final String AUDIO = "001120a1-2233-4455-6677-889912345678";
    static final String CONTROL = "001120a3-2233-4455-6677-889912345678";
    private static final Pattern FOLDER = Pattern.compile("[0-9]{4}-[0-9]{2}(-[0-9]{2})?");
    private static final Pattern FILE = Pattern.compile("[0-9]{14}");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("uuuuMMddHHmmss", java.util.Locale.ROOT)
        .withResolverStyle(ResolverStyle.STRICT);

    /** A silent or partial folder listing cannot establish that a file disappeared. */
    static final class IncompleteInventory extends IllegalStateException {
        IncompleteInventory(){super("Pocket hasn’t confirmed the full recording list. Try syncing again.");}
    }
    static boolean coversFolder(String requested,String actual){
        return requested.equals(actual) || (requested.length()==7 && actual.startsWith(requested+"-"));
    }
    static final class FolderCheck {
        private final String folder;
        private final java.util.Set<String> names=new java.util.HashSet<>();
        private boolean invalid;
        FolderCheck(String folder){this.folder=folder;}
        boolean accept(String message){
            if(message.startsWith("MCU&F&")){
                PocketFile entry=listed(message,folder);
                if(entry!=null && coversFolder(folder,entry.folder)){
                    names.add(entry.name);
                }else{
                    // Pocket includes PH entries in its total alongside downloadable recordings.
                    String[] fields=message.split("&",-1);
                    if(fields.length==5 && folder(fields[2]) && coversFolder(folder,fields[2])
                            && fields[3].matches("PH[0-9]{12}") && fields[4].matches("[0-9]+")){
                        names.add(fields[3]);
                    }else invalid=true;
                }
            }
            if(!message.startsWith("MCU&LIST&"))return false;
            String count=message.substring("MCU&LIST&".length());
            if(invalid || !count.matches("[0-9]{1,9}") || Integer.parseInt(count)!=names.size())
                throw new IncompleteInventory();
            return true;
        }
        boolean contains(String name){return names.contains(name);}
    }

    static boolean directoryListComplete(String message,int folderCount){
        String prefix="MCU&DIRS_SUM&";
        if(!message.startsWith(prefix))return false;
        String payload=message.substring(prefix.length());
        if(payload.isBlank())throw new IncompleteInventory();
        if(payload.matches("[0-9]+") && (!payload.matches("[0-9]{1,9}") || Integer.parseInt(payload)!=folderCount))
            throw new IncompleteInventory();
        return true;
    }

    static boolean recordingReply(String expected,String reply){
        return reply.equals(expected) || ("MCU&STA".equals(expected) && reply.matches("MCU&STA&[0-9]{14}"));
    }

    static boolean deletionReply(String response) {
        return "MCU&D".equals(response) || "MCU&D&ERR".equals(response);
    }
    static boolean folder(String value) { return value != null && FOLDER.matcher(value).matches(); }
    static boolean file(String value) { return value != null && FILE.matcher(value).matches(); }
    static PocketFile listed(String response, String requestedFolder) {
        String[] parts = response.split("&");
        if (parts.length < 3 || !"MCU".equals(parts[0]) || !"F".equals(parts[1])) return null;
        String folder, name, seconds;
        if (parts.length >= 4 && folder(parts[2])) { folder=parts[2]; name=parts[3]; seconds=parts.length>=5?parts[4]:"0"; }
        else if (parts.length >= 4) { folder=requestedFolder; name=parts[2]; seconds=parts[3]; }
        else { folder=requestedFolder; name=parts[2]; seconds="0"; }
        if (!folder(folder) || !file(name)) return null;
        try { return new PocketFile(folder, name, Math.max(0, Long.parseLong(seconds))); }
        catch (NumberFormatException exception) { return null; }
    }
    // APP&SPACE reports whole MiB, independent of decimal UI units.
    static final long STORAGE_UNIT_BYTES=1024L*1024;
    static long[] space(String response) {
        String[] p=response.split("&",-1);
        if(p.length!=4||!p[0].equals("MCU")||!p[1].equals("SPA"))return null;
        try{long free=Long.parseLong(p[2]),total=Long.parseLong(p[3]);
            if(free<0||total<=0||free>total||total>Long.MAX_VALUE/STORAGE_UNIT_BYTES)return null;
            return new long[]{free,total};
        }catch(NumberFormatException e){return null;}
    }
    static long size(String response) {
        String[] p=response.split("&");
        if (p.length < 3 || !"MCU".equals(p[0]) || !"U".equals(p[1])) return -1;
        try { return Long.parseLong(p[2]); }
        catch (NumberFormatException exception) { return -1; }
    }
    // Pocket names encode the recorder clock, independent of the importing phone's zone.
    static Instant pocketStart(String file) {
        if (!file(file)) return null;
        try { return LocalDateTime.parse(file, STAMP).toInstant(ZoneOffset.UTC); }
        catch (java.time.format.DateTimeParseException invalid) { return null; }
    }
    static String remoteStem(String device, String file) {
        String safeDevice=device.replaceAll("[^0-9A-Fa-f]", "").toLowerCase();
        if (!file(file) || safeDevice.length() < 12) throw new IllegalArgumentException("Invalid recording identity");
        return safeDevice + "_" + file;
    }
}
