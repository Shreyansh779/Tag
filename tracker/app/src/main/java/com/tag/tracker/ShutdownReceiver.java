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
                long ts = System.currentTimeMillis();
                if (loc != null) {
                    TelegramApi.setDesc("SHUT|" + loc.getLatitude() + "|" + loc.getLongitude() + "|" + ts);
                } else {
                    TelegramApi.setDesc("SHUT|-|-|" + ts);
                }
            } catch (Exception e) {
                // best effort
            } finally {
                pending.finish();
            }
        }).start();
    }
}
