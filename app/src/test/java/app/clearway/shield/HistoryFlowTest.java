package app.clearway.shield;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

/** Which tab closures are allowed to leave a "Jump back in" row (1.3.3). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class HistoryFlowTest {

    @Test public void onlyACloseTheUserMadeInANormalTabIsListed() {
        assertTrue("a closed normal tab with history on",
                MainActivity.recordsClosedTab(false, true));
        assertFalse("incognito leaves nothing behind",
                MainActivity.recordsClosedTab(true, true));
        assertFalse("with history switched off, nothing is recorded",
                MainActivity.recordsClosedTab(false, false));
    }
}
