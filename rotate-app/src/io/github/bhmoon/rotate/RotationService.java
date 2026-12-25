package io.github.bhmoon.rotate;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

/**
 * Holds a 1x1 transparent, untouchable overlay window. Android applies the
 * overlay's requested orientation to the whole screen, including 180 degrees.
 * The overlay exists only while the phone is unlocked.
 */
public class RotationService extends Service {
    private static final String CHANNEL = "rotation";
    private static final String EXTRA_MODE = "mode";

    private View overlay;

    private final BroadcastReceiver lockReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                hide();
            } else {
                showIfUnlocked();
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON); // Covers phones with no lock screen.
        f.addAction(Intent.ACTION_USER_PRESENT);
        registerReceiver(lockReceiver, f);
    }

    /** Saves and applies a mode. The caller must already hold the overlay permission. */
    static void apply(Context c, int mode) {
        Modes.save(c, mode);
        Intent i = new Intent(c, RotationService.class);
        if (mode == Modes.OFF) {
            c.stopService(i);
        } else {
            c.startForegroundService(i);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.hasExtra(EXTRA_MODE)) {
            Modes.save(this, intent.getIntExtra(EXTRA_MODE, Modes.OFF));
        }
        int mode = Modes.current(this);
        startForeground(1, notification(mode));
        if (mode == Modes.OFF || !Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        showIfUnlocked();
        return START_STICKY;
    }

    private void showIfUnlocked() {
        int mode = Modes.current(this);
        if (mode == Modes.OFF || !Settings.canDrawOverlays(this)
                || getSystemService(KeyguardManager.class).isKeyguardLocked()) {
            hide();
        } else {
            show(mode);
        }
    }

    private void hide() {
        if (overlay != null) {
            getSystemService(WindowManager.class).removeView(overlay);
            overlay = null;
        }
    }

    private void show(int mode) {
        WindowManager wm = getSystemService(WindowManager.class);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                1, 1,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.alpha = 0.5f; // Fully opaque overlays can make Android block touches beneath them.
        lp.screenOrientation = mode;
        if (overlay == null) {
            overlay = new View(this);
            wm.addView(overlay, lp);
        } else {
            wm.updateViewLayout(overlay, lp);
        }
    }

    private Notification notification(int mode) {
        NotificationChannel ch = new NotificationChannel(
                CHANNEL, "화면 회전 상태", NotificationManager.IMPORTANCE_LOW);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent off = PendingIntent.getService(this, 1,
                new Intent(this, RotationService.class).putExtra(EXTRA_MODE, Modes.OFF),
                PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_rotate)
                .setContentTitle(Modes.label(mode))
                .setContentText("눌러서 방향 바꾸기")
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "끄기", off).build())
                .build();
    }

    @Override
    public void onDestroy() {
        unregisterReceiver(lockReceiver);
        hide();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
