package am.hanis.capture;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.ImageFormat;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Range;
import android.util.Size;
import android.util.SizeF;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Проверки камеры через Camera2 (то, что браузер скрывает):
 * паспорт всех камер, вспышка с фиксированной экспозицией и настоящими ISO/выдержкой,
 * прогон фокуса от бесконечности до минимума (глубина по резкости), снимок двумя физическими камерами одновременно.
 */
public class CameraChecksActivity extends Activity {
    private TextureView preview;
    private TextView status;
    private Button go;
    private CameraManager cm;
    private HandlerThread thread;
    private Handler h;
    private CameraDevice dev;
    private CameraCaptureSession ses;
    private ImageReader reader;
    private CaptureRequest.Builder rb;
    private String camId;
    private CameraCharacteristics chars;

    private volatile String phase = "idle";
    private volatile boolean torchOn;
    private volatile float focusCmd = -1;
    private volatile CaptureResult last;
    private final StringBuilder flashCsv = new StringBuilder();
    private final StringBuilder focusCsv = new StringBuilder();
    private final StringBuilder log = new StringBuilder();
    private File dir;
    private long t0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this);
        preview = new TextureView(this);
        root.addView(preview);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.argb(170, 0, 0, 0));
        panel.setPadding(30, 30, 30, 30);
        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(15);
        status.setText("Наведите камеру и нажмите «Начать». Держите телефон неподвижно ~12 секунд.");
        panel.addView(status);
        go = new Button(this);
        go.setText("Начать проверки");
        go.setAllCaps(false);
        go.setOnClickListener(v -> {
            go.setEnabled(false);
            new Thread(this::runChecks).start();
        });
        panel.addView(go);
        root.addView(panel, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        setContentView(root);
        cm = (CameraManager) getSystemService(CAMERA_SERVICE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 3);
            return;
        }
        thread = new HandlerThread("cam");
        thread.start();
        h = new Handler(thread.getLooper());
        if (preview.isAvailable()) openCamera();
        else preview.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int hh) { openCamera(); }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int hh) { }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { return true; }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture s) { }
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        closeAll();
        if (thread != null) thread.quitSafely();
    }

    private void closeAll() {
        try { if (ses != null) ses.close(); } catch (Exception ignored) { }
        try { if (dev != null) dev.close(); } catch (Exception ignored) { }
        try { if (reader != null) reader.close(); } catch (Exception ignored) { }
        ses = null;
        dev = null;
        reader = null;
    }

    private void say(String s) {
        runOnUiThread(() -> status.setText(s));
    }

    private void log(String s) {
        synchronized (log) { log.append(s).append('\n'); }
    }

    // ---------- выбор и открытие камеры ----------
    private String chooseBackCamera() throws CameraAccessException {
        String first = null;
        for (String id : cm.getCameraIdList()) {
            CameraCharacteristics c = cm.getCameraCharacteristics(id);
            Integer f = c.get(CameraCharacteristics.LENS_FACING);
            if (f == null || f != CameraMetadata.LENS_FACING_BACK) continue;
            if (first == null) first = id;
            int[] caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
            if (caps != null) for (int cap : caps)
                if (cap == CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA) return id;
        }
        return first;
    }

    private void openCamera() {
        try {
            camId = chooseBackCamera();
            if (camId == null) { say("Задняя камера не найдена"); return; }
            chars = cm.getCameraCharacteristics(camId);
            cm.openCamera(camId, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice d) { dev = d; startPreview(); }
                @Override public void onDisconnected(CameraDevice d) { d.close(); }
                @Override public void onError(CameraDevice d, int e) { d.close(); say("Ошибка камеры: " + e); }
            }, h);
        } catch (SecurityException | CameraAccessException e) {
            say("Камера недоступна: " + e.getMessage());
        }
    }

    @SuppressWarnings("deprecation")
    private void startPreview() {
        try {
            SurfaceTexture st = preview.getSurfaceTexture();
            st.setDefaultBufferSize(1280, 720);
            Surface ps = new Surface(st);
            reader = ImageReader.newInstance(640, 480, ImageFormat.YUV_420_888, 4);
            reader.setOnImageAvailableListener(this::onImage, h);
            dev.createCaptureSession(Arrays.asList(ps, reader.getSurface()), new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession s) {
                    ses = s;
                    try {
                        rb = dev.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                        rb.addTarget(ps);
                        rb.addTarget(reader.getSurface());
                        rb.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                        apply();
                    } catch (CameraAccessException e) {
                        say("Не удалось запустить превью: " + e.getMessage());
                    }
                }
                @Override public void onConfigureFailed(CameraCaptureSession s) { say("Сессия камеры не настроилась"); }
            }, h);
        } catch (Exception e) {
            say("Превью не запустилось: " + e.getMessage());
        }
    }

    private void apply() {
        try {
            if (ses != null) ses.setRepeatingRequest(rb.build(), new CameraCaptureSession.CaptureCallback() {
                @Override public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, TotalCaptureResult res) { last = res; }
            }, h);
        } catch (Exception e) {
            log("apply: " + e);
        }
    }

    // ---------- разбор кадров ----------
    private void onImage(ImageReader r) {
        Image img = r.acquireLatestImage();
        if (img == null) return;
        try {
            String ph = phase;
            if (!ph.equals("flash") && !ph.equals("focus")) return;
            Image.Plane p = img.getPlanes()[0];
            ByteBuffer y = p.getBuffer();
            int row = p.getRowStride(), pix = p.getPixelStride(), w = img.getWidth(), hh = img.getHeight();
            int bw = w / 8, bh = hh / 6;
            double[] v = new double[48];
            double total = 0;
            for (int by = 0; by < 6; by++)
                for (int bx = 0; bx < 8; bx++) {
                    double s = 0;
                    int n = 0;
                    for (int yy = by * bh + 1; yy < (by + 1) * bh - 2; yy += 2)
                        for (int xx = bx * bw + 1; xx < (bx + 1) * bw - 2; xx += 2) {
                            int a = y.get(yy * row + xx * pix) & 0xFF;
                            if (ph.equals("flash")) s += a;
                            else {
                                int rgt = y.get(yy * row + (xx + 2) * pix) & 0xFF;
                                int dn = y.get((yy + 2) * row + xx * pix) & 0xFF;
                                s += Math.abs(rgt - a) + Math.abs(dn - a);
                            }
                            n++;
                        }
                    v[by * 8 + bx] = s / Math.max(n, 1);
                    total += v[by * 8 + bx];
                }
            CaptureResult res = last;
            Long exp = res == null ? null : res.get(CaptureResult.SENSOR_EXPOSURE_TIME);
            Integer iso = res == null ? null : res.get(CaptureResult.SENSOR_SENSITIVITY);
            Float fd = res == null ? null : res.get(CaptureResult.LENS_FOCUS_DISTANCE);
            Float ap = res == null ? null : res.get(CaptureResult.LENS_APERTURE);
            StringBuilder line = new StringBuilder();
            line.append(img.getTimestamp()).append(',').append(System.currentTimeMillis() - t0).append(',')
                    .append(ph.equals("flash") ? (torchOn ? 1 : 0) : 0).append(',')
                    .append(String.format(Locale.US, "%.4f", focusCmd)).append(',')
                    .append(exp).append(',').append(iso).append(',').append(fd).append(',').append(ap).append(',')
                    .append(String.format(Locale.US, "%.3f", total / 48));
            for (double d : v) line.append(',').append(String.format(Locale.US, "%.2f", d));
            line.append('\n');
            if (ph.equals("flash")) synchronized (flashCsv) { flashCsv.append(line); }
            else synchronized (focusCsv) { focusCsv.append(line); }
        } finally {
            img.close();
        }
    }

    // ---------- сценарий проверок ----------
    private void runChecks() {
        dir = Util.newSession(this, "cam");
        t0 = System.currentTimeMillis();
        String header = "t_ns,t_ms,torch,focus_cmd_diopters,exposure_ns,iso,focus_diopters,aperture,mean";
        StringBuilder hdr = new StringBuilder(header);
        for (int i = 0; i < 48; i++) hdr.append(",b").append(i);
        hdr.append('\n');
        flashCsv.append(hdr);
        focusCsv.append(hdr);
        try {
            say("1/4 · Паспорт всех камер…");
            Util.writeText(new File(dir, "cameras.json"), camerasJson());

            if (ses == null || rb == null) throw new IllegalStateException("превью не запущено");
            say("2/4 · Вспышка: держите неподвижно");
            Thread.sleep(800);
            rb.set(CaptureRequest.CONTROL_AE_LOCK, true);
            rb.set(CaptureRequest.CONTROL_AWB_LOCK, true);
            apply();
            Thread.sleep(400);
            int[] pattern = {0, 1, 0, 1, 0, 1, 0};
            phase = "flash";
            for (int k : pattern) {
                torchOn = k == 1;
                rb.set(CaptureRequest.FLASH_MODE, torchOn ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
                apply();
                Thread.sleep(600);
            }
            phase = "idle";
            torchOn = false;
            rb.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF);
            rb.set(CaptureRequest.CONTROL_AE_LOCK, false);
            rb.set(CaptureRequest.CONTROL_AWB_LOCK, false);
            apply();
            Thread.sleep(500);

            Float minFocus = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
            if (minFocus != null && minFocus > 0 && hasCap(chars, CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)) {
                say("3/4 · Прогон фокуса: держите неподвижно");
                rb.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF);
                int steps = 16;
                for (int i = 0; i <= steps; i++) {
                    focusCmd = minFocus * i / steps;
                    rb.set(CaptureRequest.LENS_FOCUS_DISTANCE, focusCmd);
                    apply();
                    Thread.sleep(150);
                    phase = "focus";
                    Thread.sleep(250);
                    phase = "idle";
                }
                rb.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                apply();
                log("focus sweep: 0.." + minFocus + " diopters, " + (steps + 1) + " steps");
            } else {
                log("focus sweep skipped: minFocus=" + minFocus + ", manual sensor=" + hasCap(chars, CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR));
            }

            say("4/4 · Снимок двумя камерами…");
            dualCapture();
        } catch (Exception e) {
            log("error: " + e);
        }
        phase = "idle";
        synchronized (flashCsv) { Util.writeText(new File(dir, "flash.csv"), flashCsv.toString()); }
        synchronized (focusCsv) { Util.writeText(new File(dir, "focus.csv"), focusCsv.toString()); }
        String meta = "{\n\"kind\":\"camera_checks\",\n\"device\":" + Util.deviceJson()
                + ",\n\"location\":" + Util.lastLocationJson(this)
                + ",\n\"camera_id\":\"" + camId + "\""
                + ",\n\"notes\":\"flash.csv: яркость 48 участков (8x6) при фонарике выкл/вкл с зафиксированной экспозицией; focus.csv: резкость 48 участков при каждом положении фокуса (диоптрии = 1/метры, 0 = бесконечность); phys_*.jpg: одновременный снимок двумя физическими камерами\"\n}";
        Util.writeText(new File(dir, "meta.json"), meta);
        synchronized (log) { Util.writeText(new File(dir, "log.txt"), log.toString()); }
        File zip = Util.zipDir(dir);
        say("Готово: " + zip.getName() + "\nВернитесь назад и нажмите «Отправить последнюю сессию».");
        runOnUiThread(() -> go.setEnabled(true));
    }

    private static boolean hasCap(CameraCharacteristics c, int cap) {
        int[] caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
        if (caps == null) return false;
        for (int x : caps) if (x == cap) return true;
        return false;
    }

    /** Одновременный снимок двумя физическими камерами логической камеры (основная + широкоугольная и т.п.). */
    private void dualCapture() throws Exception {
        Set<String> phys = chars.getPhysicalCameraIds();
        log("physical ids of " + camId + ": " + phys);
        if (phys == null || phys.size() < 2) {
            log("dual capture skipped: fewer than 2 physical cameras exposed");
            return;
        }
        List<String> ids = new ArrayList<>(phys);
        ids = ids.subList(0, 2);
        try { ses.stopRepeating(); } catch (Exception ignored) { }
        ses.close();
        ses = null;
        Thread.sleep(300);

        List<ImageReader> readers = new ArrayList<>();
        List<OutputConfiguration> outs = new ArrayList<>();
        final CountDownLatch got = new CountDownLatch(2);
        for (String pid : ids) {
            CameraCharacteristics pc = cm.getCameraCharacteristics(pid);
            StreamConfigurationMap map = pc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size size = new Size(1920, 1440);
            if (map != null) {
                Size[] sizes = map.getOutputSizes(ImageFormat.JPEG);
                if (sizes != null && sizes.length > 0) {
                    Size best = sizes[sizes.length - 1];
                    for (Size s : sizes) if (s.getWidth() <= 2600 && (best.getWidth() > 2600 || s.getWidth() * s.getHeight() > best.getWidth() * best.getHeight())) best = s;
                    size = best;
                }
            }
            ImageReader ir = ImageReader.newInstance(size.getWidth(), size.getHeight(), ImageFormat.JPEG, 2);
            final String id = pid;
            ir.setOnImageAvailableListener(rr -> {
                Image im = rr.acquireNextImage();
                if (im == null) return;
                ByteBuffer bb = im.getPlanes()[0].getBuffer();
                byte[] data = new byte[bb.remaining()];
                bb.get(data);
                im.close();
                Util.writeBytes(new File(dir, "phys_" + id + ".jpg"), data);
                got.countDown();
            }, h);
            readers.add(ir);
            OutputConfiguration oc = new OutputConfiguration(ir.getSurface());
            oc.setPhysicalCameraId(pid);
            outs.add(oc);
            log("phys " + pid + " jpeg " + size);
        }
        final CountDownLatch ready = new CountDownLatch(1);
        final CameraCaptureSession[] dual = new CameraCaptureSession[1];
        SessionConfiguration sc = new SessionConfiguration(SessionConfiguration.SESSION_REGULAR, outs,
                Executors.newSingleThreadExecutor(), new CameraCaptureSession.StateCallback() {
            @Override public void onConfigured(CameraCaptureSession s) { dual[0] = s; ready.countDown(); }
            @Override public void onConfigureFailed(CameraCaptureSession s) { log("dual session configure failed"); ready.countDown(); }
        });
        dev.createCaptureSession(sc);
        ready.await(5, TimeUnit.SECONDS);
        if (dual[0] == null) {
            log("dual capture not supported on this device");
            for (ImageReader ir : readers) ir.close();
            return;
        }
        CaptureRequest.Builder sb = dev.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
        for (ImageReader ir : readers) sb.addTarget(ir.getSurface());
        sb.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
        dual[0].capture(sb.build(), null, h);
        boolean ok = got.await(6, TimeUnit.SECONDS);
        log("dual capture " + (ok ? "ok" : "timeout"));
        dual[0].close();
        for (ImageReader ir : readers) ir.close();
    }

    // ---------- паспорт камер ----------
    private String camerasJson() {
        StringBuilder sb = new StringBuilder("[\n");
        try {
            List<String> all = new ArrayList<>(Arrays.asList(cm.getCameraIdList()));
            for (String id : cm.getCameraIdList()) {
                Set<String> ph = cm.getCameraCharacteristics(id).getPhysicalCameraIds();
                if (ph != null) for (String p : ph) if (!all.contains(p)) all.add(p);
            }
            boolean first = true;
            for (String id : all) {
                CameraCharacteristics c;
                try { c = cm.getCameraCharacteristics(id); } catch (Exception e) { continue; }
                if (!first) sb.append(",\n");
                first = false;
                sb.append("{\"id\":\"").append(id).append('"');
                Integer f = c.get(CameraCharacteristics.LENS_FACING);
                sb.append(",\"facing\":\"").append(f == null ? "?" : f == 0 ? "front" : f == 1 ? "back" : "external").append('"');
                sb.append(",\"focal_mm\":").append(Arrays.toString(c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)));
                sb.append(",\"apertures\":").append(Arrays.toString(c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)));
                SizeF ps = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
                sb.append(",\"sensor_mm\":\"").append(ps).append('"');
                Size pa = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE);
                sb.append(",\"pixel_array\":\"").append(pa).append('"');
                sb.append(",\"min_focus_diopters\":").append(c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE));
                sb.append(",\"hyperfocal_diopters\":").append(c.get(CameraCharacteristics.LENS_INFO_HYPERFOCAL_DISTANCE));
                sb.append(",\"focus_calibration\":").append(c.get(CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION));
                sb.append(",\"capabilities\":").append(Arrays.toString(c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)));
                sb.append(",\"hardware_level\":").append(c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL));
                sb.append(",\"flash\":").append(c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE));
                Range<Integer> iso = c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE);
                sb.append(",\"iso_range\":\"").append(iso).append('"');
                Range<Long> et = c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE);
                sb.append(",\"exposure_ns_range\":\"").append(et).append('"');
                sb.append(",\"lens_pose_translation_m\":").append(Arrays.toString(c.get(CameraCharacteristics.LENS_POSE_TRANSLATION)));
                sb.append(",\"lens_intrinsics\":").append(Arrays.toString(c.get(CameraCharacteristics.LENS_INTRINSIC_CALIBRATION)));
                Set<String> phys = c.getPhysicalCameraIds();
                sb.append(",\"physical_ids\":\"").append(phys).append("\"}");
            }
        } catch (Exception e) {
            log("cameras json: " + e);
        }
        return sb.append("\n]").toString();
    }
}
