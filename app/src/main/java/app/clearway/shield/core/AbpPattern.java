package app.clearway.shield.core;

import java.util.Locale;
import java.util.regex.Pattern;

/** ABP/uBO/AdGuard basic-rule pattern matcher (||, |, *, ^, /regex/). */
public final class AbpPattern {
    private final String raw;
    private final boolean matchCase;
    private final boolean regexRule;
    private Pattern compiled;
    private final String hostAnchor;
    private final String lowerRaw;

    public AbpPattern(String raw, boolean matchCase, boolean regexRule) {
        this.raw = raw == null ? "" : raw;
        this.matchCase = matchCase;
        this.regexRule = regexRule;
        this.lowerRaw = this.raw.toLowerCase(Locale.ROOT);
        this.hostAnchor = parseHostAnchor(this.lowerRaw);
    }

    public String raw() { return raw; }
    public String hostAnchor() { return hostAnchor; }

    private static String parseHostAnchor(String p) {
        if (!p.startsWith("||")) return null;
        int end = 2;
        while (end < p.length()) {
            char c = p.charAt(end);
            if (c == '^' || c == '/' || c == '*' || c == '|' || c == '?') break;
            end++;
        }
        String h = p.substring(2, end);
        return h.isEmpty() || h.contains("*") ? null : h;
    }

    public boolean matches(String url) {
        if (url == null || raw.isEmpty()) return false;
        String target = matchCase ? url : url.toLowerCase(Locale.ROOT);
        if (regexRule) {
            String body = raw.length() >= 2 ? raw.substring(1, raw.length() - 1) : raw;
            try {
                if (compiled == null) compiled = Pattern.compile(body, matchCase ? 0 : Pattern.CASE_INSENSITIVE);
                return compiled.matcher(url).find();
            } catch (Exception e) { return false; }
        }
        if (hostAnchor != null) {
            String host = Urls.host(url);
            if (hostAnchor.endsWith(".")) {
                // AdGuard's `||domain.` idiom means "any TLD" (||adservice.google. covers
                // .com, .de, .in ...). A trailing dot is not a registrable domain, so the
                // normal suffix test would reject every one of these 319 rules.
                String bare = hostAnchor.substring(0, hostAnchor.length() - 1);
                if (!host.startsWith(hostAnchor) && !host.equals(bare)) return false;
            } else if (!Urls.hostMatches(host, hostAnchor)) {
                return false;
            }
        }
        if (compiled == null) compiled = Pattern.compile(toRegex(matchCase ? raw : lowerRaw), matchCase ? 0 : Pattern.CASE_INSENSITIVE);
        return compiled.matcher(target).find();
    }

    static String toRegex(String p) {
        StringBuilder sb = new StringBuilder();
        boolean startAnchor = false;
        int i = 0;
        if (p.startsWith("||")) { sb.append("^(?:[a-z][a-z0-9+.-]*://)?(?:[^/]*\\.)?"); i = 2; }
        else if (p.startsWith("|")) { sb.append('^'); i = 1; startAnchor = true; }
        boolean endAnchor = p.endsWith("|") && !p.endsWith("||");
        int end = endAnchor ? p.length() - 1 : p.length();
        for (; i < end; i++) {
            char c = p.charAt(i);
            if (c == '*') sb.append(".*");
            else if (c == '^') sb.append("(?:[^a-zA-Z0-9_%.\\-]|$)");
            else if ("\\.[]{}()+?-$".indexOf(c) >= 0) sb.append('\\').append(c);
            else sb.append(c);
        }
        if (endAnchor) sb.append('$');
        return sb.toString();
    }
}
