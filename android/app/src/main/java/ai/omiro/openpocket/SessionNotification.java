package ai.omiro.openpocket;

import android.app.*;
import android.content.*;

final class SessionNotification {
    static Notification.Builder create(Service service,String channel,String title){
        NotificationManager manager=service.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(channel,channel.equals("phone-recording")?"Phone recording":"Pocket downloads",NotificationManager.IMPORTANCE_LOW));
        Intent open=new Intent(service,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return new Notification.Builder(service,channel).setContentTitle(title).setOnlyAlertOnce(true)
            .setSmallIcon(R.drawable.ic_recordings).setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(service,0,open,PendingIntent.FLAG_IMMUTABLE));
    }
    static Notification.Action action(Service service,String command,String label){
        Intent intent=new Intent(service,service.getClass()).setAction(command);
        return new Notification.Action.Builder(null,label,PendingIntent.getService(service,0,intent,PendingIntent.FLAG_IMMUTABLE)).build();
    }
}
