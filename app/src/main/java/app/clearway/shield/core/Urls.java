package app.clearway.shield.core;

import java.net.URI;
import java.util.Locale;

/** URL helpers. Parsing is defensive: malformed web input must never crash the browser. */
public final class Urls {
    private Urls() {}

    public static String host(String url) {
        if (url == null) return "";
        try {
            URI u = URI.create(url.trim());
            String h = u.getHost();
            return h == null ? "" : h.toLowerCase(Locale.ROOT);
        } catch (Exception e) {
            return "";
        }
    }

    public static String scheme(String url) {
        if (url == null) return "";
        int i = url.indexOf(':');
        return i <= 0 ? "" : url.substring(0, i).toLowerCase(Locale.ROOT);
    }

    public static boolean isWeb(String url) {
        String s = scheme(url);
        return s.equals("http") || s.equals("https");
    }

    public static boolean hostMatches(String host, String domain) {
        if (host == null || domain == null || host.isEmpty() || domain.isEmpty()) return false;
        host = host.toLowerCase(Locale.ROOT);
        domain = domain.toLowerCase(Locale.ROOT);
        return host.equals(domain) || host.endsWith("." + domain);
    }

    public static String registrableDomain(String host, PublicSuffixList psl) {
        if (host == null || host.isEmpty()) return "";
        host = host.toLowerCase(Locale.ROOT);
        if (host.matches("[0-9.]+") || host.contains(":")) return host;
        String[] parts = host.split("\\.");
        if (parts.length <= 2) return host;
        int publicLabels = psl == null ? 1 : psl.publicSuffixLabels(parts);
        int keep = Math.min(parts.length, publicLabels + 1);
        StringBuilder sb = new StringBuilder();
        for (int i = parts.length - keep; i < parts.length; i++) {
            if (sb.length() > 0) sb.append('.');
            sb.append(parts[i]);
        }
        return sb.toString();
    }

    /**
     * Schemes a page may legitimately navigate to itself. Handing these to another app
     * is what made a photo upload "open some other website".
     */
    public static boolean isInApp(String url) {
        String s = scheme(url);
        return s.equals("blob") || s.equals("about") || s.equals("javascript");
    }

    /**
     * Identity of a URL with scheme, "www.", trailing slash, fragment and tracking
     * parameters removed. Used so one visit to one site is never stored twice.
     */
    public static String key(String url) {
        if (url == null) return "";
        String u = url.trim();
        int sep = u.indexOf("://");
        if (sep > 0) u = u.substring(sep + 3);
        int hash = u.indexOf('#');
        if (hash >= 0) u = u.substring(0, hash);
        int slash = u.indexOf('/');
        String host = slash < 0 ? u : u.substring(0, slash);
        String rest = slash < 0 ? "" : u.substring(slash);
        host = host.toLowerCase(Locale.ROOT);
        int at = host.indexOf('@');
        if (at >= 0) host = host.substring(at + 1);
        if (host.startsWith("www.")) host = host.substring(4);
        int q = rest.indexOf('?');
        String path = q < 0 ? rest : rest.substring(0, q);
        String query = q < 0 ? "" : rest.substring(q + 1);
        StringBuilder keep = new StringBuilder();
        for (String part : query.split("&")) {
            if (part.isEmpty()) continue;
            String name = part.split("=")[0].toLowerCase(Locale.ROOT);
            if (name.startsWith("utm_") || name.equals("fbclid") || name.equals("gclid")
                    || name.equals("mc_cid") || name.equals("mc_eid") || name.equals("ref")) continue;
            if (keep.length() > 0) keep.append('&');
            keep.append(part);
        }
        while (path.endsWith("/")) path = path.substring(0, path.length() - 1);   // "/x/" and "/x" and "/" are one page
        String out = host + path;
        if (keep.length() > 0) out = out + "?" + keep;
        return out.toLowerCase(Locale.ROOT);
    }

    public static boolean sameSite(String a, String b, PublicSuffixList psl) {
        String da = registrableDomain(host(a), psl);
        String db = registrableDomain(host(b), psl);
        return !da.isEmpty() && da.equals(db);
    }
}
