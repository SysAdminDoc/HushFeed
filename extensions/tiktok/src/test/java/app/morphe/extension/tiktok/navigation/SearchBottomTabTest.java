package app.morphe.extension.tiktok.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;

import java.util.concurrent.atomic.AtomicInteger;

/** Search in the bottom bar: a sixth tab after Profile opens TikTok's search, and TikTok's tabs stay put (#558). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SearchBottomTabTest {
    private static final int HOME_ID = 0x7f0a4b89;

    private ActivityController<Activity> owner;
    private Activity activity;
    private LinearLayout bar;
    private SearchInsteadOfHomeTest.FakeTab home;
    private SearchInsteadOfHomeTest.FakeTab inbox;
    private SearchInsteadOfHomeTest.FakeTab profile;
    private final AtomicInteger homeTaps = new AtomicInteger();

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        HomeTabSettingsShortcut.resetForTests();
        ReflectionHelpers.setStaticField(SettingsStatus.class, "feedNavigationEnabled", true);
        owner = Robolectric.buildActivity(Activity.class).setup().visible();
        activity = owner.get();
        Utils.setContext(activity);
        PausedProcess.set(false);
        FrameLayout content = new FrameLayout(activity);
        // TikTok's bar on 48.2.3: a horizontal LinearLayout, each tab 0 wide with a weight of 1.
        bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        content.addView(bar, new FrameLayout.LayoutParams(-1, 138, Gravity.BOTTOM));
        activity.setContentView(content);
        fillBar();
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.4.2:qmz", HOME_ID);
        Settings.SEARCH_BOTTOM_TAB.save(true);
    }

    /** What TikTok does each time it builds the bar: clear it, then one cell per tab. */
    private void fillBar() {
        bar.removeAllViews();
        home = tab("Home");
        home.setId(HOME_ID);
        home.setOnClickListener(view -> homeTaps.incrementAndGet());
        inbox = tab("Inbox");
        profile = tab("Profile");
        idle();
    }

    private SearchInsteadOfHomeTest.FakeTab tab(String name) {
        SearchInsteadOfHomeTest.FakeTab tab = new SearchInsteadOfHomeTest.FakeTab(activity);
        tab.title.setText(name);
        bar.addView(tab, new LinearLayout.LayoutParams(0, -1, 1f));
        return tab;
    }

    @After public void tearDown() {
        PausedProcess.set(false);
        HomeTabSettingsShortcut.resetForTests();
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.4.2:qmz", 0);
        ReflectionHelpers.setStaticField(SettingsStatus.class, "feedNavigationEnabled", false);
        Settings.SEARCH_BOTTOM_TAB.resetToDefault();
        Settings.SEARCH_INSTEAD_OF_HOME.resetToDefault();
        owner.pause().stop().destroy();
    }

    @Test public void theSearchTabComesAfterProfileAndOpensTikToksSearch() {
        installAndResume();

        View search = assertTabsThenSearch();
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) search.getLayoutParams();
        assertEquals("the tab doesn't take an even share of the bar", 1f, params.weight, 0f);
        assertEquals(0, params.width);
        assertTrue("the tab was never laid out", search.getWidth() > 0);
        assertEquals("the tabs don't share the bar evenly", home.getWidth(), search.getWidth(), 1);
        assertEquals("Search", String.valueOf(search.getContentDescription()));

        assertTrue(search.performClick());
        Intent opened = Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();
        assertNotNull("a tap opened nothing", opened);
        assertEquals(Intent.ACTION_VIEW, opened.getAction());
        Uri page = opened.getData();
        assertNotNull(page);
        assertEquals("snssdk1233", page.getScheme());
        assertEquals("search", page.getHost());
        assertEquals("search opened outside TikTok", activity.getPackageName(), opened.getPackage());
        assertEquals("the tap reached Home", 0, homeTaps.get());
    }

    @Test public void aBarTikTokRebuiltGetsTheTabBackAtTheEnd() {
        installAndResume();
        View first = assertTabsThenSearch();

        fillBar();
        layoutPass();
        assertSame("a second Search tab was built", first, assertTabsThenSearch());

        // A tab TikTok adds after the Search tab pushes it back to the end, once.
        SearchInsteadOfHomeTest.FakeTab late = tab("Shop");
        layoutPass();
        layoutPass();
        assertEquals(5, bar.getChildCount());
        assertSame(late, bar.getChildAt(3));
        assertSame(first, bar.getChildAt(4));
    }

    @Test public void offPausedOrWithSearchInsteadOfHomeTheBarIsTikToksOwn() {
        installAndResume();
        assertTabsThenSearch();

        Settings.SEARCH_BOTTOM_TAB.save(false);
        layoutPass();
        assertOnlyTikToksTabs();

        Settings.SEARCH_BOTTOM_TAB.save(true);
        layoutPass();
        assertTabsThenSearch();

        PausedProcess.set(true);
        layoutPass();
        assertOnlyTikToksTabs();
        PausedProcess.set(false);

        Settings.SEARCH_INSTEAD_OF_HOME.save(true);
        layoutPass();
        assertOnlyTikToksTabs();
    }

    /**
     * The switch is flipped in Hushfeed's settings, a window of its own over TikTok's. Coming back
     * resumes the main window, and that alone adds or takes away the tab, with no restart and
     * without waiting for TikTok to lay the bar out again.
     */
    @Test public void theSwitchTakesEffectWhenTikTokComesBackWithoutARestart() {
        installAndResume();
        assertTabsThenSearch();

        owner.pause();
        Settings.SEARCH_BOTTOM_TAB.save(false);
        owner.resume();
        assertOnlyTikToksTabs();

        owner.pause();
        Settings.SEARCH_BOTTOM_TAB.save(true);
        owner.resume();
        assertTabsThenSearch();
    }

    @Test public void theTabLooksLikeTikToksUnselectedTabs() {
        home.setSelected(true);
        home.title.setTextColor(0xFFFFFFFF);
        inbox.title.setTextColor(0xFF8A8A8A);
        profile.title.setTextColor(0xFF8A8A8A);
        installAndResume();
        SearchBottomTab.Cell search = (SearchBottomTab.Cell) assertTabsThenSearch();

        preDraw();
        assertEquals("Search", search.name.getText().toString());
        assertEquals("the name took the selected tab's colour", 0xFF8A8A8A, search.name.getCurrentTextColor());
        assertEquals("the magnifier isn't the name's colour", 0xFF8A8A8A, search.glyph.getColor());
        assertEquals(profile.title.getTextSize(), search.name.getTextSize(), 0f);

        // Hide the bottom tab names takes TikTok's names away: the Search tab's goes too.
        inbox.title.setVisibility(View.GONE);
        profile.title.setVisibility(View.GONE);
        preDraw();
        assertEquals(View.GONE, search.name.getVisibility());
    }

    /**
     * TikTok's Create is the same kind of tab view with no name view. With Friends taken off it's
     * the first tab that isn't selected, and the Search tab copied nothing from it: a dark grey
     * name at the text view's own size, down at the cell's foot (#855). It takes the look and the
     * baseline of a tab with a name, Floating pill's shorter bar included.
     */
    /** #732: TikTok's tabs wear the picked color through a layer, which the copied name can't see. */
    @Test public void aBottomBarColorReachesTheAddedTabToo() {
        installAndResume();
        home.setSelected(true);
        inbox.title.setTextColor(0x99FFFFFF);
        preDraw();
        SearchBottomTab.Cell cell = SearchBottomTab.cellForTests();
        assertEquals(0x99FFFFFF, cell.name.getCurrentTextColor());
        try {
            Settings.COLOR_BOTTOM_BAR.save("#123456");
            preDraw();
            assertEquals(0x99123456, cell.name.getCurrentTextColor());
            assertEquals(0x99123456, cell.glyph.getColor());
        } finally {
            Settings.COLOR_BOTTOM_BAR.resetToDefault();
        }
        preDraw();
        assertEquals(0x99FFFFFF, cell.name.getCurrentTextColor());
        assertEquals(0x99FFFFFF, cell.glyph.getColor());
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void theNameMatchesANamedTabWhenCreateComesFirst() {
        bar.removeAllViews();
        home = tab("Home");
        home.setId(HOME_ID);
        CreateTab create = new CreateTab(activity);
        bar.addView(create, new LinearLayout.LayoutParams(0, -1, 1f));
        inbox = tab("Inbox");
        profile = tab("Profile");
        home.setSelected(true);
        for (SearchInsteadOfHomeTest.FakeTab tab : new SearchInsteadOfHomeTest.FakeTab[]{home, inbox, profile}) {
            tab.title.setTextColor(0xFFFFFFFF);
            tab.title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 30f);
            tab.title.setTypeface(Typeface.DEFAULT_BOLD);
            tab.title.setLetterSpacing(0.02f);
            tab.title.setIncludeFontPadding(false);
            // TikTok's names sit a little above the bar's foot.
            ((FrameLayout.LayoutParams) tab.title.getLayoutParams()).bottomMargin = 18;
        }
        installAndResume();
        SearchBottomTab.Cell search = (SearchBottomTab.Cell) bar.getChildAt(bar.getChildCount() - 1);
        assertSame(SearchBottomTab.cellForTests(), search);

        frames();
        assertEquals("the name took Create's empty look", 0xFFFFFFFF, search.name.getCurrentTextColor());
        assertEquals(inbox.title.getTextSize(), search.name.getTextSize(), 0.01f);
        assertSame(inbox.title.getTypeface(), search.name.getTypeface());
        assertEquals(inbox.title.getLetterSpacing(), search.name.getLetterSpacing(), 0f);
        assertEquals("the name isn't on the other names' line", baselineIn(inbox.title),
                baselineIn(search.name));
        assertEquals("the magnifier isn't the names' colour", 0xFFFFFFFF, search.glyph.getColor());

        // The Floating pill's bar is shorter, and TikTok's names sit higher in it.
        bar.getLayoutParams().height = 118;
        bar.requestLayout();
        frames();
        assertEquals(118, inbox.getHeight());
        assertEquals("the name dropped below the pill's names", baselineIn(inbox.title),
                baselineIn(search.name));
        assertTrue("the name spills past the bar", search.name.getBottom() <= search.getHeight());
    }

    /** A few frames: each lays the window out, then runs the checks made before it draws. */
    private void frames() {
        for (int frame = 0; frame < 4; frame++) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(17));
            View root = activity.getWindow().getDecorView();
            root.measure(View.MeasureSpec.makeMeasureSpec(root.getWidth(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(root.getHeight(), View.MeasureSpec.EXACTLY));
            root.layout(root.getLeft(), root.getTop(), root.getRight(), root.getBottom());
            preDraw();
        }
        idle();
    }

    /** Where [text]'s baseline is in its tab, which sits at the bar's top like every tab. */
    private static int baselineIn(android.widget.TextView text) {
        assertTrue("the name was never laid out", text.getHeight() > 0);
        return text.getTop() + text.getBaseline();
    }

    /** TikTok's Create on 48.4.2: the tab view's own class, an icon and no name view. */
    public static final class CreateTab extends FrameLayout {
        final ImageView icon;

        public CreateTab(android.content.Context context) {
            super(context);
            icon = new ImageView(context);
            addView(icon, new LayoutParams(0, 0, Gravity.CENTER));
        }

        public ImageView getTabIcon() {
            return icon;
        }

        public android.widget.TextView getTabTitleView() {
            return null;
        }
    }

    private View assertTabsThenSearch() {
        assertEquals("the bar isn't TikTok's three tabs and Search", 4, bar.getChildCount());
        assertSame(home, bar.getChildAt(0));
        assertSame(inbox, bar.getChildAt(1));
        assertSame(profile, bar.getChildAt(2));
        View search = bar.getChildAt(3);
        assertSame(SearchBottomTab.cellForTests(), search);
        return search;
    }

    private void assertOnlyTikToksTabs() {
        assertEquals(3, bar.getChildCount());
        assertSame(home, bar.getChildAt(0));
        assertSame(inbox, bar.getChildAt(1));
        assertSame(profile, bar.getChildAt(2));
    }

    @Test public void aBarOfAnotherShapeIsLeftAlone() {
        assertNull(SearchBottomTab.bar(null));
        FrameLayout other = new FrameLayout(activity);
        View tab = new View(activity);
        other.addView(tab);
        assertNull("a bar that isn't a LinearLayout took a tab", SearchBottomTab.bar(tab));
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        View cell = new View(activity);
        column.addView(cell);
        assertNull("a vertical layout took a tab", SearchBottomTab.bar(cell));
    }

    private void installAndResume() {
        HomeTabSettingsShortcut.install(activity);
        owner.pause().resume();
        idle();
    }

    private void layoutPass() {
        activity.getWindow().getDecorView().getViewTreeObserver().dispatchOnGlobalLayout();
        idle();
    }

    private void preDraw() {
        activity.getWindow().getDecorView().getViewTreeObserver().dispatchOnPreDraw();
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
}
