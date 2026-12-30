package app.clearway.shield.core;

/**
 * The DNS and IPv4/UDP parsing the VPN mode needs, kept free of Android types so it can be tested
 * with plain JUnit. Only what we depend on is understood: IPv4 with no options, UDP, and a DNS
 * header with exactly one question — anything else is handed to the upstream resolver untouched.
 */
public final class DnsCodec {
    public static final int TYPE_A = 1;
    public static final int TYPE_AAAA = 28;
    private static final int MAX_PACKET = 2048;

    private DnsCodec() {}

    /**
     * True when the packet is UDP traffic addressed to {@code ip}:{@code port} — the only thing this
     * tunnel should ever answer. Fragments are refused: a partial datagram is not a DNS message, and
     * guessing which one it belonged to is how a filter starts breaking unrelated traffic.
     */
    public static boolean isUdpTo(byte[] pkt, int len, String ip, int port) {
        if (pkt == null || len < 28) return false;
        int ihl = (pkt[0] & 0x0f) * 4;
        if ((pkt[0] >>> 4) != 4 || ihl < 20 || len < ihl + 8) return false;
        if ((pkt[9] & 0xff) != 17) return false;                            // UDP only
        if (((pkt[6] & 0x1f) != 0) || (pkt[7] & 0xff) != 0) return false;    // no fragments
        String dst = (pkt[16] & 0xff) + "." + (pkt[17] & 0xff) + "."
                + (pkt[18] & 0xff) + "." + (pkt[19] & 0xff);
        if (!dst.equals(ip)) return false;
        int dp = ((pkt[ihl + 2] & 0xff) << 8) | (pkt[ihl + 3] & 0xff);
        return dp == port;
    }

    /**
     * True for UDP traffic on {@code port}. The tunnel only owns the virtual resolver's address, so
     * whatever arrives here on port 53 is ours to answer; matching on the destination address as well
     * would silently drop a client that queries the interface address instead of the nameserver one.
     */
    public static boolean isUdpPort(byte[] pkt, int len, int port) {
        if (pkt == null || len < 28) return false;
        int ihl = (pkt[0] & 0x0f) * 4;
        if ((pkt[0] >>> 4) != 4 || ihl < 20 || len < ihl + 8) return false;
        if ((pkt[9] & 0xff) != 17) return false;                            // UDP only
        if (((pkt[6] & 0x1f) != 0) || (pkt[7] & 0xff) != 0) return false;    // no fragments
        int dp = ((pkt[ihl + 2] & 0xff) << 8) | (pkt[ihl + 3] & 0xff);
        return dp == port;
    }

    /** @return the DNS message inside an IPv4/UDP packet, or null when it is not one. */
    public static byte[] dnsPayload(byte[] pkt, int len) {
        if (pkt == null || len < 28 || len > MAX_PACKET) return null;
        int ihl = (pkt[0] & 0x0f) * 4;
        if ((pkt[0] >>> 4) != 4 || ihl < 20 || len < ihl + 8) return null;
        if ((pkt[9] & 0xff) != 17) return null;                            // UDP only
        if (((pkt[6] & 0x1f) != 0) || (pkt[7] & 0xff) != 0) return null;    // no fragments
        int udpLen = ((pkt[ihl + 4] & 0xff) << 8) | (pkt[ihl + 5] & 0xff);
        int payload = udpLen - 8;
        if (payload < 12 || ihl + 8 + payload > len) return null;
        byte[] out = new byte[payload];
        System.arraycopy(pkt, ihl + 8, out, 0, payload);
        return out;
    }

    /** True for a query with one question and no response bit — replies are passed straight through. */
    public static boolean isQuery(byte[] dns, int len) {
        if (dns == null || len < 12) return false;
        int flags = ((dns[2] & 0xff) << 8) | (dns[3] & 0xff);
        if ((flags & 0x8000) != 0) return false;                            // QR
        int qd = ((dns[4] & 0xff) << 8) | (dns[5] & 0xff);
        int an = ((dns[6] & 0xff) << 8) | (dns[7] & 0xff);
        return qd == 1 && an == 0;
    }

    /** @return the end of the question section, or -1 when the name is malformed. */
    private static int questionEnd(byte[] dns, int len) {
        int p = 12;
        int jumps = 0;
        while (p < len) {
            int l = dns[p] & 0xff;
            if (l == 0) return p + 5;                                        // root label + qtype + qclass
            if (l > 63 || (l & 0xc0) != 0) return -1;                        // no compression in queries
            p += 1 + l;
            if (++jumps > 128) return -1;
        }
        return -1;
    }

    /** @return the queried name in lower case, or null when it cannot be read. */
    public static String queryName(byte[] dns, int len) {
        if (dns == null || len < 17) return null;
        StringBuilder sb = new StringBuilder();
        int p = 12;
        int jumps = 0;
        while (p < len) {
            int l = dns[p] & 0xff;
            if (l == 0) break;
            if (l > 63 || (l & 0xc0) != 0 || p + 1 + l > len) return null;
            if (sb.length() > 0) sb.append('.');
            for (int i = 1; i <= l; i++) {
                char c = (char) (dns[p + i] & 0xff);
                sb.append(c >= 'A' && c <= 'Z' ? (char) (c + 32) : c);
            }
            p += 1 + l;
            if (++jumps > 128) return null;
        }
        String name = sb.toString();
        return name.length() < 4 ? null : name;
    }

    public static int queryType(byte[] dns, int len) {
        int end = questionEnd(dns, len);
        if (end < 0 || end < 14) return 0;
        int p = end - 4;                                                     // qtype sits before qclass
        if (p < 0 || p + 1 >= len) return 0;
        return ((dns[p] & 0xff) << 8) | (dns[p + 1] & 0xff);
    }

    /**
     * A reply for a blocked name: the header is copied so the id and flags line up, the question is
     * echoed verbatim, and RCODE says NXDOMAIN. Answering rather than dropping is what makes apps
     * fail fast instead of hanging until their own timeout.
     */
    public static byte[] nxdomain(byte[] dns, int len) {
        return reply(dns, len, 3);
    }

    /** NOERROR with no answer — for query types where inventing an NXDOMAIN would be wrong. */
    public static byte[] noErrorEmpty(byte[] dns, int len) {
        return reply(dns, len, 0);
    }

    private static byte[] reply(byte[] dns, int len, int rcode) {
        int end = questionEnd(dns, len);
        if (end < 0 || end > len) return null;
        byte[] out = new byte[end];
        System.arraycopy(dns, 0, out, 0, end);
        int flags = ((dns[2] & 0xff) << 8) | (dns[3] & 0xff);
        flags |= 0x8000;                       // QR
        flags &= 0xfff8;                       // clear RCODE
        flags |= (rcode & 0x0f);
        out[2] = (byte) (flags >>> 8);
        out[3] = (byte) flags;
        out[6] = 0; out[7] = 0;                // ANCOUNT
        out[8] = 0; out[9] = 0;                // NSCOUNT
        out[10] = 0; out[11] = 0;              // ARCOUNT
        return out;
    }

    /**
     * Wraps a DNS reply for the tunnel: addresses and ports are swapped from the original request,
     * lengths are fixed, the IPv4 checksum is recomputed and the UDP checksum is left zero, which
     * IPv4 allows and Android's tunnel accepts.
     */
    public static byte[] encapsulateReply(byte[] request, int reqLen, byte[] dnsReply) {
        if (request == null || dnsReply == null || reqLen < 28) return null;
        int ihl = (request[0] & 0x0f) * 4;
        if (ihl < 20) return null;
        int total = ihl + 8 + dnsReply.length;
        if (total > MAX_PACKET) return null;
        byte[] out = new byte[total];
        System.arraycopy(request, 0, out, 0, ihl);
        // swap addresses
        for (int i = 0; i < 4; i++) {
            byte src = request[12 + i];
            out[12 + i] = request[16 + i];
            out[16 + i] = src;
        }
        out[2] = (byte) (total >>> 8);
        out[3] = (byte) total;
        out[8] = (byte) Math.max(1, (request[8] & 0xff) - 1);   // ttl, decremented like a hop
        out[10] = 0;
        out[11] = 0;            // the field must read zero while its own checksum is computed
        int hdrCsum = checksum(out, 0, ihl);
        out[10] = (byte) (hdrCsum >>> 8);
        out[11] = (byte) hdrCsum;
        // UDP header
        int u = ihl;
        out[u + 0] = request[u + 2]; out[u + 1] = request[u + 3];   // our dst port becomes src
        out[u + 2] = request[u + 0]; out[u + 3] = request[u + 1];
        int ulen = 8 + dnsReply.length;
        out[u + 4] = (byte) (ulen >>> 8);
        out[u + 5] = (byte) ulen;
        out[u + 6] = 0; out[u + 7] = 0;                               // checksum: not computed
        System.arraycopy(dnsReply, 0, out, u + 8, dnsReply.length);
        return out;
    }

    /** One's-complement sum, as the IPv4 header checksum needs it. */
    public static int checksum(byte[] data, int off, int len) {
        long sum = 0;
        int i = off;
        for (; i + 1 < off + len; i += 2) sum += ((data[i] & 0xff) << 8) | (data[i + 1] & 0xff);
        if (i < off + len) sum += (data[i] & 0xff) << 8;
        while ((sum >>> 16) != 0) sum = (sum & 0xffff) + (sum >>> 16);
        return (int) (~sum & 0xffff);
    }
}
