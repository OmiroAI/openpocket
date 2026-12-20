package ai.omiro.openpocket;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** Fixed-block mono FLAC (RFC 9639). Quantize exactly like the WAV uploader. */
final class Flac {
    private static final int BLOCK=4096;
    private static final int[] CRC16=new int[256];
    static {
        for(int i=0;i<256;i++)CRC16[i]=crc(i,0x8005,16);
    }

    private static int crc(int value,int polynomial,int width){
        int v=value<<(width-8);
        for(int i=0;i<8;i++)v=(v<<1)^((v & (1<<(width-1)))!=0?polynomial:0);
        return v & ((1<<width)-1);
    }

    static byte[] encode(float[] samples,int count){
        // STREAMINFO, unspecified frame sizes and MD5. Verbatim bounds each frame.
        ByteBuffer out=ByteBuffer.allocate(42+count*2+16*((count+BLOCK-1)/BLOCK));
        out.putInt(0x664c6143).putInt(0x80000022).putShort((short)BLOCK).putShort((short)BLOCK);
        out.position(18);
        out.putLong((16000L<<44)|(15L<<36)|count);
        out.position(42);
        int[] residual=new int[BLOCK];
        for(int offset=0;offset<count;offset+=BLOCK){
            int n=Math.min(BLOCK,count-offset);
            int start=out.position();
            out.putShort((short)0xfff8).put((byte)0x70).put((byte)0x08);
            int frame=offset/BLOCK; // At most 704 frames for 180 seconds.
            if(frame<128)out.put((byte)frame);
            else out.put((byte)(0xc0|(frame>>6))).put((byte)(0x80|(frame&63)));
            out.putShort((short)(n-1));
            int header=0;
            for(int i=start;i<out.position();i++)header=crc(header^(out.get(i)&255),7,8);
            out.put((byte)header);
            subframe(out,samples,offset,n,residual);
            int checksum=0;
            for(int i=start;i<out.position();i++)
                checksum=(checksum<<8)^CRC16[((checksum>>8)^out.get(i))&255];
            out.putShort((short)checksum);
        }
        return Arrays.copyOf(out.array(),out.position());
    }

    private static void subframe(ByteBuffer out,float[] samples,int offset,int n,int[] residual){
        short first=(short)(samples[offset]*32767);
        int previous=first,sum=0;
        for(int i=1;i<n;i++){
            int value=(short)(samples[offset+i]*32767);
            int delta=value-previous;
            previous=value;
            residual[i]=(delta<<1)^(delta>>31);
            sum+=residual[i];
        }
        if(sum==0){
            out.put((byte)0).putShort(first);
            return;
        }
        // First-order predictor, one Rice partition. Use raw PCM for noisy blocks.
        int k=Math.min(14,31-Integer.numberOfLeadingZeros(1+sum/(n-1)));
        int bits=16+10+(k+1)*(n-1);
        for(int i=1;i<n;i++)bits+=residual[i]>>k;
        if(bits>=16*n){
            out.put((byte)2);
            for(int i=0;i<n;i++)out.putShort((short)(samples[offset+i]*32767));
            return;
        }
        out.put((byte)0x12).putShort(first);
        int buffer=k,used=10;
        for(int i=1;i<n;i++){
            int zeros=residual[i]>>k;
            while(used+zeros>=8){
                if(used>=8){
                    used-=8;
                    out.put((byte)(buffer>>used));
                }else{
                    out.put((byte)(buffer<<(8-used)));
                    zeros-=8-used;
                    used=buffer=0;
                }
            }
            buffer=(buffer<<(zeros+k+1))|(1<<k)|(residual[i]&((1<<k)-1));
            used+=zeros+k+1;
        }
        while(used>=8){used-=8;out.put((byte)(buffer>>used));}
        if(used>0)out.put((byte)(buffer<<(8-used)));
    }
}
