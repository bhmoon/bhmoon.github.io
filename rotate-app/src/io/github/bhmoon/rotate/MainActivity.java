package io.github.bhmoon.rotate;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

public class MainActivity extends Activity
        implements SharedPreferences.OnSharedPreferenceChangeListener {
    private RadioGroup group;
    private View permissionBox;
    private CheckBox flipWhenLocked;
    private View quietBox;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("rotate", MODE_PRIVATE);
        int pad = dp(20);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(text("먼저 '다른 앱 위에 표시' 권한을 허용해 주세요. "
                + "허용하면 자동 회전이 바로 켜집니다."));
        Button grant = new Button(this);
        grant.setText("권한 허용하기");
        grant.setOnClickListener(v -> startActivity(new Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName()))));
        box.addView(grant);
        permissionBox = box;
        root.addView(box);

        group = new RadioGroup(this);
        for (int i = 0; i < Modes.VALUES.length; i++) {
            final int mode = Modes.VALUES[i];
            RadioButton b = new RadioButton(this);
            b.setId(i + 1);
            b.setText(Modes.LABELS[i]);
            b.setTextSize(18);
            b.setMinHeight(dp(56));
            b.setSaveEnabled(false); // The saved preference is the source of truth.
            b.setOnClickListener(v -> RotationService.apply(this, mode));
            group.addView(b, new RadioGroup.LayoutParams(
                    RadioGroup.LayoutParams.MATCH_PARENT, RadioGroup.LayoutParams.WRAP_CONTENT));
        }
        root.addView(group);

        flipWhenLocked = new CheckBox(this);
        flipWhenLocked.setText("회전 잠금 중에도 180° 뒤집기 허용");
        flipWhenLocked.setTextSize(18);
        flipWhenLocked.setMinHeight(dp(56));
        flipWhenLocked.setSaveEnabled(false);
        flipWhenLocked.setOnClickListener(v -> {
            Modes.saveFlipWhenLocked(this, flipWhenLocked.isChecked());
            RotationService.apply(this, Modes.current(this));
            refresh();
        });
        root.addView(flipWhenLocked);

        LinearLayout quiet = new LinearLayout(this);
        quiet.setOrientation(LinearLayout.VERTICAL);
        quiet.addView(text("'시스템 설정 변경'을 허용하면 회전 잠금 중에 "
                + "'다른 앱 위에 표시됨' 알림이 나오지 않습니다."));
        Button quietButton = new Button(this);
        quietButton.setText("알림 안 나오게 하기");
        quietButton.setOnClickListener(v -> startActivity(new Intent(
                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                Uri.parse("package:" + getPackageName()))));
        quiet.addView(quietButton);
        quietBox = quiet;
        root.addView(quiet);
        root.addView(text("안드로이드 회전 잠금이 켜져 있으면 이 앱은 쉽니다. "
                + "위 옵션을 켜면 잠금 중에도 거꾸로 들었을 때만 180° 뒤집힙니다."));
        root.addView(text("잠금이 풀려 있을 때만 적용되고, 폰을 다시 켜도 유지됩니다. "
                + "이제 앱을 닫아도 됩니다.\n\n빠른 설정창 편집에서 '180° 자동 회전' 버튼을 "
                + "추가하면 앱을 열지 않고 켜고 끌 수 있습니다."));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);

        if (state == null && Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        prefs.registerOnSharedPreferenceChangeListener(this);
        // Starts after the permission is granted, or if the system stopped the service.
        if (Settings.canDrawOverlays(this) && Modes.current(this) != Modes.OFF) {
            RotationService.apply(this, Modes.current(this));
        }
        refresh();
    }

    @Override
    protected void onPause() {
        prefs.unregisterOnSharedPreferenceChangeListener(this);
        super.onPause();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences p, String key) {
        refresh();
    }

    private void refresh() {
        boolean allowed = Settings.canDrawOverlays(this);
        permissionBox.setVisibility(allowed ? View.GONE : View.VISIBLE);
        flipWhenLocked.setEnabled(allowed);
        flipWhenLocked.setChecked(Modes.flipWhenLocked(this));
        quietBox.setVisibility(allowed && Modes.flipWhenLocked(this)
                && !Settings.System.canWrite(this) ? View.VISIBLE : View.GONE);
        int current = Modes.current(this);
        for (int i = 0; i < Modes.VALUES.length; i++) {
            RadioButton b = (RadioButton) group.getChildAt(i);
            b.setEnabled(allowed);
            if (Modes.VALUES[i] == current) group.check(b.getId());
        }
    }

    private TextView text(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(15);
        t.setPadding(0, dp(12), 0, dp(12));
        return t;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
