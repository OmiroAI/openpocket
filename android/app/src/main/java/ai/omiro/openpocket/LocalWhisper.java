package ai.omiro.openpocket;

import ai.omiro.openpocket.core.Transcriber;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;

final class LocalWhisper implements Transcriber {
    static final String[] MODELS = {"base-q5_1","small-q5_1","large-v3-turbo-q5_0"};
    private static final String[] HASHES = {
        "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898",
        "ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb",
        "394221709cd5ad1f40c46e6031ca61bce88931e6e088c188294c6d5a55ffa7e2"};
    private static final long[] SIZES = {59707625,190085487,574041195};
    private static synchronized File model(File directory,String name,java.util.function.IntConsumer progress) throws Exception {
        int index = java.util.Arrays.asList(MODELS).indexOf(name);
        if (index < 0) throw new IOException("Unsupported model");
        File model = new File(directory, name+".bin");
        if (model.length() == SIZES[index]) return model;
        File part = new File(directory, name+".part");
        var connection = new URL("https://huggingface.co/ggerganov/whisper.cpp/resolve/5359861c739e955e79d9a303bcbc70fb988958b1/ggml-"+name+".bin").openConnection();
        connection.setConnectTimeout(30000);
        connection.setReadTimeout(60000);
        try {
            try (var in=connection.getInputStream(); var out=new FileOutputStream(part)) {
                byte[] buffer=new byte[65536];
                long count=0;int previous=-1;
                for(int n;(n=in.read(buffer))!=-1;) {
                    if ((count+=n)>SIZES[index]) throw new IOException("Invalid model size");
                    out.write(buffer,0,n);
                    int step=(int)(10*count/SIZES[index]);
                    if(step!=previous){progress.accept(step*10);previous=step;}
                }
            }
            if(part.length()!=SIZES[index] || !HASHES[index].equals(AgentApi.digest(part)) || !part.renameTo(model))
                throw new IOException("Model verification failed");
            return model;
        } finally { part.delete(); }
    }
    private final long handle;
    LocalWhisper(File directory,String name,java.util.function.IntConsumer progress) throws Exception {
        System.loadLibrary("pocket_whisper");
        handle=open(model(directory,name,progress).getAbsolutePath());
        if(handle==0) throw new IOException("Could not load model");
    }
    public String transcribe(float[] samples,int length) throws Exception {
        byte[] result=decode(handle,samples,length);
        if(result==null) throw new IOException("Local inference failed");
        return new String(result,StandardCharsets.UTF_8).trim();
    }
    public void close(){close(handle);}
    private static native long open(String path);
    private static native byte[] decode(long handle,float[] samples,int length);
    private static native void close(long handle);
}
