package am.hanis.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.MediaMetadataRetriever;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Слой соцсети, пока локальный: посты поверх папок съёмок, доверие, свидетели, лайки, комментарии, карточка для отправки. */
final class Social {
    private Social() {}

    static final double WITNESS_M = 250;
    static final long WITNESS_MS = 20 * 60 * 1000L;

    static final class Post {
        File dir;
        JSONObject j;
        String author, caption = "", code = "";
        long created;
        boolean published, liked;
        int likes, base, trust, durS;
        boolean hasLoc, planar, anyBad;
        double lat, lon;
        final List<Post> witnesses = new ArrayList<>();      // сняли рядом в то же время
        final Set<String> marked = new java.util.LinkedHashSet<>();     // сами отметились свидетелями

        /** Сколько людей подтверждают момент, не считая автора. */
        int nWit() {
            Set<String> s = new HashSet<>(marked);
            for (Post w : witnesses) s.add(w.author);
            return s.size();
        }
        String why = "";
    }

    // ---------- пользователь ----------
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("hanis", Context.MODE_PRIVATE); }

    static String me(Context c) { return prefs(c).getString("me", "Я"); }

    static void setMe(Context c, String n) { prefs(c).edit().putString("me", n.trim().isEmpty() ? "Я" : n.trim()).apply(); }

    // ---------- посты ----------
    static Post load(Context c, File dir) {
        Post p = new Post();
        p.dir = dir;
        File f = new File(dir, "post.json");
        try {
            p.j = f.exists() ? new JSONObject(Util.readText(f)) : new JSONObject();
        } catch (Exception e) {
            p.j = new JSONObject();
        }
        if (!p.j.has("author")) {
            try {
                p.j.put("author", me(c));
                p.j.put("created", dir.lastModified());
                p.j.put("published", false);
            } catch (Exception ignored) { }
        }
        p.author = p.j.optString("author", "Я");
        p.caption = p.j.optString("caption", "");
        p.created = p.j.optLong("created", dir.lastModified());
        p.published = p.j.optBoolean("published", false);
        p.liked = p.j.optBoolean("liked", false);
        p.likes = p.j.optInt("likes", 0);
        try {
            JSONObject cap = new JSONObject(Util.readText(new File(dir, "capture.json")));
            p.durS = (int) (cap.optLong("duration_ms") / 1000);
            JSONObject loc = cap.optJSONObject("location");
            if (loc != null) { p.hasLoc = true; p.lat = loc.optDouble("lat"); p.lon = loc.optDouble("lon"); }
        } catch (Exception ignored) { }
        JSONObject w = p.j.optJSONObject("witness");
        if (w != null) for (java.util.Iterator<String> it = w.keys(); it.hasNext(); ) p.marked.add(it.next());
        String h = Util.sha256(new File(dir, "manifest.json"));
        p.code = h.length() >= 8 ? h.substring(0, 8).toUpperCase(Locale.US) : "—";
        StringBuilder why = new StringBuilder();
        p.base = baseTrust(dir, why, p);
        p.why = why.toString();
        p.trust = p.base;
        return p;
    }

    static void save(Post p) {
        try {
            p.j.put("author", p.author);
            p.j.put("caption", p.caption);
            p.j.put("created", p.created);
            p.j.put("published", p.published);
            p.j.put("liked", p.liked);
            p.j.put("likes", p.likes);
        } catch (Exception ignored) { }
        Util.writeText(new File(p.dir, "post.json"), p.j.toString());
    }

    static JSONArray comments(Post p) {
        JSONArray a = p.j.optJSONArray("comments");
        return a == null ? new JSONArray() : a;
    }

    static void addComment(Context c, Post p, String text) {
        try {
            JSONArray a = comments(p);
            JSONObject o = new JSONObject();
            o.put("a", me(c));
            o.put("t", text);
            o.put("ts", System.currentTimeMillis());
            a.put(o);
            p.j.put("comments", a);
        } catch (Exception ignored) { }
        save(p);
    }

    /** Все съёмки с видео, новые сверху; свидетели и итоговое доверие посчитаны. */
    static List<Post> all(Context c) {
        List<Post> out = new ArrayList<>();
        File[] dirs = Util.capturesRoot(c).listFiles(File::isDirectory);
        if (dirs != null) for (File d : dirs) if (new File(d, "video.mp4").exists()) out.add(load(c, d));
        Collections.sort(out, (a, b) -> Long.compare(b.created, a.created));
        linkWitnesses(out);
        return out;
    }

    /** Свидетели: другие авторы, снявшие рядом и почти в то же время. */
    static void linkWitnesses(List<Post> ps) {
        for (Post a : ps) {
            a.witnesses.clear();
            Set<String> authors = new HashSet<>();
            if (a.hasLoc) for (Post b : ps) {
                if (a == b || !b.hasLoc || !b.published || b.author.equals(a.author)) continue;
                if (Math.abs(a.created - b.created) > WITNESS_MS) continue;
                if (meters(a.lat, a.lon, b.lat, b.lon) > WITNESS_M) continue;
                a.witnesses.add(b);
                authors.add(b.author);
            }
            authors.removeAll(a.marked);
            int bonus = Math.min(25, a.marked.size() * 12 + authors.size() * 6);
            int t = a.base + bonus;
            if (a.planar) t = Math.min(t, 35);
            else if (a.anyBad) t = Math.min(t, 60 + bonus / 2);
            a.trust = Math.max(0, Math.min(100, t));
        }
    }

    /** Последнее известное место телефона не старше трёх минут. */
    static android.location.Location here(Context c) {
        android.location.Location best = null;
        try {
            android.location.LocationManager lm = (android.location.LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
            for (String p : lm.getProviders(true)) {
                android.location.Location l = lm.getLastKnownLocation(p);
                if (l == null || System.currentTimeMillis() - l.getTime() > 180_000) continue;
                if (best == null || l.getAccuracy() < best.getAccuracy()) best = l;
            }
        } catch (SecurityException ignored) { }
        return best;
    }

    /** Почему я могу быть свидетелем: своя съёмка рядом или я сам сейчас здесь. null — основания нет. */
    static String basis(Context c, Post p) {
        String me = me(c);
        if (!p.published || !p.hasLoc || p.author.equals(me)) return null;
        for (Post w : p.witnesses) if (w.author.equals(me))
            return "вы снимали в " + Math.round(meters(p.lat, p.lon, w.lat, w.lon)) + " м, разница " + Math.max(1, Math.abs(p.created - w.created) / 60000) + " мин";
        android.location.Location l = here(c);
        if (l != null && System.currentTimeMillis() - p.created < WITNESS_MS && meters(p.lat, p.lon, l.getLatitude(), l.getLongitude()) < WITNESS_M)
            return "вы сейчас в " + Math.round(meters(p.lat, p.lon, l.getLatitude(), l.getLongitude())) + " м от этого места";
        return null;
    }

    static void witness(Context c, Post p, String basis) {
        String me = me(c);
        try {
            JSONObject w = p.j.optJSONObject("witness");
            if (w == null) w = new JSONObject();
            if (w.has(me)) { w.remove(me); p.marked.remove(me); }
            else { w.put(me, new JSONObject().put("ts", System.currentTimeMillis()).put("basis", basis)); p.marked.add(me); }
            p.j.put("witness", w);
        } catch (Exception ignored) { }
        save(p);
    }

    static double meters(double la1, double lo1, double la2, double lo2) {
        double R = 6371000, dLa = Math.toRadians(la2 - la1), dLo = Math.toRadians(lo2 - lo1);
        double s = Math.sin(dLa / 2) * Math.sin(dLa / 2) + Math.cos(Math.toRadians(la1)) * Math.cos(Math.toRadians(la2)) * Math.sin(dLo / 2) * Math.sin(dLo / 2);
        return 2 * R * Math.asin(Math.min(1, Math.sqrt(s)));
    }

    /** Доверие без свидетелей: параллакс, датчики, команды, проверки перед записью, подпись. */
    static int baseTrust(File dir, StringBuilder why, Post post) {
        double P = 0, C = 0, Q = 0, M = 0;
        try {
            JSONObject s = new JSONObject(Util.readText(new File(dir, "parallax.json"))).getJSONObject("scores");
            P = s.optDouble("parallax"); C = s.optDouble("coupling"); Q = s.optDouble("challenges"); M = s.optDouble("motion");
            post.planar = new JSONObject(Util.readText(new File(dir, "parallax.json"))).optBoolean("planar");
        } catch (Exception ignored) { }
        int ok = 0, bad = 0, warn = 0, n = 0;
        for (String line : Util.readText(new File(dir, "checks/summary.txt")).split("\n")) {
            if (line.startsWith("ok|")) { ok++; n++; }
            else if (line.startsWith("bad|")) { bad++; n++; }
            else if (line.startsWith("warn|")) { warn++; n++; }
        }
        // строки параллакса записаны в тот же список — вычитаю, чтобы не считать дважды
        String parLines = Util.readText(new File(dir, "checks/parallax_lines.txt"));
        for (String line : parLines.split("\n")) {
            if (line.startsWith("ok|")) { ok--; n--; }
            else if (line.startsWith("bad|")) { bad--; n--; }
            else if (line.startsWith("warn|")) { warn--; n--; }
        }
        post.anyBad = bad > 0;
        double K = n <= 0 ? 0.5 : Math.max(0, Math.min(1, (ok - 1.5 * bad - 0.3 * warn) / n * 0.5 + 0.5));
        String proof = Util.readText(new File(dir, "proof.txt"));
        int sign = !proof.startsWith("Подписано") ? 0 : proof.contains("программного") ? 4 : 10;   // ключ вне чипа слабее
        double t = 30 * P + 20 * C + 20 * Q + 10 * M + 10 * K + sign;
        why.append(String.format(Locale.US, "Параллакс|%d|30\nКартинка = датчики|%d|20\nСлучайные команды|%d|20\nДвижение|%d|10\nПроверки перед записью|%d|10\nПодпись чипа|%d|10",
                Math.round(30 * P), Math.round(20 * C), Math.round(20 * Q), Math.round(10 * M), Math.round(10 * K), sign));
        return (int) Math.round(t);
    }

    // ---------- время ----------
    static String ago(long t) {
        long s = (System.currentTimeMillis() - t) / 1000;
        if (s < 60) return "только что";
        if (s < 3600) return (s / 60) + " мин назад";
        if (s < 86400) return (s / 3600) + " ч назад";
        return new java.text.SimpleDateFormat("d MMM, HH:mm", new Locale("ru")).format(new java.util.Date(t));
    }

    // ---------- миниатюры ----------
    private static final Map<String, Bitmap> cache = Collections.synchronizedMap(new HashMap<>());

    static Bitmap thumb(File dir) {
        String key = dir.getAbsolutePath();
        Bitmap b = cache.get(key);
        if (b != null) return b;
        File f = new File(dir, "thumb.jpg");
        if (f.exists()) b = BitmapFactory.decodeFile(f.getAbsolutePath());
        if (b == null) {
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(new File(dir, "video.mp4").getAbsolutePath());
                Bitmap fr = r.getFrameAtTime(700_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (fr != null) {
                    float k = 540f / Math.max(fr.getWidth(), fr.getHeight());
                    b = Bitmap.createScaledBitmap(fr, Math.round(fr.getWidth() * k), Math.round(fr.getHeight() * k), true);
                    try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.JPEG, 85, o); }
                }
            } catch (Exception ignored) {
            } finally {
                try { r.release(); } catch (Exception ignored) { }
            }
        }
        if (b != null) cache.put(key, b);
        return b;
    }

    /** Карточка для соцсетей: кадр, кольцо HANIS, доверие, код проверки, подпись. */
    static File card(Post p) {
        Bitmap th = thumb(p.dir);
        int W = 1080, H = 1350;
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(Ui.BG);
        Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (th != null) {
            float k = Math.max(W / (float) th.getWidth(), H / (float) th.getHeight());
            int sw = Math.round(W / k), sh = Math.round(H / k);
            int sx = (th.getWidth() - sw) / 2, sy = (th.getHeight() - sh) / 2;
            c.drawBitmap(th, new Rect(sx, sy, sx + sw, sy + sh), new Rect(0, 0, W, H), pt);
        }
        Paint sh = new Paint();
        sh.setShader(new LinearGradient(0, H * 0.45f, 0, H, Color.TRANSPARENT, Color.argb(235, 10, 11, 18), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, sh);
        // кольцо-печать
        float cx = W - 140, cy = 140, R = 86;
        pt.setStyle(Paint.Style.FILL);
        pt.setColor(Color.argb(150, 10, 11, 18));
        c.drawCircle(cx, cy, R + 22, pt);
        pt.setStyle(Paint.Style.STROKE);
        pt.setStrokeWidth(12);
        pt.setColor(Ui.LINE);
        c.drawCircle(cx, cy, R, pt);
        pt.setColor(Views.trustColor(p.trust));
        pt.setStrokeCap(Paint.Cap.ROUND);
        c.drawArc(cx - R, cy - R, cx + R, cy + R, -90, 360f * p.trust / 100, false, pt);
        pt.setStyle(Paint.Style.FILL);
        pt.setColor(Ui.WARN);
        c.drawCircle(cx, cy, 20, pt);
        pt.setColor(Ui.TEXT);
        pt.setTypeface(Fonts.b());
        pt.setTextAlign(Paint.Align.CENTER);
        pt.setTextSize(34);
        c.drawText(String.valueOf(p.trust), cx, cy + R + 56, pt);
        // подписи
        pt.setTextAlign(Paint.Align.LEFT);
        pt.setTextSize(64);
        pt.setColor(Ui.OK);
        c.drawText("HANIS", 64, H - 250, pt);
        pt.setTypeface(Typeface.DEFAULT);
        pt.setTextSize(38);
        pt.setColor(Ui.TEXT);
        String cap = p.caption.length() > 46 ? p.caption.substring(0, 45) + "…" : p.caption;
        if (!cap.isEmpty()) c.drawText(cap, 64, H - 180, pt);
        pt.setColor(Ui.MUTED);
        pt.setTextSize(32);
        c.drawText("снято здесь и сейчас · " + Views.trustLabel(p.trust).toLowerCase() + " · код " + p.code, 64, H - 110, pt);
        File f = new File(p.dir, "card.png");
        try (FileOutputStream o = new FileOutputStream(f)) { out.compress(Bitmap.CompressFormat.PNG, 100, o); } catch (Exception ignored) { }
        return f;
    }
}
