package app.clearway.shield;

import app.clearway.shield.core.DownloadPolicy;
import app.clearway.shield.core.WindowPolicy;
import org.junit.Test;
import static org.junit.Assert.*;

public class PolicyTest {
    @Test public void automaticPopupBlockedOnProtectedSite() {
        assertTrue(WindowPolicy.blockAutomaticPopup(true, false));
    }

    @Test public void userTappedPopupAllowedOnProtectedSite() {
        assertFalse(WindowPolicy.blockAutomaticPopup(true, true));
    }

    @Test public void allowlistedSiteNotPopupBlocked() {
        assertFalse(WindowPolicy.blockAutomaticPopup(false, false));
        assertFalse(WindowPolicy.blockAutomaticPopup(false, true));
    }

    @Test public void downloadSupportsHttpOnly() {
        assertTrue(DownloadPolicy.isSupported("https://example.com/a.apk"));
        assertTrue(DownloadPolicy.isSupported("http://example.com/a.pdf"));
        assertFalse(DownloadPolicy.isSupported("blob:https://example.com/id"));
        assertFalse(DownloadPolicy.isSupported("data:application/pdf;base64,AA"));
        assertFalse(DownloadPolicy.isSupported(null));
    }

    @Test public void downloadFilenameSanitized() {
        assertEquals("download", DownloadPolicy.safeFileName(null));
        assertEquals("download", DownloadPolicy.safeFileName("   "));
        assertEquals("a_b_c.apk", DownloadPolicy.safeFileName("a/b\\c.apk"));
        assertEquals("file_.txt", DownloadPolicy.safeFileName("file?.txt"));
        assertTrue(DownloadPolicy.safeFileName(repeat('x', 300) + ".pdf").length() <= 180);
        assertTrue(DownloadPolicy.safeFileName(repeat('x', 300) + ".pdf").endsWith(".pdf"));
    }

    private static String repeat(char c, int n) {
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) sb.append(c);
        return sb.toString();
    }
}
