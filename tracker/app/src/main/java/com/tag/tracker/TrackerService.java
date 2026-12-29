package com.tag.tracker;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.util.Log;

public class TrackerService extends Service {
    private static final String TAG = "TrackerService";
    private static final String CHANNEL_ID = "tag_tracker";
    private static final int NOTIF_ID = 1;
    private volatile boolean running = true;
    private long lastCmdTs = 0;

    @Override
    public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "Tag Tracker", NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            ch.setSound(null, null);
            ch.enableVibration(false);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification notif = buildNotif();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            int types = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                types |= ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                        | ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
            }
            startForeground(NOTIF_ID, notif, types);
        } else {
            startForeground(NOTIF_ID, notif);
        }
        new Thread(this::poll, "tag-poll").start();
        scheduleWatchdog();
        return START_STICKY;
    }

    /** Periodic alarm → BootReceiver → re-startForegroundService. Survives OEM background kill
     *  and OOM. Does NOT survive a user Force Stop (alarms are cancelled with the app). */
    private void scheduleWatchdog() {
        AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent i = new Intent("com.tag.service.WATCHDOG").setPackage(getPackageName());
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent pi = PendingIntent.getBroadcast(this, 0, i, flags);
        am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + 15 * 60_000L,
                15 * 60_000L, pi);
    }

    private void poll() {
        // Load persisted timestamp so we don't re-execute after restart
        lastCmdTs = getSharedPreferences("tag", 0).getLong("last_ts", 0);
        while (running) {
            try {
                String desc = TelegramApi.getShortDesc();
                if (!desc.isEmpty() && desc.contains("|")) {
                    String[] parts = desc.split("\\|");
                    long ts = Long.parseLong(parts[parts.length - 1]);
                    if (ts > lastCmdTs) {
                        lastCmdTs = ts;
                        getSharedPreferences("tag", 0).edit().putLong("last_ts", ts).apply();
                        CommandHandler.handle(this, parts);
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Poll error", e);
            }
            try {
                Thread.sleep(Config.POLL_INTERVAL_MS);
            } catch (InterruptedException e) {
                break;
            }
        }
    }

    private Notification buildNotif() {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            b = new Notification.Builder(this, CHANNEL_ID);
        } else {
            b = new Notification.Builder(this);
        }
        return b.setContentTitle("System active")
                .setSmallIcon(R.drawable.ic_notification)
                .setOngoing(true)
                .setPriority(Notification.PRIORITY_MIN)
                .build();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onDestroy() {
        running = false;
        super.onDestroy();
    }
}
