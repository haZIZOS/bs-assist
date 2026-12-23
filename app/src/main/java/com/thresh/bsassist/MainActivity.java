package com.thresh.bsassist;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;

public class MainActivity extends AppCompatActivity {

    private TextView status;
    private ActivityResultLauncher<Intent> projectionLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(64, 64, 64, 64);
        root.setBackgroundColor(Color.parseColor("#101218"));
        root.setGravity(Gravity.CENTER_HORIZONTAL);

        TextView title = new TextView(this);
        title.setText("BS ASSIST");
        title.setTextColor(Color.parseColor("#7EA8FF"));
        title.setTextSize(28);
        title.setPadding(0, 0, 0, 8);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("step 1 · overlay   step 2 · accessibility   step 3 · start");
        sub.setTextColor(Color.parseColor("#8C8FA0"));
        sub.setTextSize(12);
        sub.setPadding(0, 0, 0, 28);
        root.addView(sub);

        Button overlayBtn = new Button(this);
        overlayBtn.setText("1 · Allow display over other apps");
        overlayBtn.setOnClickListener(v -> startActivity(new Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName()))));
        root.addView(overlayBtn);

        Button accBtn = new Button(this);
        accBtn.setText("2 · Enable accessibility service");
        accBtn.setOnClickListener(v -> startActivity(new Intent(
                Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        root.addView(accBtn);

        Button startBtn = new Button(this);
        startBtn.setText("3 · Start assist");
        root.addView(startBtn);

        Button stopBtn = new Button(this);
        stopBtn.setText("Stop assist");
        stopBtn.setOnClickListener(v -> {
            Intent i = new Intent(this, CaptureService.class).setAction(CaptureService.ACTION_STOP);
            startService(i);
            status.setText("stopped");
        });
        root.addView(stopBtn);

        status = new TextView(this);
        status.setTextColor(Color.parseColor("#72D69C"));
        status.setTextSize(14);
        status.setPadding(0, 32, 0, 0);
        root.addView(status);

        setContentView(root);

        if (Build.VERSION.SDK_INT >= 33) {
            ActivityCompat.requestPermissions(
                    this, new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }

        projectionLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                        Intent i = new Intent(this, CaptureService.class)
                                .setAction(CaptureService.ACTION_START)
                                .putExtra("code", result.getResultCode())
                                .putExtra("data", result.getData());
                        if (Build.VERSION.SDK_INT >= 26) {
                            startForegroundService(i);
                        } else {
                            startService(i);
                        }
                        status.setText("assist running — open Brawl Stars");
                    } else {
                        status.setText("screen capture denied");
                    }
                });

        startBtn.setOnClickListener(v -> {
            if (!Settings.canDrawOverlays(this)) {
                status.setText("overlay permission missing");
                return;
            }
            if (!isAccessibilityOn()) {
                status.setText("accessibility service not enabled");
                return;
            }
            MediaProjectionManager mpm =
                    (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            projectionLauncher.launch(mpm.createScreenCaptureIntent());
        });

        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        boolean ov = Settings.canDrawOverlays(this);
        boolean ac = isAccessibilityOn();
        status.setText("overlay " + (ov ? "OK" : "missing")
                + "   ·   accessibility " + (ac ? "OK" : "missing"));
    }

    private boolean isAccessibilityOn() {
        String enabled = Settings.Secure.getString(
                getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return enabled != null && enabled.contains(
                getPackageName() + "/" + AssistService.class.getName());
    }
}
