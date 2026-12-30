package app.clearway.shield.core;

import org.junit.Test;

import java.io.ByteArrayOutputStream;

import static org.junit.Assert.*;

/** Byte-level tests for the DNS and IPv4/UDP work the VPN tunnel does. */
public class DnsCodecTest {

    private static byte[] query(String name, int type) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[]{0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0}, 0, 12);
        for (String label : name.split("\\.")) {
            out.write((byte) label.length());
            for (byte b : label.getBytes(java.nio.charset.StandardCharsets.US_ASCII)) out.write(b);
        }
        out.write(0);
        out.write((type >> 8) & 0xff); out.write(type & 0xff);
        out.write(0x00); out.write(0x01);                    // class IN
        return out.toByteArray();
    }

    private static int ipToInt(String ip) {
        int v = 0;
        for (String part : ip.split("\\.")) v = (v << 8) | Integer.parseInt(part);
        return v;
    }

    private static byte[] packet(byte[] dns, int proto, String src, String dst, int sport, int dport) {
        byte[] p = new byte[28 + dns.length];
        p[0] = 0x45;                                          // IPv4, 20-byte header
        int total = 28 + dns.length;
        p[2] = (byte) (total >> 8); p[3] = (byte) total;
        p[8] = 64;                                            // ttl
        p[9] = (byte) proto;
        int si = ipToInt(src), di = ipToInt(dst);
        p[12] = (byte) (si >>> 24); p[13] = (byte) (si >>> 16); p[14] = (byte) (si >>> 8); p[15] = (byte) si;
        p[16] = (byte) (di >>> 24); p[17] = (byte) (di >>> 16); p[18] = (byte) (di >>> 8); p[19] = (byte) di;
        int c = DnsCodec.checksum(p, 0, 20);
        p[10] = (byte) (c >>> 8); p[11] = (byte) c;
        p[20] = (byte) (sport >> 8); p[21] = (byte) sport;
        p[22] = (byte) (dport >> 8); p[23] = (byte) dport;
        int ul = 8 + dns.length;
        p[24] = (byte) (ul >> 8); p[25] = (byte) ul;
        System.arraycopy(dns, 0, p, 28, dns.length);
        return p;
    }

    private static int ip(byte[] p, int off) {
        return ((p[off] & 255) << 24) | ((p[off + 1] & 255) << 16) | ((p[off + 2] & 255) << 8) | (p[off + 3] & 255);
    }

    private static int port(byte[] p, int off) {
        return ((p[off] & 0xff) << 8) | (p[off + 1] & 0xff);
    }

    @Test public void readsTheDnsMessageOutOfAnIpv4UdpPacket() {
        byte[] dns = query("img.ads.test", DnsCodec.TYPE_A);
        byte[] pkt = packet(dns, 17, "10.111.222.1", "10.111.222.2", 41234, 53);
        byte[] got = DnsCodec.dnsPayload(pkt, pkt.length);
        assertNotNull(got);
        assertArrayEquals(dns, got);
    }

    @Test public void refusesAnythingItDoesNotUnderstand() {
        byte[] dns = query("a.test", 1);
        byte[] tcp = packet(dns, 6, "10.0.0.1", "10.0.0.2", 1, 2);
        assertNull("TCP on port 2 is not ours to answer", DnsCodec.dnsPayload(tcp, tcp.length));
        assertNull(DnsCodec.dnsPayload(new byte[]{1, 2, 3}, 3));
        assertNull(DnsCodec.dnsPayload(null, 0));
        byte[] shorty = new byte[30];
        shorty[0] = 0x45; shorty[9] = 17;
        assertNull("declared UDP length beyond the packet", DnsCodec.dnsPayload(shorty, shorty.length));
        byte[] v6 = new byte[40];
        v6[0] = 0x60;
        assertNull("IPv6 is left alone", DnsCodec.dnsPayload(v6, v6.length));
    }

    @Test public void onlyPacketsAddressedToTheVirtualResolverAreAnswered() {
        byte[] dns = query("img.ads.test", DnsCodec.TYPE_A);
        byte[] ours = packet(dns, 17, "10.111.222.1", "10.111.222.2", 41234, 53);
        assertTrue(DnsCodec.isUdpTo(ours, ours.length, "10.111.222.2", 53));
        byte[] elsewhere = packet(dns, 17, "10.111.222.1", "1.1.1.1", 41234, 53);
        assertFalse("a query to somebody else is not ours to answer",
                DnsCodec.isUdpTo(elsewhere, elsewhere.length, "10.111.222.2", 53));
        byte[] notDnsPort = packet(dns, 17, "10.111.222.1", "10.111.222.2", 41234, 853);
        assertFalse("DNS-over-TLS port, or anything else, is left alone",
                DnsCodec.isUdpTo(notDnsPort, notDnsPort.length, "10.111.222.2", 53));
        byte[] tcp = packet(dns, 6, "10.111.222.1", "10.111.222.2", 41234, 53);
        assertFalse(DnsCodec.isUdpTo(tcp, tcp.length, "10.111.222.2", 53));
        byte[] frag = ours.clone();
        frag[7] = 8;                                          // fragment offset set
        assertFalse("a fragment is not a DNS message", DnsCodec.isUdpTo(frag, frag.length, "10.111.222.2", 53));
        assertFalse("and the payload reader refuses it too",
                DnsCodec.dnsPayload(frag, frag.length) != null);
        assertFalse(DnsCodec.isUdpTo(null, 0, "10.111.222.2", 53));
        assertFalse(DnsCodec.isUdpTo(new byte[4], 4, "10.111.222.2", 53));
    }

    @Test public void anythingOnPort53ThatReachesTheTunnelIsOurs() {
        byte[] dns = query("img.ads.test", DnsCodec.TYPE_A);
        byte[] toServer = packet(dns, 17, "10.111.222.1", "10.111.222.2", 41234, 53);
        assertTrue(DnsCodec.isUdpPort(toServer, toServer.length, 53));
        byte[] toInterface = packet(dns, 17, "10.111.222.1", "10.111.222.1", 41234, 53);
        assertTrue("a client querying the interface address still gets an answer",
                DnsCodec.isUdpPort(toInterface, toInterface.length, 53));
        byte[] other = packet(dns, 17, "10.111.222.1", "10.111.222.2", 41234, 443);
        assertFalse(DnsCodec.isUdpPort(other, other.length, 53));
        byte[] tcp = packet(dns, 6, "10.111.222.1", "10.111.222.2", 41234, 53);
        assertFalse("TCP is left alone: this tunnel does not speak it",
                DnsCodec.isUdpPort(tcp, tcp.length, 53));
        assertFalse(DnsCodec.isUdpPort(null, 0, 53));
    }

    @Test public void onlyQueriesWithOneQuestionAreAnswered() {
        byte[] dns = query("a.test", 1);
        assertTrue(DnsCodec.isQuery(dns, dns.length));
        dns[2] = (byte) 0x81;                                  // QR set: this is already an answer
        assertFalse(DnsCodec.isQuery(dns, dns.length));
        byte[] two = query("a.test", 1);
        two[5] = 2;                                             // QDCOUNT 2
        assertFalse(DnsCodec.isQuery(two, two.length));
        byte[] withAnswer = query("a.test", 1);
        withAnswer[6] = 0; withAnswer[7] = 1;
        assertFalse(DnsCodec.isQuery(withAnswer, withAnswer.length));
        assertFalse(DnsCodec.isQuery(null, 0));
    }

    @Test public void parsesTheNameAndType() {
        byte[] a = query("Img.ADS.TEST", DnsCodec.TYPE_A);
        assertEquals("img.ads.test", DnsCodec.queryName(a, a.length));
        assertEquals(DnsCodec.TYPE_A, DnsCodec.queryType(a, a.length));
        byte[] aaaa = query("x.test", 28);
        assertEquals(DnsCodec.TYPE_AAAA, DnsCodec.queryType(aaaa, aaaa.length));
        byte[] junk = new byte[]{1, 2, 3, 4};
        assertNull(DnsCodec.queryName(junk, junk.length));
        assertEquals(0, DnsCodec.queryType(junk, junk.length));
        byte[] compression = query("a.test", 1);
        compression[12] = (byte) 0xc0;                         // pointers must not be followed
        assertNull(DnsCodec.queryName(compression, compression.length));
    }

    @Test public void blockedReplyIsANxdomainThatEchoesTheQuestion() {
        byte[] dns = query("ads.test", DnsCodec.TYPE_A);
        byte[] r = DnsCodec.nxdomain(dns, dns.length);
        assertNotNull(r);
        assertArrayEquals("id kept", new byte[]{dns[0], dns[1]}, new byte[]{r[0], r[1]});
        assertTrue("response bit", (r[2] & 0x80) != 0);
        assertEquals("recursion desired kept", dns[2] & 0x01, r[2] & 0x01);
        assertEquals("rcode 3", 3, r[3] & 0x0f);
        assertEquals("no answers", 0, port(r, 6));
        assertEquals("no authority", 0, port(r, 8));
        assertEquals("no additional", 0, port(r, 10));
        assertEquals("nothing appended after the question", dns.length, r.length);
        for (int i = 12; i < r.length; i++) assertEquals("byte " + i, dns[i], r[i]);
    }

    @Test public void otherQueryTypesGetAnEmptyNoErrorAnswer() {
        byte[] dns = query("ads.test", 16);                     // TXT: refusing it is not the same as NXDOMAIN
        byte[] r = DnsCodec.noErrorEmpty(dns, dns.length);
        assertTrue((r[2] & 0x80) != 0);
        assertEquals(0, r[3] & 0x0f);
        assertEquals(0, port(r, 6));
        assertEquals(dns.length, r.length);
    }

    @Test public void aMalformedQueryIsRefusedNotAnswered() {
        byte[] broken = {0, 0, 0, 1, 0, 1, 0, 0, 0, 0, 0, 0, 63, 1, 2};
        assertNull(DnsCodec.nxdomain(broken, broken.length));
        assertNull(DnsCodec.nxdomain(null, 0));
        assertNull(DnsCodec.noErrorEmpty(broken, broken.length));
    }

    @Test public void replyIsWrappedBackIntoTheTunnelPacket() {
        byte[] dns = query("ads.test", DnsCodec.TYPE_A);
        byte[] req = packet(dns, 17, "10.111.222.1", "10.111.222.2", 41234, 53);
        byte[] reply = DnsCodec.nxdomain(dns, dns.length);
        byte[] out = DnsCodec.encapsulateReply(req, req.length, reply);
        assertNotNull(out);
        assertEquals("the phone's address is the source now", ipToInt("10.111.222.2"), ip(out, 12));
        assertEquals(ipToInt("10.111.222.1"), ip(out, 16));
        assertEquals("query port becomes the destination port", 41234, port(out, 22));
        assertEquals(53, port(out, 20));
        assertEquals("total length matches", out.length, port(out, 2));
        assertEquals("udp length matches", 8 + reply.length, port(out, 24));
        assertEquals("ttl decremented", 63, out[8] & 0xff);
        assertArrayEquals(reply, java.util.Arrays.copyOfRange(out, 28, out.length));
        byte[] copy = out.clone();
        copy[10] = 0; copy[11] = 0;
        assertEquals("IPv4 header checksum is the one that was written",
                port(out, 10), DnsCodec.checksum(copy, 0, 20));
    }

    @Test public void oversizedRepliesAreRefused() {
        byte[] dns = query("ads.test", 1);
        byte[] req = packet(dns, 17, "1.1.1.1", "2.2.2.2", 5, 53);
        assertNull(DnsCodec.encapsulateReply(req, req.length, new byte[2100]));
        assertNull(DnsCodec.encapsulateReply(null, 0, dns));
        assertNull(DnsCodec.encapsulateReply(req, 4, dns));
        assertNull(DnsCodec.encapsulateReply(req, req.length, null));
    }

    @Test public void checksumIsTheOnesComplementOfTheSum() {
        byte[] vector = {0x00, 0x01, 0x00, (byte) 0xf2, 0x42, 0x42};
        assertEquals(0xbcca, DnsCodec.checksum(vector, 0, 6));         // RFC 1071 example
        assertEquals(0xffff, DnsCodec.checksum(new byte[4], 0, 0));
        byte[] odd = {0x00, 0x21};
        assertEquals(~0x21 & 0xffff, DnsCodec.checksum(odd, 0, 2));
    }

    @Test public void aRealQueryReplyRoundTripsThroughTheCodec() {
        byte[] dns = query("x.ad.test", DnsCodec.TYPE_AAAA);
        byte[] pkt = packet(dns, 17, "10.111.222.5", "10.111.222.2", 999, 53);
        byte[] parsed = DnsCodec.dnsPayload(pkt, pkt.length);
        assertEquals("x.ad.test", DnsCodec.queryName(parsed, parsed.length));
        assertEquals(DnsCodec.TYPE_AAAA, DnsCodec.queryType(parsed, parsed.length));
        byte[] out = DnsCodec.encapsulateReply(pkt, pkt.length, DnsCodec.nxdomain(parsed, parsed.length));
        assertNotNull(out);
        assertEquals(DnsCodec.nxdomain(parsed, parsed.length).length, out.length - 28);
    }
}
