package ai.omiro.openpocket;

import android.media.*;
import java.io.*;
import org.json.JSONObject;
import ai.omiro.openpocket.core.*;

/** Capture never waits for inference or network I/O. Only this session's PCM writer owns audio. */
final class LivePhoneCapture {
    final File pcm;
    final String profile;
    private final android.content.Context app;
    private final AudioRecord recorder;
    private final Thread writer,processor;
    volatile boolean paused,finished,discard;
    volatile int amplitude;
    boolean remote(){return !config.optBoolean("local");}
    private volatile Exception captureError;
    private int chunks;
    private String text="",ends="";
    private final int seconds;
    private final JSONObject config;
    LivePhoneCapture(android.content.Context app,File dir,String profile) throws Exception {
        this.app=app;this.profile=profile;
        config=new JSONObject(new SecureStore(app).get("processing:"+profile));
        seconds=ProcessingWorker.uploadSeconds(config);
        pcm=File.createTempFile("phone-", ".pcm",dir);
        int size=Math.max(8192,AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT));
        recorder=new AudioRecord(MediaRecorder.AudioSource.MIC,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,size);
        if(recorder.getState()!=AudioRecord.STATE_INITIALIZED){recorder.release();pcm.delete();throw new IOException("Microphone unavailable");}
        try{recorder.startRecording();}catch(RuntimeException e){recorder.release();pcm.delete();throw e;}
        writer=new Thread(()->{
            try(FileOutputStream out=new FileOutputStream(pcm)){
                byte[] buffer=new byte[size];
                while(!finished){
                    int n=recorder.read(buffer,0,buffer.length);
                    if(n<0){if(!finished)throw new IOException("Microphone read failed");break;}
                    if(!paused){
                        int peak=0;
                        for(int i=0;i+1<n;i+=2)peak=Math.max(peak,Math.abs((short)((buffer[i]&255)|(buffer[i+1]<<8))));
                        amplitude=peak;
                        out.write(buffer,0,n);
                    }
                }
            }catch(Exception e){captureError=e;}
            finally{recorder.release();}
        },"phone-pcm");
        processor=new Thread(()->{
            while(!finished && !discard){
                try{process(false);}catch(Exception ignored){/* Retry from the last committed chunk. */}
                try{Thread.sleep(1000);}catch(InterruptedException stop){return;}
            }
        },"phone-transcription");
        writer.start();processor.start();
    }
    private void process(boolean tail) throws Exception {
        if(new AppSettings(app).transcriptionPaused() || discard)return;
        long samples=pcm.length()/2;
        if(samples<=(long)chunks*seconds*16000 || (!tail && samples/(seconds*16000)<=chunks))return;
        synchronized(ProcessingWorker.MODEL_SLOT){
            try(Transcriber provider=ProcessingWorker.transcriber(app,config,p->{})){
                var pipeline=new TranscriptPipeline(provider,chunks,(index,words,count)->{
                    if(discard)throw new InterruptedException();
                    text=(text+" "+words).trim();
                    ends+=(chunks==0?seconds+";":",")+text.codePointCount(0,text.length())+":"+((long)index*seconds*16000+count);
                    chunks++;
                },()->discard,seconds);
                PcmChunks.read(pcm.getPath(),seconds*16000,chunks,tail,(i,s,n)->{
                    if(new AppSettings(app).transcriptionPaused())throw new InterruptedException();
                    pipeline.accept(i,s,n);
                });
            }
        }
    }
    void finish(boolean remove,Store store,long started) throws Exception {
        discard=remove;finished=true;
        try{recorder.stop();}catch(IllegalStateException stopped){/* The writer may already have released a failed microphone. */}
        writer.join();processor.join();
        if(remove){pcm.delete();return;}
        // A failed provider leaves the committed prefix for the ordinary durable queue.
        if(captureError==null)try{process(true);}catch(Exception ignored){}
        File wav=new File(pcm.getParentFile(),pcm.getName().replace(".pcm",".wav"));
        long bytes=pcm.length();
        try(DataOutputStream out=new DataOutputStream(new FileOutputStream(wav));InputStream in=new FileInputStream(pcm)){
            out.writeBytes("RIFF");le(out,bytes+36,4);out.writeBytes("WAVEfmt ");le(out,16,4);le(out,1,2);le(out,1,2);
            le(out,16000,4);le(out,32000,4);le(out,2,2);le(out,16,2);out.writeBytes("data");le(out,bytes,4);in.transferTo(out);
        }
        store.savePhone(wav,started,bytes/32000,null,true,profile,chunks,text,ends);
        pcm.delete();
    }
    private static void le(DataOutputStream out,long n,int bytes)throws IOException{for(int i=0;i<bytes;i++)out.write((int)(n>>(8*i))&255);}
}
