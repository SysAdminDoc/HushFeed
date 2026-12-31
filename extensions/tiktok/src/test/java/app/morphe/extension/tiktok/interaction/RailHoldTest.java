package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.blockauthor.CurrentVideoAuthor;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;
import org.robolectric.shadows.ShadowToast;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class RailHoldTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private final int[] menus = new int[1];

    @Before public void setUp() {
        reset();
    }

    @After public void tearDown() {
        reset();
    }

    private static void reset() {
        Settings.RAIL_HOLD_COMMENT.resetToDefault();
        Settings.RAIL_HOLD_SHARE.resetToDefault();
        Settings.RAIL_HOLD_FAVORITES.resetToDefault();
        Settings.LIKE_HOLD_REPOST.resetToDefault();
        Settings.HOLD_SAVE_TO_DOWNLOAD.resetToDefault();
        Settings.LONG_PRESS_ACTION.resetToDefault();
        Settings.EDGE_SEEK.resetToDefault();
        Settings.EDGE_SEEK_SECONDS.resetToDefault();
        RailHold.resetForTests();
        HookStatus.clear();
        // A video another test left playing would be the one the Favorites hold saves.
        try {
            java.lang.reflect.Method clear = CurrentVideoAuthor.class.getDeclaredMethod("resetForTests");
            clear.setAccessible(true);
            clear.invoke(null);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /**
     * The Share button in its rail. A long press nobody takes falls through to the context menu,
     * which asks the button's parent, and on the phone there always is one.
     */
    private View button() {
        FrameLayout rail = new FrameLayout(RuntimeEnvironment.getApplication());
        View button = new View(RuntimeEnvironment.getApplication());
        button.setLongClickable(true);
        rail.addView(button);
        return button;
    }

    /** TikTok's own long press on Share, the menu it opens counted. */
    private View.OnLongClickListener menu(boolean handled) {
        return view -> {
            menus[0]++;
            return handled;
        };
    }

    @Test public void tikTokDecidesByDefault() {
        assertTrue("a press on Comment is still no hold", RailHold.commentStopsHold(true));
        assertTrue("nor one on Share", RailHold.shareStopsHold(true));
        assertTrue("nor one on Favorites", RailHold.favoritesStopsHold(true));
        assertFalse("a press elsewhere is left as it was", RailHold.commentStopsHold(false));
        assertFalse(RailHold.shareStopsHold(false));
        assertFalse(RailHold.favoritesStopsHold(false));
        assertFalse("Comment's emoji row opens", RailHold.skipCommentMenu());
        assertFalse("Favorites offers a collection", RailHold.skipFavoritesMenu());
    }

    /**
     * #661: accounts in TikTok's feed_speed_up_increase_priority test get a hold check that never
     * asks Share, Comment or Like, so a hold on one opened its menu and sped the video up too.
     */
    @Test public void tikToksHoldFirstTestReadsAsOff() {
        assertFalse("the hold still went ahead of the buttons",
                RailHold.buttonsBeforeHold(RailHold.HOLD_FIRST_GATE, true));
        assertTrue("the answer left no mark", HookStatus.report().toString().contains(RailHold.FAMILY));
        assertFalse("an account outside the test was changed",
                RailHold.buttonsBeforeHold(RailHold.HOLD_FIRST_GATE, false));
        assertTrue("another switch was answered", RailHold.buttonsBeforeHold("feed_speed_up_other", true));
        assertFalse(RailHold.buttonsBeforeHold("long_press_quick_comment", false));
    }

    @Test public void aPausedHushfeedLeavesTikToksHoldFirstTestOn() throws Exception {
        Class<?> pause = Class.forName("app.morphe.extension.shared.settings.HushfeedPause");
        Class<?> reason = Class.forName("app.morphe.extension.shared.settings.HushfeedPause$Reason");
        java.lang.reflect.Method pauseNow = pause.getDeclaredMethod("pauseForTests", reason);
        java.lang.reflect.Method resume = pause.getDeclaredMethod("resetForTests");
        pauseNow.setAccessible(true);
        resume.setAccessible(true);
        Object[] reasons = reason.getEnumConstants();
        try {
            pauseNow.invoke(null, reasons[reasons.length - 1]);
            assertTrue(RailHold.buttonsBeforeHold(RailHold.HOLD_FIRST_GATE, true));
        } finally {
            resume.invoke(null);
        }
        assertFalse(RailHold.buttonsBeforeHold(RailHold.HOLD_FIRST_GATE, true));
    }

    /**
     * #675: where TikTok gives a held Like nothing to do (no held-Like repost on the account), Like
     * told the hold check "not on me" without looking, so a hold on the heart was sped up. Its
     * question reads as yes, so Like looks where the press is; a paused Hushfeed leaves TikTok's no.
     */
    @Test public void likeLooksWhereThePressIsOnAccountsWithoutTheHeldRepost() throws Exception {
        assertTrue("an account with the held repost was changed", RailHold.likeChecksPress(1));
        assertTrue("Like still turned a press down without looking", RailHold.likeChecksPress(0));
        assertTrue("the answer left no mark", HookStatus.report().toString().contains(RailHold.FAMILY));
        Class<?> pause = Class.forName("app.morphe.extension.shared.settings.HushfeedPause");
        Class<?> reason = Class.forName("app.morphe.extension.shared.settings.HushfeedPause$Reason");
        java.lang.reflect.Method pauseNow = pause.getDeclaredMethod("pauseForTests", reason);
        java.lang.reflect.Method resume = pause.getDeclaredMethod("resetForTests");
        pauseNow.setAccessible(true);
        resume.setAccessible(true);
        Object[] reasons = reason.getEnumConstants();
        try {
            pauseNow.invoke(null, reasons[reasons.length - 1]);
            assertFalse("a paused Hushfeed changed TikTok's answer", RailHold.likeChecksPress(0));
            assertTrue(RailHold.likeChecksPress(1));
        } finally {
            resume.invoke(null);
        }
    }

    /** #675: the repost panel on a held Like comes with the switch on accounts TikTok leaves out. */
    @Test public void theSwitchGivesAHeldLikeTikToksRepostPanel() {
        assertFalse("off by default", RailHold.offersHeldRepost(false));
        assertTrue("an account TikTok gave it to keeps it", RailHold.offersHeldRepost(true));
        Settings.LIKE_HOLD_REPOST.save(true);
        assertTrue(RailHold.offersHeldRepost(false));
        app.morphe.extension.shared.settings.PausedProcess.set(true);
        try {
            assertFalse("a paused Hushfeed changed TikTok's answer", RailHold.offersHeldRepost(false));
        } finally {
            app.morphe.extension.shared.settings.PausedProcess.set(false);
        }
    }

    /** A video's cell on screen with the button column at its right edge, two 150 px buttons high. */
    private static final class Cell {
        final FrameLayout cell;
        final FrameLayout column;
        final View top;
        final View below;

        Cell(Activity activity) {
            cell = new FrameLayout(activity);
            column = new FrameLayout(activity);
            top = new View(activity);
            below = new View(activity);
            column.addView(top);
            column.addView(below);
            cell.addView(column);
            activity.addContentView(cell, new FrameLayout.LayoutParams(1080, 1920));
            cell.layout(0, 0, 1080, 1920);
            column.layout(900, 1000, 1080, 1400);
            top.layout(15, 0, 165, 150);
            below.layout(15, 170, 165, 320);
        }

        /** Whether a hold TikTok's check let through starts for a press at this height on the column. */
        boolean holdsAt(float y) {
            MotionEvent press = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 990, y, 0);
            try {
                return RailHold.holdStarts(1, cell, press);
            } finally {
                press.recycle();
            }
        }
    }

    /**
     * #675: TikTok's check looks for Like where it was laid out. With the avatar and Comments
     * hidden Like is the top button, and drawn higher to make room for a bar it answered for a
     * spot below itself, so a hold on the heart was sped up.
     */
    @Test public void aHoldNeverStartsOnLikeWhereItsDrawn() {
        Cell video = new Cell(Robolectric.setupActivity(Activity.class));
        Object owner = new Object();
        GestureActions.registerLikeView(owner, video.top);

        assertFalse("a press on Like where it was laid out was held", video.holdsAt(1075));
        assertTrue("a press over the column isn't one on Like", video.holdsAt(920));

        video.column.setTranslationY(-120);
        assertFalse("a press on the raised Like was held", video.holdsAt(920));
        assertTrue("the spot Like left is still Like's", video.holdsAt(1100));
        assertTrue("the kept press left no mark", HookStatus.report().toString().contains(RailHold.FAMILY));

        MotionEvent press = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 990, 1500, 0);
        assertFalse("a press TikTok turned down was held", RailHold.holdStarts(0, video.cell, press));
        press.recycle();

        video.column.setTranslationY(0);
        video.top.setPivotY(150);
        video.top.setPivotX(75);
        video.top.setScaleX(1.25f);
        video.top.setScaleY(1.25f);
        assertFalse("a press on the part a larger Like grew by was held", video.holdsAt(975));

        video.top.setVisibility(View.GONE);
        assertTrue("a hidden Like kept its spot", video.holdsAt(1075));
    }

    @Test public void aHeartInAnotherCellKeepsNoHoldFromStarting() {
        Activity activity = Robolectric.setupActivity(Activity.class);
        Cell before = new Cell(activity);
        Object owner = new Object();
        GestureActions.registerLikeView(owner, before.top);
        Cell video = new Cell(activity);
        assertTrue("another video's heart counted here", video.holdsAt(1075));
    }

    /** The other buttons are TikTok's to find until they're drawn away from where it looks. */
    @Test public void aRaisedShareIsNoPlaceForAHoldUnlessItsPicked() {
        Cell video = new Cell(Robolectric.setupActivity(Activity.class));
        RailHold.setShareLongClick(video.top, menu(true));
        RailHold.favoritesBound(video.below);

        assertTrue("TikTok's own answer on Share was changed", video.holdsAt(1075));

        video.column.setTranslationY(-120);
        assertFalse("a press on the raised Share was held", video.holdsAt(920));
        assertFalse("a press on the raised Favorites was held", video.holdsAt(1100));

        Settings.RAIL_HOLD_SHARE.save(true);
        assertTrue("Share is picked for the hold speed", video.holdsAt(920));
        video.top.performLongClick();
        assertEquals("Share's menu opened over its hold", 0, menus[0]);
        assertFalse("Favorites isn't picked", video.holdsAt(1100));
    }

    @Test public void aPausedHushfeedLeavesTikToksHoldOnLike() {
        Cell video = new Cell(Robolectric.setupActivity(Activity.class));
        Object owner = new Object();
        GestureActions.registerLikeView(owner, video.top);
        PausedProcess.set(true);
        try {
            assertTrue("a paused Hushfeed changed TikTok's answer", video.holdsAt(1075));
        } finally {
            PausedProcess.set(false);
        }
        assertFalse(video.holdsAt(1075));
    }

    @Test public void eachSwitchFreesOnlyItsOwnButton() {
        Settings.RAIL_HOLD_COMMENT.save(true);
        assertFalse("Comment holds", RailHold.commentStopsHold(true));
        assertTrue("Share keeps its menu", RailHold.shareStopsHold(true));
        assertTrue("and Favorites its offer", RailHold.favoritesStopsHold(true));
        Settings.RAIL_HOLD_COMMENT.save(false);
        Settings.RAIL_HOLD_SHARE.save(true);
        assertTrue(RailHold.commentStopsHold(true));
        assertFalse(RailHold.shareStopsHold(true));
        assertTrue(RailHold.favoritesStopsHold(true));
        Settings.RAIL_HOLD_SHARE.save(false);
        Settings.RAIL_HOLD_FAVORITES.save(true);
        assertTrue(RailHold.commentStopsHold(true));
        assertTrue(RailHold.shareStopsHold(true));
        assertFalse(RailHold.favoritesStopsHold(true));
    }

    @Test public void aMenuMethodSkipsOnlyForAPressTheCheckLetThrough() {
        Settings.RAIL_HOLD_COMMENT.save(true);
        Settings.RAIL_HOLD_FAVORITES.save(true);
        assertFalse("chosen, but the check turned the press down before asking the buttons",
                RailHold.skipCommentMenu());
        assertFalse(RailHold.skipFavoritesMenu());
        RailHold.commentStopsHold(true);
        assertTrue("held, so the emoji row stays shut", RailHold.skipCommentMenu());
        assertFalse("a pass on Comment leaves Favorites' offer alone", RailHold.skipFavoritesMenu());
        RailHold.favoritesStopsHold(true);
        assertTrue("held, so no collection is offered", RailHold.skipFavoritesMenu());

        RailHold.resetForTests();
        Settings.RAIL_HOLD_COMMENT.save(false);
        RailHold.commentStopsHold(true);
        assertFalse("Comment's switch is off, so its row opens", RailHold.skipCommentMenu());
    }

    @Test public void sharesMenuOpensUnlessTheHoldCheckLetItsPressThrough() {
        View share = button();
        RailHold.setShareLongClick(share, menu(true));
        assertTrue(share.performLongClick());
        assertEquals("TikTok's menu with the switch off", 1, menus[0]);

        Settings.RAIL_HOLD_SHARE.save(true);
        assertTrue(share.performLongClick());
        assertEquals("switched on, but the check turned the press down before asking the buttons", 2, menus[0]);

        RailHold.shareStopsHold(true);
        assertTrue("the long press is taken, so letting go is no tap", share.performLongClick());
        assertEquals("and the menu stays shut", 2, menus[0]);

        View other = button();
        RailHold.setShareLongClick(other, menu(false));
        Settings.RAIL_HOLD_SHARE.save(false);
        RailHold.shareStopsHold(true);
        assertFalse("TikTok's own answer comes back", other.performLongClick());
        assertEquals("Share's switch is off, so its menu opens", 3, menus[0]);
        RailHold.resetForTests();
        Settings.RAIL_HOLD_SHARE.save(true);
        RailHold.commentStopsHold(true);
        assertFalse("a pass on another button leaves Share's menu alone", other.performLongClick());
        assertEquals(4, menus[0]);
    }

    @Test public void aPassBelongsOnlyToThePressItWasFor() {
        Settings.RAIL_HOLD_COMMENT.save(true);
        assertEquals("the long-press timeout the window counts from", 500, ViewConfiguration.getLongPressTimeout());
        RailHold.commentStopsHold(true);
        // Favorites' offer, Comment's row, Share's long press behind a slow frame, the window's end.
        long elapsed = 0;
        for (long at : new long[]{200, 300, 900, 1500}) {
            ShadowSystemClock.advanceBy(at - elapsed, TimeUnit.MILLISECONDS);
            elapsed = at;
            assertTrue("still the same press " + at + " ms in", RailHold.skipCommentMenu());
        }
        ShadowSystemClock.advanceBy(1, TimeUnit.MILLISECONDS);
        assertFalse("a pass older than that was another press's", RailHold.skipCommentMenu());

        RailHold.commentStopsHold(true);
        Settings.RAIL_HOLD_COMMENT.save(false);
        assertFalse("switched off since, so the row opens", RailHold.skipCommentMenu());
    }

    @Test public void aDroppedHoldForgetsEveryPassAndStillDropsTikToksPost() {
        Settings.RAIL_HOLD_COMMENT.save(true);
        Settings.RAIL_HOLD_SHARE.save(true);
        Settings.RAIL_HOLD_FAVORITES.save(true);
        Handler handler = new Handler(Looper.getMainLooper());
        int[] started = {0};
        Runnable start = () -> started[0]++;
        handler.postDelayed(start, 300);
        RailHold.commentStopsHold(true);
        RailHold.shareStopsHold(true);
        RailHold.favoritesStopsHold(true);

        RailHold.holdDropped(handler, start);

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        assertEquals("TikTok's hold never starts", 0, started[0]);
        assertFalse("Comment's row opens", RailHold.skipCommentMenu());
        assertFalse("Favorites offers a collection", RailHold.skipFavoritesMenu());
        View share = button();
        RailHold.setShareLongClick(share, menu(true));
        share.performLongClick();
        assertEquals("Share's menu opens", 1, menus[0]);
    }

    /**
     * #780: TikTok's menu timer asks the hold check with the press placed on the whole screen and
     * its hold asks with it placed in the video, so near a side button one press could start both.
     * A press TikTok has set itself to hold gets no menu, by either of the ways a long press comes.
     */
    @Test public void aPressTikTokHoldsAtTheHoldSpeedOpensNoMenu() {
        int[] started = new int[1];
        Handler handler = new Handler(Looper.getMainLooper());
        Runnable start = () -> started[0]++;

        assertTrue(RailHold.holdPosted(handler, start, 300));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));

        assertEquals("the hold starts", 1, started[0]);
        assertTrue("the menu's timer opened it over the hold", GestureActions.onLongPress(900f));
        MotionEvent press = MotionEvent.obtain(SystemClock.uptimeMillis() - 500, SystemClock.uptimeMillis(),
                MotionEvent.ACTION_DOWN, 900f, 900f, 0);
        assertTrue("the mask's long press opened it over the hold", GestureActions.onLongPress(press));
        press.recycle();
    }

    /** Some accounts' second menu timer cancels the press before it opens the menu, so it must never be set. */
    @Test public void theSecondMenuTimerIsToldAHeldPressIsHeld() {
        assertFalse("no hold was set", RailHold.heldForMenu(false));
        assertTrue("TikTok's own yes is lost", RailHold.heldForMenu(true));

        Handler handler = new Handler(Looper.getMainLooper());
        Runnable start = () -> { };
        RailHold.holdPosted(handler, start, 300);
        assertTrue("the timer is set on a press the hold has", RailHold.heldForMenu(false));
        RailHold.holdDropped(handler, start);
        assertFalse("the press is over", RailHold.heldForMenu(false));
    }

    /**
     * #819: with the video under the gesture handle, holding the handle for Circle to Search
     * reached TikTok too, and the video's menu came up first. A press on the system's gesture
     * strip gets no hold speed, no menu timer, no long press and no menu. One above it still does.
     */
    @Test public void aHoldOnTheGestureHandleIsLeftToTheSystem() {
        Activity activity = Robolectric.setupActivity(Activity.class);
        Cell video = new Cell(activity);
        int bottom = video.cell.getRootView().getHeight();
        assertTrue("the window has no height to measure from", bottom > 200);
        GestureStrip.heightForTests = 60;
        HoldMenu.resetForTests();
        try {
            long now = SystemClock.uptimeMillis();
            MotionEvent handle = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 540, bottom - 20, 0);
            assertFalse("a hold on the handle played at the hold speed", RailHold.holdStarts(1, video.cell, handle));
            assertTrue("the menu timer was set on the handle", RailHold.heldForMenu(false));
            assertTrue("the timer's long press reached TikTok", GestureActions.onLongPress(900f));
            assertTrue("the detector's long press reached TikTok", GestureActions.onLongPress(handle));
            assertTrue("the menu opened for the handle", HoldMenu.alreadyOpen(new Dialog(activity)));
            handle.recycle();

            MotionEvent above = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 540, bottom - 200, 0);
            assertTrue("a hold above the strip lost its hold speed", RailHold.holdStarts(1, video.cell, above));
            assertFalse("a hold above the strip lost its menu timer", RailHold.heldForMenu(false));
            assertFalse("a hold above the strip lost its long press", GestureActions.onLongPress(900f));
            assertFalse("a hold above the strip lost its menu", HoldMenu.alreadyOpen(new Dialog(activity)));
            above.recycle();
        } finally {
            HoldMenu.resetForTests();
        }
    }

    @Test public void aPressTikTokDoesNotHoldStillOpensItsMenu() {
        assertFalse("no hold was set", GestureActions.onLongPress(900f));

        Handler handler = new Handler(Looper.getMainLooper());
        Runnable start = () -> { };
        RailHold.holdPosted(handler, start, 300);
        RailHold.holdDropped(handler, start);
        assertFalse("the last press's hold ended with it", GestureActions.onLongPress(900f));
    }

    /** A press whose end TikTok's listener never hears about doesn't keep the menu from the next ones. */
    @Test public void aHoldWhoseEndWasMissedLetsGoByItself() {
        RailHold.holdPosted(new Handler(Looper.getMainLooper()), () -> { }, 300);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
                Duration.ofMillis(300 + ViewConfiguration.getLongPressTimeout() + RailHold.GRACE_MS));
        assertFalse(GestureActions.onLongPress(900f));
    }

    /**
     * #433: holding TikTok's own save button downloads the video. TikTok's long press on it, the
     * one that offers a new collection, runs the save instead, and Favorites stops being a place
     * the hold speed starts, so one press never does both.
     */
    @Test @Config(sdk = 28, qualifiers = "en")
    public void aHoldOnFavoritesSavesTheVideoWhenAsked() {
        boolean wasEnabled = SettingsStatus.advancedDownloadsEnabled;
        try {
            SettingsStatus.advancedDownloadsEnabled = true;
            ShadowToast.reset();
            assertFalse("switched off, Favorites offers its collection", RailHold.skipFavoritesMenu());
            assertNull("and nothing is saved", ShadowToast.getTextOfLatestToast());

            Settings.HOLD_SAVE_TO_DOWNLOAD.save(true);
            assertTrue("the collection offer is skipped", RailHold.skipFavoritesMenu());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("and the save ran, which says so with no video here to save",
                    "No video selected. Open a video first.", ShadowToast.getTextOfLatestToast());

            Settings.RAIL_HOLD_FAVORITES.save(true);
            assertTrue("a press on Favorites stays no hold", RailHold.favoritesStopsHold(true));
            assertTrue("so the long press is still the save", RailHold.skipFavoritesMenu());

            SettingsStatus.advancedDownloadsEnabled = false;
            ShadowToast.reset();
            assertFalse("without the download patch the hold speed has Favorites back",
                    RailHold.favoritesStopsHold(true));
            assertTrue("and skips the offer as before", RailHold.skipFavoritesMenu());
            assertNull("with no save", ShadowToast.getTextOfLatestToast());
        } finally {
            SettingsStatus.advancedDownloadsEnabled = wasEnabled;
        }
    }

    /**
     * #499: a hold on Like, beside the save button, ran TikTok's plain long press like where its
     * like panel is off, so the hold liked the video. With the save-on-hold switch on that plain
     * like is taken and does nothing; a tap still likes, and with the switch off TikTok's long
     * press stands. The like panel and its Repost are never asked (#642, RailHoldHookTest).
     */
    @Test public void aHoldOnLikeNeverLikesWhileHoldsSave() {
        boolean wasEnabled = SettingsStatus.advancedDownloadsEnabled;
        try {
            SettingsStatus.advancedDownloadsEnabled = true;
            assertFalse("switched off, TikTok's long press stands", RailHold.likeHoldTaken());
            Settings.HOLD_SAVE_TO_DOWNLOAD.save(true);
            assertTrue("switched on, the press is taken", RailHold.likeHoldTaken());
            SettingsStatus.advancedDownloadsEnabled = false;
            assertFalse("not without the download patch", RailHold.likeHoldTaken());
        } finally {
            SettingsStatus.advancedDownloadsEnabled = wasEnabled;
        }
    }

    /**
     * #499: some accounts only get Favorites' long press for a press on the icon or its count.
     * With the save-on-hold switch on, a press anywhere on the button counts.
     */
    @Test public void aHoldBesideTheFavoritesIconCountsOnlyForTheSave() {
        boolean wasEnabled = SettingsStatus.advancedDownloadsEnabled;
        try {
            SettingsStatus.advancedDownloadsEnabled = true;
            assertTrue("a press on the icon always counts", RailHold.favoritesPressCounts(1));
            assertFalse("switched off, TikTok's check stands", RailHold.favoritesPressCounts(0));

            Settings.HOLD_SAVE_TO_DOWNLOAD.save(true);
            assertTrue("switched on, a press beside the icon counts", RailHold.favoritesPressCounts(0));

            SettingsStatus.advancedDownloadsEnabled = false;
            assertFalse("nor without the download patch", RailHold.favoritesPressCounts(0));
        } finally {
            SettingsStatus.advancedDownloadsEnabled = wasEnabled;
        }
    }

    /**
     * #499: signed out, Favorites told TikTok's hold check no press was on it without looking, so
     * a hold on it saved the video and played it at the hold speed too. With the save-on-hold
     * switch on it looks where the press landed, and a press on the button isn't held.
     */
    @Test public void aSignedOutHoldOnFavoritesSavesWithoutTheHoldSpeed() {
        boolean wasEnabled = SettingsStatus.advancedDownloadsEnabled;
        try {
            SettingsStatus.advancedDownloadsEnabled = true;
            assertTrue("signed in, Favorites always looks", RailHold.favoritesChecksPress(1));
            assertFalse("switched off, a signed-out answer stands", RailHold.favoritesChecksPress(0));

            Settings.HOLD_SAVE_TO_DOWNLOAD.save(true);
            assertTrue("switched on, a signed-out press is looked at", RailHold.favoritesChecksPress(0));
            assertTrue("and a press it finds on the button isn't held", RailHold.favoritesStopsHold(true));

            SettingsStatus.advancedDownloadsEnabled = false;
            assertFalse("nor without the download patch", RailHold.favoritesChecksPress(0));
        } finally {
            SettingsStatus.advancedDownloadsEnabled = wasEnabled;
        }
    }

    /**
     * #499: for accounts in TikTok's interaction-area test, Favorites measured only its icon and
     * count for the hold check while the save took a press anywhere on the button, so a hold
     * beside the icon saved and was sped up too. With the save on, the whole button is measured.
     */
    @Test public void aHoldBesideTheFavoritesIconSavesWithoutTheHoldSpeed() {
        boolean wasEnabled = SettingsStatus.advancedDownloadsEnabled;
        try {
            SettingsStatus.advancedDownloadsEnabled = true;
            assertFalse("TikTok's whole-button answer stands", RailHold.favoritesIconOnly(0));
            assertTrue("switched off, the icon-only answer stands", RailHold.favoritesIconOnly(1));

            Settings.HOLD_SAVE_TO_DOWNLOAD.save(true);
            assertFalse("switched on, the whole button is measured", RailHold.favoritesIconOnly(1));

            SettingsStatus.advancedDownloadsEnabled = false;
            assertTrue("nor without the download patch", RailHold.favoritesIconOnly(1));
        } finally {
            SettingsStatus.advancedDownloadsEnabled = wasEnabled;
        }
    }

    /**
     * Favorites as TikTok binds it signed out, in the landscape feed or on a post still going
     * out: a plain click and no long press, on screen so a real press runs.
     */
    private View clickOnlyFavorites(int[] taps) {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout rail = new FrameLayout(activity);
        View favorites = new View(activity);
        rail.addView(favorites, new FrameLayout.LayoutParams(100, 100));
        activity.setContentView(rail);
        favorites.setOnTouchListener(null);
        RailHold.favoritesBound(favorites);
        favorites.setOnClickListener(view -> taps[0]++);
        RailHold.favoritesClickOnly(favorites);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        return favorites;
    }

    /** A finger on the button for [heldMs], then lifted. */
    private static void press(View view, long heldMs) {
        long down = SystemClock.uptimeMillis();
        MotionEvent press = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, 50, 50, 0);
        view.dispatchTouchEvent(press);
        press.recycle();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(heldMs));
        MotionEvent lift = MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, 50, 50, 0);
        view.dispatchTouchEvent(lift);
        lift.recycle();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /**
     * #499: signed out, TikTok gives Favorites only a click, so holding it did nothing even with
     * Hold TikTok's Favorites button to download on. The button gets a long press of its own that
     * saves, and letting go after it isn't the tap that asks you to sign in.
     */
    @Test @Config(sdk = 28, qualifiers = "en")
    public void aFavoritesButtonWithOnlyAClickHoldsToSave() {
        boolean wasEnabled = SettingsStatus.advancedDownloadsEnabled;
        try {
            SettingsStatus.advancedDownloadsEnabled = true;
            int[] taps = {0};
            View favorites = clickOnlyFavorites(taps);
            ShadowToast.reset();

            press(favorites, 50);
            assertEquals("a tap is TikTok's click", 1, taps[0]);
            press(favorites, 800);
            assertEquals("switched off, a hold is still only TikTok's click", 2, taps[0]);
            assertNull("and saves nothing", ShadowToast.getTextOfLatestToast());

            Settings.HOLD_SAVE_TO_DOWNLOAD.save(true);
            press(favorites, 800);
            assertEquals("switched on, letting go after the hold is no tap", 2, taps[0]);
            assertEquals("the hold ran the save, which says so with no video here to save",
                    "No video selected. Open a video first.", ShadowToast.getTextOfLatestToast());
            press(favorites, 50);
            assertEquals("a tap is still TikTok's click", 3, taps[0]);

            SettingsStatus.advancedDownloadsEnabled = false;
            ShadowToast.reset();
            press(favorites, 800);
            assertEquals("without the download patch a hold is TikTok's click again", 4, taps[0]);
            assertNull(ShadowToast.getTextOfLatestToast());
        } finally {
            SettingsStatus.advancedDownloadsEnabled = wasEnabled;
        }
    }

    @Test public void aHoldAtTheHoldSpeedOnAClickOnlyFavoritesIsNoTap() {
        int[] taps = {0};
        View favorites = clickOnlyFavorites(taps);
        Settings.RAIL_HOLD_FAVORITES.save(true);
        assertFalse("the check let the press through to TikTok's hold", RailHold.favoritesStopsHold(true));
        assertTrue("so the long press is taken", favorites.performLongClick());
        RailHold.resetForTests();
        assertFalse("with no pass, a hold is left to TikTok's click", favorites.performLongClick());
        assertEquals(0, taps[0]);
    }

    /** A button bound to TikTok's own long press next (signed in since) loses Hushfeed's. */
    @Test public void theNextBindTakesHushfeedsLongPressBackOff() {
        boolean wasEnabled = SettingsStatus.advancedDownloadsEnabled;
        try {
            SettingsStatus.advancedDownloadsEnabled = true;
            Settings.HOLD_SAVE_TO_DOWNLOAD.save(true);
            View favorites = button();
            favorites.setLongClickable(false);
            RailHold.favoritesClickOnly(favorites);
            RailHold.favoritesClickOnly(favorites);
            assertTrue(favorites.isLongClickable());

            RailHold.favoritesBound(favorites);
            assertFalse("the button takes long presses as it did before", favorites.isLongClickable());
            ShadowToast.reset();
            assertFalse("and a long press saves nothing of Hushfeed's", favorites.performLongClick());
            assertNull(ShadowToast.getTextOfLatestToast());

            View tikToks = button();
            RailHold.favoritesBound(tikToks);
            assertTrue("a button Hushfeed never touched keeps its own", tikToks.isLongClickable());
        } finally {
            SettingsStatus.advancedDownloadsEnabled = wasEnabled;
        }
    }

    @Test public void noListenerStaysNoListener() {
        View share = button();
        RailHold.setShareLongClick(share, null);
        Settings.RAIL_HOLD_SHARE.save(true);
        RailHold.shareStopsHold(true);
        assertFalse("nothing handles the long press", share.performLongClick());
    }

    @Test public void theSwitchesGreyOutWhereTikToksHoldCantStart() {
        assertTrue(Settings.RAIL_HOLD_COMMENT.isAvailable());
        Settings.LONG_PRESS_ACTION.save("comments");
        assertFalse("the long press is Hushfeed's", Settings.RAIL_HOLD_COMMENT.isAvailable());
        assertFalse(Settings.RAIL_HOLD_SHARE.isAvailable());
        assertFalse(Settings.RAIL_HOLD_FAVORITES.isAvailable());
        Settings.LONG_PRESS_ACTION.save("default");
        Settings.EDGE_SEEK.save(true);
        assertFalse("the right third seeks", Settings.RAIL_HOLD_SHARE.isAvailable());
        Settings.EDGE_SEEK_SECONDS.save(0);
        assertTrue("a seek of nothing leaves the hold be", Settings.RAIL_HOLD_SHARE.isAvailable());
        Settings.EDGE_SEEK.save(false);
        Settings.LONG_PRESS_ACTION.save("somewhere_new");
        assertTrue("a choice this build doesn't know is TikTok's, as the gesture treats it",
                Settings.RAIL_HOLD_FAVORITES.isAvailable());
    }

    @Test public void theGreyingMatchesThePressGate() {
        for (String action : new String[]{"default", "nothing", "like", "comments", "original_sound", "copy_link",
                "copy_sound_link", "youtube_music", "identify_song", "sleep_timer", "save_frame", "save_cover", "open_search",
                "somewhere_new"}) {
            Settings.LONG_PRESS_ACTION.save(action);
            assertEquals(action, GestureActions.allowNativeEdgeSpeedup(0), Settings.RAIL_HOLD_COMMENT.isAvailable());
        }
    }

    @Test public void theExportCountsTheAsksAndTheHolds() {
        int[] found = new int[1];
        HookStatus.setLineWriter((family, count, missing, truncated, firstMiss) -> {
            if (RailHold.FAMILY.equals(family)) found[0] = count;
            return family;
        });
        try {
            RailHold.commentStopsHold(true);
            RailHold.shareStopsHold(true);
            RailHold.favoritesStopsHold(true);
            RailHold.skipCommentMenu();
            RailHold.skipFavoritesMenu();
            RailHold.setShareLongClick(button(), menu(true));
            HookStatus.report();
            assertEquals("three asks, two menu methods and the listener", 6, found[0]);
            Settings.RAIL_HOLD_COMMENT.save(true);
            Settings.RAIL_HOLD_SHARE.save(true);
            Settings.RAIL_HOLD_FAVORITES.save(true);
            RailHold.commentStopsHold(true);
            RailHold.shareStopsHold(true);
            RailHold.favoritesStopsHold(true);
            RailHold.skipCommentMenu();
            RailHold.skipFavoritesMenu();
            HookStatus.report();
            assertEquals("three holds and two menus skipped", 11, found[0]);
            View share = button();
            RailHold.setShareLongClick(share, menu(true));
            share.performLongClick();
            HookStatus.report();
            assertEquals("and Share's long press, its menu skipped", 13, found[0]);
            Handler handler = new Handler(Looper.getMainLooper());
            RailHold.holdDropped(handler, () -> { });
            HookStatus.report();
            assertEquals("and a dropped hold", 14, found[0]);
        } finally {
            HookStatus.setLineWriter(null);
        }
    }
}
