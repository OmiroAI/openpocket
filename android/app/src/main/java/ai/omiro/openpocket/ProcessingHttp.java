package ai.omiro.openpocket;

import ai.omiro.openpocket.core.Transcriber;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

final class ProcessingHttp {
    private static HttpURLConnection open(String url,String token) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(AgentApi.validUrl(url)).openConnection();
        c.setInstanceFollowRedirects(false); c.setConnectTimeout(15000); c.setReadTimeout(180000);
        c.setRequestMethod("POST"); c.setDoOutput(true);
        if(!token.isEmpty()) c.setRequestProperty("Authorization","Bearer "+token);
        return c;
    }
    static Transcriber whisper(JSONObject config) {
        return (samples,count)->{
            String boundary=UUID.randomUUID().toString();
            HttpURLConnection c=open(config.getString("whisperUrl"),config.optString("whisperToken"));
            try {
                c.setRequestProperty("Content-Type","multipart/form-data; boundary="+boundary);
                try(DataOutputStream out=new DataOutputStream(c.getOutputStream())){
                    for(String[] pair:new String[][]{{"model",config.getString("model")},{"response_format","json"}}){
                        out.writeBytes("--"+boundary+"\r\nContent-Disposition: form-data; name=\""+pair[0]+"\"\r\n\r\n");
                        out.write(pair[1].getBytes(StandardCharsets.UTF_8));out.writeBytes("\r\n");
                    }
                    String phrases = config.optString("phrases");
                    if (!phrases.isBlank()) {
                        out.writeBytes("--"+boundary+"\r\nContent-Disposition: form-data; name=\"prompt\"\r\n\r\n");
                        out.write(phrases.getBytes(StandardCharsets.UTF_8));
                        out.writeBytes("\r\n");
                    }
                    out.writeBytes("--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\"chunk.wav\"\r\nContent-Type: audio/wav\r\n\r\n");
                    ByteBuffer wav=ByteBuffer.allocate(44+count*2).order(ByteOrder.LITTLE_ENDIAN);
                    wav.putInt(0x46464952).putInt(36+count*2).putInt(0x45564157).putInt(0x20746d66).putInt(16)
                       .putShort((short)1).putShort((short)1).putInt(16000).putInt(32000).putShort((short)2).putShort((short)16)
                       .putInt(0x61746164).putInt(count*2);
                    for(int i=0;i<count;i++) wav.putShort((short)(samples[i]*32767));
                    out.write(wav.array());out.writeBytes("\r\n--"+boundary+"--\r\n");
                }
                if(c.getResponseCode()/100!=2) throw new Rejected(c.getResponseCode());
                try(InputStream in=c.getInputStream()){
                    byte[] data=in.readNBytes(1_000_001);
                    if(data.length>1_000_000)throw new IOException("Response too large");
                    Object text=new JSONObject(new String(data,StandardCharsets.UTF_8)).get("text");
                    if(!(text instanceof String))throw new IOException("Invalid transcript");
                    return (String)text;
                }
            } finally { c.disconnect(); }
        };
    }
    static final class Rejected extends IOException {
        final int status;
        Rejected(int status){super("Agent HTTP "+status);this.status=status;}
    }

    // Never expose server bodies, credentials, or exception messages in saved errors.
    static String processingIssue(Exception failure,String step){
        String provider="transcription".equals(step)?"transcription":"summary";
        if(failure instanceof Rejected rejected){
            if(rejected.status==401 || rejected.status==403) return "The "+provider+" provider refused access. Check its key and settings, then retry.";
            if(rejected.status==404 || rejected.status==410) return "The "+provider+" provider could not find the requested service. Check its address and model, then retry.";
            if(rejected.status==429 || rejected.status>=500) return "The "+provider+" provider is temporarily unavailable. Try again later.";
            return "The "+provider+" provider rejected the request. Check its settings, then retry.";
        }
        if(failure instanceof java.net.SocketTimeoutException) return "The "+provider+" provider did not respond in time. Check the connection and retry.";
        if(failure instanceof javax.net.ssl.SSLException) return "A secure connection to the "+provider+" provider failed. Check its address and certificate, then retry.";
        if(failure instanceof java.io.IOException) return "The app could not communicate with the "+provider+" provider or read its response. Check the connection and retry.";
        return "The "+provider+" attempt could not be completed. Check the provider settings and retry.";
    }

    static String deliveryIssue(Exception failure,boolean offline){
        if(offline)return "Your phone is offline. Reconnect to the internet.";
        if(failure instanceof Rejected rejected){
            return switch(rejected.status){
                case 401,403 -> "The agent refused access. Check the key and its permissions.";
                case 404,410 -> "The agent could not find this destination. Check its address.";
                case 429 -> "The agent is receiving too many requests. Try again later.";
                default -> rejected.status>=500?"The agent is temporarily unavailable. Try again later.":
                    "The agent declined the transcript. Check the destination settings.";
            };
        }
        if(failure instanceof javax.net.ssl.SSLException)return "The phone could not establish a secure connection to the agent. Check the destination address and certificate.";
        if(failure instanceof java.net.UnknownHostException || failure instanceof java.net.ConnectException)
            return "The phone could not reach the agent. Check the connection and destination address.";
        if(failure instanceof java.net.SocketTimeoutException)return "The agent did not respond in time.";
        if("Unsupported destination".equals(failure.getMessage()))return "This destination is no longer supported. Choose Fix destination and select a connected agent.";
        if("Muse pairing changed".equals(failure.getMessage()))return "The saved Muse pairing has changed. Verify your Muse connection and update this recording’s destination.";
        return "The app did not receive a valid delivery confirmation. Check the agent before trying again.";
    }

    static void send(JSONObject config,Recording r,String transcript,String context) throws Exception {
        String id=AgentApi.recordingId(r);
        JSONObject body=new JSONObject().put("version",1).put("recording_id",id).put("created_at",r.createdIso)
            .put("duration_seconds",r.durationSeconds).put("location",r.location).put("transcript",transcript);
        String instructions=config.optString("agentInstructions");
        if(!instructions.isBlank()) body.put("agent_instructions",instructions);
        if(!context.isBlank()) body.put("recording_context",context);
        post(config,body);
    }

    static void testAgent(String kind,String url,String token) throws Exception {
        String id=UUID.randomUUID().toString().replace("-","")+UUID.randomUUID().toString().replace("-","");
        JSONObject config=new JSONObject().put("agent",kind).put("agentUrl",url).put("agentToken",token);
        JSONObject sample=new JSONObject().put("version",1).put("recording_id",id)
            .put("created_at",java.time.Instant.now().toString()).put("duration_seconds",0)
            .put("transcript","Open Pocket connection test. Please acknowledge receipt.")
            .put("agent_instructions","This is a setup check. Skip creating notes or tasks.");
        post(config,sample);
    }

    private static void post(JSONObject config,JSONObject body) throws Exception {
        String kind=config.getString("agent");
        boolean hermes="Hermes".equals(kind);
        if (!hermes && !"Grok Bot".equals(kind) && !"Generic webhook".equals(kind))
            throw new IOException("Unsupported destination");
        String token=config.optString("agentToken");
        HttpURLConnection c=open(config.getString("agentUrl"),hermes?"":token);
        try {
            String id=body.getString("recording_id");
            c.setRequestProperty("Idempotency-Key",id);
            c.setRequestProperty("Content-Type","application/json");
            byte[] payload=body.toString().getBytes(StandardCharsets.UTF_8);
            if(hermes){
                javax.crypto.Mac mac=javax.crypto.Mac.getInstance("HmacSHA256");
                mac.init(new javax.crypto.spec.SecretKeySpec(token.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
                StringBuilder signature=new StringBuilder("sha256=");
                for(byte b:mac.doFinal(payload))signature.append(String.format(java.util.Locale.ROOT,"%02x",b & 255));
                c.setRequestProperty("X-Hub-Signature-256",signature.toString());
                c.setRequestProperty("X-GitHub-Delivery",id);
                c.setRequestProperty("X-GitHub-Event","recording.transcribed");
            }
            try(OutputStream out=c.getOutputStream()){out.write(payload);}
            int status=c.getResponseCode();
            boolean accepted=kind.equals("Grok Bot")?status==200:status/100==2;
            if(!accepted)throw new Rejected(status);
            if(hermes){
                try(InputStream in=c.getInputStream()){
                    byte[] raw=in.readNBytes(8193);
                    if(raw.length>8192)throw new IOException("Unexpected receipt");
                    JSONObject receipt=new JSONObject(new String(raw,StandardCharsets.UTF_8));
                    String state=receipt.optString("status");
                    boolean posted=id.equals(receipt.optString("delivery_id")) && ("accepted".equals(state) || "duplicate".equals(state));
                    if(!posted)throw new IOException("Delivery unconfirmed");
                }
            }
        } finally {c.disconnect();}
    }
}
