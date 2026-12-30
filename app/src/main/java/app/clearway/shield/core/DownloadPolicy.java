package app.clearway.shield.core;

import java.util.Locale;

/** Pure download helpers for unit tests. */
public final class DownloadPolicy {
    private DownloadPolicy() {}

    public static boolean isSupported(String url) {
        if (url == null) return false;
        String u = url.toLowerCase(Locale.ROOT);
        return u.startsWith("https://") || u.startsWith("http://");
    }

    public static String safeFileName(String name) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) n = "download";
        n = n.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
        if (n.length() > 180) {
            int dot = n.lastIndexOf('.');
            String ext = dot > 0 && n.length() - dot <= 12 ? n.substring(dot) : "";
            n = n.substring(0, 180 - ext.length()) + ext;
        }
        return n;
    }
}
