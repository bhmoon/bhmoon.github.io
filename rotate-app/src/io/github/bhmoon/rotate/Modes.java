package io.github.bhmoon.rotate;

import android.content.Context;
import android.content.pm.ActivityInfo;
import android.provider.Settings;

/** The selectable orientations and the currently saved choice. */
final class Modes {
    static final int OFF = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
    static final int AUTO = ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR;
    static final int FLIPPED = ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT;

    static final int[] VALUES = {
            AUTO,
            FLIPPED,
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,
            OFF,
    };
    static final String[] LABELS = {
            "자동 회전 (180° 포함)",
            "180° 뒤집어 고정",
            "세로 고정",
            "가로 고정",
            "반대쪽 가로 고정",
            "끄기 (폰 기본 설정)",
    };

    private Modes() {}

    static String label(int mode) {
        for (int i = 0; i < VALUES.length; i++) {
            if (VALUES[i] == mode) return LABELS[i];
        }
        return LABELS[LABELS.length - 1];
    }

    static int current(Context c) {
        return c.getSharedPreferences("rotate", Context.MODE_PRIVATE).getInt("mode", AUTO);
    }

    /** True when Android's own rotation lock is on (auto-rotate is off). */
    static boolean systemLocked(Context c) {
        return Settings.System.getInt(c.getContentResolver(),
                Settings.System.ACCELEROMETER_ROTATION, 1) == 0;
    }

    /** Whether the 180-degree flip should still work while Android's rotation lock is on. */
    static boolean flipWhenLocked(Context c) {
        return c.getSharedPreferences("rotate", Context.MODE_PRIVATE)
                .getBoolean("flipWhenLocked", false);
    }

    static void saveFlipWhenLocked(Context c, boolean on) {
        c.getSharedPreferences("rotate", Context.MODE_PRIVATE).edit()
                .putBoolean("flipWhenLocked", on).apply();
    }

    static void save(Context c, int mode) {
        c.getSharedPreferences("rotate", Context.MODE_PRIVATE).edit().putInt("mode", mode).apply();
    }
}
