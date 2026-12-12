package ai.omiro.openpocket;

import android.content.Context;
import androidx.work.*;

public final class ModelDownloadWorker extends Worker {
    public ModelDownloadWorker(Context context,WorkerParameters params){super(context,params);}
    static void enqueue(Context context,String model){
        var work=new OneTimeWorkRequest.Builder(ModelDownloadWorker.class)
            .setInputData(new Data.Builder().putString("model",model).build())
            .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build();
        WorkManager.getInstance(context).enqueueUniqueWork("download:"+model,ExistingWorkPolicy.KEEP,work);
    }
    @Override public Result doWork(){
        try{
            String model=getInputData().getString("model");
            java.util.function.IntConsumer progress=percent->setProgressAsync(new Data.Builder().putInt("percent",percent).build());
            if(Gemma.ID.equals(model))Gemma.model(getApplicationContext(),progress);
            else if(LocalSenseVoice.ID.equals(model))LocalSenseVoice.download(getApplicationContext(),progress);
            else LocalWhisper.model(getApplicationContext(),model,progress);
            return Result.success();
        }catch(Exception error){return getRunAttemptCount()<4?Result.retry():Result.failure();}
    }
}
