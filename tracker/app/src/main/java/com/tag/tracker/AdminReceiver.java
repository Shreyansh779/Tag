package com.tag.tracker;

import android.app.admin.DeviceAdminReceiver;

/** Registers the app as a Device Admin so it can be set as Device Owner
 *  via `adb shell dpm set-device-owner com.tag.service/com.tag.tracker.AdminReceiver`.
 *  The receiver itself needs no behavior; its mere existence enables the role. */
public class AdminReceiver extends DeviceAdminReceiver {
}
