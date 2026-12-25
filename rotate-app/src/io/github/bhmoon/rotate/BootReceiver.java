package io.github.bhmoon.rotate;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

/** Restores the saved mode after a reboot or an app update. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            return;
        }
        int mode = Modes.current(c);
        if (mode != Modes.OFF && Settings.canDrawOverlays(c)) {
            RotationService.apply(c, mode);
        }
    }
}
