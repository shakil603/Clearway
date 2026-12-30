package app.clearway.shield.ui;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

import androidx.appcompat.app.AlertDialog;
import androidx.webkit.WebViewFeature;

import java.util.ArrayList;
import java.util.List;

import app.clearway.shield.R;
import app.clearway.shield.browser.ChromeHandoff;
import app.clearway.shield.core.Urls;
import app.clearway.shield.data.Prefs;

/** Per-site compatibility controls and the Chrome handoff for Chrome-only sites. */
public final class CompatibilityPage {
    private CompatibilityPage() {}

    public static View build(Nav nav) {
        Context c = nav.ctx();
        Prefs prefs = nav.prefs();
        Pages.Page p = Pages.create(nav, "Site compatibility", false, null);
        String host = Urls.host(nav.currentUrl());

        Pages.section(p, c, "This site");
        if (host.isEmpty()) {
            Pages.note(p, c, "Open a website to change its compatibility mode.");
        } else {
            Pages.toggle(p, c, R.drawable.ic_tune, "Compatibility mode for " + host,
                    "Shield off, Chrome-style user agent, cookies and JavaScript allowed for this site",
                    prefs.isCompatibility(host), (b, v) -> {
                        prefs.setCompatibility(host, v);
                        nav.applySettings();
                        if (nav.tab() != null) nav.tab().web.reload();
                    });
            Pages.toggle(p, c, R.drawable.ic_public, "Always open this site in Chrome",
                    "Future links to this site hand off to Chrome automatically",
                    prefs.isChromeSite(host), (b, v) -> prefs.setChromeSite(host, v));
            Pages.row(p, c, R.drawable.ic_public, ChromeHandoff.label(c),
                    "Use Chrome for passkeys, DRM, banking attestation and Chrome-only APIs",
                    v -> openInChrome(nav, nav.currentUrl()));
        }

        Pages.section(p, c, "Why some sites need Chrome");
        Pages.note(p, c, "Clearway renders pages with Android System WebView. WebView is not full Chrome. "
                + "Some secure sites require features that only a real browser can provide:");
        Pages.row(p, c, R.drawable.ic_lock, "Passkeys / WebAuthn",
                "Embedded WebView passkeys need app–site association and provider approval. Use Chrome.", null);
        Pages.row(p, c, R.drawable.ic_lock, "Protected video (Widevine DRM)",
                "Not available in WebView. Open streaming sites in Chrome.", null);
        Pages.row(p, c, R.drawable.ic_shield, "Banking / device attestation",
                "Play Integrity and enterprise checks may reject embedded browsers. Use Chrome.", null);
        Pages.row(p, c, R.drawable.ic_public, "Chrome-only web APIs",
                "WebUSB, WebBluetooth, WebSerial, extensions and some payment flows need Chrome.", null);
        Pages.row(p, c, R.drawable.ic_lock, "Client certificates (mTLS)",
                "Supported: Clearway opens the Android certificate picker when a site requests one.", null);

        Pages.section(p, c, "Compatibility sites");
        LinearLayout list = Ui.column(c);
        p.body.addView(list);
        Runnable[] render = new Runnable[1];
        render[0] = () -> {
            list.removeAllViews();
            List<String> sites = prefs.compatibilitySites();
            if (sites.isEmpty()) Pages.empty(c, list, "No sites in compatibility mode");
            for (String s : new ArrayList<>(sites)) {
                list.addView(Ui.settingRow(c, R.drawable.ic_tune, s, "Tap to remove", null, v -> {
                    prefs.setCompatibility(s, false);
                    nav.applySettings();
                    render[0].run();
                }));
            }
        };
        render[0].run();

        Pages.section(p, c, "Device capability");
        boolean webAuthn = false;
        try { webAuthn = webAuthnFeaturePresent(); } catch (Throwable ignored) {}
        Pages.row(p, c, R.drawable.ic_info, "WebView WebAuthn feature",
                webAuthn ? "Present, but arbitrary-site passkeys still need Chrome" : "Not available on this WebView", null);
        Pages.note(p, c, "Compatibility mode never bypasses TLS certificate errors. Clearway does not install a CA "
                + "certificate and does not intercept HTTPS. For the strongest site compatibility, use the Chrome handoff.");
        return p.root;
    }

    @android.annotation.SuppressLint("WrongConstant")
    private static boolean webAuthnFeaturePresent() {
        return WebViewFeature.isFeatureSupported(WebViewFeature.WEB_AUTHENTICATION);
    }

    public static void openInChrome(Nav nav, String url) {
        Context c = nav.ctx();
        if (url == null || !Urls.isWeb(url)) {
            nav.toast("Open a website first");
            return;
        }
        if (nav.incognito()) {
            new AlertDialog.Builder(c).setTitle("Leave incognito?")
                    .setMessage("Chrome Handoff opens this page in Chrome, which is not an incognito tab. "
                            + "Chrome may save history, cookies and sign-in state.")
                    .setPositiveButton("Open in Chrome", (d, w) -> handoff(nav, url))
                    .setNegativeButton("Cancel", null).show();
        } else {
            handoff(nav, url);
        }
    }

    private static void handoff(Nav nav, String url) {
        boolean ok = ChromeHandoff.open(nav.ctx(), url, true);
        if (!ok) nav.toast("No browser available to open this page");
    }
}
