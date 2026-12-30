package app.clearway.shield.data;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.*;

/**
 * Turning on whole-device DNS blocking changes how every app on the phone resolves names, so it
 * must be off until the user says otherwise, it must be wired the way Android demands (the system
 * binds the service, the user accepts the VPN profile), and it must never quietly take over more
 * traffic than DNS.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class DnsConsentTest {

    private static String read(String rel) throws Exception {
        String[] bases = {"../", "", "../../"};
        for (String b : bases) {
            File f = new File(b + rel);
            if (f.exists()) return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        }
        throw new AssertionError(rel + " not found from " + new File(".").getAbsolutePath());
    }

    @Test public void dnsBlockingIsOffByDefault() {
        Context c = RuntimeEnvironment.getApplication();
        assertFalse("whole-device blocking must never be on before the user asks",
                new Prefs(c).dnsBlockingEnabled());
        assertEquals("1.1.1.1", new Prefs(c).dnsUpstream());
    }

    @Test public void theChoiceIsRememberedSoTheTunnelSurvivesAReopen() {
        Context c = RuntimeEnvironment.getApplication();
        new Prefs(c).setDnsBlockingEnabled(true);
        new Prefs(c).setDnsUpstream("9.9.9.9");
        Prefs again = new Prefs(c);
        assertTrue(again.dnsBlockingEnabled());
        assertEquals("9.9.9.9", again.dnsUpstream());
        again.setDnsBlockingEnabled(false);
        assertFalse(new Prefs(c).dnsBlockingEnabled());
    }

    @Test public void theManifestWiresTheServiceTheOnlyWayAndroidAllows() throws Exception {
        String m = read("src/main/AndroidManifest.xml");
        assertTrue(m.contains("android:name=\".vpn.DnsVpnService\""));
        assertTrue("only the system may bind a VPN service",
                m.contains("android:permission=\"android.permission.BIND_VPN_SERVICE\""));
        assertTrue(m.contains("<action android:name=\"android.net.VpnService\"/>"));
        assertTrue("must not be launchable from another app", m.contains("android:exported=\"false\""));
        assertTrue(m.contains("android:foregroundServiceType=\"specialUse\""));
        assertTrue(m.contains("android.permission.FOREGROUND_SERVICE_SPECIAL_USE"));
        assertFalse("the tunnel no longer inspects network state, so it must not ask for it",
                m.contains("ACCESS_NETWORK_STATE"));
    }

    @Test public void theServiceCarriesDnsOnlyAndNeverBecomesAProxy() throws Exception {
        String s = stripComments(read("src/main/java/app/clearway/shield/vpn/DnsVpnService.java"));
        assertFalse("a default route would swallow all traffic",
                s.contains("addRoute(\"0.0.0.0\"") || s.contains(", 0)"));
        assertFalse("blocking mode drops everything the tunnel does not answer", s.contains("setBlocking(true)"));
        assertTrue("the upstream socket must bypass our own tunnel", s.contains("protect(sock"));
        assertFalse("the network's own resolvers must not be pulled into the tunnel — that is what "
                + "hung Chrome's secure DNS in 1.4.0", s.contains("systemDnsServers"));
        assertFalse("no connectivity probing either, so no permission for it",
                s.contains("ConnectivityManager"));
        int routes = 0;
        for (int i = s.indexOf(".addRoute("); i >= 0; i = s.indexOf(".addRoute(", i + 1)) routes++;
        assertEquals("the tunnel may own exactly one route: its own virtual resolver", 1, routes);
        assertTrue("and that route is the /32 of the virtual DNS address",
                s.contains(".addRoute(DnsPolicy.TUNNEL_DNS, 32)"));
        assertTrue("the query that leaves the phone must be the DNS message, not the tunnel packet",
                s.contains("DnsPolicy.forwardPayload("));
        assertTrue(s.contains("sock.send(new DatagramPacket(dnsQuery, dnsQuery.length, dest"));
        assertFalse("nothing may be logged or uploaded", s.contains("HttpURLConnection"));
        assertTrue(s.contains("ACTION_STOP"));
        assertTrue("reads must never wait on the network", s.contains("ThreadPoolExecutor"));
    }

    @Test public void theNotificationCanAlsoTurnTheTunnelOff() throws Exception {
        String s = read("src/main/java/app/clearway/shield/vpn/DnsVpnService.java");
        assertTrue("status shown without a control next to it is a dead end",
                s.contains(".addAction(") && s.contains("\"Turn off\""));
        assertTrue("stopping from the notification must also clear the preference, or the app "
                + "reopens the tunnel on next launch",
                s.indexOf("setDnsBlockingEnabled(false)") < s.indexOf("private void run()"));
    }

    @Test public void onlyAnExplicitSwitchStartsItAndTheAppOnlyRestoresAChosenState() throws Exception {
        String s = read("src/main/java/app/clearway/shield/MainActivity.java");
        int starts = 0;
        for (String line : s.split("\n")) if (line.contains("DnsVpnService.start(")) starts++;
        assertTrue("start sites: permission result, the settings switch, and the guarded restart",
                starts >= 1 && starts <= 3);
        assertTrue("declining the system dialog leaves the setting off",
                s.contains("prefs.setDnsBlockingEnabled(false);"));
        assertTrue("the restart only happens for a state the user already chose",
                s.contains("prefs.dnsBlockingEnabled() && !dnsVpnRunning()"));
    }

    @Test public void theBlocklistAssetIsShippedAndSizedLikeTheRules() throws Exception {
        String manifest = read("src/main/assets/rules/manifest.json");
        org.json.JSONObject o = new org.json.JSONObject(manifest);
        org.json.JSONObject dns = o.getJSONObject("dns");
        assertTrue("the generated list must exist", dns.getInt("domains") > 50000);
        assertEquals("dns-block.txt", dns.getString("file"));
        assertTrue(dns.getInt("safetyAllowed") > 0);
        File f = new File("src/main/assets/rules/dns-block.txt");
        assertTrue(f.exists() || new File("../src/main/assets/rules/dns-block.txt").exists());
    }

    /**
     * The tunnel holds its own copy of the user's exceptions, loaded when it starts. Any screen that
     * edits them must hand the running service the new list, or the control looks dead until the
     * next reboot. Checked over the whole source tree so a new screen cannot be forgotten.
     */
    @Test public void everyExceptionEditReachesTheRunningTunnel() throws Exception {
        File dir = null;
        for (String b : new String[]{"../", "", "../../", "../../../"}) {
            File f = new File(b + "app/src/main/java");
            if (f.isDirectory()) { dir = f; break; }
        }
        assertNotNull("could not locate app/src/main/java from the test working directory", dir);
        int sites = 0;
        List<String> missing = new ArrayList<>();
        for (File f : javaFiles(dir)) {
            if (f.getName().equals("Prefs.java") || f.getName().equals("DnsVpnService.java")) continue;
            String src = stripComments(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            for (int i = src.indexOf(".setAllowlist("); i >= 0; i = src.indexOf(".setAllowlist(", i + 1)) {
                sites++;
                String after = src.substring(i, Math.min(src.length(), i + 160));
                if (after.indexOf("applyAllowlist(") < 0) {
                    missing.add(f.getName() + " near offset " + i);
                }
            }
        }
        assertTrue("the scan found no exception edits at all, which means it is not testing anything",
                sites >= 5);
        assertTrue("call DnsVpnService.applyAllowlist(...) right after every prefs.setAllowlist(...): "
                + missing, missing.isEmpty());
    }

    private static List<File> javaFiles(File dir) {
        List<File> out = new ArrayList<>();
        File[] kids = dir.listFiles();
        if (kids == null) return out;
        for (File f : kids) {
            if (f.isDirectory()) out.addAll(javaFiles(f));
            else if (f.getName().endsWith(".java")) out.add(f);
        }
        return out;
    }

    private static String stripComments(String src) {
        StringBuilder out = new StringBuilder();
        for (String line : src.split("\n")) {
            String t = line.trim();
            if (t.startsWith("//") || t.startsWith("*") || t.startsWith("/*")) continue;
            out.append(line).append('\n');
        }
        return out.toString();
    }
}

