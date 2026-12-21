package am.hanis.app;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.Image;
import android.net.Uri;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.Surface;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.ar.core.ArCoreApk;
import com.google.ar.core.Camera;
import com.google.ar.core.CameraIntrinsics;
import com.google.ar.core.Config;
import com.google.ar.core.Coordinates2d;
import com.google.ar.core.Frame;
import com.google.ar.core.LightEstimate;
import com.google.ar.core.Pose;
import com.google.ar.core.RecordingConfig;
import com.google.ar.core.Session;
import com.google.ar.core.TrackingState;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * AR-запись 10 с: карта глубины ARCore, положение и поворот телефона в метрах, параметры объектива,
 * оценка освещённости, кадры, гироскоп и акселерометр, плюс MP4-запись сессии ARCore (если поддерживается).
 */
public class ArCaptureActivity extends Activity implements GLSurfaceView.Renderer, SensorEventListener {
    private static final long DURATION_MS = 10_000;

    private GLSurfaceView surface;
    private TextView status;
    private Button startBtn;
    private Session session;
    private boolean installRequested;
    private boolean depthSupported;
    private int textureId = -1;
    private int program, aPos, aTex;
    private final FloatBuffer quad = floats(new float[]{-1, -1, 1, -1, -1, 1, 1, 1});
    private final FloatBuffer tex = floats(new float[8]);
    private int viewW, viewH;
    private boolean geometrySet;

    private volatile boolean recording;
    private long recStart;
    private int frameNo, savedDepth, savedRgb;
    private File dir;
    private StringBuilder framesCsv, imuCsv;
    private String recordingNote = "не запускалась";
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private SensorManager sensors;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this);
        surface = new GLSurfaceView(this);
        surface.setPreserveEGLContextOnPause(true);
        surface.setEGLContextClientVersion(2);
        surface.setEGLConfigChooser(8, 8, 8, 8, 16, 0);
        surface.setRenderer(this);
        surface.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
        root.addView(surface);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.argb(170, 0, 0, 0));
        panel.setPadding(30, 30, 30, 30);
        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(15);
        status.setText("Запуск ARCore…");
        panel.addView(status);
        startBtn = new Button(this);
        startBtn.setText("Начать запись 10 с");
        startBtn.setAllCaps(false);
        startBtn.setOnClickListener(v -> startRecording());
        panel.addView(startBtn);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        root.addView(panel, lp);
        setContentView(root);
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 2);
            return;
        }
        if (session == null) {
            try {
                ArCoreApk.InstallStatus st = ArCoreApk.getInstance().requestInstall(this, !installRequested);
                if (st == ArCoreApk.InstallStatus.INSTALL_REQUESTED) {
                    installRequested = true;
                    return;
                }
                session = new Session(this);
                Config config = new Config(session);
                depthSupported = session.isDepthModeSupported(Config.DepthMode.AUTOMATIC);
                if (depthSupported) config.setDepthMode(Config.DepthMode.AUTOMATIC);
                config.setFocusMode(Config.FocusMode.AUTO);
                config.setLightEstimationMode(Config.LightEstimationMode.AMBIENT_INTENSITY);
                session.configure(config);
            } catch (Exception e) {
                status.setText("ARCore недоступен на этом телефоне: " + e.getClass().getSimpleName() + " " + e.getMessage()
                        + "\nРежим «Проверки камеры» работает без ARCore.");
                startBtn.setEnabled(false);
                session = null;
                return;
            }
        }
        try {
            session.resume();
        } catch (Exception e) {
            status.setText("Камера занята или недоступна: " + e.getMessage());
            session = null;
            return;
        }
        surface.onResume();
        status.setText(depthSupported ? "Готово. Карта глубины поддерживается." : "Готово. Карта глубины на этом телефоне НЕ поддерживается — запишу движение и кадры.");
        Sensor acc = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        Sensor gyr = sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        if (acc != null) sensors.registerListener(this, acc, SensorManager.SENSOR_DELAY_GAME);
        if (gyr != null) sensors.registerListener(this, gyr, SensorManager.SENSOR_DELAY_GAME);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (recording) finishRecording("прервано паузой");
        sensors.unregisterListener(this);
        if (session != null) {
            surface.onPause();
            session.pause();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (session != null) session.close();
        io.shutdown();
    }

    // ---------- запись ----------
    private void startRecording() {
        if (session == null || recording) return;
        dir = Util.newCapture(this, "ar");
        //noinspection ResultOfMethodCallIgnored
        new File(dir, "depth").mkdirs();
        new File(dir, "rgb").mkdirs();
        framesCsv = new StringBuilder("t_ns,tracking,tx,ty,tz,qx,qy,qz,qw,fx,fy,cx,cy,img_w,img_h,light_intensity,cc_r,cc_g,cc_b,center_depth_mm\n");
        imuCsv = new StringBuilder("t_ns,type,x,y,z\n");
        try {
            RecordingConfig rc = new RecordingConfig(session)
                    .setMp4DatasetUri(Uri.fromFile(new File(dir, "video.mp4")))
                    .setAutoStopOnPause(true);
            session.startRecording(rc);
            recordingNote = "запись MP4 запущена";
        } catch (Exception e) {
            recordingNote = "MP4-запись недоступна: " + e.getClass().getSimpleName() + " " + e.getMessage();
        }
        frameNo = 0;
        savedDepth = 0;
        savedRgb = 0;
        recStart = SystemClock.elapsedRealtime();
        recording = true;
        startBtn.setEnabled(false);
    }

    private void finishRecording(String reason) {
        recording = false;
        try {
            if (session != null) session.stopRecording();
        } catch (Exception ignored) {
        }
        final File d = dir;
        final String frames = framesCsv.toString(), imu = imuCsv.toString();
        final String meta = "{\"kind\":\"ar\",\"depth_supported\":" + depthSupported
                + ",\"frames\":" + frameNo + ",\"depth_maps\":" + savedDepth + ",\"rgb_frames\":" + savedRgb
                + ",\"mp4\":\"" + Util.esc(recordingNote) + "\",\"end\":\"" + Util.esc(reason) + "\""
                + ",\"notes\":\"pose: метры ARCore; depth/*.bin: int32 w, int32 h, w*h uint16 мм; fx,fy,cx,cy в пикселях кадра rgb\"}";
        io.execute(() -> {
            Util.writeText(new File(d, "frames.csv"), frames);
            Util.writeText(new File(d, "imu.csv"), imu);
            Util.writeText(new File(d, "capture.json"), meta);
            Util.writeText(new File(d, "checks/summary.txt"), Analyzer.line("info", "AR-проверка глубины",
                    "записано " + savedDepth + " карт глубины и путь телефона; проверку «одна плоскость или объём» выполнит сервер (глубине ARCore на телефонах без LiDAR одной верить нельзя)"));
            String proof = Prover.sign(d, meta);
            File v = new File(d, "video.mp4");
            if (v.exists()) {
                android.net.Uri g = Util.saveToGallery(this, v, "HANIS_" + d.getName() + ".mp4");
                if (g != null) Util.writeText(new File(d, "gallery_uri.txt"), g.toString());
            }
            runOnUiThread(() -> {
                status.setText("Сохранено и подписано. " + proof);
                Toast.makeText(this, "Сессия сохранена", Toast.LENGTH_SHORT).show();
                startBtn.setEnabled(true);
                android.content.Intent it = new android.content.Intent(this, ViewerActivity.class);
                it.putExtra("dir", d.getAbsolutePath());
                startActivity(it);
            });
        });
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        if (!recording) return;
        String type = e.sensor.getType() == Sensor.TYPE_ACCELEROMETER ? "acc" : "gyr";
        synchronized (this) {
            imuCsv.append(e.timestamp).append(',').append(type).append(',')
                    .append(e.values[0]).append(',').append(e.values[1]).append(',').append(e.values[2]).append('\n');
        }
    }

    @Override
    public void onAccuracyChanged(Sensor s, int a) {
    }

    // ---------- отрисовка и разбор кадров ----------
    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES20.glClearColor(0f, 0f, 0f, 1f);
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        textureId = t[0];
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        String vs = "attribute vec4 a_Pos; attribute vec2 a_Tex; varying vec2 v; void main(){ gl_Position=a_Pos; v=a_Tex; }";
        String fs = "#extension GL_OES_EGL_image_external : require\nprecision mediump float; varying vec2 v; uniform samplerExternalOES t; void main(){ gl_FragColor=texture2D(t,v); }";
        program = GLES20.glCreateProgram();
        GLES20.glAttachShader(program, shader(GLES20.GL_VERTEX_SHADER, vs));
        GLES20.glAttachShader(program, shader(GLES20.GL_FRAGMENT_SHADER, fs));
        GLES20.glLinkProgram(program);
        aPos = GLES20.glGetAttribLocation(program, "a_Pos");
        aTex = GLES20.glGetAttribLocation(program, "a_Tex");
        if (session != null) session.setCameraTextureName(textureId);
    }

    private static int shader(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        return s;
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int w, int h) {
        viewW = w;
        viewH = h;
        GLES20.glViewport(0, 0, w, h);
        geometrySet = false;
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onDrawFrame(GL10 gl) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        if (session == null || textureId < 0) return;
        if (!geometrySet) {
            int rot = getWindowManager().getDefaultDisplay().getRotation();
            session.setDisplayGeometry(rot == 0 ? Surface.ROTATION_0 : rot, viewW, viewH);
            session.setCameraTextureName(textureId);
            geometrySet = true;
        }
        Frame frame;
        try {
            frame = session.update();
        } catch (Exception e) {
            return;
        }
        if (frame.hasDisplayGeometryChanged() || frame.getTimestamp() != 0 && tex.get(0) == 0 && tex.get(1) == 0 && tex.get(2) == 0) {
            quad.position(0);
            tex.position(0);
            frame.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, quad,
                    Coordinates2d.TEXTURE_NORMALIZED, tex);
        }
        if (frame.getTimestamp() != 0) drawBackground();

        Camera cam = frame.getCamera();
        int centerMm = -1;
        boolean doDepth = depthSupported && (frameNo % 5 == 0 || !recording);
        if (doDepth) {
            try (Image d = frame.acquireDepthImage16Bits()) {
                centerMm = depthAtCenter(d);
                if (recording && frameNo % 15 == 0) saveDepth(d);
            } catch (Exception ignored) {
            }
        }
        final int cmm = centerMm;
        if (!recording) {
            if (cmm > 0 && frameNo % 10 == 0)
                runOnUiThread(() -> status.setText(String.format(Locale.US, "До центра кадра: %.2f м. Нажмите «Начать запись».", cmm / 1000.0)));
            frameNo++;
            return;
        }

        long el = SystemClock.elapsedRealtime() - recStart;
        if (frameNo % 3 == 0) logFrame(frame, cam, cmm);
        if (frameNo % 15 == 0) {
            try (Image img = frame.acquireCameraImage()) {
                final byte[] jpg = Util.yuvToJpeg(img, 85);
                final File f = new File(dir, String.format(Locale.US, "rgb/%06d_%d.jpg", frameNo, frame.getTimestamp()));
                savedRgb++;
                io.execute(() -> Util.writeBytes(f, jpg));
            } catch (Exception ignored) {
            }
        }
        frameNo++;
        if (frameNo % 10 == 0) {
            final String tr = cam.getTrackingState().toString();
            runOnUiThread(() -> status.setText(String.format(Locale.US,
                    "Запись: %.1f с из 10. Медленно ведите телефон вбок.\nОтслеживание: %s · до центра: %s · карт глубины: %d",
                    el / 1000.0, tr, cmm > 0 ? String.format(Locale.US, "%.2f м", cmm / 1000.0) : "—", savedDepth)));
        }
        if (el >= DURATION_MS) runOnUiThread(() -> {
            if (recording) finishRecording("10 с");
        });
    }

    private void drawBackground() {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glUseProgram(program);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId);
        quad.position(0);
        tex.position(0);
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, quad);
        GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 0, tex);
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glEnableVertexAttribArray(aTex);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(aPos);
        GLES20.glDisableVertexAttribArray(aTex);
    }

    private void logFrame(Frame frame, Camera cam, int centerMm) {
        Pose p = cam.getPose();
        CameraIntrinsics ci = cam.getImageIntrinsics();
        float[] f = ci.getFocalLength(), pp = ci.getPrincipalPoint();
        int[] dim = ci.getImageDimensions();
        LightEstimate le = frame.getLightEstimate();
        float li = -1;
        float[] cc = new float[4];
        if (le.getState() == LightEstimate.State.VALID) {
            li = le.getPixelIntensity();
            le.getColorCorrection(cc, 0);
        }
        TrackingState ts = cam.getTrackingState();
        framesCsv.append(String.format(Locale.US, "%d,%s,%.5f,%.5f,%.5f,%.5f,%.5f,%.5f,%.5f,%.2f,%.2f,%.2f,%.2f,%d,%d,%.4f,%.4f,%.4f,%.4f,%d\n",
                frame.getTimestamp(), ts, p.tx(), p.ty(), p.tz(), p.qx(), p.qy(), p.qz(), p.qw(),
                f[0], f[1], pp[0], pp[1], dim[0], dim[1], li, cc[0], cc[1], cc[2], centerMm));
    }

    private static int depthAtCenter(Image d) {
        Image.Plane pl = d.getPlanes()[0];
        ShortBuffer sb = pl.getBuffer().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
        int w = d.getWidth(), h = d.getHeight(), row = pl.getRowStride() / 2;
        int i = (h / 2) * row + w / 2;
        return i < sb.limit() ? (sb.get(i) & 0xFFFF) : -1;
    }

    private void saveDepth(Image d) {
        Image.Plane pl = d.getPlanes()[0];
        int w = d.getWidth(), h = d.getHeight(), row = pl.getRowStride() / 2;
        ShortBuffer sb = pl.getBuffer().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
        ByteBuffer out = ByteBuffer.allocate(8 + w * h * 2).order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(w).putInt(h);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int i = y * row + x;
                out.putShort(i < sb.limit() ? sb.get(i) : 0);
            }
        final byte[] bytes = out.array();
        final File f = new File(dir, String.format(Locale.US, "depth/%06d.bin", frameNo));
        savedDepth++;
        io.execute(() -> Util.writeBytes(f, bytes));
    }

    private static FloatBuffer floats(float[] a) {
        FloatBuffer b = ByteBuffer.allocateDirect(a.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        b.put(a);
        b.position(0);
        return b;
    }
}
