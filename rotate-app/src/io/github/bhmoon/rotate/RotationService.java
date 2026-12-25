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
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.Display;
import android.view.Gravity;
import android.view.OrientationEventListener;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;

/**
 * Holds a 1x1 transparent, untouchable overlay window. Android applies the
 * overlay's requested orientation to the whole screen, including 180 degrees.
 * The overlay exists only while the phone is unlocked.
 *
 * Android's rotation lock wins: while it is on there is no overlay, unless the
 * user allowed the 180-degree flip, in which case the tilt is tracked here and
 * the flip is applied only while the phone is held upside down. With permission
 * to modify system settings that flip changes the locked rotation itself, which
 * avoids the overlay and the "displaying over other apps" notification. Phones
 * that ignore a locked rotation of 180 degrees fall back to the overlay.
 */
public class RotationService extends Service {
    private static final String CHANNEL = "rotation";
    private static final String EXTRA_MODE = "mode";

    private static final String STATE = "state";
    private static final String BEFORE_FLIP = "rotationBeforeFlip";
    private static final long SETTLE_MS = 300;
    private static final long CHECK_MS = 2000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private View overlay;
    private OrientationEventListener tilt;
    private boolean tracking;
    private boolean upsideDown;
    private boolean pendingUpsideDown;
    private boolean flippedBySetting;
    private boolean useOverlay;

    private final Runnable applyTilt = () -> {
        upsideDown = pendingUpsideDown;
        update();
    };

    /** Catches the screen leaving 180 degrees later, while the phone is still upside down. */
    private final DisplayManager.DisplayListener displayListener =
            new DisplayManager.DisplayListener() {
        @Override
        public void onDisplayAdded(int id) {}

        @Override
        public void onDisplayRemoved(int id) {}

        @Override
        public void onDisplayChanged(int id) {
            if (id == Display.DEFAULT_DISPLAY && flippedBySetting) scheduleCheck();
        }
    };

    /** Runs shortly after the locked rotation was changed, to see if the screen followed. */
    private final Runnable checkFlip = () -> {
        Display d = getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        if (d.getRotation() != Surface.ROTATION_180) {
            flippedBySetting = false;
            useOverlay = true;
            update();
        }
    };

    private final ContentObserver lockSetting = new ContentObserver(handler) {
        @Override
        public void onChange(boolean selfChange) {
            startForeground(1, notification(Modes.current(RotationService.this)));
            update();
        }
    };

    private final BroadcastReceiver lockReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                track(false);
                endFlip();
                hide();
            } else {
                update();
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
        getContentResolver().registerContentObserver(
                Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION),
                false, lockSetting);
        getSystemService(DisplayManager.class).registerDisplayListener(displayListener, handler);
        tilt = new OrientationEventListener(this) {
            @Override
            public void onOrientationChanged(int degrees) {
                onTilt(degrees);
            }
        };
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
        update();
        return START_STICKY;
    }

    private void update() {
        int mode = Modes.current(this);
        boolean active = mode != Modes.OFF && Settings.canDrawOverlays(this)
                && !getSystemService(KeyguardManager.class).isKeyguardLocked();
        boolean locked = Modes.systemLocked(this);
        boolean flipAllowed = active && locked && Modes.flipWhenLocked(this);
        track(flipAllowed && mode != Modes.FLIPPED);

        if (active && !locked) {
            endFlip();
            show(mode);
        } else if (flipAllowed && (mode == Modes.FLIPPED || upsideDown)) {
            if (Settings.System.canWrite(this) && !useOverlay) {
                hide();
                flipLockedRotation();
                flippedBySetting = true;
                scheduleCheck();
            } else {
                show(Modes.FLIPPED);
            }
        } else {
            endFlip();
            hide();
        }
    }

    private void scheduleCheck() {
        handler.removeCallbacks(checkFlip);
        handler.postDelayed(checkFlip, CHECK_MS);
    }

    private void endFlip() {
        flippedBySetting = false;
        handler.removeCallbacks(checkFlip);
        useOverlay = false;
        restoreLockedRotation();
    }

    private int lockedRotation() {
        return Settings.System.getInt(getContentResolver(),
                Settings.System.USER_ROTATION, Surface.ROTATION_0);
    }

    /** Turns the locked rotation to 180 and remembers the old value, even across restarts. */
    private void flipLockedRotation() {
        SharedPreferences p = getSharedPreferences(STATE, MODE_PRIVATE);
        int now = lockedRotation();
        if (!p.contains(BEFORE_FLIP)) {
            p.edit().putInt(BEFORE_FLIP,
                    now == Surface.ROTATION_180 ? Surface.ROTATION_0 : now).commit();
        }
        if (now != Surface.ROTATION_180) {
            Settings.System.putInt(getContentResolver(),
                    Settings.System.USER_ROTATION, Surface.ROTATION_180);
        }
    }

    private void restoreLockedRotation() {
        SharedPreferences p = getSharedPreferences(STATE, MODE_PRIVATE);
        if (!p.contains(BEFORE_FLIP) || !Settings.System.canWrite(this)) return;
        if (lockedRotation() == Surface.ROTATION_180) {
            Settings.System.putInt(getContentResolver(), Settings.System.USER_ROTATION,
                    p.getInt(BEFORE_FLIP, Surface.ROTATION_0));
        }
        p.edit().remove(BEFORE_FLIP).apply();
    }

    private void track(boolean on) {
        if (on == tracking) return;
        tracking = on;
        if (on) {
            tilt.enable();
        } else {
            tilt.disable();
            handler.removeCallbacks(applyTilt);
            upsideDown = false;
            pendingUpsideDown = false;
        }
    }

    /** 0 is upright and 180 upside down. Between the two, the current state is kept. */
    private void onTilt(int degrees) {
        boolean next;
        if (degrees == OrientationEventListener.ORIENTATION_UNKNOWN) { // Lying flat.
            next = upsideDown;
        } else if (Math.abs(degrees - 180) <= 35) {
            next = true;
        } else if (Math.abs(degrees - 180) >= 125) {
            next = false;
        } else {
            next = upsideDown;
        }
        if (next == pendingUpsideDown) return;
        pendingUpsideDown = next;
        handler.removeCallbacks(applyTilt);
        if (next != upsideDown) handler.postDelayed(applyTilt, SETTLE_MS);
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

    private String status() {
        if (!Modes.systemLocked(this)) return "눌러서 방향 바꾸기";
        return Modes.flipWhenLocked(this) ? "회전 잠금 중: 180°만 적용" : "회전 잠금 중: 쉬는 중";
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
                .setContentText(status())
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "끄기", off).build())
                .build();
    }

    @Override
    public void onDestroy() {
        unregisterReceiver(lockReceiver);
        getContentResolver().unregisterContentObserver(lockSetting);
        getSystemService(DisplayManager.class).unregisterDisplayListener(displayListener);
        track(false);
        endFlip();
        hide();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
