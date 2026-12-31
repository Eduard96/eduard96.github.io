package am.eduard.polka;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.HashMap;
import org.json.JSONObject;

/** Shows one document. The page inside works offline: only bundled files and the document itself are served to it. */
public class ReaderActivity extends Activity {
    private static final String HOST = "reader.polka.invalid";
    private Ui ui;
    private WebView web;
    private LinearLayout findBar;
    private EditText findText;
    private volatile String path;
    private volatile Uri uri;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout root = ui.column();
        root.setBackgroundColor(ui.bg);
        LinearLayout bar = ui.row();
        bar.setBackgroundColor(Ui.BAR);
        bar.addView(ui.icon("←", "Назад", v -> finish()));
        TextView title = ui.text("", 16, Color.WHITE, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        bar.addView(title, ui.lp(0, -2, 1));
        bar.addView(ui.icon("☰", "Оглавление", v -> js("R.toc()")));
        bar.addView(ui.icon("⌕", "Найти в тексте", v -> toggleFind()));
        bar.addView(ui.icon("A−", "Мельче", v -> js("R.font(-1)")));
        bar.addView(ui.icon("A+", "Крупнее", v -> js("R.font(1)")));
        bar.addView(ui.icon("◐", "Сменить тему", v -> js("R.theme()")));
        root.addView(bar, ui.lp(-1, ui.dp(52), 0));

        findBar = ui.row();
        findBar.setBackgroundColor(Ui.BAR);
        findBar.setPadding(ui.dp(12), 0, ui.dp(4), ui.dp(8));
        findText = ui.field("Слово или фраза");
        findText.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        findText.setOnEditorActionListener((v, a, e) -> { find(1); return true; });
        findBar.addView(findText, ui.lp(0, ui.dp(48), 1));
        findBar.addView(ui.icon("↑", "Предыдущее", v -> find(-1)));
        findBar.addView(ui.icon("↓", "Следующее", v -> find(1)));
        findBar.setVisibility(View.GONE);
        root.addView(findBar);

        web = new WebView(this);
        setup();
        root.addView(web, ui.lp(-1, 0, 1));
        setContentView(root);

        Intent i = getIntent();
        path = i.getStringExtra("path");
        uri = i.getData();
        String name = i.getStringExtra("name");
        if (name == null && path != null) name = new File(path).getName();
        if (name == null && uri != null) name = nameOf(uri);
        if (name == null) name = "Документ";
        if (path == null && uri == null) { finish(); return; }
        title.setText(name);
        Docs.remember(this, name, path, uri == null ? null : uri.toString());
        web.loadUrl("https://" + HOST + "/reader.html?name=" + Uri.encode(name) + "&key=" + Uri.encode(path != null ? path : uri.toString()));
    }

    private String nameOf(Uri u) {
        try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0);
        } catch (Exception ignored) { }
        return u.getLastPathSegment();
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setup() {
        web.setBackgroundColor(ui.bg);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setUseWideViewPort(true);
        s.setTextZoom(100);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return serve(r.getUrl()); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (HOST.equals(u.getHost())) return false;
                String sc = u.getScheme();
                if (r.hasGesture() && ("http".equals(sc) || "https".equals(sc)))
                    startActivity(new Intent(ReaderActivity.this, BrowserActivity.class).putExtra("url", u.toString()));
                return true;
            }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                Toast.makeText(ReaderActivity.this, "Файлу не хватило памяти телефона", Toast.LENGTH_LONG).show();
                ((LinearLayout) v.getParent()).removeView(v);
                v.destroy();
                web = null;
                finish();
                return true;
            }
        });
    }

    private WebResourceResponse serve(Uri u) {
        String p = u.getPath();
        if (HOST.equals(u.getHost()) && "https".equals(u.getScheme()) && p != null) {
            try {
                if (p.equals("/doc")) {
                    InputStream in = path != null ? new FileInputStream(path) : getContentResolver().openInputStream(uri);
                    if (in != null) return reply(200, "OK", "application/octet-stream", in);
                } else if (!p.contains("..")) {
                    return reply(200, "OK", mime(p), getAssets().open("r" + p));
                }
            } catch (Exception ignored) { }
        }
        return reply(404, "Not Found", "text/plain", new ByteArrayInputStream(new byte[0]));
    }

    private static WebResourceResponse reply(int code, String why, String mime, InputStream in) {
        HashMap<String, String> h = new HashMap<>();
        h.put("Cache-Control", "no-store");
        return new WebResourceResponse(mime, mime.startsWith("text/") ? "utf-8" : null, code, why, h, in);
    }

    private static String mime(String p) {
        if (p.endsWith(".html")) return "text/html";
        if (p.endsWith(".js") || p.endsWith(".mjs")) return "text/javascript";
        if (p.endsWith(".css")) return "text/css";
        if (p.endsWith(".wasm")) return "application/wasm";
        return "application/octet-stream";
    }

    private void js(String code) { if (web != null) web.evaluateJavascript("window.R&&" + code, null); }

    private void toggleFind() {
        InputMethodManager im = getSystemService(InputMethodManager.class);
        if (findBar.getVisibility() == View.VISIBLE) {
            findBar.setVisibility(View.GONE);
            if (web != null) web.clearMatches();
            im.hideSoftInputFromWindow(findText.getWindowToken(), 0);
        } else {
            findBar.setVisibility(View.VISIBLE);
            findText.requestFocus();
            im.showSoftInput(findText, 0);
        }
    }

    private String last = "";

    private void find(int dir) {
        String q = findText.getText().toString().trim();
        if (q.isEmpty() || web == null) return;
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(findText.getWindowToken(), 0);
        web.evaluateJavascript("!!(window.R&&R.paged())", v -> {
            if (web == null) return;
            if ("true".equals(v)) js("R.find(" + JSONObject.quote(q) + "," + dir + ")");
            else if (q.equals(last)) web.findNext(dir > 0);
            else web.findAllAsync(q);
            last = q;
        });
    }

    @Override public void onBackPressed() {
        if (findBar.getVisibility() == View.VISIBLE) { toggleFind(); last = ""; return; }
        if (web == null) { finish(); return; }
        web.evaluateJavascript("!!(window.R&&R.back())", v -> { if (!"true".equals(v)) finish(); });
    }

    @Override protected void onDestroy() {
        if (web != null) { web.destroy(); web = null; }
        super.onDestroy();
    }
}
