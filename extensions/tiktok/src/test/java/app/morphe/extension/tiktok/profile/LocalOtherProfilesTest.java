/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.profile;

import static org.junit.Assert.*;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Looper;
import android.preference.SwitchPreference;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.profile.LocalOtherProfiles.Picture;
import app.morphe.extension.tiktok.profile.LocalProfileCounts.Metric;
import app.morphe.extension.tiktok.profile.LocalProfileCounts.SaveResult;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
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
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowToast;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;

/** #549: counts, a profile picture and a cover for someone else's profile, kept and shown on this phone only. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28, qualifiers = "en-rUS")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SuppressWarnings("deprecation")
public class LocalOtherProfilesTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final String NASA = "6754285743049982982";

    /**
     * Stands in for TikTok's AvatarComponentView on 48.0.2: the avatar, then the social avatar
     * layer, visible and wrapping a picture with nothing in it. Its getRealAvatarView names that
     * layer whenever it's visible, the way 48.0.2's does.
     */
    public static final class AvatarComponent extends FrameLayout {
        final ImageView avatar;
        final FrameLayout social;
        final ImageView socialPicture;

        public AvatarComponent(Context context) {
            super(context);
            avatar = new ImageView(context);
            addView(avatar, new LayoutParams(80, 80, Gravity.CENTER));
            social = new FrameLayout(context);
            socialPicture = new ImageView(context);
            social.addView(socialPicture, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            addView(social, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        }

        public View getRealAvatarView() {
            return social.getVisibility() == VISIBLE ? social : avatar;
        }

        public ImageView getAvatar() {
            return avatar;
        }
    }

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
    }

    @After public void tearDown() {
        LocalOtherProfiles.reset(context, NASA);
        idle();
        quietSwitches();
        HookStatus.clear();
        PausedProcess.set(false);
        SettingsStatus.followStatusEnabled = false;
        SignedInUser.idForTests = null;
        if (owner != null) owner.close();
    }

    private static void quietSwitches() {
        Settings.HIDE_MY_PROFILE_PHOTO.save(false);
        Settings.LOCAL_OTHER_PROFILES.save(false);
        Settings.LOCAL_OTHER_PROFILE_VALUES.save("");
        Settings.LOCAL_PROFILE_COUNTS.save(false);
        Settings.LOCAL_PROFILE_COUNT_VALUES.save("");
        Settings.SHOW_FOLLOW_STATUS.save(false);
        Settings.SHOW_JOIN_DATE.save(false);
        Settings.SHOW_PROFILE_VIDEO_COUNT.save(false);
        Settings.SHOW_PROFILE_CHANGES.save(false);
        Settings.LOCAL_OTHER_PROFILE_BUTTON.save(false);
    }

    /**
     * Stands in for a relation protocol the patch adds the count bridge to (#600): TikTok's bind
     * sets on the count view whatever the bridge hands back, and the bridge formats TikTok's
     * number, takes a local one in its place and remembers the bind, the way the patch's does.
     */
    public static class CountProtocol {
        final String uid;
        final String component;

        public CountProtocol(String uid, String component) {
            this.uid = uid;
            this.component = component;
        }

        void bind(TextView view, Number number) {
            view.setText(hushfeedLocalProfileCount(1, number, "-", view));
        }

        private CharSequence hushfeedLocalProfileCount(int style, Number number, String empty, TextView view) {
            CharSequence text = String.valueOf(number);
            if (LocalProfileCounts.enabled()) {
                Number local = LocalProfileCounts.override(uid, component);
                if (local != null) text = LocalProfileCounts.choose(text, String.valueOf(local), local, uid, component);
            }
            LocalProfileCounts.boundCount(this, style, number, empty, view);
            return text;
        }
    }

    /** The older header's count component, whose bridge sets the text itself (#600). */
    public static final class OlderCountComponent {
        final String uid;

        public OlderCountComponent(String uid) {
            this.uid = uid;
        }

        void bind(TextView view, CharSequence text) {
            hushfeedLocalProfileCount(view, text);
        }

        private void hushfeedLocalProfileCount(TextView view, CharSequence text) {
            CharSequence shown = text;
            Number local = LocalProfileCounts.enabled() ? LocalProfileCounts.override(uid, Metric.LIKES.component) : null;
            if (local != null) shown = LocalProfileCounts.choose(text, "local " + local, local, uid, Metric.LIKES.component);
            view.setText(shown);
            LocalProfileCounts.boundOlderCount(this, view, text);
        }
    }

    // ---- counts ----

    @Test public void theSwitchStartsOffAndTheCountsStayOutOfBackups() {
        assertEquals(Boolean.FALSE, Settings.LOCAL_OTHER_PROFILES.defaultValue);
        assertFalse("each profile is read again when it opens", Settings.LOCAL_OTHER_PROFILES.rebootApp);
        assertEquals("", Settings.LOCAL_OTHER_PROFILE_VALUES.defaultValue);
        assertFalse(Settings.LOCAL_OTHER_PROFILE_VALUES.includeWithImportExport);
        assertFalse(Settings.LOCAL_OTHER_PROFILE_VALUES.rebootApp);

        save(NASA, "1200", "", "");
        assertFalse(LocalProfileCounts.enabled());
        assertNull(LocalProfileCounts.override(NASA, Metric.FOLLOWERS.component));
        Settings.LOCAL_OTHER_PROFILES.save(true);
        assertTrue(LocalProfileCounts.enabled());
        assertEquals(Integer.valueOf(1200), LocalProfileCounts.override(NASA, Metric.FOLLOWERS.component));
        SettingsStatus.followStatusEnabled = false;
        assertFalse(LocalProfileCounts.enabled());
        assertNull(LocalProfileCounts.override(NASA, Metric.FOLLOWERS.component));
    }

    @Test public void onlySomeoneElsesProfileTakesThemAndYourOwnCountsStaySeparate() {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        for (String uid : new String[]{"me", null, "", "0"}) {
            assertEquals(uid, SaveResult.ACCOUNT_CHANGED, LocalOtherProfiles.save(uid, fields("5", "", "")));
        }
        save(NASA, "1200", "3", "");
        assertNull("your own switch is off", LocalProfileCounts.override("me", Metric.FOLLOWERS.component));

        Settings.LOCAL_PROFILE_COUNTS.save(true);
        assertEquals(SaveResult.SAVED, LocalProfileCounts.save("me", fields("5", "", "")));
        assertEquals(Integer.valueOf(5), LocalProfileCounts.override("me", Metric.FOLLOWERS.component));
        assertEquals(Integer.valueOf(1200), LocalProfileCounts.override(NASA, Metric.FOLLOWERS.component));
        assertEquals(Integer.valueOf(3), LocalProfileCounts.override(NASA, Metric.FOLLOWING.component));
        assertNull(LocalProfileCounts.override(NASA, Metric.LIKES.component));

        CharSequence nativeText = "6.1M";
        Number expected = LocalProfileCounts.override(NASA, Metric.FOLLOWERS.component);
        assertEquals("1,200", LocalProfileCounts.choose(nativeText, "1,200", expected, NASA,
                Metric.FOLLOWERS.component).toString());

        Settings.LOCAL_OTHER_PROFILES.save(false);
        assertNull(LocalProfileCounts.override(NASA, Metric.FOLLOWERS.component));
        assertSame("a switch turned off mid-bind keeps TikTok's text", nativeText,
                LocalProfileCounts.choose(nativeText, "1,200", expected, NASA, Metric.FOLLOWERS.component));
        assertEquals(Integer.valueOf(5), LocalProfileCounts.override("me", Metric.FOLLOWERS.component));

        // Signed out, someone else's profile still shows what this phone keeps for it.
        Settings.LOCAL_OTHER_PROFILES.save(true);
        SignedInUser.idForTests = "";
        assertTrue(LocalProfileCounts.enabled());
        assertEquals(Integer.valueOf(1200), LocalProfileCounts.override(NASA, Metric.FOLLOWERS.component));
    }

    @Test public void anEmptyFieldMeansTikToksCountAndZeroIsAChoice() {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        save(NASA, "0", "", "9223372036854775807");
        assertEquals(Integer.valueOf(0), LocalOtherProfiles.count(NASA, Metric.FOLLOWERS));
        assertNull(LocalOtherProfiles.count(NASA, Metric.FOLLOWING));
        assertEquals(Long.valueOf(Long.MAX_VALUE), LocalOtherProfiles.count(NASA, Metric.LIKES));
        assertEquals("0", LocalOtherProfiles.value(NASA, Metric.FOLLOWERS));
        assertEquals("", LocalOtherProfiles.value(NASA, Metric.FOLLOWING));

        String kept = Settings.LOCAL_OTHER_PROFILE_VALUES.get();
        assertEquals(SaveResult.INVALID_VALUE, LocalOtherProfiles.save(NASA, fields("-1", "", "")));
        assertEquals(SaveResult.INVALID_VALUE, LocalOtherProfiles.save(NASA, fields("2147483648", "", "")));
        assertEquals("a refused value changes nothing", kept, Settings.LOCAL_OTHER_PROFILE_VALUES.get());

        save(NASA, "", "", "");
        assertEquals("three empty fields forget the profile", "", Settings.LOCAL_OTHER_PROFILE_VALUES.get());
        assertNull(LocalOtherProfiles.count(NASA, Metric.LIKES));
    }

    @Test public void theOldestProfileMakesRoomPastTheLimit() {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        for (int index = 0; index <= LocalOtherProfiles.MAX_PROFILES; index++) {
            save("id" + index, String.valueOf(index), "", "");
        }
        assertNull(LocalOtherProfiles.count("id0", Metric.FOLLOWERS));
        assertEquals(Integer.valueOf(1), LocalOtherProfiles.count("id1", Metric.FOLLOWERS));
        assertEquals(Integer.valueOf(LocalOtherProfiles.MAX_PROFILES),
                LocalOtherProfiles.count("id" + LocalOtherProfiles.MAX_PROFILES, Metric.FOLLOWERS));
    }

    @Test public void aDamagedStoreShowsTikToksCounts() {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        Settings.LOCAL_OTHER_PROFILE_VALUES.save("{\"schema\":1,\"profiles\":{\"" + NASA + "\":{\"followers\":\"x\"}}}");
        assertNull(LocalOtherProfiles.count(NASA, Metric.FOLLOWERS));
        Settings.LOCAL_OTHER_PROFILE_VALUES.save("{\"schema\":2,\"profiles\":{}}");
        assertNull(LocalOtherProfiles.count(NASA, Metric.FOLLOWERS));
        Settings.LOCAL_OTHER_PROFILE_VALUES.save("not json");
        assertNull(LocalOtherProfiles.count(NASA, Metric.FOLLOWERS));
        assertEquals("", LocalOtherProfiles.value(NASA, Metric.FOLLOWERS));
    }

    // ---- pictures ----

    @Test public void hideMyPhotoCoversOnlyMyOwnPicturesAndGivesThemBack() {
        assertEquals(Boolean.FALSE, Settings.HIDE_MY_PROFILE_PHOTO.defaultValue);
        AvatarComponent header = new AvatarComponent(activity);
        Drawable nativePhoto = new ColorDrawable(Color.RED);
        header.avatar.setImageDrawable(nativePhoto);
        Drawable stock = new ColorDrawable(Color.TRANSPARENT);
        header.setForeground(stock);
        header.setContentDescription("Edit your profile photo");
        header.setClickable(true);
        LocalOtherProfiles.onHeaderAvatar(header, user("me"));
        assertSame(stock, header.getForeground());
        assertEquals(Color.RED, drawn(header).getPixel(60, 50));

        Settings.HIDE_MY_PROFILE_PHOTO.save(true);
        LocalOtherProfiles.refreshMyPhoto();
        idle();
        assertNotEquals(Color.RED, drawn(header).getPixel(60, 50));
        assertEquals(255, Color.alpha(drawn(header).getPixel(60, 50)));
        assertSame(nativePhoto, header.avatar.getDrawable());
        assertEquals("Edit your profile photo", header.getContentDescription());
        assertTrue(header.isClickable());
        assertFalse(LocalOtherProfiles.hasPicture(context, "me", Picture.AVATAR));

        AvatarComponent enlarged = new AvatarComponent(activity);
        LocalOtherProfiles.onEnlargedAvatar(enlarged, user("me"));
        assertEquals(drawn(header).getPixel(60, 50), drawn(enlarged).getPixel(60, 50));
        ImageView row = new ImageView(activity);
        LocalOtherProfiles.onMessageAvatar(row, "me");
        assertNotNull(row.getForeground());
        LocalOtherProfiles.onAccountlessAvatar(row);
        assertNull(row.getForeground());
        LocalOtherProfiles.show(row, "me", Picture.COVER);
        assertNull(row.getForeground());

        Settings.HIDE_MY_PROFILE_PHOTO.save(false);
        LocalOtherProfiles.refreshMyPhoto();
        idle();
        assertSame(stock, header.getForeground());
        assertNull(enlarged.getForeground());
        assertEquals(Color.RED, drawn(header).getPixel(60, 50));
    }

    @Test public void hideMyPhotoTracksTheSignedInAccountAndRespectsPause() {
        Settings.HIDE_MY_PROFILE_PHOTO.save(true);
        AvatarComponent view = new AvatarComponent(activity);
        LocalOtherProfiles.onHeaderAvatar(view, user(NASA));
        assertNull(view.getForeground());
        LocalOtherProfiles.onHeaderAvatar(view, user("me"));
        assertNotNull(view.getForeground());
        PausedProcess.set(true);
        LocalOtherProfiles.onHeaderAvatar(view, user("me"));
        assertNull(view.getForeground());
        PausedProcess.set(false);
        LocalOtherProfiles.onHeaderAvatar(view, user("me"));
        assertNotNull(view.getForeground());
        LocalOtherProfiles.refreshMyPhoto();
        LocalOtherProfiles.onHeaderAvatar(view, user(NASA));
        idle();
        assertNull("the queued refresh must leave a reused view alone", view.getForeground());
        SignedInUser.idForTests = NASA;
        LocalOtherProfiles.onHeaderAvatar(view, user("me"));
        assertNull(view.getForeground());
        LocalOtherProfiles.onHeaderAvatar(view, user(NASA));
        assertNotNull(view.getForeground());
        SignedInUser.idForTests = "";
        LocalOtherProfiles.onHeaderAvatar(view, user(NASA));
        assertNull(view.getForeground());
        SignedInUser.idForTests = "me";
        SettingsStatus.followStatusEnabled = false;
        LocalOtherProfiles.onHeaderAvatar(view, user("me"));
        assertNull(view.getForeground());
    }

    @Test public void aPickedProfilePictureCoversTheAvatarRightAwayAndUseTikToksTakesItOff() throws Exception {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        AvatarComponent avatar = new AvatarComponent(activity);
        Drawable stock = new ColorDrawable(Color.GREEN);
        avatar.setForeground(stock);
        LocalOtherProfiles.onHeaderAvatar(avatar, user(NASA));
        assertSame("no picture yet", stock, avatar.getForeground());

        LocalOtherProfiles.Prepared prepared = LocalOtherProfiles.prepare(
                new ByteArrayInputStream(png(300, 200, Color.RED)), Picture.AVATAR);
        assertEquals(LocalOtherProfiles.AVATAR_SIDE, prepared.picture.getWidth());
        assertEquals(LocalOtherProfiles.AVATAR_SIDE, prepared.picture.getHeight());
        LocalOtherProfiles.keep(context, NASA, prepared);
        idle();
        assertTrue(LocalOtherProfiles.hasPicture(context, NASA, Picture.AVATAR));
        assertTrue(LocalOtherProfiles.file(context, NASA, Picture.AVATAR).getPath()
                .contains(File.separator + LocalOtherProfiles.DIRECTORY + File.separator));
        assertTrue(overlayOn(avatar).round);
        assertNull("the avatar inside keeps its own look", avatar.avatar.getForeground());
        // Drawn the way the screen draws it: over the 80 by 80 avatar in the middle, though
        // getRealAvatarView names the empty social layer.
        Bitmap drawn = drawn(avatar);
        assertEquals(Color.RED, drawn.getPixel(60, 50));
        assertEquals(Color.RED, drawn.getPixel(95, 50));
        assertEquals("round, so the avatar's corner stays clear", 0, Color.alpha(drawn.getPixel(23, 13)));
        assertEquals("nothing past the avatar", 0, Color.alpha(drawn.getPixel(5, 50)));

        // A social layer that shows a picture is the one covered, as TikTok shows it first.
        avatar.socialPicture.setLayoutParams(new FrameLayout.LayoutParams(60, 60));
        drawn = drawn(avatar);
        assertEquals(Color.RED, drawn.getPixel(60, 50));
        assertEquals("the 60 by 60 social layer is covered, not the avatar under it",
                0, Color.alpha(drawn.getPixel(95, 50)));
        // With neither showing there's nothing to cover.
        avatar.social.setVisibility(View.GONE);
        avatar.avatar.setVisibility(View.INVISIBLE);
        assertEquals(0, Color.alpha(drawn(avatar).getPixel(60, 50)));
        avatar.avatar.setVisibility(View.VISIBLE);
        assertEquals(Color.RED, drawn(avatar).getPixel(95, 50));

        // Your own avatar and someone else's without a picture keep TikTok's.
        AvatarComponent mine = new AvatarComponent(activity);
        LocalOtherProfiles.onHeaderAvatar(mine, user("me"));
        assertNull(mine.getForeground());
        AvatarComponent another = new AvatarComponent(activity);
        LocalOtherProfiles.onHeaderAvatar(another, user("1234"));
        assertNull(another.getForeground());

        // A recycled view bound to someone else gives up the picture.
        LocalOtherProfiles.onHeaderAvatar(avatar, user("1234"));
        assertSame(stock, avatar.getForeground());
        LocalOtherProfiles.onHeaderAvatar(avatar, user(NASA));
        overlayOn(avatar);

        assertTrue(LocalOtherProfiles.reset(context, NASA));
        idle();
        assertFalse(LocalOtherProfiles.hasPicture(context, NASA, Picture.AVATAR));
        assertSame("Use TikTok's puts the stock look back", stock, avatar.getForeground());

        String report = String.join(" ", HookStatus.report());
        assertTrue(report, report.contains(LocalOtherProfiles.FAMILY + ": "));
        assertFalse(report, report.contains("missing member"));
    }

    /** #783: your own profile's "+" sits over the avatar, and the picture used to cover it. */
    @Test public void whatTikTokDrawsAboveTheAvatarStaysOnTopOfThePicture() throws Exception {
        Settings.HIDE_MY_PROFILE_PHOTO.save(true);
        AvatarComponent header = new AvatarComponent(activity);
        header.social.setVisibility(View.GONE);
        header.avatar.setImageDrawable(new ColorDrawable(Color.RED));
        Drawable stock = new ColorDrawable(Color.TRANSPARENT);
        header.avatar.setForeground(stock);
        View plus = new View(activity);
        plus.setBackgroundColor(Color.BLUE);
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(20, 20, Gravity.TOP | Gravity.LEFT);
        corner.leftMargin = 60;
        corner.topMargin = 60;
        header.addView(plus, corner);

        LocalOtherProfiles.onHeaderAvatar(header, user("me"));
        assertNotEquals("covered from the first frame", Color.RED, drawn(header).getPixel(60, 50));
        idle();
        Bitmap drawn = drawn(header);
        assertNotEquals(Color.RED, drawn.getPixel(60, 50));
        assertEquals("the + is painted over", Color.BLUE, drawn.getPixel(70, 70));

        // TikTok shows another avatar in it: the picture follows and the first gets its own look back.
        header.social.setVisibility(View.VISIBLE);
        header.socialPicture.setImageDrawable(new ColorDrawable(Color.RED));
        header.socialPicture.setLayoutParams(new FrameLayout.LayoutParams(60, 60));
        drawn(header);
        idle();
        drawn = drawn(header);
        assertSame(stock, header.avatar.getForeground());
        assertNotEquals(Color.RED, drawn.getPixel(50, 50));
        assertEquals(Color.BLUE, drawn.getPixel(70, 70));

        // Off again, or bound to someone else, every avatar in it is TikTok's.
        Settings.HIDE_MY_PROFILE_PHOTO.save(false);
        LocalOtherProfiles.refreshMyPhoto();
        idle();
        assertNull(header.getForeground());
        assertNull(header.social.getForeground());
        assertSame(stock, header.avatar.getForeground());
        assertEquals(Color.RED, drawn(header).getPixel(50, 50));
    }

    /** An avatar inside a bound avatar view can be bound itself, and each gives back what it took. */
    @Test public void anAvatarBoundOnItsOwnAndThroughTheViewAroundItGetsItsLookBack() {
        Settings.HIDE_MY_PROFILE_PHOTO.save(true);
        AvatarComponent header = new AvatarComponent(activity);
        header.social.setVisibility(View.GONE);
        Drawable stock = new ColorDrawable(Color.GREEN);
        header.avatar.setForeground(stock);
        LocalOtherProfiles.onHeaderAvatar(header, user("me"));
        drawn(header);
        idle();
        overlayOn(header.avatar);

        LocalOtherProfiles.onMessageAvatar(header.avatar, "me");
        LocalOtherProfiles.Overlay own = overlayOn(header.avatar);
        drawn(header);
        idle();
        assertSame("the one it was bound with stays", own, header.avatar.getForeground());

        LocalOtherProfiles.onAccountlessAvatar(header.avatar);
        assertSame(stock, header.avatar.getForeground());
        drawn(header);
        idle();
        LocalOtherProfiles.onAccountlessAvatar(header.avatar);
        overlayOn(header.avatar);
        LocalOtherProfiles.onHeaderAvatar(header, user(NASA));
        assertSame(stock, header.avatar.getForeground());
        assertNull(header.getForeground());
    }

    @Test public void aKeptPictureIsReadBackFromStorageAndTheSwitchHidesIt() throws Exception {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        LocalOtherProfiles.keep(context, NASA, LocalOtherProfiles.prepare(
                new ByteArrayInputStream(png(64, 64, Color.BLUE)), Picture.AVATAR));
        File kept = LocalOtherProfiles.file(context, NASA, Picture.AVATAR);
        // A file that changed since it was read is read again rather than taken from memory.
        assertTrue(kept.setLastModified(kept.lastModified() - 60_000));
        AvatarComponent avatar = new AvatarComponent(activity);
        LocalOtherProfiles.onHeaderAvatar(avatar, user(NASA));
        Utils.awaitBackgroundTasksForTests();
        idle();
        overlayOn(avatar);
        assertEquals(Color.BLUE, drawn(avatar).getPixel(60, 50));

        Settings.LOCAL_OTHER_PROFILES.save(false);
        LocalOtherProfiles.onHeaderAvatar(avatar, user(NASA));
        assertNull(avatar.getForeground());
        assertTrue("turning the switch off keeps the picture for later", kept.isFile());
    }

    @Test public void aCoverDrawsOverThePictureBackground() throws Exception {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        LocalOtherProfiles.Prepared prepared = LocalOtherProfiles.prepare(
                new ByteArrayInputStream(png(2000, 1000, Color.BLUE)), Picture.COVER);
        assertEquals(LocalOtherProfiles.COVER_SIDE, prepared.picture.getWidth());
        assertEquals(LocalOtherProfiles.COVER_SIDE / 2, prepared.picture.getHeight());
        LocalOtherProfiles.keep(context, NASA, prepared);
        ImageView background = new ImageView(activity);
        LocalOtherProfiles.onCover(background, commonInfo(NASA));
        LocalOtherProfiles.Overlay overlay = overlayOn(background);
        assertFalse(overlay.round);
        Bitmap drawn = draw(overlay, 120, 200);
        assertEquals("a cover fills its view, corners too", Color.BLUE, drawn.getPixel(1, 1));

        ImageView mine = new ImageView(activity);
        LocalOtherProfiles.onCover(mine, commonInfo("me"));
        assertNull(mine.getForeground());
        LocalOtherProfiles.onCover(null, commonInfo(NASA));
        LocalOtherProfiles.onCover(new ImageView(activity), null);
    }

    /**
     * A kept cover is the profile's banner even when the account never set one (#549): TikTok's
     * profile adapter reads User's background getters, and with a cover kept they say picture
     * background and hand over the cover's own file. Someone with no cover, your own profile, the
     * switch off and a put-back profile all keep what TikTok sent.
     */
    @Test public void aKeptCoverReadsAsTheProfilesOwnPictureBackground() throws Exception {
        com.ss.android.ugc.aweme.profile.model.User nasa = user(NASA);
        java.util.List<String> tiktoks = java.util.Collections.singletonList("https://p16.example.com/bg.jpeg");
        assertEquals("nothing kept yet", 0, LocalOtherProfiles.coverMediaType(nasa, 0));
        assertSame(tiktoks, LocalOtherProfiles.coverImages(nasa, tiktoks));
        assertFalse(LocalOtherProfiles.anyCoverKept());

        LocalOtherProfiles.keep(context, NASA, LocalOtherProfiles.prepare(
                new ByteArrayInputStream(png(400, 200, Color.BLUE)), Picture.COVER));
        assertEquals("the switch is off", 2, LocalOtherProfiles.coverMediaType(nasa, 2));
        assertSame(tiktoks, LocalOtherProfiles.coverImages(nasa, tiktoks));
        assertFalse(LocalOtherProfiles.anyCoverKept());

        Settings.LOCAL_OTHER_PROFILES.save(true);
        assertTrue(LocalOtherProfiles.anyCoverKept());
        assertEquals("a video background or none reads as a picture",
                LocalOtherProfiles.PICTURE_BACKGROUND, LocalOtherProfiles.coverMediaType(nasa, 0));
        assertEquals(LocalOtherProfiles.PICTURE_BACKGROUND, LocalOtherProfiles.coverMediaType(nasa, 2));
        java.util.List<?> shown = LocalOtherProfiles.coverImages(nasa, null);
        assertEquals(1, shown.size());
        android.net.Uri address = android.net.Uri.parse((String) shown.get(0));
        File kept = LocalOtherProfiles.file(context, NASA, Picture.COVER);
        assertEquals("file", address.getScheme());
        // A phone's files path starts with a slash; a Windows test path gains one before its drive letter.
        assertEquals(android.net.Uri.fromFile(kept).getPath(), address.getPath().replaceFirst("^/(?=[A-Za-z]:)", ""));
        assertTrue(kept.isFile());
        assertEquals("a newly picked cover gets a new address", String.valueOf(kept.lastModified()),
                address.getQueryParameter("t"));

        assertEquals("your own profile stays TikTok's", 0, LocalOtherProfiles.coverMediaType(user("me"), 0));
        assertSame(tiktoks, LocalOtherProfiles.coverImages(user("me"), tiktoks));
        assertEquals("someone with no cover", 0, LocalOtherProfiles.coverMediaType(user("42"), 0));
        assertEquals(0, LocalOtherProfiles.coverMediaType(null, 0));
        assertSame(tiktoks, LocalOtherProfiles.coverImages(new Object(), tiktoks));

        assertTrue(LocalOtherProfiles.reset(context, NASA));
        assertEquals("put back", 0, LocalOtherProfiles.coverMediaType(nasa, 0));
        assertSame(tiktoks, LocalOtherProfiles.coverImages(nasa, tiktoks));
        assertFalse("the folder is read again after a reset", LocalOtherProfiles.anyCoverKept());
    }

    /** Stands in for TikTok's JSON reader: reads the background the way gson fills ProfileComponents. */
    public static final class JsonReader {
        static String last;

        public static Object read(String json, Class<?> type) throws Exception {
            last = json;
            org.json.JSONObject read = new org.json.JSONObject(json);
            com.ss.android.ugc.profile.platform.base.data.ProfileComponents made =
                    (com.ss.android.ugc.profile.platform.base.data.ProfileComponents) type.getDeclaredConstructor().newInstance();
            made.componentId = read.getString("component_id");
            made.componentName = read.getString("name");
            return made;
        }
    }

    private static com.ss.android.ugc.profile.platform.base.data.ProfileUser profileUser(String uid) {
        com.ss.android.ugc.profile.platform.base.data.ProfileUser profile = new com.ss.android.ugc.profile.platform.base.data.ProfileUser();
        profile.common = new com.ss.android.ugc.profile.platform.base.data.ProfileCommonInfo();
        profile.common.userProfileInfo = new com.ss.android.ugc.profile.platform.base.data.UserProfileInfo();
        profile.common.userProfileInfo.uid = uid;
        return profile;
    }

    /**
     * #599 on 48.0.4: someone else's profile comes from the server with no profile_background, so
     * TikTok never built a background and the cover never showed. The profile root's background
     * slot answers a picture background made of the kept cover, read by TikTok's own JSON reader.
     * A background the account set, your own profile, someone with no cover, the switch off and a
     * put-back profile all keep TikTok's answer.
     */
    @Test public void aKeptCoverAnswersTheBackgroundSlotOfAProfileWithNone() throws Exception {
        Class<?> type = com.ss.android.ugc.profile.platform.base.data.ProfileComponents.class;
        com.ss.android.ugc.profile.platform.base.data.ProfileUser nasa = profileUser(NASA);
        assertNull("nothing kept yet", LocalOtherProfiles.coverComponents(nasa, null, type, JsonReader.class));
        LocalOtherProfiles.keep(context, NASA, LocalOtherProfiles.prepare(
                new ByteArrayInputStream(png(400, 200, Color.BLUE)), Picture.COVER));
        assertNull("the switch is off", LocalOtherProfiles.coverComponents(nasa, null, type, JsonReader.class));

        Settings.LOCAL_OTHER_PROFILES.save(true);
        assertNull("a reader with no (String, Class) read makes nothing",
                LocalOtherProfiles.coverComponents(nasa, null, type, Object.class));
        JsonReader.last = null;
        Object made = LocalOtherProfiles.coverComponents(nasa, null, type, JsonReader.class);
        assertTrue(type.isInstance(made));
        assertEquals("profile_background", ((com.ss.android.ugc.profile.platform.base.data.ProfileComponents) made).componentName);
        org.json.JSONObject background = new org.json.JSONObject(JsonReader.last);
        assertEquals("profile_background", background.getString("component_id"));
        org.json.JSONObject data = background.getJSONObject("biz_data");
        org.json.JSONObject picture = data.getJSONObject("profile_bg_info");
        assertEquals("a picture background", LocalOtherProfiles.PICTURE_BACKGROUND, picture.getInt("media_type"));
        File kept = LocalOtherProfiles.file(context, NASA, Picture.COVER);
        assertEquals(1, picture.getJSONArray("image_url_list").length());
        assertEquals("the cover's own file, with its time", LocalOtherProfiles.pictureAddress(kept),
                picture.getJSONArray("image_url_list").getString(0));
        assertFalse(data.getBoolean("auto_play"));
        assertSame("each bind of the profile gets the same background", made,
                LocalOtherProfiles.coverComponents(nasa, null, type, JsonReader.class));

        com.ss.android.ugc.profile.platform.base.data.ProfileComponents tiktoks =
                new com.ss.android.ugc.profile.platform.base.data.ProfileComponents();
        assertSame("a background the account set stays", tiktoks,
                LocalOtherProfiles.coverComponents(nasa, tiktoks, type, JsonReader.class));
        assertNull("your own profile", LocalOtherProfiles.coverComponents(profileUser("me"), null, type, JsonReader.class));
        assertNull("someone with no cover", LocalOtherProfiles.coverComponents(profileUser("42"), null, type, JsonReader.class));
        assertNull(LocalOtherProfiles.coverComponents(null, null, type, JsonReader.class));
        assertNull(LocalOtherProfiles.coverComponents(new Object(), null, type, JsonReader.class));

        // A newly picked cover makes a new background, so TikTok binds the new picture.
        LocalOtherProfiles.keep(context, NASA, LocalOtherProfiles.prepare(
                new ByteArrayInputStream(png(900, 300, Color.RED)), Picture.COVER));
        Object picked = LocalOtherProfiles.coverComponents(nasa, null, type, JsonReader.class);
        assertTrue(type.isInstance(picked));
        assertNotSame(made, picked);

        assertTrue(LocalOtherProfiles.reset(context, NASA));
        assertNull("put back", LocalOtherProfiles.coverComponents(nasa, null, type, JsonReader.class));
        String report = String.join(" ", HookStatus.report());
        assertTrue(report, report.contains(LocalOtherProfiles.FAMILY + ": "));
    }

    @Test public void aFileThatIsntAPictureChangesNothing() throws Exception {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        LocalOtherProfiles.keep(context, NASA, LocalOtherProfiles.prepare(
                new ByteArrayInputStream(png(64, 64, Color.RED)), Picture.AVATAR));
        long before = LocalOtherProfiles.file(context, NASA, Picture.AVATAR).length();
        try {
            LocalOtherProfiles.prepare(new ByteArrayInputStream("not a picture".getBytes(StandardCharsets.UTF_8)),
                    Picture.AVATAR);
            fail("text was taken for a picture");
        } catch (CustomBadge.Rejected refused) {
            assertFalse(refused.tooLarge);
        }
        assertEquals(before, LocalOtherProfiles.file(context, NASA, Picture.AVATAR).length());
        try {
            LocalOtherProfiles.keep(context, "", LocalOtherProfiles.prepare(
                    new ByteArrayInputStream(png(8, 8, Color.RED)), Picture.COVER));
            fail("a picture was kept for no profile");
        } catch (java.io.IOException expected) {
            // No profile, nothing written.
        }
    }

    @Test public void anOddIdStillGetsASafeFileName() {
        assertEquals(NASA, LocalOtherProfiles.fileStem(NASA));
        assertEquals("MS4wLjAB_x-1", LocalOtherProfiles.fileStem("MS4wLjAB_x-1"));
        String odd = LocalOtherProfiles.fileStem("../../shared_prefs/x");
        assertTrue(odd, odd.matches("h[0-9a-f]{64}"));
        assertNotEquals(odd, LocalOtherProfiles.fileStem("../../shared_prefs/y"));
    }

    // ---- the header button and the editor ----

    @Test public void theEditButtonSitsUnderTheHandleOnSomeoneElsesProfileOnly() {
        LinearLayout header = column();
        text(header, "NASA");
        TextView handle = text(header, "@nasa");
        text(header, "Exploring the universe");

        FollowStatus.onHeaderText(handle, commonInfo(NASA));
        idle();
        assertEquals("the switch is off", 3, header.getChildCount());

        Settings.LOCAL_OTHER_PROFILES.save(true);
        FollowStatus.onHeaderText(handle, commonInfo(NASA));
        idle();
        assertEquals(4, header.getChildCount());
        TextView edit = (TextView) header.getChildAt(2);
        assertEquals(FollowStatus.EDIT_TAG, edit.getTag());
        assertEquals("Edit on this phone", edit.getText().toString());
        assertEquals(View.VISIBLE, edit.getVisibility());
        assertTrue(edit.isClickable());
        assertTrue(edit.getBackground() instanceof android.graphics.drawable.GradientDrawable);

        // With Show follow status on too, the button goes under the follow label.
        Settings.SHOW_FOLLOW_STATUS.save(true);
        FollowStatusTest.CommonInfo follows = commonInfo(NASA);
        follows.userRelationInfo.followStatus = 0;
        follows.userRelationInfo.followerStatus = 1;
        FollowStatus.onHeaderText(handle, follows);
        idle();
        assertEquals(5, header.getChildCount());
        assertEquals(FollowStatus.LABEL_TAG, header.getChildAt(2).getTag());
        assertSame("the same button, moved by nothing", edit, header.getChildAt(3));

        // Your own profile has nothing to edit here.
        LinearLayout mine = column();
        TextView own = text(mine, "@me_myself");
        FollowStatusTest.CommonInfo self = commonInfo("me");
        self.userProfileInfo.username = "me_myself";
        FollowStatus.onHeaderText(own, self);
        idle();
        assertNull(labelIn(mine, FollowStatus.EDIT_TAG));

        Settings.LOCAL_OTHER_PROFILES.save(false);
        Settings.SHOW_FOLLOW_STATUS.save(false);
        FollowStatus.onHeaderText(handle, commonInfo(NASA));
        idle();
        assertEquals(View.GONE, edit.getVisibility());
    }

    @Test public void theEditorSavesTheCountsAndUseTikToksPutsTheProfileBack() {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        AlertDialog dialog = openEditor();
        assertTrue(dialog.isShowing());
        assertEquals(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
                dialog.getWindow().getAttributes().softInputMode & WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST);
        assertNotNull(find(dialog, "local_other_profile_pick_avatar"));
        assertNotNull(find(dialog, "local_other_profile_pick_cover"));
        EditText followers = (EditText) find(dialog, "local_other_profile_followers");
        EditText likes = (EditText) find(dialog, "local_other_profile_likes");
        assertEquals("", followers.getText().toString());

        followers.setText("1200");
        likes.setText("-4");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        idle();
        assertTrue("a bad value keeps the editor open", dialog.isShowing());
        // The refusal sits in the line right under the field.
        ViewGroup form = (ViewGroup) likes.getParent();
        TextView refusal = (TextView) form.getChildAt(form.indexOfChild(likes) + 1);
        assertEquals(View.VISIBLE, refusal.getVisibility());
        assertTrue(refusal.getText().toString(), refusal.getText().toString().startsWith("Use a whole number from 0 to "));
        assertNull(LocalOtherProfiles.count(NASA, Metric.FOLLOWERS));

        likes.setText("");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        idle();
        assertFalse(dialog.isShowing());
        assertEquals("nothing waits for a reopen", "Saved", ShadowToast.getTextOfLatestToast());
        assertEquals(Integer.valueOf(1200), LocalOtherProfiles.count(NASA, Metric.FOLLOWERS));
        assertNull(LocalOtherProfiles.count(NASA, Metric.LIKES));

        AlertDialog again = openEditor();
        assertEquals("1200", ((EditText) find(again, "local_other_profile_followers")).getText().toString());
        again.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        idle();
        assertFalse(again.isShowing());
        assertEquals("Reset to TikTok's", ShadowToast.getTextOfLatestToast());
        assertNull(LocalOtherProfiles.count(NASA, Metric.FOLLOWERS));
        assertEquals("", Settings.LOCAL_OTHER_PROFILE_VALUES.get());
    }

    /** #600: Save and Use TikTok's change the counts on the open profile, and the toast says when a reopen is still needed. */
    @Test public void savingChangesTheCountsOnTheOpenProfileAndOnlyACoverWaitsForAReopen() throws Exception {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        LinearLayout header = column();
        TextView handle = text(header, "@nasa");
        TextView followers = text(header, "");
        TextView likes = text(header, "");
        TextView gone = new TextView(activity);
        // A subclass, the way a bound owner may extend the class the patch added the bridge to.
        CountProtocol protocol = new CountProtocol(NASA, Metric.FOLLOWERS.component) { };
        OlderCountComponent older = new OlderCountComponent(NASA);
        protocol.bind(followers, 1000);
        older.bind(likes, "52");
        new CountProtocol(NASA, Metric.FOLLOWERS.component).bind(gone, 1000);
        assertEquals("1000", followers.getText().toString());
        assertEquals("52", likes.getText().toString());
        FollowStatus.onHeaderText(handle, commonInfo(NASA));
        idle();

        AlertDialog dialog = openEditorFrom(header);
        ((EditText) find(dialog, "local_other_profile_followers")).setText("1200");
        ((EditText) find(dialog, "local_other_profile_likes")).setText("7");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        idle();
        assertEquals("the open profile shows it at once", "1200", followers.getText().toString());
        assertEquals("local 7", likes.getText().toString());
        assertEquals("a count off screen is left for its next bind", "1000", gone.getText().toString());
        assertEquals("Saved", ShadowToast.getTextOfLatestToast());

        openEditorFrom(header).getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        idle();
        assertEquals("1000", followers.getText().toString());
        assertEquals("52", likes.getText().toString());
        assertEquals("Reset to TikTok's", ShadowToast.getTextOfLatestToast());

        // A cover kept for a profile whose header has no banner shows once the profile opens again.
        LocalOtherProfiles.keep(context, NASA, LocalOtherProfiles.prepare(
                new ByteArrayInputStream(png(8, 8, Color.RED)), Picture.COVER));
        dialog = openEditorFrom(header);
        ((EditText) find(dialog, "local_other_profile_followers")).setText("3");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        idle();
        assertEquals("3", followers.getText().toString());
        assertEquals("Saved. Open the profile again.", ShadowToast.getTextOfLatestToast());

        // With the banner on screen, the cover is already there.
        ImageView background = new ImageView(activity);
        header.addView(background);
        LocalOtherProfiles.onCover(background, commonInfo(NASA));
        idle();
        openEditorFrom(header).getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        idle();
        assertEquals("Saved", ShadowToast.getTextOfLatestToast());

        // TikTok laid the header out around the kept cover, so its own comes back on a reopen.
        openEditorFrom(header).getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        idle();
        assertEquals("1000", followers.getText().toString());
        assertEquals("Reset to TikTok's. Open the profile again.", ShadowToast.getTextOfLatestToast());

        // With the switch off nothing is remembered, so a later save changes nothing on screen.
        Settings.LOCAL_OTHER_PROFILES.save(false);
        TextView quiet = text(header, "");
        new CountProtocol(NASA, Metric.FOLLOWERS.component).bind(quiet, 9);
        Settings.LOCAL_OTHER_PROFILES.save(true);
        save(NASA, "44", "", "");
        idle();
        assertEquals("9", quiet.getText().toString());
        assertEquals("44", followers.getText().toString());
    }

    /** #599: with the share sheet rows patched in, the page keeps the button only with its own switch on. */
    @Test public void withTheShareSheetRowsTheButtonLeavesThePageUnlessItsSwitchIsOn() {
        boolean sheet = SettingsStatus.copyIdsEnabled;
        try {
            SettingsStatus.copyIdsEnabled = true;
            Settings.LOCAL_OTHER_PROFILES.save(true);
            LinearLayout header = column();
            TextView handle = text(header, "@nasa");
            FollowStatus.onHeaderText(handle, commonInfo(NASA));
            idle();
            TextView edit = labelIn(header, FollowStatus.EDIT_TAG);
            assertTrue("off the page by default", edit == null || edit.getVisibility() == View.GONE);

            Settings.LOCAL_OTHER_PROFILE_BUTTON.save(true);
            FollowStatus.onHeaderText(handle, commonInfo(NASA));
            idle();
            edit = labelIn(header, FollowStatus.EDIT_TAG);
            assertNotNull(edit);
            assertEquals(View.VISIBLE, edit.getVisibility());
            assertEquals("Edit on this phone", edit.getText().toString());

            Settings.LOCAL_OTHER_PROFILE_BUTTON.save(false);
            FollowStatus.onHeaderText(handle, commonInfo(NASA));
            idle();
            assertEquals(View.GONE, edit.getVisibility());
        } finally {
            SettingsStatus.copyIdsEnabled = sheet;
        }
    }

    @Test public void aPictureKeptWhileTheEditorIsOpenSaysSoInIt() throws Exception {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        AlertDialog dialog = openEditor();
        TextView status = (TextView) find(dialog, "local_other_profile_status");
        assertEquals(View.GONE, status.getVisibility());
        File source = new File(context.getCacheDir(), "picked.png");
        java.nio.file.Files.write(source.toPath(), png(50, 50, Color.RED));
        LocalOtherProfileEditor.keepPicked(context, android.net.Uri.fromFile(source), NASA, Picture.AVATAR);
        Utils.awaitBackgroundTasksForTests();
        idle();
        assertEquals(View.VISIBLE, status.getVisibility());
        assertEquals("Picture saved on this phone", status.getText().toString());
        assertTrue(LocalOtherProfiles.hasPicture(context, NASA, Picture.AVATAR));

        java.nio.file.Files.write(source.toPath(), "nope".getBytes(StandardCharsets.UTF_8));
        LocalOtherProfileEditor.keepPicked(context, android.net.Uri.fromFile(source), NASA, Picture.COVER);
        Utils.awaitBackgroundTasksForTests();
        idle();
        assertEquals("That file isn't a picture this phone can open. Choose a PNG, JPEG or WebP.",
                status.getText().toString());
        assertFalse(LocalOtherProfiles.hasPicture(context, NASA, Picture.COVER));

        dialog.dismiss();
        idle();
        LocalOtherProfileEditor.keepPicked(context, android.net.Uri.fromFile(source), NASA, Picture.COVER);
        Utils.awaitBackgroundTasksForTests();
        idle();
        assertEquals("closed, it's a short toast", "Couldn't use that picture. Pick another.",
                ShadowToast.getTextOfLatestToast());
    }

    /** #814: a picture you pick for your own profile shows only on this phone, kept apart from the ones for others. */
    @Test public void aPictureYouPickForYourOwnProfileShowsOnThisPhoneOnly() throws Exception {
        AvatarComponent header = new AvatarComponent(activity);
        header.avatar.setImageDrawable(new ColorDrawable(Color.RED));
        Drawable stock = new ColorDrawable(Color.TRANSPARENT);
        header.setForeground(stock);
        LocalOtherProfiles.onHeaderAvatar(header, user("me"));
        assertSame(stock, header.getForeground());
        assertFalse(LocalOtherProfiles.hasMyPicture(context));
        try {
            File source = new File(context.getCacheDir(), "mine.png");
            java.nio.file.Files.write(source.toPath(), png(50, 50, Color.BLUE));
            LocalOtherProfileEditor.keepPicked(context, android.net.Uri.fromFile(source), "me", Picture.AVATAR, true);
            Utils.awaitBackgroundTasksForTests();
            idle();
            assertEquals("Picture saved on this phone", ShadowToast.getTextOfLatestToast());
            assertTrue(LocalOtherProfiles.hasMyPicture(context));
            assertFalse("apart from the pictures kept for other profiles",
                    LocalOtherProfiles.hasPicture(context, "me", Picture.AVATAR));
            assertFalse("Local edits on other profiles stays off", Settings.LOCAL_OTHER_PROFILES.get());
            assertEquals("the open profile shows it right away", Color.BLUE, drawn(header).getPixel(60, 50));
            ImageView row = new ImageView(activity);
            LocalOtherProfiles.onMessageAvatar(row, "me");
            assertNotNull("messages show it too", row.getForeground());
            LocalOtherProfiles.show(row, "me", Picture.COVER);
            assertNull("only the profile photo", row.getForeground());

            // It takes the placeholder's place, since it was picked on purpose.
            Settings.HIDE_MY_PROFILE_PHOTO.save(true);
            LocalOtherProfiles.onHeaderAvatar(header, user("me"));
            assertEquals(Color.BLUE, drawn(header).getPixel(60, 50));
            Settings.HIDE_MY_PROFILE_PHOTO.save(false);

            // Paused, or another account signed in, TikTok's own shows.
            PausedProcess.set(true);
            LocalOtherProfiles.onHeaderAvatar(header, user("me"));
            assertSame(stock, header.getForeground());
            PausedProcess.set(false);
            SignedInUser.idForTests = NASA;
            LocalOtherProfiles.onHeaderAvatar(header, user("me"));
            assertSame(stock, header.getForeground());
            LocalOtherProfiles.onHeaderAvatar(header, user(NASA));
            assertSame(stock, header.getForeground());
            SignedInUser.idForTests = "me";
            LocalOtherProfiles.onHeaderAvatar(header, user("me"));
            assertEquals(Color.BLUE, drawn(header).getPixel(60, 50));

            TikTokPreferenceFragment fragment = settings();
            assertNotNull(fragment.findPreference(app.morphe.extension.tiktok.settings.preference.MyProfilePhotoPreference.PICK_KEY));
            android.preference.Preference remove = fragment.findPreference(
                    app.morphe.extension.tiktok.settings.preference.MyProfilePhotoPreference.REMOVE_KEY);
            assertNotNull(remove);
            remove.getOnPreferenceClickListener().onPreferenceClick(remove);
            idle();
            assertEquals("Your real photo is back", ShadowToast.getTextOfLatestToast());
            assertFalse(LocalOtherProfiles.hasMyPicture(context));
            assertSame("TikTok's photo is back on the open profile", stock, header.getForeground());
            assertEquals(Color.RED, drawn(header).getPixel(60, 50));
            remove.getOnPreferenceClickListener().onPreferenceClick(remove);
            idle();
            assertEquals("Nothing to remove", ShadowToast.getTextOfLatestToast());
        } finally {
            SignedInUser.idForTests = "me";
            LocalOtherProfiles.removeMine(context);
        }
    }

    /** A 1x1 GIF whose frames are red, then blue (when {@code frames} is 2), looping. */
    private static byte[] gif(int frames) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int[] head = {0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 1, 0, 1, 0, 0x80, 0, 0, 0xff, 0, 0, 0, 0, 0xff,
                0x21, 0xff, 0x0b, 'N', 'E', 'T', 'S', 'C', 'A', 'P', 'E', '2', '.', '0', 3, 1, 0, 0, 0};
        for (int b : head) out.write(b);
        int[] pixels = {0x44, 0x4c};
        for (int frame = 0; frame < frames; frame++) {
            int[] block = {0x21, 0xf9, 4, 4, 10, 0, 0, 0, 0x2c, 0, 0, 0, 0, 1, 0, 1, 0, 0, 2, 2, pixels[frame], 1, 0};
            for (int b : block) out.write(b);
        }
        out.write(0x3b);
        return out.toByteArray();
    }

    private static byte[] webpHeader(boolean animated) {
        byte[] bytes = new byte[30];
        System.arraycopy("RIFF".getBytes(StandardCharsets.US_ASCII), 0, bytes, 0, 4);
        System.arraycopy("WEBPVP8X".getBytes(StandardCharsets.US_ASCII), 0, bytes, 8, 8);
        bytes[16] = 10;
        bytes[20] = (byte) (animated ? 0x12 : 0x10);
        return bytes;
    }

    @Test public void anAnimatedPictureYouPickForYourOwnProfileMovesAndAStillOneTakesItsPlace() throws Exception {
        byte[] moving = gif(2);
        assertTrue(LocalOtherProfiles.moves(moving));
        assertFalse("one frame is a still", LocalOtherProfiles.moves(gif(1)));
        assertTrue(LocalOtherProfiles.moves(webpHeader(true)));
        assertFalse(LocalOtherProfiles.moves(webpHeader(false)));
        assertFalse(LocalOtherProfiles.moves(png(4, 4, Color.BLUE)));

        AvatarComponent header = new AvatarComponent(activity);
        header.avatar.setImageDrawable(new ColorDrawable(Color.GREEN));
        File mine = LocalOtherProfiles.myFile(context, "me");
        try {
            File source = new File(context.getCacheDir(), "mine.gif");
            java.nio.file.Files.write(source.toPath(), moving);
            LocalOtherProfileEditor.keepPicked(context, android.net.Uri.fromFile(source), "me", Picture.AVATAR, true);
            Utils.awaitBackgroundTasksForTests();
            idle();
            assertTrue(LocalOtherProfiles.hasMyPicture(context));
            assertArrayEquals("the file itself is kept beside the still", moving,
                    java.nio.file.Files.readAllBytes(LocalOtherProfiles.motionFile(mine).toPath()));
            LocalOtherProfiles.onHeaderAvatar(header, user("me"));
            assertArrayEquals(moving, overlayOn(header).motion);
            assertEquals("its first frame shows until it moves", Color.RED, drawn(header).getPixel(60, 50));

            LocalOtherProfiles.Overlay overlay = new LocalOtherProfiles.Overlay(
                    Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888), moving, true);
            // Drawn first with the phone's animations off it stays still, and moves on a later
            // draw once they're back on, without being built again.
            animatorScale(0f);
            try {
                draw(overlay, 40, 40);
                Utils.awaitBackgroundTasksForTests();
                idle();
                assertNull("it moved with animations off", overlay.animation());
            } finally {
                animatorScale(1f);
            }
            draw(overlay, 40, 40);
            Utils.awaitBackgroundTasksForTests();
            idle();
            assertTrue("decoded as an animation: " + overlay.animation(),
                    overlay.animation() instanceof android.graphics.drawable.AnimatedImageDrawable);
            // Robolectric draws no frame of an AnimatedImageDrawable, so a plain red picture stands in for one.
            Bitmap red = Bitmap.createBitmap(10, 20, Bitmap.Config.ARGB_8888);
            red.eraseColor(Color.RED);
            overlay.animateWith(new android.graphics.drawable.BitmapDrawable(context.getResources(), red));
            Bitmap frame = draw(overlay, 40, 40);
            assertEquals("drawn from the animation, not the blank still", Color.RED, frame.getPixel(20, 20));
            assertEquals("cropped from the centre to fill the circle", Color.RED, frame.getPixel(20, 1));
            assertEquals("and round", 0, frame.getPixel(1, 1));

            // Someone else's profile keeps only the still.
            Settings.LOCAL_OTHER_PROFILES.save(true);
            LocalOtherProfileEditor.keepPicked(context, android.net.Uri.fromFile(source), NASA, Picture.AVATAR, false);
            Utils.awaitBackgroundTasksForTests();
            idle();
            assertTrue(LocalOtherProfiles.hasPicture(context, NASA, Picture.AVATAR));
            assertFalse(LocalOtherProfiles.motionFile(LocalOtherProfiles.file(context, NASA, Picture.AVATAR)).exists());
            Settings.LOCAL_OTHER_PROFILES.save(false);

            File still = new File(context.getCacheDir(), "mine.png");
            java.nio.file.Files.write(still.toPath(), png(50, 50, Color.BLUE));
            LocalOtherProfileEditor.keepPicked(context, android.net.Uri.fromFile(still), "me", Picture.AVATAR, true);
            Utils.awaitBackgroundTasksForTests();
            idle();
            assertFalse("a still picked later drops the animation", LocalOtherProfiles.motionFile(mine).exists());
            assertNull(overlayOn(header).motion);
            assertEquals(Color.BLUE, drawn(header).getPixel(60, 50));

            java.nio.file.Files.write(source.toPath(), moving);
            LocalOtherProfileEditor.keepPicked(context, android.net.Uri.fromFile(source), "me", Picture.AVATAR, true);
            Utils.awaitBackgroundTasksForTests();
            idle();
            assertTrue(LocalOtherProfiles.removeMine(context));
            assertFalse("removing your photo takes the animation too", LocalOtherProfiles.motionFile(mine).exists());
        } finally {
            Settings.LOCAL_OTHER_PROFILES.save(false);
            LocalOtherProfiles.reset(context, NASA);
            LocalOtherProfiles.removeMine(context);
        }
    }

    @Test public void theSwitchSitsWithTheOtherProfileRowsAndAsksForNoRestart() {
        SettingsStatus.followStatusEnabled = false;
        assertNull(settings().findPreference(Settings.LOCAL_OTHER_PROFILES.key));
        SettingsStatus.followStatusEnabled = true;
        TikTokPreferenceFragment fragment = settings();
        SwitchPreference toggle = (SwitchPreference) fragment.findPreference(Settings.LOCAL_OTHER_PROFILES.key);
        assertNotNull(toggle);
        assertFalse(toggle.isChecked());
        assertEquals("Local edits on other profiles", toggle.getTitle());
        String summary = toggle.getSummary().toString();
        assertTrue(summary, summary.contains("Edit on this phone") && summary.contains("Use TikTok's"));
        assertTrue(summary, summary.contains("nothing is sent to TikTok"));
        assertFalse(summary.contains(app.morphe.extension.tiktok.settings.preference.TogglePreference.RESTART_SENTENCE));
        assertNotNull("beside the own-profile counts editor", fragment.findPreference("local_profile_counts_editor"));
    }

    /** #599: with the share sheet rows, Local edits says where the button is, and a switch right under it puts it back on the page. */
    @Test public void withTheShareSheetRowsASwitchUnderLocalEditsPutsTheButtonBackOnThePage() {
        boolean sheet = SettingsStatus.copyIdsEnabled;
        try {
            SettingsStatus.copyIdsEnabled = false;
            assertNull(settings().findPreference(Settings.LOCAL_OTHER_PROFILE_BUTTON.key));
            SettingsStatus.copyIdsEnabled = true;
            TikTokPreferenceFragment fragment = settings();
            SwitchPreference edits = (SwitchPreference) fragment.findPreference(Settings.LOCAL_OTHER_PROFILES.key);
            String summary = edits.getSummary().toString();
            assertTrue(summary, summary.startsWith("Adds Edit on this phone to the share sheet on someone else's profile."));
            assertTrue(summary, summary.contains("Use TikTok's") && summary.contains("nothing is sent to TikTok"));
            SwitchPreference button = (SwitchPreference) fragment.findPreference(Settings.LOCAL_OTHER_PROFILE_BUTTON.key);
            assertNotNull(button);
            assertFalse("off to start with", button.isChecked());
            assertEquals("Edit button on profiles", button.getTitle());
            assertTrue(button.getSummary().toString().contains("share sheet"));
            android.preference.PreferenceGroup group = edits.getParent();
            assertSame(group, button.getParent());
            int at = -1;
            for (int index = 0; index < group.getPreferenceCount(); index++) {
                if (group.getPreference(index) == edits) at = index;
            }
            assertSame("right under Local edits on other profiles", button, group.getPreference(at + 1));
        } finally {
            SettingsStatus.copyIdsEnabled = sheet;
        }
    }

    // ---- helpers ----

    private AlertDialog openEditor() {
        LinearLayout header = column();
        TextView handle = text(header, "@nasa");
        FollowStatus.onHeaderText(handle, commonInfo(NASA));
        idle();
        return openEditorFrom(header);
    }

    /** Taps Edit on this phone in a header FollowStatus already labeled. */
    private AlertDialog openEditorFrom(LinearLayout header) {
        TextView edit = labelIn(header, FollowStatus.EDIT_TAG);
        assertNotNull(edit);
        assertTrue(edit.performClick());
        idle();
        AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        assertNotNull(dialog);
        TextView heading = findText(dialog.getWindow().getDecorView(), "@nasa");
        assertNotNull("the editor says whose profile it is", heading);
        return dialog;
    }

    private TikTokPreferenceFragment settings() {
        TikTokPreferenceFragment fragment = new TikTokPreferenceFragment();
        Bundle arguments = new Bundle();
        arguments.putString("morphe_settings_section", "BEHAVIOR");
        fragment.setArguments(arguments);
        activity.getFragmentManager().beginTransaction().replace(android.R.id.content, fragment).commit();
        activity.getFragmentManager().executePendingTransactions();
        idle();
        return fragment;
    }

    private static View find(AlertDialog dialog, String tag) {
        return dialog.getWindow().getDecorView().findViewWithTag(tag);
    }

    private static TextView findText(View root, String text) {
        if (root instanceof TextView && text.contentEquals(((TextView) root).getText())) return (TextView) root;
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) root;
            for (int index = 0; index < group.getChildCount(); index++) {
                TextView found = findText(group.getChildAt(index), text);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static TextView labelIn(LinearLayout layout, String tag) {
        for (int index = 0; index < layout.getChildCount(); index++) {
            View child = layout.getChildAt(index);
            if (tag.equals(child.getTag())) return (TextView) child;
        }
        return null;
    }

    private LinearLayout column() {
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.VERTICAL);
        activity.setContentView(header);
        return header;
    }

    private TextView text(LinearLayout parent, String value) {
        TextView view = new TextView(activity);
        view.setText(value);
        parent.addView(view);
        return view;
    }

    private static FollowStatusTest.CommonInfo commonInfo(String uid) {
        FollowStatusTest.CommonInfo info = new FollowStatusTest.CommonInfo();
        info.userProfileInfo.uid = uid;
        info.userProfileInfo.username = "nasa";
        info.userProfileInfo.nickname = "NASA";
        return info;
    }

    private static com.ss.android.ugc.aweme.profile.model.User user(String uid) {
        com.ss.android.ugc.aweme.profile.model.User user = new com.ss.android.ugc.aweme.profile.model.User();
        user.uid = uid;
        return user;
    }

    private static Map<Metric, String> fields(String followers, String following, String likes) {
        EnumMap<Metric, String> fields = new EnumMap<>(Metric.class);
        fields.put(Metric.FOLLOWERS, followers);
        fields.put(Metric.FOLLOWING, following);
        fields.put(Metric.LIKES, likes);
        return fields;
    }

    private static void save(String uid, String followers, String following, String likes) {
        assertEquals(SaveResult.SAVED, LocalOtherProfiles.save(uid, fields(followers, following, likes)));
    }

    private static LocalOtherProfiles.Overlay overlayOn(View view) {
        Drawable foreground = view.getForeground();
        assertTrue("no picture over " + view + ": " + foreground, foreground instanceof LocalOtherProfiles.Overlay);
        return (LocalOtherProfiles.Overlay) foreground;
    }

    /** {@code view} laid out at 120 by 100 and drawn whole, children and foreground. */
    private static Bitmap drawn(View view) {
        view.measure(View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 120, 100);
        Bitmap bitmap = Bitmap.createBitmap(120, 100, Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));
        return bitmap;
    }

    /** The phone's animator duration scale, as Developer options set it; 0 turns animations off. */
    private static void animatorScale(float scale) {
        org.robolectric.util.ReflectionHelpers.callStaticMethod(android.animation.ValueAnimator.class, "setDurationScale",
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(float.class, scale));
    }

    private static Bitmap draw(Drawable drawable, int width, int height) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, width, height);
        drawable.draw(new Canvas(bitmap));
        return bitmap;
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
