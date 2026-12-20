package ai.omiro.openpocket.core;

import java.io.EOFException;
import java.io.RandomAccessFile;

/** Read a snapshot of mono 16 kHz, signed little-endian PCM without blocking its writer. */
public final class PcmChunks {
    public interface Consumer { void accept(int index,float[] samples,int count) throws Exception; }
    private PcmChunks() {}

    public static void read(String path,int chunkSamples,int first,boolean finished,Consumer sink) throws Exception {
        read(path,chunkSamples,first,finished,0,sink);
    }
    public static void read(String path,int chunkSamples,int first,boolean finished,int offset,Consumer sink) throws Exception {
        if(chunkSamples<=0 || first<0)throw new IllegalArgumentException();
        try(RandomAccessFile input=new RandomAccessFile(path,"r")) {
            long bytes=input.length()-offset;
            if(bytes<0)throw new EOFException("Missing PCM header");
            if(finished && (bytes & 1)!=0)throw new EOFException("Incomplete PCM sample");
            long samples=bytes/2;
            long complete=samples/chunkSamples;
            long limit=finished && samples%chunkSamples!=0 ? complete+1 : complete;
            if(limit>Integer.MAX_VALUE)throw new java.io.IOException("Too many audio chunks");
            input.seek(offset+(long)first*chunkSamples*2);
            for(int index=first;index<limit;index++) {
                int count=(int)Math.min(chunkSamples,samples-(long)index*chunkSamples);
                float[] pcm=new float[count];
                byte[] bytesIn=new byte[count*2];
                input.readFully(bytesIn);
                for(int i=0;i<count;i++)pcm[i]=(short)((bytesIn[2*i]&255) | bytesIn[2*i+1]<<8)/32768f;
                sink.accept(index,pcm,count);
            }
        }
    }
}
