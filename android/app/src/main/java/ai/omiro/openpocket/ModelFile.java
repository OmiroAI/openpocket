package ai.omiro.openpocket;

import android.content.Context;
import java.io.*;
import java.net.URL;
import java.util.function.IntConsumer;

final class ModelFile {
    private static final java.util.concurrent.ConcurrentMap<String,Object> locks = new java.util.concurrent.ConcurrentHashMap<>();

    static File verified(Context context,String id,URL url,long bytes,String hash,IntConsumer progress)throws Exception{
        synchronized(locks.computeIfAbsent(id, key -> new Object())){
            return verifyOrDownload(context,id,url,bytes,hash,progress);
        }
    }

    private static File verifyOrDownload(Context context,String id,URL url,long bytes,String hash,IntConsumer progress)throws Exception{
        File directory = context.getFilesDir();
        File model = new File(directory, id + ".bin");
        var verified = context.getSharedPreferences("verified_models", Context.MODE_PRIVATE);
        String marker = hash + ":" + model.lastModified();
        if (model.length() == bytes && (marker.equals(verified.getString(id,null)) ||
                hash.equals(AgentApi.digest(model)))) {
            verified.edit().putString(id, marker).apply();
            return model;
        }
        File part = new File(directory, id + ".part");
        var connection = url.openConnection();
        connection.setConnectTimeout(30000);
        connection.setReadTimeout(60000);
        try {
            try (var in=connection.getInputStream(); var out=new FileOutputStream(part)) {
                byte[] buffer=new byte[65536];
                long count=0;int previous=-1;
                for(int n;(n=in.read(buffer))!=-1;) {
                    if ((count+=n)>bytes) throw new IOException("Invalid model size");
                    out.write(buffer,0,n);
                    int step=(int)(10*count/bytes);
                    if(step!=previous){progress.accept(step*10);previous=step;}
                }
            }
            if(part.length()!=bytes || !hash.equals(AgentApi.digest(part)) || !part.renameTo(model))
                throw new IOException("Model verification failed");
            verified.edit().putString(id, hash + ":" + model.lastModified()).apply();
            return model;
        } finally { part.delete(); }
    }
}
