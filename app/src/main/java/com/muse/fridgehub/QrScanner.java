package com.muse.fridgehub;

import android.app.Activity;
import android.content.Context;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Size;
import android.view.Surface;
import android.view.TextureView;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Camera2 QR scanner for setup import (v2.8.0): TextureView preview
 * + ImageReader YUV frames decoded with ZXing core on a background
 * thread. Caller must hold CAMERA permission before start().
 * Scanned text is handed to the callback exactly once and is never
 * logged (a setup code is password-equivalent).
 */
public final class QrScanner {
    public interface Callback {
        void onCode(String text);
        void onError(String message);
    }

    private final Activity activity;
    private final TextureView preview;
    private final Callback callback;
    private HandlerThread thread;
    private Handler handler;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader reader;
    private Size previewSize;
    private volatile boolean stopped = true;
    private volatile boolean delivered = false;
    private volatile boolean decoding = false;

    public QrScanner(Activity activity, TextureView preview,
                     Callback callback) {
        this.activity = activity;
        this.preview = preview;
        this.callback = callback;
    }

    public synchronized void start() {
        if (!stopped) return;
        stopped = false;
        delivered = false;
        thread = new HandlerThread("qr-scan");
        thread.start();
        handler = new Handler(thread.getLooper());
        if (preview.isAvailable()) openCamera();
        else preview.setSurfaceTextureListener(
                new TextureView.SurfaceTextureListener() {
            public void onSurfaceTextureAvailable(SurfaceTexture st,
                                                  int w, int h) {
                configureTransform(w, h);
                openCamera();
            }
            public void onSurfaceTextureSizeChanged(SurfaceTexture st,
                                                    int w, int h) {
                configureTransform(w, h);
            }
            public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                return true;
            }
            public void onSurfaceTextureUpdated(SurfaceTexture st) { }
        });
    }

    public synchronized void stop() {
        stopped = true;
        try { if (session != null) session.close(); } catch (Exception ignored) { }
        try { if (camera != null) camera.close(); } catch (Exception ignored) { }
        try { if (reader != null) reader.close(); } catch (Exception ignored) { }
        session = null; camera = null; reader = null;
        if (thread != null) thread.quitSafely();
        thread = null; handler = null;
    }

    private void fail(final String msg) {
        if (delivered) return;
        delivered = true;
        activity.runOnUiThread(new Runnable() {
            public void run() { callback.onError(msg); }
        });
    }

    private void openCamera() {
        try {
            CameraManager mgr = (CameraManager)
                    activity.getSystemService(Context.CAMERA_SERVICE);
            String[] ids = mgr.getCameraIdList();
            if (ids.length == 0) {
                fail("No camera on this device — paste the setup code instead");
                return;
            }
            // Prefer a back camera (phones); fall back to any camera
            // (the Duet's is front-facing and awkward to aim — paste
            // is the primary path there).
            String chosen = ids[0];
            for (String id : ids) {
                Integer facing = mgr.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.LENS_FACING);
                if (facing != null
                        && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    chosen = id;
                    break;
                }
            }
            CameraCharacteristics chars =
                    mgr.getCameraCharacteristics(chosen);
            StreamConfigurationMap map = chars.get(
                    CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            previewSize = chooseSize(map == null ? null
                    : map.getOutputSizes(SurfaceTexture.class));
            Size readerSize = chooseSize(map == null ? null
                    : map.getOutputSizes(ImageFormat.YUV_420_888));
            reader = ImageReader.newInstance(readerSize.getWidth(),
                    readerSize.getHeight(), ImageFormat.YUV_420_888, 2);
            reader.setOnImageAvailableListener(
                    new ImageReader.OnImageAvailableListener() {
                public void onImageAvailable(ImageReader r) {
                    Image img = null;
                    try {
                        img = r.acquireLatestImage();
                        if (img != null && !stopped && !delivered
                                && !decoding) {
                            decoding = true;
                            try { decode(img); }
                            finally { decoding = false; }
                        }
                    } catch (Exception ignored) {
                        // Frame dropped; the next one retries.
                    } finally {
                        if (img != null) img.close();
                    }
                }
            }, handler);
            mgr.openCamera(chosen, new CameraDevice.StateCallback() {
                public void onOpened(CameraDevice cam) {
                    camera = cam;
                    if (stopped) { stop(); return; }
                    createSession();
                }
                public void onDisconnected(CameraDevice cam) {
                    cam.close();
                    if (!stopped) fail("Camera disconnected — "
                            + "paste the setup code instead");
                }
                public void onError(CameraDevice cam, int error) {
                    cam.close();
                    if (!stopped) fail("Camera error — "
                            + "paste the setup code instead");
                }
            }, handler);
        } catch (SecurityException e) {
            fail("Camera permission denied — paste the setup code instead");
        } catch (Exception e) {
            Logg.log("qr camera open failed: " + e.getClass().getSimpleName());
            fail("Couldn't open the camera — paste the setup code instead");
        }
    }

    private void createSession() {
        try {
            SurfaceTexture st = preview.getSurfaceTexture();
            if (st == null || camera == null || reader == null) {
                fail("Camera preview unavailable — paste the code instead");
                return;
            }
            st.setDefaultBufferSize(previewSize.getWidth(),
                    previewSize.getHeight());
            configureTransform(preview.getWidth(), preview.getHeight());
            final Surface previewSurface = new Surface(st);
            List<Surface> surfaces = new ArrayList<Surface>();
            surfaces.add(previewSurface);
            surfaces.add(reader.getSurface());
            camera.createCaptureSession(surfaces,
                    new CameraCaptureSession.StateCallback() {
                public void onConfigured(CameraCaptureSession s) {
                    session = s;
                    if (stopped) { stop(); return; }
                    try {
                        CaptureRequest.Builder b = camera
                                .createCaptureRequest(
                                        CameraDevice.TEMPLATE_PREVIEW);
                        b.addTarget(previewSurface);
                        b.addTarget(reader.getSurface());
                        b.set(CaptureRequest.CONTROL_AF_MODE,
                                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                        b.set(CaptureRequest.CONTROL_AE_MODE,
                                CaptureRequest.CONTROL_AE_MODE_ON);
                        s.setRepeatingRequest(b.build(), null, handler);
                    } catch (Exception e) {
                        Logg.log("qr preview start failed: "
                                + e.getClass().getSimpleName());
                        fail("Camera preview failed — paste the code instead");
                    }
                }
                public void onConfigureFailed(CameraCaptureSession s) {
                    fail("Camera preview failed — paste the code instead");
                }
            }, handler);
        } catch (Exception e) {
            Logg.log("qr session failed: " + e.getClass().getSimpleName());
            fail("Couldn't start the camera — paste the setup code instead");
        }
    }

    /** ~1280x720-ish size, capped at 1920 wide; safe default. */
    private Size chooseSize(Size[] sizes) {
        Size best = null;
        long bestScore = Long.MAX_VALUE;
        if (sizes != null) {
            for (Size s : sizes) {
                if (s.getWidth() > 1920 || s.getHeight() > 1440) continue;
                long score = Math.abs((long) s.getWidth() * s.getHeight()
                        - 1280L * 720L);
                if (score < bestScore) { bestScore = score; best = s; }
            }
        }
        return best != null ? best : new Size(1280, 720);
    }

    // Canonical Camera2Basic preview transform (rotation handling).
    private void configureTransform(final int viewW, final int viewH) {
        if (previewSize == null || viewW == 0 || viewH == 0) return;
        activity.runOnUiThread(new Runnable() {
            public void run() {
                try {
                    int rotation = activity.getWindowManager()
                            .getDefaultDisplay().getRotation();
                    Matrix m = new Matrix();
                    RectF viewRect = new RectF(0, 0, viewW, viewH);
                    RectF bufferRect = new RectF(0, 0,
                            previewSize.getHeight(), previewSize.getWidth());
                    float cx = viewRect.centerX(), cy = viewRect.centerY();
                    if (rotation == Surface.ROTATION_90
                            || rotation == Surface.ROTATION_270) {
                        bufferRect.offset(cx - bufferRect.centerX(),
                                cy - bufferRect.centerY());
                        m.setRectToRect(viewRect, bufferRect,
                                Matrix.ScaleToFit.FILL);
                        float scale = Math.max(
                                (float) viewH / previewSize.getHeight(),
                                (float) viewW / previewSize.getWidth());
                        m.postScale(scale, scale, cx, cy);
                        m.postRotate(90 * (rotation - 2), cx, cy);
                    } else if (rotation == Surface.ROTATION_180) {
                        m.postRotate(180, cx, cy);
                    }
                    preview.setTransform(m);
                } catch (Exception ignored) { }
            }
        });
    }

    /** ZXing decode of one YUV frame's luma plane. Runs on bg thread. */
    private void decode(Image img) {
        int w = img.getWidth(), h = img.getHeight();
        Image.Plane plane = img.getPlanes()[0];
        ByteBuffer buf = plane.getBuffer();
        int rowStride = plane.getRowStride();
        int pixelStride = plane.getPixelStride();
        byte[] data = new byte[w * h];
        if (pixelStride == 1 && rowStride == w) {
            buf.get(data, 0, Math.min(data.length, buf.remaining()));
        } else {
            byte[] row = new byte[rowStride];
            for (int y = 0; y < h; y++) {
                int pos = y * rowStride;
                if (pos >= buf.limit()) break;
                buf.position(pos);
                int n = Math.min(rowStride, buf.remaining());
                buf.get(row, 0, n);
                if (pixelStride == 1) {
                    System.arraycopy(row, 0, data, y * w, Math.min(w, n));
                } else {
                    for (int x = 0; x < w; x++) {
                        int idx = x * pixelStride;
                        if (idx < n) data[y * w + x] = row[idx];
                    }
                }
            }
        }
        PlanarYUVLuminanceSource src = new PlanarYUVLuminanceSource(
                data, w, h, 0, 0, w, h, false);
        Map<DecodeHintType, Object> hints =
                new EnumMap<DecodeHintType, Object>(DecodeHintType.class);
        List<BarcodeFormat> formats = new ArrayList<BarcodeFormat>();
        formats.add(BarcodeFormat.QR_CODE);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, formats);
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        MultiFormatReader rdr = new MultiFormatReader();
        rdr.setHints(hints);
        Result result = null;
        try {
            result = rdr.decodeWithState(new BinaryBitmap(
                    new HybridBinarizer(src)));
        } catch (NotFoundException e) {
            try {
                result = rdr.decodeWithState(new BinaryBitmap(
                        new HybridBinarizer(src.invert())));
            } catch (NotFoundException ignored) {
                return; // no QR in this frame; keep scanning
            }
        } finally {
            rdr.reset();
        }
        if (result == null || delivered) return;
        delivered = true;
        final String text = result.getText();
        activity.runOnUiThread(new Runnable() {
            public void run() { callback.onCode(text); }
        });
    }
}
