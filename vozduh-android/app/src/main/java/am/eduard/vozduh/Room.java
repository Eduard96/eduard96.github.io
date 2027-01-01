package am.eduard.vozduh;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import com.google.ar.core.AugmentedImage;
import com.google.ar.core.AugmentedImageDatabase;
import com.google.ar.core.Pose;
import com.google.ar.core.Session;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Remembers drawings between launches: their places are stored relative to one flat picture in the room. */
final class Room {
    enum State { NONE, SEARCH, LEARN, READY }
    private final File dir;
    volatile State state = State.NONE;
    volatile Bitmap marker;
    private float width;
    private int samples;
    private float[] t, q;
    long since;

    Room(File dir) {
        this.dir = dir;
        File f = new File(dir, "marker.png");
        if (f.exists() && new File(dir, "room.json").exists()) {
            marker = BitmapFactory.decodeFile(f.getPath());
            if (marker != null) state = State.SEARCH;
        }
    }

    AugmentedImageDatabase database(Session s) throws Exception {
        if (marker == null || state == State.READY || state == State.NONE) return null;
        AugmentedImageDatabase db = new AugmentedImageDatabase(s);
        Bitmap b = marker.copy(Bitmap.Config.ARGB_8888, false);
        if (state == State.SEARCH) {
            width = (float) new JSONObject(read()).optDouble("width", 0);
            if (width > 0.02f) { db.addImage("m", b, width); return db; }
        }
        db.addImage("m", b);
        return db;
    }

    void learn(Bitmap b) { marker = b; state = State.LEARN; samples = 0; since = System.currentTimeMillis(); }

    void forgetAttempt(State back, Bitmap old) { state = back; marker = old; samples = 0; }

    /** Averages several sightings. Returns true once the picture's place is known well. */
    boolean see(AugmentedImage im) {
        if (state != State.SEARCH && state != State.LEARN) return false;
        Pose c = im.getCenterPose();
        float[] a = c.getTranslation(), b = c.getRotationQuaternion();
        if (samples == 0 || V.dist(a, t) > 0.15f) { t = a; q = b; samples = 1; return false; }
        samples++;
        float k = Math.max(0.06f, 1f / samples);
        t = V.lerp(t, a, k);
        q = V.qlerp(q, b, k);
        width = im.getExtentX();
        return samples >= 24;
    }

    Pose place() { return new Pose(t, q); }

    private String read() throws Exception { return new String(Files.readAllBytes(new File(dir, "room.json").toPath()), StandardCharsets.UTF_8); }

    List<Drawing> load(Pose m) {
        List<Drawing> out = new ArrayList<>();
        try {
            JSONArray a = new JSONObject(read()).getJSONArray("drawings");
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Drawing d = new Drawing();
                d.p = d.home = m.transformPoint(arr(o.getJSONArray("p")));
                d.q = V.qnorm(V.qmul(m.getRotationQuaternion(), arr(o.getJSONArray("q"))));
                d.homeQ = d.q.clone();
                JSONArray ss = o.getJSONArray("s");
                for (int j = 0; j < ss.length(); j++) {
                    JSONObject x = ss.getJSONObject(j);
                    Drawing.Stroke s = new Drawing.Stroke();
                    s.color = x.getInt("c");
                    s.width = (float) x.getDouble("w");
                    float[] f = arr(x.getJSONArray("x"));
                    for (int k = 0; k + 2 < f.length; k += 3) s.pts.add(V.v(f[k], f[k + 1], f[k + 2]));
                    d.strokes.add(s);
                }
                d.recentre();
                out.add(d);
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** Builds the text on the drawing thread, writes it elsewhere. */
    String pack(List<Drawing> ds, Pose m) {
        try {
            Pose inv = m.inverse();
            JSONArray a = new JSONArray();
            for (Drawing d : ds) {
                JSONArray ss = new JSONArray();
                for (Drawing.Stroke s : d.strokes) {
                    JSONArray x = new JSONArray();
                    for (float[] v : s.pts) for (float f : v) x.put(Math.round(f * 1e5) / 1e5);
                    ss.put(new JSONObject().put("c", s.color).put("w", s.width).put("x", x));
                }
                a.put(new JSONObject().put("p", arr(inv.transformPoint(d.home))).put("q", arr(V.qmul(inv.getRotationQuaternion(), d.homeQ))).put("s", ss));
            }
            return new JSONObject().put("width", width).put("drawings", a).toString();
        } catch (Exception e) { return null; }
    }

    synchronized void write(String json, Bitmap picture) {
        if (json == null) return;
        try {
            if (picture != null) try (FileOutputStream o = new FileOutputStream(new File(dir, "marker.png"))) { picture.compress(Bitmap.CompressFormat.PNG, 100, o); }
            File tmp = new File(dir, "room.tmp");
            Files.write(tmp.toPath(), json.getBytes(StandardCharsets.UTF_8));
            tmp.renameTo(new File(dir, "room.json"));
        } catch (Exception ignored) { }
    }

    private static float[] arr(JSONArray a) throws Exception { float[] r = new float[a.length()]; for (int i = 0; i < r.length; i++) r[i] = (float) a.getDouble(i); return r; }
    private static JSONArray arr(float[] a) throws Exception { JSONArray r = new JSONArray(); for (float f : a) r.put(f); return r; }
}
