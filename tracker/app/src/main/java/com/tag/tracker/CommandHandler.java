package com.tag.tracker;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.ImageFormat;
import android.hardware.camera2.*;
import android.location.*;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.util.Log;
import android.util.Size;

import java.io.*;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class CommandHandler {
    private static final String TAG = "CmdHandler";
    private static long cmdTs;
    private static MediaPlayer ringPlayer;

    public static void handle(Context ctx, String[] parts) {
        String cmd = parts[0].toLowerCase();
        cmdTs = Long.parseLong(parts[parts.length - 1]);
        try {
            switch (cmd) {
                case "loc":   doLocation(ctx); break;
                case "pic":   doPhoto(ctx, parts.length > 1 ? parts[1] : "r"); break;
                case "aud":   doAudio(ctx, parts.length > 1 ? Integer.parseInt(parts[1]) : 10); break;
                case "vid":   doVideo(ctx, parts.length > 1 ? Integer.parseInt(parts[1]) : 10); break;
                case "ring":  doRing(ctx); break;
                case "sts":   doStatus(ctx); break;
                default:      respond("ERR|unknown:" + cmd); break;
            }
        } catch (Exception e) {
            Log.e(TAG, "Command failed", e);
            try { respond("ERR|" + e.getMessage()); } catch (Exception ex) { Log.e(TAG, "respond fail", ex); }
        }
    }

    // --- Location ---
    @SuppressWarnings("MissingPermission")
    private static void doLocation(Context ctx) throws Exception {
        LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
        boolean gpsOn = lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
        boolean netOn = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
        if (!gpsOn && !netOn) {
            // Location is off: still return the last cached fix if we have one, with a "stale" flag.
            Location stale = lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER);
            if (stale == null) stale = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (stale == null) stale = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
            if (stale != null) {
                respond("LOC|" + stale.getLatitude() + "|" + stale.getLongitude()
                        + "|" + getBattery(ctx) + "|off|" + stale.getTime());
            } else {
                respond("ERR|location is off on phone");
            }
            return;
        }
        Location loc = gpsOn ? lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) : null;
        if (loc == null && netOn) loc = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
        if (loc == null) loc = lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER);
        if (loc == null) {
            // Request a fresh one with 15s timeout
            CountDownLatch latch = new CountDownLatch(1);
            Location[] result = {null};
            HandlerThread ht = new HandlerThread("loc");
            ht.start();
            LocationListener listener = l -> { result[0] = l; latch.countDown(); };
            String provider = gpsOn ? LocationManager.GPS_PROVIDER : LocationManager.NETWORK_PROVIDER;
            lm.requestSingleUpdate(provider, listener, ht.getLooper());
            latch.await(15, TimeUnit.SECONDS);
            lm.removeUpdates(listener);
            ht.quitSafely();
            loc = result[0];
        }
        if (loc != null) {
            int bat = getBattery(ctx);
            respond("LOC|" + loc.getLatitude() + "|" + loc.getLongitude() + "|" + bat);
        } else {
            respond("ERR|no location");
        }
    }

    private static void scheduleDelete(int messageId) {
        new Thread(() -> {
            try { Thread.sleep(120_000); } catch (InterruptedException ignored) {}
            TelegramApi.deleteMessage(messageId);
        }).start();
    }

    private static String splitAndSchedule(String fileAndMsg) {
        // fileAndMsg = "<file_id>|<message_id>"
        int bar = fileAndMsg.lastIndexOf('|');
        if (bar < 0) return fileAndMsg;
        try { scheduleDelete(Integer.parseInt(fileAndMsg.substring(bar + 1))); } catch (Exception ignored) {}
        return fileAndMsg; // keep both parts so controller can also delete immediately after download
    }

    // --- Photo (Camera2) ---
    @SuppressWarnings("MissingPermission")
    private static void doPhoto(Context ctx, String facing) throws Exception {
        CameraManager mgr = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
        int want = facing.equals("f")
                ? CameraCharacteristics.LENS_FACING_FRONT
                : CameraCharacteristics.LENS_FACING_BACK;
        String camId = null;
        for (String id : mgr.getCameraIdList()) {
            Integer f = mgr.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
            if (f != null && f == want) { camId = id; break; }
        }
        if (camId == null) camId = mgr.getCameraIdList()[0];

        CameraCharacteristics chars = mgr.getCameraCharacteristics(camId);
        Size[] sizes = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                .getOutputSizes(ImageFormat.JPEG);
        // Pick a reasonable size (not too large for Telegram's 10MB limit)
        Size size = sizes[Math.min(1, sizes.length - 1)];

        ImageReader reader = ImageReader.newInstance(size.getWidth(), size.getHeight(), ImageFormat.JPEG, 1);
        HandlerThread ht = new HandlerThread("cam");
        ht.start();
        Handler handler = new Handler(ht.getLooper());

        File photo = new File(ctx.getCacheDir(), "pic_" + System.currentTimeMillis() + ".jpg");
        CountDownLatch captureLatch = new CountDownLatch(1);
        CameraDevice[] cam = {null};
        CameraCaptureSession[] sess = {null};

        try {
            reader.setOnImageAvailableListener(r -> {
                try (android.media.Image img = r.acquireLatestImage()) {
                    java.nio.ByteBuffer buf = img.getPlanes()[0].getBuffer();
                    byte[] bytes = new byte[buf.remaining()];
                    buf.get(bytes);
                    try (FileOutputStream fos = new FileOutputStream(photo)) { fos.write(bytes); }
                } catch (Exception e) { Log.e(TAG, "save photo", e); }
                captureLatch.countDown();
            }, handler);

            CountDownLatch openLatch = new CountDownLatch(1);
            mgr.openCamera(camId, new CameraDevice.StateCallback() {
                public void onOpened(CameraDevice c) { synchronized (cam) { cam[0] = c; } openLatch.countDown(); }
                public void onDisconnected(CameraDevice c) { c.close(); openLatch.countDown(); }
                public void onError(CameraDevice c, int e) { c.close(); openLatch.countDown(); }
            }, handler);
            if (!openLatch.await(10, TimeUnit.SECONDS) || cam[0] == null) {
                respond("ERR|camera open failed"); return;
            }

            CountDownLatch sessLatch = new CountDownLatch(1);
            cam[0].createCaptureSession(Collections.singletonList(reader.getSurface()),
                    new CameraCaptureSession.StateCallback() {
                        public void onConfigured(CameraCaptureSession s) { sess[0] = s; sessLatch.countDown(); }
                        public void onConfigureFailed(CameraCaptureSession s) { sessLatch.countDown(); }
                    }, handler);
            if (!sessLatch.await(10, TimeUnit.SECONDS) || sess[0] == null) {
                respond("ERR|session failed"); return;
            }

            CaptureRequest.Builder b = cam[0].createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            b.addTarget(reader.getSurface());
            b.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            sess[0].capture(b.build(), null, handler);
            captureLatch.await(15, TimeUnit.SECONDS);
        } finally {
            if (sess[0] != null) try { sess[0].close(); } catch (Exception ignored) {}
            if (cam[0] != null) try { cam[0].close(); } catch (Exception ignored) {}
            try { reader.close(); } catch (Exception ignored) {}
            ht.quitSafely();
        }

        if (photo.exists() && photo.length() > 0) {
            String fileIdMsg = splitAndSchedule(TelegramApi.sendPhoto(photo));
            respond("PIC|" + fileIdMsg);
            photo.delete();
        } else {
            respond("ERR|capture failed");
        }
    }

    // --- Audio ---
    @SuppressWarnings("MissingPermission")
    private static void doAudio(Context ctx, int seconds) throws Exception {
        seconds = Math.min(seconds, 60); // cap at 60s
        File file = new File(ctx.getCacheDir(), "aud_" + System.currentTimeMillis() + ".ogg");
        MediaRecorder rec;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            rec = new MediaRecorder(ctx);
        } else {
            rec = new MediaRecorder();
        }
        rec.setAudioSource(MediaRecorder.AudioSource.MIC);
        rec.setOutputFormat(MediaRecorder.OutputFormat.OGG);
        rec.setAudioEncoder(MediaRecorder.AudioEncoder.OPUS);
        rec.setOutputFile(file.getAbsolutePath());
        rec.prepare();
        rec.start();
        Thread.sleep(seconds * 1000L);
        rec.stop();
        rec.release();

        if (file.exists() && file.length() > 0) {
            String fileIdMsg = splitAndSchedule(TelegramApi.sendVoice(file));
            respond("AUD|" + fileIdMsg);
            file.delete();
        } else {
            respond("ERR|audio failed");
        }
    }

    // --- Video ---
    @SuppressWarnings("MissingPermission")
    private static void doVideo(Context ctx, int seconds) throws Exception {
        seconds = Math.min(seconds, 30); // cap at 30s
        File file = new File(ctx.getCacheDir(), "vid_" + System.currentTimeMillis() + ".mp4");

        CameraManager mgr = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
        String camId = mgr.getCameraIdList()[0]; // rear camera

        MediaRecorder rec;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            rec = new MediaRecorder(ctx);
        } else {
            rec = new MediaRecorder();
        }
        rec.setAudioSource(MediaRecorder.AudioSource.MIC);
        rec.setVideoSource(MediaRecorder.VideoSource.SURFACE);
        rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
        rec.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
        rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
        rec.setVideoSize(1280, 720);
        rec.setVideoFrameRate(30);
        rec.setVideoEncodingBitRate(2_000_000);
        rec.setOutputFile(file.getAbsolutePath());
        rec.prepare();

        android.view.Surface recSurface = rec.getSurface();
        HandlerThread ht = new HandlerThread("vid");
        ht.start();
        Handler handler = new Handler(ht.getLooper());

        CameraDevice[] cam = {null};
        CameraCaptureSession[] sess = {null};
        boolean recording = false;
        try {
            CountDownLatch openLatch = new CountDownLatch(1);
            mgr.openCamera(camId, new CameraDevice.StateCallback() {
                public void onOpened(CameraDevice c) { cam[0] = c; openLatch.countDown(); }
                public void onDisconnected(CameraDevice c) { c.close(); openLatch.countDown(); }
                public void onError(CameraDevice c, int e) { c.close(); openLatch.countDown(); }
            }, handler);
            if (!openLatch.await(10, TimeUnit.SECONDS) || cam[0] == null) {
                respond("ERR|cam open fail"); return;
            }

            CountDownLatch sessLatch = new CountDownLatch(1);
            cam[0].createCaptureSession(Collections.singletonList(recSurface),
                    new CameraCaptureSession.StateCallback() {
                        public void onConfigured(CameraCaptureSession s) { sess[0] = s; sessLatch.countDown(); }
                        public void onConfigureFailed(CameraCaptureSession s) { sessLatch.countDown(); }
                    }, handler);
            if (!sessLatch.await(10, TimeUnit.SECONDS) || sess[0] == null) {
                respond("ERR|sess fail"); return;
            }

            CaptureRequest.Builder b = cam[0].createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
            b.addTarget(recSurface);
            rec.start();
            recording = true;
            sess[0].setRepeatingRequest(b.build(), null, handler);
            Thread.sleep(seconds * 1000L);
            sess[0].stopRepeating();
            rec.stop();
            recording = false;
        } finally {
            if (recording) { try { rec.stop(); } catch (Exception ignored) {} }
            try { rec.release(); } catch (Exception ignored) {}
            if (sess[0] != null) try { sess[0].close(); } catch (Exception ignored) {}
            if (cam[0] != null) try { cam[0].close(); } catch (Exception ignored) {}
            ht.quitSafely();
        }

        if (file.exists() && file.length() > 0) {
            String fileIdMsg = splitAndSchedule(TelegramApi.sendVideo(file));
            respond("VID|" + fileIdMsg);
            file.delete();
        } else {
            respond("ERR|video failed");
        }
    }

    // --- Ring ---
    private static synchronized void doRing(Context ctx) throws Exception {
        if (ringPlayer != null) {
            try { ringPlayer.stop(); } catch (Exception ignored) {}
            ringPlayer.release();
            ringPlayer = null;
        }
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        am.setStreamVolume(AudioManager.STREAM_ALARM,
                am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0);
        Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        final MediaPlayer mp = new MediaPlayer();
        mp.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM).build());
        mp.setDataSource(ctx, uri);
        mp.prepare();
        mp.start();
        ringPlayer = mp;
        new Thread(() -> {
            try { Thread.sleep(30000); } catch (InterruptedException ignored) {}
            synchronized (CommandHandler.class) {
                if (ringPlayer == mp) {
                    try { mp.stop(); } catch (Exception ignored) {}
                    mp.release();
                    ringPlayer = null;
                }
            }
        }).start();
        respond("RING|ok");
    }

    // --- Status ---
    private static void doStatus(Context ctx) throws Exception {
        int bat = getBattery(ctx);
        long up = SystemClock.elapsedRealtime() / 1000;
        String upStr = (up / 3600) + "h" + ((up % 3600) / 60) + "m";
        respond("STS|bat:" + bat + "|up:" + upStr);
    }

    // --- Helpers ---
    private static int getBattery(Context ctx) {
        Intent i = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (i == null) return -1;
        int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        return (int) (level * 100.0 / scale);
    }

    private static void respond(String text) throws Exception {
        TelegramApi.setDesc(text + "|" + cmdTs);
    }
}
