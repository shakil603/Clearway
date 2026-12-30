package app.clearway.shield.ui;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

import app.clearway.shield.MainActivity;
import app.clearway.shield.R;
import app.clearway.shield.browser.BrowserTab;

import static org.junit.Assert.*;

/** Launches the real activity and exercises the shell paths that used to be untested. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w412dp-h892dp-xhdpi")
public class ShellTest {

    private void render(View v, String name) throws Exception {
        int w = 822, h = 1780;
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        File dir = new File("ui-renders");
        if (!dir.exists()) dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    @Test public void activityLaunchesAndNavigates() throws Exception {
        try (ActivityController<MainActivity> controller =
                     Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            assertNotNull(a.tab());
            assertTrue(a.tab().isHome());
            assertEquals(1, a.tabCount());

            // settings overlay opens and closes
            a.settings();
            a.onBackPressed();
            a.history();
            a.onBackPressed();
            a.bookmarks();
            a.onBackPressed();
            a.downloads();
            a.onBackPressed();

            // new tabs, incognito, tab grid
            a.newTab();
            assertEquals(2, a.tabCount());
            a.newIncognitoTab();
            assertTrue(a.incognito());
            assertEquals(1, a.incognitoCount());
            a.showTabs();
            render(a.findViewById(android.R.id.content), "09-tab-grid");
            a.done();
            a.closeIncognito();
            assertEquals(0, a.incognitoCount());

            // open a URL then go home
            a.open("https://example.com/");
            assertFalse(a.tab().isHome());
            a.onBackPressed();
            a.bookmarked();
            a.reload();
            a.startFind();
            a.onBackPressed();
            a.open("https://www.wikipedia.org/");
            render(a.findViewById(android.R.id.content), "10-browsing-toolbar");
            a.goHomeForTest();
            render(a.findViewById(android.R.id.content), "12-browser-home");
        }
    }

    @Test public void tabGridRenders() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        Context c = new android.view.ContextThemeWrapper(app, R.style.AppTheme);
        RenderTest.FakeNav nav = new RenderTest.FakeNav(c);
        List<BrowserTab> tabs = new ArrayList<>();
        TabGrid.Controller ctl = new TabGrid.Controller() {
            @Override public List<BrowserTab> tabs(boolean incognito) { return tabs; }
            @Override public boolean incognitoMode() { return false; }
            @Override public int activeId() { return 1; }
            @Override public void select(int id) {}
            @Override public void close(int id) {}
            @Override public void closeAll() {}
            @Override public void newTabFromGrid(boolean incognito) {}
            @Override public void switchMode(boolean incognito) {}
            @Override public void menu(View anchor) {}
            @Override public void done() {}
        };
        // empty state must not crash
        render(TabGrid.build(nav, ctl), "11-tab-grid-empty");

        // overflow menu panel
        android.widget.PopupWindow pw = new android.widget.PopupWindow();
        View menu = BrowserMenu.build(nav, new MenuStub(), pw);
        int w = Ui.dp(c, 300);
        menu.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(Ui.dp(c, 700), View.MeasureSpec.AT_MOST));
        menu.layout(0, 0, w, menu.getMeasuredHeight());
        Bitmap b = Bitmap.createBitmap(w, menu.getMeasuredHeight(), Bitmap.Config.ARGB_8888);
        menu.draw(new Canvas(b));
        File dir = new File("ui-renders");
        if (!dir.exists()) dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, "13-menu.png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    static final class MenuStub implements BrowserMenu.Actions {
        @Override public void forward() {}
        @Override public void bookmark() {}
        @Override public boolean bookmarked() { return true; }
        @Override public void downloads() {}
        @Override public void pageInfo() {}
        @Override public void reload() {}
        @Override public void newTab() {}
        @Override public void newIncognitoTab() {}
        @Override public void addToGroup() {}
        @Override public void history() {}
        @Override public void deleteData() {}
        @Override public void bookmarks() {}
        @Override public void recentTabs() {}
        @Override public void settings() {}
        @Override public void customizeHome() {}
        @Override public void help() {}
        @Override public void findInPage() {}
        @Override public void desktopSite() {}
        @Override public boolean desktopMode() { return false; }
        @Override public void openInChrome() {}
        @Override public void compatibility() {}
        @Override public void pageTools() {}
        @Override public void share() {}
        @Override public void addToHome() {}
        @Override public void exit() {}
    }
}
