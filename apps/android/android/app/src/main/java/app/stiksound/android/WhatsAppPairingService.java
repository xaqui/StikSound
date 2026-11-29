package app.stiksound.android;

import android.app.Service;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

public final class WhatsAppPairingService extends Service {
    private static final String CHANNEL = "whatsapp_pairing";
    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel(CHANNEL, "Vinculación de WhatsApp", NotificationManager.IMPORTANCE_LOW));
        Notification notification = new Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Vinculando WhatsApp")
            .setContentText("Puedes abrir WhatsApp e introducir el código.")
            .setOngoing(true).build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(781, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE);
        } else {
            startForeground(781, notification);
        }
        return START_NOT_STICKY;
    }
    @Override public void onTimeout(int startId) {
        StikSoundWhatsAppPlugin.abortPairing();
        stopSelf();
    }
}
