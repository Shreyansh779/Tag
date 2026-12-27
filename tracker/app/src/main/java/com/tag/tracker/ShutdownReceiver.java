package com.tag.tracker;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;

public class ShutdownReceiver extends BroadcastReceiver {
    @Override
    @SuppressWarnings("MissingPermission")
    public void onReceive(Context ctx, Intent intent) {
        PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
                Location loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
                if (loc == null) loc = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                if (loc != null) {
                    TelegramApi.sendMessage("⚠️ SHUTDOWN DETECTED\n📍 " +
                            loc.getLatitude() + ", " + loc.getLongitude() +
                            "\nhttps://maps.google.com/?q=" + loc.getLatitude() + "," + loc.getLongitude());
                } else {
                    TelegramApi.sendMessage("⚠️ Phone shutting down — no location available");
                }
            } catch (Exception e) {
                // best effort
            } finally {
                pending.finish();
            }
        }).start();
    }
}
