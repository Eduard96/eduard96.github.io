package am.hanis.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** HANIS: лента, интересное, рядом, подборки по чувствам, настроения, сообщество, аналитика, профиль. */
public class MainActivity extends Activity {
    static final int HOME = 0, SEARCH = 1, BELL = 2, ME = 3, MOOD = 4, COMMUNITY = 5, MAP = 6;
    static final int FEED = 0, TALK = 1, MOODS = 2, NEAR = 3;      // виды карточек

    int screen = HOME, homeTab = 0, subTab = 0, commTab = 0;
    Feel mood;                    // выбранное чувство в ленте настроений, null — все
    String city = "Ереван", query = "", topic = "";
    int nearSort = 0;
    boolean nearTrust;
    List<Item> items = new ArrayList<>();
    static boolean fresh;
    private FrameLayout root, stage;
    private final ArrayDeque<View> stack = new ArrayDeque<>();     // экраны поверх: просмотр, аналитика
    private Pager feedPager, viewPager;
    private int feedPos;
    private int load;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        installCrashLog(this);
        for (int w : new int[]{400, 500, 600, 700}) Fonts.w(this, w);
        if (b != null) { screen = b.getInt("screen"); homeTab = b.getInt("home"); }
        root = new FrameLayout(this);
        stage = new FrameLayout(this);
        root.addView(stage, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        if (Social.prefs(this).getBoolean("askedPerm", false)) return;
        Social.prefs(this).edit().putBoolean("askedPerm", true).apply();
        askPermissions();
    }

    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putInt("screen", screen); b.putInt("home", homeTab); }

    @Override
    protected void onResume() {
        super.onResume();
        if (fresh) {          // только что опубликовано: показать первым в ленте
            fresh = false;
            while (!stack.isEmpty()) root.removeView(stack.pop());
            if (viewPager != null) { viewPager.stop(); viewPager = null; }
            if (feedPager != null) { feedPager.stop(); feedPager = null; }
            screen = HOME;
            homeTab = 0;
            feedPos = 0;
        }
        reload();
        if (viewPager != null) viewPager.resume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (feedPager != null) feedPager.stop();
        if (viewPager != null) viewPager.stop();
    }

    /** Читает моменты в фоне и перерисовывает текущий экран. */
    void reload() {
        final int my = ++load;
        Media.POOL.execute(() -> {
            List<Item> l = Store.all(this);
            runOnUiThread(() -> { if (my == load && !isDestroyed()) { items = l; if (stack.isEmpty()) show(); link(); } });
        });
    }

    /** Прямая ссылка внутрь: -e go "viewer:ararat". Работает один раз после запуска. */
    private void link() {
        String g = getIntent().getStringExtra("go");
        if (g == null) return;
        getIntent().removeExtra("go");
        String[] f = (g + "::").split(":", -1);
        Item t = items.isEmpty() ? null : items.get(0);
        for (Item x : items) if (f[1].equals(x.scene)) t = x;
        switch (f[0]) {
            case "home": homeTab = Integer.parseInt(f[1]); go(HOME); show(); break;
            case "tab": commTab = Integer.parseInt(f[1]); go(COMMUNITY); break;
            case "mood": mood = Feel.at(Integer.parseInt(f[1])); go(MOOD); break;
            case "screen": go(Integer.parseInt(f[1])); break;
            case "viewer": if (t != null) openViewer(t); break;
            case "analytics": if (t != null) analytics(t); break;
            case "feel": if (t != null) feelSheet(t); break;
            case "talk": if (t != null) comments(t, () -> { }); break;
            default:
        }
    }

    int dp(float v) { return Ui.dp(this, v); }

    Pal pal() {
        boolean dark = screen == HOME ? homeTab != 1 : screen == BELL || screen == ME || screen == COMMUNITY || screen == MAP;
        return Pal.of(this, dark);
    }

    void bars(int top, int bottom, boolean light) {
        getWindow().setStatusBarColor(top);
        getWindow().setNavigationBarColor(bottom);
        getWindow().getDecorView().setSystemUiVisibility(light ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
    }

    // =====================================================================
    // каркас экрана: шапка, содержимое, нижняя панель
    // =====================================================================
    void show() {
        Pal p = pal();
        if (screen != MAP && mapPlaces != null) { mapPlaces.stop(); mapPlaces = null; }
        if (feedPager != null) { feedPos = feedPager.current(); feedPager.stop(); feedPager = null; }
        bars(p.bg, p.bg, !p.dark);
        root.setBackgroundColor(p.bg);
        LinearLayout col = Ui.column(this);
        col.setBackgroundColor(p.bg);
        FrameLayout body = new FrameLayout(this);
        switch (screen) {
            case HOME: home(col, body, p); break;
            case SEARCH: search(col, body, p); break;
            case BELL: bell(col, body, p); break;
            case ME: me(col, body, p); break;
            case MOOD: moods(col, body, p); break;
            case MAP: map(col, body, p); break;
            default: community(col, body, p);
        }
        col.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        col.addView(nav(p), new LinearLayout.LayoutParams(-1, dp(62)));
        stage.removeAllViews();
        stage.addView(col, new FrameLayout.LayoutParams(-1, -1));
        if (feedPager != null) { feedPager.scrollToPosition(Math.min(feedPos, Math.max(0, feedPager.list.size() - 1))); feedPager.resume(); }
    }

    void go(int s) {
        if (s != MAP) mapAt = null;
        if (s == HOME && screen == HOME) { feedPos = 0; if (feedPager != null) { feedPager.smoothScrollToPosition(0); return; } }
        screen = s;
        if (s == SEARCH) query = "";
        show();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        View last = root.getChildAt(root.getChildCount() - 1);
        if (last instanceof Sheet) { ((Sheet) last).close(); return; }
        if (!stack.isEmpty()) { pop(); return; }
        if (screen == SEARCH && !query.isEmpty()) { query = ""; show(); return; }
        if (screen == MOOD || screen == COMMUNITY || screen == MAP) { go(SEARCH); return; }
        if (screen != HOME) { go(HOME); return; }
        if (homeTab != 0) { homeTab = 0; show(); return; }
        super.onBackPressed();
    }

    void push(View v) {
        stack.push(v);
        root.addView(v, new FrameLayout.LayoutParams(-1, -1));
        v.setTranslationX(getResources().getDisplayMetrics().widthPixels * .35f);
        v.setAlpha(0);
        v.animate().translationX(0).alpha(1).setDuration(230).setInterpolator(new DecelerateInterpolator(1.8f));
        if (feedPager != null) feedPager.stop();
    }

    void pop() {
        View v = stack.pop();
        if (viewPager != null && v.findViewById(viewPager.getId()) == viewPager) { viewPager.stop(); viewPager = null; }
        v.animate().translationX(root.getWidth() * .4f).alpha(0).setDuration(180).withEndAction(() -> root.removeView(v));
        if (stack.isEmpty()) show();
        else if (viewPager != null) { viewPager.refresh(); bars(Color.BLACK, Color.BLACK, false); viewPager.resume(); }
    }

    private View nav(Pal p) {
        LinearLayout n = new LinearLayout(this);
        n.setBackgroundColor(p.dark ? 0xFF0E0F17 : p.bg);
        n.setGravity(Gravity.CENTER_VERTICAL);
        int on = screen >= MOOD ? SEARCH : screen;
        n.addView(navItem(p, Ico.HOME, "Главная", on == HOME, HOME), new LinearLayout.LayoutParams(0, -1, 1));
        n.addView(navItem(p, Ico.SEARCH, "Чувства", on == SEARCH, SEARCH), new LinearLayout.LayoutParams(0, -1, 1));
        FrameLayout mid = new FrameLayout(this);
        Ico plus = new Ico(this, Ico.PLUS, Color.WHITE);
        plus.setPadding(dp(8), dp(8), dp(8), dp(8));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF6E5BFF, 0xFF4A37EE});
        g.setCornerRadius(dp(p.dark ? 20 : 12));
        plus.setBackground(g);
        plus.setContentDescription("Снять момент");
        plus.setOnClickListener(v -> startActivity(new Intent(this, CaptureActivity.class)));
        mid.addView(plus, new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER));
        n.addView(mid, new LinearLayout.LayoutParams(0, -1, 1));
        n.addView(navItem(p, Ico.BELL, "Уведомления", on == BELL, BELL), new LinearLayout.LayoutParams(0, -1, 1));
        n.addView(navItem(p, Ico.USER, "Профиль", on == ME, ME), new LinearLayout.LayoutParams(0, -1, 1));
        return n;
    }

    private View navItem(Pal p, String ico, String name, boolean on, int target) {
        LinearLayout c = Ui.column(this);
        c.setGravity(Gravity.CENTER);
        int col = on ? (p.dark ? 0xFF8576FF : p.accent) : p.muted;
        c.addView(new Ico(this, ico, col).filled(on && !ico.equals(Ico.SEARCH)), new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView t = txt(name, col, 10, on ? 600 : 500);
        t.setSingleLine(true);
        t.setPadding(0, dp(4), 0, 0);
        c.addView(t);
        c.setOnClickListener(v -> go(target));
        return c;
    }

    // ---------- мелкие детали ----------
    TextView txt(String s, int color, float sp, int weight) {
        TextView t = Ui.text(this, s, color, sp);
        t.setTypeface(Fonts.w(this, weight));
        return t;
    }

    Ico ico(String d, int color, int padDp, View.OnClickListener l) {
        Ico i = new Ico(this, d, color);
        i.setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp));
        if (l != null) i.setOnClickListener(l);
        return i;
    }

    TextView chip(String s, int fill, int fg, View.OnClickListener l) {
        TextView t = txt(s, fg, 13, 500);
        t.setSingleLine(true);
        t.setBackground(Ui.round(this, fill, 0, 17));
        t.setPadding(dp(14), dp(7), dp(14), dp(7));
        if (l != null) t.setOnClickListener(l);
        return t;
    }

    static LinearLayout.LayoutParams lp(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams x = new LinearLayout.LayoutParams(w, h);
        x.setMargins(l, t, r, b);
        return x;
    }

    LinearLayout head(LinearLayout col) {
        LinearLayout h = new LinearLayout(this);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(dp(14), 0, dp(10), 0);
        col.addView(h, new LinearLayout.LayoutParams(-1, dp(54)));
        return h;
    }

    View avatar(Item t, String name) {
        if (t != null && t.scene != null) {
            Media.Scene v = new Media.Scene(this, t.scene, 1, false, false);
            Media.round(v, 60);
            return v;
        }
        return new Views.Avatar(this, name);
    }

    RecyclerView list(FrameLayout body, List<Item> l, int kind, Pal p, View top) {
        RecyclerView r = new RecyclerView(this);
        r.setLayoutManager(new LinearLayoutManager(this));
        r.setItemAnimator(null);
        r.setAdapter(new Cards(l, kind, p, top));
        body.addView(r, new FrameLayout.LayoutParams(-1, -1));
        return r;
    }

    View nothing(Pal p, String head, String sub) {
        LinearLayout b = Ui.column(this);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(36), dp(20), dp(36), dp(40));
        b.addView(new Views.Dots(this), new LinearLayout.LayoutParams(dp(200), dp(200)));
        TextView t = txt(head, p.text, 19, 700);
        t.setGravity(Gravity.CENTER);
        b.addView(t);
        TextView s = txt(sub, p.muted, 14, 400);
        s.setGravity(Gravity.CENTER);
        s.setPadding(0, dp(8), 0, 0);
        b.addView(s);
        return b;
    }

    // =====================================================================
    // главная: лента · интересное · рядом
    // =====================================================================
    private void home(LinearLayout col, FrameLayout body, Pal p) {
        LinearLayout h = head(col);
        h.addView(new Views.Logo(this), new LinearLayout.LayoutParams(dp(46), dp(30)));
        LinearLayout tabs = new LinearLayout(this);
        tabs.setGravity(Gravity.CENTER);
        String[] n = {"Лента", "Интересное", "Рядом"};
        for (int i = 0; i < 3; i++) {
            final int k = i;
            TextView f = txt(n[i], homeTab == i ? p.text : p.muted, 14, homeTab == i ? 600 : 500);
            f.setGravity(Gravity.CENTER);
            f.setSingleLine(true);
            if (homeTab == i) {
                android.graphics.drawable.LayerDrawable u = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{Ui.round(this, p.accent, 0, 2)});
                u.setLayerGravity(0, Gravity.BOTTOM | Gravity.FILL_HORIZONTAL);
                u.setLayerHeight(0, dp(3));
                f.setBackground(u);
            }
            f.setOnClickListener(v -> { if (homeTab != k) { homeTab = k; show(); } });
            tabs.addView(f, lp(-2, dp(40), dp(9), dp(4), dp(9), 0));
        }
        h.addView(tabs, new LinearLayout.LayoutParams(0, -1, 1));
        h.addView(ico(Ico.SEARCH, p.text, 9, v -> { go(SEARCH); openSearch(); }), new LinearLayout.LayoutParams(dp(40), dp(40)));
        View me = avatar(null, Social.me(this));
        me.setOnClickListener(v -> go(ME));
        h.addView(me, lp(dp(28), dp(28), dp(2), 0, dp(2), 0));

        if (homeTab == 0) {
            if (items.isEmpty()) { body.addView(nothing(p, "Здесь пока тихо", "Снимите момент, где вы сейчас. Кнопка «+» внизу.")); return; }
            feedPager = new Pager(items, false);
            body.addView(feedPager, new FrameLayout.LayoutParams(-1, -1));
        } else if (homeTab == 1) {
            LinearLayout seg = row();
            seg.setPadding(dp(16), dp(4), dp(16), dp(6));
            String[] s = {"Для вас", "Подписки"};
            for (int i = 0; i < 2; i++) {
                final int k = i;
                seg.addView(chip(s[i], subTab == i ? p.chipOn : p.chip, subTab == i ? p.accent : p.text, v -> { subTab = k; show(); }), lp(-2, -2, 0, 0, dp(8), 0));
            }
            List<Item> l = new ArrayList<>();
            for (Item t : items) if (subTab == 0 || Store.follows(this, t.author)) l.add(t);
            if (subTab == 0) forYou(l);
            if (l.isEmpty()) { LinearLayout c = Ui.column(this); c.addView(seg); c.addView(nothing(p, "Подписок пока нет", "Нажмите «Подписаться» у автора, и его моменты соберутся здесь.")); body.addView(c); }
            else list(body, l, FEED, p, seg);
        } else near(body, p);
    }

    /** Сначала то, где люди чувствуют похожее на ваши последние отклики. */
    private void forYou(List<Item> l) {
        int[] my = new int[Feel.values().length];
        int n = 0;
        for (Item t : items) if (t.mine != null) { my[t.mine.ordinal()]++; n++; }
        if (n == 0) { for (int i = 0; i < l.size(); i++) if ("mind".equals(l.get(i).scene)) { l.add(0, l.remove(i)); break; } return; }
        final Map<Item, Float> sc = new LinkedHashMap<>();
        for (Item t : l) {
            float s = 0;
            for (Feel f : Feel.values()) s += my[f.ordinal()] * t.share(f);
            sc.put(t, s / n - (t.mine != null ? 40 : 0));
        }
        Collections.sort(l, (a, b) -> Float.compare(sc.get(b), sc.get(a)));
    }

    LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    // ---------- рядом ----------
    private void near(FrameLayout body, Pal p) {
        LinearLayout h = row();
        h.setPadding(dp(16), dp(8), dp(12), dp(4));
        h.addView(new Views.Pin(this), new LinearLayout.LayoutParams(dp(26), dp(30)));
        h.addView(txt("Рядом", p.text, 18, 700), lp(0, -2, dp(10), 0, 0, 0));
        ((LinearLayout.LayoutParams) h.getChildAt(1).getLayoutParams()).weight = 1;
        LinearLayout c = row();
        c.setBackground(Ui.round(this, p.chip, 0, 17));
        c.setPadding(dp(14), 0, dp(8), 0);
        c.addView(txt(city.isEmpty() ? "Вся Армения" : city, p.text, 13, 500));
        c.addView(ico(Ico.DOWN, p.text, 4, null), new LinearLayout.LayoutParams(dp(22), dp(22)));
        c.setOnClickListener(v -> citySheet());
        h.addView(c, new LinearLayout.LayoutParams(-2, dp(34)));
        h.addView(chip("Карта", p.chipOn, p.dark ? Color.WHITE : p.accent, v -> { int i = Arrays.asList(Store.CITIES).indexOf(city); if (i >= 0) mapAt = new double[]{Store.AT[i][0], Store.AT[i][1], 12.4}; go(MAP); }), lp(-2, dp(34), dp(8), 0, 0, 0));
        h.addView(ico(Ico.SLIDERS, nearSort > 0 || nearTrust ? p.accent : p.text, 9, v -> nearSheet()), lp(dp(42), dp(42), dp(4), 0, 0, 0));
        List<Item> l = new ArrayList<>();
        for (Item t : items) {
            if (!city.isEmpty() && !city.equals(t.city)) continue;
            if (nearTrust && (t.post == null || t.post.trust < 75)) continue;
            l.add(t);
        }
        if (nearSort == 0) Collections.sort(l, (a, b) -> Long.compare(b.created, a.created));
        else Collections.sort(l, (a, b) -> b.positive() - a.positive());
        if (nearSort == 0 && l.size() > 1 && "sunset".equals(l.get(0).scene)) Collections.swap(l, 0, 1);
        if (l.isEmpty()) { LinearLayout b = Ui.column(this); b.addView(h); b.addView(nothing(p, "Рядом пока тихо", "Снимите первый момент в этом месте.")); body.addView(b); }
        else list(body, l, NEAR, p, h);
    }

    private void citySheet() {
        Sheet s = new Sheet(this, pal(), "Где смотрим");
        List<String> l = new ArrayList<>(Arrays.asList(Store.CITIES));
        l.add("");
        for (String x : l) s.body.addView(line(s.pal, x.isEmpty() ? "Вся Армения" : x, Ico.PIN, x.equals(city), v -> { city = x; s.close(); show(); }));
        s.open(root);
    }

    private void nearSheet() {
        Sheet s = new Sheet(this, pal(), "Порядок и отбор");
        s.body.addView(line(s.pal, "Сначала новые", Ico.UP, nearSort == 0, v -> { nearSort = 0; s.close(); show(); }));
        s.body.addView(line(s.pal, "Сначала светлые чувства", Ico.HEART, nearSort == 1, v -> { nearSort = 1; s.close(); show(); }));
        s.body.addView(line(s.pal, "Доверие 75 и выше", Ico.SHIELD, nearTrust, v -> { nearTrust = !nearTrust; s.close(); show(); }));
        s.open(root);
    }

    View line(Pal p, String s, String icon, boolean on, View.OnClickListener l) {
        LinearLayout r = row();
        r.addView(new Ico(this, icon, on ? p.accent : p.text), lp(dp(22), dp(22), 0, 0, dp(14), 0));
        TextView t = txt(s, on ? p.accent : p.text, 15, on ? 600 : 500);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (on) r.addView(new Ico(this, Ico.CHECK, p.accent), new LinearLayout.LayoutParams(dp(20), dp(20)));
        r.setPadding(0, dp(13), 0, dp(13));
        r.setOnClickListener(l);
        return r;
    }

    // =====================================================================
    // страницы на весь экран: лента и просмотр
    // =====================================================================
    final class Pager extends RecyclerView {
        final List<Item> list;
        final boolean full;
        private final LinearLayoutManager lm = new LinearLayoutManager(MainActivity.this);
        private Page cur;
        private boolean on;

        Pager(List<Item> l, boolean full) {
            super(MainActivity.this);
            this.list = l;
            this.full = full;
            setId(View.generateViewId());
            setLayoutManager(lm);
            setItemAnimator(null);
            setOverScrollMode(OVER_SCROLL_NEVER);
            new PagerSnapHelper().attachToRecyclerView(this);
            setAdapter(new Adapter<Hold>() {
                @Override public Hold onCreateViewHolder(ViewGroup g, int t) {
                    FrameLayout f = new FrameLayout(MainActivity.this);
                    f.setLayoutParams(new RecyclerView.LayoutParams(-1, -1));
                    return new Hold(f);
                }
                @Override public void onBindViewHolder(Hold h, int i) {
                    ((FrameLayout) h.itemView).removeAllViews();
                    ((FrameLayout) h.itemView).addView(new Page(list.get(i), full), new FrameLayout.LayoutParams(-1, -1));
                }
                @Override public void onViewRecycled(Hold h) { ((FrameLayout) h.itemView).removeAllViews(); }
                @Override public int getItemCount() { return list.size(); }
            });
            addOnScrollListener(new OnScrollListener() {
                @Override public void onScrollStateChanged(RecyclerView r, int s) { if (s == SCROLL_STATE_IDLE) settle(); }
            });
            addOnLayoutChangeListener((v, a, b, c, d, e, f, g, h) -> post(this::settle));
        }

        int current() { int i = lm.findFirstCompletelyVisibleItemPosition(); return i < 0 ? Math.max(0, lm.findFirstVisibleItemPosition()) : i; }

        private void settle() {
            View v = lm.findViewByPosition(current());
            Page pg = v instanceof FrameLayout && ((FrameLayout) v).getChildCount() > 0 ? (Page) ((FrameLayout) v).getChildAt(0) : null;
            if (pg == cur) return;
            if (cur != null) cur.play.pause();
            cur = pg;
            if (cur != null && on) cur.play.play();
        }

        void resume() { on = true; post(() -> { settle(); if (cur != null && on && !cur.held) cur.play.play(); }); }
        void stop() { on = false; if (cur != null) cur.play.pause(); }
        void refresh() { cur = null; getAdapter().notifyDataSetChanged(); }
    }

    static final class Hold extends RecyclerView.ViewHolder { Hold(View v) { super(v); } }

    final class Page extends FrameLayout {
        final Media.Play play;
        final Item t;
        boolean held;
        private final FrameLayout over;
        private Ico like;
        private TextView likes;

        Page(Item t, boolean full) {
            super(MainActivity.this);
            this.t = t;
            Context c = MainActivity.this;
            FrameLayout card = new FrameLayout(c);
            FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(-1, -1);
            if (!full) { cl.setMargins(dp(10), dp(4), dp(10), dp(6)); Media.round(card, 16); }
            addView(card, cl);
            View m = Media.of(c, t, true, true, 0);
            play = (Media.Play) m;
            play.pause();
            play.sound(full);
            card.addView(m, new FrameLayout.LayoutParams(-1, -1));
            card.addView(new Fade(c), new FrameLayout.LayoutParams(-1, -1));
            over = new FrameLayout(c);
            card.addView(over, new FrameLayout.LayoutParams(-1, -1));
            GestureDetector gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                    if (!full) openViewer(t);
                    else if (over.getAlpha() < 1) over.animate().alpha(1).setDuration(150).withStartAction(() -> over.setVisibility(VISIBLE));
                    else toggle();
                    return true;
                }
                @Override public boolean onDoubleTap(MotionEvent e) { if (!t.liked) tapLike(); burst(e.getX(), e.getY()); return true; }
            });
            card.setClickable(true);
            card.setOnTouchListener((v, e) -> { gd.onTouchEvent(e); return true; });

            LinearLayout bottom = Ui.column(c);
            bottom.setPadding(dp(full ? 12 : 8), 0, dp(full ? 12 : 8), dp(full ? 14 : 8));
            // правый столбик
            LinearLayout rail = Ui.column(c);
            rail.setGravity(Gravity.CENTER_HORIZONTAL);
            if (full) rail.addView(avatar(t, t.author), lp(dp(38), dp(38), 0, 0, 0, dp(16)));
            like = new Ico(c, Ico.HEART, t.liked ? 0xFFFF5D7E : Color.WHITE).filled(true).shade();
            likes = act(rail, like, Item.n(t.likes), v -> tapLike());
            act(rail, new Ico(c, Ico.CHATDOTS, Color.WHITE).filled(true).shade(), Item.n(Store.comCount(t)), v -> comments(t, () -> { }));
            act(rail, new Ico(c, Ico.SHARE, Color.WHITE).filled(true).shade(), Item.n(t.shares), v -> share(t));
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(dp(52), -2);
            rl.gravity = Gravity.END;
            rl.bottomMargin = dp(8);
            bottom.addView(rail, rl);
            // автор
            LinearLayout a = row();
            a.addView(avatar(t, t.author), lp(dp(34), dp(34), dp(2), 0, dp(9), 0));
            TextView n = txt(t.author, Color.WHITE, 13.5f, 600);
            n.setSingleLine(true);
            n.setEllipsize(TextUtils.TruncateAt.END);
            n.setMaxWidth(dp(150));
            a.addView(n);
            a.addView(followBtn(t.author), lp(-2, dp(30), dp(10), 0, 0, 0));
            a.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1));
            if (!full) {
                Ico d = ico(Ico.DOTS, Color.WHITE, 8, v -> menu(t));
                a.addView(d, new LinearLayout.LayoutParams(dp(38), dp(38)));
            }
            bottom.addView(a);
            if (!t.text.isEmpty()) {
                TextView x = txt(t.text, Color.WHITE, 14, 400);
                x.setMaxLines(2);
                x.setEllipsize(TextUtils.TruncateAt.END);
                x.setPadding(dp(4), dp(6), dp(56), 0);
                bottom.addView(x);
            }
            if (full) {
                LinearLayout b = row();
                Ico pp = ico(Ico.PLAY, Color.WHITE, 6, null);
                pp.setOnClickListener(v -> toggle());
                b.addView(pp, lp(dp(30), dp(30), -dp(2), 0, dp(4), 0));
                TextView tm = txt("0:00 / " + t.durText(), Color.WHITE, 12.5f, 500);
                b.addView(tm);
                Bar bar = new Bar(c, play, pp, tm);
                b.addView(bar, lp(0, dp(16), dp(10), 0, dp(10), 0));
                ((LinearLayout.LayoutParams) bar.getLayoutParams()).weight = 1;
                b.addView(ico(Ico.EXPAND, Color.WHITE, 8, v -> over.animate().alpha(0).setDuration(180).withEndAction(() -> over.setVisibility(INVISIBLE))), new LinearLayout.LayoutParams(dp(36), dp(36)));
                bottom.addView(b, lp(-1, -2, 0, dp(6), 0, 0));
            }
            FeelPanel fp = new FeelPanel(c, t, "Как вы себя чувствуете после просмотра?", 0xD21E1F2A, Color.WHITE, (full ? 0 : FeelPanel.NAMES) | FeelPanel.ARROW, null, MainActivity.this::feelSheet);
            bottom.addView(fp, lp(-1, -2, 0, dp(9), 0, 0));
            over.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

            // верх
            LinearLayout top = row();
            if (full) {
                top.setPadding(dp(8), dp(8), dp(8), 0);
                top.addView(new Ico(c, Ico.BACK, Color.WHITE).shade(), lp(dp(24), dp(24), dp(8), dp(8), dp(8), dp(8)));
                top.getChildAt(0).setOnClickListener(v -> onBackPressed());
                top.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1));
                if (t.post != null) top.addView(trust(t), lp(-2, -2, 0, 0, dp(6), 0));
                top.addView(ico(Ico.DOTS, Color.WHITE, 9, v -> menu(t)), new LinearLayout.LayoutParams(dp(42), dp(42)));
            } else {
                top.setPadding(dp(16), dp(14), dp(16), 0);
                if (t.post != null) { top.addView(trust(t)); top.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1)); }
                else top.addView(txt(Item.n(t.views) + " просмотров · демо", Color.WHITE, 12.5f, 500), new LinearLayout.LayoutParams(0, -2, 1));
                top.addView(txt(t.durText(), Color.WHITE, 12.5f, 500));
            }
            over.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        }

        private void toggle() { held = play.playing(); if (held) play.pause(); else play.play(); }

        private TextView act(LinearLayout rail, Ico i, String n, OnClickListener l) {
            LinearLayout b = Ui.column(getContext());
            b.setGravity(Gravity.CENTER_HORIZONTAL);
            b.addView(i, new LinearLayout.LayoutParams(dp(30), dp(30)));
            TextView x = txt(n, Color.WHITE, 12, 600);
            x.setShadowLayer(6, 0, 1, 0x90000000);
            x.setPadding(0, dp(3), 0, 0);
            b.addView(x);
            b.setOnClickListener(l);
            rail.addView(b, lp(-1, -2, 0, 0, 0, dp(14)));
            return x;
        }

        private void tapLike() {
            Store.like(getContext(), t);
            like.set(Ico.HEART, t.liked ? 0xFFFF5D7E : Color.WHITE, true);
            likes.setText(Item.n(t.likes));
            like.setScaleX(.6f);
            like.setScaleY(.6f);
            like.animate().scaleX(1).scaleY(1).setDuration(300).setInterpolator(new android.view.animation.OvershootInterpolator(3));
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        }

        private void burst(float x, float y) {
            Feel.Face h = new Feel.Face(getContext(), Feel.LOVE);
            int s = dp(96);
            FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(s, s);
            l.leftMargin = Math.round(x - s / 2f);
            l.topMargin = Math.round(y - s / 2f);
            addView(h, l);
            h.setScaleX(.3f);
            h.setScaleY(.3f);
            h.animate().scaleX(1).scaleY(1).setDuration(260).setInterpolator(new android.view.animation.OvershootInterpolator(2.5f))
                    .withEndAction(() -> h.animate().alpha(0).translationY(-dp(60)).setDuration(380).withEndAction(() -> removeView(h)));
        }
    }

    View trust(Item t) {
        LinearLayout b = row();
        b.setBackground(Ui.round(this, 0x8C14151F, 0, 17));
        b.setPadding(dp(4), dp(3), dp(12), dp(3));
        b.addView(new Views.TrustRing(this, t.post.trust, true), new LinearLayout.LayoutParams(dp(28), dp(28)));
        b.addView(txt(t.post.nWit() == 0 ? "снято в HANIS" : "свидетелей: " + t.post.nWit(), Color.WHITE, 12, 600), lp(-2, -2, dp(7), 0, 0, 0));
        b.setOnClickListener(v -> openPost(t));
        return b;
    }

    TextView followBtn(String author) {
        TextView f = txt("", Color.WHITE, 12, 600);
        f.setGravity(Gravity.CENTER);
        f.setSingleLine(true);
        f.setPadding(dp(12), 0, dp(12), 0);
        if (author.equals(Social.me(this))) { f.setVisibility(View.GONE); return f; }
        Runnable r = () -> {
            boolean on = Store.follows(this, author);
            f.setText(on ? "Вы подписаны" : "Подписаться");
            f.setBackground(Ui.round(this, on ? 0x33FFFFFF : 0x99282A36, 0, 15));
        };
        r.run();
        f.setOnClickListener(v -> { Store.follow(this, author); r.run(); });
        return f;
    }

    /** Мягкое затемнение сверху и снизу, чтобы белый текст читался. */
    static final class Fade extends View {
        private final Paint p = new Paint();
        Fade(Context c) { super(c); }
        @Override protected void onSizeChanged(int w, int h, int a, int b) {
            p.setShader(new LinearGradient(0, 0, 0, h, new int[]{0x66000000, 0x00000000, 0x00000000, 0xC8060710}, new float[]{0, .16f, .5f, 1}, Shader.TileMode.CLAMP));
        }
        @Override protected void onDraw(Canvas c) { c.drawPaint(p); }
    }

    static final class Bar extends View {
        private final Media.Play m;
        private final Ico btn;
        private final TextView tm;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean shown;
        private int sec = -1;

        Bar(Context c, Media.Play m, Ico btn, TextView tm) { super(c); this.m = m; this.btn = btn; this.tm = tm; btn.filled(true); }

        @Override protected void onDraw(Canvas c) {
            float k = m.progress(), h = getHeight() / 2f, r = getResources().getDisplayMetrics().density * 1.4f;
            p.setColor(0x55FFFFFF);
            c.drawRoundRect(0, h - r, getWidth(), h + r, r, r, p);
            p.setColor(Color.WHITE);
            c.drawRoundRect(0, h - r, getWidth() * k, h + r, r, r, p);
            c.drawCircle(getWidth() * k, h, r * 2.2f, p);
            if (m.playing() != shown) { shown = m.playing(); post(() -> btn.set(shown ? Ico.PAUSE : Ico.PLAY, Color.WHITE, true)); }
            int d = m.seconds(), s = (int) (k * d);
            if (s != sec) { sec = s; String x = String.format(Locale.US, "%d:%02d / %d:%02d", s / 60, s % 60, d / 60, d % 60); post(() -> tm.setText(x)); }
            postInvalidateDelayed(33);
        }
    }

    void openViewer(Item t) {
        List<Item> l = screen == HOME && homeTab == 0 ? items : new ArrayList<>(Collections.singletonList(t));
        if (l.size() == 1) for (Item x : items) if (x != t) l.add(x);
        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(Color.BLACK);
        f.setClickable(true);
        viewPager = new Pager(l, true);
        f.addView(viewPager, new FrameLayout.LayoutParams(-1, -1));
        viewPager.scrollToPosition(Math.max(0, l.indexOf(t)));
        push(f);
        bars(Color.BLACK, Color.BLACK, false);
        viewPager.resume();
    }

    void openPost(Item t) {
        Intent it = new Intent(this, PostActivity.class);
        it.putExtra("dir", t.post.dir.getAbsolutePath());
        startActivity(it);
    }

    // =====================================================================
    // карточки: интересное, сообщество, настроения, рядом
    // =====================================================================
    final class Cards extends RecyclerView.Adapter<Hold> {
        final List<Item> l;
        final int kind;
        final Pal p;
        final View top;

        Cards(List<Item> l, int kind, Pal p, View top) { this.l = l; this.kind = kind; this.p = p; this.top = top; }

        @Override public int getItemCount() { return l.size() + (top == null ? 0 : 1); }
        @Override public int getItemViewType(int i) { return top != null && i == 0 ? 1 : 0; }
        @Override public Hold onCreateViewHolder(ViewGroup g, int type) {
            if (type == 1) { if (top.getParent() != null) ((ViewGroup) top.getParent()).removeView(top); top.setLayoutParams(new RecyclerView.LayoutParams(-1, -2)); return new Hold(top); }
            LinearLayout c = Ui.column(MainActivity.this);
            c.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
            return new Hold(c);
        }
        @Override public void onBindViewHolder(Hold h, int i) {
            if (getItemViewType(i) == 1) return;
            LinearLayout c = (LinearLayout) h.itemView;
            c.removeAllViews();
            card(c, l.get(i - (top == null ? 0 : 1)), () -> notifyItemChanged(h.getAdapterPosition()));
        }

        private void card(LinearLayout c, Item t, Runnable again) {
            int side = dp(16);
            c.setPadding(side, dp(10), side, dp(12));
            // автор
            LinearLayout a = row();
            a.addView(avatar(t, t.author), lp(dp(40), dp(40), 0, 0, dp(11), 0));
            LinearLayout who = Ui.column(MainActivity.this);
            TextView n = txt(t.author, p.text, 14.5f, 600);
            n.setSingleLine(true);
            who.addView(n);
            who.addView(txt(Social.ago(t.created) + (t.demo ? " · демо" : t.post.nWit() == 0 ? "" : " · свидетелей: " + t.post.nWit()), p.muted, 12, 400));
            a.addView(who, new LinearLayout.LayoutParams(0, -2, 1));
            if (t.post != null) { View r = new Views.TrustRing(MainActivity.this, t.post.trust, true); ((Views.TrustRing) r).ink = p.text; r.setOnClickListener(v -> openPost(t)); a.addView(r, lp(dp(32), dp(32), 0, 0, dp(4), 0)); }
            a.addView(ico(Ico.DOTS, p.text, 8, v -> menu(t)), new LinearLayout.LayoutParams(dp(38), dp(38)));
            c.addView(a);
            if (!t.text.isEmpty()) c.addView(txt(t.text, p.text, 15.5f, 400), lp(-1, -2, 0, dp(8), dp(20), 0));

            // кадр
            FrameLayout m = new FrameLayout(MainActivity.this);
            Media.round(m, 14);
            m.addView(Media.of(MainActivity.this, t, true, false, 0), new FrameLayout.LayoutParams(-1, -1));
            if (t.post != null) m.addView(new Ico(MainActivity.this, Ico.PLAY, Color.WHITE).filled(true).shade(), new FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER));
            m.setOnClickListener(v -> openViewer(t));
            int w = getResources().getDisplayMetrics().widthPixels - side * 2;
            float ratio = kind == FEED ? .52f : kind == NEAR ? .42f : .62f;
            if (t.post != null) ratio += .3f;
            c.addView(m, lp(-1, Math.round(w * ratio), 0, dp(10), 0, 0));

            if (kind == TALK || kind == MOODS) {
                boolean talk = kind == TALK;
                FeelPanel f = new FeelPanel(MainActivity.this, t, talk ? "Что вы чувствуете?" : "Как вы себя чувствуете от этого поста?",
                        talk ? 0xD6262836 : p.dark ? 0xEE20222E : 0xF7FFFFFF, talk || p.dark ? Color.WHITE : p.text, talk ? FeelPanel.COUNTS : FeelPanel.ARROW,
                        null, MainActivity.this::feelSheet);
                FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
                fl.setMargins(dp(8), 0, dp(8), dp(8));
                m.addView(f, fl);
            } else {
                String meta = t.demo ? Item.n(t.views) + " просмотров" + (kind == FEED ? " • " + t.durText() : "") : t.durText() + " • код " + t.post.code;
                c.addView(txt(meta, p.muted, 12.5f, 400), lp(-2, -2, 0, dp(9), 0, 0));
            }

            // действия
            LinearLayout r = row();
            Ico li = new Ico(MainActivity.this, Ico.HEART, t.liked ? 0xFFFF5D7E : p.text).filled(t.liked);
            TextView ln = act(r, li, Item.n(t.likes), null);
            ((View) li.getParent()).setOnClickListener(v -> { Store.like(MainActivity.this, t); li.set(Ico.HEART, t.liked ? 0xFFFF5D7E : p.text, t.liked); ln.setText(Item.n(t.likes)); });
            act(r, new Ico(MainActivity.this, Ico.CHAT, p.text), Item.n(Store.comCount(t)), v -> comments(t, again));
            act(r, new Ico(MainActivity.this, Ico.SHARE, p.text), Item.n(t.shares), v -> share(t));
            r.addView(new View(MainActivity.this), new LinearLayout.LayoutParams(0, 1, 1));
            Ico mk = ico(Ico.MARK, t.saved ? p.accent : p.text, 8, null).filled(t.saved);
            mk.setOnClickListener(v -> { t.saved = !t.saved; Store.save(MainActivity.this, t); mk.set(Ico.MARK, t.saved ? p.accent : p.text, t.saved); });
            r.addView(mk, lp(dp(38), dp(38), 0, 0, -dp(8), 0));
            c.addView(r, lp(-1, -2, 0, dp(3), 0, 0));

            if (kind == FEED) c.addView(new FeelPanel(MainActivity.this, t, "Что вы почувствовали от этого видео?", p.panel, p.panelText, FeelPanel.NAMES, FeelPanel.FEED, MainActivity.this::feelSheet), lp(-1, -2, 0, dp(6), 0, 0));
            if (kind == NEAR) c.addView(new FeelPanel(MainActivity.this, t, "Ваши ощущения?", p.panel, p.panelText, FeelPanel.ARROW, null, MainActivity.this::feelSheet), lp(-1, -2, 0, dp(6), 0, 0));
        }

        private TextView act(LinearLayout r, Ico i, String s, View.OnClickListener l) {
            LinearLayout b = row();
            b.addView(i, new LinearLayout.LayoutParams(dp(22), dp(22)));
            TextView t = txt(s, p.text, 13.5f, 500);
            b.addView(t, lp(-2, -2, dp(7), 0, 0, 0));
            b.setPadding(0, dp(8), dp(20), dp(8));
            if (l != null) b.setOnClickListener(l);
            r.addView(b);
            return t;
        }
    }

    // =====================================================================
    // подборка по эмоциям, поиск
    // =====================================================================
    private EditText searchBox;

    private void search(LinearLayout col, FrameLayout body, Pal p) {
        LinearLayout h = head(col);
        h.addView(ico(Ico.BACK, p.text, 8, v -> onBackPressed()), new LinearLayout.LayoutParams(dp(40), dp(40)));
        FrameLayout mid = new FrameLayout(this);
        TextView tt = txt("Подборка по эмоциям", p.text, 17, 700);
        mid.addView(tt, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        searchBox = new EditText(this);
        searchBox.setSingleLine(true);
        searchBox.setHint("автор, место, чувство, слово");
        searchBox.setTypeface(Fonts.w(this, 400));
        searchBox.setTextSize(15);
        searchBox.setTextColor(p.text);
        searchBox.setHintTextColor(p.muted);
        searchBox.setBackground(Ui.round(this, p.chip, 0, 19));
        searchBox.setPadding(dp(16), 0, dp(16), 0);
        searchBox.setText(query);
        searchBox.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
        tt.setVisibility(query.isEmpty() ? View.VISIBLE : View.INVISIBLE);
        mid.addView(searchBox, new FrameLayout.LayoutParams(-1, dp(38), Gravity.CENTER));
        h.addView(mid, new LinearLayout.LayoutParams(0, -1, 1));
        h.addView(ico(Ico.SEARCH, p.text, 9, v -> { tt.setVisibility(View.INVISIBLE); openSearch(); }), new LinearLayout.LayoutParams(dp(40), dp(40)));
        FrameLayout res = new FrameLayout(this);
        body.addView(res, new FrameLayout.LayoutParams(-1, -1));
        searchBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) { query = e.toString().trim(); results(res, p); }
        });
        results(res, p);
    }

    void openSearch() {
        if (searchBox == null) return;
        ((View) ((ViewGroup) searchBox.getParent()).getChildAt(0)).setVisibility(View.INVISIBLE);
        searchBox.setVisibility(View.VISIBLE);
        searchBox.requestFocus();
        searchBox.post(() -> ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(searchBox, 0));
    }

    private void results(FrameLayout res, Pal p) {
        res.removeAllViews();
        if (!query.isEmpty()) {
            String q = query.toLowerCase();
            List<Item> l = new ArrayList<>();
            for (Item t : items) {
                StringBuilder s = new StringBuilder(t.author + " " + t.text + " " + t.city + " " + t.topic + " " + t.words.keySet());
                for (Feel f : t.ranked()) if (t.has(f)) s.append(' ').append(f.name);
                if (s.toString().toLowerCase().contains(q)) l.add(t);
            }
            if (l.isEmpty()) res.addView(nothing(p, "Ничего не нашлось", "Попробуйте чувство или город: «спокойствие», «Гюмри»."));
            else list(res, l, FEED, p, null);
            return;
        }
        ScrollView sv = new ScrollView(this);
        LinearLayout c = Ui.column(this);
        c.setPadding(dp(12), dp(4), dp(12), dp(16));
        FrameLayout mp = new FrameLayout(this);
        Media.round(mp, 16);
        mp.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF17182A, 0xFF241F4A}));
        View fog = new View(this) {
            private final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas g) {
                float w = getWidth(), z = getHeight();
                Feel[] e = {Feel.JOY, Feel.CALM, Feel.LOVE, Feel.SAD, Feel.INSPIRE};
                float[] x = {.60f, .72f, .84f, .93f, .77f}, y = {.35f, .85f, .30f, .75f, .1f};
                for (int i = 0; i < 5; i++) {
                    int k = e[i].color & 0xFFFFFF;
                    q.setShader(new android.graphics.RadialGradient(w * x[i], z * y[i], z * .85f, 0xB0000000 | k, k, Shader.TileMode.CLAMP));
                    g.drawCircle(w * x[i], z * y[i], z * .85f, q);
                }
            }
        };
        mp.addView(fog, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout ml = Ui.column(this);
        ml.setPadding(dp(16), 0, 0, 0);
        ml.addView(txt("Карта чувств", Color.WHITE, 17, 700));
        ml.addView(txt("что и где люди чувствуют", 0xCCFFFFFF, 12.5f, 500));
        mp.addView(ml, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL));
        mp.setOnClickListener(v -> { mapMine = false; go(MAP); });
        c.addView(mp, lp(-1, dp(84), dp(4), 0, dp(4), dp(8)));
        LinearLayout two = row();
        two.addView(door(p, Views.LOGO_HEART, "Лента настроений", () -> { mood = null; go(MOOD); }), lp(0, dp(58), dp(4), 0, dp(4), 0));
        two.addView(door(p, Views.LOGO_PEOPLE, "Сообщество", () -> go(COMMUNITY)), lp(0, dp(58), dp(4), 0, dp(4), 0));
        for (int i = 0; i < 2; i++) ((LinearLayout.LayoutParams) two.getChildAt(i).getLayoutParams()).weight = 1;
        c.addView(two, lp(-1, -2, 0, 0, 0, dp(8)));
        Feel[] fs = {Feel.JOY, Feel.CALM, Feel.INSPIRE, Feel.SAD, Feel.ANX, Feel.LOVE, Feel.WOW, Feel.INTEREST};
        String[] sc = {"sunset", "tree", "flowers", "blue", "storm", "love", "ararat", "mind"};
        LinearLayout r = null;
        for (int i = 0; i < fs.length; i++) {
            if (i % 2 == 0) { r = new LinearLayout(this); c.addView(r, new LinearLayout.LayoutParams(-1, dp(132))); }
            LinearLayout.LayoutParams x = lp(0, -1, dp(4), dp(4), dp(4), dp(4));
            x.weight = 1;
            r.addView(tile(fs[i], sc[i]), x);
        }
        sv.addView(c);
        res.addView(sv);
    }

    private View door(Pal p, int logo, String s, Runnable r) {
        LinearLayout b = row();
        b.setBackground(Ui.round(this, p.chip, 0, 16));
        b.setPadding(dp(12), 0, dp(8), 0);
        b.addView(new Views.Mark(this, logo), lp(dp(28), dp(26), 0, 0, dp(9), 0));
        TextView t = txt(s, p.text, 13, 600);
        b.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        b.setOnClickListener(v -> r.run());
        return b;
    }

    private View tile(Feel f, String scene) {
        FrameLayout b = new FrameLayout(this);
        Media.round(b, 14);
        b.addView(new Media.Scene(this, scene, 20, false, false), new FrameLayout.LayoutParams(-1, -1));
        View tint = new View(this);
        tint.setBackground(new GradientDrawable(GradientDrawable.Orientation.BL_TR, new int[]{0xB0101020, 0x30101020}));
        b.addView(tint, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout c = Ui.column(this);
        c.setPadding(dp(14), 0, dp(8), dp(12));
        c.addView(new Feel.Face(this, f), lp(dp(34), dp(34), 0, 0, 0, dp(6)));
        c.addView(txt(f.name, Color.WHITE, 15, 600));
        int n = 0;
        for (Item t : items) if (t.has(f)) n++;
        c.addView(txt(n + " видео", 0xE6FFFFFF, 12.5f, 500));
        b.addView(c, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        b.setOnClickListener(v -> { mood = f; go(MOOD); });
        return b;
    }

    // ---------- лента настроений ----------
    private void moods(LinearLayout col, FrameLayout body, Pal p) {
        LinearLayout h = head(col);
        h.addView(new Views.Mark(this, Views.LOGO_HEART), lp(dp(34), dp(32), dp(4), 0, dp(12), 0));
        h.addView(txt("Лента настроений", p.text, 18, 700), new LinearLayout.LayoutParams(0, -2, 1));
        h.addView(ico(Ico.SEARCH, p.text, 9, v -> { go(SEARCH); openSearch(); }), new LinearLayout.LayoutParams(dp(40), dp(40)));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout r = row();
        r.setPadding(dp(16), dp(4), dp(8), dp(8));
        r.addView(chip("Все", mood == null ? p.chipOn : p.chip, mood == null ? p.accent : p.text, v -> { mood = null; show(); }), lp(-2, -2, 0, 0, dp(8), 0));
        for (Feel f : Feel.values()) {
            if (f == Feel.OTHER) continue;
            boolean on = mood == f;
            int soft = Feel.Face.mix(p.bg, f.color, on ? .85f : p.dark ? .28f : .30f);
            TextView c = chip(f.name, soft, on ? 0xFF16161E : p.text, v -> { mood = f; show(); });
            r.addView(c, lp(-2, -2, 0, 0, dp(8), 0));
            if (on) hs.post(() -> hs.smoothScrollTo(Math.max(0, c.getLeft() - dp(80)), 0));
        }
        hs.addView(r);
        col.addView(hs);
        List<Item> l = new ArrayList<>();
        for (Item t : items) if (mood == null || t.has(mood)) l.add(t);
        if (mood != null) Collections.sort(l, (a, b) -> b.share(mood) - a.share(mood));
        else for (int i = 0; i < l.size(); i++) if ("book".equals(l.get(i).scene)) { l.add(0, l.remove(i)); break; }
        if (l.isEmpty()) body.addView(nothing(p, "Здесь пока пусто", "Отметьте это чувство под любым моментом, и он появится здесь."));
        else list(body, l, MOODS, p, null);
    }

    // ---------- сообщество ----------
    private void community(LinearLayout col, FrameLayout body, Pal p) {
        LinearLayout h = head(col);
        h.addView(new Views.Mark(this, Views.LOGO_PEOPLE), lp(dp(30), dp(28), dp(4), 0, dp(10), 0));
        h.addView(txt("Сообщество", p.text, 16, 600), new LinearLayout.LayoutParams(0, -2, 1));
        h.addView(ico(Ico.SEARCH, p.text, 9, v -> { go(SEARCH); openSearch(); }), new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout r = row();
        r.setPadding(dp(16), 0, dp(16), dp(10));
        String[] n = {"Все", "Люди", "Темы", "Эмоции"};
        for (int i = 0; i < 4; i++) {
            final int k = i;
            TextView t = chip(n[i], commTab == i ? p.chipOn : Color.TRANSPARENT, commTab == i ? p.text : p.muted, v -> { commTab = k; topic = ""; show(); });
            t.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams x = lp(0, -2, 0, 0, 0, 0);
            x.weight = i == 0 ? .8f : 1;
            r.addView(t, x);
        }
        col.addView(r);
        View ln = new View(this);
        ln.setBackgroundColor(p.line);
        col.addView(ln, new LinearLayout.LayoutParams(-1, 1));

        if (commTab == 0 || commTab == 2 && !topic.isEmpty()) {
            List<Item> l = new ArrayList<>();
            for (Item t : items) if (topic.isEmpty() || topic.equals(t.topic)) l.add(t);
            if (topic.isEmpty()) for (int i = 0; i < l.size(); i++) if ("sky".equals(l.get(i).scene)) { l.add(0, l.remove(i)); break; }
            if (l.isEmpty()) body.addView(nothing(p, "Здесь пока тихо", "Первый момент может быть вашим."));
            else {
                View top = null;
                if (!topic.isEmpty()) { LinearLayout b = row(); b.setPadding(dp(16), dp(10), 0, 0); b.addView(chip("‹  " + topic, p.chip, p.text, v -> { topic = ""; show(); })); top = b; }
                list(body, l, TALK, p, top);
            }
            return;
        }
        ScrollView sv = new ScrollView(this);
        LinearLayout c = Ui.column(this);
        c.setPadding(dp(16), dp(12), dp(16), dp(20));
        if (commTab == 1) {
            Map<String, List<Item>> by = new LinkedHashMap<>();
            for (Item t : items) { if (!by.containsKey(t.author)) by.put(t.author, new ArrayList<>()); by.get(t.author).add(t); }
            for (Map.Entry<String, List<Item>> e : by.entrySet()) {
                Item f = e.getValue().get(0);
                LinearLayout a = row();
                a.setPadding(0, dp(9), 0, dp(9));
                a.addView(avatar(f, e.getKey()), lp(dp(46), dp(46), 0, 0, dp(12), 0));
                LinearLayout w = Ui.column(this);
                w.addView(txt(e.getKey(), p.text, 15, 600));
                List<Feel> top = f.ranked();
                w.addView(txt(top.isEmpty() ? "ждёт первых откликов" : "чаще всего: " + top.get(0).name.toLowerCase(), p.muted, 12.5f, 400));
                a.addView(w, new LinearLayout.LayoutParams(0, -2, 1));
                TextView fb = followBtn(e.getKey());
                a.addView(fb, new LinearLayout.LayoutParams(-2, dp(32)));
                a.setOnClickListener(v -> openViewer(f));
                c.addView(a);
            }
        } else if (commTab == 2) {
            Map<String, Integer> n2 = new LinkedHashMap<>();
            for (Item t : items) n2.merge(t.topic, 1, Integer::sum);
            for (Map.Entry<String, Integer> e : n2.entrySet()) {
                LinearLayout a = row();
                a.setBackground(Ui.round(this, p.card, 0, 14));
                a.setPadding(dp(14), dp(14), dp(14), dp(14));
                a.addView(new Ico(this, Ico.HASH, p.accent), lp(dp(22), dp(22), 0, 0, dp(12), 0));
                a.addView(txt(e.getKey(), p.text, 15, 600), new LinearLayout.LayoutParams(0, -2, 1));
                a.addView(txt(e.getValue() + " видео", p.muted, 13, 500));
                a.setOnClickListener(v -> { topic = e.getKey(); show(); });
                c.addView(a, lp(-1, -2, 0, 0, 0, dp(8)));
            }
        } else {
            int[] sum = new int[Feel.values().length];
            for (Item t : items) for (int i = 0; i < sum.length; i++) sum[i] += t.feels[i];
            c.addView(txt("Что сейчас чувствуют все", p.text, 17, 700), lp(-1, -2, 0, 0, 0, dp(8)));
            feelBars(c, sum, p, true);
        }
        sv.addView(c);
        body.addView(sv);
    }

    /** Полосы чувств: лицо, имя, полоса, число. */
    private void feelBars(LinearLayout c, int[] sum, Pal p, boolean open) {
        int max = 1;
        List<Feel> l = new ArrayList<>();
        for (Feel f : Feel.values()) if (sum[f.ordinal()] > 0) { l.add(f); max = Math.max(max, sum[f.ordinal()]); }
        Collections.sort(l, (a, b) -> sum[b.ordinal()] - sum[a.ordinal()]);
        for (Feel f : l) {
            LinearLayout r = row();
            r.setPadding(0, dp(8), 0, dp(8));
            r.addView(new Feel.Face(this, f), lp(dp(32), dp(32), 0, 0, dp(12), 0));
            LinearLayout m = Ui.column(this);
            LinearLayout h = row();
            h.addView(txt(f.name, p.text, 13.5f, 500), new LinearLayout.LayoutParams(0, -2, 1));
            h.addView(txt(Item.n(sum[f.ordinal()]), p.muted, 13, 500));
            m.addView(h);
            LinearLayout tr = new LinearLayout(this);
            tr.setBackground(Ui.round(this, p.line, 0, 3));
            View fill = new View(this);
            fill.setBackground(Ui.round(this, f.color, 0, 3));
            float k = Math.max(.03f, sum[f.ordinal()] / (float) max);
            tr.addView(fill, new LinearLayout.LayoutParams(0, -1, k));
            tr.addView(new View(this), new LinearLayout.LayoutParams(0, -1, 1 - k));
            m.addView(tr, lp(-1, dp(6), 0, dp(6), 0, 0));
            r.addView(m, new LinearLayout.LayoutParams(0, -2, 1));
            if (open && f != Feel.OTHER) r.setOnClickListener(v -> { mood = f; go(MOOD); });
            c.addView(r);
        }
    }

    // =====================================================================
    // карта чувств
    // =====================================================================
    Feel mapFeel;
    boolean mapMine;
    double[] mapAt;
    private Probes.Places mapPlaces;

    private void map(LinearLayout col, FrameLayout body, Pal p) {
        LinearLayout h = head(col);
        h.addView(ico(Ico.BACK, p.text, 8, v -> onBackPressed()), new LinearLayout.LayoutParams(dp(40), dp(40)));
        h.addView(txt("Карта чувств", p.text, 18, 700), lp(0, -2, dp(6), 0, 0, 0));
        ((LinearLayout.LayoutParams) h.getChildAt(1).getLayoutParams()).weight = 1;
        TextView mine = chip("Мои", mapMine ? p.accent : p.chip, mapMine ? Color.WHITE : p.text, null);
        h.addView(mine, lp(-2, -2, 0, 0, dp(6), 0));

        MapView m = new MapView(this, p, g -> place(g, p));
        body.addView(m, new FrameLayout.LayoutParams(-1, -1));
        if (mapAt != null) m.look(mapAt[0], mapAt[1], mapAt[2]);
        Runnable fill = () -> m.set(points());
        fill.run();
        if (mapAt == null) m.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int a, int b, int c, int d, int e, int f, int g, int i) { m.removeOnLayoutChangeListener(this); m.fit(); }
        });
        mine.setOnClickListener(v -> { mapMine = !mapMine; mapAt = new double[]{m.lat(), m.lon(), m.level()}; show(); });

        // отбор по чувству
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout r = row();
        r.setPadding(dp(12), dp(10), dp(12), dp(10));
        List<Runnable> paint = new ArrayList<>();
        for (int i = -1; i < Feel.values().length; i++) {
            final Feel f = Feel.at(i);
            LinearLayout b = row();
            b.setPadding(dp(f == null ? 14 : 6), 0, dp(12), 0);
            if (f != null) b.addView(new Feel.Face(this, f), lp(dp(24), dp(24), 0, 0, dp(6), 0));
            TextView t = txt(f == null ? "Все" : f == Feel.OTHER ? "Своё" : f.name, Color.WHITE, 12.5f, 600);
            b.addView(t);
            paint.add(() -> { boolean on = mapFeel == f; b.setBackground(Ui.round(this, on ? 0xF05B48F5 : p.dark ? 0xE01B1C29 : 0xF5FFFFFF, 0, 17)); t.setTextColor(on || p.dark ? Color.WHITE : p.text); });
            b.setOnClickListener(v -> { mapFeel = mapFeel == f ? null : f; for (Runnable q : paint) q.run(); fill.run(); });
            r.addView(b, lp(-2, dp(34), 0, 0, dp(7), 0));
        }
        for (Runnable q : paint) q.run();
        hs.addView(r);
        body.addView(hs, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // место и «чувствую здесь»
        LinearLayout low = row();
        low.setPadding(dp(14), 0, dp(14), dp(24));
        TextView here = txt("Что я чувствую здесь", Color.WHITE, 15, 600);
        here.setGravity(Gravity.CENTER);
        here.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF6E5BFF, 0xFF4A37EE}) {{ setCornerRadius(dp(25)); }});
        here.setElevation(dp(6));
        low.addView(here, new LinearLayout.LayoutParams(0, dp(50), 1));
        Ico me = ico(Ico.PIN, p.text, 13, null);
        me.setBackground(Ui.round(this, p.dark ? 0xF01B1C29 : 0xFFFFFFFF, 0, 25));
        me.setElevation(dp(6));
        low.addView(me, lp(dp(50), dp(50), dp(10), 0, 0, 0));
        body.addView(low, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        if (mapPlaces != null) mapPlaces.stop();
        final Probes.Places pl = new Probes.Places(this);
        mapPlaces = pl;
        pl.start();
        m.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { }
            @Override public void onViewDetachedFromWindow(View v) { pl.stop(); }
        });
        Runnable tick = new Runnable() { @Override public void run() {
            if (!m.isAttachedToWindow()) return;
            android.location.Location l = pl.best();
            if (l != null) { m.me = new double[]{l.getLatitude(), l.getLongitude()}; m.invalidate(); }
            m.postDelayed(this, 1000);
        } };
        m.post(tick);
        me.setOnClickListener(v -> { if (m.me != null) m.look(m.me[0], m.me[1], 15); else needPlace(); });
        here.setOnClickListener(v -> {
            android.location.Location l = pl.best();
            if (l == null) { needPlace(); return; }
            pick(p, "Здесь и сейчас я чувствую…", null, (f, w) -> {
                Store.sense(this, l, f, w);
                m.look(l.getLatitude(), l.getLongitude(), Math.max(14, m.level()));
                fill.run();
                Toast.makeText(this, "Ваше чувство на карте", Toast.LENGTH_SHORT).show();
            }).open(root);
        });
    }

    private void needPlace() {
        android.location.LocationManager lm = (android.location.LocationManager) getSystemService(LOCATION_SERVICE);
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) { askPermissions(); return; }
        if (!lm.isLocationEnabled()) { startActivity(new Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)); return; }
        Toast.makeText(this, "Ищу место, ещё пара секунд…", Toast.LENGTH_SHORT).show();
    }

    private List<MapView.Pt> points() {
        List<MapView.Pt> l = new ArrayList<>();
        String me = Social.me(this);
        for (Item t : items) {
            if (!t.at || mapMine && t.mine == null) continue;
            MapView.Pt q = new MapView.Pt();
            q.lat = t.lat;
            q.lon = t.lon;
            q.item = t;
            if (mapMine) q.f[t.mine.ordinal()] = 1;
            else if (mapFeel == null) q.f = t.feels.clone();
            else if (t.has(mapFeel) || t.share(mapFeel) >= 8) q.f[mapFeel.ordinal()] = t.feels[mapFeel.ordinal()];
            if (mapFeel != null && q.f[mapFeel.ordinal()] == 0) continue;
            if (mapFeel != null) { int k = q.f[mapFeel.ordinal()]; q.f = new int[q.f.length]; q.f[mapFeel.ordinal()] = k; }
            l.add(q);
        }
        for (Store.Sense s : Store.senses(this)) {
            if (mapMine && !s.who.equals(me) || mapFeel != null && s.feel != mapFeel) continue;
            MapView.Pt q = new MapView.Pt();
            q.lat = s.lat;
            q.lon = s.lon;
            q.sense = s;
            q.f[s.feel.ordinal()] = 1;
            l.add(q);
        }
        return l;
    }

    /** Что чувствуют в этой точке. */
    private void place(MapView.Group g, Pal p) {
        List<Feel> top = g.top();
        Sheet s = new Sheet(this, p, top.isEmpty() ? "Здесь пока тихо" : "Здесь чувствуют " + top.get(0).acc);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout r = new LinearLayout(this);
        for (MapView.Pt q : g.pts) if (q.item != null) {
            LinearLayout c = Ui.column(this);
            FrameLayout f = new FrameLayout(this);
            f.addView(Media.of(this, q.item, false, false, 14), new FrameLayout.LayoutParams(-1, -1));
            Feel t0 = q.item.mine != null ? q.item.mine : q.item.ranked().isEmpty() ? null : q.item.ranked().get(0);
            if (t0 != null) f.addView(new Feel.Face(this, t0), new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.BOTTOM | Gravity.END));
            c.addView(f, new LinearLayout.LayoutParams(dp(108), dp(146)));
            TextView n = txt(q.item.text.isEmpty() ? q.item.author : q.item.text, p.text, 12, 500);
            n.setMaxLines(2);
            n.setEllipsize(TextUtils.TruncateAt.END);
            c.addView(n, lp(dp(108), -2, 0, dp(6), 0, 0));
            c.setOnClickListener(v -> { s.close(); openViewer(q.item); });
            r.addView(c, lp(-2, -2, 0, 0, dp(10), dp(12)));
        }
        if (r.getChildCount() > 0) { hs.addView(r); s.body.addView(hs); }
        for (MapView.Pt q : g.pts) if (q.sense != null) {
            LinearLayout a = row();
            a.setPadding(0, dp(6), 0, dp(6));
            a.addView(new Feel.Face(this, q.sense.feel), lp(dp(30), dp(30), 0, 0, dp(11), 0));
            a.addView(txt(q.sense.word.isEmpty() ? q.sense.feel.name : q.sense.word, p.text, 14.5f, 600), new LinearLayout.LayoutParams(0, -2, 1));
            a.addView(txt(q.sense.who + " · " + Social.ago(q.sense.ts), p.muted, 12, 400));
            s.body.addView(a);
        }
        feelBars(s.body, g.f, p, false);
        s.open(root);
    }

    // =====================================================================
    // уведомления
    // =====================================================================
    private void bell(LinearLayout col, FrameLayout body, Pal p) {
        LinearLayout h = head(col);
        h.addView(txt("Уведомления", p.text, 20, 700), lp(-2, -2, dp(4), 0, 0, 0));
        ScrollView sv = new ScrollView(this);
        LinearLayout c = Ui.column(this);
        c.setPadding(dp(16), dp(4), dp(16), dp(20));
        sv.addView(c);
        body.addView(sv);
        Media.POOL.execute(() -> {
            List<Social.Post> all = Social.all(this);
            runOnUiThread(() -> {
                String me = Social.me(this);
                int n = 0;
                for (Social.Post d : all) if (!d.published && d.author.equals(me)) {
                    Item t = Store.real(this, d);
                    c.addView(news(p, t, "Момент ждёт публикации", "Доверие " + d.trust + ". Добавьте, что вы чувствовали.", d.created, v -> openPost(t)));
                    n++;
                }
                for (Item t : items) {
                    if (t.post == null || !t.author.equals(me)) continue;
                    if (t.post.nWit() > 0) { c.addView(news(p, t, "Рядом был свидетель", (t.post.marked.isEmpty() ? t.post.witnesses.get(0).author : t.post.marked.iterator().next()) + " подтверждает это место и время. Доверие выросло до " + t.post.trust + ".", t.created, v -> openPost(t))); n++; }
                    int others = t.total() - (t.mine != null ? 1 : 0);
                    if (others > 0) { c.addView(news(p, t, "Ваш момент почувствовали: " + others, t.ranked().isEmpty() ? "" : "Чаще всего: " + t.ranked().get(0).name.toLowerCase(), t.created, v -> analytics(t))); n++; }
                }
                for (Item t : items) {
                    if (t.post == null || t.post.marked.contains(me)) continue;
                    String b = Social.basis(this, t.post);
                    if (b == null) continue;
                    c.addView(news(p, t, "Вы тоже это видели?", t.author + ": " + b + ". Отметьтесь свидетелем.", t.created, v -> openPost(t)));
                    n++;
                }
                for (Item t : items) {
                    if (t.author.equals(me) || !Store.follows(this, t.author)) continue;
                    c.addView(news(p, t, t.author, "Новый момент: " + t.text, t.created, v -> openViewer(t)));
                    n++;
                }
                if (n == 0) c.addView(nothing(p, "Пока спокойно", "Здесь появятся отклики на ваши моменты, свидетели рядом и новое от тех, на кого вы подписаны."));
            });
        });
    }

    private View news(Pal p, Item t, String head, String sub, long ts, View.OnClickListener l) {
        LinearLayout r = row();
        r.setPadding(0, dp(10), 0, dp(10));
        View m = Media.of(this, t, false, false, 12);
        r.addView(m, lp(dp(52), dp(52), 0, 0, dp(12), 0));
        LinearLayout c = Ui.column(this);
        c.addView(txt(head, p.text, 14.5f, 600));
        TextView s = txt(sub, p.muted, 13, 400);
        s.setMaxLines(2);
        s.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(s);
        c.addView(txt(Social.ago(ts), p.muted, 11.5f, 400), lp(-2, -2, 0, dp(2), 0, 0));
        r.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
        r.setOnClickListener(l);
        return r;
    }

    // =====================================================================
    // шторки: все чувства, комментарии, меню, отправка
    // =====================================================================
    private void touched() {
        if (viewPager != null) viewPager.refresh();
        else if (stack.isEmpty()) {
            if (feedPager != null) feedPager.refresh();
            else refreshLists(stage);
        }
    }

    private void refreshLists(View v) {
        if (v instanceof RecyclerView) { ((RecyclerView) v).getAdapter().notifyDataSetChanged(); return; }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) refreshLists(((ViewGroup) v).getChildAt(i));
    }

    void feelSheet(Item t) {
        Pal p = viewPager != null ? Pal.of(this, true) : pal();
        Sheet s = pick(p, "Что вы чувствуете?", t, (f, w) -> { if (f == Feel.OTHER) Store.own(this, t, w); else Store.feel(this, t, f); touched(); });
        s.foot(Ui.button(this, "Аналитика и смыслы", p.accent, Color.WHITE, v -> { s.close(); analytics(t); }));
        s.open(root);
    }

    interface Picked { void on(Feel f, String word); }

    /** Все чувства и поле для своего. t может быть null: тогда без долей. */
    Sheet pick(Pal p, String title, Item t, Picked done) {
        Sheet s = new Sheet(this, p, title);
        LinearLayout r = null;
        Feel[] all = Feel.values();
        for (int i = 0; i < all.length; i++) {
            if (i % 4 == 0 && i < 8) { r = new LinearLayout(this); s.body.addView(r, lp(-1, -2, 0, 0, 0, dp(8))); }
            Feel f = all[i];
            LinearLayout c = Ui.column(this);
            c.setGravity(Gravity.CENTER);
            c.setPadding(0, dp(12), 0, dp(10));
            if (f == Feel.OTHER) continue;
            boolean on = t != null && t.mine == f;
            c.setBackground(Ui.round(this, on ? p.chipOn : p.dark ? 0xFF22232F : p.chip, 0, 16));
            c.addView(new Feel.Face(this, f), new LinearLayout.LayoutParams(dp(40), dp(40)));
            TextView fn = txt(f.name, p.text, 11, 500);
            fn.setSingleLine(true);
            fn.setLetterSpacing(-.02f);
            c.addView(fn, lp(-2, -2, 0, dp(6), 0, 0));
            if (t != null) c.addView(txt(t.share(f) + "%", p.muted, 11.5f, 500));
            c.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); s.close(); done.on(f, ""); });
            LinearLayout.LayoutParams x = lp(0, -2, dp(4), 0, dp(4), 0);
            x.weight = 1;
            r.addView(c, x);
        }
        OwnBox own = new OwnBox(this, p, t == null || t.mine != Feel.OTHER ? "" : t.myWord, w -> { s.close(); done.on(Feel.OTHER, w); });
        s.body.addView(own, lp(-1, -2, dp(4), dp(6), dp(4), dp(12)));
        return s;
    }

    /** Своё чувство: поле и прежние слова. */
    static final class OwnBox extends LinearLayout {
        interface Word { void on(String w); }
        final EditText e;

        OwnBox(Activity a, Pal p, String now, Word done) {
            super(a);
            setOrientation(VERTICAL);
            LinearLayout r = new LinearLayout(a);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setBackground(Ui.round(a, p.dark ? 0xFF22232F : p.chip, 0, 16));
            r.setPadding(Ui.dp(a, 10), 0, Ui.dp(a, 4), 0);
            r.addView(new Feel.Face(a, Feel.OTHER), new LayoutParams(Ui.dp(a, 32), Ui.dp(a, 32)));
            e = new EditText(a);
            e.setSingleLine(true);
            e.setHint("своё чувство, словом");
            e.setText(now);
            e.setTypeface(Fonts.w(a, 500));
            e.setTextSize(15);
            e.setTextColor(p.text);
            e.setHintTextColor(p.muted);
            e.setBackground(null);
            e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
            e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(24)});
            e.setPadding(Ui.dp(a, 10), 0, Ui.dp(a, 6), 0);
            r.addView(e, new LayoutParams(0, Ui.dp(a, 48), 1));
            Ico ok = new Ico(a, Ico.CHECK, p.dark ? 0xFF9C8FFF : p.accent);
            int q = Ui.dp(a, 11);
            ok.setPadding(q, q, q, q);
            Runnable go = () -> { String w = clean(e.getText().toString()); if (!w.isEmpty()) done.on(w); };
            ok.setOnClickListener(v -> go.run());
            e.setOnEditorActionListener((v, k, ev) -> { go.run(); return true; });
            r.addView(ok, new LayoutParams(Ui.dp(a, 46), Ui.dp(a, 46)));
            addView(r, new LayoutParams(-1, -2));
            List<String> old = Store.owns(a);
            if (!old.isEmpty()) {
                Flow f = new Flow(a, Ui.dp(a, 8));
                for (String w : old) {
                    TextView c = Ui.text(a, w, p.text, 13);
                    c.setTypeface(Fonts.w(a, 500));
                    c.setBackground(Ui.round(a, p.dark ? 0xFF2B2C3A : p.chip, 0, 16));
                    c.setPadding(Ui.dp(a, 13), Ui.dp(a, 6), Ui.dp(a, 13), Ui.dp(a, 6));
                    c.setOnClickListener(v -> done.on(w));
                    f.addView(c);
                }
                LayoutParams l = new LayoutParams(-1, -2);
                l.topMargin = Ui.dp(a, 9);
                addView(f, l);
            }
        }

        static String clean(String x) {
            x = x.trim().replace("|", "").replace(":", "").replace(",", " ");
            return x.isEmpty() ? x : x.substring(0, 1).toUpperCase() + x.substring(1);
        }
    }

    void comments(Item t, Runnable done) {
        Pal p = viewPager != null ? Pal.of(this, true) : pal();
        Sheet s = new Sheet(this, p, "Комментарии · " + Item.n(Store.comCount(t)));
        LinearLayout l = Ui.column(this);
        s.body.addView(l);
        Runnable fill = () -> {
            l.removeAllViews();
            for (int i = 0; i < t.list.length(); i++) {
                JSONObject o = t.list.optJSONObject(i);
                if (o == null) continue;
                LinearLayout r = row();
                r.setPadding(0, dp(7), 0, dp(7));
                r.addView(new Views.Avatar(this, o.optString("a")), lp(dp(34), dp(34), 0, 0, dp(11), 0));
                LinearLayout c = Ui.column(this);
                c.addView(txt(o.optString("a") + " · " + Social.ago(o.optLong("ts")), p.muted, 12, 500));
                c.addView(txt(o.optString("t"), p.text, 14.5f, 400));
                r.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
                l.addView(r);
            }
            if (t.list.length() == 0) l.addView(txt(t.demo ? "Это демо-момент: число комментариев показано для вида. Ваш комментарий сохранится." : "Напишите первым.", p.muted, 14, 400), lp(-1, -2, 0, dp(4), 0, dp(14)));
        };
        fill.run();
        LinearLayout in = row();
        EditText e = new EditText(this);
        e.setHint("Написать…");
        e.setTypeface(Fonts.w(this, 400));
        e.setTextSize(15);
        e.setTextColor(p.text);
        e.setHintTextColor(p.muted);
        e.setBackground(Ui.round(this, p.dark ? 0xFF262735 : p.chip, 0, 21));
        e.setPadding(dp(16), dp(10), dp(16), dp(10));
        in.addView(e, new LinearLayout.LayoutParams(0, -2, 1));
        in.addView(ico(Ico.SEND, p.accent, 9, v -> {
            String x = e.getText().toString().trim();
            if (x.isEmpty()) return;
            Store.comment(this, t, x);
            e.setText("");
            fill.run();
        }), lp(dp(44), dp(44), dp(6), 0, 0, 0));
        s.foot(in);
        s.onClosed(() -> { done.run(); if (viewPager != null || feedPager != null) touched(); });
        s.open(root);
    }

    void menu(Item t) {
        Pal p = viewPager != null ? Pal.of(this, true) : pal();
        Sheet s = new Sheet(this, p, null);
        s.body.addView(line(p, "Аналитика и смыслы", Ico.BULB, false, v -> { s.close(); analytics(t); }));
        s.body.addView(line(p, t.saved ? "Убрать из сохранённого" : "Сохранить", Ico.MARK, t.saved, v -> { t.saved = !t.saved; Store.save(this, t); s.close(); touched(); }));
        if (t.post != null && !t.author.equals(Social.me(this))) {
            String b = Social.basis(this, t.post);
            boolean on = t.post.marked.contains(Social.me(this));
            s.body.addView(line(p, on ? "Вы отмечены свидетелем" : "Я свидетель", Ico.EYE, on, v -> {
                if (b == null && !on) { Toast.makeText(this, "Свидетель — тот, кто был в 250 м и в пределах 20 минут", Toast.LENGTH_LONG).show(); return; }
                Social.witness(this, t.post, b == null ? "" : b);
                s.close();
                reload();
                touched();
            }));
        }
        if (t.at) s.body.addView(line(p, "Показать на карте чувств", Ico.PIN, false, v -> { s.close(); while (!stack.isEmpty()) root.removeView(stack.pop()); if (viewPager != null) { viewPager.stop(); viewPager = null; } mapAt = new double[]{t.lat, t.lon, 14.5}; mapFeel = null; mapMine = false; go(MAP); }));
        if (t.post != null) s.body.addView(line(p, "Доверие и проверки: " + t.post.trust, Ico.SHIELD, false, v -> { s.close(); openPost(t); }));
        if (!t.author.equals(Social.me(this))) s.body.addView(line(p, Store.follows(this, t.author) ? "Отписаться" : "Подписаться на автора", Ico.USER, false, v -> { Store.follow(this, t.author); s.close(); touched(); }));
        s.body.addView(line(p, "Поделиться", Ico.UP, false, v -> { s.close(); share(t); }));
        s.open(root);
    }

    void share(Item t) {
        if (t.post != null) { PostActivity.share(this, t.post); return; }
        Intent s = new Intent(Intent.ACTION_SEND);
        s.setType("text/plain");
        s.putExtra(Intent.EXTRA_TEXT, "HANIS · " + t.text + " (" + t.author + ", демо-момент). " + sense(t));
        startActivity(Intent.createChooser(s, "Поделиться"));
    }

    static String sense(Item t) {
        List<Feel> r = t.ranked();
        if (r.isEmpty()) return "Откликов пока нет. Первое чувство задаст смысл этого момента.";
        return "Этот контент чаще всего вызывает " + r.get(0).acc + (r.size() > 1 && t.share(r.get(1)) >= 10 ? " и " + r.get(1).acc : "") + ".";
    }

    // =====================================================================
    // аналитика и смыслы
    // =====================================================================
    void analytics(Item t) {
        Pal p = Pal.of(this, false);
        if (viewPager != null) viewPager.stop();
        bars(p.card, p.bg, !p.dark);
        LinearLayout col = Ui.column(this);
        col.setBackgroundColor(p.bg);
        col.setClickable(true);
        analyticsBody(col, t, p, true);
        push(col);
    }

    private void analyticsBody(LinearLayout col, Item t, Pal p, boolean anim) {
        col.removeAllViews();
        LinearLayout h = head(col);
        h.setBackgroundColor(p.card);
        h.addView(ico(Ico.BACK, p.text, 8, v -> onBackPressed()), new LinearLayout.LayoutParams(dp(40), dp(40)));
        TextView tt = txt("Аналитика и смыслы", p.text, 16.5f, 700);
        tt.setGravity(Gravity.CENTER);
        h.addView(tt, new LinearLayout.LayoutParams(0, -2, 1));
        h.addView(ico(Ico.UP, p.text, 8, v -> share(t)), new LinearLayout.LayoutParams(dp(40), dp(40)));
        ScrollView sv = new ScrollView(this);
        LinearLayout c = Ui.column(this);
        sv.addView(c);
        col.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout hero = row();
        hero.setBackgroundColor(p.card);
        hero.setPadding(dp(24), dp(10), dp(20), dp(16));
        hero.addView(Media.of(this, t, false, false, 10), lp(dp(84), dp(116), 0, 0, dp(16), 0));
        LinearLayout w = Ui.column(this);
        w.addView(txt(t.text.isEmpty() ? t.author : t.text, p.text, 14.5f, 600));
        w.addView(txt((t.demo ? Item.n(t.views) + " просмотров" : "Доверие " + t.post.trust) + " • " + Social.ago(t.created) + (t.demo ? " · демо" : ""), p.muted, 12.5f, 400), lp(-2, -2, 0, dp(6), 0, 0));
        hero.addView(w, new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(hero);

        LinearLayout b = Ui.column(this);
        b.setPadding(dp(20), dp(18), dp(20), dp(26));
        c.addView(b);
        b.addView(txt("Как люди это чувствуют?", p.text, 17, 700));
        LinearLayout r = row();
        r.addView(new Donut(this, t, p, anim), lp(dp(160), dp(160), 0, dp(16), dp(22), dp(18)));
        LinearLayout leg = Ui.column(this);
        List<Feel> top = t.ranked();
        int rest = 100;
        for (int i = 0; i < Math.min(3, top.size()); i++) { int k = t.share(top.get(i)); rest -= k; leg.addView(legend(p, top.get(i).name, top.get(i).color, k)); }
        if (t.total() > 0 && rest > 0) leg.addView(legend(p, "Остальные", Feel.OTHER.color, rest));
        if (t.total() == 0) leg.addView(txt("Отметьте своё чувство ниже, и кольцо начнёт собираться.", p.muted, 13.5f, 400));
        r.addView(leg, new LinearLayout.LayoutParams(0, -2, 1));
        b.addView(r);

        b.addView(txt("Другие реакции", p.text, 14.5f, 700), lp(-1, -2, 0, 0, 0, dp(10)));
        Flow fl = new Flow(this, dp(8));
        for (Map.Entry<String, Integer> e : t.words.entrySet()) {
            boolean on = e.getKey().equals(t.myWord);
            fl.addView(chip(e.getKey() + "  " + Item.n(e.getValue()), on ? p.accent : p.chip, on ? Color.WHITE : p.text, v -> { Store.word(this, t, e.getKey()); analyticsBody(col, t, p, false); }));
        }
        fl.addView(chip("+ своё слово", p.bg, p.accent, v -> askWord(t, () -> analyticsBody(col, t, p, false))));
        fl.getChildAt(fl.getChildCount() - 1).setBackground(Ui.round(this, p.bg, p.accent, 17));
        b.addView(fl);

        LinearLayout ins = row();
        ins.setBackground(Ui.round(this, p.dark ? 0xFF2A2750 : 0xFFE2DEFF, 0, 14));
        ins.setPadding(dp(18), dp(14), dp(16), dp(14));
        int ink = p.dark ? 0xFFC9C2FF : p.accent;
        ins.addView(new Ico(this, Ico.BULB, ink), lp(dp(26), dp(26), 0, 0, dp(14), 0));
        ins.addView(txt(sense(t), ink, 13.5f, 500), new LinearLayout.LayoutParams(0, -2, 1));
        b.addView(ins, lp(-1, -2, 0, dp(16), 0, dp(14)));

        b.addView(new FeelPanel(this, t, "А что чувствуете вы?", p.panel, p.panelText, FeelPanel.NAMES | FeelPanel.ARROW, null, x -> feelFromAnalytics(x, col, p))
                .onChange(() -> col.postDelayed(() -> analyticsBody(col, t, p, false), 450)));
        if (t.post != null) b.addView(Ui.button(this, "Доверие и проверки", p.chip, p.text, v -> openPost(t)), lp(-1, -2, 0, dp(12), 0, 0));
    }

    private void feelFromAnalytics(Item t, LinearLayout col, Pal p) {
        pick(p, "Все чувства", t, (f, w) -> { if (f == Feel.OTHER) Store.own(this, t, w); else Store.feel(this, t, f); analyticsBody(col, t, p, false); }).open(root);
    }

    private View legend(Pal p, String n, int color, int k) {
        LinearLayout r = row();
        r.setPadding(0, dp(8), 0, dp(8));
        View d = new View(this);
        d.setBackground(Ui.round(this, color, 0, 7));
        r.addView(d, lp(dp(13), dp(13), 0, 0, dp(9), 0));
        TextView t = txt(n, p.text, 13, 500);
        t.setSingleLine(true);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(txt(k + "%", p.text, 13, 600));
        return r;
    }

    private void askWord(Item t, Runnable done) {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setHint("одно слово");
        e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(18)});
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Ваше слово об этом моменте").setView(e)
                .setPositiveButton("Добавить", (d, w) -> {
                    String x = e.getText().toString().trim().replace("|", "").replace(":", "");
                    if (!x.isEmpty()) { Store.word(this, t, x.substring(0, 1).toUpperCase() + x.substring(1)); done.run(); }
                }).setNegativeButton("Отмена", null).show();
    }

    /** Ряд с переносом. */
    static final class Flow extends ViewGroup {
        private final int gap;
        Flow(Context c, int gap) { super(c); this.gap = gap; }
        private int run(int w, boolean put) {
            int x = 0, y = 0, rh = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                int a = v.getMeasuredWidth(), b = v.getMeasuredHeight();
                if (x > 0 && x + a > w) { x = 0; y += rh + gap; rh = 0; }
                if (put) v.layout(x, y, x + a, y + b);
                x += a + gap;
                rh = Math.max(rh, b);
            }
            return y + rh;
        }
        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws);
            for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            setMeasuredDimension(w, run(w, false));
        }
        @Override protected void onLayout(boolean ch, int l, int t, int r, int b) { run(r - l, true); }
    }

    // =====================================================================
    // профиль
    // =====================================================================
    private void me(LinearLayout col, FrameLayout body, Pal p) {
        ScrollView sv = new ScrollView(this);
        LinearLayout c = Ui.column(this);
        c.setPadding(dp(16), dp(16), dp(16), dp(24));
        sv.addView(c);
        body.addView(sv);
        Media.POOL.execute(() -> {
            List<Social.Post> all = Social.all(this);
            runOnUiThread(() -> profile(c, all, p));
        });
    }

    private void profile(LinearLayout c, List<Social.Post> all, Pal p) {
        c.removeAllViews();
        String me = Social.me(this);
        List<Item> mine = new ArrayList<>(), drafts = new ArrayList<>(), saved = new ArrayList<>();
        int sum = 0, wit = 0, felt = 0;
        for (Social.Post x : all) {
            if (!x.author.equals(me)) continue;
            Item t = Store.real(this, x);
            if (x.published) { mine.add(t); sum += x.trust; if (x.nWit() > 0) wit++; } else drafts.add(t);
        }
        int[] my = new int[Feel.values().length];
        for (Item t : items) { if (t.saved) saved.add(t); if (t.mine != null) { my[t.mine.ordinal()]++; felt++; } }

        LinearLayout top = row();
        top.addView(new Views.Avatar(this, me), lp(dp(72), dp(72), 0, 0, dp(16), 0));
        LinearLayout w = Ui.column(this);
        w.addView(txt(me, p.text, 22, 700));
        TextView ed = txt("Сменить имя", 0xFF8576FF, 13.5f, 600);
        ed.setPadding(0, dp(4), dp(20), dp(8));
        ed.setOnClickListener(v -> askName());
        w.addView(ed);
        top.addView(w, new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(top);

        LinearLayout st = new LinearLayout(this);
        st.setBackground(Ui.round(this, p.card, 0, 16));
        st.setPadding(0, dp(14), 0, dp(14));
        String[][] s = {{"" + mine.size(), "моментов"}, {mine.isEmpty() ? "—" : "" + sum / mine.size(), "доверие"}, {"" + wit, "свидетели"}, {"" + felt, "откликов"}};
        for (String[] x : s) {
            LinearLayout b = Ui.column(this);
            b.setGravity(Gravity.CENTER_HORIZONTAL);
            b.addView(txt(x[0], p.text, 19, 700));
            b.addView(txt(x[1], p.muted, 11.5f, 500));
            st.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        }
        c.addView(st, lp(-1, -2, 0, dp(16), 0, 0));

        if (!drafts.isEmpty()) { c.addView(section("Ждут публикации", p)); grid(c, drafts, p); }
        c.addView(section("Мои моменты", p));
        if (mine.isEmpty()) c.addView(txt("Снимите первый: кнопка «+» внизу.", p.muted, 14, 400));
        else grid(c, mine, p);
        c.addView(section("Карта моих чувств", p));
        if (felt == 0) c.addView(txt("Отмечайте чувства под моментами, и здесь сложится ваш рисунок.", p.muted, 14, 400));
        else feelBars(c, my, p, false);
        c.addView(chip("Показать на карте", p.chipOn, Color.WHITE, v -> { mapMine = true; mapFeel = null; mapAt = null; go(MAP); }), lp(-2, -2, 0, dp(12), 0, 0));
        if (!saved.isEmpty()) { c.addView(section("Сохранённое", p)); grid(c, saved, p); }

        c.addView(section("Оформление", p));
        LinearLayout th = row();
        String[] tn = {"Как в макете", "Светлое", "Тёмное"};
        for (int i = 0; i < 3; i++) {
            final int k = i;
            boolean on = Pal.mode(this) == i;
            th.addView(chip(tn[i], on ? p.chipOn : p.chip, on ? (p.dark ? Color.WHITE : p.accent) : p.text, v -> { Social.prefs(this).edit().putInt("theme", k).apply(); show(); }), lp(-2, -2, 0, 0, dp(8), 0));
        }
        c.addView(th);
        boolean demo = Social.prefs(this).getBoolean("demo", true);
        c.addView(opt(p, Ico.GRID, "Демо-моменты: " + (demo ? "показаны" : "скрыты"), "11 нарисованных сцен, чтобы видеть ленту живой. Выключите, и останутся только ваши съёмки.", v -> { Social.prefs(this).edit().putBoolean("demo", !demo).apply(); feedPos = 0; reload(); }), lp(-1, -2, 0, dp(12), 0, 0));

        c.addView(section("Лаборатория", p));
        boolean deep = Social.prefs(this).getBoolean("deep", false);
        c.addView(opt(p, Ico.SHIELD, "Глубокие проверки: " + (deep ? "включены" : "выключены"), "Около 8 секунд неподвижно перед записью: вспышка, фокус, мерцание, RAW, эхо.", v -> { Social.prefs(this).edit().putBoolean("deep", !deep).apply(); show(); }));
        c.addView(opt(p, Ico.EXPAND, "AR-проверка глубины", "10 секунд: карта глубины и путь телефона.", v -> startActivity(new Intent(this, ArCaptureActivity.class))), lp(-1, -2, 0, dp(8), 0, 0));
        c.addView(opt(p, Ico.PLAY, "Все съёмки и пакеты", "Сырые данные, подпись, отправка на проверку.", v -> startActivity(new Intent(this, GalleryActivity.class))), lp(-1, -2, 0, dp(8), 0, 0));
        c.addView(opt(p, Ico.BULB, "Что проверяется", "Что делает телефон, что сделает сервер.", v -> startActivity(new Intent(this, InfoActivity.class))), lp(-1, -2, 0, dp(8), 0, 0));

        java.io.File crash = new java.io.File(getExternalFilesDir(null), "crash.txt");
        if (crash.exists()) {
            String x = Util.readText(crash);
            c.addView(opt(p, Ico.CLOSE, "Последний сбой: скопировать и очистить", x.length() > 600 ? x.substring(0, 600) : x, v -> {
                android.content.ClipboardManager cb = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cb.setPrimaryClip(android.content.ClipData.newPlainText("HANIS crash", x));
                //noinspection ResultOfMethodCallIgnored
                crash.delete();
                Toast.makeText(this, "Скопировано", Toast.LENGTH_SHORT).show();
                show();
            }), lp(-1, -2, 0, dp(8), 0, 0));
        }
        TextView pm = txt(permsLine(), p.muted, 12, 400);
        pm.setOnClickListener(v -> askPermissions());
        c.addView(pm, lp(-1, -2, 0, dp(14), 0, 0));
    }

    private TextView section(String s, Pal p) {
        TextView t = txt(s, p.text, 16.5f, 700);
        t.setPadding(0, dp(24), 0, dp(10));
        return t;
    }

    private View opt(Pal p, String icon, String h, String s, View.OnClickListener l) {
        LinearLayout r = row();
        r.setBackground(Ui.round(this, p.card, 0, 16));
        r.setPadding(dp(14), dp(13), dp(14), dp(13));
        r.addView(new Ico(this, icon, 0xFF8576FF), lp(dp(24), dp(24), 0, 0, dp(14), 0));
        LinearLayout c = Ui.column(this);
        c.addView(txt(h, p.text, 14.5f, 600));
        c.addView(txt(s, p.muted, 12.5f, 400), lp(-1, -2, 0, dp(2), 0, 0));
        r.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
        r.setOnClickListener(l);
        return r;
    }

    private void grid(LinearLayout c, List<Item> l, Pal p) {
        LinearLayout r = null;
        for (int i = 0; i < l.size() || i % 3 != 0; i++) {
            if (i % 3 == 0) { r = new LinearLayout(this); c.addView(r, lp(-1, dp(150), -dp(3), 0, -dp(3), dp(6))); }
            LinearLayout.LayoutParams x = lp(0, -1, dp(3), 0, dp(3), 0);
            x.weight = 1;
            if (i >= l.size()) { r.addView(new View(this), x); continue; }
            Item t = l.get(i);
            FrameLayout f = new FrameLayout(this);
            Media.round(f, 12);
            f.addView(Media.of(this, t, false, false, 0), new FrameLayout.LayoutParams(-1, -1));
            if (t.post != null) {
                TextView n = txt("" + t.post.trust, Color.WHITE, 11, 700);
                n.setBackground(Ui.round(this, 0xB3101018, 0, 9));
                n.setPadding(dp(8), dp(2), dp(8), dp(2));
                FrameLayout.LayoutParams nl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM);
                nl.setMargins(dp(6), 0, 0, dp(6));
                f.addView(n, nl);
            }
            f.setOnClickListener(v -> { if (t.post != null) openPost(t); else openViewer(t); });
            r.addView(f, x);
        }
    }

    private void askName() {
        EditText e = new EditText(this);
        e.setText(Social.me(this));
        e.setSingleLine(true);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Имя в HANIS").setView(e)
                .setPositiveButton("Сохранить", (d, w) -> { Social.setMe(this, e.getText().toString()); reload(); })
                .setNegativeButton("Отмена", null).show();
    }

    // ---------- журнал сбоев ----------
    static void installCrashLog(android.content.Context c) {
        final java.io.File f = new java.io.File(c.getExternalFilesDir(null), "crash.txt");
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        if (prev instanceof CrashLogger) return;
        Thread.setDefaultUncaughtExceptionHandler(new CrashLogger(f, prev));
    }

    static final class CrashLogger implements Thread.UncaughtExceptionHandler {
        private final java.io.File f;
        private final Thread.UncaughtExceptionHandler prev;
        CrashLogger(java.io.File f, Thread.UncaughtExceptionHandler prev) { this.f = f; this.prev = prev; }
        @Override public void uncaughtException(Thread t, Throwable e) {
            java.io.StringWriter sw = new java.io.StringWriter();
            e.printStackTrace(new java.io.PrintWriter(sw));
            Util.writeText(f, new java.util.Date() + "\n" + sw);
            if (prev != null) prev.uncaughtException(t, e);
        }
    }

    // ---------- доступы ----------
    static String[] wanted() {
        List<String> l = new ArrayList<>();
        l.add(Manifest.permission.CAMERA);
        l.add(Manifest.permission.RECORD_AUDIO);
        l.add(Manifest.permission.ACCESS_FINE_LOCATION);
        l.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        l.add(Manifest.permission.READ_PHONE_STATE);
        if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.NEARBY_WIFI_DEVICES);
        return l.toArray(new String[0]);
    }

    private void askPermissions() {
        List<String> need = new ArrayList<>();
        for (String s : wanted()) if (checkSelfPermission(s) != PackageManager.PERMISSION_GRANTED) need.add(s);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), 1);
    }

    private String permsLine() {
        StringBuilder sb = new StringBuilder("Доступы: ");
        String[] names = {"камера", "микрофон", "точное место", "примерное место", "сотовая сеть", "Wi-Fi рядом"};
        String[] w = wanted();
        for (int i = 0; i < w.length; i++)
            sb.append(names[i]).append(checkSelfPermission(w[i]) == PackageManager.PERMISSION_GRANTED ? " ✓  " : " ✗  ");
        return sb.toString();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (screen == ME) show();
    }
}
