package am.hanis.app;

import android.content.Context;
import android.graphics.Typeface;
import android.util.SparseArray;

/** Шрифт Inter (переменный): один файл, любая насыщенность. */
final class Fonts {
    private Fonts() {}

    private static final SparseArray<Typeface> cache = new SparseArray<>();

    static synchronized Typeface w(Context c, int weight) {
        Typeface t = cache.get(weight);
        if (t != null) return t;
        try {
            t = new Typeface.Builder(c.getAssets(), "inter.ttf").setFontVariationSettings("'wght' " + weight).setWeight(weight).build();
        } catch (Exception ignored) { }
        if (t == null) t = weight >= 600 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
        cache.put(weight, t);
        return t;
    }

    static synchronized Typeface b() {
        Typeface t = cache.get(700);
        return t == null ? Typeface.DEFAULT_BOLD : t;
    }
}
