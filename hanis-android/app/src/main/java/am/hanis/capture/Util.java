package am.hanis.capture;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.YuvImage;
import android.location.Location;
import android.location.LocationManager;
import android.media.Image;
import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Общие помощники: папки сессий, запись файлов, архив, перевод кадра в JPEG. */
final class Util {
    private Util() {}

    static File sessionsRoot(Context c) {
        File d = new File(c.getExternalFilesDir(null), "sessions");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    static File newSession(Context c, String kind) {
        String ts = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        File d = new File(sessionsRoot(c), kind + "-" + ts);
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    static void writeText(File f, String s) {
        try (OutputStream o = new FileOutputStream(f)) {
            o.write(s.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
        }
    }

    static void writeBytes(File f, byte[] b) {
        try (OutputStream o = new FileOutputStream(f)) {
            o.write(b);
        } catch (IOException ignored) {
        }
    }

    /** Упаковывает папку сессии в zip рядом с ней и возвращает файл архива. */
    static File zipDir(File dir) {
        File zip = new File(dir.getParentFile(), dir.getName() + ".zip");
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(zip))) {
            addToZip(z, dir, dir.getName());
        } catch (IOException ignored) {
        }
        return zip;
    }

    private static void addToZip(ZipOutputStream z, File f, String name) throws IOException {
        if (f.isDirectory()) {
            File[] list = f.listFiles();
            if (list == null) return;
            for (File c : list) addToZip(z, c, name + "/" + c.getName());
            return;
        }
        z.putNextEntry(new ZipEntry(name));
        byte[] buf = new byte[65536];
        try (FileInputStream in = new FileInputStream(f)) {
            int n;
            while ((n = in.read(buf)) > 0) z.write(buf, 0, n);
        }
        z.closeEntry();
    }

    /** Кадр YUV_420_888 → NV21 → JPEG. */
    static byte[] yuvToJpeg(Image img, int quality) {
        int w = img.getWidth(), h = img.getHeight();
        byte[] nv21 = new byte[w * h * 3 / 2];
        Image.Plane[] p = img.getPlanes();
        ByteBuffer y = p[0].getBuffer();
        int yRow = p[0].getRowStride(), yPix = p[0].getPixelStride();
        int pos = 0;
        for (int r = 0; r < h; r++)
            for (int c = 0; c < w; c++) nv21[pos++] = y.get(r * yRow + c * yPix);
        ByteBuffer u = p[1].getBuffer(), v = p[2].getBuffer();
        int uvRow = p[1].getRowStride(), uvPix = p[1].getPixelStride();
        for (int r = 0; r < h / 2; r++)
            for (int c = 0; c < w / 2; c++) {
                int i = r * uvRow + c * uvPix;
                nv21[pos++] = v.get(i);
                nv21[pos++] = u.get(i);
            }
        YuvImage yi = new YuvImage(nv21, ImageFormat.NV21, w, h, null);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        yi.compressToJpeg(new Rect(0, 0, w, h), quality, out);
        return out.toByteArray();
    }

    /** Последнее известное место (если разрешено), строкой JSON или null. */
    static String lastLocationJson(Context c) {
        if (c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                && c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            return "null";
        try {
            LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
            Location best = null;
            for (String prov : lm.getProviders(true)) {
                Location l = lm.getLastKnownLocation(prov);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            }
            if (best == null) return "null";
            return String.format(Locale.US, "{\"lat\":%.6f,\"lon\":%.6f,\"acc_m\":%.1f,\"time_ms\":%d,\"provider\":\"%s\"}",
                    best.getLatitude(), best.getLongitude(), best.getAccuracy(), best.getTime(), best.getProvider());
        } catch (SecurityException e) {
            return "null";
        }
    }

    static String deviceJson() {
        return String.format(Locale.US, "{\"manufacturer\":\"%s\",\"model\":\"%s\",\"device\":\"%s\",\"sdk\":%d}",
                Build.MANUFACTURER, Build.MODEL, Build.DEVICE, Build.VERSION.SDK_INT);
    }

    static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ");
    }
}
