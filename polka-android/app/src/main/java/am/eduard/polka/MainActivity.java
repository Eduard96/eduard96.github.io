package am.eduard.polka;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private Ui ui;
    private final List<Docs.Doc> all = new ArrayList<>();
    private final List<Docs.Doc> shown = new ArrayList<>();
    private String group = "Все", query = "";
    private LinearLayout chips, ask;
    private TextView empty;
    private boolean scanning;
    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View v, ViewGroup p) { return rowView(shown.get(i), v); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        LinearLayout root = ui.column();
        root.setBackgroundColor(ui.bg);

        LinearLayout bar = ui.column();
        bar.setBackgroundColor(Ui.BAR);
        bar.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(14));
        LinearLayout top = ui.row();
        top.addView(ui.text("Полка", 24, Color.WHITE, true), ui.lp(0, -2, 1));
        top.addView(ui.button("Браузер", 0xFF24506F, Color.WHITE, v -> startActivity(new Intent(this, BrowserActivity.class))));
        View gap = new View(this);
        top.addView(gap, ui.lp(ui.dp(8), 1, 0));
        top.addView(ui.button("Открыть", Ui.GO, Ui.DARK, v -> pick()));
        bar.addView(top);
        EditText search = ui.field("Найти файл по названию");
        LinearLayout.LayoutParams sp = ui.lp(-1, ui.dp(48), 0);
        sp.topMargin = ui.dp(12);
        bar.addView(search, sp);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void afterTextChanged(Editable s) { query = s.toString().trim().toLowerCase(Locale.ROOT); filter(); }
        });
        root.addView(bar);

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        chips = ui.row();
        chips.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(6));
        hs.addView(chips);
        root.addView(hs);

        ask = ui.column();
        ask.setBackground(ui.box(ui.card, 14));
        ask.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(16));
        ask.addView(ui.text("Покажи мне свои документы", 18, ui.ink, true));
        TextView why = ui.text("С доступом к файлам Полка сама соберёт все книги и документы с телефона. Файлы остаются на телефоне. Отдельный файл всегда можно выбрать кнопкой «Открыть».", 15, ui.mut, false);
        why.setPadding(0, ui.dp(6), 0, ui.dp(12));
        ask.addView(why);
        ask.addView(ui.button("Дать доступ к файлам", Ui.GO, Ui.DARK, v -> grant()));
        LinearLayout.LayoutParams ap = ui.lp(-1, -2, 0);
        ap.setMargins(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(8));
        root.addView(ask, ap);

        empty = ui.text("", 16, ui.mut, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(ui.dp(24), ui.dp(40), ui.dp(24), 0);
        root.addView(empty);

        ListView list = new ListView(this);
        list.setDivider(null);
        list.setClipToPadding(false);
        list.setPadding(ui.dp(12), 0, ui.dp(12), ui.dp(20));
        list.setAdapter(adapter);
        list.setFastScrollEnabled(true);
        list.setOnItemClickListener((p, v, i, id) -> open(shown.get(i)));
        list.setOnItemLongClickListener((p, v, i, id) -> { menu(shown.get(i)); return true; });
        root.addView(list, ui.lp(-1, 0, 1));
        setContentView(root);
        drawChips();
        if (!hasAccess()) getWindow().getDecorView().postDelayed(this::offer, 500);
    }

    @Override protected void onResume() {
        super.onResume();
        ask.setVisibility(hasAccess() ? View.GONE : View.VISIBLE);
        if (hasAccess()) scan();
        filter();
    }

    private boolean hasAccess() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void offer() {
        if (isFinishing() || hasAccess() || getPreferences(MODE_PRIVATE).getBoolean("offered", false)) return;
        getPreferences(MODE_PRIVATE).edit().putBoolean("offered", true).apply();
        new AlertDialog.Builder(this).setTitle("Доступ к файлам")
            .setMessage("Чтобы показать все документы и книги, Полке нужен доступ к файлам телефона. Сейчас откроются настройки: включи там переключатель и вернись назад.")
            .setPositiveButton("Открыть настройки", (d, w) -> grant()).setNegativeButton("Позже", null).show();
    }

    private void grant() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
        } else if (Build.VERSION.SDK_INT == 28) {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
        } else {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, 1);
        }
    }

    private void scan() {
        if (scanning) return;
        scanning = true;
        new Thread(() -> {
            List<Docs.Doc> found = new ArrayList<>();
            try {
                Docs.scan(Environment.getExternalStorageDirectory(), found, 0);
                File[] ext = getExternalFilesDirs(null);
                for (int i = 1; ext != null && i < ext.length; i++) {
                    if (ext[i] == null) continue;
                    String p = ext[i].getAbsolutePath();
                    int k = p.indexOf("/Android/");
                    if (k > 0) Docs.scan(new File(p.substring(0, k)), found, 0);
                }
            } catch (Exception ignored) { }
            Collections.sort(found, (x, y) -> Long.compare(y.time, x.time));
            runOnUiThread(() -> { all.clear(); all.addAll(found); scanning = false; filter(); });
        }).start();
    }

    private void drawChips() {
        chips.removeAllViews();
        for (String g : Docs.GROUPS) {
            boolean on = g.equals(group);
            TextView t = ui.button(g, on ? Ui.BAR : ui.card, on ? Color.WHITE : ui.ink, v -> { group = g; drawChips(); filter(); });
            t.setSelected(on);
            LinearLayout.LayoutParams p = ui.lp(-2, ui.dp(48), 0);
            p.rightMargin = ui.dp(8);
            chips.addView(t, p);
        }
    }

    private void filter() {
        shown.clear();
        boolean rec = group.equals("Недавние");
        for (Docs.Doc d : rec || (all.isEmpty() && group.equals("Все")) ? Docs.recent(this) : all) {
            if (!rec && !group.equals("Все") && !group.equals(d.group)) continue;
            if (!query.isEmpty() && !d.name.toLowerCase(Locale.ROOT).contains(query)) continue;
            shown.add(d);
        }
        adapter.notifyDataSetChanged();
        empty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
        empty.setText(scanning && all.isEmpty() ? "Собираю документы…" : rec ? "Открытые файлы появятся здесь" : hasAccess() ? "Таких файлов пока нет" : "Открой файл кнопкой вверху или дай доступ, и список появится сам");
    }

    private View rowView(Docs.Doc d, View old) {
        LinearLayout r;
        TextView badge, name, sub;
        if (old == null) {
            r = ui.row();
            r.setPadding(0, ui.dp(4), 0, ui.dp(4));
            LinearLayout c = ui.row();
            c.setBackground(ui.box(ui.card, 12));
            c.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
            badge = ui.text("", 12, Color.WHITE, true);
            badge.setGravity(Gravity.CENTER);
            c.addView(badge, ui.lp(ui.dp(48), ui.dp(48), 0));
            LinearLayout col = ui.column();
            col.setPadding(ui.dp(12), 0, 0, 0);
            name = ui.text("", 16, ui.ink, false);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            sub = ui.text("", 13, ui.mut, false);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(name);
            col.addView(sub);
            c.addView(col, ui.lp(0, -2, 1));
            r.addView(c, ui.lp(-1, -2, 0));
            r.setTag(new TextView[]{badge, name, sub});
        } else {
            r = (LinearLayout) old;
        }
        TextView[] t = (TextView[]) r.getTag();
        t[0].setText(d.ext.isEmpty() ? "?" : d.ext.toUpperCase(Locale.ROOT));
        t[0].setBackground(ui.box(Docs.color(d.group), 10));
        t[1].setText(d.name);
        t[2].setText(d.folder + (d.size > 0 ? " · " + Formatter.formatShortFileSize(this, d.size) : "") + " · " + DateFormat.getDateFormat(this).format(new Date(d.time)));
        return r;
    }

    private void open(Docs.Doc d) {
        Intent i = new Intent(this, ReaderActivity.class).putExtra("name", d.name);
        if (d.path != null) i.putExtra("path", d.path); else i.setData(Uri.parse(d.uri));
        startActivity(i);
    }

    private void menu(Docs.Doc d) {
        new AlertDialog.Builder(this).setTitle(d.name).setItems(new String[]{"Поделиться", "Открыть в другом приложении", "Где лежит файл"}, (g, w) -> {
            try {
                if (w == 2) {
                    new AlertDialog.Builder(this).setMessage(d.path != null ? d.path : d.uri).setPositiveButton("Понятно", null).show();
                    return;
                }
                Uri u = d.path != null ? FileProvider.getUriForFile(this, "am.eduard.polka.files", new File(d.path)) : Uri.parse(d.uri);
                String m = getContentResolver().getType(u);
                if (m == null) m = "*/*";
                Intent i = w == 0 ? new Intent(Intent.ACTION_SEND).setType(m).putExtra(Intent.EXTRA_STREAM, u) : new Intent(Intent.ACTION_VIEW).setDataAndType(u, m);
                i.setClipData(android.content.ClipData.newRawUri("", u));
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(i, d.name));
            } catch (Exception e) {
                Toast.makeText(this, "Передать этот файл пока не вышло", Toast.LENGTH_LONG).show();
            }
        }).show();
    }

    private void pick() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        startActivityForResult(i, 7);
    }

    @Override protected void onActivityResult(int q, int r, Intent d) {
        super.onActivityResult(q, r, d);
        if (q != 7 || r != RESULT_OK || d == null || d.getData() == null) return;
        try { getContentResolver().takePersistableUriPermission(d.getData(), Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) { }
        startActivity(new Intent(this, ReaderActivity.class).setData(d.getData()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }
}
