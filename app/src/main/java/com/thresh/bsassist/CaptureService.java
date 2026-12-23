package com.thresh.bsassist;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.nio.ByteBuffer;
import java.util.List;

public class CaptureService extends Service {

    public static final String ACTION_START = "com.thresh.bsassist.START";
    public static final String ACTION_STOP = "com.thresh.bsassist.STOP";

    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private ImageReader imageReader;
    private HandlerThread thread;
    private Handler handler;

    private int screenW = 1;
    private int screenH = 1;
    private long lastProcess = 0;
    private long lastFire = 0;
    private long lastDodge = 0;

    private View overlay;
    private WindowManager.LayoutParams overlayParams;

    // layout, normalised over the landscape frame
    private static final float MOVE_X = 0.14f, MOVE_Y = 0.80f;
    private static final float ATK_X = 0.87f, ATK_Y = 0.80f;
    private static final float FIRE_X = 0.90f, FIRE_Y = 0.86f;
    private static final float PLAYER_X = 0.45f, PLAYER_Y = 0.58f;
    private static final float DODGE_RADIUS = 0.13f;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;

        if (ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }

        int code = intent.getIntExtra("code", -1);
        Intent data = intent.getParcelableExtra("data");
        if (code == -1 || data == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        startForegroundNotice();
        startCapture(code, data);
        addOverlay();
        return START_NOT_STICKY;
    }

    private void startForegroundNotice() {
        String channelId = "bsassist";
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            NotificationChannel ch = new NotificationChannel(
                    channelId, "BS Assist", NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(ch);
        }
        Notification.Builder nb = (Build.VERSION.SDK_INT >= 26)
                ? new Notification.Builder(this, channelId)
                : new Notification.Builder(this);
        nb.setContentTitle("BS Assist")
                .setContentText("running")
                .setSmallIcon(android.R.drawable.ic_menu_compass);
        Notification n = nb.build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(1, n);
        }
    }

    private void startCapture(int code, Intent data) {
        MediaProjectionManager mpm =
                (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        projection = mpm.getMediaProjection(code, data);

        DisplayMetrics dm = new DisplayMetrics();
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        wm.getDefaultDisplay().getRealMetrics(dm);
        screenW = Math.max(1, dm.widthPixels);
        screenH = Math.max(1, dm.heightPixels);

        thread = new HandlerThread("bs-capture");
        thread.start();
        handler = new Handler(thread.getLooper());

        int dw = Math.max(1, screenW / 2);
        int dh = Math.max(1, screenH / 2);
        imageReader = ImageReader.newInstance(dw, dh, PixelFormat.RGBA_8888, 2);
        virtualDisplay = projection.createVirtualDisplay(
                "bsassist", screenW, screenH, dm.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader.getSurface(), null, handler);
        imageReader.setOnImageAvailableListener(this::onFrame, handler);
    }

    private void onFrame(ImageReader reader) {
        Image image = null;
        try {
            image = reader.acquireLatestImage();
            if (image == null) return;
            long now = SystemClock.uptimeMillis();
            if (now - lastProcess < 95) return;
            lastProcess = now;

            Image.Plane plane = image.getPlanes()[0];
            ByteBuffer buffer = plane.getBuffer();
            int pw = image.getWidth();
            int ph = image.getHeight();
            Bitmap bmp = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
            bmp.copyPixelsFromBuffer(buffer);
            brainStep(bmp);
        } catch (Exception ignored) {
            // a dropped frame is never fatal
        } finally {
            if (image != null) image.close();
        }
    }

    private void brainStep(Bitmap bmp) {
        if (!Cfg.aim && !Cfg.dodge && !Cfg.fire) return;
        AssistService svc = AssistService.get();
        if (svc == null) return;

        List<float[]> blobs = Vision.redBlobs(bmp);
        float bestX = 0, bestY = 0, bestD = 9f;
        boolean hasBest = false;

        for (float[] b : blobs) {
            float d = dist(b[0], b[1], PLAYER_X, PLAYER_Y);
            if (d <= Cfg.fov && d < bestD) {
                bestD = d;
                bestX = b[0];
                bestY = b[1];
                hasBest = true;
            }
        }

        long now = SystemClock.uptimeMillis();

        if (Cfg.dodge) {
            for (float[] b : blobs) {
                if (dist(b[0], b[1], PLAYER_X, PLAYER_Y) < DODGE_RADIUS
                        && now - lastDodge > 180) {
                    float vx = b[0] - PLAYER_X;
                    float vy = b[1] - PLAYER_Y;
                    float n = Math.max((float) Math.hypot(vx, vy), 1e-3f);
                    float dx = -vx / n;
                    float dy = -vy / n;
                    float mx = MOVE_X * screenW;
                    float my = MOVE_Y * screenH;
                    svc.swipe(mx, my,
                            mx + dx * 0.12f * screenW,
                            my + dy * 0.12f * screenH, 110);
                    lastDodge = now;
                    break;
                }
            }
        }

        if (hasBest && now - lastFire > (long) (Cfg.aggro * 1000f)) {
            if (Cfg.aim) {
                float vx = bestX - PLAYER_X;
                float vy = bestY - PLAYER_Y;
                float n = Math.max((float) Math.hypot(vx, vy), 1e-3f);
                float ax = ATK_X * screenW;
                float ay = ATK_Y * screenH;
                svc.swipe(ax, ay,
                        ax + (vx / n) * 0.10f * screenW,
                        ay + (vy / n) * 0.10f * screenH, 90);
                lastFire = now;
            } else if (Cfg.fire) {
                svc.tap(FIRE_X * screenW, FIRE_Y * screenH);
                lastFire = now;
            }
        }
    }

    private static float dist(float x1, float y1, float x2, float y2) {
        return (float) Math.hypot(x1 - x2, y1 - y2);
    }

    // ── overlay panel ─────────────────────────────────────────────────────
    private void addOverlay() {
        if (overlay != null) return;
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);

        FrameLayout root = new FrameLayout(this);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.parseColor("#E6101218"));
        panel.setPadding(28, 18, 28, 24);

        TextView title = new TextView(this);
        title.setText("BS ASSIST  (drag)");
        title.setTextColor(Color.parseColor("#7EA8FF"));
        title.setTextSize(15);
        panel.addView(title);

        CheckBox aim = new CheckBox(this);
        aim.setText("Auto aim");
        aim.setTextColor(Color.WHITE);
        aim.setOnCheckedChangeListener((v, c) -> Cfg.aim = c);
        panel.addView(aim);

        CheckBox dodge = new CheckBox(this);
        dodge.setText("Auto dodge");
        dodge.setTextColor(Color.WHITE);
        dodge.setOnCheckedChangeListener((v, c) -> Cfg.dodge = c);
        panel.addView(dodge);

        CheckBox fire = new CheckBox(this);
        fire.setText("Auto fire");
        fire.setTextColor(Color.WHITE);
        fire.setOnCheckedChangeListener((v, c) -> Cfg.fire = c);
        panel.addView(fire);

        TextView fovLbl = new TextView(this);
        fovLbl.setText("FOV");
        fovLbl.setTextColor(Color.parseColor("#8C8FA0"));
        panel.addView(fovLbl);

        SeekBar fov = new SeekBar(this);
        fov.setMax(75);
        fov.setProgress(40);
        fov.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                Cfg.fov = 0.15f + p / 100f;
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        panel.addView(fov);

        root.addView(panel);

        overlayParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        overlayParams.gravity = Gravity.TOP | Gravity.START;
        overlayParams.x = 20;
        overlayParams.y = 120;

        title.setOnTouchListener(new View.OnTouchListener() {
            float dx, dy;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        dx = e.getRawX() - overlayParams.x;
                        dy = e.getRawY() - overlayParams.y;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        overlayParams.x = (int) (e.getRawX() - dx);
                        overlayParams.y = (int) (e.getRawY() - dy);
                        wm.updateViewLayout(root, overlayParams);
                        return true;
                }
                return false;
            }
        });

        wm.addView(root, overlayParams);
        overlay = root;
    }

    @Override
    public void onDestroy() {
        Cfg.aim = Cfg.dodge = Cfg.fire = false;
        try {
            if (overlay != null) {
                WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                wm.removeView(overlay);
            }
        } catch (Exception ignored) {}
        try { if (virtualDisplay != null) virtualDisplay.release(); } catch (Exception ignored) {}
        try { if (imageReader != null) imageReader.close(); } catch (Exception ignored) {}
        try { if (projection != null) projection.stop(); } catch (Exception ignored) {}
        try { if (thread != null) thread.quitSafely(); } catch (Exception ignored) {}
        super.onDestroy();
    }
}
