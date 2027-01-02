package app.morphe.extension.tiktok.privacy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Looper;
import android.preference.Preference;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.function.IntConsumer;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.inbox.InboxFilter;
import app.morphe.extension.tiktok.UiCapture;
import app.morphe.extension.tiktok.profile.FollowLists;
import app.morphe.extension.tiktok.privacy.AccountCleanupSources.Kind;
import app.morphe.extension.tiktok.privacy.CleanupRunner.End;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.SettingsActionBanner;
import app.morphe.extension.tiktok.settings.preference.SettingsMenuPreference;
import app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowActivityManager;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

/**
 * Remove all reposts, Remove all likes, Clear Favorites (#332) and your comments (#442) from the
 * tap to the count: a
 * countdown with Cancel and no dialog, then the removal with its count and Stop, then the count
 * it reached, with TikTok's services stood in by annotated fakes.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w360dp-h800dp-night-mdpi")
public class AccountCleanupTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private ActivityController<Activity> controller;
    private Activity activity;
    private FrameLayout content;
    private ShadowLooper looper;
    private final List<Long> pauses = Collections.synchronizedList(new ArrayList<>());
    private IntConsumer duringPause = pause -> { };
    private final TimeZone zone = TimeZone.getDefault();

    /** When June 5, 6, 7 and 8 of 2025 began in New York, the zone the date range tests run in. */
    private static final long JUN_5 = 1_749_096_000L;
    private static final long JUN_6 = 1_749_182_400L;
    private static final long JUN_7 = 1_749_268_800L;
    private static final long JUN_8 = 1_749_355_200L;
    private static final String GOES_BY = "Reposts and comments go by when you made them. Likes and Favorites "
            + "go by the video's post date, since TikTok doesn't say when you liked or saved one.";
    /**
     * The first page of your reposts, asked for the way the profile's Reposts tab asks for it on
     * your own profile, the only list that says when you reposted each video (#598).
     */
    private static final String REPOSTS_FIRST_PAGE = "getRepostVideoListMerged {user_id=7001, offset=0, count=20, "
            + "scene=0, carrier_type=[0,1], upvote_scene=" + FakeTikTok.OWN_REPOSTS_TAB
            + ", is_non_personalized=false, experiment_map={\"repost_tab_data_merge\":\"true\"}}";

    @Before public void setUp() {
        controller = Robolectric.buildActivity(Activity.class).setup().visible();
        activity = controller.get();
        Utils.setContext(activity);
        content = new FrameLayout(activity);
        content.setTag(SettingsActionBanner.CONTENT_ROOT_TAG);
        activity.setContentView(content);
        looper = Shadows.shadowOf(Looper.getMainLooper());
        SignedInUser.idForTests = "7001";
        SignedInUser.secIdForTests = "MS4wLjABAAAAtest";
        AccountCleanup.pacerForTests = new CleanupRunner.Pacer() {
            @Override public void pause(long ms) {
                pauses.add(ms);
                duringPause.accept(pauses.size());
            }

            @Override public void wake() {
            }
        };
        AccountCleanup.executorForTests = Runnable::run;
    }

    @After public void tearDown() {
        AccountCleanup.resetForTests();
        SignedInUser.idForTests = null;
        SignedInUser.secIdForTests = null;
        SettingsStatus.accountCleanupEnabled = false;
        SettingsStatus.inboxFilterEnabled = false;
        SettingsStatus.ghostModeEnabled = false;
        Settings.ACCOUNT_CLEANUP_RANGE.resetToDefault();
        TimeZone.setDefault(zone);
        ReflectionHelpers.callStaticMethod(SettingsActionBanner.class, "dismissForTests");
        activity.finish();
    }

    private static void inNewYork() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
    }

    /** The running removal's box (#650), when it's on screen. */
    private static AlertDialog box() {
        android.app.Dialog latest = ShadowDialog.getLatestDialog();
        if (!(latest instanceof AlertDialog) || !latest.isShowing() || latest.getWindow() == null) return null;
        return latest.getWindow().getDecorView().findViewWithTag(CleanupBox.COUNT_TAG) != null
                ? (AlertDialog) latest : null;
    }

    private static TextView inBox(AlertDialog box, String tag) {
        return box.getWindow().getDecorView().findViewWithTag(tag);
    }

    /** The removal box's count or last word while the box shows, otherwise the settings banner's text. */
    private String shownText() {
        AlertDialog box = box();
        if (box != null) return inBox(box, CleanupBox.COUNT_TAG).getText().toString();
        View label = content.findViewWithTag("hushfeed_settings_action_message");
        return label instanceof TextView ? ((TextView) label).getText().toString() : null;
    }

    /** The removal box's Cancel while it can be pressed, or the settings banner's button. */
    private TextView shownAction() {
        AlertDialog box = box();
        if (box != null) {
            Button cancel = box.getButton(DialogInterface.BUTTON_NEGATIVE);
            return cancel.getVisibility() == View.VISIBLE ? cancel : null;
        }
        return content.findViewWithTag("hushfeed_settings_action_button");
    }

    /** The removal box's log, newest line first. */
    private static List<String> boxLog() {
        AlertDialog box = box();
        assertNotNull("no removal box on screen", box);
        TextView lines = inBox(box, CleanupBox.LOG_TAG);
        String text = lines.getText().toString();
        return text.isEmpty() ? List.of() : List.of(text.split("\n"));
    }

    private void countDown() {
        looper.idleFor(Duration.ofSeconds(AccountCleanup.COUNTDOWN_SECONDS));
        looper.idle();
    }

    @Test public void aTapCountsDownThenRemovesEveryRepostAndSaysHowMany() {
        FakeTikTok.Account account = new FakeTikTok.Account().withReposts(3);
        AccountCleanup.servicesForTests = account;

        AccountCleanup.start(activity, Kind.REPOSTS);
        assertEquals("Removing all reposts in 5", shownText());
        assertEquals("Cancel", shownAction().getText().toString());
        assertTrue(AccountCleanup.running());
        looper.idleFor(Duration.ofSeconds(1));
        assertEquals("Removing all reposts in 4", shownText());
        assertEquals("nothing goes out during the countdown", List.of(), account.requests);

        looper.idleFor(Duration.ofSeconds(AccountCleanup.COUNTDOWN_SECONDS - 1));
        looper.idle();
        assertEquals("Done. 3 removed.", shownText());
        assertNull("the result has nothing to press", shownAction());
        assertFalse(AccountCleanup.running());
        assertEquals(List.of(), account.reposts);
        assertEquals(List.of(
                REPOSTS_FIRST_PAGE,
                "deleteUpvote {item_id=r0, carrier_type=0}",
                "deleteUpvote {item_id=r1, carrier_type=0}",
                "deleteUpvote {item_id=r2, carrier_type=0}",
                REPOSTS_FIRST_PAGE), account.requests);
        assertEquals("every request but the first waited", account.requests.size() - 1, pauses.size());
        for (long pause : pauses) assertTrue(pause + " ms", pause >= 1_500 && pause < 3_000);
    }

    @Test public void likesGoThroughTheLikedListAndTheHeartsOwnRequest() {
        FakeTikTok.Account account = new FakeTikTok.Account().withLikes(25);
        AccountCleanup.servicesForTests = account;

        AccountCleanup.start(activity, Kind.LIKES);
        assertEquals("Removing all likes in 5", shownText());
        countDown();

        assertEquals("Done. 25 removed.", shownText());
        assertEquals(List.of(), account.likes);
        assertEquals("likedVideos {max_cursor=0, sec_user_id=MS4wLjABAAAAtest, count=20, "
                + "invalid_item_count=0, is_hiding_invalid_item=1}", account.requests.get(0));
        assertEquals("likeFeed {aweme_id=l0, type=0}", account.requests.get(1));
        assertEquals(25, account.requests.stream().filter(request -> request.startsWith("likeFeed ")).count());
    }

    @Test public void favoritesStopAtTikToksFirstRefusal() {
        FakeTikTok.Account account = new FakeTikTok.Account().withFavorites(4);
        account.refuse = "f1";
        AccountCleanup.servicesForTests = account;

        AccountCleanup.start(activity, Kind.FAVORITES);
        assertEquals("Clearing Favorites in 5", shownText());
        countDown();

        assertEquals("TikTok refused. 1 removed.", shownText());
        assertEquals(List.of(
                "list {cursor=0, count=20}",
                "collect {aweme_id=f0, action=0}",
                "collect {aweme_id=f1, action=0}"), account.requests);
        assertEquals(List.of("f1", "f2", "f3"), account.favorites);
        assertEquals("a refused run doesn't go on to the unavailable ones", 0,
                account.requests.stream().filter(request -> request.startsWith("removeInvalid")).count());
    }

    @Test public void clearFavoritesEndsByClearingTheUnavailableOnes() {
        FakeTikTok.Account account = new FakeTikTok.Account().withFavorites(3).withUnavailableFavorites(2);
        AccountCleanup.servicesForTests = account;

        AccountCleanup.start(activity, Kind.FAVORITES);
        countDown();

        assertEquals("Done. 3 removed.", shownText());
        assertEquals(List.of(), account.favorites);
        assertEquals("the saved videos deleted since are gone too", List.of(), account.unavailable);
        assertEquals(List.of(
                "list {cursor=0, count=20}",
                "collect {aweme_id=f0, action=0}",
                "collect {aweme_id=f1, action=0}",
                "collect {aweme_id=f2, action=0}",
                "list {cursor=0, count=20}",
                "removeInvalid {cursor=0}"), account.requests);
        assertEquals("the last request waited like the rest", account.requests.size() - 1, pauses.size());
    }

    @Test public void aRefusedClearOfTheUnavailableOnesSaysSo() {
        FakeTikTok.Account account = new FakeTikTok.Account().withFavorites(2).withUnavailableFavorites(1);
        account.refuseUnavailable = true;
        AccountCleanup.servicesForTests = account;

        AccountCleanup.start(activity, Kind.FAVORITES);
        countDown();

        assertEquals("TikTok refused. 2 removed.", shownText());
        assertEquals(List.of("u0"), account.unavailable);
    }

    @Test public void theRunShowsItsCountAndStopEndsIt() {
        FakeTikTok.Account account = new FakeTikTok.Account().withLikes(10);
        AccountCleanup.servicesForTests = account;
        List<String> seen = new ArrayList<>();
        // The third wait is before the third unlike: read the box there and press its Cancel.
        duringPause = pause -> {
            if (pause != 3) return;
            seen.add(shownText());
            seen.add(shownAction().getText().toString());
            assertTrue(shownAction().performClick());
        };
        ShadowToast.reset();

        AccountCleanup.start(activity, Kind.LIKES);
        countDown();

        assertEquals(List.of("Likes removed: 0", "Cancel"), seen);
        assertEquals("Cancel says so at once, with no dialog", "Cancelled", ShadowToast.getTextOfLatestToast());
        assertEquals("Stopped. 2 removed.", shownText());
        assertNull("the box stays with the result, with nothing left to cancel", shownAction());
        assertEquals(8, account.likes.size());
        assertFalse(AccountCleanup.running());
    }

    @Test public void theRunsBoxCountsOfHowManyWithTheTimeLeftAndKeepsALog() {
        // #650: "35/216 comments removed", the time left, and which went and which didn't.
        inNewYork();
        FakeTikTok.Account account = new FakeTikTok.Account().withComments(4);
        account.commentDeleteAnswers.put("c2", "{\"status_code\":2065,\"status_msg\":\"This video is unavailable\"}");
        AccountCleanup.servicesForTests = account;
        List<Runnable> later = new ArrayList<>();
        AccountCleanup.executorForTests = later::add;
        List<String> seen = new ArrayList<>();
        duringPause = pause -> {
            // Waits 1 and 2 come before c1 and c2, 3 before c2's second try, 4 before c3: by then
            // one is gone and two of three were looked at.
            if (pause == 4) {
                looper.idle();
                seen.add(shownText());
                seen.add(inBox(box(), CleanupBox.DETAIL_TAG).getText().toString());
            }
        };

        AccountCleanup.startPickedComments(activity, List.of(
                new AccountCleanupSources.Comment("c1", "first one", JUN_5),
                new AccountCleanupSources.Comment("c2", "on a video that's gone", 0L),
                new AccountCleanupSources.Comment("c3", "line one\nline two", JUN_7)));
        countDown();
        assertEquals("Comments removed: 0 of 3", shownText());
        later.get(0).run();
        looper.idle();

        assertEquals("Comments removed: 1 of 3", seen.get(0));
        assertTrue(seen.get(1), seen.get(1).startsWith("Checked: 2\n"));
        assertTrue(seen.get(1), seen.get(1).endsWith(" left"));
        assertEquals("Done. 2 removed, 1 skipped.", shownText());
        assertEquals("the log reads newest first, with each comment's text and date", List.of(
                "Removed: \"line one line two\" (Jun 7, 2025)",
                "Skipped \"on a video that's gone\": TikTok refused it (code 2065)",
                "Removed: \"first one\" (Jun 5, 2025)"), boxLog());
        assertEquals("the one TikTok refused is still there", List.of("c0", "c2"), account.comments);
    }

    @Test public void theBoxDropsItsCloseHintOnceTheRunEndsAndHasNoEmptyLog() {
        // #650 on the S22: a cancelled run still said it keeps going if you close the box, and a
        // run with nothing logged held a tall empty block.
        FakeTikTok.Account account = new FakeTikTok.Account().withComments(2);
        AccountCleanup.servicesForTests = account;
        List<Runnable> later = new ArrayList<>();
        AccountCleanup.executorForTests = later::add;
        List<Integer> whileRunning = new ArrayList<>();
        duringPause = pause -> {
            if (pause == 1) {
                looper.idle();
                AlertDialog box = box();
                assertNotNull("no removal box on screen", box);
                whileRunning.add(inBox(box, CleanupBox.HINT_TAG).getVisibility());
                whileRunning.add(((View) inBox(box, CleanupBox.LOG_TAG).getParent()).getVisibility());
            }
        };

        AccountCleanup.startPickedComments(activity, List.of(
                new AccountCleanupSources.Comment("c1", "first one", JUN_5)));
        countDown();
        later.get(0).run();
        looper.idle();

        assertEquals("before the first comment: the hint, and no log area yet",
                List.of(View.VISIBLE, View.GONE), whileRunning);
        assertEquals("Done. 1 removed.", shownText());
        assertEquals(View.GONE, inBox(box(), CleanupBox.HINT_TAG).getVisibility());
        assertEquals(View.VISIBLE, ((View) inBox(box(), CleanupBox.LOG_TAG).getParent()).getVisibility());
    }

    @Test public void aTapOutsideTheBoxLeavesItAndCloseKeepsTheRunGoing() {
        FakeTikTok.Account account = new FakeTikTok.Account().withReposts(3);
        AccountCleanup.servicesForTests = account;
        List<Runnable> later = new ArrayList<>();
        AccountCleanup.executorForTests = later::add;

        AccountCleanup.start(activity, Kind.REPOSTS);
        countDown();
        AlertDialog shown = box();
        assertNotNull("the run shows its box", shown);
        assertFalse("a tap beside the box doesn't close it", Shadows.shadowOf(shown).isCancelableOnTouchOutside());
        assertEquals("Reposts removed: 0", shownText());

        assertTrue(shown.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
        looper.idle();
        assertNull(box());
        assertTrue("closing the box doesn't stop the run", AccountCleanup.running());

        later.get(0).run();
        looper.idle();
        assertEquals(List.of(), account.reposts);
        assertEquals("with its box closed, the end is a notice as before", "Done. 3 removed.", shownText());
        assertNull(box());
    }

    @Test public void theCountUpdatesInPlaceWhileTheRunGoes() {
        FakeTikTok.Account account = new FakeTikTok.Account().withReposts(3);
        AccountCleanup.servicesForTests = account;
        List<Runnable> later = new ArrayList<>();
        AccountCleanup.executorForTests = later::add;

        AccountCleanup.start(activity, Kind.REPOSTS);
        countDown();
        assertEquals("Reposts removed: 0", shownText());
        assertNull("the countdown's banner gave way to the box",
                content.findViewWithTag("hushfeed_settings_action_banner"));
        AlertDialog shown = box();
        TextView count = inBox(shown, CleanupBox.COUNT_TAG);

        // Run the removal by hand and let only its count updates through.
        duringPause = pause -> {
            if (pause == 3) {
                looper.idle();
                assertEquals("Reposts removed: 2", shownText());
                assertEquals("the count changed in place rather than a new box opening", shown, box());
                assertEquals(count, inBox(shown, CleanupBox.COUNT_TAG));
                assertEquals("a whole list has no count to go by", "Checked: 2",
                        inBox(shown, CleanupBox.DETAIL_TAG).getText().toString());
            }
        };
        later.get(0).run();
        looper.idle();
        assertEquals("Done. 3 removed.", shownText());
    }

    @Test public void cancelDuringTheCountdownSendsNothing() {
        FakeTikTok.Account account = new FakeTikTok.Account().withFavorites(3);
        AccountCleanup.servicesForTests = account;

        AccountCleanup.start(activity, Kind.FAVORITES);
        looper.idleFor(Duration.ofSeconds(2));
        assertEquals("Clearing Favorites in 3", shownText());
        assertTrue(shownAction().performClick());
        assertEquals("Cancelled", shownText());
        assertFalse(AccountCleanup.running());

        looper.idleFor(Duration.ofSeconds(10));
        assertEquals(List.of(), account.requests);
        assertEquals(3, account.favorites.size());

        AccountCleanup.start(activity, Kind.FAVORITES);
        assertEquals("a cancelled countdown leaves the way clear", "Clearing Favorites in 5", shownText());
    }

    @Test public void aCountdownOutOfSightNeverStarts() {
        FakeTikTok.Account account = new FakeTikTok.Account().withReposts(3);
        AccountCleanup.servicesForTests = account;

        AccountCleanup.start(activity, Kind.REPOSTS);
        // A tap on the banner's body takes it down.
        assertTrue(content.findViewWithTag("hushfeed_settings_action_banner").performClick());
        countDown();
        assertEquals(List.of(), account.requests);
        assertFalse(AccountCleanup.running());

        AccountCleanup.start(activity, Kind.REPOSTS);
        SettingsActionBanner.showNotice(activity, "Something else");
        countDown();
        assertEquals("a banner that replaced the countdown stopped it", List.of(), account.requests);
        assertFalse(AccountCleanup.running());

        AccountCleanup.start(activity, Kind.REPOSTS);
        looper.idleFor(Duration.ofSeconds(1));
        activity.finish();
        countDown();
        assertEquals("closing settings stopped it", List.of(), account.requests);
        assertFalse(AccountCleanup.running());
        assertEquals(3, account.reposts.size());
    }

    @Test public void onlyOneRemovalRunsAtATime() {
        FakeTikTok.Account account = new FakeTikTok.Account().withReposts(3).withLikes(3);
        AccountCleanup.servicesForTests = account;
        List<Runnable> later = new ArrayList<>();
        AccountCleanup.executorForTests = later::add;

        AccountCleanup.start(activity, Kind.REPOSTS);
        AccountCleanup.start(activity, Kind.LIKES);
        assertEquals("a second tap during the countdown changes nothing",
                "Removing all reposts in 5", shownText());
        countDown();
        assertEquals(1, later.size());

        // A tap on another removal while one runs brings back the running one's box.
        assertTrue(box().getButton(DialogInterface.BUTTON_POSITIVE).performClick());
        looper.idle();
        assertNull(box());
        AccountCleanup.start(activity, Kind.LIKES);
        assertEquals("Reposts removed: 0", shownText());
        assertEquals("Cancel", shownAction().getText().toString());
        assertTrue(shownAction().performClick());
        later.get(0).run();
        looper.idle();
        assertEquals("Stopped. 0 removed.", shownText());
        assertEquals("nothing went out after Cancel", List.of(), account.requests);
        assertEquals(1, later.size());
    }

    /** A check that finds {@code found} (id to secure id), or stops when Stop came first. */
    private static AccountCleanup.Checker finds(Map<String, String> found, List<String> heard) {
        return (stopped, progress) -> {
            progress.following(3);
            progress.followers(0);
            progress.followers(7);
            heard.add("checked");
            if (stopped.get()) return new FollowLists.NotFollowingBack(new LinkedHashMap<>(), FollowLists.End.STOPPED);
            return new FollowLists.NotFollowingBack(found, FollowLists.End.DONE);
        };
    }

    private static Map<String, String> notFollowingBack(String... idThenSecId) {
        Map<String, String> found = new LinkedHashMap<>();
        for (int index = 0; index < idThenSecId.length; index += 2) found.put(idThenSecId[index], idThenSecId[index + 1]);
        return found;
    }

    private AlertDialog unfollowPicker() {
        looper.idle();
        AlertDialog picker = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull("review the accounts before the countdown", picker);
        assertTrue(picker.isShowing());
        assertNotNull(picker.getListView());
        return picker;
    }

    private void pickAll(AlertDialog picker) {
        assertTrue(picker.getButton(DialogInterface.BUTTON_NEUTRAL).performClick());
        looper.idle();
        assertTrue(picker.isShowing());
    }

    private void unfollowPicked(AlertDialog picker) {
        assertTrue(picker.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
        looper.idle();
        assertFalse(picker.isShowing());
    }

    private void unfollowAll() {
        AlertDialog picker = unfollowPicker();
        pickAll(picker);
        unfollowPicked(picker);
    }

    private void toggleAccount(ListView list, int index) {
        assertTrue(list.performItemClick(list.getAdapter().getView(index, null, list), index, index));
        looper.idle();
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void unfollowPreviewKeepsUncheckedAccountsThroughARetry() throws Exception {
        FakeTikTok.Account account = new FakeTikTok.Account().following("MS4wa", "MS4wb", "33", "friend");
        account.refuse = "33";
        AccountCleanup.servicesForTests = account;
        Map<String, String> found = notFollowingBack("11", "MS4wa", "22", "MS4wb", "33", "");
        AccountCleanup.checkerForTests = (stopped, progress) -> new FollowLists.NotFollowingBack(
                found, FollowLists.End.DONE, Map.of("11", "pine_trails", "22", "riverlight"));

        AccountCleanup.startUnfollow(activity);
        AlertDialog picker = unfollowPicker();
        ListView list = picker.getListView();
        assertEquals(3, list.getCount());
        assertEquals("@pine_trails", list.getItemAtPosition(0));
        assertEquals("@riverlight", list.getItemAtPosition(1));
        assertEquals("33", list.getItemAtPosition(2));
        Button unfollow = picker.getButton(DialogInterface.BUTTON_POSITIVE);
        assertFalse("no accounts picked by default", unfollow.isEnabled());
        toggleAccount(list, 1);
        assertTrue(unfollow.isEnabled());
        toggleAccount(list, 1);
        assertFalse(unfollow.isEnabled());
        pickAll(picker);
        assertEquals("Clear all", picker.getButton(DialogInterface.BUTTON_NEUTRAL).getText().toString());
        assertTrue(picker.getButton(DialogInterface.BUTTON_NEUTRAL).performClick());
        assertEquals(0, list.getCheckedItemCount());
        assertFalse(unfollow.isEnabled());
        pickAll(picker);
        toggleAccount(list, 1);
        assertTrue(list.isItemChecked(0));
        assertFalse(list.isItemChecked(1));
        assertTrue(list.isItemChecked(2));
        assertEquals("Unfollow (2)", unfollow.getText().toString());
        countDown();
        assertTrue("reviewing takes as long as you need", picker.isShowing());
        assertTrue(account.requests.isEmpty());
        UiCapture.save(picker.getWindow().getDecorView(), "unfollow-preview.png", 360, 320);
        unfollowPicked(picker);
        assertEquals("Accounts to unfollow: 2. Starting in 5", shownText());
        countDown();
        assertEquals("TikTok refused. 1 unfollowed.", shownText());
        assertEquals(List.of("MS4wb", "33", "friend"), account.following);
        assertTrue(boxLog().contains("Unfollowed: @pine_trails"));
        account.refuse = null;
        assertTrue(box().getButton(DialogInterface.BUTTON_NEUTRAL).performClick());
        looper.idle();
        assertEquals("Accounts to unfollow: 1. Starting in 5", shownText());
        countDown();
        assertEquals("Done. 1 unfollowed.", shownText());
        assertEquals(List.of("MS4wb", "friend"), account.following);
        assertEquals("the check is unchanged", 3, found.size());
    }

    @Test public void unfollowPreviewCancelAndBackStartNothingAndLeaveNoPicks() {
        FakeTikTok.Account account = new FakeTikTok.Account().following("MS4wa");
        AccountCleanup.servicesForTests = account;
        AccountCleanup.checkerForTests = finds(notFollowingBack("1", "MS4wa"), new ArrayList<>());
        AccountCleanup.startUnfollow(activity);
        AlertDialog picker = unfollowPicker();
        pickAll(picker);
        assertTrue(picker.getButton(DialogInterface.BUTTON_NEGATIVE).performClick());
        countDown();
        assertFalse(AccountCleanup.running());
        assertFalse(picker.isShowing());

        AccountCleanup.startUnfollow(activity);
        picker = unfollowPicker();
        assertFalse(picker.getButton(DialogInterface.BUTTON_POSITIVE).isEnabled());
        pickAll(picker);
        picker.cancel();
        countDown();
        assertFalse(AccountCleanup.running());
        assertEquals(List.of(), account.requests);
        assertEquals(List.of("MS4wa"), account.following);
    }

    @Test public void unfollowPreviewPicksNeverCarryOverToAnotherSignedInAccount() {
        FakeTikTok.Account account = new FakeTikTok.Account().following("MS4wa");
        AccountCleanup.servicesForTests = account;
        AccountCleanup.checkerForTests = finds(notFollowingBack("1", "MS4wa"), new ArrayList<>());
        AccountCleanup.startUnfollow(activity);
        unfollowAll();
        SignedInUser.idForTests = "9999";
        countDown();
        assertFalse(AccountCleanup.running());
        assertTrue(account.requests.isEmpty());
    }

    @Test public void unfollowPreviewClosesWithItsSettingsWindow() {
        FakeTikTok.Account account = new FakeTikTok.Account().following("MS4wa");
        AccountCleanup.servicesForTests = account;
        AccountCleanup.checkerForTests = finds(notFollowingBack("1", "MS4wa"), new ArrayList<>());
        AccountCleanup.startUnfollow(activity);
        AlertDialog picker = unfollowPicker();
        pickAll(picker);
        controller.pause().stop().destroy();
        countDown();
        assertFalse(picker.isShowing());
        assertFalse(AccountCleanup.running());
        assertTrue(account.requests.isEmpty());
    }

    @Test public void unfollowPreviewRetryBelongsToTheAccountThatPicked() {
        FakeTikTok.Account account = new FakeTikTok.Account().following("MS4wa");
        account.refuse = "MS4wa";
        AccountCleanup.servicesForTests = account;
        AccountCleanup.checkerForTests = finds(notFollowingBack("1", "MS4wa"), new ArrayList<>());
        AccountCleanup.startUnfollow(activity);
        unfollowAll();
        countDown();
        assertEquals("TikTok refused. 0 unfollowed.", shownText());
        account.refuse = null;
        SignedInUser.idForTests = "9999";
        assertTrue(box().getButton(DialogInterface.BUTTON_NEUTRAL).performClick());
        countDown();
        assertFalse(AccountCleanup.running());
        assertEquals(1, account.requests.size());
        assertEquals(List.of("MS4wa"), account.following);
    }

    @Test public void unfollowChecksFirstThenCountsDownWithHowManyAndUnfollowsOnlyThose() {
        FakeTikTok.Account account = new FakeTikTok.Account().following("MS4wa", "2", "MS4wfriend");
        AccountCleanup.servicesForTests = account;
        List<String> heard = new ArrayList<>();
        AccountCleanup.checkerForTests = finds(notFollowingBack("1", "MS4wa", "2", ""), heard);
        List<Runnable> later = new ArrayList<>();
        AccountCleanup.executorForTests = later::add;

        AccountCleanup.startUnfollow(activity);
        assertEquals("Checking who you follow: 0\nNobody is unfollowed until you pick.", shownText());
        assertEquals("Stop", shownAction().getText().toString());
        assertTrue(AccountCleanup.running());
        later.remove(0).run();
        assertEquals(List.of("checked"), heard);
        assertEquals("nothing is unfollowed during the check", List.of(), account.requests);
        unfollowAll();
        assertEquals("Accounts to unfollow: 2. Starting in 5", shownText());
        assertEquals("Cancel", shownAction().getText().toString());
        looper.idleFor(Duration.ofSeconds(1));
        assertEquals("Accounts to unfollow: 2. Starting in 4", shownText());
        assertEquals(List.of(), account.requests);

        AccountCleanup.executorForTests = Runnable::run;
        looper.idleFor(Duration.ofSeconds(AccountCleanup.COUNTDOWN_SECONDS - 1));
        looper.idle();
        assertEquals("Done. 2 unfollowed.", shownText());
        assertFalse(AccountCleanup.running());
        assertEquals("the account that follows you back is still followed", List.of("MS4wfriend"), account.following);
        assertEquals(List.of(
                "doPost /aweme/v1/commit/follow/user/ {sec_user_id=MS4wa, type=0, channel_id=-1, city=}",
                "doPost /aweme/v1/commit/follow/user/ {user_id=2, type=0, channel_id=-1, city=}"), account.requests);
        assertEquals("every unfollow waited, and so did the last look at the list", 3, pauses.size());
    }

    @Test public void unfollowAllExceptUnfollowsOnlyWhoWasntKeptAfterTheKeepListIsConfirmed() {
        FakeTikTok.Account account = new FakeTikTok.Account().following("MS4wa", "2", "MS4wfriend");
        AccountCleanup.servicesForTests = account;
        Map<String, String> handles = new LinkedHashMap<>();
        handles.put("3", "friend");
        AccountCleanup.checkerForTests = (stopped, progress) -> {
            progress.following(3);
            return new FollowLists.NotFollowingBack(notFollowingBack("1", "MS4wa", "2", "", "3", "MS4wfriend"),
                    FollowLists.End.DONE, handles, 3, 3, false, Set.of("2"), -1, -1);
        };
        List<Runnable> later = new ArrayList<>();
        AccountCleanup.executorForTests = later::add;

        AccountCleanup.startUnfollowAllExcept(activity);
        assertEquals("Checking who you follow: 0\nNobody is unfollowed until you pick.", shownText());
        later.remove(0).run();
        AlertDialog picker = unfollowPicker();
        ListView list = picker.getListView();
        Button unfollow = picker.getButton(DialogInterface.BUTTON_POSITIVE);
        assertEquals("the restricted account is listed too, so nothing unseen goes", 3, list.getAdapter().getCount());
        assertEquals("Inactive or restricted (2)", list.getAdapter().getItem(1));
        assertEquals("Unfollow the rest (3)", unfollow.getText().toString());
        assertFalse("nothing goes before at least one account is kept", unfollow.isEnabled());
        pickAll(picker);
        assertEquals("Unfollow the rest (0)", unfollow.getText().toString());
        assertFalse("keeping everyone leaves nothing to unfollow", unfollow.isEnabled());
        pickAll(picker);
        toggleAccount(list, 2);
        assertEquals("Unfollow the rest (2)", unfollow.getText().toString());
        assertTrue(unfollow.isEnabled());
        assertEquals("nothing is unfollowed while picking", List.of(), account.requests);
        unfollowPicked(picker);
        assertEquals("Accounts to unfollow: 2. Starting in 5", shownText());

        AccountCleanup.executorForTests = Runnable::run;
        looper.idleFor(Duration.ofSeconds(AccountCleanup.COUNTDOWN_SECONDS));
        looper.idle();
        assertEquals("Done. 2 unfollowed.", shownText());
        assertEquals("the kept account is still followed", List.of("MS4wfriend"), account.following);
        assertEquals(List.of(
                "doPost /aweme/v1/commit/follow/user/ {sec_user_id=MS4wa, type=0, channel_id=-1, city=}",
                "doPost /aweme/v1/commit/follow/user/ {user_id=2, type=0, channel_id=-1, city=}"), account.requests);
    }

    @Test public void theCheckShowsItsCountAndStopUnfollowsNobody() {
        FakeTikTok.Account account = new FakeTikTok.Account().following("MS4wa");
        AccountCleanup.servicesForTests = account;
        List<Runnable> later = new ArrayList<>();
        AccountCleanup.executorForTests = later::add;
        List<String> heard = new ArrayList<>();
        AccountCleanup.Checker found = finds(notFollowingBack("1", "MS4wa"), heard);
        // The check reads the following list, is stopped, and then reads the rest.
        AccountCleanup.checkerForTests = (stopped, progress) -> {
            progress.following(40);
            looper.idle();
            assertEquals("Checking who you follow: 40\nNobody is unfollowed until you pick.", shownText());
            assertTrue(shownAction().performClick());
            assertTrue(stopped.get());
            return found.check(stopped, progress);
        };

        AccountCleanup.startUnfollow(activity);
        later.remove(0).run();
        looper.idle();
        assertEquals("Cancelled", shownText());
        assertFalse(AccountCleanup.running());
        countDown();
        assertEquals(List.of(), account.requests);
        assertEquals(List.of("MS4wa"), account.following);
    }

    @Test public void theCheckSaysWhenThereIsNobodyToUnfollowOrItCouldntRead() {
        AccountCleanup.servicesForTests = new FakeTikTok.Account();
        AccountCleanup.checkerForTests = finds(new LinkedHashMap<>(), new ArrayList<>());
        AccountCleanup.startUnfollow(activity);
        looper.idle();
        assertEquals("Everyone you follow follows you back", shownText());
        assertFalse(AccountCleanup.running());

        for (FollowLists.End end : new FollowLists.End[] {FollowLists.End.FAILED, FollowLists.End.SIGNED_OUT}) {
            AccountCleanup.checkerForTests = (stopped, progress) ->
                    new FollowLists.NotFollowingBack(notFollowingBack("1", "MS4wa"), end);
            AccountCleanup.startUnfollow(activity);
            looper.idle();
            assertEquals(end.name(), end == FollowLists.End.FAILED ? "Couldn't check who follows you back. Try again."
                    : "Sign in to TikTok first", shownText());
            countDown();
            assertFalse(AccountCleanup.running());
        }
    }

    @Test public void aCheckOutOfSightNeverCountsDown() {
        FakeTikTok.Account account = new FakeTikTok.Account().following("MS4wa");
        AccountCleanup.servicesForTests = account;
        AccountCleanup.checkerForTests = finds(notFollowingBack("1", "MS4wa"), new ArrayList<>());
        List<Runnable> later = new ArrayList<>();
        AccountCleanup.executorForTests = later::add;

        AccountCleanup.startUnfollow(activity);
        assertTrue(content.findViewWithTag("hushfeed_settings_action_banner").performClick());
        later.remove(0).run();
        countDown();
        assertNull("put away, the check ends without a word", shownText());
        assertFalse(AccountCleanup.running());

        AccountCleanup.startUnfollow(activity);
        SettingsActionBanner.showNotice(activity, "Something else");
        later.remove(0).run();
        looper.idle();
        assertEquals("a banner that replaced the check stopped it", "Something else", shownText());
        countDown();
        assertFalse(AccountCleanup.running());
        assertEquals(List.of(), account.requests);
        assertEquals(List.of("MS4wa"), account.following);
    }

    @Test public void anUnfollowThatDoesntTakeStopsTheRun() {
        FakeTikTok.Account account = new FakeTikTok.Account().following("MS4wa", "MS4wb");
        account.followStatusAfterUnfollow = 1;
        AccountCleanup.servicesForTests = account;
        AccountCleanup.checkerForTests = finds(notFollowingBack("1", "MS4wa", "2", "MS4wb"), new ArrayList<>());
        AccountCleanup.startUnfollow(activity);
        unfollowAll();
        countDown();
        assertEquals("TikTok refused. 0 unfollowed.", shownText());
        assertEquals("the run stopped at the first one", 1, account.requests.size());

        account.followStatusAfterUnfollow = 0;
        account.refuse = "MS4wb";
        AccountCleanup.startUnfollow(activity);
        unfollowAll();
        countDown();
        assertEquals("TikTok refused. 1 unfollowed.", shownText());
        assertEquals(List.of("MS4wb"), account.following);
    }

    /**
     * #663: the check read fewer accounts than the profile's counter and never said so, and a run
     * TikTok refused part way left the rest with no way back to them. The check's banner counts
     * out of TikTok's own number, the run's box says what the check couldn't see and how many are
     * still followed, and Try the rest again goes back to only those, three times slower.
     */
    @Test public void theUnfollowRunSaysWhatItCouldntCheckAndTriesTheRestAgainSlower() {
        FakeTikTok.Account account = new FakeTikTok.Account().following("MS4wa", "MS4wb", "MS4wc");
        account.refuse = "MS4wb";
        AccountCleanup.servicesForTests = account;
        Map<String, String> found = notFollowingBack("1", "MS4wa", "2", "MS4wb", "3", "MS4wc");
        Map<String, String> handles = new LinkedHashMap<>();
        handles.put("2", "bee");
        int[] checks = {0};
        AccountCleanup.checkerForTests = (stopped, progress) -> {
            checks[0]++;
            progress.followingOf(479, 489);
            looper.idle();
            assertEquals("Checking who you follow: 479 of 489\nNobody is unfollowed until you pick.", shownText());
            return new FollowLists.NotFollowingBack(found, FollowLists.End.DONE, handles, 489, 479, false);
        };

        AccountCleanup.startUnfollow(activity);
        unfollowAll();
        assertEquals("Accounts to unfollow: 3. Starting in 5", shownText());
        countDown();
        assertEquals("TikTok refused. 1 unfollowed.", shownText());
        AlertDialog box = box();
        assertEquals("Checked: 1\nTikTok counts 489 but listed 479. 10 couldn't be checked.\n"
                + "TikTok leaves banned, deactivated and hidden accounts out of its list.\nNot unfollowed: 2",
                inBox(box, CleanupBox.DETAIL_TAG).getText().toString());
        Button again = box.getButton(DialogInterface.BUTTON_NEUTRAL);
        assertEquals("Try the rest again", again.getText().toString());
        assertEquals(View.VISIBLE, again.getVisibility());
        int requests = account.requests.size();
        pauses.clear();

        // The second try: no new check, a countdown with the two that are left. The account
        // TikTok refused goes last, so the other gets its turn before TikTok refuses again.
        assertTrue(again.performClick());
        looper.idle();
        assertEquals("Accounts to unfollow: 2. Starting in 5", shownText());
        assertEquals("nothing goes out during the countdown", requests, account.requests.size());
        countDown();
        assertEquals("TikTok refused. 1 unfollowed.", shownText());
        assertEquals("the lists weren't read again", 1, checks[0]);
        assertEquals(List.of("MS4wb"), account.following);
        assertEquals(List.of(
                "doPost /aweme/v1/commit/follow/user/ {sec_user_id=MS4wc, type=0, channel_id=-1, city=}",
                "doPost /aweme/v1/commit/follow/user/ {sec_user_id=MS4wb, type=0, channel_id=-1, city=}"),
                account.requests.subList(requests, account.requests.size()));
        assertFalse(pauses.isEmpty());
        for (long pause : pauses) {
            assertTrue("a pause of " + pause + " ms", pause >= 3 * CleanupRunner.PAUSE_MS
                    && pause < 3 * (CleanupRunner.PAUSE_MS + CleanupRunner.JITTER_MS));
        }
        assertEquals("Checked: 1\nTikTok counts 489 but listed 479. 10 couldn't be checked.\n"
                + "TikTok leaves banned, deactivated and hidden accounts out of its list.\nNot unfollowed: 1",
                inBox(box(), CleanupBox.DETAIL_TAG).getText().toString());
        List<String> log = boxLog();
        assertEquals("Going slower this time", log.get(log.size() - 1));

        // A third try, once TikTok lets the last one through.
        account.refuse = null;
        assertTrue(box().getButton(DialogInterface.BUTTON_NEUTRAL).performClick());
        looper.idle();
        assertEquals("Accounts to unfollow: 1. Starting in 5", shownText());
        countDown();
        assertEquals("Done. 1 unfollowed.", shownText());
        assertEquals(List.of(), account.following);
        assertEquals("nothing left, so nothing to try again", View.GONE,
                box().getButton(DialogInterface.BUTTON_NEUTRAL).getVisibility());
        assertTrue(boxLog().toString(), boxLog().contains("Unfollowed: @bee"));
        assertEquals("the lists were read once for all three runs", 1, checks[0]);
    }

    @Test public void theProfileGapShowsWhileReadingFollowersAndBeforeAnythingIsPicked() {
        FakeTikTok.Account account = new FakeTikTok.Account().following("MS4wa");
        AccountCleanup.servicesForTests = account;
        String gap = "TikTok counts 489 but listed 479. 10 couldn't be checked.";
        List<String> seen = new ArrayList<>();
        AccountCleanup.checkerForTests = (stopped, progress) -> {
            progress.followingOf(479, 489);
            progress.followingDone(479, 489);
            progress.followers(7);
            looper.idle();
            seen.add(shownText());
            return new FollowLists.NotFollowingBack(notFollowingBack("1", "MS4wa"), FollowLists.End.DONE,
                    Map.of(), 489, 479, false, Set.of(), 10, 7);
        };
        AccountCleanup.startUnfollow(activity);
        AlertDialog picker = unfollowPicker();
        assertEquals(List.of("Checking your followers: 7\nNobody is unfollowed until you pick.\n" + gap), seen);
        TextView summary = inBox(picker, "hushfeed_unfollow_summary");
        assertNotNull(summary);
        assertEquals(gap + "\nFollowers: 10 on your profile, 7 scanned. 3 missing.", summary.getText().toString());
        picker.cancel();
        countDown();
        assertEquals(List.of(), account.requests);
    }

    @Test public void revealingAndHidingRestrictedRowsClearsTheirPicksOnly() {
        FakeTikTok.Account account = new FakeTikTok.Account().following("MS4wa", "22");
        AccountCleanup.servicesForTests = account;
        AccountCleanup.checkerForTests = (stopped, progress) -> new FollowLists.NotFollowingBack(
                notFollowingBack("22", "", "11", "MS4wa"), FollowLists.End.DONE,
                Map.of("11", "visible"), 2, 2, false, Set.of("22"), -1, -1);
        AccountCleanup.startUnfollow(activity);
        AlertDialog picker = unfollowPicker();
        ListView list = picker.getListView();
        assertEquals(1, list.getCount());
        assertEquals("@visible", list.getItemAtPosition(0));
        CheckBox include = (CheckBox) inBox(picker, "hushfeed_unfollow_restricted");
        assertNotNull(include);
        assertFalse(include.isChecked());
        pickAll(picker);
        include.performClick();
        looper.idle();
        assertEquals(2, list.getCount());
        assertTrue(list.isItemChecked(0));
        assertFalse(list.isItemChecked(1));
        toggleAccount(list, 1);
        include.performClick();
        looper.idle();
        assertEquals(1, list.getCount());
        assertEquals(1, list.getCheckedItemCount());
        include.performClick();
        looper.idle();
        assertFalse(list.isItemChecked(1));
        assertTrue(list.isItemChecked(0));
        toggleAccount(list, 0);
        toggleAccount(list, 1);
        unfollowPicked(picker);
        assertEquals(List.of(), account.requests);
        countDown();
        assertEquals(List.of("MS4wa"), account.following);
        assertEquals(List.of("doPost /aweme/v1/commit/follow/user/ {user_id=22, type=0, channel_id=-1, city=}"),
                account.requests);
    }

    @Test public void showingOnlyRestrictedAccountsRequiresOptInAndSelectionEachTime() {
        FakeTikTok.Account account = new FakeTikTok.Account().following("22");
        AccountCleanup.servicesForTests = account;
        AccountCleanup.checkerForTests = (stopped, progress) -> new FollowLists.NotFollowingBack(
                notFollowingBack("22", ""), FollowLists.End.DONE, Map.of(), 2, 1, false, Set.of("22"), -1, -1);
        for (int i = 0; i < 2; i++) {
            AccountCleanup.startUnfollow(activity);
            AlertDialog picker = unfollowPicker();
            assertEquals(0, picker.getListView().getCount());
            assertFalse(picker.getButton(DialogInterface.BUTTON_NEUTRAL).isEnabled());
            inBox(picker, "hushfeed_unfollow_restricted").performClick();
            looper.idle();
            assertFalse(picker.getButton(DialogInterface.BUTTON_POSITIVE).isEnabled());
            pickAll(picker);
            picker.cancel();
            countDown();
        }
        assertEquals(List.of(), account.requests);
    }

    @Test public void theCheckSaysWhatTikTokDidntListEvenWithNobodyToUnfollow() {
        AccountCleanup.servicesForTests = new FakeTikTok.Account();
        AccountCleanup.checkerForTests = (stopped, progress) -> new FollowLists.NotFollowingBack(
                new LinkedHashMap<>(), FollowLists.End.DONE, new LinkedHashMap<>(), 489, 479, false);
        AccountCleanup.startUnfollow(activity);
        looper.idle();
        assertEquals("No one to unfollow in the scanned list.\n"
                + "TikTok counts 489 but listed 479. 10 couldn't be checked.", shownText());
        assertFalse(AccountCleanup.running());

        // A list cut at the cap says that instead. A full list still shows both counts.
        FollowLists.NotFollowingBack capped = new FollowLists.NotFollowingBack(new LinkedHashMap<>(),
                FollowLists.End.DONE, new LinkedHashMap<>(), 12_000, 10_000, true);
        assertEquals(List.of("Only the first 10000 accounts you follow were checked."),
                AccountCleanup.checkSummary(activity, capped, true));
        FollowLists.NotFollowingBack whole = new FollowLists.NotFollowingBack(new LinkedHashMap<>(),
                FollowLists.End.DONE, new LinkedHashMap<>(), 479, 479, false);
        assertEquals(List.of("Following: 479 reported, 479 scanned."),
                AccountCleanup.checkSummary(activity, whole, true));
        assertEquals(List.of("Following scanned: 479"), AccountCleanup.checkSummary(activity,
                new FollowLists.NotFollowingBack(Map.of(), FollowLists.End.DONE, Map.of(), -1, 479, false), true));
        assertEquals("no count from TikTok", List.of(), AccountCleanup.checkSummary(activity,
                new FollowLists.NotFollowingBack(new LinkedHashMap<>(), FollowLists.End.DONE), true));
        assertEquals("Checking who you follow: 479", AccountCleanup.checkingText(activity, false, 479, -1));
        assertEquals("Checking who you follow: 479 of 489", AccountCleanup.checkingText(activity, false, 479, 489));
        assertEquals("a list that ran past TikTok's count", "Checking who you follow: 490",
                AccountCleanup.checkingText(activity, false, 490, 489));
        assertEquals("Checking your followers: 7", AccountCleanup.checkingText(activity, true, 7, 489));
    }

    @Test public void aRunThatWasStoppedSaysWhatIsLeftAndOffersNoSecondTry() {
        FakeTikTok.Account account = new FakeTikTok.Account().following("MS4wa", "MS4wb");
        AccountCleanup.servicesForTests = account;
        AccountCleanup.checkerForTests = finds(notFollowingBack("1", "MS4wa", "2", "MS4wb"), new ArrayList<>());
        duringPause = pause -> {
            if (pause == 2) SignedInUser.idForTests = "9999";
        };
        AccountCleanup.startUnfollow(activity);
        unfollowAll();
        countDown();
        assertEquals("Stopped. 1 unfollowed.", shownText());
        assertEquals("Checked: 1\nNot unfollowed: 1", inBox(box(), CleanupBox.DETAIL_TAG).getText().toString());
        assertEquals(View.GONE, box().getButton(DialogInterface.BUTTON_NEUTRAL).getVisibility());
        assertEquals(List.of("MS4wb"), account.following);
    }

    @Test public void signedOutNothingStarts() {
        SignedInUser.idForTests = "";
        AccountCleanup.servicesForTests = new FakeTikTok.Account().withReposts(3);
        AccountCleanup.start(activity, Kind.REPOSTS);
        assertEquals("Sign in to TikTok first", shownText());
        assertFalse(AccountCleanup.running());
    }

    @Test public void switchingAccountsMidRunStopsIt() {
        FakeTikTok.Account account = new FakeTikTok.Account().withLikes(5);
        AccountCleanup.servicesForTests = account;
        duringPause = pause -> {
            if (pause == 2) SignedInUser.idForTests = "9999";
        };
        AccountCleanup.start(activity, Kind.LIKES);
        countDown();
        assertEquals("Stopped. 1 removed.", shownText());
        assertEquals(4, account.likes.size());
    }

    @Test public void signingOutBeforeTheFirstRemovalSaysToSignIn() {
        FakeTikTok.Account account = new FakeTikTok.Account().withLikes(5);
        AccountCleanup.servicesForTests = account;
        duringPause = pause -> SignedInUser.idForTests = "";
        AccountCleanup.start(activity, Kind.LIKES);
        countDown();
        assertEquals("Sign in to TikTok first", shownText());
        assertEquals(5, account.likes.size());
    }

    @Test public void anUnpatchedBuildSaysSoForEachKind() {
        for (Kind kind : Kind.values()) {
            AccountCleanup.start(activity, kind);
            countDown();
            assertEquals(kind.name(), "Not available on this TikTok version", shownText());
            assertFalse(AccountCleanup.running());
        }
        SignedInUser.secIdForTests = "";
        AccountCleanup.servicesForTests = new FakeTikTok.Account().withLikes(2);
        AccountCleanup.start(activity, Kind.LIKES);
        countDown();
        assertEquals("no secure uid to list likes with", "Not available on this TikTok version", shownText());
    }

    @Test public void everyEndHasItsOwnWords() {
        assertEquals("Nothing to remove", AccountCleanup.endText(activity, End.DONE, 0));
        assertEquals("Done. 12 removed.", AccountCleanup.endText(activity, End.DONE, 12));
        assertEquals("Stopped. 3 removed.", AccountCleanup.endText(activity, End.STOPPED, 3));
        assertEquals("TikTok refused. 3 removed.", AccountCleanup.endText(activity, End.REFUSED, 3));
        assertEquals("Network error. 0 removed.", AccountCleanup.endText(activity, End.NETWORK, 0));
        assertEquals("Not available on this TikTok version", AccountCleanup.endText(activity, End.UNSUPPORTED, 4));
        assertEquals("Favorites removed: 7", AccountCleanup.progressText(activity, Kind.FAVORITES, 7));
        assertEquals("Clearing Favorites in 2", AccountCleanup.countdownText(activity, Kind.FAVORITES, false, 2));
        assertEquals("Removing all comments in 3", AccountCleanup.countdownText(activity, Kind.COMMENTS, false, 3));
        assertEquals("Removing the picked comments in 4",
                AccountCleanup.countdownText(activity, Kind.COMMENTS, true, 4));
        assertEquals("Comments removed: 9", AccountCleanup.progressText(activity, Kind.COMMENTS, 9));
        Kind comments = Kind.COMMENTS;
        assertEquals("Done. 12 removed, 2 skipped.", AccountCleanup.endText(activity, comments, End.DONE, 12, 2));
        assertEquals("Done. 0 removed, 1 skipped.", AccountCleanup.endText(activity, comments, End.DONE, 0, 1));
        assertEquals("Stopped. 3 removed, 1 skipped.", AccountCleanup.endText(activity, comments, End.STOPPED, 3, 1));
        assertEquals("TikTok refused. 3 removed, 4 skipped.",
                AccountCleanup.endText(activity, comments, End.REFUSED, 3, 4));
        assertEquals("Network error. 0 removed, 5 skipped.",
                AccountCleanup.endText(activity, comments, End.NETWORK, 0, 5));
        assertEquals("none skipped reads as before", "Done. 12 removed.",
                AccountCleanup.endText(activity, comments, End.DONE, 12, 0));

        Kind unfollow = Kind.NOT_FOLLOWING_BACK;
        assertEquals("Unfollowed: 4", AccountCleanup.progressText(activity, unfollow, 4));
        assertEquals("Done. 12 unfollowed.", AccountCleanup.endText(activity, unfollow, End.DONE, 12));
        assertEquals("Stopped. 3 unfollowed.", AccountCleanup.endText(activity, unfollow, End.STOPPED, 3));
        assertEquals("TikTok refused. 3 unfollowed.", AccountCleanup.endText(activity, unfollow, End.REFUSED, 3));
        assertEquals("Network error. 0 unfollowed.", AccountCleanup.endText(activity, unfollow, End.NETWORK, 0));
        assertEquals("Not available on this TikTok version",
                AccountCleanup.endText(activity, unfollow, End.UNSUPPORTED, 0));
        assertEquals("the other kinds keep their words", "Done. 2 removed.",
                AccountCleanup.endText(activity, Kind.LIKES, End.DONE, 2));
        // #598: what a date range left for want of a time, on a line of its own.
        assertEquals("Done. 2 removed.\nSkipped 3 with no date",
                AccountCleanup.endText(activity, Kind.LIKES, End.DONE, 2, 0, 3));
        assertEquals("Stopped. 1 removed, 1 skipped.\nSkipped one with no date",
                AccountCleanup.endText(activity, comments, End.STOPPED, 1, 1, 1));
        assertEquals("none with no date reads as before", "Done. 2 removed.",
                AccountCleanup.endText(activity, Kind.LIKES, End.DONE, 2, 0, 0));
        assertEquals("Accounts to unfollow: 1. Starting in 3", AccountCleanup.unfollowCountdownText(activity, 1, 3));
        assertEquals("Cancelled", AccountCleanup.checkEndText(activity, FollowLists.End.STOPPED));
        assertEquals("Couldn't check who follows you back. Try again.",
                AccountCleanup.checkEndText(activity, FollowLists.End.CAPPED));
    }

    @Test public void systemNoticesNeedTheInboxHookButLocalVisitControlsDoNot() {
        boolean previous = SettingsStatus.inboxFilterEnabled;
        try {
            SettingsStatus.ghostModeEnabled = true;
            SettingsStatus.accountCleanupEnabled = true;
            SettingsStatus.inboxFilterEnabled = false;
            SettingsMenuPreference privacy = privacyPage();
            assertNotNull(privacy.findPreference("action_clear_profile_views"));
            assertNotNull(privacy.findPreference("action_restore_profile_views"));
            assertNull(privacy.findPreference("action_remove_activity_and_system_notifications"));
            SettingsStatus.inboxFilterEnabled = true;
            assertNotNull(privacyPage().findPreference("action_remove_activity_and_system_notifications"));
        } finally {
            SettingsStatus.inboxFilterEnabled = previous;
        }
    }

    @Test public void thePrivacyPageHasTheCleanupRowsOnlyWithThePatch() {
        SettingsStatus.ghostModeEnabled = true;
        assertEquals(List.of(), cleanupRows(privacyPage()));

        SettingsStatus.accountCleanupEnabled = true;
        SettingsMenuPreference privacy = privacyPage();
        List<Preference> rows = cleanupRows(privacy);
        assertEquals(8, rows.size());
        assertEquals("Remove all reposts", rows.get(0).getTitle().toString());
        assertEquals("Removes every repost from your account one after another.", rows.get(0).getSummary().toString());
        assertEquals("Remove all likes", rows.get(1).getTitle().toString());
        assertEquals("Unlikes every video one after another. A date range goes by the video's post date.",
                rows.get(1).getSummary().toString());
        assertEquals("Clear Favorites", rows.get(2).getTitle().toString());
        assertEquals("Removes every video from Favorites one after another. A date range goes by the "
                + "video's post date.", rows.get(2).getSummary().toString());
        assertEquals("Remove all comments", rows.get(3).getTitle().toString());
        assertEquals("Deletes every comment you've posted one after another.", rows.get(3).getSummary().toString());
        assertEquals("Remove selected comments", rows.get(4).getTitle().toString());
        assertEquals("Pick comments from your comment history to delete.", rows.get(4).getSummary().toString());
        assertEquals("Remove all notifications", rows.get(5).getTitle().toString());
        assertEquals("Deletes every notification on your Activity page one after another.",
                rows.get(5).getSummary().toString());
        assertEquals("Unfollow accounts that don't follow you back", rows.get(6).getTitle().toString());
        assertEquals("Check who doesn't follow you back, then pick who to unfollow.",
                rows.get(6).getSummary().toString());
        assertEquals("Unfollow everyone except the ones you keep", rows.get(7).getTitle().toString());
        assertEquals("Lists everyone you follow so you can pick who to keep, then unfollows the rest one at a time.",
                rows.get(7).getSummary().toString());
        // The date range sits above the removals it applies to (#598).
        // The export of the lists the removals read comes before both (#863).
        int heading = indexOf(privacy, rows.get(0)) - 3;
        assertEquals("Clean up your account", privacy.getPreference(heading).getTitle().toString());
        assertEquals("Export your account lists", privacy.getPreference(heading + 1).getTitle().toString());
        assertEquals("Date range", privacy.getPreference(heading + 2).getTitle().toString());
        assertEquals("Everything\n" + GOES_BY, privacy.getPreference(heading + 2).getSummary().toString());

        // A tap starts the countdown, not a dialog.
        AccountCleanup.servicesForTests = new FakeTikTok.Account();
        Preference likes = rows.get(1);
        assertTrue(likes.getOnPreferenceClickListener().onPreferenceClick(likes));
        assertEquals("Removing all likes in 5", shownText());
        assertNotNull(shownAction());

        // The unfollow row starts with the check, not the countdown.
        AccountCleanup.resetForTests();
        AccountCleanup.servicesForTests = new FakeTikTok.Account();
        List<Runnable> later = new ArrayList<>();
        AccountCleanup.executorForTests = later::add;
        Preference unfollow = rows.get(6);
        assertTrue(unfollow.getOnPreferenceClickListener().onPreferenceClick(unfollow));
        assertEquals("Checking who you follow: 0\nNobody is unfollowed until you pick.", shownText());
        assertEquals(1, later.size());
    }

    @Test public void removeAllCommentsDeletesEveryCommentFromTheHistory() {
        FakeTikTok.Account account = new FakeTikTok.Account().withComments(17);
        AccountCleanup.servicesForTests = account;

        AccountCleanup.start(activity, Kind.COMMENTS);
        assertEquals("Removing all comments in 5", shownText());
        assertEquals("Cancel", shownAction().getText().toString());
        countDown();

        assertEquals("Done. 17 removed.", shownText());
        assertEquals(List.of(), account.comments);
        assertEquals("doGet /tiktok/comment/history/list/v2/ {offset=0, count=15, sort_type=0}",
                account.requests.get(0));
        assertEquals("doPost /aweme/v1/comment/delete/ {cid=c0}", account.requests.get(1));
        assertEquals(17, account.requests.stream().filter(request -> request.startsWith("doPost ")).count());
        assertFalse("a comment TikTok took down isn't asked about",
                account.requests.stream().anyMatch(request -> request.contains("taken-down")));
        assertEquals("every request but the first waited", account.requests.size() - 1, pauses.size());
    }

    public static final class NoticeHolder {
        public final View itemView;
        NoticeHolder(Activity context) { itemView = new View(context); }
    }

    public static final class NoticePod {
        public final NoticeCell entranceCell;
        NoticePod(int id, int group) { entranceCell = new NoticeCell(id, group); }
    }

    public static final class NoticeCell {
        public final int cellId;
        public final int group;
        NoticeCell(int id, int group) { this.cellId = id; this.group = group; }
        public boolean isSystemNoticeBox() { return cellId == 3; }
    }

    private void bindNotice(int id, int group) {
        InboxFilter.onRowBound(new NoticeHolder(activity), 0, new NoticePod(id, group));
    }

    private FakeTikTok.Account bothNoticeLists() {
        SettingsStatus.accountCleanupEnabled = true;
        SettingsStatus.inboxFilterEnabled = true;
        FakeTikTok.Account account = new FakeTikTok.Account().withNotices(1, JUN_8);
        account.systemPages.put("", "{\"status_code\":0,\"notice_list\":{\"group\":903,\"notice_list\":["
                + "{\"nid\":\"s0\",\"create_time\":" + JUN_7 + "},"
                + "{\"nid\":\"n0\",\"create_time\":" + JUN_8 + "}],"
                + "\"has_more\":true,\"min_time\":90,\"max_time\":180,\"cursor\":\"page2\","
                + "\"common_last_read_time\":100}}");
        account.systemPages.put("page2", "{\"status_code\":0,\"notice_list\":{\"group\":903,\"notice_list\":["
                + "{\"nid\":\"s1\",\"create_time\":" + (JUN_5 * 1000L) + "}],\"has_more\":false}}");
        AccountCleanup.servicesForTests = account;
        bindNotice(3, 903);
        bindNotice(9, 786);
        return account;
    }

    @Test public void bothNoticeBoxesUseTheAccountGroupAndNativeSystemCursor() throws Exception {
        FakeTikTok.Account account = bothNoticeLists();
        AccountCleanup.start(activity, Kind.NOTIFICATIONS_AND_SYSTEM);
        assertTrue(account.requests.isEmpty());
        countDown();
        assertEquals("Done. 3 removed.", shownText());
        assertEquals(List.of(), account.notices);
        assertEquals(3, account.requests.stream().filter(r -> r.startsWith("doPost ")).count());
        assertTrue(account.requests.contains("doPost /aweme/v1/notice/del/ {} query {notice_id=s0}"));
        assertTrue(account.requests.contains("doPost /aweme/v1/notice/del/ {} query {notice_id=s1}"));
        org.json.JSONObject first = account.systemGets.get(0);
        assertEquals(903, first.getInt("group"));
        assertEquals(20, first.getInt("count"));
        assertEquals(0L, first.getLong("max_time"));
        assertEquals(0L, first.getLong("min_time"));
        org.json.JSONObject last = account.systemGets.get(account.systemGets.size() - 1);
        assertEquals("page2", last.getString("cursor"));
        assertEquals(180L, last.getLong("max_time"));
        assertEquals(90L, last.getLong("min_time"));
        assertEquals(100L, last.getLong("first_read_time_in_session"));
        assertTrue("one pause between every pair of requests", pauses.size() >= account.requests.size() - 1);
    }

    @Test public void bothNoticeBoxesRespectTheRangeAndLeaveNewerActivityAlone() {
        inNewYork();
        FakeTikTok.Account account = bothNoticeLists();
        Settings.ACCOUNT_CLEANUP_RANGE.save("older 2025-06-06");
        AccountCleanup.start(activity, Kind.NOTIFICATIONS_AND_SYSTEM);
        countDown();
        assertEquals(List.of("n0"), account.notices);
        assertEquals(List.of("doPost /aweme/v1/notice/del/ {} query {notice_id=s1}"),
                account.requests.stream().filter(r -> r.startsWith("doPost ")).toList());
    }

    @Test public void aDifferentAccountsSystemBoxNeverStartsTheCombinedAction() {
        FakeTikTok.Account account = bothNoticeLists();
        SignedInUser.idForTests = "7222";
        bindNotice(1, 903);
        AccountCleanup.start(activity, Kind.NOTIFICATIONS_AND_SYSTEM);
        countDown();
        assertTrue(account.requests.isEmpty());
        assertFalse(AccountCleanup.running());
    }

    @Test public void aWrongSystemGroupNeverDeletesActivityInstead() {
        FakeTikTok.Account account = bothNoticeLists();
        account.systemPages.put("", "{\"status_code\":0,\"notice_list\":{\"group\":999,"
                + "\"notice_list\":[{\"nid\":\"other\"}]}}");
        AccountCleanup.start(activity, Kind.NOTIFICATIONS_AND_SYSTEM);
        countDown();
        assertEquals(List.of("n0"), account.notices);
        assertFalse(account.requests.stream().anyMatch(r -> r.startsWith("doPost ")));
        assertFalse(shownText().startsWith("Done"));
    }

    @Test public void anUnreadableSystemRowStopsCleanupBeforeAnythingIsDeleted() {
        FakeTikTok.Account account = bothNoticeLists();
        account.systemPages.put("", "{\"status_code\":0,\"notice_list\":{\"group\":903,"
                + "\"notice_list\":[{\"nid\":\"s0\"},{}],\"has_more\":false}}");
        AccountCleanup.start(activity, Kind.NOTIFICATIONS_AND_SYSTEM);
        countDown();
        assertFalse(account.requests.stream().anyMatch(r -> r.startsWith("doPost ")));
        assertFalse(shownText().startsWith("Done"));
    }

    @Test public void malformedNoticeIdsBlockBothListsBeforeRemoval() {
        for (String id : List.of(" null ", "\u2003", "null", "s0 s1")) {
            for (boolean system : new boolean[]{true, false}) {
                FakeTikTok.Account account = bothNoticeLists();
                if (system) {
                    account.systemPages.put("", "{\"status_code\":0,\"notice_list\":{\"group\":903,"
                            + "\"notice_list\":[{\"nid\":\"" + id + "\"}],\"has_more\":false}}");
                } else {
                    account.notices.add(id);
                    account.noticeTimes.put(id, JUN_8);
                }
                AccountCleanup.start(activity, Kind.NOTIFICATIONS_AND_SYSTEM);
                countDown();
                assertFalse(account.requests.stream().anyMatch(r -> r.startsWith("doPost ")));
                assertFalse(shownText().startsWith("Done"));
            }
        }
    }

    @Test public void bothNoticeBoxesTreatValidIdsAsOpaque() {
        FakeTikTok.Account account = bothNoticeLists();
        account.notices.add("abc.123");
        account.noticeTimes.put("abc.123", JUN_7);
        account.systemPages.put("", "{\"status_code\":0,\"notice_list\":{\"group\":903,"
                + "\"notice_list\":[{\"nid\":\"a+b=\"},{\"nid\":9901}],\"has_more\":false}}");
        AccountCleanup.start(activity, Kind.NOTIFICATIONS_AND_SYSTEM);
        countDown();
        assertEquals(List.of(), account.notices);
        for (String id : List.of("n0", "abc.123", "a+b=", "9901")) {
            assertTrue(account.requests.contains("doPost /aweme/v1/notice/del/ {} query {notice_id=" + id + "}"));
        }
    }

    @Test public void checkingTheListsLeavesUnselectedNotificationsUnread() {
        FakeTikTok.Account account = bothNoticeLists();
        account.activityUnavailable = true;
        AccountCleanup.start(activity, Kind.NOTIFICATIONS_AND_SYSTEM);
        countDown();
        assertEquals(0, account.systemGets.get(0).optInt("is_mark_read", -1));
        assertFalse(account.requests.stream().anyMatch(r -> r.contains("\"is_mark_read\":1")));
    }

    @Test public void bothNoticeBoxesRequireAnActivityResponseBeforeAnyDelete() {
        FakeTikTok.Account account = bothNoticeLists();
        account.activityUnavailable = true;
        AccountCleanup.start(activity, Kind.NOTIFICATIONS_AND_SYSTEM);
        countDown();
        assertFalse(account.requests.stream().anyMatch(r -> r.startsWith("doPost ")));
        assertFalse(shownText().startsWith("Done"));
        assertFalse("Nothing to remove".equals(shownText()));
    }

    @Test public void bothNoticeBoxesCanBeCancelledBeforeReadingEitherOne() {
        FakeTikTok.Account account = bothNoticeLists();
        AccountCleanup.start(activity, Kind.NOTIFICATIONS_AND_SYSTEM);
        assertEquals("Cancel", shownAction().getText().toString());
        shownAction().performClick();
        countDown();
        assertTrue(account.requests.isEmpty());
        assertFalse(AccountCleanup.running());
    }

    @Test public void bothNoticeBoxesCheckTheAccountBetweenTheirListRequests() {
        FakeTikTok.Account account = bothNoticeLists();
        duringPause = n -> SignedInUser.idForTests = "7223";
        AccountCleanup.start(activity, Kind.NOTIFICATIONS_AND_SYSTEM);
        countDown();
        assertEquals(1, account.systemGets.size());
        assertEquals(1, account.requests.size());
        assertEquals(List.of("n0"), account.notices);
    }

    @Test public void switchingDuringTheNotificationCountdownNeverAdoptsTheNextAccount() {
        FakeTikTok.Account account = bothNoticeLists();
        AccountCleanup.start(activity, Kind.NOTIFICATIONS);
        SignedInUser.idForTests = "7224";
        countDown();
        assertTrue(account.requests.isEmpty());
        assertFalse(AccountCleanup.running());
    }

    @Test public void removeAllNotificationsDeletesEveryNotificationOnTheActivityPage() {
        // #622: the Activity page's "All activity" list, read a page at a time and deleted one by
        // one with TikTok's own delete, its id in the query.
        FakeTikTok.Account account = new FakeTikTok.Account().withNotices(23, JUN_8);
        AccountCleanup.servicesForTests = account;

        AccountCleanup.start(activity, Kind.NOTIFICATIONS);
        assertEquals("Removing all notifications in 5", shownText());
        countDown();

        assertEquals("Done. 23 removed.", shownText());
        assertEquals(List.of(), account.notices);
        assertEquals("doGet /aweme/v1/notice/multi/ {group_list=[{\"count\":20,\"group\":602,\"is_mark_read\":0,"
                + "\"max_time\":0,\"min_time\":0}], scenario=0}", account.requests.get(0));
        assertEquals("doPost /aweme/v1/notice/del/ {} query {notice_id=n0}", account.requests.get(1));
        assertEquals(23, account.requests.stream().filter(request -> request.startsWith("doPost ")).count());
        assertEquals("every request but the first waited", account.requests.size() - 1, pauses.size());
    }

    @Test public void aNotificationTikTokWontDeleteIsSkippedAndTheRestGo() {
        FakeTikTok.Account account = new FakeTikTok.Account().withNotices(23, JUN_8);
        account.noticeDeleteAnswers.put("n1", "{\"status_code\":2001,\"status_msg\":\"can't delete\"}");
        AccountCleanup.servicesForTests = account;

        AccountCleanup.start(activity, Kind.NOTIFICATIONS);
        countDown();

        assertEquals("Done. 22 removed, 1 skipped.", shownText());
        assertEquals(List.of("n1"), account.notices);
    }

    @Test public void aDateRangeDeletesOnlyTheNotificationsInIt() {
        // Older pages are asked for by the oldest time so far, past the ones a range leaves.
        inNewYork();
        FakeTikTok.Account account = new FakeTikTok.Account().withNotices(40, JUN_6 + 24 * 60);
        AccountCleanup.servicesForTests = account;
        Settings.ACCOUNT_CLEANUP_RANGE.save("older 2025-06-06");

        AccountCleanup.start(activity, Kind.NOTIFICATIONS);
        assertEquals("Removing notifications in 5\nOnly ones older than Jun 6, 2025", shownText());
        countDown();

        assertEquals("Done. 15 removed.", shownText());
        // n0 to n24 were made on Jun 6, from 12:24am down to midnight, so they stay. The whole
        // first page was theirs, so the second was asked for from n19's time.
        assertEquals(java.util.stream.IntStream.rangeClosed(0, 24).mapToObj(index -> "n" + index).toList(),
                account.notices);
        assertTrue(account.requests.stream().anyMatch(request -> request.startsWith("doGet ")
                && request.contains("\"max_time\":" + (JUN_6 + 5 * 60))));
    }

    @Test public void aCommentOnAVideoThatsGoneIsSkippedAndTheRestAreDeleted() {
        // #557: TikTok refuses the delete of a comment whose video was deleted or made private
        // with a status code about that comment. The run used to stop there with 0 removed.
        FakeTikTok.Account account = new FakeTikTok.Account().withComments(5);
        account.commentDeleteAnswers.put("c0", "{\"status_code\":2065,\"status_msg\":\"This video is unavailable\"}");
        account.commentDeleteAnswers.put("c3", new FakeTikTok.ApiServerException(2065));
        AccountCleanup.servicesForTests = account;

        AccountCleanup.start(activity, Kind.COMMENTS);
        countDown();

        assertEquals("Done. 3 removed, 2 skipped.", shownText());
        assertEquals(List.of("c0", "c3"), account.comments);
        assertEquals("each refused comment was asked again the comment history's way", 7,
                account.requests.stream().filter(request -> request.startsWith("doPost ")).count());
        assertTrue(account.requests.contains("doPost /aweme/v1/comment/delete/ {cid=c3, scenario=5}"));
        assertFalse(AccountCleanup.running());
    }

    @Test public void aCommentOnAVideoYouCantSeeIsDeletedTheWayCommentHistoryDeletesIt() {
        // #557: a plain delete of a comment on a video made private since is refused, while
        // TikTok's own comment history deletes it. Its comment panel adds scenario 5 for those.
        FakeTikTok.Account account = new FakeTikTok.Account().withComments(4);
        account.commentsOnVideosYouCantSee.add("c1");
        account.commentsOnVideosYouCantSee.add("c2");
        AccountCleanup.servicesForTests = account;

        AccountCleanup.start(activity, Kind.COMMENTS);
        countDown();

        assertEquals("Done. 4 removed.", shownText());
        assertTrue("left on the account: " + account.comments, account.comments.isEmpty());
        List<String> posts = account.requests.stream().filter(request -> request.startsWith("doPost ")).toList();
        assertEquals(List.of(
                "doPost /aweme/v1/comment/delete/ {cid=c0}",
                "doPost /aweme/v1/comment/delete/ {cid=c1}",
                "doPost /aweme/v1/comment/delete/ {cid=c1, scenario=5}",
                "doPost /aweme/v1/comment/delete/ {cid=c2}",
                "doPost /aweme/v1/comment/delete/ {cid=c2, scenario=5}",
                "doPost /aweme/v1/comment/delete/ {cid=c3}"), posts);
        assertEquals("every request but the first waited", account.requests.size() - 1, pauses.size());
    }

    @Test public void aPickedCommentOnAVideoYouCantSeeIsDeletedToo() {
        FakeTikTok.Account account = new FakeTikTok.Account().withComments(3);
        account.commentsOnVideosYouCantSee.add("c1");
        AccountCleanup.servicesForTests = account;

        AccountCleanup.startPicked(activity, List.of("c1"));
        countDown();

        assertEquals("Done. 1 removed.", shownText());
        assertEquals(List.of("c0", "c2"), account.comments);
    }

    @Test public void aPickedCommentOnAVideoThatsGoneIsSkipped() {
        FakeTikTok.Account account = new FakeTikTok.Account().withComments(4);
        account.commentDeleteAnswers.put("c1", "{\"status_code\":2065,\"status_msg\":\"This video is unavailable\"}");
        AccountCleanup.servicesForTests = account;

        AccountCleanup.startPicked(activity, List.of("c1", "c2"));
        countDown();

        assertEquals("Done. 1 removed, 1 skipped.", shownText());
        assertEquals(List.of("c0", "c1", "c3"), account.comments);
    }

    @Test public void aCaptchaARateLimitOrSigningOutStillStopsTheCommentRun() {
        Object[] refusals = {
                new FakeTikTok.BdTuringCaptchaException(),
                new FakeTikTok.HttpResponseException(429),
                new FakeTikTok.HttpResponseException(403),
                "{\"status_code\":8,\"status_msg\":\"Please log in\"}",
                new FakeTikTok.ApiServerException(AccountCleanupSources.SIGNED_OUT_STATUS),
                "<html>not JSON</html>",
        };
        for (Object refusal : refusals) {
            FakeTikTok.Account account = new FakeTikTok.Account().withComments(3);
            account.commentDeleteAnswers.put("c1", refusal);
            AccountCleanup.servicesForTests = account;

            AccountCleanup.start(activity, Kind.COMMENTS);
            countDown();

            assertEquals("after " + refusal, "TikTok refused. 1 removed.", shownText());
            assertEquals("after " + refusal, List.of("c1", "c2"), account.comments);
            assertFalse(AccountCleanup.running());
        }
    }

    @Test public void tenCommentsInARowRefusedOneByOneStopTheRun() {
        FakeTikTok.Account account = new FakeTikTok.Account().withComments(14);
        for (int index = 0; index < 14; index++) {
            account.commentDeleteAnswers.put("c" + index, "{\"status_code\":2065,\"status_msg\":\"no\"}");
        }
        AccountCleanup.servicesForTests = account;

        AccountCleanup.start(activity, Kind.COMMENTS);
        countDown();

        assertEquals("TikTok refused. 0 removed, 10 skipped.", shownText());
        assertEquals("ten comments, each asked twice", 20,
                account.requests.stream().filter(request -> request.startsWith("doPost ")).count());
        assertEquals(14, account.comments.size());
    }

    @Test public void aCommentHistoryTikTokWontListEndsTheRun() {
        FakeTikTok.Account account = new FakeTikTok.Account().withComments(3);
        account.commentHistoryStatus = 8;
        AccountCleanup.servicesForTests = account;

        AccountCleanup.start(activity, Kind.COMMENTS);
        countDown();

        assertEquals("TikTok refused. 0 removed.", shownText());
        assertEquals(3, account.comments.size());
        assertFalse(AccountCleanup.running());
    }

    @Test public void pickedCommentsAreTheOnlyOnesDeleted() {
        FakeTikTok.Account account = new FakeTikTok.Account().withComments(5);
        AccountCleanup.servicesForTests = account;

        AccountCleanup.startPicked(activity, List.of());
        assertFalse("nothing picked starts nothing", AccountCleanup.running());

        AccountCleanup.startPicked(activity, List.of("c3", "c1"));
        assertEquals("Removing the picked comments in 5", shownText());
        countDown();

        assertEquals("Done. 2 removed.", shownText());
        assertEquals(List.of("c0", "c2", "c4"), account.comments);
        assertEquals("the history isn't read again, only the picked ones go", List.of(
                "doPost /aweme/v1/comment/delete/ {cid=c3}",
                "doPost /aweme/v1/comment/delete/ {cid=c1}"), account.requests);
    }

    @Test public void thePickerListsYourCommentsAndRemovesTheTickedOnes() {
        SettingsStatus.ghostModeEnabled = true;
        SettingsStatus.accountCleanupEnabled = true;
        FakeTikTok.Account account = new FakeTikTok.Account().withComments(20);
        AccountCleanup.servicesForTests = account;
        Preference picker = row(privacyPage(), "action_pick_comments");

        assertTrue(picker.getOnPreferenceClickListener().onPreferenceClick(picker));
        looper.idle();
        AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        assertNotNull("a tap opens the list", dialog);
        assertTrue(dialog.isShowing());
        ListView list = dialog.getWindow().getDecorView().findViewWithTag("hushfeed_comment_picker_list");
        Button remove = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Button more = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        assertEquals("one page of the history", 15, list.getAdapter().getCount());
        assertEquals(View.VISIBLE, list.getVisibility());
        assertFalse("nothing ticked, nothing to remove", remove.isEnabled());
        assertEquals(View.VISIBLE, more.getVisibility());

        assertTrue(more.performClick());
        looper.idle();
        assertEquals(20, list.getAdapter().getCount());
        assertEquals("the history has no more", View.GONE, more.getVisibility());

        list.performItemClick(list.getAdapter().getView(3, null, list), 3, 3);
        list.performItemClick(list.getAdapter().getView(16, null, list), 16, 16);
        list.performItemClick(list.getAdapter().getView(5, null, list), 5, 5);
        list.performItemClick(list.getAdapter().getView(5, null, list), 5, 5);
        CheckBox fourth = (CheckBox) ((ViewGroup) list.getAdapter().getView(3, null, list)).getChildAt(0);
        assertEquals("said c3", fourth.getText().toString());
        assertTrue(fourth.isChecked());
        CheckBox sixth = (CheckBox) ((ViewGroup) list.getAdapter().getView(5, null, list)).getChildAt(0);
        assertFalse("a second tap takes the tick off", sixth.isChecked());
        assertTrue(remove.isEnabled());
        assertEquals("nothing goes out before Remove", 2, account.requests.size());

        assertTrue(remove.performClick());
        looper.idle();
        assertFalse(dialog.isShowing());
        assertEquals("Removing the picked comments in 5", shownText());
        countDown();

        assertEquals("Done. 2 removed.", shownText());
        assertEquals(18, account.comments.size());
        assertFalse(account.comments.contains("c3"));
        assertFalse(account.comments.contains("c16"));
        assertTrue(account.comments.contains("c5"));
    }

    @Test public void thePickerSaysWhyItHasNothingToShow() {
        SettingsStatus.ghostModeEnabled = true;
        SettingsStatus.accountCleanupEnabled = true;
        FakeTikTok.Account account = new FakeTikTok.Account();
        account.commentHistoryStatus = 8;
        AccountCleanup.servicesForTests = account;
        Preference picker = row(privacyPage(), "action_pick_comments");

        assertTrue(picker.getOnPreferenceClickListener().onPreferenceClick(picker));
        looper.idle();
        AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        TextView state = dialog.getWindow().getDecorView().findViewWithTag("hushfeed_comment_picker_state");
        assertEquals("TikTok refused to list your comments", state.getText().toString());
        assertEquals("asking again stays possible", View.VISIBLE,
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).getVisibility());

        account.commentHistoryStatus = 0;
        assertTrue(dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick());
        looper.idle();
        assertEquals("No comments to show", state.getText().toString());
        assertFalse(dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
        dialog.dismiss();

        SignedInUser.idForTests = "";
        assertTrue(picker.getOnPreferenceClickListener().onPreferenceClick(picker));
        looper.idle();
        assertEquals("Sign in to TikTok first", shownText());
    }

    @Test public void aDateRangeTakesTheRepostsYouMadeInItByWhenYouReposted() {
        // #598: only the reposts made from June 5 to June 7, both days included.
        inNewYork();
        FakeTikTok.Account account = new FakeTikTok.Account().withReposts(5);
        account.made.put("r0", JUN_5 - 1);
        account.made.put("r1", JUN_5);
        account.made.put("r3", JUN_8 - 1);
        account.made.put("r4", JUN_8);
        // r2 lists only another account's repost. Every video was posted inside the range, and
        // another account reposted each there too; neither is when you reposted it.
        for (String id : account.reposts) account.posted.put(id, JUN_6);
        AccountCleanup.servicesForTests = account;
        Settings.ACCOUNT_CLEANUP_RANGE.save("between 2025-06-05 2025-06-07");

        AccountCleanup.start(activity, Kind.REPOSTS);
        assertEquals("Removing reposts in 5\nOnly ones from Jun 5, 2025 to Jun 7, 2025", shownText());
        countDown();

        assertEquals("Done. 2 removed.\nSkipped one with no date", shownText());
        assertEquals(List.of("r0", "r2", "r4"), account.reposts);
        assertEquals(List.of(
                REPOSTS_FIRST_PAGE,
                "deleteUpvote {item_id=r1, carrier_type=0}",
                "deleteUpvote {item_id=r3, carrier_type=0}",
                REPOSTS_FIRST_PAGE), account.requests);
    }

    @Test public void likesGoByTheVideosPostDateAndTheEndOutOfSightIsAToastALine() {
        inNewYork();
        FakeTikTok.Account account = new FakeTikTok.Account().withLikes(5);
        account.posted.put("l0", JUN_5 - 1);
        // June 5 itself isn't older than June 5.
        account.posted.put("l1", JUN_5);
        account.posted.put("l3", 1_600_000_000L);
        account.posted.put("l4", JUN_8);
        // l2's video lists no post time.
        AccountCleanup.servicesForTests = account;
        List<Runnable> later = new ArrayList<>();
        AccountCleanup.executorForTests = later::add;
        Settings.ACCOUNT_CLEANUP_RANGE.save("older 2025-06-05");

        AccountCleanup.start(activity, Kind.LIKES);
        assertEquals("Removing likes in 5\nOnly videos posted before Jun 5, 2025", shownText());
        countDown();
        // Settings closed while it ran, its box with it, so the end can't be a banner: one toast
        // per line, since a toast cuts off what doesn't fit two lines.
        assertTrue(box().getButton(DialogInterface.BUTTON_POSITIVE).performClick());
        looper.idle();
        content.setTag(null);
        ShadowToast.reset();
        later.get(0).run();
        looper.idle();

        assertEquals(List.of("l1", "l2", "l4"), account.likes);
        assertEquals(2, ShadowToast.shownToastCount());
        assertTrue(ShadowToast.showedToast("Done. 2 removed."));
        assertTrue(ShadowToast.showedToast("Skipped one with no date"));
    }

    @Test public void aDateRangeLeavesTheUnavailableFavoritesAlone() {
        // Those have no post date to go by, so the request that clears them all isn't sent.
        inNewYork();
        FakeTikTok.Account account = new FakeTikTok.Account().withFavorites(3).withUnavailableFavorites(2);
        account.posted.put("f0", JUN_6 - 1);
        account.posted.put("f1", JUN_6);
        account.posted.put("f2", JUN_8);
        AccountCleanup.servicesForTests = account;
        Settings.ACCOUNT_CLEANUP_RANGE.save("newer 2025-06-05");

        AccountCleanup.start(activity, Kind.FAVORITES);
        assertEquals("Removing Favorites in 5\nOnly videos posted after Jun 5, 2025", shownText());
        countDown();

        assertEquals("Done. 2 removed.", shownText());
        assertEquals(List.of("f0"), account.favorites);
        assertEquals(List.of("u0", "u1"), account.unavailable);
        assertEquals(List.of(
                "list {cursor=0, count=20}",
                "collect {aweme_id=f1, action=0}",
                "collect {aweme_id=f2, action=0}",
                "list {cursor=0, count=20}"), account.requests);
    }

    @Test public void aCommentWithNoTextIsLoggedByWhatItHolds() {
        // #650 on the S22: three sticker comments went as "Removed: 7707095675251983135 (Nov 11, 2026)".
        inNewYork();
        FakeTikTok.Account account = new FakeTikTok.Account().withComments(4);
        account.made.put("c0", JUN_8);
        account.made.put("c1", JUN_7);
        account.made.put("c2", JUN_5);
        account.made.put("c3", JUN_5);
        account.media.put("c0", "sticker");
        account.media.put("c1", "audio");
        account.media.put("c2", "photo");
        AccountCleanup.servicesForTests = account;

        AccountCleanup.start(activity, Kind.COMMENTS);
        countDown();

        assertEquals("Done. 4 removed.", shownText());
        assertEquals(List.of(
                "Removed: \"said c3\" (Jun 5, 2025)",
                "Removed: [No text] (Jun 5, 2025)",
                "Removed: [Voice comment] (Jun 7, 2025)",
                "Removed: [Sticker] (Jun 8, 2025)"), boxLog());
    }

    @Test public void commentsGoByWhenYouPostedThemAndPickedOnesTakeNoRange() {
        inNewYork();
        FakeTikTok.Account account = new FakeTikTok.Account().withComments(4);
        account.made.put("c0", JUN_8);
        account.made.put("c1", JUN_7);
        // c2 lists no create_time.
        account.made.put("c2", 0L);
        account.made.put("c3", JUN_5 - 1);
        AccountCleanup.servicesForTests = account;
        // Saved last day first, it reads the same.
        Settings.ACCOUNT_CLEANUP_RANGE.save("between 2025-06-07 2025-06-05");

        AccountCleanup.start(activity, Kind.COMMENTS);
        assertEquals("Removing comments in 5\nOnly ones from Jun 5, 2025 to Jun 7, 2025", shownText());
        countDown();

        assertEquals("Done. 1 removed.\nSkipped one with no date", shownText());
        assertEquals(List.of("c0", "c2", "c3"), account.comments);
        assertEquals("the ones outside the range get no line of their own", List.of(
                "Left \"said c2\": no date",
                "Removed: \"said c1\" (Jun 7, 2025)"), boxLog());
        assertEquals("Checked: 4", inBox(box(), CleanupBox.DETAIL_TAG).getText().toString());

        AccountCleanup.startPicked(activity, List.of("c0"));
        assertEquals("Removing the picked comments in 5", shownText());
        countDown();
        assertEquals("Done. 1 removed.", shownText());
        assertEquals(List.of("c2", "c3"), account.comments);
    }

    /** A TikTok id made at {@code seconds}: the time sits in the id's top 32 bits. */
    private static String idMadeAt(long seconds, int serial) {
        return Long.toString((seconds << 32) | serial);
    }

    @Test public void commentsGoByTheTimeInTheirIdWhenTheHistoryGivesNone() {
        // TikTok 48.1.3's comment history lists no create_time, so every comment was left as
        // having no date and an Older than range removed none of hundreds (#650).
        inNewYork();
        FakeTikTok.Account account = new FakeTikTok.Account();
        String newer = idMadeAt(JUN_8, 1);
        String older = idMadeAt(JUN_5 - 1, 2);
        String oldest = idMadeAt(1_600_000_000L, 3);
        for (String cid : List.of(newer, older, oldest)) {
            account.comments.add(cid);
            account.made.put(cid, 0L);
        }
        AccountCleanup.servicesForTests = account;
        Settings.ACCOUNT_CLEANUP_RANGE.save("older 2025-06-05");

        AccountCleanup.start(activity, Kind.COMMENTS);
        countDown();

        assertEquals("Done. 2 removed.", shownText());
        assertEquals(List.of(newer), account.comments);
    }

    @Test public void likesGoByTheTimeInTheVideosIdWhenTheVideoGivesNone() {
        inNewYork();
        FakeTikTok.Account account = new FakeTikTok.Account();
        String newer = idMadeAt(JUN_8, 7);
        String older = idMadeAt(JUN_5 - 1, 8);
        account.likes.add(newer);
        account.likes.add(older);
        AccountCleanup.servicesForTests = account;
        Settings.ACCOUNT_CLEANUP_RANGE.save("older 2025-06-05");

        AccountCleanup.start(activity, Kind.LIKES);
        countDown();

        assertEquals("Done. 1 removed.", shownText());
        assertEquals(List.of(newer), account.likes);
    }

    @Test public void anIdsTimeIsReadOnlyWhenItsBelievable() {
        assertEquals(JUN_5, AccountCleanupSources.idSeconds(idMadeAt(JUN_5, 42)));
        assertEquals(0L, AccountCleanupSources.idSeconds("c1"));
        assertEquals(0L, AccountCleanupSources.idSeconds(""));
        assertEquals(0L, AccountCleanupSources.idSeconds(null));
        assertEquals("a small number holds no time", 0L, AccountCleanupSources.idSeconds("12345"));
        assertEquals("a time to come is no time", 0L,
                AccountCleanupSources.idSeconds(idMadeAt(System.currentTimeMillis() / 1000L + 3 * 86_400L, 1)));
        assertEquals("too long for a number", 0L, AccountCleanupSources.idSeconds("99999999999999999999"));
    }

    @Test public void aCommentsTimeComesFromItsEntryBeforeItsId() throws Exception {
        String cid = idMadeAt(JUN_5, 1);
        assertEquals(JUN_7, AccountCleanupSources.postedSeconds(
                new org.json.JSONObject("{\"create_time\":" + JUN_7 + "}"), cid));
        assertEquals("a nested comment's", JUN_6, AccountCleanupSources.postedSeconds(
                new org.json.JSONObject("{\"comment\":{\"create_time\":" + JUN_6 + "}}"), cid));
        assertEquals("written as text", JUN_7, AccountCleanupSources.postedSeconds(
                new org.json.JSONObject("{\"create_time\":\"" + JUN_7 + "\"}"), cid));
        assertEquals("the id's when the entry has none", JUN_5, AccountCleanupSources.postedSeconds(
                new org.json.JSONObject("{\"text\":\"hi\"}"), cid));
        assertEquals("neither", 0L, AccountCleanupSources.postedSeconds(
                new org.json.JSONObject("{\"text\":\"hi\"}"), "c1"));
    }

    @Test public void theBoxsCountTimeLeftAndLabels() {
        assertEquals("Comments removed: 35 of 216", CleanupBox.countText(activity, Kind.COMMENTS, 35, 216));
        assertEquals("Unfollowed: 2 of 5", CleanupBox.countText(activity, Kind.NOT_FOLLOWING_BACK, 2, 5));
        assertEquals("with no total, the running count", "Likes removed: 3",
                CleanupBox.countText(activity, Kind.LIKES, 3, -1));

        assertEquals("Less than a minute left", CleanupBox.timeLeftText(activity, 0L, 0, 10));
        assertEquals("Less than a minute left", CleanupBox.timeLeftText(activity, 30_000L, 1, 2));
        assertEquals("About 1 min left", CleanupBox.timeLeftText(activity, 60_000L, 1, 2));
        // 35 done in 78.75 s is 2.25 s each, and 181 to go take 407 s: 7 minutes, rounded up.
        assertEquals("About 7 min left", CleanupBox.timeLeftText(activity, 78_750L, 35, 216));

        assertEquals("\"two lines\"", CleanupBox.quoted("two\nlines"));
        String longer = new String(new char[70]).replace('\0', 'x');
        assertEquals("\"" + longer.substring(0, CleanupBox.LABEL_CHARACTERS) + "...\"", CleanupBox.quoted(longer));

        assertEquals("Unfollowed: @someone", AccountCleanup.logLine(activity, Kind.NOT_FOLLOWING_BACK,
                CleanupRunner.Outcome.REMOVED, "1", "@someone", 0L, 0));
        assertEquals("Removed: 7001", AccountCleanup.logLine(activity, Kind.LIKES,
                CleanupRunner.Outcome.REMOVED, "7001", null, 0L, 0));
        assertEquals("Skipped \"hi\": TikTok refused it", AccountCleanup.logLine(activity, Kind.COMMENTS,
                CleanupRunner.Outcome.SKIPPED, "c1", "hi", 0L, 0));
        assertNull("one a range left for its date gets no line", AccountCleanup.logLine(activity, Kind.COMMENTS,
                CleanupRunner.Outcome.OUTSIDE_RANGE, "c1", "hi", JUN_5, 0));
    }

    private static ActivityManager.RunningAppProcessInfo tiktokAt(int importance) {
        ActivityManager.RunningAppProcessInfo process = new ActivityManager.RunningAppProcessInfo();
        process.pid = android.os.Process.myPid();
        process.uid = android.os.Process.myUid();
        process.processName = "com.zhiliaoapp.musically";
        process.importance = importance;
        return process;
    }

    @Test public void theRunWaitsWhileTikTokIsInTheBackground() {
        // TikTok drops what it's asked to send once it has been in the background a minute, which
        // ended a run with a network error after the phone went to the home screen (#650).
        FakeTikTok.Account account = new FakeTikTok.Account().withComments(3);
        AccountCleanup.servicesForTests = account;
        ShadowActivityManager manager = Shadows.shadowOf(activity.getSystemService(ActivityManager.class));
        boolean[] away = {false};
        account.dropping = () -> away[0];
        List<Integer> sentAway = new ArrayList<>();
        duringPause = pause -> {
            // Home before the second delete, back to TikTok a few waits later.
            if (pause == 2) {
                away[0] = true;
                manager.setProcesses(List.of(tiktokAt(ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED)));
            } else if (pause == 6) {
                sentAway.add(account.requests.size());
                away[0] = false;
                manager.setProcesses(List.of(tiktokAt(ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND)));
            }
        };
        try {
            AccountCleanup.start(activity, Kind.COMMENTS);
            countDown();

            assertEquals("Done. 3 removed.", shownText());
            assertEquals(List.of(), account.comments);
            assertEquals("nothing went out while TikTok was away: the history read and one delete",
                    List.of(2), sentAway);
            assertEquals("waits 3 to 5 looked again a second apart", List.of(
                    CleanupRunner.AWAY_CHECK_MS, CleanupRunner.AWAY_CHECK_MS, CleanupRunner.AWAY_CHECK_MS),
                    pauses.subList(2, 5));
            assertTrue(boxLog().toString(), boxLog().contains("Paused while TikTok wasn't on screen"));
        } finally {
            manager.setProcesses(List.of(tiktokAt(ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND)));
        }
    }

    @Test public void theDateRangeRowSetsTheRangeOnThePhonesCalendar() {
        inNewYork();
        SettingsStatus.ghostModeEnabled = true;
        SettingsStatus.accountCleanupEnabled = true;
        Preference range = row(privacyPage(), "action_cleanup_range");
        assertEquals("Everything\n" + GOES_BY, range.getSummary().toString());

        assertTrue(range.getOnPreferenceClickListener().onPreferenceClick(range));
        looper.idle();
        AlertDialog choices = (AlertDialog) ShadowDialog.getLatestDialog();
        ListView list = choices.getListView();
        assertEquals(4, list.getAdapter().getCount());
        assertEquals(List.of("Everything", "Older than a date", "Newer than a date", "Between two dates"),
                List.of(list.getAdapter().getItem(0).toString(), list.getAdapter().getItem(1).toString(),
                        list.getAdapter().getItem(2).toString(), list.getAdapter().getItem(3).toString()));
        assertEquals("the one set now is ticked", 0, list.getCheckedItemPosition());

        list.performItemClick(list.getAdapter().getView(3, null, list), 3, 3);
        looper.idle();
        assertFalse(choices.isShowing());
        DatePickerDialog first = (DatePickerDialog) ShadowDialog.getLatestDialog();
        first.updateDate(2025, 5, 7);
        assertTrue(first.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
        looper.idle();
        assertEquals("nothing is saved before the last day", "", Settings.ACCOUNT_CLEANUP_RANGE.get());

        DatePickerDialog last = (DatePickerDialog) ShadowDialog.getLatestDialog();
        assertTrue(last != first);
        assertEquals("the last day can't be before the first", JUN_7 * 1000, last.getDatePicker().getMinDate());
        last.updateDate(2025, 5, 9);
        assertTrue(last.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
        looper.idle();
        assertEquals("between 2025-06-07 2025-06-09", Settings.ACCOUNT_CLEANUP_RANGE.get());
        assertEquals("From Jun 7, 2025 to Jun 9, 2025\n" + GOES_BY, range.getSummary().toString());

        // Everything takes the range off.
        assertTrue(range.getOnPreferenceClickListener().onPreferenceClick(range));
        looper.idle();
        list = ((AlertDialog) ShadowDialog.getLatestDialog()).getListView();
        assertEquals(3, list.getCheckedItemPosition());
        list.performItemClick(list.getAdapter().getView(0, null, list), 0, 0);
        looper.idle();
        assertEquals("", Settings.ACCOUNT_CLEANUP_RANGE.get());
        assertEquals("Everything\n" + GOES_BY, range.getSummary().toString());
    }

    private static Preference row(SettingsMenuPreference group, String key) {
        for (int index = 0; index < group.getPreferenceCount(); index++) {
            Preference row = group.getPreference(index);
            if (key.equals(row.getKey())) return row;
        }
        throw new AssertionError("no row " + key);
    }

    private SettingsMenuPreference privacyPage() {
        FrameLayout container = new FrameLayout(activity);
        container.setId(View.generateViewId());
        content.removeAllViews();
        content.addView(container);
        TikTokPreferenceFragment fragment = new TikTokPreferenceFragment();
        Bundle arguments = new Bundle();
        arguments.putString("morphe_settings_section", "PRIVACY");
        fragment.setArguments(arguments);
        activity.getFragmentManager().beginTransaction().replace(container.getId(), fragment).commit();
        activity.getFragmentManager().executePendingTransactions();
        looper.idle();
        SettingsMenuPreference group = (SettingsMenuPreference) fragment.findPreference("section_privacy");
        assertNotNull("the main list has no Privacy category", group);
        return group;
    }

    private static List<Preference> cleanupRows(SettingsMenuPreference group) {
        List<Preference> rows = new ArrayList<>();
        for (int index = 0; index < group.getPreferenceCount(); index++) {
            Preference row = group.getPreference(index);
            String key = row.getKey();
            if (key != null && (key.equals("action_remove_reposts") || key.equals("action_remove_likes")
                    || key.equals("action_clear_favorites") || key.equals("action_remove_comments")
                    || key.equals("action_pick_comments") || key.equals("action_remove_notifications")
                    || key.equals("action_unfollow_not_following_back") || key.equals("action_unfollow_all_except"))) {
                rows.add(row);
            }
        }
        return rows;
    }

    private static int indexOf(SettingsMenuPreference group, Preference row) {
        for (int index = 0; index < group.getPreferenceCount(); index++) {
            if (group.getPreference(index) == row) return index;
        }
        return -1;
    }
}
