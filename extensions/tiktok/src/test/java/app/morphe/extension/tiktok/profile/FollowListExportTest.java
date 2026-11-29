/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.profile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.os.Environment;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.ss.android.ugc.aweme.profile.model.User;
import com.ss.android.ugc.profile.business.ur.following.ui.viewholder.assem.RelationUserCellAssem;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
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
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.download.ScrollLoader;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * Export on someone's Followers and Following lists (#549): the button reads the accounts the
 * list's own rows hold, scrolls for more only through {@link ScrollLoader}, never past the count
 * asked for, and stops at once on TikTok's anti-crawler check, its error page, anything over the
 * screen and Stop, saving what loaded with a note that the file is partial.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "en")
public class FollowListExportTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private ActivityController<Activity> owner;
    private Activity activity;
    private boolean advanced;
    private boolean button;
    private int count;
    private String format;

    /** A suggested account shown in the same list: it holds an account too, in another row type. */
    public static final class Suggestion {
        public final User user;

        Suggestion(User user) {
            this.user = user;
        }
    }

    /** TikTok's rows sit one field down in its renamed adapter, beside other lists. */
    public static final class Rows {
        final List<Object> items = new ArrayList<>();
    }

    public static final class Adapter {
        final Rows rows = new Rows();
        final List<String> headers = new ArrayList<>(List.of("Suggested for you"));
    }

    /** The list, which grows a page half a second after a scroll near its end, as TikTok's does. */
    public static final class RecyclerView extends FrameLayout {
        final Adapter adapter = new Adapter();
        final List<Long> scrolledAt = new ArrayList<>();
        int perPage = 20;
        int max = 1000;
        int added;

        RecyclerView(Context context) {
            super(context);
        }

        public Adapter getAdapter() {
            return adapter;
        }

        void addFollows(int howMany) {
            for (int index = 0; index < howMany && added < max; index++) {
                added++;
                adapter.rows.items.add(new RelationUserCellAssem.Item(user("10" + added, "nasa_fan_" + added)));
            }
        }

        @Override public boolean canScrollVertically(int direction) {
            return direction > 0 && added < max;
        }

        @Override public void scrollBy(int x, int y) {
            scrolledAt.add(SystemClock.uptimeMillis());
            postDelayed(() -> addFollows(perPage), 500);
        }
    }

    /** The list screen, holding the account the list belongs to and the arguments it opened with. */
    public static final class Fragment {
        private final User user;
        private final Bundle arguments = new Bundle();

        Fragment(User user, String uid) {
            this.user = user;
            arguments.putString("uid", uid);
        }

        public Bundle getArguments() {
            return arguments;
        }
    }

    static User user(String uid, String handle) {
        User user = new User();
        user.uid = uid;
        user.uniqueId = handle;
        user.nickname = "Name " + handle;
        user.secUid = "sec" + uid;
        user.followStatus = 1;
        return user;
    }

    @Before public void setUp() {
        advanced = SettingsStatus.advancedDownloadsEnabled;
        button = Settings.FOLLOW_LIST_EXPORT_BUTTON.get();
        count = Settings.FOLLOW_LIST_EXPORT_COUNT.get();
        format = Settings.FOLLOW_LIST_EXPORT_FORMAT.get();
        SettingsStatus.advancedDownloadsEnabled = true;
        Settings.FOLLOW_LIST_EXPORT_BUTTON.save(true);
        Settings.FOLLOW_LIST_EXPORT_COUNT.save(0);
        Settings.FOLLOW_LIST_EXPORT_FORMAT.save("csv");
        FollowListExport.resetForTests();
        ShadowToast.reset();
        for (File file : files("tiktok-follow")) assertTrue(file.delete());
        owner = Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true);
        activity = owner.get();
        idle();
    }

    @After public void tearDown() {
        FollowListExport.resetForTests();
        owner.pause().stop().destroy();
        SettingsStatus.advancedDownloadsEnabled = advanced;
        Settings.FOLLOW_LIST_EXPORT_BUTTON.save(button);
        Settings.FOLLOW_LIST_EXPORT_COUNT.save(count);
        Settings.FOLLOW_LIST_EXPORT_FORMAT.save(format);
    }

    /** @nasa's Followers screen with {@code follows} rows loaded, a suggestion and a repeat among them. */
    private RecyclerView followers(int follows, FollowLists.Kind kind) {
        FrameLayout root = new FrameLayout(activity);
        RecyclerView list = new RecyclerView(activity);
        list.addFollows(follows);
        if (follows > 0) {
            list.adapter.rows.items.add(1, new Suggestion(user("999", "suggested_account")));
            list.adapter.rows.items.add(new RelationUserCellAssem.Item(user("101", "nasa_fan_1")));
        } else {
            list.adapter.rows.items.add(new Suggestion(user("999", "suggested_account")));
        }
        root.addView(list, new ViewGroup.LayoutParams(-1, -1));
        activity.setContentView(root, new ViewGroup.LayoutParams(-1, -1));
        FollowListExport.attach(new Fragment(user("11", "NASA"), "11"), root, kind);
        // Laid out on the next frame, a moment on.
        idleFor(50);
        return list;
    }

    private FollowListExport.Pill pill() {
        View found = activity.findViewById(android.R.id.content).findViewWithTag(FollowListExport.PILL_TAG);
        return found instanceof FollowListExport.Pill ? (FollowListExport.Pill) found : null;
    }

    private static List<File> files(String prefix) {
        File documents = RuntimeEnvironment.getApplication().getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS);
        List<File> found = new ArrayList<>();
        File[] all = documents == null ? null : documents.listFiles();
        if (all == null) return found;
        for (File file : all) if (file.getName().startsWith(prefix)) found.add(file);
        return found;
    }

    private static String read(File file) throws Exception {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    /** The save runs on a thread of its own and says how it went back on the main thread. */
    private static String awaitSaid() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (FollowListExport.lastSaid == null) {
            assertTrue("the list export never said how it went", System.nanoTime() < deadline);
            Thread.sleep(10);
            idle();
        }
        return FollowListExport.lastSaid;
    }

    private static void idleFor(long millis) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis));
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void theButtonShowsOnlyWithItsSwitchOnAndNamesTheFileType() {
        Settings.FOLLOW_LIST_EXPORT_BUTTON.save(false);
        followers(5, FollowLists.Kind.FOLLOWERS);
        assertNull("a button with the switch off", pill());

        Settings.FOLLOW_LIST_EXPORT_BUTTON.save(true);
        followers(5, FollowLists.Kind.FOLLOWERS);
        FollowListExport.Pill pill = pill();
        assertNotNull(pill);
        assertEquals(View.VISIBLE, pill.getVisibility());
        assertEquals("Export CSV", pill.getText().toString());

        Settings.FOLLOW_LIST_EXPORT_FORMAT.save("json");
        FollowListExport.refresh(activity);
        assertEquals("Export JSON", pill.getText().toString());

        Settings.FOLLOW_LIST_EXPORT_BUTTON.save(false);
        FollowListExport.refresh(activity);
        assertEquals(View.GONE, pill.getVisibility());
    }

    /** A pager keeps the other tab's list attached and shown, only moved aside. */
    @Test public void theButtonHidesWhenTheListIsSwipedAside() {
        followers(5, FollowLists.Kind.FOLLOWERS);
        View root = activity.findViewById(android.R.id.content);
        View screen = ((ViewGroup) root).getChildAt(0);
        assertTrue(screen.getWidth() > 0);
        assertEquals(View.VISIBLE, pill().getVisibility());

        screen.setTranslationX(screen.getWidth());
        FollowListExport.refresh(activity);

        assertEquals(View.GONE, pill().getVisibility());
    }

    @Test public void zeroSavesTheLoadedFollowsWithNoScroll() throws Exception {
        RecyclerView list = followers(3, FollowLists.Kind.FOLLOWERS);

        pill().performClick();
        String said = awaitSaid();

        assertTrue(said, said.startsWith("Saved 3 accounts to "));
        assertFalse(said, said.contains("\n"));
        assertTrue("it scrolled with nothing more asked for", list.scrolledAt.isEmpty());
        List<File> saved = files("tiktok-followers-nasa-");
        assertEquals(1, saved.size());
        assertTrue(saved.get(0).getName().endsWith(".csv"));
        String csv = read(saved.get(0));
        assertTrue(csv, csv.contains("nasa_fan_1") && csv.contains("nasa_fan_3"));
        assertFalse("a suggested account in the file", csv.contains("suggested_account"));
        assertEquals("the header and one line an account, each once", 4, csv.trim().split("\n").length);
    }

    @Test public void moreThanLoadedScrollsAtAPersonsPaceAndStopsAtTheCount() throws Exception {
        Settings.FOLLOW_LIST_EXPORT_COUNT.save(50);
        RecyclerView list = followers(20, FollowLists.Kind.FOLLOWERS);

        pill().performClick();
        idle();
        assertTrue(ShadowToast.showedToast("Loading more of the list"));
        assertEquals("Stop (20)", pill().getText().toString());
        idleFor(30_000);
        String said = awaitSaid();

        assertEquals("a scroll past the count asked for", 2, list.scrolledAt.size());
        long gap = list.scrolledAt.get(1) - list.scrolledAt.get(0);
        assertTrue("two pages " + gap + " ms apart", gap >= ScrollLoader.STEP_MS);
        assertTrue(said, said.startsWith("Saved 50 accounts to "));
        assertTrue(said, said.endsWith("\nOnly the first 50 are in the file."));
        String csv = read(files("tiktok-followers-nasa-").get(0));
        assertEquals(51, csv.trim().split("\n").length);
        assertTrue(csv.contains("nasa_fan_50"));
        assertFalse(csv.contains("nasa_fan_51"));
        assertEquals("Export CSV", pill().getText().toString());
    }

    @Test public void tikToksAntiCrawlerCheckStopsItAtOnce() throws Exception {
        Settings.FOLLOW_LIST_EXPORT_COUNT.save(500);
        RecyclerView list = followers(20, FollowLists.Kind.FOLLOWERS);
        pill().performClick();
        idle();
        assertEquals(1, list.scrolledAt.size());

        FollowListExport.onAntiCrawler();
        String said = awaitSaid();
        idleFor(60_000);

        assertTrue(ShadowToast.showedToast("Stopped. TikTok asked for a check."));
        assertEquals("a scroll after the check", 1, list.scrolledAt.size());
        assertTrue(said, said.startsWith("Saved 20 accounts to "));
        assertTrue(said, said.endsWith("\nIt stopped before the end of the list, so the file is partial."));
        assertEquals(1, files("tiktok-followers-nasa-").size());
    }

    @Test public void tikToksErrorPageStopsItAndSaysTheFileIsPartial() throws Exception {
        Settings.FOLLOW_LIST_EXPORT_COUNT.save(500);
        RecyclerView list = followers(20, FollowLists.Kind.FOLLOWERS);
        pill().performClick();
        idle();

        FollowListExport.onListError();
        String said = awaitSaid();
        idleFor(60_000);

        assertTrue(ShadowToast.showedToast("Stopped. TikTok showed an error."));
        assertTrue(said, said.endsWith("\nTikTok stopped answering before the end of the list, so the file is partial."));
        assertEquals(1, list.scrolledAt.size());
    }

    /** A CAPTCHA, a sign-in prompt or a sheet over the screen takes its window focus. */
    @Test public void somethingOverTheListStopsIt() throws Exception {
        Settings.FOLLOW_LIST_EXPORT_COUNT.save(500);
        RecyclerView list = followers(20, FollowLists.Kind.FOLLOWERS);
        pill().performClick();
        idle();

        owner.windowFocusChanged(false);
        idleFor(ScrollLoader.STEP_MS);
        String said = awaitSaid();

        assertTrue(ShadowToast.showedToast("Stopped. Something opened over the list."));
        assertTrue(said, said.endsWith("\nIt stopped before the end of the list, so the file is partial."));
        idleFor(60_000);
        assertEquals(1, list.scrolledAt.size());
    }

    @Test public void stopKeepsWhatLoaded() throws Exception {
        Settings.FOLLOW_LIST_EXPORT_COUNT.save(500);
        RecyclerView list = followers(20, FollowLists.Kind.FOLLOWERS);
        pill().performClick();
        idleFor(ScrollLoader.STEP_MS);
        assertEquals(2, list.scrolledAt.size());
        assertEquals("Stop (40)", pill().getText().toString());

        pill().performClick();
        String said = awaitSaid();

        assertTrue(said, said.startsWith("Saved 40 accounts to "));
        assertTrue(said, said.endsWith("\nIt stopped before the end of the list, so the file is partial."));
        idleFor(60_000);
        assertEquals(2, list.scrolledAt.size());
    }

    /** A private list draws no rows of its own, so nothing is read and no file is made. */
    @Test public void aListWithNobodyOnItSavesNothing() throws Exception {
        Settings.FOLLOW_LIST_EXPORT_COUNT.save(500);
        RecyclerView list = followers(0, FollowLists.Kind.FOLLOWERS);

        pill().performClick();
        idleFor(60_000);

        assertEquals("No accounts are showing in this list", FollowListExport.lastSaid);
        assertTrue(ShadowToast.showedToast("No accounts are showing in this list"));
        assertTrue(list.scrolledAt.isEmpty());
        assertTrue(files("tiktok-follow").isEmpty());
    }

    @Test public void theFollowingListSavesAsJsonUnderItsOwnName() throws Exception {
        Settings.FOLLOW_LIST_EXPORT_FORMAT.save("json");
        followers(2, FollowLists.Kind.FOLLOWING);

        pill().performClick();
        awaitSaid();

        List<File> saved = files("tiktok-following-nasa-");
        assertEquals(1, saved.size());
        assertTrue(saved.get(0).getName().endsWith(".json"));
        String json = read(saved.get(0));
        assertTrue(json, json.contains("nasa_fan_2"));
        assertFalse(json, json.contains("suggested_account"));
    }

    @Test public void theFileIsNamedForTheListsOwner() {
        assertEquals("nasa", FollowListExport.ownerName(new Fragment(user("11", "nasa"), "11")));
        assertEquals("nasa", FollowListExport.ownerName(new Fragment(user("11", "nasa"), "")));
        // The screen's account isn't the one the list opened for: its user ID names the file.
        assertEquals("22", FollowListExport.ownerName(new Fragment(user("11", "nasa"), "22")));
        assertEquals("33", FollowListExport.ownerName(new Fragment(null, "33")));
        assertEquals("", FollowListExport.ownerName(null));
    }

    /** The diagnostic report shows each hook that ran, so a button that never showed can be told apart. */
    @Test public void theHooksThatRanAreInTheDiagnosticReport() {
        HookStatus.clear();
        try {
            followers(2, FollowLists.Kind.FOLLOWERS);
            followers(2, FollowLists.Kind.FOLLOWING);
            FollowListExport.onAntiCrawler();
            FollowListExport.onListError();

            List<String> report = HookStatus.report();
            assertTrue(report.toString(), report.stream().anyMatch(line -> line.startsWith(FollowListExport.HOOK_FAMILY + ": 4 found")));
        } finally {
            HookStatus.clear();
        }
    }

    @Test public void theRowTypeReadIsTheOneTheFollowListCellBinds() {
        assertSame(RelationUserCellAssem.Item.class,
                FollowListExport.relationItem(RelationUserCellAssem.class.getClassLoader()));
        assertNull(FollowListExport.userIn(new Suggestion(user("1", "a"))));
        assertNotNull(FollowListExport.userIn(new RelationUserCellAssem.Item(user("1", "a"))));
    }
}
