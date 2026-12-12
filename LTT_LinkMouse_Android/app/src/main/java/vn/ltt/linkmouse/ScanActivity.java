package vn.ltt.linkmouse;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.hardware.Camera;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import java.io.IOException;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Quét mã QR ghép máy bằng camera sau. Trả về qua setResult: ip, port, pin, name. */
public class ScanActivity extends Activity implements SurfaceHolder.Callback, Camera.PreviewCallback {
    private static final int REQ_CAM = 41;

    private SurfaceView surface;
    private Camera camera;
    private SurfaceHolder holder;
    private int pw, ph;
    private volatile boolean busy, done;
    private long lastTry;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final QRCodeReader reader = new QRCodeReader();
    private final Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, Collections.singletonList(BarcodeFormat.QR_CODE));
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        surface = new SurfaceView(this);
        surface.getHolder().addCallback(this);
        root.addView(surface, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        TextView hint = Ui.text(this, "Đưa mã QR trên máy bị điều khiển vào khung hình.\n(Máy kia: Bị điều khiển → HIỆN MÃ QR ĐỂ GHÉP MÁY)", 14, Color.WHITE, true);
        hint.setGravity(Gravity.CENTER);
        hint.setBackgroundColor(Color.argb(150, 0, 0, 0));
        hint.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        root.addView(hint, lp);
        TextView cancel = Ui.text(this, "HỦY", 15, Color.WHITE, true);
        cancel.setGravity(Gravity.CENTER);
        cancel.setBackgroundColor(Color.argb(170, 0, 0, 0));
        cancel.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 16));
        cancel.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { finish(); } });
        root.addView(cancel, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAM);
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        if (req != REQ_CAM) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) openCamera();
        else { Toast.makeText(this, "Cần cho phép dùng camera để quét mã QR.", Toast.LENGTH_LONG).show(); finish(); }
    }

    @Override public void surfaceCreated(SurfaceHolder h) { holder = h; openCamera(); }
    @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) { }
    @Override public void surfaceDestroyed(SurfaceHolder h) { holder = null; closeCamera(); }

    private boolean permitted() { return Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED; }

    @SuppressWarnings("deprecation")
    private void openCamera() {
        if (camera != null || holder == null || !permitted() || done) return;
        try {
            camera = Camera.open();
            Camera.Parameters p = camera.getParameters();
            Camera.Size best = null;
            for (Camera.Size s : p.getSupportedPreviewSizes()) {
                if (s.width > 1280) continue;
                if (best == null || s.width * s.height > best.width * best.height) best = s;
            }
            if (best != null) p.setPreviewSize(best.width, best.height);
            if (p.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            camera.setParameters(p);
            pw = p.getPreviewSize().width; ph = p.getPreviewSize().height;
            Camera.CameraInfo info = new Camera.CameraInfo();
            Camera.getCameraInfo(0, info);
            int deg = getWindowManager().getDefaultDisplay().getRotation() * 90;
            camera.setDisplayOrientation((info.orientation - deg + 360) % 360);
            camera.setPreviewDisplay(holder);
            camera.setPreviewCallback(this);
            camera.startPreview();
        } catch (IOException | RuntimeException e) {
            closeCamera();
            Toast.makeText(this, "Không mở được camera.", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @SuppressWarnings("deprecation")
    private void closeCamera() {
        Camera c = camera;
        camera = null;
        if (c == null) return;
        try { c.setPreviewCallback(null); c.stopPreview(); } catch (RuntimeException ignored) { }
        try { c.release(); } catch (RuntimeException ignored) { }
    }

    @Override @SuppressWarnings("deprecation")
    public void onPreviewFrame(final byte[] data, Camera c) {
        long now = System.currentTimeMillis();
        if (busy || done || now - lastTry < 200) return;
        lastTry = now;
        busy = true;
        worker.execute(new Runnable() { public void run() {
            try {
                PlanarYUVLuminanceSource src = new PlanarYUVLuminanceSource(data, pw, ph, 0, 0, pw, ph, false);
                Result r = reader.decode(new BinaryBitmap(new HybridBinarizer(src)), hints);
                final QrPair.Data d = QrPair.parse(r.getText());
                if (d != null && !done) {
                    done = true;
                    runOnUiThread(new Runnable() { public void run() {
                        setResult(RESULT_OK, new Intent().putExtra("ip", d.ip).putExtra("port", d.port).putExtra("pin", d.pin).putExtra("name", d.name));
                        finish();
                    } });
                }
            } catch (ReaderException ignored) {
            } catch (RuntimeException ignored) {
            } finally { reader.reset(); busy = false; }
        } });
    }

    @Override protected void onDestroy() { super.onDestroy(); closeCamera(); worker.shutdownNow(); }
}
