package com.ahi.webeye;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.hardware.camera2.CameraManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.Size;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.core.resolutionselector.ResolutionSelector;
import androidx.camera.core.resolutionselector.ResolutionStrategy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;

import com.google.common.util.concurrent.ListenableFuture;

import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The QR reader. With a camera: a full-screen camera view inside the browser's window (CameraX,
 * bound to a lifecycle of the reader's own, so Unity's activity keeps running and the ELF-MN1 keeps
 * its picture). Without one (the AYANEO Pocket DMG has none), or on request: a picture from the
 * photo picker.
 */
final class QrScanner implements LifecycleOwner {
    interface Result {
        void onCode(String text);
    }

    private final Activity activity;
    private final FrameLayout host;
    private final BrowserUi ui;
    private final LifecycleRegistry lifecycle = new LifecycleRegistry(this);
    private final ExecutorService analysis = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final QrDecoder decoder = new QrDecoder(false);
    private ProcessCameraProvider provider;
    private Result result;
    private volatile boolean open, done;
    private byte[] luma;

    QrScanner(Activity activity, FrameLayout host, BrowserUi ui) {
        this.activity = activity;
        this.host = host;
        this.ui = ui;
        lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_CREATE);
    }

    @NonNull
    @Override
    public Lifecycle getLifecycle() {
        return lifecycle;
    }

    boolean isOpen() {
        return open;
    }

    static boolean hasCamera(Context c) {
        try {
            CameraManager cm = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
            return cm != null && cm.getCameraIdList().length > 0;
        } catch (Exception e) {
            return false;
        }
    }

    /** Opens the reader: the camera if there is one, else the photo picker. */
    void open(Result r) {
        result = r;
        if (!hasCamera(activity)) {
            pickPicture(true);
            return;
        }
        if (activity.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[]{Manifest.permission.CAMERA}, 0x4d4e);
            waitForPermission(0);
            return;
        }
        showCamera();
    }

    // The answer goes to Unity's activity, not to this class: look again for up to a minute.
    private void waitForPermission(final int tries) {
        main.postDelayed(() -> {
            if (activity.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                showCamera();
            } else if (tries < 120) {
                waitForPermission(tries + 1);
            } else {
                ui.toast("カメラが許可されていません。画像から読み取れます");
            }
        }, 500);
    }

    void pickPicture(boolean noCamera) {
        final Result r = result;
        close();
        if (noCamera) ui.toast("この端末にはカメラがないため、画像から読み取ります");
        QrPictureActivity.listener = (text, picked) -> main.post(() -> {
            if (!picked) return;
            if (text == null) ui.toast("画像に QR コードが見つかりませんでした");
            else if (r != null) r.onCode(text);
        });
        activity.startActivity(new android.content.Intent(activity, QrPictureActivity.class));
    }

    private void showCamera() {
        if (open) return;
        open = true;
        done = false;
        host.removeAllViews();
        PreviewView preview = new PreviewView(activity);
        preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        preview.setScaleType(PreviewView.ScaleType.FILL_CENTER);
        host.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        host.addView(new Frame(activity), new FrameLayout.LayoutParams(-1, -1));

        TextView hint = new TextView(activity);
        hint.setText("QR コードを枠に合わせてください");
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(16);
        hint.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        hp.topMargin = ui.dp(170);
        host.addView(hint, hp);

        ImageButton close = ui.iconButton(R.drawable.mn1_ic_close, "閉じる", v -> close());
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(ui.dp(48), ui.dp(48), Gravity.TOP | Gravity.START);
        cp.setMargins(ui.dp(8), ui.dp(8), 0, 0);
        host.addView(close, cp);

        LinearLayout bottom = new LinearLayout(activity);
        bottom.setGravity(Gravity.CENTER);
        bottom.addView(ui.tonalButton("画像から読み取る", v -> pickPicture(false)));
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        bp.bottomMargin = ui.dp(40);
        host.addView(bottom, bp);
        host.setVisibility(View.VISIBLE);

        lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME);
        final ListenableFuture<ProcessCameraProvider> f = ProcessCameraProvider.getInstance(activity);
        f.addListener(() -> {
            try {
                provider = f.get();
                if (!open) return;
                Preview p = new Preview.Builder().build();
                p.setSurfaceProvider(preview.getSurfaceProvider());
                ImageAnalysis a = new ImageAnalysis.Builder()
                        .setResolutionSelector(new ResolutionSelector.Builder()
                                .setResolutionStrategy(new ResolutionStrategy(new Size(1280, 720),
                                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build())
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                a.setAnalyzer(analysis, this::analyse);
                provider.unbindAll();
                // the back camera, or the front one on devices that only have that
                CameraSelector which = provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                        ? CameraSelector.DEFAULT_BACK_CAMERA : CameraSelector.DEFAULT_FRONT_CAMERA;
                provider.bindToLifecycle(this, which, p, a);
            } catch (Exception e) {
                Log.w(WebBrowser.TAG, "camera failed", e);
                ui.toast("カメラを使えませんでした");
                close();
            }
        }, activity.getMainExecutor());
    }

    private void analyse(ImageProxy image) {
        try {
            if (done) return;
            ImageProxy.PlaneProxy y = image.getPlanes()[0];
            ByteBuffer buf = y.getBuffer();
            int stride = y.getRowStride(), w = image.getWidth(), h = image.getHeight();
            if (luma == null || luma.length != buf.remaining()) luma = new byte[buf.remaining()];
            buf.get(luma);
            final String text = decoder.decode(luma, stride, w, h);
            if (text != null && !done) {
                done = true;
                main.post(() -> {
                    Result r = result;
                    close();
                    if (r != null) r.onCode(text);
                });
            }
        } catch (Exception e) {
            // a frame that could not be read: the next one is tried
        } finally {
            image.close();
        }
    }

    void close() {
        open = false;
        lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP);
        if (provider != null) provider.unbindAll();
        host.setVisibility(View.GONE);
        host.removeAllViews();
    }

    /** The dimmed camera view with a clear square and corner marks in the middle. */
    private final class Frame extends View {
        private final Paint dim = new Paint(), corner = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Frame(Context c) {
            super(c);
            dim.setColor(0x99000000);
            corner.setColor(0xFF8AB4F8);
            corner.setStyle(Paint.Style.STROKE);
            corner.setStrokeWidth(ui.dp(4));
            corner.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), s = Math.min(w, h) * 0.66f;
            RectF r = new RectF((w - s) / 2, (h - s) / 2 - ui.dp(30), (w + s) / 2, (h + s) / 2 - ui.dp(30));
            path.reset();
            path.setFillType(Path.FillType.EVEN_ODD);
            path.addRect(0, 0, w, h, Path.Direction.CW);
            path.addRoundRect(r, ui.dp(16), ui.dp(16), Path.Direction.CW);
            c.drawPath(path, dim);
            float k = s * 0.16f, rad = ui.dp(16);
            Path m = new Path();
            m.moveTo(r.left, r.top + k); m.lineTo(r.left, r.top + rad); m.quadTo(r.left, r.top, r.left + rad, r.top); m.lineTo(r.left + k, r.top);
            m.moveTo(r.right - k, r.top); m.lineTo(r.right - rad, r.top); m.quadTo(r.right, r.top, r.right, r.top + rad); m.lineTo(r.right, r.top + k);
            m.moveTo(r.right, r.bottom - k); m.lineTo(r.right, r.bottom - rad); m.quadTo(r.right, r.bottom, r.right - rad, r.bottom); m.lineTo(r.right - k, r.bottom);
            m.moveTo(r.left + k, r.bottom); m.lineTo(r.left + rad, r.bottom); m.quadTo(r.left, r.bottom, r.left, r.bottom - rad); m.lineTo(r.left, r.bottom - k);
            c.drawPath(m, corner);
        }
    }
}
