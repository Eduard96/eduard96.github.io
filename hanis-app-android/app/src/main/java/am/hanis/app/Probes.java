package am.hanis.app;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiManager;
import android.os.Looper;
import android.telephony.CellInfo;
import android.telephony.TelephonyManager;

import java.io.File;
import java.util.List;
import java.util.Locale;

/** Датчики, место, радиосреда, ультразвуковое эхо. */
final class Probes {
    private Probes() {}

    /** Запись датчиков в CSV во время съёмки. */
    static final class SensorLog implements SensorEventListener {
        private final SensorManager sm;
        private final StringBuilder sb = new StringBuilder("t_ns,sensor,v0,v1,v2,v3\n");
        private float lastLux = -1;
        private final float[] rot = new float[9], ori = new float[3];
        private float azimuth = Float.NaN;

        SensorLog(Context c) {
            sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        }

        void start() {
            int[] types = {Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GYROSCOPE, Sensor.TYPE_MAGNETIC_FIELD,
                    Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_LIGHT};
            for (int t : types) {
                Sensor s = sm.getDefaultSensor(t);
                if (s != null) sm.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME);
            }
        }

        void stop() {
            sm.unregisterListener(this);
        }

        float lux() { return lastLux; }

        float azimuthDeg() { return azimuth; }

        String csv() {
            synchronized (sb) { return sb.toString(); }
        }

        @Override
        public void onSensorChanged(SensorEvent e) {
            String name;
            switch (e.sensor.getType()) {
                case Sensor.TYPE_ACCELEROMETER: name = "acc"; break;
                case Sensor.TYPE_GYROSCOPE: name = "gyr"; break;
                case Sensor.TYPE_MAGNETIC_FIELD: name = "mag"; break;
                case Sensor.TYPE_ROTATION_VECTOR:
                    name = "rot";
                    SensorManager.getRotationMatrixFromVector(rot, e.values);
                    SensorManager.getOrientation(rot, ori);
                    azimuth = (float) ((Math.toDegrees(ori[0]) + 360) % 360);
                    break;
                case Sensor.TYPE_LIGHT: name = "lux"; lastLux = e.values[0]; break;
                default: name = "x";
            }
            synchronized (sb) {
                sb.append(e.timestamp).append(',').append(name);
                for (int i = 0; i < 4; i++) sb.append(',').append(i < e.values.length ? e.values[i] : 0f);
                sb.append('\n');
            }
        }

        @Override
        public void onAccuracyChanged(Sensor s, int a) { }
    }

    /** Место: запоминает лучшие точки, пока идёт съёмка. */
    static final class Places implements LocationListener {
        private final LocationManager lm;
        private final Context c;
        private Location best;
        private final StringBuilder log = new StringBuilder("[");

        Places(Context c) {
            this.c = c;
            lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        }

        void start() {
            if (c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                    && c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
            try {
                for (String p : lm.getProviders(true)) {
                    Location l = lm.getLastKnownLocation(p);
                    if (l != null) onLocationChanged(l);
                    lm.requestLocationUpdates(p, 1000, 0f, this, Looper.getMainLooper());
                }
            } catch (SecurityException ignored) {
            }
        }

        void stop() {
            try { lm.removeUpdates(this); } catch (Exception ignored) { }
        }

        Location best() { return best; }

        String json() {
            synchronized (log) {
                String s = log.toString();
                return (s.endsWith(",") ? s.substring(0, s.length() - 1) : s) + "]";
            }
        }

        @Override
        public void onLocationChanged(Location l) {
            if (best == null || l.getAccuracy() < best.getAccuracy() || l.getTime() - best.getTime() > 10000) best = l;
            synchronized (log) {
                log.append(String.format(Locale.US, "{\"t\":%d,\"lat\":%.6f,\"lon\":%.6f,\"acc\":%.1f,\"alt\":%.1f,\"provider\":\"%s\"},",
                        l.getTime(), l.getLatitude(), l.getLongitude(), l.getAccuracy(), l.getAltitude(), l.getProvider()));
            }
        }
    }

    /** Wi-Fi-точки и сотовые вышки рядом. */
    @SuppressWarnings("deprecation")
    static String radioJson(Context c) {
        StringBuilder sb = new StringBuilder("{\n\"wifi\":[");
        try {
            WifiManager wm = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            wm.startScan();
            Thread.sleep(2500);
            List<ScanResult> rs = wm.getScanResults();
            for (int i = 0; i < rs.size(); i++) {
                ScanResult r = rs.get(i);
                sb.append(String.format(Locale.US, "%s{\"bssid\":\"%s\",\"ssid\":\"%s\",\"level\":%d,\"freq\":%d}",
                        i > 0 ? "," : "", r.BSSID, Util.esc(r.SSID), r.level, r.frequency));
            }
        } catch (Exception e) {
            sb.append("{\"error\":\"").append(Util.esc(e.toString())).append("\"}");
        }
        sb.append("],\n\"cells\":[");
        try {
            TelephonyManager tm = (TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
            List<CellInfo> cells = tm.getAllCellInfo();
            if (cells != null) for (int i = 0; i < cells.size(); i++)
                sb.append(i > 0 ? "," : "").append('"').append(Util.esc(cells.get(i).toString())).append('"');
        } catch (Exception e) {
            sb.append("\"error: ").append(Util.esc(e.toString())).append('"');
        }
        return sb.append("]\n}").toString();
    }

    /** Ультразвуковое эхо: три коротких щелчка 17.5–20.5 кГц, запись микрофоном, поиск отражений. */
    static String echo(Context c, File pcmOut) {
        if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            return "{\"status\":\"no_mic_permission\"}";
        int sr = 48000;
        int n = (int) (sr * 0.02);
        short[] chirp = new short[n];
        double[] tpl = new double[n];
        for (int i = 0; i < n; i++) {
            double t = i / (double) sr, w = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / (n - 1));
            double v = w * Math.sin(2 * Math.PI * (17500 * t + 3000 * t * t / (2 * 0.02)));
            tpl[i] = v;
            chirp[i] = (short) (v * 30000);
        }
        short[] play = new short[sr / 2];
        for (int k = 0; k < 3; k++) System.arraycopy(chirp, 0, play, k * (int) (sr * 0.15), n);
        int minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord rec = null;
        AudioTrack tr = null;
        try {
            rec = new AudioRecord(MediaRecorder.AudioSource.UNPROCESSED, sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(minBuf, sr));
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                rec.release();
                rec = new AudioRecord(MediaRecorder.AudioSource.MIC, sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(minBuf, sr));
            }
            tr = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(sr).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(play.length * 2).build();
            tr.write(play, 0, play.length);
            short[] buf = new short[(int) (sr * 0.9)];
            rec.startRecording();
            Thread.sleep(120);
            tr.play();
            int got = 0;
            while (got < buf.length) {
                int r = rec.read(buf, got, buf.length - got);
                if (r <= 0) break;
                got += r;
            }
            rec.stop();
            byte[] raw = new byte[got * 2];
            for (int i = 0; i < got; i++) { raw[2 * i] = (byte) buf[i]; raw[2 * i + 1] = (byte) (buf[i] >> 8); }
            Util.writeBytes(pcmOut, raw);
            // согласованный фильтр
            int m = got - n;
            if (m <= 0) return "{\"status\":\"too_short\"}";
            double[] y = new double[m];
            double mx = 0;
            int j0 = 0;
            for (int j = 0; j < m; j++) {
                double s = 0;
                for (int i = 0; i < n; i++) s += buf[j + i] * tpl[i];
                y[j] = Math.abs(s);
                if (y[j] > mx) { mx = y[j]; j0 = j; }
            }
            double[] smp = new double[m / 7];
            for (int i = 0; i < smp.length; i++) smp[i] = y[i * 7];
            java.util.Arrays.sort(smp);
            double floor = smp.length > 0 ? Math.max(smp[smp.length / 2], 1e-9) : 1e-9;
            double snr = mx / floor;
            StringBuilder ech = new StringBuilder();
            int a = j0 + (int) (0.0012 * sr), b = Math.min(m - 2, j0 + (int) (0.03 * sr)), lastE = -9999, cnt = 0;
            for (int j = a + 1; j < b; j++)
                if (y[j] > Math.max(0.12 * mx, 6 * floor) && y[j] >= y[j - 1] && y[j] >= y[j + 1] && j - lastE > sr * 0.0008) {
                    ech.append(cnt > 0 ? "," : "").append(String.format(Locale.US, "%.0f", (j - j0) / (double) sr * 343 / 2 * 100));
                    lastE = j;
                    cnt++;
                }
            return String.format(Locale.US, "{\"status\":\"%s\",\"snr\":%.1f,\"echo_cm\":[%s]}", snr < 8 ? "weak_ultrasound" : cnt > 10 ? "noisy" : "ok", snr, ech);
        } catch (Exception e) {
            return "{\"status\":\"error\",\"error\":\"" + Util.esc(e.toString()) + "\"}";
        } finally {
            if (rec != null) rec.release();
            if (tr != null) tr.release();
        }
    }
}
