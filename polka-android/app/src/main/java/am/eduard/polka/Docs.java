package am.eduard.polka;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** One document plus the helpers that find documents and keep the recent list. */
final class Docs {
    static final String[] GROUPS = {"Все", "Недавние", "PDF", "DjVu", "Word", "Excel", "Книги", "Слайды", "Текст"};

    static final class Doc {
        String name, path, uri, folder = "";
        long size, time;
        String group = "Текст", ext = "";
    }

    static String ext(String n) {
        String s = n.toLowerCase(Locale.ROOT);
        if (s.endsWith(".fb2.zip")) return "fb2";
        int i = s.lastIndexOf('.');
        return i < 0 ? "" : s.substring(i + 1);
    }

    static String group(String e) {
        switch (e) {
            case "pdf": return "PDF";
            case "djvu": case "djv": return "DjVu";
            case "doc": case "docx": case "docm": case "dot": case "dotx": case "odt": case "ott": case "rtf": return "Word";
            case "xls": case "xlsx": case "xlsm": case "xlsb": case "ods": case "csv": case "tsv": return "Excel";
            case "fb2": case "epub": case "mobi": case "azw": case "azw3": case "prc": case "cbz": return "Книги";
            case "ppt": case "pptx": case "pps": case "ppsx": case "odp": return "Слайды";
            case "txt": case "md": case "log": case "html": case "htm": case "xhtml": case "json": case "xml": return "Текст";
            default: return null;
        }
    }

    static int color(String g) {
        if (g == null) return 0xFF4D6173;
        switch (g) {
            case "PDF": return 0xFFC43D2B;
            case "DjVu": return 0xFF7A56C2;
            case "Word": return 0xFF2468B0;
            case "Excel": return 0xFF1E7F56;
            case "Книги": return 0xFFA65C00;
            case "Слайды": return 0xFFB83A6B;
            default: return 0xFF4D6173;
        }
    }

    static void scan(File dir, List<Doc> out, int depth) {
        if (depth > 14 || out.size() > 20000) return;
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            String n = f.getName();
            if (n.startsWith(".")) continue;
            if (f.isDirectory()) {
                if (depth == 0 && n.equals("Android")) {
                    scan(new File(f, "media"), out, depth + 2);
                    continue;
                }
                scan(f, out, depth + 1);
                continue;
            }
            String e = ext(n), g = group(e);
            if (g == null || f.length() == 0) continue;
            Doc d = new Doc();
            d.name = n;
            d.path = f.getAbsolutePath();
            d.size = f.length();
            d.time = f.lastModified();
            d.ext = e;
            d.group = g;
            File p = f.getParentFile();
            d.folder = p == null ? "" : p.getName().equals("0") ? "Память телефона" : p.getName();
            out.add(d);
        }
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("polka", Context.MODE_PRIVATE); }

    static List<Doc> recent(Context c) {
        List<Doc> r = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("recent", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Doc d = new Doc();
                d.name = o.getString("n");
                d.path = o.isNull("p") ? null : o.getString("p");
                d.uri = o.isNull("u") ? null : o.getString("u");
                d.time = o.optLong("t");
                d.ext = ext(d.name);
                String g = group(d.ext);
                if (g != null) d.group = g;
                d.folder = "Открывали";
                if (d.path != null) {
                    File f = new File(d.path);
                    if (!f.exists()) continue;
                    d.size = f.length();
                }
                r.add(d);
            }
        } catch (Exception ignored) { }
        return r;
    }

    static void remember(Context c, String name, String path, String uri) {
        try {
            JSONArray n = new JSONArray();
            n.put(new JSONObject().put("n", name).put("p", path == null ? JSONObject.NULL : path).put("u", uri == null ? JSONObject.NULL : uri).put("t", System.currentTimeMillis()));
            for (Doc d : recent(c)) {
                boolean same = path != null ? path.equals(d.path) : uri != null && uri.equals(d.uri);
                if (same || n.length() >= 60) continue;
                n.put(new JSONObject().put("n", d.name).put("p", d.path == null ? JSONObject.NULL : d.path).put("u", d.uri == null ? JSONObject.NULL : d.uri).put("t", d.time));
            }
            prefs(c).edit().putString("recent", n.toString()).apply();
        } catch (Exception ignored) { }
    }
}
