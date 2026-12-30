package app.clearway.shield.core;

import java.util.Locale;

/**
 * WebView does not expose the initiator's resource type. This is a conservative
 * extension/Accept-header heuristic; rules that require an exact type may miss.
 */
public final class RequestTypes {
    public static final int DOCUMENT = 1, SUBDOCUMENT = 2, SCRIPT = 4, STYLESHEET = 8,
            OBJECT = 16, IMAGE = 32, XHR = 64, MEDIA = 128, FONT = 256,
            WEBSOCKET = 512, PING = 1024, OTHER = 4096;

    private RequestTypes() {}

    public static int infer(String url, boolean mainFrame, String accept) {
        if (mainFrame) return DOCUMENT;
        String path = url == null ? "" : url.toLowerCase(Locale.ROOT);
        int q = path.indexOf('?'); if (q >= 0) path = path.substring(0, q);
        if (path.endsWith(".js") || path.endsWith(".mjs")) return SCRIPT;
        if (path.endsWith(".css")) return STYLESHEET;
        if (path.matches(".*\\.(png|jpe?g|gif|webp|svg|ico|bmp|avif)$")) return IMAGE;
        if (path.matches(".*\\.(woff2?|ttf|otf|eot)$")) return FONT;
        if (path.matches(".*\\.(mp4|webm|mp3|ogg|wav|m4a|aac|flac|m3u8|mpd)$")) return MEDIA;
        if (path.endsWith(".json") || path.endsWith(".xml")) return XHR;
        if (accept != null) {
            String a = accept.toLowerCase(Locale.ROOT);
            if (a.startsWith("text/css")) return STYLESHEET;
            if (a.startsWith("image/")) return IMAGE;
            if (a.startsWith("font/") || a.contains("application/font")) return FONT;
            if (a.startsWith("video/") || a.startsWith("audio/")) return MEDIA;
            if (a.contains("javascript") || a.contains("ecmascript")) return SCRIPT;
            if (a.startsWith("text/html") || a.startsWith("application/xhtml")) return SUBDOCUMENT;
        }
        return OTHER;
    }
}
