package am.hanis.app;

import android.content.Context;
import android.graphics.Color;

/** Две палитры макета. Каждый экран просит свою, настройка в профиле может закрепить одну на всё. */
final class Pal {
    final boolean dark;
    final int bg, card, text, muted, line, chip, chipOn, accent, panel, panelText;

    private Pal(boolean dark, String... c) {
        this.dark = dark;
        bg = Color.parseColor(c[0]);
        card = Color.parseColor(c[1]);
        text = Color.parseColor(c[2]);
        muted = Color.parseColor(c[3]);
        line = Color.parseColor(c[4]);
        chip = Color.parseColor(c[5]);
        chipOn = Color.parseColor(c[6]);
        accent = Color.parseColor(c[7]);
        panel = Color.parseColor(c[8]);
        panelText = Color.parseColor(c[9]);
    }

    static final Pal DARK = new Pal(true, "#0A0B12", "#181924", "#F3F3F8", "#9A9CAE", "#262735", "#1E1F2C", "#3B3570", "#7060FF", "#EB20222E", "#FFFFFF");
    static final Pal LIGHT = new Pal(false, "#FFFFFF", "#F5F4FE", "#12131A", "#6F7285", "#ECECF4", "#F0EFFB", "#DCD6FF", "#4A3AF0", "#E9E7FD", "#12131A");

    /** 0 — как в макете, 1 — светлая везде, 2 — тёмная везде. */
    static int mode(Context c) { return Social.prefs(c).getInt("theme", 0); }

    static Pal of(Context c, boolean darkInDesign) {
        int m = mode(c);
        return m == 1 ? LIGHT : m == 2 ? DARK : darkInDesign ? DARK : LIGHT;
    }
}
