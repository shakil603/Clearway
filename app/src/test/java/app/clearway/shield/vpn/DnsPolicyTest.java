package app.clearway.shield.vpn;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import app.clearway.shield.core.DnsBlocklist;
import app.clearway.shield.core.DnsCodec;

import static org.junit.Assert.*;

/** The decisions behind the DNS tunnel: nothing starts on its own, and the resolver cannot be hijacked. */
public class DnsPolicyTest {

    private static byte[] query(String name, int type) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[]{0, 0, 0x01, 0, 0, 1, 0, 0, 0, 0, 0, 0}, 0, 12);
        for (String label : name.split("\\.")) {
            out.write((byte) label.length());
            for (byte b : label.getBytes(StandardCharsets.US_ASCII)) out.write(b);
        }
        out.write(0);
        out.write((type >> 8) & 0xff); out.write(type & 0xff);
        out.write(0); out.write(1);
        return out.toByteArray();
    }

    private static DnsBlocklist list(String... domains) throws Exception {
        DnsBlocklist b = new DnsBlocklist();
        b.load(new ByteArrayInputStream(String.join("\n", domains).getBytes(StandardCharsets.UTF_8)));
        return b;
    }

    @Test public void itNeverStartsItself() {
        assertFalse(DnsPolicy.shouldStart(false, false));
        assertFalse("already up", DnsPolicy.shouldStart(true, true));
        assertTrue("only when the user switched it on", DnsPolicy.shouldStart(true, false));
    }

    @Test public void blockedNamesGetANxdomainAndEverythingElseIsForwarded() throws Exception {
        DnsBlocklist bl = list("ads.test");
        byte[] a = query("x.ads.test", DnsCodec.TYPE_A);
        byte[] r = DnsPolicy.answerFor(bl, a, a.length);
        assertNotNull("a subdomain of a blocked domain is blocked too", r);
        assertEquals("NXDOMAIN", 3, r[3] & 0x0f);
        byte[] aaaa = query("ads.test", DnsCodec.TYPE_AAAA);
        assertEquals(3, DnsPolicy.answerFor(bl, aaaa, aaaa.length)[3] & 0x0f);
        byte[] mx = query("ads.test", 15);
        assertEquals("other types get an empty answer, not a hard error",
                0, DnsPolicy.answerFor(bl, mx, mx.length)[3] & 0x0f);
        assertNull("not on the list", DnsPolicy.answerFor(bl, query("shop.test", 1), query("shop.test", 1).length));
        assertNull("empty list blocks nothing", DnsPolicy.answerFor(new DnsBlocklist(), a, a.length));
        assertNull("no list at all", DnsPolicy.answerFor(null, a, a.length));
        assertNull("unreadable query", DnsPolicy.answerFor(bl, new byte[]{1, 2, 3}, 3));
    }

    @Test public void theUpstreamSettingAcceptsOnlyAPlainResolverAddress() {
        assertEquals("1.1.1.1", DnsPolicy.normalizeUpstream("  1.1.1.1  "));
        assertEquals("9.9.9.9", DnsPolicy.normalizeUpstream("9.9.9.9"));
        assertEquals("dns.quad9.net", DnsPolicy.normalizeUpstream("dns.quad9.net"));
        assertEquals(DnsPolicy.DEFAULT_UPSTREAM, DnsPolicy.normalizeUpstream("1.1.1.1:5353"));
        assertEquals(DnsPolicy.DEFAULT_UPSTREAM, DnsPolicy.normalizeUpstream("udp://1.1.1.1"));
        assertEquals(DnsPolicy.DEFAULT_UPSTREAM, DnsPolicy.normalizeUpstream("1.1.1.1/24"));
        assertEquals(DnsPolicy.DEFAULT_UPSTREAM, DnsPolicy.normalizeUpstream(""));
        assertEquals(DnsPolicy.DEFAULT_UPSTREAM, DnsPolicy.normalizeUpstream(null));
        assertEquals(DnsPolicy.DEFAULT_UPSTREAM, DnsPolicy.normalizeUpstream("999.1.1.1"));
        assertEquals(DnsPolicy.DEFAULT_UPSTREAM, DnsPolicy.normalizeUpstream("1.1.1.1 ; rm"));
        assertEquals("IPv6 resolvers are not routed by this tunnel, so they are refused",
                DnsPolicy.DEFAULT_UPSTREAM, DnsPolicy.normalizeUpstream("[2001:4860:4860::8888]"));
        assertEquals(DnsPolicy.DEFAULT_UPSTREAM, DnsPolicy.normalizeUpstream("2001:4860:4860::8888"));
    }

    @Test public void ipv4DetectionIsStrict() {
        assertTrue(DnsPolicy.isIpv4("8.8.8.8"));
        assertTrue(DnsPolicy.isIpv4("1.1.1.1"));
        assertFalse(DnsPolicy.isIpv4("1.1.1"));
        assertFalse(DnsPolicy.isIpv4("1.1.1.256"));
        assertFalse(DnsPolicy.isIpv4("1.1.1.1.1"));
        assertFalse(DnsPolicy.isIpv4("a.b.c.d"));
        assertFalse(DnsPolicy.isIpv4("01.1.1.1x"));
        assertFalse(DnsPolicy.isIpv4(""));
    }

    /**
     * The defect that made 1.4.0 look like "the VPN kills the internet": the forwarder handed the
     * tunnel packet (IPv4 + UDP headers and all) to the resolver socket instead of the DNS message,
     * so every name that was <em>not</em> blocked came back as a format error.
     */
    @Test public void forwardingSendsTheDnsMessageAndNotTheTunnelPacket() {
        byte[] dns = query("www.example.com", DnsCodec.TYPE_A);
        byte[] pkt = tunnelPacket(dns, "10.111.222.1", "10.111.222.2", 53);
        byte[] fwd = DnsPolicy.forwardPayload(pkt, pkt.length);
        assertNotNull(fwd);
        assertEquals("the DNS message only, 12 header bytes + question", dns.length, fwd.length);
        assertArrayEquals(fwd, dns);
        assertTrue("the forwarded bytes must not start with an IPv4 header", fwd[0] != pkt[0]);
        assertEquals("a DNS header begins with the transaction id, not 0x45",
                0, ((fwd[0] & 0xff) << 8 | (fwd[1] & 0xff)) & 0xff00);

        byte[] reply = query("www.example.com", DnsCodec.TYPE_A);
        reply[2] = (byte) 0x81;                                 // QR + authoritative
        byte[] replyPacket = tunnelPacket(reply, "10.111.222.2", "10.111.222.1", 41234);
        assertNull("a reply is never forwarded again",
                DnsPolicy.forwardPayload(replyPacket, replyPacket.length));
        assertNull(DnsPolicy.forwardPayload(null, 0));
        assertNull(DnsPolicy.forwardPayload(new byte[]{1, 2, 3}, 3));
        byte[] tcp = tunnelPacket(dns, "10.111.222.1", "10.111.222.2", 53);
        tcp[9] = 6;                                             // TCP, not UDP
        assertNull(DnsPolicy.forwardPayload(tcp, tcp.length));
    }

    private static byte[] tunnelPacket(byte[] dns, String src, String dst, int dport) {
        byte[] p = new byte[28 + dns.length];
        p[0] = 0x45;
        int total = 28 + dns.length;
        p[2] = (byte) (total >> 8); p[3] = (byte) total;
        p[8] = 64; p[9] = 17;
        String[] si = src.split("\\."); String[] di = dst.split("\\.");
        for (int i = 0; i < 4; i++) {
            p[12 + i] = (byte) Integer.parseInt(si[i]);
            p[16 + i] = (byte) Integer.parseInt(di[i]);
        }
        p[22] = (byte) (dport >> 8); p[23] = (byte) dport;
        int ul = 8 + dns.length;
        p[24] = (byte) (ul >> 8); p[25] = (byte) ul;
        System.arraycopy(dns, 0, p, 28, dns.length);
        return p;
    }

    @Test public void theTunnelIsDnsOnlyByConstruction() {
        assertEquals(53, DnsPolicy.UPSTREAM_PORT);
        assertTrue("a relayed reply must still fit the tunnel MTU",
                DnsPolicy.RELAY_MAX_REPLY > 512 && DnsPolicy.RELAY_MAX_REPLY <= 1472);
        assertTrue(DnsPolicy.NOTIFY_INTERVAL_MS >= 1000);
        assertTrue("the virtual resolver is an address", DnsPolicy.isIpv4(DnsPolicy.TUNNEL_DNS));
        assertEquals("a /32, so no traffic is swallowed", 32, DnsPolicy.TUNNEL_PREFIX);
        assertTrue(DnsPolicy.MAX_RELAYS > 0);
        assertTrue(DnsPolicy.RELAY_TIMEOUT_MS > 0 && DnsPolicy.RELAY_TIMEOUT_MS <= 10000);
    }

    @Test public void theStatusLineTellsTheTruth() {
        assertEquals("Off", DnsPolicy.statusLine(false, 0, 0, 0));
        assertEquals("Off — 90280 ad and tracker domains are ready to block",
                DnsPolicy.statusLine(false, 0, 0, 90280));
        assertEquals("12 of 34 lookups blocked, 90280 domains loaded",
                DnsPolicy.statusLine(true, 34, 12, 90280));
    }
}
