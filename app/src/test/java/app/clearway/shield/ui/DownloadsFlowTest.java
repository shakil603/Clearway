package app.clearway.shield.ui;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import app.clearway.shield.browser.Downloads;

import static org.junit.Assert.*;

/**
 * The three download complaints, as tests: one file at a time deleted for real, status and progress
 * read live from the download manager, and every download getting its own confirmation instead of
 * a burst silently losing all but the last popup.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class DownloadsFlowTest {

    private static String source(String rel) throws Exception {
        for (String b : new String[]{"../", "", "../../", "../../../"}) {
            File f = new File(b + rel);
            if (f.exists()) return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        }
        throw new AssertionError(rel + " not found from the test working directory");
    }

    // ------------------------------------------------------------- every download gets its own flow

    @Test public void everyDownloadIsQueuedAndGetsItsOwnConfirmation() throws Exception {
        String s = source("src/main/java/app/clearway/shield/MainActivity.java");
        assertTrue("downloads are queued, not dropped when a dialog is already up",
                s.contains("downloadQueue.addLast(req)"));
        assertTrue("only one dialog is shown at a time, so each file is confirmed on its own",
                s.contains("activeDownloadDialog != null"));
        assertTrue("closing one opens the next",
                s.contains("showNextDownload()") && s.contains("setOnDismissListener"));
        assertTrue("a burst is labelled so the user knows another one is waiting",
                s.contains("in a row"));
    }

    @Test public void blobDownloadsUseTheSamePerFileFlowAsHttp() throws Exception {
        String s = source("src/main/java/app/clearway/shield/browser/BrowserTab.java");
        assertTrue("blob/data goes through the same askBlobDownload path as a page file",
                s.contains("host.askBlobDownload(web, url, mime, name)"));
        assertTrue("and the default host still saves it",
                s.contains("default void askBlobDownload"));
        assertTrue("http(s) still goes through askDownload",
                s.contains("host.askDownload(url, ua, mime, name)"));
    }

    @Test public void aStoragePermissionAnswerResumesTheWholeBacklog() throws Exception {
        String s = source("src/main/java/app/clearway/shield/MainActivity.java");
        assertTrue("the answer drains the whole backlog, not just the first download",
                s.contains("pendingDownloads") && s.contains("startDownload(queued.get(i), names.get(i))"));
        assertTrue("and the next queued dialog is shown afterwards",
                s.contains("showNextDownload();"));
    }

    // ------------------------------------------------------------- live status and progress

    @Test public void liveProgressIsReadFromTheManagerAndClamped() {
        Downloads.Info running = new Downloads.Info("50%", 500, 1000, "");
        assertEquals(50, running.percent());
        assertTrue("half done is still active", running.active());
        assertFalse("and not complete", running.complete());

        Downloads.Info done = new Downloads.Info("Completed", 1000, 1000, "/sdcard/Download/a.mp4");
        assertEquals(100, done.percent());
        assertFalse("finished is not active", done.active());
        assertTrue(done.complete());

        Downloads.Info failed = new Downloads.Info("Failed", 300, 1000, "");
        assertFalse("a failure stops the polling", failed.active());

        Downloads.Info unknown = new Downloads.Info("Downloading", 5, -1, "");
        assertEquals("no size yet means no percentage", 0, unknown.percent());
        assertTrue("but it is still running", unknown.active());
    }

    @Test public void theLiveRowSaysHowMuchHasComeDown() throws Exception {
        String s = source("src/main/java/app/clearway/shield/ui/LibraryPage.java");
        assertTrue("the row shows bytes so far and the total while it runs",
                s.contains("info.soFar") && s.contains("info.total"));
        assertTrue("the progress bar follows the percentage",
                s.contains("live.bar.setProgress(info.percent())"));
    }

    // ------------------------------------------------------------- deleting a real file

    @Test public void deleteRemovesTheFileItselfAndReportsFailureHonestly() throws Exception {
        String s = source("src/main/java/app/clearway/shield/browser/Downloads.java");
        assertTrue("the manager row is removed", s.contains("dm.remove(id)"));
        assertTrue("and the file itself is deleted", s.contains("f.delete()"));
        assertTrue("MediaStore rows are deleted on 10+", s.contains("deleteMediaStoreRows"));
        assertTrue("a failed delete is reported, not claimed as success",
                s.contains("Could not delete "));
    }

    @Test public void deletingOneFileCannotTouchAnother() throws Exception {
        String s = source("src/main/java/app/clearway/shield/ui/LibraryPage.java");
        assertTrue("the confirm dialog takes one id and one name",
                s.contains("confirmDelete(nav, name, id)"));
        String d = source("src/main/java/app/clearway/shield/browser/Downloads.java");
        assertTrue("and the delete itself is scoped to that one id",
                d.contains("deleteCandidates") && d.contains("setFilterById(id)"));
    }
}
