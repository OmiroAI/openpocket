package ai.omiro.openpocket;

import android.media.*;
import java.io.IOException;
import java.nio.*;

/** Decode incrementally. Keep the resampling clock across codec buffers. */
final class AudioChunks {
    static final int CHUNK_SECONDS=30;
    interface Consumer { void accept(int index,float[] samples,int count) throws Exception; }
    static void read(String path, int seconds, Consumer sink) throws Exception {
        if(path.endsWith(".pcm")) {
            ai.omiro.openpocket.core.PcmChunks.read(path,16000*seconds,0,true,sink::accept);
            return;
        }
        if(path.endsWith(".wav")) {
            try(java.io.RandomAccessFile wav=new java.io.RandomAccessFile(path,"r")) {
                byte[] header=new byte[44];wav.readFully(header);
                java.nio.ByteBuffer h=java.nio.ByteBuffer.wrap(header).order(java.nio.ByteOrder.LITTLE_ENDIAN);
                if(h.getInt(0)==0x46464952 && h.getInt(8)==0x45564157 && h.getInt(12)==0x20746d66 && h.getInt(16)==16 &&
                    h.getShort(20)==1 && h.getShort(22)==1 && h.getInt(24)==16000 && h.getShort(34)==16 && h.getInt(36)==0x61746164 &&
                    Integer.toUnsignedLong(h.getInt(40))==wav.length()-44) {
                    ai.omiro.openpocket.core.PcmChunks.read(path,16000*seconds,0,true,44,sink::accept);
                    return;
                }
            }
        }
        MediaExtractor source=new MediaExtractor();
        MediaCodec codec=null;
        try {
            source.setDataSource(path);
            MediaFormat format=null;
            for(int i=0;i<source.getTrackCount();i++){
                MediaFormat f=source.getTrackFormat(i);
                if(f.getString(MediaFormat.KEY_MIME).startsWith("audio/")){
                    format=f; source.selectTrack(i); break;
                }
            }
            if(format==null) throw new IOException("Missing audio track");
            codec=MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format,null,null,0); codec.start();
            int rate=format.getInteger(MediaFormat.KEY_SAMPLE_RATE), channels=format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            int used=0,chunk=0,phase=0;
            float[] samples=new float[16000*seconds];
            boolean ended=false;
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            while(true){
                if(Thread.currentThread().isInterrupted()) throw new InterruptedException();
                int input=ended?-1:codec.dequeueInputBuffer(10000);
                if(input>=0){
                    int size=source.readSampleData(codec.getInputBuffer(input),0);
                    ended=size<0;
                    codec.queueInputBuffer(input,0,Math.max(size,0),ended?0:source.getSampleTime(),ended?MediaCodec.BUFFER_FLAG_END_OF_STREAM:0);
                    if(!ended) source.advance();
                }
                int output=codec.dequeueOutputBuffer(info,10000);
                if(output==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                    MediaFormat f=codec.getOutputFormat();
                    rate=f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    channels=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    if(f.getInteger(MediaFormat.KEY_PCM_ENCODING,AudioFormat.ENCODING_PCM_16BIT)!=AudioFormat.ENCODING_PCM_16BIT)
                        throw new IOException("Unsupported PCM encoding");
                }
                if(output<0) continue;
                ByteBuffer buffer=codec.getOutputBuffer(output).order(ByteOrder.nativeOrder());
                buffer.position(info.offset); buffer.limit(info.offset+info.size);
                while(buffer.remaining()>=2*channels){
                    float sum=0;
                    for(int c=0;c<channels;c++) sum+=buffer.getShort();
                    phase+=16000;
                    while(phase>=rate){
                        phase-=rate;
                        samples[used++]=sum/(32768f*channels);
                        if(used==samples.length){sink.accept(chunk++,samples,used);used=0;}
                    }
                }
                codec.releaseOutputBuffer(output,false);
                if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0) break;
            }
            if(used>0) sink.accept(chunk,samples,used);
        } finally {if(codec!=null)codec.release();source.release();}
    }
}
