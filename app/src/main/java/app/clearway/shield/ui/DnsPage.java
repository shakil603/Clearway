package app.clearway.shield.ui;

import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import java.util.ArrayList;
import java.util.List;

import app.clearway.shield.R;
import app.clearway.shield.core.DnsBlocklist;
import app.clearway.shield.data.Prefs;
import app.clearway.shield.vpn.DnsPolicy;
import app.clearway.shield.vpn.DnsVpnService;

/**
 * The DNS blocking (VPN) screen. It shows numbers on purpose: a filter the user cannot see working
 * is indistinguishable from one that is not running, and the earlier complaint about a control with
 * no visible effect is not being repeated.
 */
public final class DnsPage {
    private static final String[] UPSTREAMS = {
            "1.1.1.1",        // Cloudflare
            "9.9.9.9",        // Quad9, blocks known malware domains itself
            "8.8.8.8",        // Google
            "custom",
    };

    private DnsPage() {}

    public static android.view.View build(Nav nav) {
        Context c = nav.ctx();
        Prefs prefs = nav.prefs();
        Pages.Page p = Pages.create(nav, "DNS blocking", false, () -> nav.popToRoot());
        boolean running = nav.dnsVpnRunning();
        int loaded = DnsVpnService.domainsLoaded();

        TextView state = Ui.label(c, DnsPolicy.statusLine(running, DnsVpnService.QUERIES.get(),
                DnsVpnService.BLOCKED.get(), running || loaded > 0 ? loaded : 0),
                14, Ui.text2(c), false);
        state.setPadding(Ui.dp(c, 24), Ui.dp(c, 14), Ui.dp(c, 24), Ui.dp(c, 4));
        p.body.addView(state);
        if (running && DnsVpnService.lastBlocked != null && !DnsVpnService.lastBlocked.isEmpty()) {
            TextView last = Ui.label(c, "Last blocked: " + DnsVpnService.lastBlocked, 13, Ui.text2(c), false);
            last.setPadding(Ui.dp(c, 24), 0, Ui.dp(c, 24), Ui.dp(c, 10));
            p.body.addView(last);
        }

        Pages.toggle(p, c, R.drawable.ic_shield, "Block ads and trackers on every app",
                running ? "Running — this device resolves DNS through Clearway"
                        : "Off — only pages inside Clearway are filtered",
                prefs.dnsBlockingEnabled(), (b, v) -> nav.setDnsVpn(v));

        Pages.section(p, c, "Resolver");
        String current = prefs.dnsUpstream();
        Pages.row(p, c, R.drawable.ic_public, "Upstream resolver", labelFor(current),
                v -> chooseUpstream(nav));
        Pages.note(p, c, "Blocked names get NXDOMAIN, everything else is answered by this resolver. "
                + "Queries are never logged or stored anywhere by Clearway.");

        Pages.section(p, c, "Never blocked");
        List<String> allowed = prefs.allowlist();
        if (allowed.isEmpty()) {
            Pages.empty(c, p.body, "Nothing yet — a domain you unblock here is skipped by both the "
                    + "browser shield and DNS blocking");
        } else {
            for (String d : new ArrayList<>(allowed)) {
                p.body.addView(Ui.settingRow(c, R.drawable.ic_public, d, "Tap to block it again",
                        null, v -> {
                            List<String> l = new ArrayList<>(prefs.allowlist());
                            l.remove(d);
                            prefs.setAllowlist(l);
                            DnsVpnService.applyAllowlist(l);   // takes effect now, not on restart
                            nav.pop();
                            nav.push(build(nav));
                        }));
            }
        }
        p.body.addView(Ui.settingRow(c, R.drawable.ic_add, "Unblock a domain",
                "For example example.com — subdomains are included too", null,
                v -> unblock(nav)));

        Pages.section(p, c, "What this does not do");
        Pages.note(p, c, "DNS blocking stops a whole ad or tracker domain from resolving, in every "
                + "app. It cannot remove an ad that comes from the same domain as the site you are on, "
                + "and it cannot touch pop-under or redirect scripts inside a page — that is what the "
                + "filter inside Clearway's own browser is for. Both are meant to run together.");
        Pages.note(p, c, "Some apps do their own name lookup instead of asking Android: Chrome's "
                + "Secure DNS, and any Private DNS (DNS-over-TLS) server set in system settings. "
                + "Those apps are not filtered by this mode — by design, so that they cannot be "
                + "broken by it. Set Private DNS to Off if the counters stay at zero. If any app "
                + "stops working with this switched on, switch it back off here.");
        Pages.row(p, c, R.drawable.ic_settings, "Android network settings",
                "Open the system screen where Private DNS lives",
                v -> nav.openSystemAppSettings());
        return p.root;
    }

    static String labelFor(String upstream) {
        String u = upstream == null ? "" : upstream;
        if ("1.1.1.1".equals(u) || u.isEmpty()) return "Cloudflare (1.1.1.1)";
        if ("9.9.9.9".equals(u)) return "Quad9 (9.9.9.9)";
        if ("8.8.8.8".equals(u)) return "Google (8.8.8.8)";
        return "Custom (" + u + ")";
    }

    private static void chooseUpstream(Nav nav) {
        Context c = nav.ctx();
        Prefs prefs = nav.prefs();
        CharSequence[] labels = new CharSequence[UPSTREAMS.length];
        for (int i = 0; i < UPSTREAMS.length; i++) {
            labels[i] = "custom".equals(UPSTREAMS[i]) ? "Custom address…" : labelFor(UPSTREAMS[i]);
        }
        new AlertDialog.Builder(c).setTitle("Upstream resolver")
                .setItems(labels, (d, w) -> {
                    if ("custom".equals(UPSTREAMS[w])) { askCustom(nav); return; }
                    prefs.setDnsUpstream(UPSTREAMS[w]);
                    nav.toast("Resolver set to " + labelFor(UPSTREAMS[w]));
                    nav.pop();
                    nav.push(build(nav));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void askCustom(Nav nav) {
        Context c = nav.ctx();
        EditText input = new EditText(c);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint("1.1.1.1 or dns.example.net");
        FrameLayout box = new FrameLayout(c);
        int pad = Ui.dp(c, 24);
        box.setPadding(pad, pad, pad, 0);
        box.addView(input, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(c).setTitle("Custom resolver")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    String raw = input.getText().toString().trim();
                    String v = DnsPolicy.normalizeUpstream(raw);
                    if (raw.isEmpty() || !v.equals(raw)) {
                        nav.toast("Needs a plain address like 1.1.1.1 — not saved");
                        return;
                    }
                    nav.prefs().setDnsUpstream(v);
                    nav.toast("Resolver set to " + v);
                    nav.pop();
                    nav.push(build(nav));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void unblock(Nav nav) {
        Context c = nav.ctx();
        EditText input = new EditText(c);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint("example.com");
        FrameLayout box = new FrameLayout(c);
        int pad = Ui.dp(c, 24);
        box.setPadding(pad, pad, pad, 0);
        box.addView(input, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(c).setTitle("Unblock a domain")
                .setView(box)
                .setPositiveButton("Unblock", (d, w) -> {
                    String raw = input.getText().toString().trim();
                    String host = DnsBlocklist.normalize(DnsBlocklist.stripRule(raw));
                    if (host == null) {
                        nav.toast("That is not a domain name");
                        return;
                    }
                    Prefs prefs = nav.prefs();
                    List<String> l = new ArrayList<>(prefs.allowlist());
                    if (!l.contains(host)) l.add(host);
                    prefs.setAllowlist(l);
                    DnsVpnService.applyAllowlist(l);           // takes effect now, not on restart
                    nav.toast(host + " will not be blocked");
                    nav.pop();
                    nav.push(build(nav));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
