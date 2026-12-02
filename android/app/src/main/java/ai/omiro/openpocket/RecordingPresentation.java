package ai.omiro.openpocket;

/** Shared, deterministic presentation and bulk-action eligibility. */
final class RecordingPresentation {
    static int transcriptionPercent(int completedChunks,long durationSeconds){
        if(durationSeconds<=0)return -1;
        return (int)Math.min(99,Math.max(0,completedChunks)*100L*AudioChunks.CHUNK_SECONDS/durationSeconds);
    }
    static String duration(long seconds) {
        long s=Math.max(0,seconds), h=s/3600, m=s/60%60;
        return (h>0?h+" hr ":"")+(h>0||m>0?m+" min ":"")+s%60+" sec";
    }
    static String failureLabel(Recording r,String destination){
        if(r.localPath==null)return "Download failed · Pocket → phone";
        return "Network unavailable".equals(r.error)?"Audio upload waiting · "+destination+" unreachable":"Audio upload to "+destination+" failed";
    }
    static String failureHelp(Recording r){
        if(r.localPath==null)return r.error==null?"Reconnect Pocket and retry the download.":r.error;
        return "Network unavailable".equals(r.error)?"Audio is safe on this phone. Connect Tailscale and check your agent is online. Upload retries automatically while the app is open.":"Audio is safe on this phone. "+(r.error==null?"Retry the upload.":r.error);
    }
    static boolean readyToUpload(Recording r) {
        return "downloaded".equals(r.state)&&r.localPath!=null&&r.destinationId!=null&&r.approved;
    }
    static boolean pocketDeletion(Recording r,String device,boolean deliveredOnly) {
        return r.onPocket&&r.device.equalsIgnoreCase(device)&&(!deliveredOnly||"delivered".equals(r.state));
    }
    static boolean downloaded(Recording r) {return r.localPath!=null||"delivered".equals(r.state);}
    static int color(Recording r) {
        if(!r.approved&&!"delivered".equals(r.state))return R.color.pocket_warning;
        switch(r.state){case "failed":return R.color.pocket_error;case "delivered":return R.color.pocket_delivered;
            case "downloading":case "uploading":return R.color.pocket_accent;case "downloaded":return R.color.pocket_local;default:return R.color.pocket_muted;}
    }
    static int tint(Recording r) {
        if(!r.approved&&!"delivered".equals(r.state))return R.color.pocket_warning_surface;
        switch(r.state){case "failed":return R.color.pocket_error_surface;case "delivered":return R.color.pocket_delivered_surface;
            case "downloading":case "uploading":return R.color.pocket_soft;case "downloaded":return R.color.pocket_local_surface;default:return R.color.pocket_neutral_surface;}
    }
}
