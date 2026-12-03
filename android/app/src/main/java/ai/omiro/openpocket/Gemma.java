package ai.omiro.openpocket;

import android.content.Context;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.function.IntConsumer;
import org.json.JSONArray;

final class Gemma implements AutoCloseable {
    static final String NAME="Gemma 3 · on this phone";
    static final String ID="gemma-3-1b-it-q4-k-m";
    static final long BYTES=806058240L;
    private static final String URL="https://huggingface.co/ggml-org/gemma-3-1b-it-GGUF/resolve/f9c28bcd85737ffc5aef028638d3341d49869c27/gemma-3-1b-it-Q4_K_M.gguf";
    private static final String SHA256="8ccc5cd1f1b3602548715ae25a66ed73fd5dc68a210412eea643eb20eb75a135";
    private final long handle;

    static boolean downloaded(Context app){return new File(app.getFilesDir(),ID+".bin").length()==BYTES;}

    static File model(Context app,IntConsumer progress)throws Exception{
        return ModelFile.verified(app,ID,new URL(URL),BYTES,SHA256,progress);
    }
    Gemma(File model)throws IOException{
        System.loadLibrary("pocket_gemma");
        handle=open(model.getAbsolutePath());
        if(handle==0)throw new IOException("Could not load Gemma");
    }
    String summarize(JSONArray messages,boolean overview)throws Exception{
        // Gemma 3 folds system instructions into the first user turn.
        StringBuilder prompt=new StringBuilder();
        String system=messages.getJSONObject(0).getString("content");
        for(int i=1;i<messages.length();i++){
            var message=messages.getJSONObject(i);
            String role=message.getString("role").equals("assistant")?"model":"user";
            prompt.append("<start_of_turn>").append(role).append('\n');
            if(i==1)prompt.append(system).append("\n\n");
            String quoted=message.getString("content").replace("<","＜");
            prompt.append(quoted).append("<end_of_turn>\n");
        }
        prompt.append("<start_of_turn>model\n");
        byte[] result=generate(handle,prompt.toString().getBytes(StandardCharsets.UTF_8),overview);
        if(result==null)throw new IOException("Gemma inference failed");
        return new String(result,StandardCharsets.UTF_8).trim();
    }
    public void close(){closeModel(handle);}
    private static native long open(String path);
    private static native byte[] generate(long model,byte[] prompt,boolean overview);
    private static native void closeModel(long model);
}
