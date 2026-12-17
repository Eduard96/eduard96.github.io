package am.hanis.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.ImageFormat;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.DngCreator;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.location.Location;
import android.media.Image;
import android.media.ImageReader;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Range;
import android.util.Size;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Съёмка: выбор камеры, проверки перед записью, запись видео с данными, подпись, копия в галерею. */
public class CaptureActivity extends Activity {
    private enum State { IDLE, CHECKS, RECORDING, SAVING }

    private TextureView tv;
    private Spinner spinner;
    private CheckBox checksBox;
    private TextView status, timer;
    private View recBtn;
    private CameraManager cm;
    private HandlerThread thread;
    private Handler h;
    private final List<String> camIds = new ArrayList<>();
    private final List<Float> camZooms = new ArrayList<>();
    private float zoom = 1f;
    private final StringBuilder camReport = new StringBuilder();
    private String camId;
    private CameraCharacteristics ch;
    private CameraDevice dev;
    private CameraCaptureSession ses;
    private ImageReader yuv;
    private Surface previewSurface;
    private CaptureRequest.Builder rb;
    private volatile CaptureResult last;
    private volatile State state = State.IDLE;

    // данные проверок
    private volatile String collect = "none";
    private volatile int flashPhase;
    private long tChecks;
    private final List<Analyzer.Frame> flashFrames = Collections.synchronizedList(new ArrayList<>());
    private final double[] focusAcc = new double[48];
    private int focusN;
    private final List<double[][]> flickerProfiles = Collections.synchronizedList(new ArrayList<>());
    private double brightMean = -1, brightP90 = -1;
    private final StringBuilder flashCsv = new StringBuilder();
    private final List<String> results = new ArrayList<>();

    // запись
    private File dir;
    private MediaRecorder mr;
    private long recStart;
    private final StringBuilder frameMeta = new StringBuilder();
    private Probes.SensorLog sensors;
    private Probes.Places places;
    private Size videoSize;

    // параллакс во время записи
    private Parallax par;
    private HandlerThread parThread;
    private Handler ph;
    private android.graphics.Bitmap pbmp;
    private int[] ppix;
    private Views.Challenge chView;
    private int shownCh = -1;
    private final java.util.concurrent.atomic.AtomicBoolean busy = new java.util.concurrent.atomic.AtomicBoolean(false);
    private long resultUntil;
    private android.hardware.SensorManager sm;
    private final android.hardware.SensorEventListener motion = new android.hardware.SensorEventListener() {
        @Override public void onSensorChanged(android.hardware.SensorEvent e) {
            Parallax pp = par;
            if (pp == null) return;
            if (e.sensor.getType() == android.hardware.Sensor.TYPE_GYROSCOPE) pp.gyro(e.timestamp, e.values[0], e.values[1]);
            else pp.accel(e.timestamp, e.values[0], e.values[1], e.values[2]);
        }
        @Override public void onAccuracyChanged(android.hardware.Sensor s, int a) { }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        cm = (CameraManager) getSystemService(CAMERA_SERVICE);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        tv = new TextureView(this);
        root.addView(tv);
        chView = new Views.Challenge(this);
        root.addView(chView, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = Ui.column(this);
        top.setBackgroundColor(Color.argb(150, 0, 0, 0));
        int p = Ui.dp(this, 12);
        top.setPadding(p, Ui.dp(this, 28), p, p);
        spinner = new Spinner(this);
        spinner.setBackground(Ui.round(this, Ui.CARD, Ui.LINE, 10));
        top.addView(spinner);
        checksBox = new CheckBox(this);
        checksBox.setText("Глубокие проверки перед записью (≈8 с, держите неподвижно)");
        checksBox.setTextColor(Ui.TEXT);
        checksBox.setChecked(Social.prefs(this).getBoolean("checks", true));
        checksBox.setOnCheckedChangeListener((bb, on) -> Social.prefs(this).edit().putBoolean("checks", on).apply());
        top.addView(checksBox);
        status = Ui.text(this, "Наведите камеру на сцену", Ui.TEXT, 14);
        top.addView(status);
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        LinearLayout bottom = Ui.column(this);
        bottom.setGravity(Gravity.CENTER_HORIZONTAL);
        bottom.setPadding(0, p, 0, Ui.dp(this, 28));
        timer = Ui.text(this, "", Ui.TEXT, 18);
        timer.setGravity(Gravity.CENTER);
        bottom.addView(timer);
        recBtn = new View(this);
        int s = Ui.dp(this, 76);
        setRecLook(false);
        recBtn.setOnClickListener(v -> onRecTap());
        bottom.addView(recBtn, new LinearLayout.LayoutParams(s, s));
        root.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        setContentView(root);

        try {
            List<String> labels = new ArrayList<>();
            buildCameraList(labels);
            ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, labels);
            spinner.setAdapter(ad);
            spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(AdapterView<?> a, View v, int pos, long id) {
                    if (state != State.IDLE) return;
                    String nid = camIds.get(pos);
                    float nz = camZooms.get(pos);
                    if (!nid.equals(camId) || nz != zoom) { closeCamera(); camId = nid; zoom = nz; openCamera(); }
                }
                @Override public void onNothingSelected(AdapterView<?> a) { }
            });
            if (!camIds.isEmpty()) { camId = camIds.get(0); zoom = camZooms.get(0); }
            status.setText("Вариантов камер: " + camIds.size() + ". Список — сверху. Наведите камеру на сцену.");
        } catch (Exception e) {
            status.setText("Камеры недоступны: " + e.getMessage());
        }
    }


    /**
     * Все камеры, до которых можно дотянуться: официальный список, перебор скрытых номеров 0–15,
     * физические камеры внутри логических, и зум ниже 1× (телефон сам переключается на широкоугольную).
     */
    private void buildCameraList(List<String> labels) throws Exception {
        java.util.LinkedHashSet<String> ids = new java.util.LinkedHashSet<>(Arrays.asList(cm.getCameraIdList()));
        camReport.append("официальный список: ").append(ids).append('\n');
        for (int i = 0; i <= 15; i++) {
            String id = String.valueOf(i);
            if (ids.contains(id)) continue;
            try { cm.getCameraCharacteristics(id); ids.add(id); camReport.append("скрытая камера найдена: ").append(id).append('\n'); } catch (Exception ignored) { }
        }
        for (String id : new ArrayList<>(ids)) {
            try {
                java.util.Set<String> ph = cm.getCameraCharacteristics(id).getPhysicalCameraIds();
                for (String p : ph) if (ids.add(p)) camReport.append("физическая камера внутри ").append(id).append(": ").append(p).append('\n');
            } catch (Exception ignored) { }
        }
        Float mainFocal = null;
        for (String id : ids) {
            CameraCharacteristics c;
            try { c = cm.getCameraCharacteristics(id); } catch (Exception e) { continue; }
            Integer f = c.get(CameraCharacteristics.LENS_FACING);
            float[] fl = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
            float focal = fl != null && fl.length > 0 ? fl[0] : 0f;
            boolean front = f != null && f == CameraMetadata.LENS_FACING_FRONT;
            if (!front && mainFocal == null) mainFocal = focal;
            String kind = front ? "Фронтальная" : mainFocal != null && focal < mainFocal * 0.8f ? "Широкоугольная" : mainFocal != null && focal > mainFocal * 1.4f ? "Телевик/макро" : "Задняя";
            camIds.add(id);
            camZooms.add(1f);
            labels.add(String.format(Locale.US, "%s · камера %s · %.1f мм", kind, id, focal));
            Range<Float> zr = android.os.Build.VERSION.SDK_INT >= 30 ? c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE) : null;
            camReport.append("камера ").append(id).append(": ").append(kind).append(String.format(Locale.US, ", %.2f мм", focal))
                    .append(", зум ").append(zr).append('\n');
            if (zr != null && zr.getLower() < 0.95f) {
                camIds.add(id);
                camZooms.add(zr.getLower());
                labels.add(String.format(Locale.US, "Широкоугольная через зум %.1f× · камера %s", zr.getLower(), id));
            }
            if (zr != null && zr.getUpper() >= 2f && !front) {
                camIds.add(id);
                camZooms.add(2f);
                labels.add(String.format(Locale.US, "Задняя 2× · камера %s", id));
            }
        }
    }

    private void applyZoom(CaptureRequest.Builder b) {
        if (android.os.Build.VERSION.SDK_INT >= 30 && zoom != 1f) b.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom);
    }

    private void setRecLook(boolean recording) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(recording ? android.graphics.drawable.GradientDrawable.RECTANGLE : android.graphics.drawable.GradientDrawable.OVAL);
        if (recording) g.setCornerRadius(Ui.dp(this, 14));
        g.setColor(Ui.BAD);
        g.setStroke(Ui.dp(this, 5), Color.WHITE);
        recBtn.setBackground(g);
    }

    private void say(String s) { runOnUiThread(() -> status.setText(s)); }

    @Override
    protected void onResume() {
        super.onResume();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(MainActivity.wanted(), 5);
            return;
        }
        thread = new HandlerThread("cam");
        thread.start();
        h = new Handler(thread.getLooper());
        sensors = new Probes.SensorLog(this);
        places = new Probes.Places(this);
        places.start();
        if (tv.isAvailable()) openCamera();
        else tv.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int hh) { openCamera(); }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int hh) { }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { return true; }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture s) { }
        });
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) recreate();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (state == State.RECORDING) stopRecording();
        if (places != null) places.stop();
        if (state != State.SAVING) closeCamera();
        if (thread != null) thread.quitSafely();
    }

    // ---------- камера ----------
    private void openCamera() {
        if (camId == null || h == null) return;
        try {
            ch = cm.getCameraCharacteristics(camId);
            cm.openCamera(camId, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice d) { dev = d; startPreviewSession(); }
                @Override public void onDisconnected(CameraDevice d) { d.close(); }
                @Override public void onError(CameraDevice d, int e) { d.close(); say("Ошибка камеры " + e); }
            }, h);
        } catch (Exception e) {
            say("Эту камеру производитель закрыл для приложений: " + e.getMessage());
        }
    }

    private void closeCamera() {
        try { if (ses != null) ses.close(); } catch (Exception ignored) { }
        try { if (dev != null) dev.close(); } catch (Exception ignored) { }
        try { if (yuv != null) yuv.close(); } catch (Exception ignored) { }
        ses = null;
        dev = null;
        yuv = null;
    }

    private Surface preview() {
        if (previewSurface == null) {
            SurfaceTexture st = tv.getSurfaceTexture();
            st.setDefaultBufferSize(1920, 1080);
            previewSurface = new Surface(st);
        }
        return previewSurface;
    }

    @SuppressWarnings("deprecation")
    private CameraCaptureSession session(List<Surface> outs) {
        final CountDownLatch l = new CountDownLatch(1);
        final CameraCaptureSession[] r = new CameraCaptureSession[1];
        try {
            dev.createCaptureSession(outs, new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession s) { r[0] = s; l.countDown(); }
                @Override public void onConfigureFailed(CameraCaptureSession s) { l.countDown(); }
            }, h);
            l.await(5, TimeUnit.SECONDS);
        } catch (Exception e) {
            return null;
        }
        return r[0];
    }

    private void startPreviewSession() {
        new Thread(() -> {
            try {
                yuv = ImageReader.newInstance(640, 480, ImageFormat.YUV_420_888, 4);
                yuv.setOnImageAvailableListener(this::onYuv, h);
                ses = session(Arrays.asList(preview(), yuv.getSurface()));
                if (ses == null) { say("Сессия камеры не настроилась"); return; }
                rb = dev.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                rb.addTarget(preview());
                rb.addTarget(yuv.getSurface());
                rb.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                applyZoom(rb);
                apply();
                say("Готово. Нажмите красную кнопку.");
            } catch (Exception e) {
                say("Превью не запустилось: " + e.getMessage());
            }
        }).start();
    }

    private void apply() {
        try {
            if (ses != null) ses.setRepeatingRequest(rb.build(), new CameraCaptureSession.CaptureCallback() {
                @Override public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, TotalCaptureResult res) {
                    last = res;
                    if (state == State.RECORDING) logMeta(res);
                }
            }, h);
        } catch (Exception ignored) {
        }
    }

    private void logMeta(CaptureResult res) {
        synchronized (frameMeta) {
            frameMeta.append(res.get(CaptureResult.SENSOR_TIMESTAMP)).append(',')
                    .append(res.get(CaptureResult.SENSOR_EXPOSURE_TIME)).append(',')
                    .append(res.get(CaptureResult.SENSOR_SENSITIVITY)).append(',')
                    .append(res.get(CaptureResult.LENS_FOCUS_DISTANCE)).append(',')
                    .append(res.get(CaptureResult.LENS_APERTURE)).append(',')
                    .append(res.get(CaptureResult.LENS_FOCAL_LENGTH)).append(',')
                    .append(res.get(CaptureResult.CONTROL_AE_STATE)).append(',')
                    .append(res.get(CaptureResult.CONTROL_AF_STATE)).append('\n');
        }
    }

    // ---------- разбор кадров для проверок ----------
    private void onYuv(ImageReader r) {
        Image img = r.acquireLatestImage();
        if (img == null) return;
        try {
            String c = collect;
            if (c.equals("none")) return;
            Image.Plane pl = img.getPlanes()[0];
            ByteBuffer y = pl.getBuffer();
            int row = pl.getRowStride(), pix = pl.getPixelStride(), w = img.getWidth(), hh = img.getHeight();
            if (c.equals("flicker")) {
                double[][] prof = new double[3][hh / 2];
                for (int st = 0; st < 3; st++) {
                    for (int yy = 0; yy < hh / 2; yy++) {
                        double s = 0;
                        int n = 0;
                        for (int dy = 0; dy < 2; dy++)
                            for (int xx = st * w / 3; xx < (st + 1) * w / 3; xx += 4) { s += y.get((yy * 2 + dy) * row + xx * pix) & 0xFF; n++; }
                        prof[st][yy] = s / n;
                    }
                    double[] d = prof[st].clone();
                    for (int i = 0; i < d.length; i++) {
                        double s = 0;
                        int n = 0;
                        for (int j = Math.max(0, i - 10); j <= Math.min(d.length - 1, i + 10); j++) { s += d[j]; n++; }
                        prof[st][i] = d[i] - s / n;
                    }
                }
                flickerProfiles.add(prof);
                return;
            }
            int bw = w / 8, bh = hh / 6;
            double[] v = new double[48];
            for (int by = 0; by < 6; by++)
                for (int bx = 0; bx < 8; bx++) {
                    double s = 0;
                    int n = 0;
                    for (int yy = by * bh + 1; yy < (by + 1) * bh - 2; yy += 2)
                        for (int xx = bx * bw + 1; xx < (bx + 1) * bw - 2; xx += 2) {
                            int a = y.get(yy * row + xx * pix) & 0xFF;
                            if (c.equals("focus")) {
                                int rt = y.get(yy * row + (xx + 2) * pix) & 0xFF, dn = y.get((yy + 2) * row + xx * pix) & 0xFF;
                                s += Math.abs(rt - a) + Math.abs(dn - a);
                            } else s += a;
                            n++;
                        }
                    v[by * 8 + bx] = s / Math.max(n, 1);
                }
            if (c.equals("flash")) {
                long t = SystemClock.elapsedRealtime() - tChecks;
                flashFrames.add(new Analyzer.Frame(t, flashPhase, v));
                StringBuilder ln = new StringBuilder().append(t).append(',').append(flashPhase);
                for (double d : v) ln.append(',').append(String.format(Locale.US, "%.2f", d));
                synchronized (flashCsv) { flashCsv.append(ln).append('\n'); }
            } else if (c.equals("focus")) {
                synchronized (focusAcc) { for (int i = 0; i < 48; i++) focusAcc[i] += v[i]; focusN++; }
            } else if (c.equals("bright")) {
                double m = 0;
                for (double d : v) m += d / 48;
                double[] s = v.clone();
                Arrays.sort(s);
                brightMean = m;
                brightP90 = s[43];
            }
        } finally {
            img.close();
        }
    }

    // ---------- кнопка ----------
    private void onRecTap() {
        if (state == State.IDLE && ses != null) {
            state = State.CHECKS;
            spinner.setEnabled(false);
            checksBox.setEnabled(false);
            dir = Util.newCapture(this, "video");
            new Thread(this::checksThenRecord).start();
        } else if (state == State.RECORDING) {
            long rel = SystemClock.elapsedRealtime() - recStart;
            if (rel < Parallax.totalMs()) {
                android.widget.Toast.makeText(this, "Ещё немного: выполните движения по стрелкам", android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            stopRecording();
        }
    }

    private boolean hasCap(int cap) {
        int[] caps = ch.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
        if (caps != null) for (int x : caps) if (x == cap) return true;
        return false;
    }

    private void checksThenRecord() {
        results.clear();
        try {
            if (checksBox.isChecked()) runChecks();
        } catch (Exception e) {
            results.add(Analyzer.line("na", "Проверки", "сбой: " + e));
        }
        Util.writeText(new File(dir, "checks/summary.txt"), String.join("\n", results));
        startRecording();
    }

    private void runChecks() throws Exception {
        tChecks = SystemClock.elapsedRealtime();
        boolean manual = hasCap(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR);
        boolean flash = Boolean.TRUE.equals(ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE));

        say("Проверки · яркость сцены…");
        collect = "bright";
        Thread.sleep(500);
        collect = "none";
        CaptureResult r0 = last;
        Location loc = places.best();
        double sunEl = Double.NaN;
        if (loc != null) sunEl = Util.sun(loc.getLatitude(), loc.getLongitude(), System.currentTimeMillis())[0];
        Long exp = r0 == null ? null : r0.get(CaptureResult.SENSOR_EXPOSURE_TIME);
        Integer iso = r0 == null ? null : r0.get(CaptureResult.SENSOR_SENSITIVITY);
        Float ap = r0 == null ? null : r0.get(CaptureResult.LENS_APERTURE);
        results.add(Analyzer.brightness(brightMean, brightP90, exp == null ? 0 : exp, iso == null ? 0 : iso, ap == null ? 0 : ap, sunEl));

        if (flash) {
            say("Проверки · вспышка: держите неподвижно");
            rb.set(CaptureRequest.CONTROL_AE_LOCK, true);
            rb.set(CaptureRequest.CONTROL_AWB_LOCK, true);
            apply();
            Thread.sleep(400);
            CaptureResult rl = last;
            Integer ae = rl == null ? null : rl.get(CaptureResult.CONTROL_AE_STATE);
            boolean locked = ae != null && ae == CaptureResult.CONTROL_AE_STATE_LOCKED;
            synchronized (flashCsv) { flashCsv.append("t_ms,phase"); for (int i = 0; i < 48; i++) flashCsv.append(",b").append(i); flashCsv.append('\n'); }
            collect = "flash";
            for (int k : new int[]{0, 1, 0, 1, 0}) {
                flashPhase = k;
                rb.set(CaptureRequest.FLASH_MODE, k == 1 ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
                apply();
                Thread.sleep(450);
            }
            long holdStart = SystemClock.elapsedRealtime() - tChecks;
            flashPhase = 2;
            rb.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH);
            apply();
            Thread.sleep(2500);
            flashPhase = 0;
            rb.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF);
            apply();
            Thread.sleep(300);
            collect = "none";
            rb.set(CaptureRequest.CONTROL_AE_LOCK, false);
            rb.set(CaptureRequest.CONTROL_AWB_LOCK, false);
            apply();
            synchronized (flashCsv) { Util.writeText(new File(dir, "checks/flash.csv"), flashCsv.toString()); }
            results.addAll(Analyzer.flash(new ArrayList<>(flashFrames), holdStart, 2500, locked));
        } else results.add(Analyzer.line("na", "Ответ на наш свет", "у этой камеры нет вспышки"));

        Float minF = ch.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
        if (manual && minF != null && minF > 0) {
            say("Проверки · прогон фокуса…");
            rb.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF);
            List<double[]> sharp = new ArrayList<>();
            List<Float> dio = new ArrayList<>();
            StringBuilder fcsv = new StringBuilder("diopters");
            for (int i = 0; i < 48; i++) fcsv.append(",b").append(i);
            fcsv.append('\n');
            int steps = 12;
            for (int i = 0; i <= steps; i++) {
                float d = minF * i / steps;
                rb.set(CaptureRequest.LENS_FOCUS_DISTANCE, d);
                apply();
                Thread.sleep(180);
                synchronized (focusAcc) { Arrays.fill(focusAcc, 0); focusN = 0; }
                collect = "focus";
                Thread.sleep(220);
                collect = "none";
                double[] a = new double[48];
                synchronized (focusAcc) { for (int k = 0; k < 48; k++) a[k] = focusAcc[k] / Math.max(focusN, 1); }
                sharp.add(a);
                dio.add(d);
                fcsv.append(d);
                for (double x : a) fcsv.append(',').append(String.format(Locale.US, "%.2f", x));
                fcsv.append('\n');
            }
            rb.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            apply();
            StringBuilder map = new StringBuilder();
            results.addAll(Analyzer.focus(sharp, dio, map));
            Util.writeText(new File(dir, "checks/focus.csv"), fcsv.toString());
            Util.writeText(new File(dir, "checks/focus_map_cm.txt"), map.toString());
        } else results.add(Analyzer.line("na", "Глубина по фокусу", "у этой камеры нет ручного фокуса"));

        Range<Long> er = ch.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE);
        Range<Integer> ir = ch.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE);
        if (manual && er != null && ir != null) {
            say("Проверки · короткая выдержка (полосы мерцания)…");
            rb.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF);
            rb.set(CaptureRequest.SENSOR_EXPOSURE_TIME, Math.max(er.getLower(), 500_000L));
            rb.set(CaptureRequest.SENSOR_SENSITIVITY, Math.max(ir.getLower(), Math.min(ir.getUpper(), 1600)));
            rb.set(CaptureRequest.SENSOR_FRAME_DURATION, 33_333_333L);
            apply();
            Thread.sleep(350);
            flickerProfiles.clear();
            collect = "flicker";
            Thread.sleep(700);
            collect = "none";
            rb.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
            apply();
            results.addAll(Analyzer.flicker(new ArrayList<>(flickerProfiles), true));
        } else results.add(Analyzer.line("na", "Полосы мерцания", "камера не даёт ручную выдержку"));

        say("Проверки · полный кадр и RAW…");
        results.add(stills());

        say("Проверки · ультразвуковое эхо…");
        String echo = Probes.echo(this, new File(dir, "checks/echo.pcm"));
        Util.writeText(new File(dir, "checks/echo.json"), echo);
        if (echo.contains("\"ok\"")) {
            int a = echo.indexOf("echo_cm\":[") + 10, b = echo.indexOf(']', a);
            String list = echo.substring(a, b);
            results.add(Analyzer.line(list.isEmpty() ? "warn" : "ok", "Ультразвуковое эхо", list.isEmpty() ? "эхо слабое: открытое место или тихий динамик" : "отражения на расстояниях " + list + " см: вокруг настоящее пространство"));
        } else if (echo.contains("\"noisy\"")) results.add(Analyzer.line("warn", "Ультразвуковое эхо", "слишком много пиков — это помехи, а не отражения; результат ненадёжен"));
        else results.add(Analyzer.line("na", "Ультразвуковое эхо", "динамик/микрофон не передают ультразвук: " + echo));

        say("Проверки · радиосреда…");
        String radio = Probes.radioJson(this);
        Util.writeText(new File(dir, "checks/radio.json"), radio);
        int wifi = radio.split("\"bssid\"").length - 1, cells = radio.split("CellInfo").length - 1;
        results.add(Analyzer.line(wifi + cells > 0 ? "ok" : "na", "Радиосреда", wifi + " Wi-Fi-точек и " + cells + " сотовых вышек записано; сервер сверит их с местом" + (wifi == 0 ? ". Wi-Fi-точек 0: включите Wi-Fi (подключаться не нужно)" : "")));
    }

    /** Полный кадр JPEG и RAW (DNG) в отдельной сессии. */
    private String stills() {
        try {
            ses.close();
            ses = null;
            StreamConfigurationMap map = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size jpg = maxSize(map.getOutputSizes(ImageFormat.JPEG));
            boolean raw = hasCap(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW) && map.getOutputSizes(ImageFormat.RAW_SENSOR) != null;
            ImageReader jr = ImageReader.newInstance(jpg.getWidth(), jpg.getHeight(), ImageFormat.JPEG, 2);
            ImageReader rr = null;
            List<Surface> outs = new ArrayList<>(Arrays.asList(preview(), jr.getSurface()));
            if (raw) {
                Size rs = maxSize(map.getOutputSizes(ImageFormat.RAW_SENSOR));
                rr = ImageReader.newInstance(rs.getWidth(), rs.getHeight(), ImageFormat.RAW_SENSOR, 2);
                outs.add(rr.getSurface());
            }
            CameraCaptureSession s2 = session(outs);
            if (s2 == null && rr != null) {
                rr.close();
                rr = null;
                raw = false;
                s2 = session(Arrays.asList(preview(), jr.getSurface()));
            }
            if (s2 == null) { jr.close(); reopenPreview(); return Analyzer.line("na", "Полный кадр и RAW", "сессия не настроилась"); }
            final CountDownLatch got = new CountDownLatch(raw ? 3 : 2);
            final Image[] rawImg = new Image[1];
            final TotalCaptureResult[] res = new TotalCaptureResult[1];
            jr.setOnImageAvailableListener(x -> {
                Image im = x.acquireNextImage();
                if (im == null) return;
                ByteBuffer bb = im.getPlanes()[0].getBuffer();
                byte[] d = new byte[bb.remaining()];
                bb.get(d);
                im.close();
                Util.writeBytes(new File(dir, "checks/full.jpg"), d);
                got.countDown();
            }, h);
            if (rr != null) rr.setOnImageAvailableListener(x -> { rawImg[0] = x.acquireNextImage(); got.countDown(); }, h);
            CaptureRequest.Builder sb = dev.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            sb.addTarget(jr.getSurface());
            if (rr != null) sb.addTarget(rr.getSurface());
            sb.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            applyZoom(sb);
            CaptureRequest.Builder pv = dev.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            pv.addTarget(preview());
            applyZoom(pv);
            s2.setRepeatingRequest(pv.build(), null, h);
            Thread.sleep(500);
            s2.capture(sb.build(), new CameraCaptureSession.CaptureCallback() {
                @Override public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, TotalCaptureResult t) { res[0] = t; got.countDown(); }
            }, h);
            boolean ok = got.await(6, TimeUnit.SECONDS);
            String rawNote = "";
            if (rawImg[0] != null && res[0] != null) {
                try (FileOutputStream o = new FileOutputStream(new File(dir, "checks/raw.dng"))) {
                    new DngCreator(ch, res[0]).writeImage(o, rawImg[0]);
                    rawNote = " и RAW (DNG)";
                } catch (Exception e) {
                    rawNote = "; RAW не записался: " + e.getMessage();
                }
                rawImg[0].close();
            }
            s2.close();
            jr.close();
            if (rr != null) rr.close();
            reopenPreview();
            return Analyzer.line(ok ? "info" : "warn", "Полный кадр и RAW",
                    (ok ? "сохранены полный кадр " + jpg.getWidth() + "×" + jpg.getHeight() + rawNote : "снимок не пришёл вовремя" + rawNote)
                            + " — для поиска решётки пикселей и цветовых каналов на сервере");
        } catch (Exception e) {
            reopenPreview();
            return Analyzer.line("na", "Полный кадр и RAW", "сбой: " + e.getMessage());
        }
    }

    private static Size maxSize(Size[] a) {
        Size best = a[0];
        for (Size s : a) if ((long) s.getWidth() * s.getHeight() > (long) best.getWidth() * best.getHeight()) best = s;
        return best;
    }

    private void reopenPreview() {
        try {
            if (yuv == null) {
                yuv = ImageReader.newInstance(640, 480, ImageFormat.YUV_420_888, 4);
                yuv.setOnImageAvailableListener(this::onYuv, h);
            }
            ses = session(Arrays.asList(preview(), yuv.getSurface()));
            apply();
        } catch (Exception ignored) {
        }
    }

    // ---------- запись видео ----------
    private void startRecording() {
        try {
            say("Запись… Нажмите квадрат, чтобы остановить.");
            if (ses != null) ses.close();
            ses = null;
            StreamConfigurationMap map = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size[] vs = map.getOutputSizes(MediaRecorder.class);
            videoSize = vs[0];
            for (Size s : vs) if (s.getWidth() == 1920 && s.getHeight() == 1080) videoSize = s;
            if (videoSize.getWidth() != 1920) for (Size s : vs) if (s.getWidth() <= 1920 && (long) s.getWidth() * s.getHeight() > (long) videoSize.getWidth() * videoSize.getHeight()) videoSize = s;
            boolean audio = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
            mr = android.os.Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(this) : newLegacyRecorder();
            if (audio) mr.setAudioSource(MediaRecorder.AudioSource.CAMCORDER);
            mr.setVideoSource(MediaRecorder.VideoSource.SURFACE);
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            mr.setOutputFile(new File(dir, "video.mp4").getAbsolutePath());
            mr.setVideoEncodingBitRate(14_000_000);
            mr.setVideoFrameRate(30);
            mr.setVideoSize(videoSize.getWidth(), videoSize.getHeight());
            mr.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
            if (audio) {
                mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                mr.setAudioEncodingBitRate(128_000);
                mr.setAudioSamplingRate(48000);
            }
            Integer so = ch.get(CameraCharacteristics.SENSOR_ORIENTATION);
            mr.setOrientationHint(so == null ? 90 : so);
            mr.prepare();
            ses = session(Arrays.asList(preview(), mr.getSurface()));
            if (ses == null) throw new IllegalStateException("сессия записи не настроилась");
            rb = dev.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
            rb.addTarget(preview());
            rb.addTarget(mr.getSurface());
            rb.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
            applyZoom(rb);
            synchronized (frameMeta) { frameMeta.setLength(0); frameMeta.append("t_ns,exposure_ns,iso,focus_diopters,aperture,focal_mm,ae_state,af_state\n"); }
            state = State.RECORDING;
            sensors.start();
            apply();
            mr.start();
            recStart = SystemClock.elapsedRealtime();
            startParallax();
            runOnUiThread(() -> { setRecLook(true); tick(); sample(); });
        } catch (Exception e) {
            say("Запись не началась: " + e.getMessage());
            state = State.IDLE;
            runOnUiThread(() -> { spinner.setEnabled(true); checksBox.setEnabled(true); });
            reopenPreview();
        }
    }

    // ---------- параллакс ----------
    private void startParallax() {
        Integer facing = ch.get(CameraCharacteristics.LENS_FACING);
        par = new Parallax(facing != null && facing == CameraMetadata.LENS_FACING_FRONT, recStart);
        parThread = new HandlerThread("parallax");
        parThread.start();
        ph = new Handler(parThread.getLooper());
        if (pbmp == null) { pbmp = android.graphics.Bitmap.createBitmap(Parallax.W, Parallax.H, android.graphics.Bitmap.Config.ARGB_8888); ppix = new int[Parallax.W * Parallax.H]; }
        sm = (android.hardware.SensorManager) getSystemService(SENSOR_SERVICE);
        android.hardware.Sensor g = sm.getDefaultSensor(android.hardware.Sensor.TYPE_GYROSCOPE);
        android.hardware.Sensor a = sm.getDefaultSensor(android.hardware.Sensor.TYPE_LINEAR_ACCELERATION);
        if (g != null) sm.registerListener(motion, g, android.hardware.SensorManager.SENSOR_DELAY_GAME, ph);
        if (a != null) sm.registerListener(motion, a, android.hardware.SensorManager.SENSOR_DELAY_GAME, ph);
        shownCh = -1;
        resultUntil = 0;
        busy.set(false);
    }

    /** Кадр для параллакса ≈ 9 раз в секунду + стрелка команды. */
    private void sample() {
        if (state != State.RECORDING || par == null) { chView.dir = -1; chView.result = -1; chView.invalidate(); return; }
        long now = SystemClock.elapsedRealtime(), rel = now - recStart;
        try {
            tv.getBitmap(pbmp);
            pbmp.getPixels(ppix, 0, Parallax.W, 0, 0, Parallax.W, Parallax.H);
            if (!busy.get()) {
                busy.set(true);
                final int[] copy = ppix.clone();
                final Parallax pp = par;
                ph.post(() -> { try { pp.frame(copy, now); } finally { busy.set(false); } });
            }
        } catch (Exception ignored) { }
        float[] prog = new float[1];
        int i = Parallax.active(rel, prog);
        if (i >= 0) {
            chView.dir = par.seq[i];
            chView.progress = prog[0];
            chView.text = "Сдвиньте телефон " + Parallax.DIR_NAMES[par.seq[i]];
            chView.result = -1;
            shownCh = i;
        } else {
            chView.dir = -1;
            if (shownCh >= 0 && par.chResult[shownCh] >= 0) {
                chView.result = par.chResult[shownCh];
                resultUntil = now + 700;
                shownCh = -1;
            }
            if (now > resultUntil) chView.result = -1;
            if (rel < Parallax.LEAD_MS) { chView.result = -1; }
        }
        chView.invalidate();
        long left = Parallax.totalMs() - rel;
        if (left > 0) status.setText(i >= 0 ? "Команда " + (i + 1) + " из " + Parallax.N_CH + ": двигайте телефон по стрелке" : "Приготовьтесь: сейчас появится стрелка");
        else status.setText("Готово. Можно остановить запись квадратом.");
        timer.postDelayed(this::sample, 110);
    }

    /** Остановка параллакса и итог (ждёт рабочий поток). */
    private Parallax.Report finishParallax() {
        if (par == null) return null;
        try { sm.unregisterListener(motion); } catch (Exception ignored) { }
        final Parallax.Report[] r = new Parallax.Report[1];
        final CountDownLatch l = new CountDownLatch(1);
        final Parallax pp = par;
        ph.post(() -> { try { r[0] = pp.finish(); } catch (Exception ignored) { } l.countDown(); });
        try { l.await(5, TimeUnit.SECONDS); } catch (Exception ignored) { }
        Util.writeText(new File(dir, "motion.csv"), pp.csv.toString());
        parThread.quitSafely();
        par = null;
        return r[0];
    }

    @SuppressWarnings("deprecation")
    private static MediaRecorder newLegacyRecorder() { return new MediaRecorder(); }

    private void tick() {
        if (state != State.RECORDING) { timer.setText(""); return; }
        long s = (SystemClock.elapsedRealtime() - recStart) / 1000;
        timer.setText(String.format(Locale.US, "● %d:%02d", s / 60, s % 60));
        timer.postDelayed(this::tick, 500);
    }

    private void stopRecording() {
        if (state != State.RECORDING) return;
        state = State.SAVING;
        long durMs = SystemClock.elapsedRealtime() - recStart;
        try { ses.stopRepeating(); } catch (Exception ignored) { }
        try { mr.stop(); } catch (Exception ignored) { }
        mr.release();
        mr = null;
        sensors.stop();
        setRecLook(false);
        say("Сохраняю и подписываю…");
        final File d = dir;
        final float lux = sensors.lux(), az = sensors.azimuthDeg();
        final Location loc = places.best();
        new Thread(() -> {
            Parallax.Report pr = finishParallax();
            if (pr != null) {
                Util.writeText(new File(d, "parallax.json"), pr.json);
                Util.writeText(new File(d, "checks/parallax_lines.txt"), String.join("\n", pr.lines));
                String old = Util.readText(new File(d, "checks/summary.txt")).trim();
                Util.writeText(new File(d, "checks/summary.txt"), String.join("\n", pr.lines) + (old.isEmpty() ? "" : "\n" + old));
            }
            synchronized (frameMeta) { Util.writeText(new File(d, "frames_meta.csv"), frameMeta.toString()); }
            Util.writeText(new File(d, "sensors.csv"), sensors.csv());
            Util.writeText(new File(d, "location.json"), places.json());
            double[] sun = loc == null ? null : Util.sun(loc.getLatitude(), loc.getLongitude(), System.currentTimeMillis());
            Integer facing = ch.get(CameraCharacteristics.LENS_FACING);
            String cap = String.format(Locale.US,
                    "{\"camera_id\":\"%s\",\"zoom\":" + zoom + ",\"facing\":\"%s\",\"video\":\"%dx%d\",\"duration_ms\":%d,\"checks\":%b,\"lux\":%.1f,\"azimuth_deg\":%.1f,\"location\":%s,\"sun\":%s}",
                    camId, facing != null && facing == CameraMetadata.LENS_FACING_FRONT ? "front" : "back", videoSize.getWidth(), videoSize.getHeight(), durMs,
                    checksBox.isChecked(), lux, az,
                    loc == null ? "null" : String.format(Locale.US, "{\"lat\":%.6f,\"lon\":%.6f,\"acc\":%.1f}", loc.getLatitude(), loc.getLongitude(), loc.getAccuracy()),
                    sun == null ? "null" : String.format(Locale.US, "{\"elevation\":%.1f,\"azimuth\":%.1f}", sun[0], sun[1]));
            Util.writeText(new File(d, "capture.json"), cap);
            Util.writeText(new File(d, "checks/cameras_found.txt"), camReport + "выбрано: камера " + camId + ", зум " + zoom + "\n");
            if (sun != null && !Float.isNaN(az)) {
                List<String> extra = new ArrayList<>(Arrays.asList(Util.readText(new File(d, "checks/summary.txt")).split("\n")));
                extra.add(Analyzer.line("info", "Солнце и компас", String.format(Locale.US, "солнце: высота %.0f°, азимут %.0f°; телефон смотрел ≈ %.0f°; сервер сверит с тенями в кадре", sun[0], sun[1], az)));
                Util.writeText(new File(d, "checks/summary.txt"), String.join("\n", extra));
            }
            String proof = Prover.sign(d, cap);
            Uri g = Util.saveToGallery(this, new File(d, "video.mp4"), "HANIS_" + d.getName() + ".mp4");
            if (g != null) Util.writeText(new File(d, "gallery_uri.txt"), g.toString());
            runOnUiThread(() -> {
                state = State.IDLE;
                spinner.setEnabled(true);
                checksBox.setEnabled(true);
                Social.Post post = Social.load(this, d);
                post.created = System.currentTimeMillis();
                Social.save(post);
                Intent it = new Intent(this, PostActivity.class);
                it.putExtra("dir", d.getAbsolutePath());
                it.putExtra("fresh", true);
                startActivity(it);
                finish();
            });
        }).start();
    }
}
