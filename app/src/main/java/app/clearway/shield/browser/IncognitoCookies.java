package app.clearway.shield.browser;

import android.webkit.CookieManager;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import app.clearway.shield.core.Urls;

/**
 * WebView has a single cookie jar per process, so incognito isolation is best effort:
 * the cookies that existed before an incognito host was first opened are recorded and
 * restored when the last incognito tab closes.
 */
public final class IncognitoCookies {
    private final Map<String, String> before = new LinkedHashMap<>();

    public void record(String url) {
        String host = Urls.host(url == null ? "" : url);
        if (host.isEmpty() || before.containsKey(host)) return;
        try {
            String existing = CookieManager.getInstance().getCookie("https://" + host);
            before.put(host, existing == null ? "" : existing);
        } catch (Exception e) { before.put(host, ""); }
    }

    public void restore() {
        CookieManager cm = CookieManager.getInstance();
        for (Map.Entry<String, String> e : before.entrySet()) {
            String url = "https://" + e.getKey();
            try {
                Map<String, String> original = parse(e.getValue());
                Map<String, String> current = parse(cm.getCookie(url));
                for (String name : current.keySet()) {
                    if (!original.containsKey(name)) {
                        cm.setCookie(url, name + "=; Max-Age=0; path=/");
                        cm.setCookie(url, name + "=; Max-Age=0; path=/; domain=." + e.getKey());
                    }
                }
                for (Map.Entry<String, String> o : original.entrySet()) {
                    cm.setCookie(url, o.getKey() + "=" + o.getValue() + "; path=/");
                }
            } catch (Exception ignored) {}
        }
        try { cm.flush(); } catch (Exception ignored) {}
        before.clear();
    }

    private static Map<String, String> parse(String header) {
        Map<String, String> out = new HashMap<>();
        if (header == null || header.isEmpty()) return out;
        for (String part : header.split(";")) {
            String p = part.trim();
            int eq = p.indexOf('=');
            if (eq > 0) out.put(p.substring(0, eq), p.substring(eq + 1));
        }
        return out;
    }

    public Set<String> hosts() { return new HashSet<>(before.keySet()); }
}
