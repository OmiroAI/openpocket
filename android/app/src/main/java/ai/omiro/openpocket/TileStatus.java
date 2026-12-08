package ai.omiro.openpocket;

import java.util.ArrayList;
import java.util.List;

/** Semantic indicators for a recording. Audio location is independent of processing. */
record TileStatus(int icon, Phase phase, String label) {
    enum Phase { QUEUED, ACTIVE, DONE, FAILED, IDLE }

    static List<TileStatus> forRecording(Recording r,String state,String summary,boolean sending){
        List<TileStatus> result=new ArrayList<>();
        if(r.localPath==null && ("failed".equals(r.state) || "pending".equals(r.state) || "downloading".equals(r.state))){
            Phase phase=switch(r.state){
                case "failed" -> Phase.FAILED;
                case "pending" -> Phase.QUEUED;
                default -> Phase.ACTIVE;
            };
            result.add(new TileStatus(R.drawable.ic_download,phase,state));
            return result;
        }
        Phase delivery=switch(state){
            case "Transcript delivered" -> Phase.DONE;
            case "Delivery uncertain · check Muse", "Agent delivery needs attention",
                 "Transcript delivery pending · check Muse" -> Phase.FAILED;
            case "Waiting to retry agent delivery", "Transcript saved · sending to agent" -> Phase.QUEUED;
            default -> null;
        };
        if(sending)delivery=Phase.ACTIVE;
        if(delivery!=null || state.startsWith("Transcribed")){
            result.add(new TileStatus(R.drawable.ic_text,Phase.DONE,"Transcript ready"));
            if(delivery!=null){
                result.add(new TileStatus(R.drawable.ic_send,delivery,sending?"Sending":state));
            }else if(state.contains("review")){
                result.add(new TileStatus(R.drawable.ic_send,Phase.IDLE,"Ready to send"));
            }
        }else if(state.startsWith("Transcribing") || state.startsWith("Downloading model")){
            result.add(new TileStatus(R.drawable.ic_text,Phase.ACTIVE,state.startsWith("Downloading model")?"Downloading model":"Transcribing"));
        }else if(state.contains("transcription") || state.contains("Transcription")){
            result.add(new TileStatus(R.drawable.ic_text,state.contains("attention")?Phase.FAILED:Phase.QUEUED,state));
        }else if(r.localPath!=null){
            result.add(new TileStatus(R.drawable.ic_download,Phase.DONE,"Audio ready"));
        }
        if(summary!=null){
            Phase phase=switch(summary){
                case "Summarizing" -> Phase.ACTIVE;
                case "Summary queued", "Summary paused" -> Phase.QUEUED;
                case "Summary needs attention" -> Phase.FAILED;
                default -> Phase.DONE;
            };
            result.add(new TileStatus(R.drawable.ic_summary,phase,summary));
        }
        return result;
    }
}
