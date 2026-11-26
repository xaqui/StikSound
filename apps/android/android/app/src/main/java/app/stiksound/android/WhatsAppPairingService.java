package app.stiksound.android;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import com.getcapacitor.JSObject;

import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Owns the short-lived linking connection while the user enters the code in WhatsApp.
 */
public final class WhatsAppPairingService extends Service {
    private static final String CHANNEL = "whatsapp_pairing";
    private static final int NOTIFICATION_ID = 1003;
    private static Attempt active;
    private static JSObject completed;
    private final java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor();
    private final java.util.concurrent.ScheduledExecutorService watchdog = Executors.newSingleThreadScheduledExecutor();
    private Attempt attempt;

    static synchronized boolean begin(Context context, String phone, Consumer<JSObject> reply) {
        if (active != null) return false;
        active = new Attempt(phone, reply);
        completed = null;
        try {
            context.startForegroundService(new Intent(context, WhatsAppPairingService.class));
            return true;
        } catch (RuntimeException error) {
            active = null;
            throw error;
        }
    }

    static synchronized JSObject status() {
        if (active != null) {
            JSObject status = new JSObject().put("state", "pending");
            if (!active.cancelled && active.code != null) status.put("code", active.code);
            return status;
        }
        JSObject result = completed;
        completed = null;
        return result;
    }

    static synchronized void cancel() {
        completed = null;
        if (active != null) {
            active.cancelled = true;
            if (active.process != null) active.process.stop();
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        synchronized (WhatsAppPairingService.class) {
            if (attempt != null && attempt == active) return START_NOT_STICKY;
            attempt = active;
        }
        try {
            Notification notification = notification();
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
        } catch (RuntimeException error) {
            if (attempt != null) finish(attempt, failure("link-interrupted"));
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (attempt == null) {
            stopSelf(startId);
        } else {
            Attempt running = attempt;
            worker.execute(() -> {
                finish(running, pair(running));
                stopSelf(startId);
            });
        }
        return START_NOT_STICKY;
    }

    private JSObject pair(Attempt running) {
        try (var process = WhatsAppClientProcess.start(this, watchdog,
                WhatsAppClientProcess.request(this, "pair").put("phone", running.phone), 165)) {
            synchronized (WhatsAppPairingService.class) {
                running.process = process;
                if (running.cancelled) return failure("link-interrupted");
            }
            JSObject initial = process.read();
            if (!"pending".equals(initial.getString("state"))) return initial;
            Consumer<JSObject> reply;
            synchronized (WhatsAppPairingService.class) {
                if (running.cancelled) return failure("link-interrupted");
                running.code = initial.getString("code");
                reply = running.reply;
                running.reply = null;
            }
            reply.accept(initial);
            return process.read();
        } catch (Exception error) {
            return failure("link-interrupted");
        }
    }

    private static void finish(Attempt running, JSObject result) {
        Consumer<JSObject> reply;
        synchronized (WhatsAppPairingService.class) {
            if (active != running) return;
            active = null;
            reply = running.reply;
            if (reply == null && !running.cancelled) completed = result;
        }
        if (reply != null) reply.accept(result);
    }

    private static JSObject failure(String code) {
        return new JSObject().put("error", code);
    }

    private Notification notification() {
        var manager = getSystemService(NotificationManager.class);
        var channel = new NotificationChannel(CHANNEL, getString(R.string.whatsapp_pairing_channel),
            NotificationManager.IMPORTANCE_LOW);
        manager.createNotificationChannel(channel);
        var intent = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        var openApp = PendingIntent.getActivity(this, 0, intent,
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_whatsapp_pairing)
            .setContentTitle(getString(R.string.whatsapp_pairing_channel))
            .setContentText(getString(R.string.whatsapp_pairing_notification))
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build();
    }

    @Override
    public void onTimeout(int startId) {
        stopSelf(startId);
    }

    @Override
    public void onDestroy() {
        synchronized (WhatsAppPairingService.class) {
            if (active != null && active == attempt && active.process != null) active.process.stop();
        }
        worker.shutdown();
        watchdog.shutdown();
        super.onDestroy();
    }

    private static final class Attempt {
        private final String phone;
        private Consumer<JSObject> reply;
        private WhatsAppClientProcess process;
        private String code;
        private boolean cancelled;

        private Attempt(String phone, Consumer<JSObject> reply) {
            this.phone = phone;
            this.reply = reply;
        }
    }
}
