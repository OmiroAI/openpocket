package ai.omiro.openpocket;

import java.nio.*;
import java.io.*;

record UploadAudio(String extension,String mime,byte[] bytes) {
    static UploadAudio saved(String format,String path,int index,float[] samples,int count) throws IOException {
        if("mp3".equals(format) && index==0 && path.endsWith(".mp3")){
            try(InputStream in=new FileInputStream(path)){
                byte[] file=in.readNBytes(44+count*2);
                if(file.length<44+count*2 && completeMp3(file,count))
                    return new UploadAudio("mp3","audio/mpeg",file);
            }
        }
        return encode(samples,count,"flac".equals(format) || "mp3".equals(format));
    }

    // Only reuse a whole untagged MPEG-2 Layer III mono stream at 16 kHz.
    // Never slice across the bit reservoir or include trailing file data.
    private static boolean completeMp3(byte[] file,int count){
        int[] kbps={0,8,16,24,32,40,48,56,64,80,96,112,128,144,160,0};
        int pos=0;
        while(pos<file.length){
            if(file.length-pos<4 || file[pos]!=-1 || (file[pos+1]&254)!=0xf2 ||
                (file[pos+2]&12)!=8 || (file[pos+3]&192)!=192)return false;
            int rate=kbps[(file[pos+2]&255)>>4];
            if(rate==0)return false;
            pos+=72000*rate/16000+((file[pos+2]>>1)&1);
            count-=576;
        }
        return pos==file.length && count==0;
    }

    static UploadAudio encode(float[] samples,int count,boolean flac){
        if(flac && count>0){
            byte[] compressed=Flac.encode(samples,count);
            if(compressed.length<44+2*count)return new UploadAudio("flac","audio/flac",compressed);
        }
        ByteBuffer wav=ByteBuffer.allocate(44+count*2).order(ByteOrder.LITTLE_ENDIAN);
        wav.putInt(0x46464952).putInt(36+count*2).putInt(0x45564157).putInt(0x20746d66).putInt(16)
           .putShort((short)1).putShort((short)1).putInt(16000).putInt(32000).putShort((short)2).putShort((short)16)
           .putInt(0x61746164).putInt(count*2);
        for(int i=0;i<count;i++) wav.putShort((short)(samples[i]*32767));
        return new UploadAudio("wav","audio/wav",wav.array());
    }
}
