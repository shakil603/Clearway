package app.clearway.shield.vpn;

import app.clearway.shield.core.DnsBlocklist;
import app.clearway.shield.core.DnsCodec;

/**
 * The decisions the DNS service makes, kept apart from the Android tunnel so they can be tested.
 * Nothing here starts or stops anything by itself: the mode begins when the user turns it on in
 * Settings and Android accepts the VPN request, and it stops the moment they switch it off.
 */
public final class DnsPolicy {
    public static final String DEFAULT_UPSTREAM = "1.1.1.1";
    public static final int UPSTREAM_PORT = 53;
    /** Address given to the tunnel; the DNS server below is what apps are told to ask. */
    public static final String TUNNEL_ADDRESS = "10.111.222.1";
    public static final int TUNNEL_PREFIX = 32;
    public static final String TUNNEL_DNS = "10.111.222.2";
    /** How many upstream lookups may be in flight before extra queries are dropped, not queued. */
    public static final int MAX_RELAYS = 32;
    public static final int RELAY_TIMEOUT_MS = 4000;
    /** The tunnel interface is 1500 bytes; a DNS message larger than this cannot be written back. */
    public static final int RELAY_MAX_REPLY = 1472;
    public static final int NOTIFY_INTERVAL_MS = 2000;

    private DnsPolicy() {}

    public static boolean shouldStart(boolean enabled, boolean alreadyRunning) {
        return enabled && !alreadyRunning;
    }

    /**
     * @return a reply to send back for a blocked name, or null to forward the query upstream.
     * A and AAAA get NXDOMAIN so callers fail fast; other types get an empty NOERROR answer, which
     * is the honest "no record" for a name we are refusing to resolve rather than inventing a
     * hard error for a query type that is not about reaching the host.
     */
    public static byte[] answerFor(DnsBlocklist list, byte[] dns, int len) {
        if (list == null || list.isEmpty() || dns == null) return null;
        String name = DnsCodec.queryName(dns, len);
        if (name == null || !list.isBlocked(name)) return null;
        int type = DnsCodec.queryType(dns, len);
        if (type == DnsCodec.TYPE_A || type == DnsCodec.TYPE_AAAA) return DnsCodec.nxdomain(dns, len);
        return DnsCodec.noErrorEmpty(dns, len);
    }

    /**
     * Only a bare IPv4 address or hostname is accepted, so a typo or a pasted URL cannot quietly
     * turn the "upstream resolver" setting into something else. Anything invalid falls back to
     * the default rather than being stored.
     */
    public static String normalizeUpstream(String raw) {
        if (raw == null) return DEFAULT_UPSTREAM;
        String s = raw.trim();
        if (s.isEmpty()) return DEFAULT_UPSTREAM;
        if (s.startsWith("[") && s.endsWith("]")) s = s.substring(1, s.length() - 1);
        if (s.indexOf('/') >= 0 || s.indexOf(' ') >= 0 || s.indexOf('@') >= 0 || s.indexOf(':') >= 0) {
            return DEFAULT_UPSTREAM;                                  // no port, scheme or userinfo
        }
        if (isIpv4(s)) return s;
        String host = DnsBlocklist.normalize(s);        // null means "not a hostname"
        return host == null ? DEFAULT_UPSTREAM : host;
    }

    /**
     * The exact bytes that must go to the upstream resolver: <em>the DNS message</em>, never the
     * packet that came out of the tunnel. Sending the tunnel packet instead wraps a second IPv4/UDP
     * header around the query, every resolver answers "format error", and the device then looks
     * offline for anything that is not on the blocklist — which is how 1.4.0 broke browsing.
     *
     * @return the query to forward, or null when the packet is not a query we may repeat.
     */
    public static byte[] forwardPayload(byte[] tunPacket, int len) {
        if (tunPacket == null || len < 12) return null;
        byte[] dns = DnsCodec.dnsPayload(tunPacket, len);
        if (dns == null || dns.length < 12) return null;
        if ((dns[2] & 0x80) != 0) return null;      // QR set: a reply, never forward a reply
        return dns;
    }

    public static boolean isIpv4(String s) {
        if (s == null || s.isEmpty()) return false;
        String[] parts = s.split("\\.");
        if (parts.length != 4) return false;
        for (String p : parts) {
            if (p.isEmpty() || p.length() > 3) return false;
            for (int i = 0; i < p.length(); i++) if (p.charAt(i) < '0' || p.charAt(i) > '9') return false;
            if (Integer.parseInt(p) > 255) return false;
        }
        return true;
    }

    /** Text for the status line; the numbers are what tells the user the mode is really working. */
    public static String statusLine(boolean running, long queries, long blocked, int domains) {
        if (!running) return domains > 0
                ? "Off — " + domains + " ad and tracker domains are ready to block"
                : "Off";
        return blocked + " of " + queries + " lookups blocked, " + domains + " domains loaded";
    }
}
