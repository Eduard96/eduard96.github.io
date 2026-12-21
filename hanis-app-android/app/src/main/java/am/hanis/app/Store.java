package am.hanis.app;

import android.content.Context;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/** Моменты, чувства, подписки. Всё лежит на телефоне; сервер подключится сюда же. */
final class Store {
    private Store() {}

    static final String[] CITIES = {"Ереван", "Дилижан", "Гюмри", "Севан"};
    static final double[][] AT = {{40.178, 44.513}, {40.741, 44.863}, {40.789, 43.847}, {40.555, 44.955}};
    private static final long BOOT = System.currentTimeMillis();

    // автор | текст | сцена | тема | город | часов назад | просмотры | ♥ | комментарии | репосты | секунд | чувства по порядку Feel | слова | место
    private static final String[] DEMO = {
            "Путешествия по Армении|Закат над Ереваном 💜|sunset|Природа|Ереван|1|12400|1100|142|87|32|1394,1107,287,492,369,0,246,0,205|Красиво:756,Уютно:421,Грустно:203,Мотивирует:187,Тревожно:121|40.1910,44.5360",
            "Наука и жизнь|Как работает мозг, когда мы учимся и запоминаем новое? 🧠|mind|Наука|Ереван|2|256000|32000|412|1200|480|820,410,2960,90,310,60,3890,8420,540|Захватывает:3120,Понятно:1840,Сложно:760|40.1806,44.5267",
            "Ереван сегодня|Город, который вдохновляет ✨|ararat|Город|Ереван|3|48200|2300|287|121|45|1240,980,2110,120,60,890,240,310,150|Дом:940,Гордость:812,Простор:405|40.1915,44.5155",
            "Мир вокруг нас|Иногда стоит просто остановиться и посмотреть на небо...|sky|Природа|Севан|3|61000|4300|287|1100|24|934,2100,726,412,243,180,96,120,130|Тихо:1020,Светло:640,Одиноко:188|40.5640,45.0110",
            "Книги и люди|Эта книга изменила мой взгляд на многие вещи...|book|Книги|Гюмри|5|18700|2100|163|240|52|410,1320,1480,210,70,120,190,860,90|Тепло:702,Уютно:655,Хочу читать:512|40.7860,43.8410",
            "Жизнь в Ереване|Прогулка по городу вечером 🙂|night|Город|Ереван|1|1200|243|37|52|38|96,120,64,18,12,41,9,14,8|Уютно:61,Красиво:48|40.1777,44.5126",
            "Городской лайф|Двор, в котором время идёт медленнее|tree|Город|Ереван|4|9400|870|58|64|41|310,1240,160,70,12,95,8,40,33|Детство:310,Тень:120|40.1840,44.5030",
            "Горный свет|Луг под горой: десять минут тишины|flowers|Природа|Дилижан|6|22300|3400|201|390|36|720,840,1960,40,10,330,150,90,44|Дышу:890,Свобода:530|40.7560,44.8830",
            "Дорога домой|Туман спустился раньше нас|blue|Дорога|Дилижан|7|15100|1500|119|98|29|60,520,140,1620,430,30,110,80,75|Медленно:402,Холодно:260|40.7280,44.8400",
            "Пульс города|Гроза подошла за пять минут|storm|Погода|Гюмри|8|33800|1900|344|510|18|90,40,310,220,2240,10,1180,260,96|Страшно:810,Мощно:760|40.7950,43.8550",
            "Двое|Здесь мы договорились остаться|love|Люди|Ереван|9|27500|5200|418|330|27|620,410,560,130,20,3480,40,30,60|Нежно:1240,Навсегда:530|40.1860,44.5150"
    };

    static List<Item> all(Context c) {
        List<Item> out = new ArrayList<>();
        for (Social.Post p : Social.all(c)) if (p.published) out.add(real(c, p));
        if (Social.prefs(c).getBoolean("demo", true)) for (int i = 0; i < DEMO.length; i++) out.add(demo(c, i));
        return out;
    }

    private static Item demo(Context c, int i) {
        String[] f = DEMO[i].split("\\|");
        Item t = new Item();
        t.id = "demo" + i;
        t.demo = true;
        t.author = f[0];
        t.text = f[1];
        t.scene = f[2];
        t.topic = f[3];
        t.city = f[4];
        t.created = BOOT - Integer.parseInt(f[5]) * 3600_000L - 60_000L;
        t.views = Integer.parseInt(f[6]);
        t.likes = Integer.parseInt(f[7]);
        t.coms = Integer.parseInt(f[8]);
        t.shares = Integer.parseInt(f[9]);
        t.dur = Integer.parseInt(f[10]);
        String[] fe = f[11].split(",");
        for (int k = 0; k < fe.length; k++) t.feels[k] = Integer.parseInt(fe[k]);
        for (String w : f[12].split(",")) { String[] kv = w.split(":"); t.words.put(kv[0], Integer.parseInt(kv[1])); }
        String[] ll = f[13].split(",");
        t.lat = Double.parseDouble(ll[0]);
        t.lon = Double.parseDouble(ll[1]);
        t.at = true;
        try {
            JSONObject s = new JSONObject(Social.prefs(c).getString("st_" + t.id, "{}"));
            t.liked = s.optBoolean("like");
            t.saved = s.optBoolean("save");
            t.mine = Feel.at(s.optInt("feel", -1));
            t.myWord = s.optString("word", "");
            if (s.optJSONArray("list") != null) t.list = s.optJSONArray("list");
        } catch (Exception ignored) { }
        if (t.liked) t.likes++;
        if (t.mine != null) t.feels[t.mine.ordinal()]++;
        if (!t.myWord.isEmpty()) addWord(t, t.myWord, 1);
        return t;
    }

    static Item real(Context c, Social.Post p) {
        Item t = new Item();
        t.id = p.dir.getName();
        t.post = p;
        t.author = p.author;
        t.text = p.caption;
        t.created = p.created;
        t.likes = p.likes;
        t.liked = p.liked;
        t.saved = p.j.optBoolean("saved");
        t.topic = "Моменты";
        t.dur = p.durS;
        t.list = Social.comments(p);
        if (p.hasLoc) {
            t.at = true;
            t.lat = p.lat;
            t.lon = p.lon;
            double best = 40_000;
            for (int i = 0; i < AT.length; i++) {
                double m = Social.meters(p.lat, p.lon, AT[i][0], AT[i][1]);
                if (m < best) { best = m; t.city = CITIES[i]; }
            }
        }
        String me = Social.me(c);
        JSONObject fe = p.j.optJSONObject("feels");
        if (fe != null) for (Iterator<String> it = fe.keys(); it.hasNext(); ) {
            String who = it.next();
            Feel f = Feel.at(fe.optInt(who, -1));
            if (f == null) continue;
            t.feels[f.ordinal()]++;
            if (who.equals(me)) t.mine = f;
        }
        JSONObject wo = p.j.optJSONObject("words");
        if (wo != null) for (Iterator<String> it = wo.keys(); it.hasNext(); ) {
            String who = it.next(), w = wo.optString(who, "");
            if (w.isEmpty()) continue;
            addWord(t, w, 1);
            if (who.equals(me)) t.myWord = w;
        }
        return t;
    }

    private static void addWord(Item t, String w, int d) {
        Integer v = t.words.get(w);
        int n = (v == null ? 0 : v) + d;
        if (n <= 0) t.words.remove(w); else t.words.put(w, n);
    }

    static void save(Context c, Item t) {
        if (t.post != null) {
            try {
                t.post.liked = t.liked;
                t.post.likes = t.likes;
                t.post.j.put("saved", t.saved);
                put(t.post.j, "feels", Social.me(c), t.mine == null ? null : t.mine.ordinal());
                put(t.post.j, "words", Social.me(c), t.myWord.isEmpty() ? null : t.myWord);
                t.post.j.put("comments", t.list);
            } catch (Exception ignored) { }
            Social.save(t.post);
            return;
        }
        try {
            JSONObject s = new JSONObject();
            s.put("like", t.liked);
            s.put("save", t.saved);
            s.put("feel", t.mine == null ? -1 : t.mine.ordinal());
            s.put("word", t.myWord);
            s.put("list", t.list);
            Social.prefs(c).edit().putString("st_" + t.id, s.toString()).apply();
        } catch (Exception ignored) { }
    }

    private static void put(JSONObject j, String key, String who, Object v) throws Exception {
        JSONObject o = j.optJSONObject(key);
        if (o == null) o = new JSONObject();
        if (v == null) o.remove(who); else o.put(who, v);
        j.put(key, o);
    }

    static void like(Context c, Item t) {
        t.liked = !t.liked;
        t.likes = Math.max(0, t.likes + (t.liked ? 1 : -1));
        save(c, t);
    }

    /** Повторное касание того же чувства снимает его. */
    static void feel(Context c, Item t, Feel f) {
        if (t.mine != null) t.feels[t.mine.ordinal()]--;
        t.mine = t.mine == f ? null : f;
        if (t.mine != null) t.feels[t.mine.ordinal()]++;
        save(c, t);
    }

    /** Своё чувство словом: ложится в «Другое», слово видно всем. */
    static void own(Context c, Item t, String w) {
        if (t.mine != Feel.OTHER) feel(c, t, Feel.OTHER);
        if (!w.equals(t.myWord)) word(c, t, w);
        remember(c, w);
    }

    static void remember(Context c, String w) {
        List<String> l = owns(c);
        l.remove(w);
        l.add(0, w);
        Social.prefs(c).edit().putString("owns", String.join("|", l.subList(0, Math.min(8, l.size())))).apply();
    }

    /** Мои прежние слова, новые первыми. */
    static List<String> owns(Context c) {
        List<String> l = new ArrayList<>();
        for (String x : Social.prefs(c).getString("owns", "").split("\\|")) if (!x.isEmpty()) l.add(x);
        return l;
    }

    // ---------- «чувствую здесь»: чувство в точке, без видео ----------
    static final class Sense { double lat, lon; long ts; String who, word; Feel feel; }

    private static java.io.File senseFile(Context c) { return new java.io.File(c.getExternalFilesDir(null), "senses.json"); }

    static synchronized List<Sense> senses(Context c) {
        List<Sense> l = new ArrayList<>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(Util.readText(senseFile(c)));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Sense s = new Sense();
                s.lat = o.getDouble("lat");
                s.lon = o.getDouble("lon");
                s.ts = o.getLong("ts");
                s.who = o.optString("who");
                s.word = o.optString("word");
                s.feel = Feel.at(o.getInt("feel"));
                if (s.feel != null) l.add(s);
            }
        } catch (Exception ignored) { }
        return l;
    }

    static synchronized void sense(Context c, android.location.Location at, Feel f, String word) {
        org.json.JSONArray a;
        try { a = new org.json.JSONArray(Util.readText(senseFile(c))); } catch (Exception e) { a = new org.json.JSONArray(); }
        try {
            a.put(new JSONObject().put("lat", at.getLatitude()).put("lon", at.getLongitude()).put("acc", at.getAccuracy())
                    .put("ts", System.currentTimeMillis()).put("who", Social.me(c)).put("feel", f.ordinal()).put("word", word));
        } catch (Exception ignored) { }
        Util.writeText(senseFile(c), a.toString());
        if (!word.isEmpty()) remember(c, word);
    }

    static void word(Context c, Item t, String w) {
        if (!t.myWord.isEmpty()) addWord(t, t.myWord, -1);
        t.myWord = t.myWord.equals(w) ? "" : w;
        if (!t.myWord.isEmpty()) addWord(t, t.myWord, 1);
        save(c, t);
    }

    static void comment(Context c, Item t, String text) {
        try {
            JSONObject o = new JSONObject();
            o.put("a", Social.me(c));
            o.put("t", text);
            o.put("ts", System.currentTimeMillis());
            t.list.put(o);
        } catch (Exception ignored) { }
        save(c, t);
    }

    static int comCount(Item t) { return t.coms + t.list.length(); }

    // ---------- подписки ----------
    static boolean follows(Context c, String a) { return Social.prefs(c).getStringSet("follow", Collections.emptySet()).contains(a); }

    static void follow(Context c, String a) {
        Set<String> s = new HashSet<>(Social.prefs(c).getStringSet("follow", Collections.emptySet()));
        if (!s.remove(a)) s.add(a);
        Social.prefs(c).edit().putStringSet("follow", s).apply();
    }
}
