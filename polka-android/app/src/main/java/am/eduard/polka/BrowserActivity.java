package am.eduard.polka;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.text.format.Formatter;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.URLUtil;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Toast;
import java.util.HashMap;

/** Plain built-in browser. Files it downloads can be opened straight on the shelf. */
public class BrowserActivity extends Activity {
    private static final String HOME = "https://eduard96.github.io/open-shelf/";
    private WebView web;
    private EditText address;
    private ProgressBar progress;
    private final HashMap<Long, String> loads = new HashMap<>();
    private final BroadcastReceiver done = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            long id = i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
            String name = loads.remove(id);
            if (name != null) finished(id, name);
        }
    };

    @SuppressLint({"SetJavaScriptEnabled", "UnspecifiedRegisterReceiverFlag"})
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui ui = new Ui(this);
        LinearLayout root = ui.column();
        root.setBackgroundColor(ui.bg);
        LinearLayout bar = ui.row();
        bar.setBackgroundColor(Ui.BAR);
        bar.addView(ui.icon("✕", "Закрыть браузер", v -> finish()));
        address = ui.field("Адрес сайта или запрос");
        address.setImeOptions(EditorInfo.IME_ACTION_GO);
        address.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        address.setSelectAllOnFocus(true);
        address.setOnEditorActionListener((v, a, e) -> { go(address.getText().toString()); return true; });
        bar.addView(address, ui.lp(0, ui.dp(44), 1));
        bar.addView(ui.icon("⌂", "Домой", v -> web.loadUrl(HOME)));
        bar.addView(ui.icon("↻", "Обновить", v -> web.reload()));
        root.addView(bar, ui.lp(-1, ui.dp(56), 0));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        root.addView(progress, ui.lp(-1, ui.dp(3), 0));
        web = new WebView(this);
        root.addView(web, ui.lp(-1, 0, 1));
        setContentView(root);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView v, int p) {
                progress.setProgress(p);
                progress.setVisibility(p >= 100 ? View.INVISIBLE : View.VISIBLE);
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView v, String url, Bitmap i) { show(url); }
            @Override public void doUpdateVisitedHistory(WebView v, String url, boolean r) { show(url); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String sc = r.getUrl().getScheme();
                if ("http".equals(sc) || "https".equals(sc)) return false;
                if (r.hasGesture() && ("mailto".equals(sc) || "tel".equals(sc))) {
                    try { startActivity(new Intent("tel".equals(sc) ? Intent.ACTION_DIAL : Intent.ACTION_SENDTO, r.getUrl())); } catch (Exception ignored) { }
                }
                return true;
            }
        });
        web.setDownloadListener(this::download);
        IntentFilter f = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(done, f, Context.RECEIVER_EXPORTED); else registerReceiver(done, f);
        String u = getIntent().getStringExtra("url");
        if (b == null || web.restoreState(b) == null) web.loadUrl(u != null ? u : HOME);
    }

    private void show(String url) { if (!address.hasFocus()) address.setText(url); }

    private void go(String t) {
        t = t.trim();
        if (t.isEmpty()) return;
        address.clearFocus();
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(address.getWindowToken(), 0);
        web.requestFocus();
        if (t.matches("(?i)https?://.+")) web.loadUrl(t);
        else if (!t.contains(" ") && t.matches("[^/]+\\.[^\\s./]{2,}(/.*)?")) web.loadUrl("https://" + t);
        else web.loadUrl("https://duckduckgo.com/?q=" + Uri.encode(t));
    }

    private void download(String url, String agent, String disposition, String mime, long size) {
        if (!URLUtil.isNetworkUrl(url)) {
            Toast.makeText(this, "Этот вид загрузки Полка пока не поддерживает", Toast.LENGTH_LONG).show();
            return;
        }
        String name = URLUtil.guessFileName(url, disposition, mime);
        new AlertDialog.Builder(this).setTitle("Скачать файл?")
            .setMessage(name + (size > 0 ? "\n" + Formatter.formatShortFileSize(this, size) : "") + "\nс сайта " + Uri.parse(url).getHost())
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Скачать", (d, w) -> {
                try {
                    DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
                    String ck = CookieManager.getInstance().getCookie(url);
                    if (ck != null) r.addRequestHeader("Cookie", ck);
                    r.addRequestHeader("User-Agent", agent);
                    r.setTitle(name);
                    if (mime != null && !mime.isEmpty()) r.setMimeType(mime);
                    r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                    r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
                    loads.put(getSystemService(DownloadManager.class).enqueue(r), name);
                    Toast.makeText(this, "Скачиваю: " + name, Toast.LENGTH_SHORT).show();
                } catch (Exception e) {
                    Toast.makeText(this, "Загрузка пока не вышла: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            }).show();
    }

    private void finished(long id, String name) {
        Uri u = getSystemService(DownloadManager.class).getUriForDownloadedFile(id);
        if (isFinishing()) return;
        if (u == null) {
            Toast.makeText(this, "Файл пока не скачался: " + name, Toast.LENGTH_LONG).show();
            return;
        }
        if (Docs.group(Docs.ext(name)) == null) return;
        new AlertDialog.Builder(this).setTitle("Файл скачан").setMessage(name)
            .setNegativeButton("Позже", null)
            .setPositiveButton("Читать", (d, w) -> startActivity(new Intent(this, ReaderActivity.class).setData(u).putExtra("name", name))).show();
    }

    @Override protected void onSaveInstanceState(Bundle o) { super.onSaveInstanceState(o); web.saveState(o); }

    @Override public void onBackPressed() { if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }

    @Override protected void onDestroy() {
        unregisterReceiver(done);
        web.destroy();
        super.onDestroy();
    }
}
