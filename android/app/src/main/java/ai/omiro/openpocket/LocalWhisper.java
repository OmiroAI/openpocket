package ai.omiro.openpocket;

import ai.omiro.openpocket.core.Transcriber;
import java.io.*;
import android.content.Context;
import java.nio.charset.StandardCharsets;

final class LocalWhisper implements Transcriber {
    static synchronized File model(Context context,String name,java.util.function.IntConsumer progress) throws Exception {
        WhisperModels.Variant variant = WhisperModels.load(context).require(name);
        File directory = context.getFilesDir();
        File model = new File(directory, variant.id + ".bin");
        var verified = context.getSharedPreferences("verified_models", Context.MODE_PRIVATE);
        String marker = variant.sha256 + ":" + model.lastModified();
        if (model.length() == variant.bytes && (marker.equals(verified.getString(variant.id,null)) ||
                variant.sha256.equals(AgentApi.digest(model)))) {
            verified.edit().putString(variant.id, marker).apply();
            return model;
        }
        File part = new File(directory, variant.id + ".part");
        var connection = variant.url.openConnection();
        connection.setConnectTimeout(30000);
        connection.setReadTimeout(60000);
        try {
            try (var in=connection.getInputStream(); var out=new FileOutputStream(part)) {
                byte[] buffer=new byte[65536];
                long count=0;int previous=-1;
                for(int n;(n=in.read(buffer))!=-1;) {
                    if ((count+=n)>variant.bytes) throw new IOException("Invalid model size");
                    out.write(buffer,0,n);
                    int step=(int)(10*count/variant.bytes);
                    if(step!=previous){progress.accept(step*10);previous=step;}
                }
            }
            if(part.length()!=variant.bytes || !variant.sha256.equals(AgentApi.digest(part)) || !part.renameTo(model))
                throw new IOException("Model verification failed");
            verified.edit().putString(variant.id, variant.sha256 + ":" + model.lastModified()).apply();
            return model;
        } finally { part.delete(); }
    }
    private final long handle;
    private final byte[] prompt;
    LocalWhisper(Context context,String name,boolean gpu,String phrases,java.util.function.IntConsumer progress) throws Exception {
        System.loadLibrary("pocket_whisper");
        prompt = phrases.getBytes(StandardCharsets.UTF_8);
        handle=open(model(context,name,progress).getAbsolutePath(), gpu);
        if(handle==0) throw new IOException("Could not load model");
    }
    public String transcribe(float[] samples,int length) throws Exception {
        byte[] result=decode(handle,samples,length,prompt);
        if(result==null) throw new IOException("Local inference failed");
        return new String(result,StandardCharsets.UTF_8).trim();
    }
    public void close(){close(handle);}
    private static native long open(String path,boolean gpu);
    private static native byte[] decode(long handle,float[] samples,int length,byte[] prompt);
    private static native void close(long handle);
}
