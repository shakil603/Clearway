package app.clearway.shield.browser;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;

import androidx.browser.customtabs.CustomTabsClient;
import androidx.browser.customtabs.CustomTabsIntent;

import app.clearway.shield.core.Urls;

/**
 * Hands a page to a real browser (preferably Chrome) via Custom Tabs. This is the
 * supported escape hatch for WebAuthn/passkeys, Widevine DRM, attestation and other
 * Chrome-only features that an embedded WebView cannot provide.
 */
public final class ChromeHandoff {
    public static final String CHROME = "com.android.chrome";

    private ChromeHandoff() {}

    public static boolean isChromeInstalled(Context c) {
        try {
            c.getPackageManager().getPackageInfo(CHROME, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    public static String label(Context c) {
        return isChromeInstalled(c) ? "Open in Chrome" : "Open in default browser";
    }

    /** Opens the URL in Chrome if present, otherwise the default Custom Tabs browser. */
    public static boolean open(Context c, String url, boolean preferChrome) {
        if (url == null || !Urls.isWeb(url)) return false;
        Activity a = activityOf(c);
        Context launch = a != null ? a : c;
        String pkg = null;
        if (preferChrome && isChromeInstalled(launch)) pkg = CHROME;
        if (pkg == null) {
            try { pkg = CustomTabsClient.getPackageName(launch, null); }
            catch (Exception ignored) {}
        }
        try {
            CustomTabsIntent intent = new CustomTabsIntent.Builder()
                    .setShowTitle(true)
                    .setUrlBarHidingEnabled(false)
                    .build();
            if (pkg != null) intent.intent.setPackage(pkg);
            intent.intent.setData(Uri.parse(url));
            if (a == null) intent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            launch.startActivity(intent.intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            try {
                Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                view.addCategory(Intent.CATEGORY_BROWSABLE);
                if (pkg != null) view.setPackage(pkg);
                if (a == null) view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                launch.startActivity(view);
                return true;
            } catch (Exception ex) {
                return false;
            }
        }
    }

    private static Activity activityOf(Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }
}
