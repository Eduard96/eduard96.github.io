package am.hanis.app;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.YuvImage;
import android.media.Image;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Файлы съёмок, архив, хеши, сохранение в галерею телефона, кадр в JPEG, положение солнца. */
final class Util {
    private Util() {}

    static File capturesRoot(Context c) {
        File d = new File(c.getExternalFilesDir(null), "captures");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    static File newCapture(Context c, String kind) {
        String ts = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        File d = new File(capturesRoot(c), kind + "-" + ts);
        //noinspection ResultOfMethodCallIgnored
        new File(d, "checks").mkdirs();
        return d;
    }

    static void writeText(File f, String s) {
        writeBytes(f, s.getBytes(StandardCharsets.UTF_8));
    }

    static void writeBytes(File f, byte[] b) {
        //noinspection ResultOfMethodCallIgnored
        f.getParentFile().mkdirs();
        try (OutputStream o = new FileOutputStream(f)) {
            o.write(b);
        } catch (IOException ignored) {
        }
    }

    static String readText(File f) {
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        } catch (IOException e) {
            return "";
        }
    }

    static String sha256(File f) {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            return hex(md.digest());
        } catch (Exception e) {
            return "";
        }
    }

    static byte[] sha256(byte[] b) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(b);
        } catch (Exception e) {
            return new byte[0];
        }
    }

    static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format(Locale.US, "%02x", x));
        return sb.toString();
    }

    /** Архив съёмки целиком (видео, данные проверок, манифест, подпись). */
    static File zipDir(File dir) {
        File zip = new File(dir, "hanis-proof-" + dir.getName() + ".zip");
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(zip))) {
            add(z, dir, dir.getName(), zip);
        } catch (IOException ignored) {
        }
        return zip;
    }

    private static void add(ZipOutputStream z, File f, String name, File skip) throws IOException {
        if (f.equals(skip)) return;
        if (f.isDirectory()) {
            File[] l = f.listFiles();
            if (l != null) for (File c : l) add(z, c, name + "/" + c.getName(), skip);
            return;
        }
        z.putNextEntry(new ZipEntry(name));
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) z.write(buf, 0, n);
        }
        z.closeEntry();
    }

    /** Копия видео в галерею телефона (Movies/HANIS). Возвращает адрес или null. */
    static Uri saveToGallery(Context c, File video, String name) {
        ContentResolver cr = c.getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.Video.Media.DISPLAY_NAME, name);
        v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        v.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/HANIS");
        v.put(MediaStore.Video.Media.IS_PENDING, 1);
        Uri uri = cr.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
        if (uri == null) return null;
        try (InputStream in = new FileInputStream(video); OutputStream out = cr.openOutputStream(uri)) {
            if (out == null) return null;
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } catch (IOException e) {
            cr.delete(uri, null, null);
            return null;
        }
        v.clear();
        v.put(MediaStore.Video.Media.IS_PENDING, 0);
        cr.update(uri, v, null, null);
        return uri;
    }

    static byte[] yuvToJpeg(Image img, int quality) {
        int w = img.getWidth(), h = img.getHeight();
        byte[] nv21 = new byte[w * h * 3 / 2];
        Image.Plane[] p = img.getPlanes();
        ByteBuffer y = p[0].getBuffer();
        int yRow = p[0].getRowStride(), yPix = p[0].getPixelStride(), pos = 0;
        for (int r = 0; r < h; r++)
            for (int c = 0; c < w; c++) nv21[pos++] = y.get(r * yRow + c * yPix);
        ByteBuffer u = p[1].getBuffer(), vv = p[2].getBuffer();
        int uvRow = p[1].getRowStride(), uvPix = p[1].getPixelStride();
        for (int r = 0; r < h / 2; r++)
            for (int c = 0; c < w / 2; c++) {
                int i = r * uvRow + c * uvPix;
                nv21[pos++] = vv.get(i);
                nv21[pos++] = u.get(i);
            }
        YuvImage yi = new YuvImage(nv21, ImageFormat.NV21, w, h, null);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        yi.compressToJpeg(new Rect(0, 0, w, h), quality, out);
        return out.toByteArray();
    }

    static String deviceJson() {
        return String.format(Locale.US, "{\"manufacturer\":\"%s\",\"model\":\"%s\",\"device\":\"%s\",\"sdk\":%d}",
                esc(Build.MANUFACTURER), esc(Build.MODEL), esc(Build.DEVICE), Build.VERSION.SDK_INT);
    }

    static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ");
    }

    /** Высота и азимут солнца, градусы. */
    static double[] sun(double lat, double lon, long timeMs) {
        double rad = Math.PI / 180, n = timeMs / 86400000.0 + 2440587.5 - 2451545;
        double L = (280.46 + 0.9856474 * n) % 360, g = ((357.528 + 0.9856003 * n) % 360) * rad;
        double lam = (L + 1.915 * Math.sin(g) + 0.02 * Math.sin(2 * g)) * rad, eps = (23.439 - 4e-7 * n) * rad;
        double ra = Math.atan2(Math.cos(eps) * Math.sin(lam), Math.cos(lam)), dec = Math.asin(Math.sin(eps) * Math.sin(lam));
        double gmst = ((18.697374558 + 24.06570982441908 * n) % 24 + 24) % 24, ha = (gmst * 15 + lon) * rad - ra, la = lat * rad;
        double el = Math.asin(Math.sin(la) * Math.sin(dec) + Math.cos(la) * Math.cos(dec) * Math.cos(ha));
        double az = Math.atan2(-Math.sin(ha), Math.tan(dec) * Math.cos(la) - Math.sin(la) * Math.cos(ha));
        return new double[]{el / rad, (az / rad + 360) % 360};
    }
}
