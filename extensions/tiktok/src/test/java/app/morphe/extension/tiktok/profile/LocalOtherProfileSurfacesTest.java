/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.profile;

import static org.junit.Assert.*;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.profile.LocalOtherProfiles.Picture;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

/**
 * #599: a kept profile picture on the full-size screen and on message avatars, on this phone only.
 */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28, qualifiers = "en-rUS")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LocalOtherProfileSurfacesTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final String NASA = "6754285743049982982";

    private ActivityController<Activity> owner;
    private Activity activity;
    private Context context;

    @Before public void setUp() {
        PausedProcess.set(false);
        SignedInUser.idForTests = "me";
        SettingsStatus.followStatusEnabled = true;
        quietSwitches();
        HookStatus.clear();
        owner = Robolectric.buildActivity(Activity.class).setup().visible();
        activity = owner.get();
        context = activity.getApplicationContext();
        Utils.setContext(activity);
        LocalOtherProfiles.reset(context, NASA);
        idle();
    }

    @After public void tearDown() {
        PausedProcess.set(false);
        LocalOtherProfiles.reset(context, NASA);
        idle();
        quietSwitches();
        HookStatus.clear();
        SettingsStatus.followStatusEnabled = false;
        SignedInUser.idForTests = null;
        if (owner != null) owner.close();
    }

    private static void quietSwitches() {
        Settings.LOCAL_OTHER_PROFILES.save(false);
        Settings.LOCAL_OTHER_PROFILE_VALUES.save("");
        Settings.SHOW_FOLLOW_STATUS.save(false);
        Settings.SHOW_JOIN_DATE.save(false);
        Settings.SHOW_PROFILE_VIDEO_COUNT.save(false);
        Settings.SHOW_PROFILE_CHANGES.save(false);
    }

    // ---- the picture, full size and in messages ----

    @Test public void aKeptPictureShowsOnTheFullSizeScreen() throws Exception {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        keepAvatar();
        LocalOtherProfilesTest.AvatarComponent big = new LocalOtherProfilesTest.AvatarComponent(activity);
        LocalOtherProfiles.onEnlargedAvatar(big, user(NASA));
        assertTrue(overlayOn(big).round);

        // Your own picture, and someone's with none kept, stay TikTok's.
        LocalOtherProfilesTest.AvatarComponent mine = new LocalOtherProfilesTest.AvatarComponent(activity);
        LocalOtherProfiles.onEnlargedAvatar(mine, user("me"));
        assertNull(mine.getForeground());
        LocalOtherProfilesTest.AvatarComponent another = new LocalOtherProfilesTest.AvatarComponent(activity);
        LocalOtherProfiles.onEnlargedAvatar(another, user("1234"));
        assertNull(another.getForeground());

        // Pause Hushfeed shows TikTok's.
        PausedProcess.set(true);
        LocalOtherProfiles.onEnlargedAvatar(big, user(NASA));
        assertNull(big.getForeground());
        PausedProcess.set(false);
        LocalOtherProfiles.onEnlargedAvatar(big, user(NASA));
        overlayOn(big);

        // Use TikTok's takes it off the open screen.
        assertTrue(LocalOtherProfiles.reset(context, NASA));
        idle();
        assertNull(big.getForeground());
        LocalOtherProfiles.onEnlargedAvatar(null, user(NASA));
        assertTrue(String.join(" ", HookStatus.report()).contains(LocalOtherProfiles.FAMILY + ": "));
    }

    @Test public void aKeptPictureShowsOnMessageAvatarsAndAGroupTakesItOff() throws Exception {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        keepAvatar();
        ImageView row = new ImageView(activity);
        Drawable stock = new ColorDrawable(Color.GREEN);
        row.setForeground(stock);
        LocalOtherProfiles.onMessageAvatar(row, NASA);
        assertTrue(overlayOn(row).round);

        // The same view reused for a group (no account) or someone else gives it up.
        LocalOtherProfiles.onMessageAvatar(row, null);
        assertSame(stock, row.getForeground());
        LocalOtherProfiles.onMessageAvatar(row, NASA);
        overlayOn(row);
        LocalOtherProfiles.onMessageAvatar(row, "1234");
        assertSame(stock, row.getForeground());
        LocalOtherProfiles.onMessageAvatar(row, "me");
        assertSame(stock, row.getForeground());
        // A load by a picture's address alone names no account either.
        LocalOtherProfiles.onMessageAvatar(row, NASA);
        overlayOn(row);
        LocalOtherProfiles.onAccountlessAvatar(row);
        assertSame(stock, row.getForeground());
        // A loader whose view isn't a View is left alone.
        LocalOtherProfiles.onMessageAvatar("not a view", NASA);
        LocalOtherProfiles.onAccountlessAvatar("not a view");

        // The chat's top bar and its messages each have their own view.
        ImageView message = new ImageView(activity);
        LocalOtherProfiles.onMessageAvatar(message, NASA);
        LocalOtherProfiles.onMessageAvatar(row, NASA);
        overlayOn(message);
        overlayOn(row);

        // Pause Hushfeed shows TikTok's, and so does the switch off.
        PausedProcess.set(true);
        LocalOtherProfiles.onMessageAvatar(row, NASA);
        assertSame(stock, row.getForeground());
        PausedProcess.set(false);
        Settings.LOCAL_OTHER_PROFILES.save(false);
        LocalOtherProfiles.onMessageAvatar(message, NASA);
        assertNull(message.getForeground());
        Settings.LOCAL_OTHER_PROFILES.save(true);
        LocalOtherProfiles.onMessageAvatar(message, NASA);
        LocalOtherProfiles.onMessageAvatar(row, NASA);

        // Use TikTok's takes it off where it shows.
        assertTrue(LocalOtherProfiles.reset(context, NASA));
        idle();
        assertSame(stock, row.getForeground());
        assertNull(message.getForeground());
    }

    // ---- helpers ----

    private void keepAvatar() throws Exception {
        LocalOtherProfiles.keep(context, NASA, LocalOtherProfiles.prepare(
                new ByteArrayInputStream(png(64, 64, Color.RED)), Picture.AVATAR));
        idle();
        assertTrue(LocalOtherProfiles.hasPicture(context, NASA, Picture.AVATAR));
    }

    private static com.ss.android.ugc.aweme.profile.model.User user(String uid) {
        com.ss.android.ugc.aweme.profile.model.User user = new com.ss.android.ugc.aweme.profile.model.User();
        user.uid = uid;
        return user;
    }

    private static LocalOtherProfiles.Overlay overlayOn(View view) {
        Drawable foreground = view.getForeground();
        assertTrue("no picture over " + view + ": " + foreground, foreground instanceof LocalOtherProfiles.Overlay);
        return (LocalOtherProfiles.Overlay) foreground;
    }

    private static byte[] png(int width, int height, int color) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(color);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out));
        return out.toByteArray();
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
}
