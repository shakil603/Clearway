package app.clearway.shield.data;

import java.net.URI;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Search engine registry. Public endpoints were reachability-checked at build time;
 * volunteer metasearch instances still rate-limit or go offline, so the UI offers a
 * Test action, per-engine instance overrides and a fully custom URL template.
 *
 * "Open source" refers to the engine software, not necessarily the upstream search
 * indexes it queries. Proprietary privacy engines are listed separately and labelled.
 */
public final class SearchEngines {

    public static final String CAT_OPEN = "Open source";
    public static final String CAT_PRIVACY = "Privacy focused";
    public static final String CAT_MAINSTREAM = "Mainstream";
    public static final String CAT_CUSTOM = "Custom";

    public static final class Engine {
        public final String id, name, category, licence, note;
        /** %s is replaced with the URL-encoded query. */
        public final String queryUrl;
        public final String suggestUrl;
        public final boolean selfHostable;

        Engine(String id, String name, String category, String licence, String note,
               String queryUrl, String suggestUrl, boolean selfHostable) {
            this.id = id; this.name = name; this.category = category; this.licence = licence;
            this.note = note; this.queryUrl = queryUrl; this.suggestUrl = suggestUrl;
            this.selfHostable = selfHostable;
        }

        public String search(String query) {
            return queryUrl.replace("%s", encode(query));
        }

        public String suggest(String query) {
            return suggestUrl == null ? null : suggestUrl.replace("%s", encode(query));
        }

        public String host() {
            try {
                String h = URI.create(queryUrl.replace("%s", "x")).getHost();
                return h == null ? "" : h;
            } catch (Exception e) { return ""; }
        }
    }

    private static final List<Engine> ENGINES = new ArrayList<>();

    private static void add(String id, String name, String cat, String licence, String note,
                            String query, String suggest, boolean selfHost) {
        ENGINES.add(new Engine(id, name, cat, licence, note, query, suggest, selfHost));
    }

    static {
        // ---------------- Open source: public instances ----------------
        add("searxng_be", "SearXNG · searx.be", CAT_OPEN, "AGPL-3.0",
                "Metasearch across many engines. Public instance; may rate-limit.",
                "https://searx.be/search?q=%s", null, true);
        add("searxng_baresearch", "SearXNG · baresearch.org", CAT_OPEN, "AGPL-3.0",
                "Alternative public SearXNG instance.",
                "https://baresearch.org/search?q=%s", null, true);
        add("searxng_inetol", "SearXNG · search.inetol.net", CAT_OPEN, "AGPL-3.0",
                "Public SearXNG instance.",
                "https://search.inetol.net/search?q=%s", null, true);
        add("searxng_privau", "SearXNG · priv.au", CAT_OPEN, "AGPL-3.0",
                "Australian instance. Frequently rate-limited.",
                "https://priv.au/search?q=%s", null, true);
        add("searxng_paulgo", "SearXNG · paulgo.io", CAT_OPEN, "AGPL-3.0",
                "Long-running public instance. Frequently rate-limited.",
                "https://paulgo.io/search?q=%s", null, true);
        add("metager", "MetaGer", CAT_OPEN, "AGPL-3.0",
                "German non-profit metasearch. Some features need a free token.",
                "https://metager.org/meta/meta.ger3?eingabe=%s", null, true);
        add("marginalia", "Marginalia Search", CAT_OPEN, "AGPL-3.0",
                "Independent index favouring small, non-commercial sites.",
                "https://marginalia-search.com/search?query=%s", null, true);
        add("mwmbl", "Mwmbl", CAT_OPEN, "AGPL-3.0",
                "Non-profit, community-curated index. Smaller results set.",
                "https://mwmbl.org/?q=%s", null, true);
        add("wiby", "Wiby", CAT_OPEN, "GPL-2.0",
                "Classic, lightweight hand-picked pages. Very small index.",
                "https://wiby.me/?q=%s", null, true);
        add("4get", "4get", CAT_OPEN, "AGPL-3.0-only",
                "Metasearch that strips tracking parameters.",
                "https://4get.ca/web?s=%s", null, true);

        // ---------------- Open source: self-hosted templates ----------------
        add("librey", "LibreY (self-hosted)", CAT_OPEN, "AGPL-3.0",
                "Set your own instance URL. No default public server.",
                "http://localhost:8080/search.php?q=%s", null, true);
        add("whoogle", "Whoogle (self-hosted)", CAT_OPEN, "MIT",
                "Google results without tracking. Upstream is archived; set your own instance.",
                "http://localhost:5000/search?q=%s", null, true);
        add("yacy", "YaCy (self-hosted)", CAT_OPEN, "GPL-2.0-or-later",
                "Peer-to-peer index. Runs on your own machine or network.",
                "http://localhost:8090/yacysearch.html?query=%s", null, true);
        add("araa", "Araa (self-hosted)", CAT_OPEN, "AGPL-3.0",
                "Privacy-respecting metasearch. Set your own instance URL.",
                "http://localhost:8000/search?q=%s", null, true);
        add("librex", "LibreX (self-hosted)", CAT_OPEN, "AGPL-3.0",
                "Legacy metasearch; upstream development is limited. Set your own instance.",
                "http://localhost:8080/search.php?q=%s", null, true);
        add("stract", "Stract (self-hosted)", CAT_OPEN, "AGPL-3.0",
                "Independent search engine. Public service is offline; upstream archived.",
                "http://localhost:3000/search?q=%s", null, true);
        add("degoog", "degoog (self-hosted)", CAT_OPEN, "AGPL-3.0",
                "Search aggregator with plugins. Set your own instance URL.",
                "http://localhost:4444/search?q=%s", null, true);

        // ---------------- Privacy focused (not open source) ----------------
        add("duckduckgo", "DuckDuckGo", CAT_PRIVACY, "Proprietary",
                "Private search. Some open-source components.",
                "https://duckduckgo.com/?q=%s", "https://duckduckgo.com/ac/?q=%s&type=list", false);
        add("ddg_lite", "DuckDuckGo Lite", CAT_PRIVACY, "Proprietary",
                "Text-only, very light. Good on slow connections.",
                "https://lite.duckduckgo.com/lite/?q=%s", null, false);
        add("brave", "Brave Search", CAT_PRIVACY, "Proprietary",
                "Independent index, no Google/Bing backend.",
                "https://search.brave.com/search?q=%s", null, false);
        add("startpage", "Startpage", CAT_PRIVACY, "Proprietary",
                "Google results served privately.",
                "https://www.startpage.com/sp/search?query=%s", null, false);
        add("mojeek", "Mojeek", CAT_PRIVACY, "Proprietary",
                "Independent UK index. May block automated clients.",
                "https://www.mojeek.com/search?q=%s", null, false);
        add("qwant", "Qwant", CAT_PRIVACY, "Proprietary",
                "European private search.",
                "https://www.qwant.com/?q=%s", null, false);

        // ---------------- Mainstream ----------------
        add("google", "Google", CAT_MAINSTREAM, "Proprietary",
                "Largest index.",
                "https://www.google.com/search?q=%s",
                "https://suggestqueries.google.com/complete/search?client=firefox&q=%s", false);
        add("bing", "Bing", CAT_MAINSTREAM, "Proprietary",
                "Microsoft search.",
                "https://www.bing.com/search?q=%s", "https://api.bing.com/osjson.aspx?query=%s", false);
        add("wikipedia", "Wikipedia", CAT_MAINSTREAM, "CC BY-SA",
                "Encyclopaedia search only.",
                "https://en.wikipedia.org/w/index.php?search=%s", null, false);
    }

    private SearchEngines() {}

    public static List<Engine> all() { return new ArrayList<>(ENGINES); }

    public static List<Engine> byCategory(String category) {
        List<Engine> out = new ArrayList<>();
        for (Engine e : ENGINES) if (e.category.equals(category)) out.add(e);
        return out;
    }

    public static List<String> categories() {
        List<String> out = new ArrayList<>();
        out.add(CAT_OPEN); out.add(CAT_PRIVACY); out.add(CAT_MAINSTREAM);
        return out;
    }

    public static Engine byId(String id) {
        if (id != null) for (Engine e : ENGINES) if (e.id.equals(id)) return e;
        return null;
    }

    /** Fallback used when a stored id no longer exists. */
    public static Engine fallback() { return byId("duckduckgo"); }

    /**
     * Normalises a user template. Returns null when it is not a usable http(s) URL.
     * Accepts a bare host and appends ?q=%s when no placeholder is present.
     */
    public static String normalizeTemplate(String template) {
        String t = template == null ? "" : template.trim();
        if (t.isEmpty()) return null;
        if (!t.contains("%s")) t = t + (t.contains("?") ? "&q=%s" : "?q=%s");
        String lower = t.toLowerCase(Locale.ROOT);
        if (lower.contains("://")) {
            if (!lower.startsWith("http://") && !lower.startsWith("https://")) return null;
        } else if (lower.contains(":")) {
            // javascript:, data:, etc.
            return null;
        } else {
            t = "https://" + t;
        }
        try {
            // %s is not a valid URI escape; validate with a concrete placeholder.
            URI u = URI.create(t.replace("%s", "x"));
            String scheme = u.getScheme();
            if (scheme == null || u.getHost() == null || u.getHost().isEmpty()) return null;
            if (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https")) return null;
            return t;
        } catch (Exception e) { return null; }
    }

    public static boolean isValidTemplate(String template) {
        return normalizeTemplate(template) != null;
    }

    /** Builds a custom engine from a user template. Invalid templates fall back safely. */
    public static Engine custom(String name, String template, String suggestTemplate) {
        String t = normalizeTemplate(template);
        if (t == null) return fallback();
        String s = suggestTemplate == null ? null : normalizeTemplate(suggestTemplate);
        return new Engine("custom", name == null || name.trim().isEmpty() ? "Custom" : name.trim(),
                CAT_CUSTOM, "User defined", "Your own search endpoint.", t, s, true);
    }

    private static String encode(String q) {
        try {
            return URLEncoder.encode(q == null ? "" : q, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return ""; // UTF-8 is guaranteed on Android
        }
    }
}
