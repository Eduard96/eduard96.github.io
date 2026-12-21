package am.hanis.app;

import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Панель чувств под моментом: вопрос, пять лиц, стрелка ко всем чувствам. */
final class FeelPanel extends LinearLayout {
    interface More { void open(Item t); }

    static final int NAMES = 1, COUNTS = 2, ARROW = 4;
    private static final Feel[] FIVE = {Feel.JOY, Feel.CALM, Feel.INSPIRE, Feel.SAD, Feel.ANX};
    static final Feel[] FEED = {Feel.INTEREST, Feel.CALM, Feel.INSPIRE, Feel.WOW, Feel.OTHER};

    private final Item t;
    private final String ask;
    private final int flags, fg;
    private final Feel[] set;
    private final More more;
    private Runnable changed;

    FeelPanel(Context c, Item t, String ask, int fill, int fg, int flags, Feel[] set, More more) {
        super(c);
        this.t = t;
        this.ask = ask;
        this.fg = fg;
        this.flags = flags;
        this.set = set == null ? FIVE : set;
        this.more = more;
        setOrientation(VERTICAL);
        setBackground(Ui.round(c, fill, 0, 16));
        setPadding(Ui.dp(c, 12), Ui.dp(c, 12), Ui.dp(c, 12), Ui.dp(c, 11));
        setClickable(true);
        build(null);
    }

    FeelPanel onChange(Runnable r) { changed = r; return this; }

    private void build(Feel pop) {
        Context c = getContext();
        removeAllViews();
        TextView q = Ui.text(c, t.mine == null ? ask : line(t), fg, 13.5f);
        q.setTypeface(Fonts.w(c, 600));
        q.setSingleLine(true);
        q.setEllipsize(android.text.TextUtils.TruncateAt.END);
        q.setPadding(Ui.dp(c, 4), 0, 0, Ui.dp(c, 9));
        addView(q);
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        Feel[] show = set.clone();
        boolean in = t.mine == null;
        for (Feel f : show) if (f == t.mine) in = true;
        if (!in) show[show.length - 1] = t.mine;      // чувство из полного списка встаёт на последнее место
        for (Feel f : show) row.addView(cell(f, f == pop), new LayoutParams(0, -2, 1));
        if ((flags & ARROW) != 0) {
            Ico a = new Ico(c, Ico.RIGHT, Color.alpha(fg) == 255 && Color.luminance(fg) > .5f ? 0xFFD9D6FF : 0xFF4A3AF0);
            int p = Ui.dp(c, 8);
            a.setPadding(p, p, p, p);
            a.setBackground(Ui.round(c, Color.luminance(fg) > .5f ? 0x33FFFFFF & 0x2AFFFFFF : 0xFFE4E1FF, 0, 16));
            a.setOnClickListener(v -> more.open(t));
            a.setContentDescription("Все чувства");
            LayoutParams al = new LayoutParams(Ui.dp(c, 31), Ui.dp(c, 31));
            al.leftMargin = Ui.dp(c, 4);
            row.addView(a, al);
        }
        addView(row);
    }

    static String line(Item t) {
        int same = t.feels[t.mine.ordinal()] - 1;
        return "У вас " + (t.mine == Feel.OTHER && !t.myWord.isEmpty() ? "«" + t.myWord.toLowerCase() + "»" : t.mine.name.toLowerCase()) + (same > 0 ? " · так же у " + Math.max(1, t.share(t.mine)) + "%" : " · вы первый");
    }

    private View cell(Feel f, boolean pop) {
        Context c = getContext();
        LinearLayout b = Ui.column(c);
        b.setGravity(Gravity.CENTER_HORIZONTAL);
        Feel.Face face = new Feel.Face(c, f);
        face.ring = t.mine == f;
        int s = Ui.dp(c, (flags & (NAMES | COUNTS)) != 0 ? 31 : 36);
        b.addView(face, new LayoutParams(s, s));
        String lab = (flags & COUNTS) != 0 ? Item.n(t.feels[f.ordinal()]) : (flags & NAMES) != 0 ? f.name : null;
        if (lab != null) {
            TextView n = Ui.text(c, lab, fg, (flags & COUNTS) != 0 ? 12.5f : 9.3f);
            n.setTypeface(Fonts.w(c, 500));
            n.setSingleLine(true);
            n.setLetterSpacing(-.015f);
            n.setGravity(Gravity.CENTER);
            n.setPadding(0, Ui.dp(c, 5), 0, 0);
            b.addView(n);
        }
        b.setContentDescription(f.name);
        if (t.mine != null && t.mine != f) face.setAlpha(.42f);
        if (pop) {
            face.setScaleX(.5f);
            face.setScaleY(.5f);
            face.animate().scaleX(1).scaleY(1).setDuration(420).setInterpolator(new OvershootInterpolator(3.4f));
        }
        b.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            if (f == Feel.OTHER && t.mine != Feel.OTHER) { more.open(t); return; }
            Store.feel(c, t, f);
            build(f);
            if (changed != null) changed.run();
        });
        return b;
    }
}
