package ai.omiro.openpocket;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.MediaRecorder;
import android.view.View;

/** Scrolling envelope of peak microphone levels from the active recorder. */
final class MicWaveform extends View {
    private final java.util.function.IntSupplier amplitude;
    private final float[] levels=new float[56];
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean paused;
    private int next;

    MicWaveform(Context context,MediaRecorder recorder,int color){
        this(context,recorder::getMaxAmplitude,color);
    }
    MicWaveform(Context context,java.util.function.IntSupplier amplitude,int color){
        super(context);
        this.amplitude=amplitude;
        paint.setColor(color);
        paint.setStrokeCap(Paint.Cap.ROUND);
        setContentDescription("Live microphone level");
    }

    void paused(boolean value){
        paused=value;
        setAlpha(value?0.45f:1f);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        if(!paused){
            try {
                double peak=amplitude.getAsInt()/32767.0;
                levels[next]=(float)Math.sqrt(Math.min(1,Math.max(0,peak)));
                next=(next+1)%levels.length;
            } catch(IllegalStateException released){return;}
        }
        float step=getWidth()/(float)levels.length;
        paint.setStrokeWidth(Math.max(1,step*0.42f));
        float center=getHeight()/2f;
        for(int i=0;i<levels.length;i++){
            float half=Math.max(0.5f,levels[(next+i)%levels.length]*(center-paint.getStrokeWidth()));
            float x=(i+0.5f)*step;
            canvas.drawLine(x,center-half,x,center+half,paint);
        }
        if(!paused)postInvalidateDelayed(75);
    }
}
