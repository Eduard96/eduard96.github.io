package am.eduard.vozduh;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.Image;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.tasks.components.containers.Landmark;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The on-device neural network that sees the hand. Works offline, one frame at a time. */
final class HandAi {
    static final class Hand {
        float[][] world;
        float pinch;
        float[] eye;
        long time;
    }
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private HandLandmarker model;
    volatile boolean busy;
    volatile String error;
    volatile Hand latest;
    volatile long millis;
    private long lastStamp;
    private int[] rgb;

    HandAi(Context c) {
        busy = true;
        worker.execute(() -> {
            try {
                model = HandLandmarker.createFromOptions(c, HandLandmarker.HandLandmarkerOptions.builder()
                    .setBaseOptions(BaseOptions.builder().setModelAssetPath("hand_landmarker.task").build())
                    .setRunningMode(RunningMode.VIDEO).setNumHands(1)
                    .setMinHandDetectionConfidence(0.5f).setMinHandPresenceConfidence(0.5f).setMinTrackingConfidence(0.5f).build());
            } catch (Throwable e) { error = e.getClass().getSimpleName() + " " + e.getMessage(); android.util.Log.e("Vozduh", "hand model", e); }
            busy = false;
        });
    }

    /** Takes ownership of the image and closes it. */
    void submit(Image img, float[] f, float[] c, float[] camT, float[] camQ, int rotation) {
        busy = true;
        long now = System.nanoTime();
        try {
            worker.execute(() -> {
                Bitmap b = null;
                float w = img.getWidth(), h = img.getHeight();
                try { b = upright(img, rotation); } catch (Throwable e) { error = String.valueOf(e); }
                img.close();
                try { if (b != null && model != null) latest = find(b, w, h, f, c, camT, camQ, rotation, now); }
                catch (Throwable e) { error = String.valueOf(e); }
                millis = (System.nanoTime() - now) / 1000000;
                busy = false;
            });
        } catch (Exception e) { img.close(); busy = false; }
    }

    Hand find(Bitmap b, float w, float h, float[] f, float[] c, float[] camT, float[] camQ, int rotation, long now) {
        lastStamp = Math.max(lastStamp + 1, now / 1000000);
        HandLandmarkerResult r = model.detectForVideo(new BitmapImageBuilder(b).build(), lastStamp);
        if (r.landmarks().isEmpty() || r.worldLandmarks().isEmpty()) return null;
        List<NormalizedLandmark> l = r.landmarks().get(0);
        List<Landmark> s = r.worldLandmarks().get(0);
        float[] uv = new float[42], shape = new float[63];
        for (int i = 0; i < 21; i++) {
            float x = l.get(i).x() * b.getWidth(), y = l.get(i).y() * b.getHeight();
            if (rotation == 90) { uv[2 * i] = (x - (h - 1 - c[1])) / f[1]; uv[2 * i + 1] = (y - c[0]) / f[0]; }
            else if (rotation == 270) { uv[2 * i] = (x - c[1]) / f[1]; uv[2 * i + 1] = (y - (w - 1 - c[0])) / f[0]; }
            else { uv[2 * i] = (x - c[0]) / f[0]; uv[2 * i + 1] = (y - c[1]) / f[1]; }
            shape[3 * i] = s.get(i).x();
            shape[3 * i + 1] = s.get(i).y();
            shape[3 * i + 2] = s.get(i).z();
        }
        float[][] p = HandMath.solve(uv, shape);
        if (p == null) return null;
        Hand o = new Hand();
        o.world = new float[21][];
        for (int i = 0; i < 21; i++) {
            float[] a = p[i], q = rotation == 90 ? V.v(a[1], a[0], -a[2]) : rotation == 270 ? V.v(-a[1], -a[0], -a[2]) : V.v(a[0], -a[1], -a[2]);
            o.world[i] = V.add(camT, V.rot(camQ, q));
        }
        float dx = shape[12] - shape[24], dy = shape[13] - shape[25], dz = (shape[14] - shape[26]) * 0.6f;
        o.pinch = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        o.eye = camT;
        o.time = now;
        return o;
    }

    /** Debug check of the network on a still photo. */
    void check(String file) {
        worker.execute(() -> {
            try {
                Bitmap b = android.graphics.BitmapFactory.decodeFile(file);
                if (b == null) { android.util.Log.i("Vozduh", "DEMO photo unreadable " + new java.io.File(file).exists()); return; }
                float w = b.getWidth(), h = b.getHeight();
                Hand x = find(b, w, h, new float[]{w * 0.9f, w * 0.9f}, new float[]{w / 2, h / 2}, V.v(0, 0, 0), new float[]{0, 0, 0, 1}, 0, System.nanoTime());
                android.util.Log.i("Vozduh", "DEMO photo " + (x == null ? "none" : "wrist " + java.util.Arrays.toString(x.world[0]) + " pinch " + x.pinch));
            } catch (Throwable e) { android.util.Log.e("Vozduh", "DEMO photo", e); }
        });
    }

    Bitmap upright(Image img, int rotation) {
        int w = img.getWidth(), h = img.getHeight(), W = rotation % 180 == 0 ? w : h, H = rotation % 180 == 0 ? h : w;
        if (rgb == null || rgb.length != w * h) rgb = new int[w * h];
        Image.Plane[] pl = img.getPlanes();
        byte[] y = bytes(pl[0]), u = bytes(pl[1]), v = bytes(pl[2]);
        int ys = pl[0].getRowStride(), us = pl[1].getRowStride(), up = pl[1].getPixelStride(), vs = pl[2].getRowStride(), vp = pl[2].getPixelStride();
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
            int a = y[j * ys + i] & 255, k = j >> 1, m = i >> 1;
            int b = (u[k * us + m * up] & 255) - 128, d = (v[k * vs + m * vp] & 255) - 128;
            int r = a + (359 * d >> 8), g = a - (88 * b + 183 * d >> 8), l = a + (454 * b >> 8);
            r = r < 0 ? 0 : Math.min(r, 255); g = g < 0 ? 0 : Math.min(g, 255); l = l < 0 ? 0 : Math.min(l, 255);
            int at = rotation == 90 ? i * W + (h - 1 - j) : rotation == 270 ? (w - 1 - i) * W + j : j * W + i;
            rgb[at] = 0xFF000000 | r << 16 | g << 8 | l;
        }
        return Bitmap.createBitmap(rgb, W, H, Bitmap.Config.ARGB_8888);
    }

    private static byte[] bytes(Image.Plane p) {
        ByteBuffer b = p.getBuffer().duplicate();
        b.rewind();
        byte[] r = new byte[b.remaining()];
        b.get(r);
        return r;
    }

    void close() {
        worker.execute(() -> { if (model != null) model.close(); });
        worker.shutdown();
    }
}
