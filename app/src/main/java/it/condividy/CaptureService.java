package it.condividy;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;

public final class CaptureService extends Service {
    // Owned by the Activity and consumed on the same main looper after promotion.
    static AudioEngine owner;

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        try {
            NotificationManager manager = getSystemService(NotificationManager.class);
            manager.createNotificationChannel(new NotificationChannel(
                    "audio", "Audio condiviso", NotificationManager.IMPORTANCE_LOW));
            Notification notification = new Notification.Builder(this, "audio")
                    .setSmallIcon(android.R.drawable.ic_media_play)
                    .setContentTitle("Condividy sta condividendo l’audio sulla LAN")
                    .setOngoing(true).build();
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            if (owner == null) stopSelf(id);
            else owner.beginCapture();
        } catch (RuntimeException e) {
            if (owner != null) owner.captureFailed(e);
            stopSelf(id);
        }
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        if (owner != null && !owner.pending()) owner.stop();
        super.onDestroy();
    }
}
