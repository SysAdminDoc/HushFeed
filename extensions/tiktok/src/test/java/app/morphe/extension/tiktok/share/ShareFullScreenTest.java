/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.share;

import static org.junit.Assert.*;

import android.app.Activity;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.widget.ImageView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.interaction.LandscapeControls;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.share.improve.pkg.AwemeSharePackage;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowToast;

import java.util.List;

/** The adapter's finished list, native Report carrier and tap path on a video hold (#753). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "en", shadows = {ShareFullScreenTest.Carrier.class, ShareFullScreenTest.Viewer.class})
public class ShareFullScreenTest {
    @Rule public final SettingsContextRule settings = new SettingsContextRule();
    private Activity activity;
    private static Aweme opened;
    private static boolean launch;

    public static class Clip extends Aweme {
        int width = 720, height = 1280;
        String id = "123";
        @Override public String getAid() { return id; }
        @Override public int getAwemeType() { return 0; }
        @Override public boolean isAd() { return false; }
        @Override public boolean isSoftAd() { return false; }
        @Override public boolean getIsTikTokStory() { return false; }
        @Override public long getLiveId() { return 0; }
        public Object getVideo() { return this; }
        public int getWidth() { return width; }
        public int getHeight() { return height; }
    }

    public static class Action {
        final String name;
        Action(String name) { this.name = name; }
        public String key() { return OwnedShareActions.owns(this) ? OwnedShareActions.key(this) : name; }
    }

    @Implements(value = OwnedShareActions.class, isInAndroidSdk = false)
    public static class Carrier {
        @Implementation protected static Object newAction(Activity from, Object clip) {
            assertSame(Utils.getVisibleActivity(), from);
            assertTrue(clip instanceof Clip);
            return new Action("report");
        }
    }

    @Implements(value = LandscapeControls.class, isInAndroidSdk = false)
    public static class Viewer {
        @Implementation protected static boolean openVideo(Activity from, Aweme clip) {
            assertSame(Utils.getVisibleActivity(), from);
            opened = clip;
            return launch;
        }
    }

    @Before public void start() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        Utils.setActivity(activity);
        SettingsStatus.fullScreenNextVideosEnabled = true;
        SettingsStatus.shareSheetEnabled = true;
        SettingsStatus.videoOverlaysEnabled = true;
        Settings.FULL_SCREEN_IN_HOLD_MENU.save(true);
        launch = true;
    }

    @After public void reset() {
        PausedProcess.set(false);
        Settings.FULL_SCREEN_IN_HOLD_MENU.resetToDefault();
        Settings.LONG_PRESS_ACTION_LAYOUT.resetToDefault();
        Settings.LONG_PRESS_VISIBLE_ACTIONS.resetToDefault();
        Settings.HIDE_SHARE_ACTIONS.resetToDefault();
        Settings.SHARE_ACTION_CATALOG.resetToDefault();
        SettingsStatus.videoOverlaysEnabled = false;
        SettingsStatus.shareSheetEnabled = false;
        SettingsStatus.fullScreenNextVideosEnabled = false;
        opened = null;
        Utils.setActivity(null);
        activity.finish();
    }

    private static AwemeSharePackage hold(Aweme clip) {
        AwemeSharePackage pkg = new AwemeSharePackage(clip);
        pkg.extras = new Bundle();
        pkg.extras.putString("panel_source", "long_press");
        return pkg;
    }

    private final Object report = new Action("report");
    private final Object download = new Action("save");
    private final Object more = new Action("more");
    private final List<?> stock = List.of(report, download, more);

    @Test public void firstRowOpensWideSquareAndPortraitVideosWithoutReplacingReport() {
        for (int[] size : new int[][] {{1280, 720}, {720, 720}, {720, 1280}}) {
            Clip clip = new Clip();
            clip.width = size[0];
            clip.height = size[1];
            AwemeSharePackage pkg = hold(clip);
            List<?> menu = ShareModelFilter.menuActions(pkg, stock);
            assertEquals(4, menu.size());
            assertEquals(stock, menu.subList(1, 4));
            Object row = menu.get(0);
            assertEquals("Full screen", OwnedShareActions.label(row));
            assertNotEquals("report", ((Action) row).key());
            assertEquals(menu, ShareModelFilter.menuActions(pkg, menu));
            ImageView icon = new ImageView(activity);
            ColorDrawable flag = new ColorDrawable();
            icon.setImageDrawable(flag);
            OwnedShareActions.bindIcon(row, icon);
            assertNotNull(icon.getDrawable());
            assertNotSame(flag, icon.getDrawable());
            assertFalse(OwnedShareActions.clickPackageFirst(report, pkg, activity));
            assertTrue(OwnedShareActions.clickPackageFirst(row, pkg, activity));
            assertSame(clip, opened);
        }
    }

    @Test public void staysAheadOfMoreWithOnlyOneRowVisibleAndDownloadHidden() {
        Settings.LONG_PRESS_ACTION_LAYOUT.save("+more\n!save\n+report");
        Settings.LONG_PRESS_VISIBLE_ACTIONS.save(1);
        AwemeSharePackage pkg = hold(new Clip());
        List<?> menu = ShareModelFilter.menuActions(pkg, stock);
        assertEquals("Full screen", OwnedShareActions.label(menu.get(0)));
        assertEquals(List.of(more, report), menu.subList(1, menu.size()));
        assertEquals(1, ShareModelFilter.menuActions(pkg, List.of()).size());
    }

    @Test public void emptySnapshotKeepsTheHoldMenuAliveBeforeTheAdapterRuns() {
        Settings.HIDE_SHARE_ACTIONS.save(true);
        AwemeSharePackage pkg = hold(new Clip());
        ShareModelFilter.surface(pkg);
        List<?> filtered = ShareModelFilter.actions(stock);
        assertTrue(filtered.isEmpty());
        // The native action bar checks the finished snapshot for emptiness before binding.
        List<?> snapshot = ShareBlockAuthor.actions(pkg, filtered);
        assertEquals(1, snapshot.size());
        Object row = snapshot.get(0);
        assertEquals("Full screen", OwnedShareActions.label(row));
        List<?> first = ShareModelFilter.menuActions(pkg, snapshot);
        assertEquals(snapshot, first);
        assertEquals(snapshot, ShareModelFilter.menuActions(pkg, first));
        AwemeSharePackage share = hold(new Clip());
        share.extras.putString("panel_source", "click_share_button");
        assertTrue(ShareBlockAuthor.actions(share, filtered).isEmpty());
        assertTrue(OwnedShareActions.click(row, activity, pkg));
        assertSame(pkg.aweme, opened);
        PausedProcess.set(true);
        assertTrue(ShareBlockAuthor.actions(pkg, filtered).isEmpty());
    }

    @Test public void cleaningARetiredRowOutOfShareKeepsTheCurrentHoldAction() {
        Object old = ShareModelFilter.menuActions(hold(new Clip()), stock).get(0);
        AwemeSharePackage current = hold(new Clip());
        Object row = ShareModelFilter.menuActions(current, stock).get(0);
        AwemeSharePackage share = hold(new Clip());
        share.extras.putString("panel_source", "click_share_button");
        assertEquals(List.of(report), ShareModelFilter.menuActions(share, List.of(old, report)));
        assertTrue(OwnedShareActions.click(old, activity, current));
        assertNull(opened);
        assertTrue(OwnedShareActions.click(row, activity, current));
        assertSame(current.aweme, opened);
    }

    @Test public void onlyOrdinaryVideoHoldsGetTheAction() {
        AwemeSharePackage pkg = hold(new Clip());
        for (String type : List.of("aweme_photo", "story_highlight", "live", "user", "comment")) {
            pkg.itemType = type;
            assertSame(stock, ShareModelFilter.menuActions(pkg, stock));
        }
        pkg.itemType = "aweme";
        pkg.extras.putString("panel_source", "click_share_button");
        assertSame(stock, ShareModelFilter.menuActions(pkg, stock));
        pkg.extras = null;
        assertSame(stock, ShareModelFilter.menuActions(pkg, stock));
        for (Clip other : new Clip[] {
                new Clip() { @Override public int getAwemeType() { return 150; } },
                new Clip() { @Override public boolean isAd() { return true; } },
                new Clip() { @Override public boolean isSoftAd() { return true; } },
                new Clip() { @Override public boolean getIsTikTokStory() { return true; } },
                new Clip() { @Override public long getLiveId() { return 7; } },
                new Clip() { @Override public Object getVideo() { return null; } }
        }) assertSame(stock, ShareModelFilter.menuActions(hold(other), stock));
    }

    @Test public void staleClicksAreConsumedEvenAfterPauseOrASwipe() {
        Clip clip = new Clip();
        AwemeSharePackage pkg = hold(clip);
        List<?> menu = ShareModelFilter.menuActions(pkg, stock);
        Object row = menu.get(0);
        assertTrue(OwnedShareActions.click(row, activity, hold(clip)));
        clip.id = "456";
        assertTrue(OwnedShareActions.click(row, activity, pkg));
        pkg.aweme = new Clip();
        assertTrue(OwnedShareActions.click(row, activity, pkg));
        List<?> next = ShareModelFilter.menuActions(pkg, menu);
        assertEquals(4, next.size());
        assertNotSame(row, next.get(0));
        assertTrue(OwnedShareActions.click(row, activity, pkg));
        PausedProcess.set(true);
        assertEquals(stock, ShareModelFilter.menuActions(pkg, next));
        assertTrue(OwnedShareActions.click(next.get(0), activity, pkg));
        PausedProcess.set(false);
        Settings.FULL_SCREEN_IN_HOLD_MENU.save(false);
        assertSame(stock, ShareModelFilter.menuActions(pkg, stock));
        assertTrue(OwnedShareActions.click(next.get(0), activity, pkg));
        assertNull(opened);
    }

    @Test public void failedLaunchShowsFeedbackAndNeverOpensReport() {
        AwemeSharePackage pkg = hold(new Clip());
        launch = false;
        Object row = ShareModelFilter.menuActions(pkg, stock).get(0);
        assertTrue(OwnedShareActions.click(row, activity, pkg));
        assertSame(pkg.aweme, opened);
        assertEquals("Couldn't open full screen. Try again.", ShadowToast.getTextOfLatestToast());
    }
}
