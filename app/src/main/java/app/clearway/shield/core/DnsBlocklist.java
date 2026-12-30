package app.clearway.shield.core;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The hostnames the DNS layer refuses, plus the exceptions the user added.
 *
 * <p>Entries are <em>registrable roots</em> ("doubleclick.net"), never paths. A lookup is blocked
 * when the name itself is on the list or any of its parents is — that is the whole of AdGuard's
 * {@code ||domain^} syntax translated to the resolver. Deliberately no wildcards and no path
 * matching: one malformed pattern here would black-hole a legitimate site for every app on the
 * phone, which is a much worse failure than missing an ad.
 *
 * <p>The file format is one hostname per line; blank lines and {@code #} comments are skipped.
 * <p>Reading a list file is strict. The user-facing exception field is forgiving: {@code ||host^},
 * {@code @@||host^} and full URLs are reduced to the hostname by {@link #stripRule} before they are
 * validated, because that box is where people paste rules copied from elsewhere. Rejected lines are
 * counted in {@link #rejectedLines()} and ignored — never guessed at.
 *
 * <p>Compare {@link FilterEngine}, which handles the browser-level rules where paths and options
 * do matter.
 */
public final class DnsBlocklist {

    private static final int MAX_LINE = 256;

    /**
     * Both sets are swapped wholesale rather than mutated: the VPN resolver thread reads
     * {@link #isBlocked} for every query while the UI thread can edit exceptions, and a volatile
     * snapshot is safe there where adding to a HashSet mid-read is not.
     */
    private volatile Set<String> blocked = Collections.emptySet();
    private volatile Set<String> allowlist = Collections.emptySet();
    private volatile int rejected;

    /** Domains that are refused. */
    public int size() {
        return blocked.size();
    }

    /** Domains the user removed from the list; these always resolve. */
    public List<String> allowlist() {
        List<String> out = new ArrayList<>();
        for (String key : allowlist) out.add(key.toLowerCase(Locale.US));
        Collections.sort(out);
        return out;
    }

    /** How many listed domains the user's exceptions currently cancel out. */
    public int blockedAllowed() {
        int n = 0;
        for (String d : blocked) {
            if (excepted(d)) n++;
        }
        return n;
    }

    public int rejectedLines() {
        return rejected;
    }

    public boolean isEmpty() {
        return blocked.isEmpty();
    }

    /** Read a list file, replacing whatever was loaded before. */
    public synchronized void load(InputStream in) throws IOException {
        Set<String> next = new HashSet<>();
        int bad = 0;
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String line;
        while ((line = r.readLine()) != null) {
            if (line.length() > MAX_LINE) {
                bad++;
                continue;
            }
            String s = line.trim();
            if (s.isEmpty() || s.charAt(0) == '#') continue;
            // Strict on purpose: a rule file holds one hostname per line. "||host^path" style
            // lines are refused rather than reduced to their host, because dropping the path part
            // would turn a scoped rule into a device-wide block.
            String k = normalize(s);
            if (k == null) {
                bad++;
                continue;
            }
            if (excepted(k.toUpperCase(Locale.US))) continue;
            next.add(k.toUpperCase(Locale.US));
        }
        blocked = Collections.unmodifiableSet(next);
        rejected = bad;
    }

    public synchronized void load(String text) throws IOException {
        load(new ByteArrayInputStream((text == null ? "" : text).getBytes(StandardCharsets.UTF_8)));
    }

    /** Load a list and apply the user's exceptions. */
    public static DnsBlocklist of(String text) throws IOException {
        DnsBlocklist b = new DnsBlocklist();
        b.load(text);
        return b;
    }

    /** Replace the user's exception list. Sorted, de-duplicated, junk dropped. */
    public synchronized void allow(List<String> domains) {
        Set<String> next = new HashSet<>();
        if (domains != null) {
            for (String d : domains) {
                String k = normalize(stripRule(d));
                if (k != null) next.add(k.toUpperCase(Locale.US));
            }
        }
        allowlist = next;
    }

    /** Reduce ad-block rule syntax to the hostname it names. Returns "" for nothing, never null. */
    public static String stripRule(String s) {
        if (s == null) return "";
        String v = s.trim();
        if (v.startsWith("@@")) v = v.substring(2);            // exception marker
        if (v.startsWith("||")) v = v.substring(2);            // "this domain and its subdomains"
        int scheme = v.indexOf("://");
        if (scheme >= 0) v = v.substring(scheme + 3);         // drop the scheme before the port cut
        int at = v.indexOf('@');
        if (at >= 0) v = v.substring(at + 1);                  // drop userinfo
        int cut = v.indexOf('^');                              // rule option separator
        if (cut >= 0) v = v.substring(0, cut);
        int slash = v.indexOf('/');
        if (slash >= 0) v = v.substring(0, slash);
        int colon = v.indexOf(':');
        if (colon >= 0) v = v.substring(0, colon);             // drop :port
        return v.trim();
    }

    /**
     * @return the canonical lower-case hostname, or {@code null} when the input cannot be a DNS
     *     name. URLs, IPv4/IPv6 literals, wildcards, underscores and labels over 63 characters are
     *     all refused — a typo in this list would black-hole a real service device-wide.
     */
    public static String normalize(String host) {
        if (host == null) return null;
        String v = host.trim().toLowerCase(Locale.US);
        if (v.isEmpty() || v.indexOf('*') >= 0 || v.indexOf('/') >= 0 || v.indexOf('@') >= 0
                || v.indexOf(' ') >= 0 || v.indexOf('=') >= 0 || v.indexOf(':') >= 0
                || v.indexOf('_') >= 0 || v.indexOf('|') >= 0 || v.indexOf('^') >= 0) {
            return null;
        }
        while (v.endsWith(".")) v = v.substring(0, v.length() - 1);
        while (v.startsWith(".")) v = v.substring(1);
        if (v.length() < 4 || v.length() > 253 || v.indexOf('.') < 0) return null;
        int start = 0;
        for (int i = 0; i <= v.length(); i++) {
            if (i != v.length() && v.charAt(i) != '.') continue;
            int len = i - start;
            if (len < 1 || len > 63) return null;
            for (int j = start; j < i; j++) {
                char ch = v.charAt(j);
                boolean ok = (ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9') || ch == '-';
                if (!ok) return null;
            }
            if (v.charAt(start) == '-' || v.charAt(i - 1) == '-') return null;
            start = i + 1;
        }
        String tld = v.substring(v.lastIndexOf('.') + 1);
        if (tld.length() < 2 || !allLetters(tld)) return null;
        if (allDigits(v.substring(0, v.lastIndexOf('.')))) return null;   // an IPv4 literal
        return v;
    }

    private static boolean allLetters(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) < 'a' || s.charAt(i) > 'z') return false;
        }
        return true;
    }

    private static boolean allDigits(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) < '0' || s.charAt(i) > '9') return false;
        }
        return true;
    }

    /**
     * True when {@code host} equals a listed domain or sits under one — walking up the parent chain,
     * so "cdn.ads.example.com" is covered by "ads.example.com" and by "example.com", while a name
     * that merely ends with the same letters ("notexample.com") is not. The user's exceptions are
     * consulted at the same levels and win, so unblocking a domain covers its subdomains too.
     */
    public boolean isBlocked(String host) {
        String k = normalize(host);
        if (k == null) return false;
        Set<String> allowed = allowlist;
        Set<String> listed = blocked;
        if (listed.isEmpty()) return false;
        String key = k.toUpperCase(Locale.US);
        for (int from = 0; ; ) {
            String seg = key.substring(from);
            if (allowed.contains(seg)) return false;
            if (listed.contains(seg)) return true;
            int next = key.indexOf('.', from);
            if (next < 0) return false;
            from = next + 1;
        }
    }

    /** True when the user put this name, or one of its parents, on the "never blocked" list. */
    public boolean allowed(String host) {
        String k = normalize(host);
        return k != null && !allowlist.isEmpty() && excepted(k.toUpperCase(Locale.US));
    }

    private boolean excepted(String key) {
        Set<String> allowed = allowlist;
        for (int from = 0; ; ) {
            if (allowed.contains(key.substring(from))) return true;
            int next = key.indexOf('.', from);
            if (next < 0) return false;
            from = next + 1;
        }
    }

    /**
     * Add a single domain to the block list. Any exception for the same name is dropped: the most
     * recent user action is the one that counts, otherwise a domain tapped by mistake on the
     * "Never blocked" row could never be blocked again.
     */
    public synchronized boolean block(String host) {
        String k = normalize(host);
        if (k == null) return false;
        String key = k.toUpperCase(Locale.US);
        if (allowlist.contains(key)) {
            Set<String> a = new HashSet<>(allowlist);
            a.remove(key);
            allowlist = Collections.unmodifiableSet(a);
        }
        Set<String> b = new HashSet<>(blocked);
        boolean added = b.add(key);
        blocked = Collections.unmodifiableSet(b);
        return added;
    }

    /** Take a domain out of the block list and remember it as an exception. */
    public synchronized boolean unblock(String host) {
        String k = normalize(host);
        if (k == null) return false;
        String key = k.toUpperCase(Locale.US);
        if (!allowlist.contains(key)) {
            Set<String> a = new HashSet<>(allowlist);
            a.add(key);
            allowlist = Collections.unmodifiableSet(a);
        }
        Set<String> b = new HashSet<>(blocked);
        boolean removed = b.remove(key);
        blocked = Collections.unmodifiableSet(b);
        return removed;
    }
}
