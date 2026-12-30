package app.clearway.shield;

import android.webkit.JavascriptInterface;
import app.clearway.shield.core.CosmeticRule;
import app.clearway.shield.core.FilterEngine;
import app.clearway.shield.core.Urls;
import app.clearway.shield.data.Prefs;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Synchronous bridge used only by the document-start bootstrap. The random
 * object name is deleted from window before page scripts run. Methods are
 * deliberately narrow: no file, cookie, credential, or native settings access.
 */
public final class ShieldBridge {
    private final FilterEngine engine;
    private final Prefs prefs;
    private final LogSink log;

    public interface LogSink { void add(String kind, String detail); }

    public ShieldBridge(FilterEngine engine, Prefs prefs, LogSink log) {
        this.engine = engine; this.prefs = prefs; this.log = log;
    }

    @JavascriptInterface
    public String pageRules(String url) {
        JSONObject out = new JSONObject();
        try {
            String host = Urls.host(url);
            boolean enabled = prefs.shieldingEnabled() && !prefs.isAllowlisted(host) && !prefs.isCompatibility(host);
            out.put("enabled", enabled);
            FilterEngine.PageRules pr = enabled ? engine.pageRules(url) : new FilterEngine.PageRules();
            JSONArray css = new JSONArray();
            for (String s : pr.css) css.put(s);
            out.put("css", css);
            JSONArray sc = new JSONArray();
            for (CosmeticRule r : pr.scriptletRules) {
                JSONArray one = new JSONArray();
                one.put(r.scriptletName);
                JSONArray args = new JSONArray();
                for (String a : r.scriptletArgs) args.put(a);
                one.put(args);
                sc.put(one);
            }
            out.put("scriptlets", sc);
        } catch (Exception e) {
            try { out.put("enabled", false); } catch (Exception ignored) {}
        }
        return out.toString();
    }

    @JavascriptInterface public String gmGet(String key) { return prefs.gmGet(safeKey(key)); }
    @JavascriptInterface public void gmSet(String key, String value) {
        if (value != null && value.length() > 65536) return;
        prefs.gmSet(safeKey(key), value);
    }
    @JavascriptInterface public void gmDelete(String key) { prefs.gmDelete(safeKey(key)); }
    @JavascriptInterface public String gmList() { return prefs.gmList(); }

    @JavascriptInterface
    public String resourceUrl(String name) {
        if (name == null) return "";
        String file = null;
        if (name.contains("OpenSans-Bold")) file = "OpenSans-Bold";
        else if (name.contains("OpenSans-Regular")) file = "OpenSans-Regular";
        else if (name.contains("OpenSans-Semibold")) file = "OpenSans-Semibold";
        if (file == null) return "";
        String ext = name.endsWith(".woff2") ? ".woff2" : ".woff";
        return "https://appassets.androidplatform.net/assets/popup-fonts/" + file + ext;
    }

    @JavascriptInterface public void log(String kind, String detail) {
        if (log != null && kind != null && detail != null && detail.length() < 512) log.add(kind, detail);
    }

    private static String safeKey(String k) {
        if (k == null) return "";
        String s = k.replaceAll("[^a-zA-Z0-9_#.-]", "_");
        return s.length() > 128 ? s.substring(0, 128) : s;
    }
}
