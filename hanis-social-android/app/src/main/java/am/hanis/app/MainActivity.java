package am.hanis.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** HANIS: лента моментов, профиль, кнопка съёмки. Пока всё хранится на телефоне. */
public class MainActivity extends Activity {
    private LinearLayout content;
    private ScrollView scroll;
    private int tab = 0;          // 0 лента, 1 профиль
    private int filter = 0;       // 0 все, 1 доверие 75+, 2 со свидетелями
    private TextView tabFeed, tabMe;
    private final ExecutorService pool = Executors.newFixedThreadPool(2);

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        installCrashLog(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.CARD);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);

        scroll = new ScrollView(this);
        content = Ui.column(this);
        int p = Ui.dp(this, 16);
        content.setPadding(p, Ui.dp(this, 76), p, Ui.dp(this, 110));
        scroll.addView(content);
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

        // шапка
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(p, Ui.dp(this, 14), p, Ui.dp(this, 10));
        head.setBackgroundColor(Color.argb(240, 13, 16, 19));
        head.addView(new Views.Logo(this), new LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30)));
        TextView name = Ui.text(this, "HANIS", Ui.TEXT, 22);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setLetterSpacing(0.12f);
        name.setPadding(Ui.dp(this, 10), 0, 0, 0);
        head.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        TextView sub = Ui.text(this, "здесь и сейчас", Ui.MUTED, 13);
        head.addView(sub);
        root.addView(head, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // нижняя панель
        FrameLayout bar = new FrameLayout(this);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setBackground(Ui.round(this, Ui.CARD, Ui.LINE, 0));
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        tabFeed = tabLabel("◉\nЛента", v -> { tab = 0; render(); });
        tabMe = tabLabel("●\nПрофиль", v -> { tab = 1; render(); });
        tabs.addView(tabFeed, new LinearLayout.LayoutParams(0, -1, 1));
        tabs.addView(new View(this), new LinearLayout.LayoutParams(Ui.dp(this, 96), 1));
        tabs.addView(tabMe, new LinearLayout.LayoutParams(0, -1, 1));
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-1, Ui.dp(this, 64), Gravity.BOTTOM);
        bar.addView(tabs, tl);
        View shoot = captureButton();
        FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(Ui.dp(this, 74), Ui.dp(this, 74), Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        bar.addView(shoot, sl);
        root.addView(bar, new FrameLayout.LayoutParams(-1, Ui.dp(this, 94), Gravity.BOTTOM));

        setContentView(root);
        askPermissions();
    }

    private TextView tabLabel(String s, View.OnClickListener l) {
        TextView t = Ui.text(this, s, Ui.MUTED, 12);
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(l);
        return t;
    }

    /** Круглая кнопка съёмки: кольцо и тёплая точка, как знак. */
    private View captureButton() {
        FrameLayout f = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Ui.BG);
        g.setStroke(Ui.dp(this, 5), Ui.OK);
        f.setBackground(g);
        f.setElevation(Ui.dp(this, 8));
        View dot = new View(this);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(Ui.WARN);
        dot.setBackground(d);
        f.addView(dot, new FrameLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30), Gravity.CENTER));
        f.setOnClickListener(v -> startActivity(new Intent(this, CaptureActivity.class)));
        return f;
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        tabFeed.setTextColor(tab == 0 ? Ui.OK : Ui.MUTED);
        tabMe.setTextColor(tab == 1 ? Ui.OK : Ui.MUTED);
        content.removeAllViews();
        TextView wait = Ui.text(this, "…", Ui.MUTED, 14);
        content.addView(wait);
        pool.execute(() -> {
            List<Social.Post> all = Social.all(this);
            runOnUiThread(() -> {
                content.removeAllViews();
                if (tab == 0) feed(all);
                else profile(all);
                scroll.scrollTo(0, 0);
            });
        });
    }

    // ---------- лента ----------
    private void feed(List<Social.Post> all) {
        List<Social.Post> pub = new ArrayList<>();
        for (Social.Post p : all) if (p.published) pub.add(p);
        int drafts = all.size() - pub.size();

        LinearLayout chips = new LinearLayout(this);
        chips.setPadding(0, 0, 0, Ui.dp(this, 10));
        String[] names = {"Все", "Доверие 75+", "Со свидетелями"};
        for (int i = 0; i < 3; i++) {
            final int k = i;
            TextView c = Ui.text(this, names[i], filter == i ? Ui.BG : Ui.TEXT, 13);
            c.setBackground(Ui.round(this, filter == i ? Ui.OK : Ui.CARD, filter == i ? 0 : Ui.LINE, 18));
            c.setPadding(Ui.dp(this, 14), Ui.dp(this, 7), Ui.dp(this, 14), Ui.dp(this, 7));
            c.setOnClickListener(v -> { filter = k; render(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(0, 0, Ui.dp(this, 8), 0);
            chips.addView(c, lp);
        }
        content.addView(chips);

        if (drafts > 0) {
            View d = Ui.tile(this, "Не опубликовано: " + drafts, "Снятые моменты ждут подписи и публикации — в профиле.", Ui.WARN, v -> { tab = 1; render(); });
            content.addView(d);
        }

        int shown = 0;
        for (Social.Post p : pub) {
            if (filter == 1 && p.trust < 75) continue;
            if (filter == 2 && p.witnesses.isEmpty()) continue;
            content.addView(card(p));
            shown++;
        }
        if (shown == 0) empty();
    }

    private void empty() {
        LinearLayout box = Ui.column(this);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(0, Ui.dp(this, 30), 0, 0);
        box.addView(new Views.Dots(this), new LinearLayout.LayoutParams(Ui.dp(this, 240), Ui.dp(this, 240)));
        TextView t = Ui.text(this, "Здесь пока тихо", Ui.TEXT, 20);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 6));
        box.addView(t);
        TextView s = Ui.text(this, "Сними момент, где ты сейчас.\nКамера попросит чуть сдвинуть телефон — так видно, что сцена живая.", Ui.MUTED, 14);
        s.setGravity(Gravity.CENTER);
        box.addView(s);
        content.addView(box);
    }

    private View card(Social.Post p) {
        LinearLayout c = Ui.column(this);
        c.setBackground(Ui.round(this, Ui.CARD, Ui.LINE, 22));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, Ui.dp(this, 14));
        c.setLayoutParams(lp);
        c.setClipToOutline(true);
        c.setOutlineProvider(ViewOutlineProvider.BACKGROUND);

        c.addView(authorRow(p, Ui.dp(this, 12)));

        FrameLayout media = new FrameLayout(this);
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackgroundColor(Ui.BG);
        media.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        Views.TrustRing ring = new Views.TrustRing(this, p.trust, true);
        FrameLayout.LayoutParams rl = new FrameLayout.LayoutParams(Ui.dp(this, 54), Ui.dp(this, 54), Gravity.TOP | Gravity.END);
        rl.setMargins(0, Ui.dp(this, 10), Ui.dp(this, 10), 0);
        View ringBg = new View(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.argb(170, 13, 16, 19));
        ringBg.setBackground(bg);
        media.addView(ringBg, rl);
        media.addView(ring, rl);
        TextView play = Ui.text(this, "▶", Color.argb(220, 255, 255, 255), 34);
        play.setShadowLayer(12, 0, 0, Color.BLACK);
        media.addView(play, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        if (!p.witnesses.isEmpty()) {
            TextView w = Ui.text(this, "◎ свидетелей: " + (p.witnesses.size() + 1), Ui.BG, 12);
            w.setTypeface(Typeface.DEFAULT_BOLD);
            w.setBackground(Ui.round(this, Ui.OK, 0, 12));
            w.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
            FrameLayout.LayoutParams wl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
            wl.setMargins(Ui.dp(this, 10), 0, 0, Ui.dp(this, 10));
            media.addView(w, wl);
        }
        c.addView(media, new LinearLayout.LayoutParams(-1, Ui.dp(this, 380)));
        pool.execute(() -> {
            Bitmap b = Social.thumb(p.dir);
            if (b != null) runOnUiThread(() -> iv.setImageBitmap(b));
        });

        LinearLayout body = Ui.column(this);
        int pp = Ui.dp(this, 14);
        body.setPadding(pp, Ui.dp(this, 10), pp, pp);
        if (!p.caption.isEmpty()) {
            TextView cap = Ui.text(this, p.caption, Ui.TEXT, 15);
            body.addView(cap);
        }
        LinearLayout acts = new LinearLayout(this);
        acts.setPadding(0, Ui.dp(this, 8), 0, 0);
        acts.setGravity(Gravity.CENTER_VERTICAL);
        TextView like = Ui.text(this, (p.liked ? "♥ " : "♡ ") + p.likes, p.liked ? Ui.BAD : Ui.MUTED, 15);
        like.setOnClickListener(v -> {
            p.liked = !p.liked;
            p.likes = Math.max(0, p.likes + (p.liked ? 1 : -1));
            Social.save(p);
            like.setText((p.liked ? "♥ " : "♡ ") + p.likes);
            like.setTextColor(p.liked ? Ui.BAD : Ui.MUTED);
        });
        like.setPadding(0, 0, Ui.dp(this, 18), 0);
        acts.addView(like);
        TextView com = Ui.text(this, "💬 " + Social.comments(p).length(), Ui.MUTED, 15);
        acts.addView(com, new LinearLayout.LayoutParams(0, -2, 1));
        TextView tr = Ui.text(this, Views.trustLabel(p.trust), Views.trustColor(p.trust), 13);
        acts.addView(tr);
        body.addView(acts);
        c.addView(body);
        c.setOnClickListener(v -> open(p));
        return c;
    }

    private LinearLayout authorRow(Social.Post p, int pad) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(pad, pad, pad, pad);
        r.addView(new Views.Avatar(this, p.author), new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        LinearLayout t = Ui.column(this);
        t.setPadding(Ui.dp(this, 10), 0, 0, 0);
        TextView n = Ui.text(this, p.author, Ui.TEXT, 15);
        n.setTypeface(Typeface.DEFAULT_BOLD);
        t.addView(n);
        String where = p.hasLoc ? String.format(Locale.US, " · %.3f, %.3f", p.lat, p.lon) : "";
        t.addView(Ui.text(this, Social.ago(p.created) + where, Ui.MUTED, 12));
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        return r;
    }

    private void open(Social.Post p) {
        Intent it = new Intent(this, PostActivity.class);
        it.putExtra("dir", p.dir.getAbsolutePath());
        startActivity(it);
    }

    // ---------- профиль ----------
    private void profile(List<Social.Post> all) {
        String me = Social.me(this);
        List<Social.Post> mine = new ArrayList<>(), drafts = new ArrayList<>();
        int likes = 0, sum = 0, wit = 0;
        for (Social.Post p : all) {
            if (!p.author.equals(me)) continue;
            if (p.published) { mine.add(p); likes += p.likes; sum += p.trust; if (!p.witnesses.isEmpty()) wit++; }
            else drafts.add(p);
        }

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(new Views.Avatar(this, me), new LinearLayout.LayoutParams(Ui.dp(this, 68), Ui.dp(this, 68)));
        LinearLayout col = Ui.column(this);
        col.setPadding(Ui.dp(this, 14), 0, 0, 0);
        TextView n = Ui.text(this, me, Ui.TEXT, 22);
        n.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(n);
        TextView edit = Ui.text(this, "Сменить имя ›", Ui.OK, 13);
        edit.setOnClickListener(v -> askName());
        col.addView(edit);
        top.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        content.addView(top);

        LinearLayout stats = new LinearLayout(this);
        stats.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 6));
        stats.addView(stat(String.valueOf(mine.size()), "моментов"), new LinearLayout.LayoutParams(0, -2, 1));
        stats.addView(stat(mine.isEmpty() ? "—" : String.valueOf(sum / mine.size()), "доверие"), new LinearLayout.LayoutParams(0, -2, 1));
        stats.addView(stat(String.valueOf(wit), "со свидетелями"), new LinearLayout.LayoutParams(0, -2, 1));
        stats.addView(stat(String.valueOf(likes), "♥"), new LinearLayout.LayoutParams(0, -2, 1));
        content.addView(stats);

        TextView hint = Ui.text(this, "Для проверки «свидетелей» на одном телефоне: смените имя и снимите то же место ещё раз (до 250 м и 20 минут).", Ui.MUTED, 12);
        hint.setPadding(0, 0, 0, Ui.dp(this, 8));
        content.addView(hint);

        if (!drafts.isEmpty()) {
            content.addView(section("Ждут публикации"));
            content.addView(grid(drafts));
        }
        content.addView(section("Мои моменты"));
        if (mine.isEmpty()) content.addView(Ui.text(this, "Пока ничего. Нажми круглую кнопку внизу.", Ui.MUTED, 14));
        else content.addView(grid(mine));

        content.addView(section("Лаборатория"));
        boolean deep = Social.prefs(this).getBoolean("deep", false);
        content.addView(Ui.tile(this, (deep ? "◉  " : "○  ") + "Глубокие проверки перед записью: " + (deep ? "вкл" : "выкл"),
                "Вспышка, прогон фокуса, мерцание, RAW, эхо (≈8 с неподвижно перед стартом). Обычно выключено: камера стартует сразу, проверки идут в фоне.", Ui.WARN,
                v -> { Social.prefs(this).edit().putBoolean("deep", !deep).apply(); render(); }));
        content.addView(Ui.tile(this, "◈  AR-проверка глубины", "10 с: карта глубины ARCore, путь телефона в метрах, датчики.", Ui.WARN,
                v -> startActivity(new Intent(this, ArCaptureActivity.class))));
        content.addView(Ui.tile(this, "▦  Все съёмки и пакеты", "Сырые папки съёмок, проверка подписи, отправка пакета для сервера.", Ui.OK,
                v -> startActivity(new Intent(this, GalleryActivity.class))));
        content.addView(Ui.tile(this, "?  Что проверяется", "Все проверки: что делает телефон, что сделает сервер.", Ui.MUTED,
                v -> startActivity(new Intent(this, InfoActivity.class))));
        java.io.File crash = new java.io.File(getExternalFilesDir(null), "crash.txt");
        if (crash.exists()) {
            String txt = Util.readText(crash);
            TextView ct = Ui.text(this, "Последний сбой (нажмите, чтобы скопировать и очистить):\n" + (txt.length() > 1500 ? txt.substring(0, 1500) : txt), Ui.BAD, 11);
            ct.setBackground(Ui.round(this, Ui.CARD, Ui.LINE, 12));
            ct.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
            ct.setOnClickListener(v -> {
                android.content.ClipboardManager cb = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cb.setPrimaryClip(android.content.ClipData.newPlainText("HANIS crash", txt));
                //noinspection ResultOfMethodCallIgnored
                crash.delete();
                android.widget.Toast.makeText(this, "Скопировано", android.widget.Toast.LENGTH_SHORT).show();
                render();
            });
            content.addView(ct);
        }
        TextView perms = Ui.text(this, permsLine(), Ui.MUTED, 12);
        perms.setPadding(0, Ui.dp(this, 10), 0, 0);
        content.addView(perms);
    }

    private TextView section(String s) {
        TextView t = Ui.text(this, s, Ui.TEXT, 17);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 8));
        return t;
    }

    private View stat(String v, String label) {
        LinearLayout c = Ui.column(this);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView a = Ui.text(this, v, Ui.TEXT, 20);
        a.setTypeface(Typeface.DEFAULT_BOLD);
        a.setGravity(Gravity.CENTER);
        c.addView(a);
        TextView b = Ui.text(this, label, Ui.MUTED, 12);
        b.setGravity(Gravity.CENTER);
        c.addView(b);
        return c;
    }

    private View grid(List<Social.Post> ps) {
        LinearLayout g = Ui.column(this);
        int gap = Ui.dp(this, 6);
        LinearLayout row = null;
        for (int i = 0; i < ps.size(); i++) {
            if (i % 3 == 0) {
                row = new LinearLayout(this);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, Ui.dp(this, 150));
                rl.setMargins(0, 0, 0, gap);
                g.addView(row, rl);
            }
            Social.Post p = ps.get(i);
            FrameLayout cell = new FrameLayout(this);
            cell.setBackground(Ui.round(this, Ui.CARD, 0, 12));
            cell.setClipToOutline(true);
            cell.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cell.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            TextView t = Ui.text(this, String.valueOf(p.trust), Ui.BG, 11);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setBackground(Ui.round(this, Views.trustColor(p.trust), 0, 9));
            t.setPadding(Ui.dp(this, 7), Ui.dp(this, 2), Ui.dp(this, 7), Ui.dp(this, 2));
            FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
            tl.setMargins(Ui.dp(this, 6), 0, 0, Ui.dp(this, 6));
            cell.addView(t, tl);
            cell.setOnClickListener(v -> open(p));
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -1, 1);
            cl.setMargins(i % 3 == 0 ? 0 : gap / 2, 0, i % 3 == 2 ? 0 : gap / 2, 0);
            row.addView(cell, cl);
            pool.execute(() -> {
                Bitmap b = Social.thumb(p.dir);
                if (b != null) runOnUiThread(() -> iv.setImageBitmap(b));
            });
        }
        if (ps.size() % 3 != 0 && row != null)
            for (int k = ps.size() % 3; k < 3; k++) row.addView(new View(this), new LinearLayout.LayoutParams(0, -1, 1));
        return g;
    }

    private void askName() {
        EditText e = new EditText(this);
        e.setText(Social.me(this));
        e.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle("Имя в HANIS")
                .setView(e)
                .setPositiveButton("Сохранить", (d, w) -> { Social.setMe(this, e.getText().toString()); render(); })
                .setNegativeButton("Отмена", null)
                .show();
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
        render();
    }
}
