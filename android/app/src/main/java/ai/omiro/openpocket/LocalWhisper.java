package ai.omiro.openpocket;

import ai.omiro.openpocket.core.Transcriber;
import java.io.*;
import android.content.Context;
import java.nio.charset.StandardCharsets;

final class LocalWhisper implements Transcriber {
    static synchronized File model(Context context,String name,java.util.function.IntConsumer progress) throws Exception {
        WhisperModels.Variant variant = WhisperModels.load(context).require(name);
        return ModelFile.verified(context,variant.id,variant.url,variant.bytes,variant.sha256,progress);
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
