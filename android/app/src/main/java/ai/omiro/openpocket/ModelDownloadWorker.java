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
            LocalWhisper.model(getApplicationContext().getFilesDir(),getInputData().getString("model"),
                percent->setProgressAsync(new Data.Builder().putInt("percent",percent).build()));
            return Result.success();
        }catch(Exception error){return getRunAttemptCount()<4?Result.retry():Result.failure();}
    }
}
