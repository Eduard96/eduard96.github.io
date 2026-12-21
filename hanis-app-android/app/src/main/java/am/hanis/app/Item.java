package am.hanis.app;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Один момент в ленте: демо-сцена или настоящая съёмка с телефона. */
final class Item {
    String id, author, text = "", topic = "", city = "", scene;
    long created;
    int views, likes, coms, shares, dur;
    boolean demo, liked, saved, at;
    double lat, lon;
    final int[] feels = new int[Feel.values().length];
    final Map<String, Integer> words = new LinkedHashMap<>();
    Feel mine;
    String myWord = "";
    JSONArray list = new JSONArray();
    Social.Post post;

    int total() { int s = 0; for (int f : feels) s += f; return s; }

    int share(Feel f) { int t = total(); return t == 0 ? 0 : Math.round(100f * feels[f.ordinal()] / t); }

    int positive() {
        int t = total(), s = 0;
        for (Feel f : Feel.values()) if (f.sign > 0) s += feels[f.ordinal()];
        return t == 0 ? 0 : Math.round(100f * s / t);
    }

    /** Чувства по убыванию, только встретившиеся. «Другое» всегда в конце. */
    List<Feel> ranked() {
        List<Feel> l = new ArrayList<>();
        for (Feel f : Feel.values()) if (feels[f.ordinal()] > 0 && f != Feel.OTHER) l.add(f);
        Collections.sort(l, (a, b) -> feels[b.ordinal()] - feels[a.ordinal()]);
        return l;
    }

    boolean has(Feel f) {
        List<Feel> r = ranked();
        for (int i = 0; i < Math.min(2, r.size()); i++) if (r.get(i) == f) return true;
        return mine == f;
    }

    static String n(int v) {
        if (v < 1000) return String.valueOf(v);
        String u = v < 1_000_000 ? "K" : "M";
        float k = v / (v < 1_000_000 ? 1000f : 1_000_000f);
        return k >= 100 || Math.abs(k - Math.round(k)) < .05f ? Math.round(k) + u : String.format(Locale.US, "%.1f%s", k, u);
    }

    String durText() { return dur >= 300 ? dur / 60 + " мин" : String.format(Locale.US, "%d:%02d", dur / 60, dur % 60); }
}
