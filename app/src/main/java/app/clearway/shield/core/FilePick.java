package app.clearway.shield.core;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.HashMap;

/**
 * Turns an {@code <input accept="...">} value into MIME types a file picker can use.
 *
 * Pages commonly write extension lists ({@code .jpg,.png}) or a mix of both. Handing
 * such a string straight to {@code Intent.setType} produces an intent that matches no
 * picker, so the upload silently does nothing. Everything unknown is dropped, which
 * degrades to "pick any file" instead of "pick nothing".
 */
public final class FilePick {
    private FilePick() {}

    private static final Map<String, String> BY_EXT = new HashMap<>();
    static {
        BY_EXT.put("jpg", "image/jpeg"); BY_EXT.put("jpeg", "image/jpeg");
        BY_EXT.put("png", "image/png"); BY_EXT.put("gif", "image/gif");
        BY_EXT.put("webp", "image/webp"); BY_EXT.put("bmp", "image/bmp");
        BY_EXT.put("heic", "image/heic"); BY_EXT.put("heif", "image/heif");
        BY_EXT.put("avif", "image/avif"); BY_EXT.put("tif", "image/tiff");
        BY_EXT.put("tiff", "image/tiff"); BY_EXT.put("svg", "image/svg+xml");
        BY_EXT.put("ico", "image/vnd.microsoft.icon");
        BY_EXT.put("pdf", "application/pdf"); BY_EXT.put("txt", "text/plain");
        BY_EXT.put("csv", "text/csv"); BY_EXT.put("rtf", "application/rtf");
        BY_EXT.put("doc", "application/msword");
        BY_EXT.put("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        BY_EXT.put("xls", "application/vnd.ms-excel");
        BY_EXT.put("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        BY_EXT.put("ppt", "application/vnd.ms-powerpoint");
        BY_EXT.put("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation");
        BY_EXT.put("zip", "application/zip"); BY_EXT.put("rar", "application/vnd.rar");
        BY_EXT.put("7z", "application/x-7z-compressed"); BY_EXT.put("tar", "application/x-tar");
        BY_EXT.put("gz", "application/gzip"); BY_EXT.put("json", "application/json");
        BY_EXT.put("apk", "application/vnd.android.package-archive");
        BY_EXT.put("mp3", "audio/mpeg"); BY_EXT.put("wav", "audio/wav");
        BY_EXT.put("ogg", "audio/ogg"); BY_EXT.put("m4a", "audio/mp4");
        BY_EXT.put("aac", "audio/aac"); BY_EXT.put("flac", "audio/flac");
        BY_EXT.put("opus", "audio/opus"); BY_EXT.put("amr", "audio/amr");
        BY_EXT.put("mp4", "video/mp4"); BY_EXT.put("m4v", "video/mp4");
        BY_EXT.put("mov", "video/quicktime"); BY_EXT.put("avi", "video/x-msvideo");
        BY_EXT.put("mkv", "video/x-matroska"); BY_EXT.put("webm", "video/webm");
        BY_EXT.put("3gp", "video/3gpp");
    }

    /** True when the accept list is limited to pictures (used to offer the camera). */
    public static boolean wantsImage(String[] accept) {
        String[] mimes = mimeTypes(accept);
        if (mimes == null) return false;
        for (String m : mimes) if (!m.startsWith("image/")) return false;
        return true;
    }

    /**
     * A photo chosen from the camera button is kept for the page that is about to ask for one.
     * Two things must hold or the normal picker opens instead: the input has to want images, and
     * the page asking has to be the site the photo was picked for. Without the second rule an
     * unused photo would quietly answer some other site's upload button later on.
     */
    public static boolean answersWithPhoto(boolean hasPendingPhoto, String pickedForHost,
                                           String currentHost, String[] accept) {
        if (!hasPendingPhoto || !wantsImage(accept)) return false;
        return pickedForHost != null && pickedForHost.equalsIgnoreCase(currentHost);
    }

    /**
     * @return MIME types to offer, or null when the page imposes no usable restriction.
     */
    public static String[] mimeTypes(String[] accept) {
        if (accept == null || accept.length == 0) return null;
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String raw : accept) {
            if (raw == null) continue;
            String t = raw.trim().toLowerCase(Locale.ROOT);
            if (t.isEmpty() || t.equals("*") || t.equals("*/*")) continue;   // no restriction
            if (t.startsWith(".")) {
                String m = BY_EXT.get(t.substring(1));
                if (m != null) out.add(m);
            } else if (isMime(t)) {
                out.add(t);
            }
        }
        return out.isEmpty() ? null : out.toArray(new String[0]);
    }

    /** {@code type/sub} or {@code type/*} only; anything else is ignored. */
    public static boolean isMime(String t) {
        int slash = t.indexOf('/');
        if (slash <= 0 || slash == t.length() - 1) return false;
        if (t.indexOf('/', slash + 1) >= 0) return false;
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            boolean ok = (ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')
                    || ch == '+' || ch == '-' || ch == '.' || ch == '*' || ch == '/';
            if (!ok) return false;
        }
        return true;
    }
}
