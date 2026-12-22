package com.muse.fridgehub;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.FaceDetector;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Size;
import java.nio.ByteBuffer;
import java.util.Collections;

/**
 * Wake-on-approach presence detection (v2.11.0, Duet only).
 * Front camera via Camera2 (same camera path as QrScanActivity,
 * minus the preview surface — analysis only, nothing is shown,
 * recorded, or stored). Frames are analyzed on-device at ~3 fps:
 * framework FaceDetector on a small RGB565 conversion, with a
 * frame-difference motion fallback (FaceDetector is deprecated
 * and can miss in dim kitchens; motion still wakes the hub).
 * Only a boolean + status string ever leave this class.
 */
public final class Presence {
    public interface Listener {
        /** face=true: face seen. motionOnly: no face, but movement. */
        void onPresence(boolean face, boolean motionOnly);
        void onError(String message);
        void onStatus(String status);
    }

    private final Context ctx;
    private final Listener listener;
    private HandlerThread thread;
    private Handler bg;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader reader;
    private volatile boolean running = false;
    private long lastAnalyzeMs = 0;
    private byte[] prevThumb = null;
    private String cameraLabel = "";

    public Presence(Context ctx, Listener listener) {
        this.ctx = ctx.getApplicationContext();
        this.listener = listener;
    }

    public synchronized boolean isRunning() { return running; }
    public String cameraLabel() { return cameraLabel; }

    public synchronized void start() {
        if (running) return;
        running = true;
        try {
            thread = new HandlerThread("presence");
            thread.start();
            bg = new Handler(thread.getLooper());
            bg.post(new Runnable() { public void run() { openCamera(); } });
        } catch (Exception e) {
            running = false;
            listener.onError("Presence start failed: " + detail(e));
        }
    }

    public synchronized void stop() {
        running = false;
        try { if (session != null) session.close(); } catch (Exception ignored) {}
        try { if (camera != null) camera.close(); } catch (Exception ignored) {}
        try { if (reader != null) reader.close(); } catch (Exception ignored) {}
        session = null; camera = null; reader = null;
        prevThumb = null;
        if (thread != null) {
            try { thread.quitSafely(); } catch (Exception ignored) {}
            thread = null; bg = null;
        }
    }

    private void openCamera() {
        try {
            CameraManager mgr = (CameraManager)
                    ctx.getSystemService(Context.CAMERA_SERVICE);
            if (mgr == null) throw new Exception("no camera service");
            String[] ids = mgr.getCameraIdList();
            if (ids == null || ids.length == 0)
                throw new Exception("no cameras found");
            // Front camera first (faces the kitchen), else any.
            String chosen = ids[0];
            boolean front = false;
            for (String id : ids) {
                CameraCharacteristics c =
                        mgr.getCameraCharacteristics(id);
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing
                        == CameraCharacteristics.LENS_FACING_FRONT) {
                    chosen = id; front = true; break;
                }
            }
            cameraLabel = (front ? "front camera" : "camera " + chosen);
            CameraCharacteristics chars =
                    mgr.getCameraCharacteristics(chosen);
            StreamConfigurationMap map = chars.get(
                    CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size size = chooseSize(map == null ? null
                    : map.getOutputSizes(ImageFormat.YUV_420_888));
            if (size == null) throw new Exception("no YUV sizes");
            Logg.log("presence camera " + chosen + " (" + cameraLabel
                    + ") " + size.getWidth() + "x" + size.getHeight());
            reader = ImageReader.newInstance(size.getWidth(),
                    size.getHeight(), ImageFormat.YUV_420_888, 2);
            reader.setOnImageAvailableListener(
                    new ImageReader.OnImageAvailableListener() {
                        public void onImageAvailable(ImageReader r) {
                            onFrame(r);
                        }
                    }, bg);
            mgr.openCamera(chosen, new CameraDevice.StateCallback() {
                public void onOpened(CameraDevice dev) {
                    camera = dev;
                    startSession();
                }
                public void onDisconnected(CameraDevice dev) {
                    dev.close();
                    if (running) listener.onError(
                            "Presence camera disconnected");
                }
                public void onError(CameraDevice dev, int error) {
                    dev.close();
                    if (running) listener.onError(
                            "Presence camera error " + error
                            + " (another app may be using it)");
                }
            }, bg);
        } catch (SecurityException e) {
            if (running) listener.onError(
                    "Camera permission not granted");
        } catch (Exception e) {
            if (running) listener.onError(
                    "Couldn't open presence camera: " + detail(e));
        }
    }

    private void startSession() {
        try {
            if (camera == null || reader == null) return;
            camera.createCaptureSession(
                    Collections.singletonList(reader.getSurface()),
                    new CameraCaptureSession.StateCallback() {
                        public void onConfigured(
                                CameraCaptureSession s) {
                            session = s;
                            try {
                                CaptureRequest.Builder req = camera
                                        .createCaptureRequest(
                                                CameraDevice
                                                        .TEMPLATE_PREVIEW);
                                req.addTarget(reader.getSurface());
                                req.set(CaptureRequest.CONTROL_AF_MODE,
                                        CaptureRequest
                                                .CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                                s.setRepeatingRequest(req.build(),
                                        null, bg);
                                listener.onStatus("Watching via "
                                        + cameraLabel);
                            } catch (Exception e) {
                                if (running) listener.onError(
                                        "Presence capture failed: "
                                        + detail(e));
                            }
                        }
                        public void onConfigureFailed(
                                CameraCaptureSession s) {
                            if (running) listener.onError(
                                    "Presence camera session failed");
                        }
                    }, bg);
        } catch (Exception e) {
            if (running) listener.onError(
                    "Presence session failed: " + detail(e));
        }
    }

    /** Smallest size at least 320 wide, capped 640x480 (low power). */
    static Size chooseSize(Size[] sizes) {
        if (sizes == null) return null;
        Size best = null;
        for (Size s : sizes) {
            if (s.getWidth() < 320 || s.getWidth() > 640
                    || s.getHeight() > 480) continue;
            if (best == null || s.getWidth() * s.getHeight()
                    < best.getWidth() * best.getHeight()) best = s;
        }
        if (best != null) return best;
        for (Size s : sizes)
            if (best == null || s.getWidth() * s.getHeight()
                    < best.getWidth() * best.getHeight()) best = s;
        return best;
    }

    private void onFrame(ImageReader r) {
        Image img = null;
        try {
            img = r.acquireLatestImage();
            if (img == null || !running) return;
            long now = System.currentTimeMillis();
            if (now - lastAnalyzeMs < 300) return; // ~3 fps analysis
            lastAnalyzeMs = now;
            analyze(img);
        } catch (Exception e) {
            Logg.log("presence frame: " + detail(e));
        } finally {
            if (img != null) img.close();
        }
    }

    private void analyze(Image img) {
        int w = img.getWidth(), h = img.getHeight();
        Image.Plane[] planes = img.getPlanes();
        if (planes == null || planes.length < 3) return;
        // Downsample to <=320 wide for FaceDetector (width even).
        int step = Math.max(1, w / 320);
        int ow = (w / step) & ~1, oh = h / step;
        if (ow < 40 || oh < 40) return;
        Bitmap bmp = Bitmap.createBitmap(ow, oh, Bitmap.Config.RGB_565);
        int[] px = new int[ow * oh];
        ByteBuffer yBuf = planes[0].getBuffer();
        ByteBuffer uBuf = planes[1].getBuffer();
        ByteBuffer vBuf = planes[2].getBuffer();
        int yRow = planes[0].getRowStride();
        int uvRow = planes[1].getRowStride();
        int uvPix = planes[1].getPixelStride();
        // Motion thumbnail (luma, 80x60-ish) from the same pass.
        int tw = 80, th = Math.max(20, 80 * oh / ow);
        byte[] thumb = new byte[tw * th];
        for (int y = 0; y < oh; y++) {
            int sy = y * step;
            for (int x = 0; x < ow; x++) {
                int sx = x * step;
                int yv = yBuf.get(sy * yRow + sx) & 0xFF;
                int uvIdx = (sy / 2) * uvRow + (sx / 2) * uvPix;
                int uv = uBuf.get(uvIdx) & 0xFF;
                int vv = vBuf.get(uvIdx) & 0xFF;
                int rC = clamp(yv + (int) (1.402 * (vv - 128)));
                int gC = clamp(yv - (int) (0.344 * (uv - 128))
                        - (int) (0.714 * (vv - 128)));
                int bC = clamp(yv + (int) (1.772 * (uv - 128)));
                px[y * ow + x] = 0xFF000000 | (rC << 16) | (gC << 8) | bC;
                int tx = x * tw / ow, ty = y * th / oh;
                thumb[ty * tw + tx] = (byte) yv;
            }
        }
        bmp.setPixels(px, 0, ow, 0, 0, ow, oh);
        int faces = 0;
        try {
            FaceDetector fd = new FaceDetector(ow, oh, 3);
            faces = fd.findFaces(bmp,
                    new FaceDetector.Face[3]);
        } catch (Exception e) {
            Logg.log("face detector: " + detail(e));
        }
        bmp.recycle();
        boolean motion = false;
        if (prevThumb != null && prevThumb.length == thumb.length) {
            long diff = 0;
            for (int i = 0; i < thumb.length; i++)
                diff += Math.abs((thumb[i] & 0xFF)
                        - (prevThumb[i] & 0xFF));
            double mean = diff / (double) thumb.length;
            motion = mean > 6.0; // someone moved in frame
        }
        prevThumb = thumb;
        if (faces > 0) listener.onPresence(true, false);
        else if (motion) listener.onPresence(false, true);
    }

    private static int clamp(int v) {
        return v < 0 ? 0 : v > 255 ? 255 : v;
    }
    static String detail(Exception e) {
        String m = e.getMessage();
        return e.getClass().getSimpleName()
                + (m != null && m.length() > 0 ? ": " + m : "");
    }
}
