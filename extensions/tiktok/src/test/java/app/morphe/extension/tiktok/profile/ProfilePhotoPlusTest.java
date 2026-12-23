/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.profile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/** #783: the blue "+" on your own profile picture, laid out the way 48.3.3 does on the S22. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class ProfilePhotoPlusTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** What TikTok's badges share: 48.3.3 hands each one the avatar it sits on. */
    public static final class Badge extends FrameLayout {
        public Badge(Context context) {
            super(context);
        }

        public void setContainerView(FrameLayout avatar) {
        }
    }

    private Context context;
    private FrameLayout avatar;
    private Badge plus;

    @Before public void setUp() {
        PausedProcess.set(false);
        SignedInUser.idForTests = "me";
        SettingsStatus.followStatusEnabled = true;
        context = RuntimeEnvironment.getApplication();
        avatar = new FrameLayout(context);
        avatar.addView(new ImageView(context), new FrameLayout.LayoutParams(300, 300));
        layOut();
    }

    @After public void tearDown() {
        Settings.HIDE_PROFILE_PHOTO_PLUS.resetToDefault();
        SignedInUser.idForTests = null;
        PausedProcess.set(false);
    }

    private void layOut() {
        avatar.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(315, View.MeasureSpec.EXACTLY));
        avatar.layout(0, 0, 360, 315);
    }

    /** TikTok's own order: the "+" is added some time after the bind, and a layout follows. */
    private Badge addBadge(int icons, int size, int left, int top) {
        Badge badge = new Badge(context);
        for (int i = 0; i < icons; i++) {
            badge.addView(new ImageView(context), new FrameLayout.LayoutParams(67, 67));
        }
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(size, size);
        params.leftMargin = left;
        params.topMargin = top;
        avatar.addView(badge, params);
        layOut();
        return badge;
    }

    private void addPlus() {
        plus = addBadge(1, 143, 210, 172);
    }

    @Test public void thePlusGoesOnYourOwnProfile() {
        Settings.HIDE_PROFILE_PHOTO_PLUS.save(true);
        ProfilePhotoPlus.bound(avatar, "me");
        addPlus();
        assertEquals(View.GONE, plus.getVisibility());

        // TikTok shows it again on a later update.
        plus.setVisibility(View.VISIBLE);
        layOut();
        assertEquals(View.GONE, plus.getVisibility());
        assertEquals(View.VISIBLE, avatar.getChildAt(0).getVisibility());
    }

    @Test public void theSwitchPutsItBack() {
        Settings.HIDE_PROFILE_PHOTO_PLUS.save(true);
        ProfilePhotoPlus.bound(avatar, "me");
        addPlus();
        Settings.HIDE_PROFILE_PHOTO_PLUS.save(false);
        ProfilePhotoPlus.refresh();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(View.VISIBLE, plus.getVisibility());

        Settings.HIDE_PROFILE_PHOTO_PLUS.save(true);
        ProfilePhotoPlus.refresh();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(View.GONE, plus.getVisibility());
    }

    @Test public void itStaysWithTheSwitchOffAndOnOtherProfiles() {
        ProfilePhotoPlus.bound(avatar, "me");
        addPlus();
        assertEquals(View.VISIBLE, plus.getVisibility());

        Settings.HIDE_PROFILE_PHOTO_PLUS.save(true);
        ProfilePhotoPlus.bound(avatar, "someone");
        layOut();
        assertEquals(View.VISIBLE, plus.getVisibility());

        ProfilePhotoPlus.bound(avatar, "me");
        assertEquals(View.GONE, plus.getVisibility());
        // The same picture view, now someone else's: it comes back.
        ProfilePhotoPlus.bound(avatar, "someone");
        assertEquals(View.VISIBLE, plus.getVisibility());
    }

    @Test public void onlyASmallBadgeWithOneIconInTheLowerHalfCounts() {
        addBadge(2, 143, 210, 172);
        addBadge(1, 300, 30, 15);
        addBadge(1, 143, 210, 0);
        FrameLayout plain = new FrameLayout(context);
        plain.addView(new ImageView(context), new FrameLayout.LayoutParams(67, 67));
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(143, 143);
        corner.leftMargin = 210;
        corner.topMargin = 172;
        avatar.addView(plain, corner);
        layOut();
        assertNull(ProfilePhotoPlus.plusOn((ViewGroup) avatar));
        addPlus();
        assertSame(plus, ProfilePhotoPlus.plusOn((ViewGroup) avatar));
    }
}
