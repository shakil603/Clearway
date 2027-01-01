package app.clearway.shield.data;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import app.clearway.shield.browser.Downloads;

import static org.junit.Assert.*;

/**
 * The complaint: "Clear download list" removed the entries and their source links with them, so a
 * download cleared by mistake could neither be restored nor fetched again. Clearing is a view change,
 * so it has to be reversible, and the screen has to say which of its actions touch the file.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class DownloadsRecoveryTest {

    private Store store() {
        return new Store(RuntimeEnvironment.getApplication());
    }

    private static JSONObject row(long id, String name, String url) throws Exception {
        JSONObject o = new JSONObject();
        o.put("id", id); o.put("n", name); o.put("u", url); o.put("m", ""); o.put("s", 1024);
        return o;
    }

    @Test public void clearingTheListKeepsTheRecordsRecoverable() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Store s = new Store(c);
        s.recordDownload(7, "video-a.mkv", "https://site.example/a.mkv", "video/x-matroska", 900);
        s.recordDownload(8, "video-b.mp4", "https://site.example/b.mp4", "video/mp4", 800);
        assertEquals(2, s.downloads().length());
        assertEquals("nothing is in the undo list yet", 0, s.clearedDownloads().length());

        s.clearDownloads();
        assertEquals("the list is empty", 0, s.downloads().length());
        assertEquals("but the records, including their source URLs, survived",
                2, s.clearedDownloads().length());
        JSONObject first = s.clearedDownloads().optJSONObject(0);
        assertTrue("the url is what makes re-downloading possible",
                first.optString("u").contains("site.example"));

        assertEquals("undo puts them back", 2, s.restoreDownloads());
        assertEquals(2, s.downloads().length());
        assertEquals("and the undo list is drained", 0, s.clearedDownloads().length());
    }

    @Test public void restoringTwiceDoesNotDuplicateARecord() throws Exception {
        Store s = store();
        s.recordDownload(11, "one.mkv", "https://site.example/one", "", 10);
        s.clearDownloads();
        assertEquals(1, s.restoreDownloads());
        assertEquals(0, s.restoreDownloads());
        assertEquals(1, s.downloads().length());
    }

    @Test public void removingOneRecordLeavesTheOthersAlone() throws Exception {
        Store s = store();
        s.recordDownload(21, "keep.mkv", "https://site.example/keep", "", 10);
        s.recordDownload(22, "hide.mkv", "https://site.example/hide", "", 10);
        s.removeDownload(22, null);
        assertEquals(1, s.downloads().length());
        assertEquals("kept entry", "keep.mkv", s.downloads().optJSONObject(0).optString("n"));
        assertEquals(1, s.clearedDownloads().length());
        assertEquals("hidden entry waits in the undo list", "hide.mkv",
                s.clearedDownloads().optJSONObject(0).optString("n"));
    }

    @Test public void locallySavedFilesAreKeyedByNameBecauseTheyHaveNoDownloadId() throws Exception {
        Store s = store();
        s.recordDownload(-1, "photo.png", "blob", "image/png", 10);
        s.removeDownload(-1, "photo.png");
        assertEquals(0, s.downloads().length());
        assertEquals(1, s.clearedDownloads().length());
        assertEquals("a name-only record is still recoverable", "photo.png",
                s.clearedDownloads().optJSONObject(0).optString("n"));
        assertEquals(1, s.restoreDownloads());
    }

    @Test public void forgettingTheUndoListIsTheOnlyIrreversibleAction() throws Exception {
        Store s = store();
        s.recordDownload(31, "gone.mkv", "https://site.example/gone", "", 10);
        s.clearDownloads();
        assertEquals(1, s.clearedDownloads().length());
        s.forgetClearedDownloads();
        assertEquals(0, s.clearedDownloads().length());
        assertEquals("and the visible list is still empty, as the user asked", 0, s.downloads().length());
    }

    @Test public void theUndoListIsBoundedSoItCannotGrowForever() throws Exception {
        Store s = store();
        JSONArray big = new JSONArray();
        for (int i = 0; i < 260; i++) big.put(row(100 + i, "f" + i + ".mp4", "https://site.example/" + i));
        s.replaceDownloads(new JSONArray(), big);
        assertTrue("capped", s.clearedDownloads().length() <= 200);
        s.replaceDownloads(new JSONArray(), big);
        assertEquals("still capped, and repeats are de-duplicated", 200, s.clearedDownloads().length());
    }

    // ------------------------------------------------------------------ the recovery scan

    @Test public void recoveryPutsBackOnlyWhatIsMissingFromTheList() throws Exception {
        JSONArray existing = new JSONArray();
        existing.put(row(1, "already.mkv", "https://site.example/already"));
        existing.put(row(-1, "photo.png", "blob"));
        List<Downloads.Row> found = new ArrayList<>(Arrays.asList(
                new Downloads.Row(1, "already.mkv", "https://site.example/already", 10, "Completed"),
                new Downloads.Row(2, "lost.mkv", "https://site.example/lost", 20, "Completed"),
                new Downloads.Row(3, "photo.png", "blob", 30, "Completed")));
        JSONArray plan = Downloads.planReimport(existing, found);
        assertEquals("an entry listed by id, or by name, is not added twice", 1, plan.length());
        assertEquals("lost.mkv", plan.optJSONObject(0).optString("n"));
        assertEquals("the source link comes back with it",
                "https://site.example/lost", plan.optJSONObject(0).optString("u"));
    }

    @Test public void recoveryRecognisesTheSameFileUnderItsNameToo() throws Exception {
        JSONArray existing = new JSONArray();
        existing.put(row(-1, "same.png", "blob"));
        List<Downloads.Row> found = new ArrayList<>(Arrays.asList(
                new Downloads.Row(9, "same.png", "https://site.example/same.png", 5, "Completed"),
                new Downloads.Row(10, "", "https://site.example/unnamed", 5, "Completed")));
        assertEquals("a name match counts as the same download", 0,
                Downloads.planReimport(existing, found).length());
    }

    @Test public void recoveryHandlesEmptyInputWithoutBreaking() {
        assertEquals(0, Downloads.planReimport(new JSONArray(), null).length());
        assertEquals(0, Downloads.planReimport(null, new ArrayList<Downloads.Row>()).length());
    }

    @Test public void statusWordingsAreSharedByTheRowAndTheScan() {
        assertEquals("Completed", Downloads.labelForStatus(8, 0, 0));
        assertEquals("Failed", Downloads.labelForStatus(16, 0, 0));
        assertEquals("Paused", Downloads.labelForStatus(4, 0, 0));
        assertEquals("Pending", Downloads.labelForStatus(1, 0, 0));
        assertEquals("running shows a percentage", "50%", Downloads.labelForStatus(2, 500, 1000));
        assertEquals("with no size yet, say what it is doing", "Downloading",
                Downloads.labelForStatus(2, 0, 0));
    }

    // ------------------------------------------------------------------ what the screen offers

    private static String source(String rel) throws Exception {
        for (String b : new String[]{"../", "", "../../", "../../../"}) {
            File f = new File(b + rel);
            if (f.exists()) return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        }
        throw new AssertionError(rel + " not found from the test working directory");
    }

    @Test public void theScreenOffersRecoveryUndoAndHonestLabels() throws Exception {
        String s = source("src/main/java/app/clearway/shield/ui/LibraryPage.java");
        String body = s.substring(s.indexOf("public static View downloads(Nav nav)"));
        assertTrue("there must be a way to re-read the system download list",
                body.contains("Recover downloads still on this device"));
        assertTrue("a clear must be undoable from the same screen", body.contains("Undo - put "));
        assertTrue("removing an entry says the file stays", body.contains("Remove from list (file stays)"));
        assertTrue("cancelling says the partial file is discarded",
                body.contains("Cancel this download") && body.contains("discards the part"));
        assertFalse("no control may pretend to hide a file while deleting it",
                body.contains("Cancel / remove from list"));
        assertTrue("a file the app cannot see is not offered for opening",
                body.contains("if (completed)") && body.contains("Show in system Downloads"));
        assertTrue("the note explains Android's own Trash for real deletion", body.contains("Trash"));
    }

    @Test public void choicesAreRowsNotAnUnreliableMessagePlusItemsMenu() throws Exception {
        String s = source("src/main/java/app/clearway/shield/ui/LibraryPage.java");
        String body = s.substring(s.indexOf("public static View downloads(Nav nav)"));
        assertFalse("listItems() menus hid their options on some devices", body.contains(".setItems("));
        assertTrue("options go into one custom view", body.contains(".setView(scroll)"));
    }

    @Test public void aFinishedFileIsNeverOfferedForCancelling() throws Exception {
        String s = source("src/main/java/app/clearway/shield/ui/LibraryPage.java");
        assertTrue("cancel is only offered from a live status, not from a stored one",
                s.contains("info.active()") && s.contains("if (active)"));
        assertTrue("and the gate is the same helper the clear dialog uses",
                s.contains("private static boolean isActive(String status)"));
    }

    @Test public void theScreenOffersADeleteButtonForEachRow() throws Exception {
        String s = source("src/main/java/app/clearway/shield/ui/LibraryPage.java");
        String body = s.substring(s.indexOf("public static View downloads(Nav nav)"));
        assertTrue("each row has its own delete control",
                body.contains("Ui.iconButton(c, R.drawable.ic_delete"));
        assertTrue("the confirm dialog names the file and says what it deletes",
                body.contains("Delete this file")
                        && body.contains("Deletes just this one file from your device and removes its entry"));
    }

    @Test public void theScreenPollsLiveStatusWhileItIsOpen() throws Exception {
        String s = source("src/main/java/app/clearway/shield/ui/LibraryPage.java");
        String body = s.substring(s.indexOf("public static View downloads(Nav nav)"));
        assertTrue("live rows carry a status and a progress bar",
                body.contains("private static final class LiveRow") && body.contains("ProgressBar"));
        assertTrue("the manager is re-read while the screen is attached",
                body.contains("scheduleRefresh") && body.contains("onViewDetachedFromWindow"));
    }

    @Test public void deletingAFileForgetsItsRecordEverywhere() throws Exception {
        Store s = store();
        s.recordDownload(41, "gone.mkv", "https://site.example/gone", "", 10);
        s.recordDownload(42, "keep.mkv", "https://site.example/keep", "", 10);
        s.clearDownloads();                       // both records go to the undo list
        assertEquals(2, s.clearedDownloads().length());
        s.deleteDownloadRecord(41, "gone.mkv");
        assertEquals("the deleted file is not in the visible list", 0, s.downloads().length());
        assertEquals("and it is gone from the undo list too", 1, s.clearedDownloads().length());
        assertEquals("keep.mkv", s.clearedDownloads().optJSONObject(0).optString("n"));
        assertEquals("a deleted file cannot be restored", 1, s.restoreDownloads());
        assertEquals(1, s.downloads().length());
    }

    @Test public void aLocallySavedFileIsForgottenByName() throws Exception {
        Store s = store();
        s.recordDownload(-1, "photo.png", "blob", "image/png", 10);
        s.deleteDownloadRecord(-1, "photo.png");
        assertEquals(0, s.downloads().length());
        assertEquals(0, s.clearedDownloads().length());
    }

    @Test public void deletingOneRecordLeavesTheOthersAlone() throws Exception {
        Store s = store();
        s.recordDownload(51, "one.mkv", "https://site.example/one", "", 10);
        s.recordDownload(52, "two.mkv", "https://site.example/two", "", 10);
        s.deleteDownloadRecord(51, "one.mkv");
        assertEquals(1, s.downloads().length());
        assertEquals("two.mkv", s.downloads().optJSONObject(0).optString("n"));
    }

    @Test public void clearingDownloadsNoLongerThrowsTheRecordsAway() throws Exception {
        String s = source("src/main/java/app/clearway/shield/data/Store.java");
        assertTrue("clear must route through the trash",
                s.contains("replaceDownloads(new JSONArray(), downloads())"));
        assertFalse("the downloads key may not be dropped by a list action",
                s.contains("sp.edit().remove(\"downloads\").apply();"));
    }
}
