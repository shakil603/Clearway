package app.clearway.shield.core;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

/**
 * Image search is service-driven and opt-in.
 *
 * <p>The camera button must never send the user to a built-in Google URL: people pick
 * their own search engine, and many of them have no image search at all. So support is
 * declared per service here, and anything unknown returns null instead of falling back
 * to Google.
 */
public final class ImageSearch {
    private ImageSearch() {}

    /**
     * Page hosting the service's own upload box, so a picked photo is sent by that page.
     * Null means "this engine cannot search by image".
     */
    public static String uploadPage(String engineId) {
        if (engineId == null) return null;
        switch (engineId) {
            case "google": return "https://lens.google.com/";
            case "bing": return "https://www.bing.com/visualsearch";
            case "yandex": return "https://yandex.com/images/";
            case "iqdb": return "https://iqdb.org/";
            default: return null;
        }
    }

    /** Template that searches an image by its web address; {@code %s} = encoded image URL. */
    public static String linkTemplate(String engineId) {
        if (engineId == null) return null;
        switch (engineId) {
            case "google": return "https://lens.google.com/uploadbyurl?url=%s";
            case "yandex": return "https://yandex.com/images/search?rpt=imageview&url=%s";
            case "iqdb": return "https://iqdb.org/?url=%s";
            default: return null;
        }
    }

    /** Human name for a service id, used in labels. */
    public static String label(String engineId) {
        if (engineId == null || engineId.isEmpty()) return "None";
        switch (engineId) {
            case "google": return "Google Lens";
            case "bing": return "Bing visual search";
            case "yandex": return "Yandex Images";
            case "iqdb": return "IQDB (open source)";
            case "custom": return "Custom link template";
            default: return engineId;
        }
    }

    /** Engine ids offered in the picker. */
    public static String[] serviceIds() {
        return new String[]{"", "google", "bing", "yandex", "iqdb"};
    }

    public static boolean canUpload(String engineId) {
        return uploadPage(engineId) != null;
    }

    public static boolean canSearchLink(String engineId, String customTemplate) {
        return linkTemplate(engineId) != null || hasTemplate(customTemplate);
    }

    public static boolean hasTemplate(String template) {
        return template != null && template.contains("%s")
                && (template.startsWith("https://") || template.startsWith("http://"));
    }

    /**
     * @return the URL to open, or null when nothing usable was configured. A template
     *         without {@code %s} is refused rather than guessed at.
     */
    public static String linkUrl(String template, String imageUrl) {
        if (!hasTemplate(template) || imageUrl == null) return null;
        String img = imageUrl.trim();
        if (img.isEmpty()) return null;
        if (!img.startsWith("http://") && !img.startsWith("https://")) {
            // A bare host is forgiving ("site.com/a.png"); free text with spaces is not a link.
            if (img.matches(".*\\s.*")) return null;
            img = "https://" + img;
        }
        try {
            return template.replace("%s", URLEncoder.encode(img, "UTF-8"));
        } catch (UnsupportedEncodingException e) {
            return null;
        }
    }
}
