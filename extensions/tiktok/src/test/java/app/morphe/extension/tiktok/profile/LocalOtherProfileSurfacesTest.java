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
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.profile.LocalOtherProfiles.Name;
import app.morphe.extension.tiktok.profile.LocalOtherProfiles.Picture;
import app.morphe.extension.tiktok.profile.LocalProfileCounts.Metric;
import app.morphe.extension.tiktok.profile.LocalProfileCounts.SaveResult;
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
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowToast;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.EnumMap;
import java.util.Map;

/**
 * #599: a kept profile picture on the full-size screen and on message avatars, and a kept display
 * name and @username wherever TikTok shows that account's name, all on this phone only.
 */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28, qualifiers = "en-rUS")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LocalOtherProfileSurfacesTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final String NASA = "6754285743049982982";
    private static final char BADGE = (char) 0xFFFC;

    /** Stands in for an Inbox row's item: a one-to-one chat's names the other account. */
    public static final class InboxItem {
        private final String uid;

        InboxItem(String uid) {
            this.uid = uid;
        }

        public String getInboxUid() {
            return uid;
        }
    }

    /** Stands in for the IMUser a chat's title bar is bound to. */
    public static final class ChatUser {
        private final String uid;

        ChatUser(String uid) {
            this.uid = uid;
        }

        public String getUid() {
            return uid;
        }
    }

    /** Stands in for TikTok's UrlModel: a picture's addresses, made empty and filled through its setters. */
    public static final class PictureModel {
        java.util.List<String> urlList;
        String uri, urlKey;

        public PictureModel() {}

        PictureModel(String address) {
            urlList = java.util.Collections.singletonList(address);
            uri = address;
            urlKey = address;
        }

        public void setUrlList(java.util.List<String> urlList) {
            this.urlList = urlList;
        }

        public void setUri(String uri) {
            this.uri = uri;
        }

        public void setUrlKey(String urlKey) {
            this.urlKey = urlKey;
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
        Settings.MY_PROFILE_NAMES.save("");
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

    @Test public void aKeptPictureShowsInTheTopBarOfAChatWhoseAccountBlockedYou() throws Exception {
        // TikTok puts its Account not found picture there and runs no avatar loader.
        Settings.LOCAL_OTHER_PROFILES.save(true);
        LocalOtherProfilesTest.AvatarComponent bar = new LocalOtherProfilesTest.AvatarComponent(activity);
        LocalOtherProfiles.onBlockedChatAvatar(bar, new ChatUser(NASA));
        assertNull("nothing kept yet", bar.getForeground());

        keepAvatar();
        LocalOtherProfiles.onBlockedChatAvatar(bar, new ChatUser(NASA));
        assertTrue(overlayOn(bar).round);

        // The bar reused for someone else, or for your own account, shows TikTok's.
        LocalOtherProfiles.onBlockedChatAvatar(bar, new ChatUser("1234"));
        assertNull(bar.getForeground());
        LocalOtherProfiles.onBlockedChatAvatar(bar, new ChatUser(NASA));
        overlayOn(bar);
        LocalOtherProfiles.onBlockedChatAvatar(bar, new ChatUser("me"));
        assertNull(bar.getForeground());

        // Pause Hushfeed and the switch off show TikTok's.
        LocalOtherProfiles.onBlockedChatAvatar(bar, new ChatUser(NASA));
        overlayOn(bar);
        PausedProcess.set(true);
        LocalOtherProfiles.onBlockedChatAvatar(bar, new ChatUser(NASA));
        assertNull(bar.getForeground());
        PausedProcess.set(false);
        Settings.LOCAL_OTHER_PROFILES.save(false);
        LocalOtherProfiles.onBlockedChatAvatar(bar, new ChatUser(NASA));
        assertNull(bar.getForeground());

        // No view, or no account, is left alone.
        Settings.LOCAL_OTHER_PROFILES.save(true);
        LocalOtherProfiles.onBlockedChatAvatar(null, new ChatUser(NASA));
        LocalOtherProfiles.onBlockedChatAvatar("not a view", new ChatUser(NASA));
        LocalOtherProfiles.onBlockedChatAvatar(bar, null);
        assertNull(bar.getForeground());
        assertTrue(String.join(" ", HookStatus.report()).contains(LocalOtherProfiles.FAMILY + ": "));
    }

    // ---- the names ----

    @Test public void namesAreKeptTidyAndAnEmptyFieldMeansTikToks() {
        assertEquals("nasax", LocalOtherProfiles.cleanName(Name.USERNAME, " @ nasa x "));
        assertEquals("nasa", LocalOtherProfiles.cleanName(Name.USERNAME, "@@nasa"));
        assertEquals("Space Agency", LocalOtherProfiles.cleanName(Name.NAME, "  Space \n\t Agency  "));
        assertEquals("", LocalOtherProfiles.cleanName(Name.NAME, " \n "));
        String rocket = new String(Character.toChars(0x1F680));
        StringBuilder many = new StringBuilder();
        for (int count = 0; count < LocalOtherProfiles.NAME_LENGTH + 6; count++) many.append(rocket);
        String cut = LocalOtherProfiles.cleanName(Name.NAME, many.toString());
        assertEquals(LocalOtherProfiles.NAME_LENGTH, cut.codePointCount(0, cut.length()));

        Settings.LOCAL_OTHER_PROFILES.save(true);
        assertEquals(SaveResult.SAVED, LocalOtherProfiles.saveProfile(NASA, fields(""), names("Space Agency", "@space")));
        assertEquals("Space Agency", LocalOtherProfiles.name(NASA, Name.NAME));
        assertEquals("space", LocalOtherProfiles.name(NASA, Name.USERNAME));
        assertEquals("space", LocalOtherProfiles.nameValue(NASA, Name.USERNAME));
        assertTrue(Settings.LOCAL_OTHER_PROFILE_VALUES.get(), Settings.LOCAL_OTHER_PROFILE_VALUES.get().contains("\"username\":\"space\""));

        // Counts saved on their own keep the names.
        assertEquals(SaveResult.SAVED, LocalOtherProfiles.save(NASA, fields("1200")));
        assertEquals("Space Agency", LocalOtherProfiles.name(NASA, Name.NAME));
        assertEquals(1200, LocalOtherProfiles.count(NASA, Metric.FOLLOWERS).intValue());

        // An emptied field is TikTok's again; the other stays.
        assertEquals(SaveResult.SAVED, LocalOtherProfiles.saveProfile(NASA, fields("1200"), names("  ", "space")));
        assertNull(LocalOtherProfiles.name(NASA, Name.NAME));
        assertEquals("space", LocalOtherProfiles.name(NASA, Name.USERNAME));

        // Your own account takes none.
        assertEquals(SaveResult.ACCOUNT_CHANGED, LocalOtherProfiles.saveProfile("me", fields(""), names("Me", "me")));

        // The switch off, or Hushfeed paused, shows TikTok's; the editor still has them.
        Settings.LOCAL_OTHER_PROFILES.save(false);
        assertNull(LocalOtherProfiles.name(NASA, Name.USERNAME));
        assertEquals("space", LocalOtherProfiles.nameValue(NASA, Name.USERNAME));
        Settings.LOCAL_OTHER_PROFILES.save(true);
        PausedProcess.set(true);
        assertNull(LocalOtherProfiles.name(NASA, Name.USERNAME));
        PausedProcess.set(false);

        // A damaged entry reads as TikTok's.
        Settings.LOCAL_OTHER_PROFILE_VALUES.save("{\"schema\":1,\"profiles\":{\"" + NASA + "\":{\"name\":5}}}");
        assertNull(LocalOtherProfiles.name(NASA, Name.NAME));
        assertEquals("", LocalOtherProfiles.nameValue(NASA, Name.NAME));

        // Use TikTok's forgets them.
        Settings.LOCAL_OTHER_PROFILE_VALUES.save("");
        assertEquals(SaveResult.SAVED, LocalOtherProfiles.saveProfile(NASA, fields(""), names("Space Agency", "space")));
        assertTrue(LocalOtherProfiles.reset(context, NASA));
        assertNull(LocalOtherProfiles.name(NASA, Name.NAME));
        assertNull(LocalOtherProfiles.name(NASA, Name.USERNAME));
        assertEquals("", Settings.LOCAL_OTHER_PROFILE_VALUES.get());
    }

    /**
     * #599 on 48.0.4: someone else's big header name and top bar name come from their own binds,
     * handed the describe text, the nickname or nothing. The kept name shows there and a saved or
     * cleared one shows at once; other text, your own profile and the switch off stay TikTok's.
     */
    @Test public void someoneElsesHeaderBindShowsTheKeptNameAndFollowsASave() {
        FollowStatusTest.CommonInfo info = commonInfo(NASA);
        LinearLayout root = new LinearLayout(activity);
        TextView title = new TextView(activity);
        root.addView(title);
        assertEquals("the switch is off", "NASA", LocalOtherProfileNames.otherProfileName(root, info, "NASA"));
        assertTrue(String.join(" ", HookStatus.report()).contains(LocalOtherProfiles.FAMILY + ": "));

        Settings.LOCAL_OTHER_PROFILES.save(true);
        assertEquals("nothing kept yet", "NASA", LocalOtherProfileNames.otherProfileName(root, info, "NASA"));
        saveNames("Space Agency", "");
        String shown = LocalOtherProfileNames.otherProfileName(root, info, "NASA");
        assertEquals("Space Agency", shown);
        title.setText(shown + " " + BADGE);
        // A describe text that isn't the profile's name (a nickname TikTok rewrote), and no name at all, are left alone.
        assertEquals("Moon Base", LocalOtherProfileNames.otherProfileName(root, info, "Moon Base"));
        assertNull(LocalOtherProfileNames.otherProfileName(root, info, null));
        // The bind can come before the header has its view; the name still shows.
        assertEquals("Space Agency", LocalOtherProfileNames.otherProfileName(null, info, "NASA"));

        // A new name shows at once in the header that already shows the kept one.
        saveNames("Star Agency", "");
        idle();
        assertEquals("Star Agency " + BADGE, title.getText().toString());
        // Clearing it shows TikTok's.
        assertEquals(SaveResult.SAVED, LocalOtherProfiles.saveProfile(NASA, fields(""), names("", "")));
        idle();
        assertEquals("NASA " + BADGE, title.getText().toString());

        FollowStatusTest.CommonInfo self = commonInfo("me");
        self.userProfileInfo.nickname = "Me";
        assertEquals("your own profile", "Me", LocalOtherProfileNames.otherProfileName(new LinearLayout(activity), self, "Me"));
        assertEquals("no common info", "NASA", LocalOtherProfileNames.otherProfileName(root, null, "NASA"));
    }

    @Test public void theProfileShowsTheKeptNameAndUsernameAndClearingThemShowsTikToksAtOnce() {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        FollowStatusTest.CommonInfo info = commonInfo(NASA);
        TextView handle = new TextView(activity);
        assertEquals("nothing kept yet", "@nasa", LocalOtherProfileNames.profileUsername(handle, info, "@nasa"));

        saveNames("Space Agency", "space");
        assertEquals("space", LocalOtherProfileNames.profileUsername(new TextView(activity), info, "nasa"));
        handle.setText(LocalOtherProfileNames.profileUsername(handle, info, "@nasa"));
        assertEquals("@space", handle.getText().toString());
        // Anything else in that place is left alone.
        assertEquals("@someone", LocalOtherProfileNames.profileUsername(new TextView(activity), info, "@someone"));

        // The name at the top, with the badge TikTok draws after it.
        LinearLayout root = new LinearLayout(activity);
        TextView title = new TextView(activity);
        root.addView(title);
        String shown = LocalOtherProfileNames.profileName(root, info, "NASA");
        assertEquals("Space Agency", shown);
        SpannableStringBuilder withBadge = new SpannableStringBuilder(shown + " " + BADGE);
        withBadge.setSpan(new ForegroundColorSpan(Color.BLUE), shown.length() + 1, shown.length() + 2,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        title.setText(withBadge);
        // The renderer TikTok calls next, with the name it was handed, leaves it as it is.
        assertEquals("Space Agency", LocalOtherProfileNames.profileName(root, info, "Space Agency"));
        // So does the top bar of a profile with no name, which shows its @username.
        FollowStatusTest.CommonInfo unnamed = commonInfo(NASA);
        unnamed.userProfileInfo.nickname = null;
        assertEquals("Space Agency", LocalOtherProfileNames.profileName(new LinearLayout(activity), unnamed, "nasa"));

        // TikTok's own models keep the real ones, so what it sends from them does too.
        assertEquals("nasa", info.userProfileInfo.username);
        assertEquals("NASA", info.userProfileInfo.nickname);
        assertEquals(NASA, info.userProfileInfo.uid);

        // Clearing the name shows TikTok's at once, badge and all; the @username stays ours.
        assertEquals(SaveResult.SAVED, LocalOtherProfiles.saveProfile(NASA, fields(""), names("", "space")));
        idle();
        assertEquals("NASA " + BADGE, title.getText().toString());
        Spanned spans = (Spanned) title.getText();
        ForegroundColorSpan[] badges = spans.getSpans(0, spans.length(), ForegroundColorSpan.class);
        assertEquals(1, badges.length);
        assertEquals("NASA ".length(), spans.getSpanStart(badges[0]));
        assertEquals("@space", handle.getText().toString());
        // A new @username shows at once too, and clearing it brings back TikTok's.
        assertEquals(SaveResult.SAVED, LocalOtherProfiles.saveProfile(NASA, fields(""), names("", "stars")));
        idle();
        assertEquals("@stars", handle.getText().toString());
        assertEquals(SaveResult.SAVED, LocalOtherProfiles.saveProfile(NASA, fields(""), names("", "")));
        idle();
        assertEquals("@nasa", handle.getText().toString());

        // Pause Hushfeed and your own profile show TikTok's.
        saveNames("Space Agency", "space");
        PausedProcess.set(true);
        assertEquals("@nasa", LocalOtherProfileNames.profileUsername(new TextView(activity), info, "@nasa"));
        assertEquals("NASA", LocalOtherProfileNames.profileName(new LinearLayout(activity), info, "NASA"));
        PausedProcess.set(false);
        FollowStatusTest.CommonInfo self = commonInfo("me");
        self.userProfileInfo.username = "me_myself";
        self.userProfileInfo.nickname = "Me";
        assertEquals("@me_myself", LocalOtherProfileNames.profileUsername(new TextView(activity), self, "@me_myself"));
        assertEquals("Me", LocalOtherProfileNames.profileName(new LinearLayout(activity), self, "Me"));
        assertTrue(String.join(" ", HookStatus.report()).contains(LocalOtherProfiles.FAMILY + ": "));
    }

    /** The names picked for your own profile show in its header and top bar, for that account only (#814). */
    /** #814: TikTok draws "+ Add name" for an account that never set one, unless it counts as having one. */
    @Test public void anAccountWithoutANameShowsTheOnePickedForIt() {
        FollowStatusTest.CommonInfo self = commonInfo("me");
        self.userProfileInfo.username = "user123";
        self.userProfileInfo.nickname = "";
        assertFalse(LocalOtherProfileNames.hasMyName());
        assertEquals("", LocalOtherProfileNames.profileName(new LinearLayout(activity), self, ""));

        assertEquals(SaveResult.SAVED, LocalOtherProfiles.saveMyNames("me", names("", "@captain")));
        assertFalse("a username alone is no name", LocalOtherProfileNames.hasMyName());
        assertEquals(SaveResult.SAVED, LocalOtherProfiles.saveMyNames("me", names("Captain Me", "")));
        assertTrue(LocalOtherProfileNames.hasMyName());
        assertEquals("Captain Me", LocalOtherProfileNames.profileName(new LinearLayout(activity), self, ""));
        PausedProcess.set(true);
        assertFalse(LocalOtherProfileNames.hasMyName());
        PausedProcess.set(false);
        assertEquals(SaveResult.SAVED, LocalOtherProfiles.saveMyNames("me", names("", "")));
    }

    @Test public void yourOwnProfileShowsTheNamesYouPickedForItOnThisPhone() {
        FollowStatusTest.CommonInfo self = commonInfo("me");
        self.userProfileInfo.username = "me_myself";
        self.userProfileInfo.nickname = "Me";
        TextView handle = new TextView(activity);
        LinearLayout root = new LinearLayout(activity);
        TextView title = new TextView(activity);
        root.addView(title);
        handle.setText(LocalOtherProfileNames.profileUsername(handle, self, "@me_myself"));
        title.setText(LocalOtherProfileNames.profileName(root, self, "Me") + " " + BADGE);
        assertEquals("@me_myself", handle.getText().toString());
        assertEquals("Me " + BADGE, title.getText().toString());

        // No switch, and the open profile shows them right away.
        assertFalse(Settings.LOCAL_OTHER_PROFILES.get());
        assertEquals(SaveResult.SAVED, LocalOtherProfiles.saveMyNames("me", names(" Captain  Me ", "@cap tain")));
        idle();
        assertEquals("Captain Me " + BADGE, title.getText().toString());
        assertEquals("@captain", handle.getText().toString());
        assertEquals("@captain", LocalOtherProfileNames.profileUsername(new TextView(activity), self, "@me_myself"));
        assertEquals("Captain Me", LocalOtherProfileNames.profileName(new LinearLayout(activity), self, "Me"));
        assertEquals("TikTok's own keeps the real one", "Me", self.userProfileInfo.nickname);
        assertFalse("it stays on this phone", Settings.MY_PROFILE_NAMES.includeWithImportExport);

        // The older header has each as an item of its own.
        LinearLayout older = column();
        TextView name = text(older, "Me"), item = text(older, "@me_myself");
        FollowStatus.onHeaderText(name, self);
        FollowStatus.onHeaderText(item, self);
        idle();
        assertEquals("Captain Me", name.getText().toString());
        assertEquals("@captain", item.getText().toString());

        // Paused, and for another account that opens this profile, TikTok's show.
        PausedProcess.set(true);
        assertEquals("Me", LocalOtherProfileNames.profileName(new LinearLayout(activity), self, "Me"));
        PausedProcess.set(false);
        SignedInUser.idForTests = NASA;
        Settings.LOCAL_OTHER_PROFILES.save(true);
        assertEquals("Me", LocalOtherProfileNames.profileName(new LinearLayout(activity), self, "Me"));
        assertEquals(SaveResult.ACCOUNT_CHANGED, LocalOtherProfiles.saveMyNames("me", names("x", "y")));
        SignedInUser.idForTests = "me";

        assertEquals(SaveResult.SAVED, LocalOtherProfiles.saveMyNames("me", names("", "")));
        idle();
        assertEquals("", Settings.MY_PROFILE_NAMES.get());
        assertEquals("Me " + BADGE, title.getText().toString());
        assertEquals("@me_myself", handle.getText().toString());
        assertEquals("Me", name.getText().toString());
    }

    @Test public void theSettingsRowEditsYourOwnNamesAndPutsTikToksBack() {
        int[] restarts = {0};
        Runnable restart = () -> restarts[0]++;
        LocalOtherProfileNames.hasMyName();
        AlertDialog dialog = LocalOtherProfileEditor.editMine(activity, "My name on this phone", "About it", restart);
        idle();
        EditText name = dialog.getWindow().getDecorView().findViewWithTag("my_profile_name");
        EditText username = dialog.getWindow().getDecorView().findViewWithTag("my_profile_username");
        name.setText("Captain");
        username.setText("@cap");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        idle();
        assertEquals("Saved", ShadowToast.getTextOfLatestToast());
        assertFalse(dialog.isShowing());
        assertEquals("Captain", LocalOtherProfiles.name("me", Name.NAME));
        assertEquals("cap", LocalOtherProfiles.name("me", Name.USERNAME));
        assertEquals("the header drew + Add name, which stays until a restart", 1, restarts[0]);

        // A drawn name follows a new one right away.
        LocalOtherProfileNames.profileName(new LinearLayout(activity), commonInfo("me"), "Captain");
        dialog = LocalOtherProfileEditor.editMine(activity, "My name on this phone", "About it", restart);
        idle();
        name = dialog.getWindow().getDecorView().findViewWithTag("my_profile_name");
        assertEquals("Captain", name.getText().toString());
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        idle();
        assertEquals("Reset to TikTok's", ShadowToast.getTextOfLatestToast());
        assertNull(LocalOtherProfiles.name("me", Name.NAME));
        assertEquals(1, restarts[0]);

        SignedInUser.idForTests = "";
        assertNull(LocalOtherProfileEditor.editMine(activity, "My name on this phone", "About it", restart));
        assertEquals("Sign in to TikTok first", ShadowToast.getTextOfLatestToast());
    }

    @Test public void theOlderHeaderShowsThemAndKeepsItsLabels() {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        saveNames("Space Agency", "space");
        LinearLayout header = column();
        TextView name = text(header, "NASA");
        TextView handle = text(header, "@nasa");
        text(header, "Exploring the universe");
        FollowStatus.onHeaderText(name, commonInfo(NASA));
        FollowStatus.onHeaderText(handle, commonInfo(NASA));
        idle();
        assertEquals("Space Agency", name.getText().toString());
        assertEquals("@space", handle.getText().toString());
        TextView edit = labelIn(header, FollowStatus.EDIT_TAG);
        assertNotNull("the edit button still goes under the @username", edit);
        assertEquals(View.VISIBLE, edit.getVisibility());

        // A later bind that leaves the text alone keeps ours and its labels.
        FollowStatus.onHeaderText(handle, commonInfo(NASA));
        idle();
        assertEquals("@space", handle.getText().toString());
        assertSame(edit, labelIn(header, FollowStatus.EDIT_TAG));
        assertEquals(View.VISIBLE, edit.getVisibility());

        // Clearing both shows TikTok's at once.
        assertEquals(SaveResult.SAVED, LocalOtherProfiles.saveProfile(NASA, fields(""), names("", "")));
        idle();
        assertEquals("NASA", name.getText().toString());
        assertEquals("@nasa", handle.getText().toString());
    }

    @Test public void inboxRowsAndTheChatTitleShowTheKeptName() {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        TextView row = new TextView(activity);
        assertEquals("nothing kept yet", "NASA", LocalOtherProfileNames.inboxName(row, new InboxItem(NASA), "NASA"));

        saveNames("Space Agency", "space");
        row.setText(LocalOtherProfileNames.inboxName(row, new InboxItem(NASA), "NASA"));
        assertEquals("Space Agency", row.getText().toString());
        // A group's row has no account and keeps its name.
        assertEquals("Friends", LocalOtherProfileNames.inboxName(new TextView(activity), new Object(), "Friends"));

        TextView title = new TextView(activity);
        title.setText(LocalOtherProfileNames.chatTitle(title, new ChatUser(NASA), "NASA"));
        assertEquals("Space Agency", title.getText().toString());

        // The row reused for someone else shows theirs, and a later change of ours leaves it be.
        row.setText(LocalOtherProfileNames.inboxName(row, new InboxItem("1234"), "Bob"));
        assertEquals("Bob", row.getText().toString());
        assertEquals(SaveResult.SAVED, LocalOtherProfiles.saveProfile(NASA, fields(""), names("Stars", "")));
        idle();
        assertEquals("Bob", row.getText().toString());
        assertEquals("the open chat changes at once", "Stars", title.getText().toString());

        // Clearing it shows TikTok's at once.
        assertEquals(SaveResult.SAVED, LocalOtherProfiles.saveProfile(NASA, fields(""), names("", "")));
        idle();
        assertEquals("NASA", title.getText().toString());

        // Your own account, Pause Hushfeed and the switch off show TikTok's.
        saveNames("Stars", "");
        assertEquals("Me", LocalOtherProfileNames.chatTitle(new TextView(activity), new ChatUser("me"), "Me"));
        PausedProcess.set(true);
        assertEquals("NASA", LocalOtherProfileNames.chatTitle(new TextView(activity), new ChatUser(NASA), "NASA"));
        assertEquals("NASA", LocalOtherProfileNames.inboxName(new TextView(activity), new InboxItem(NASA), "NASA"));
        PausedProcess.set(false);
        Settings.LOCAL_OTHER_PROFILES.save(false);
        assertEquals("NASA", LocalOtherProfileNames.chatTitle(new TextView(activity), new ChatUser(NASA), "NASA"));
        Settings.LOCAL_OTHER_PROFILES.save(true);
        assertEquals("Stars", LocalOtherProfileNames.chatTitle(new TextView(activity), new ChatUser(NASA), "NASA"));
    }

    @Test public void aVideoSentInAChatShowsTheSharersKeptNameAndPicture() throws Exception {
        // The bar over it shows the sharer's picture and name, and its reply box says Message and that name.
        Settings.LOCAL_OTHER_PROFILES.save(true);
        com.ss.android.ugc.aweme.profile.model.User nasa = user(NASA);
        nasa.nickname = "NASA";
        PictureModel tiktoks = new PictureModel("https://p16.example.com/nasa.jpeg");
        assertEquals("nothing kept yet", "NASA", LocalOtherProfileNames.sharerName(nasa, "NASA"));
        assertSame(tiktoks, LocalOtherProfiles.sharerAvatar(nasa, "NASA", tiktoks));

        saveNames("Space Agency", "space");
        keepAvatar();
        assertEquals("Space Agency", LocalOtherProfileNames.sharerName(nasa, "NASA"));
        Object shown = LocalOtherProfiles.sharerAvatar(nasa, "NASA", tiktoks);
        assertTrue("a copy of TikTok's own kind of model: " + shown, shown instanceof PictureModel);
        PictureModel picture = (PictureModel) shown;
        String address = LocalOtherProfiles.pictureAddress(LocalOtherProfiles.file(context, NASA, Picture.AVATAR));
        assertEquals(java.util.Collections.singletonList(address), picture.urlList);
        assertEquals(address, picture.uri);
        assertEquals(address, picture.urlKey);
        assertEquals("file", android.net.Uri.parse(address).getScheme());
        assertEquals("TikTok's model keeps its address", "https://p16.example.com/nasa.jpeg", tiktoks.uri);
        assertEquals(java.util.Collections.singletonList("https://p16.example.com/nasa.jpeg"), tiktoks.urlList);
        assertEquals("and the sharer keeps the real name", "NASA", nasa.nickname);

        // A name that isn't the sharer's means the bar was handed someone else, so it's left alone.
        assertEquals("Bob", LocalOtherProfileNames.sharerName(nasa, "Bob"));
        assertSame(tiktoks, LocalOtherProfiles.sharerAvatar(nasa, "Bob", tiktoks));
        // Your own video and someone with nothing kept stay TikTok's.
        com.ss.android.ugc.aweme.profile.model.User me = user("me");
        me.nickname = "Me";
        assertEquals("Me", LocalOtherProfileNames.sharerName(me, "Me"));
        assertSame(tiktoks, LocalOtherProfiles.sharerAvatar(me, "Me", tiktoks));
        com.ss.android.ugc.aweme.profile.model.User bob = user("1234");
        bob.nickname = "Bob";
        assertEquals("Bob", LocalOtherProfileNames.sharerName(bob, "Bob"));
        assertSame(tiktoks, LocalOtherProfiles.sharerAvatar(bob, "Bob", tiktoks));
        // No sharer, no name or no picture, and a model with no setters, are handed back as they came.
        assertEquals("NASA", LocalOtherProfileNames.sharerName(null, "NASA"));
        assertNull(LocalOtherProfileNames.sharerName(nasa, null));
        assertSame(tiktoks, LocalOtherProfiles.sharerAvatar(null, "NASA", tiktoks));
        assertNull(LocalOtherProfiles.sharerAvatar(nasa, "NASA", null));
        Object odd = new Object();
        assertSame(odd, LocalOtherProfiles.sharerAvatar(nasa, "NASA", odd));

        // Pause Hushfeed and the switch off show TikTok's.
        PausedProcess.set(true);
        assertEquals("NASA", LocalOtherProfileNames.sharerName(nasa, "NASA"));
        assertSame(tiktoks, LocalOtherProfiles.sharerAvatar(nasa, "NASA", tiktoks));
        PausedProcess.set(false);
        Settings.LOCAL_OTHER_PROFILES.save(false);
        assertEquals("NASA", LocalOtherProfileNames.sharerName(nasa, "NASA"));
        assertSame(tiktoks, LocalOtherProfiles.sharerAvatar(nasa, "NASA", tiktoks));
        assertTrue(String.join(" ", HookStatus.report()).contains(LocalOtherProfiles.FAMILY + ": "));
    }

    @Test public void theEditorKeepsTheNameAndUsername() {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        AlertDialog dialog = openEditor();
        View decor = dialog.getWindow().getDecorView();
        assertNotNull(findText(decor, LocalOtherProfileEditor.SUMMARY));
        assertNotNull(findText(decor, "Display name"));
        assertNotNull(findText(decor, "Username"));
        EditText name = (EditText) decor.findViewWithTag("local_other_profile_name");
        EditText username = (EditText) decor.findViewWithTag("local_other_profile_username");
        assertNotNull(name);
        assertNotNull(username);
        assertEquals("", name.getText().toString());
        assertEquals("", username.getText().toString());

        name.setText("  Space   Agency ");
        username.setText("@space");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        idle();
        assertFalse(dialog.isShowing());
        assertEquals("Space Agency", LocalOtherProfiles.name(NASA, Name.NAME));
        assertEquals("space", LocalOtherProfiles.name(NASA, Name.USERNAME));
        assertNull("the counts stay TikTok's", LocalOtherProfiles.count(NASA, Metric.FOLLOWERS));

        AlertDialog again = openEditor();
        View shown = again.getWindow().getDecorView();
        assertEquals("Space Agency", ((EditText) shown.findViewWithTag("local_other_profile_name")).getText().toString());
        EditText kept = (EditText) shown.findViewWithTag("local_other_profile_username");
        assertEquals("space", kept.getText().toString());
        kept.setText("");
        again.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        idle();
        assertNull(LocalOtherProfiles.name(NASA, Name.USERNAME));
        assertEquals("Space Agency", LocalOtherProfiles.name(NASA, Name.NAME));

        AlertDialog last = openEditor();
        last.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        idle();
        assertFalse(last.isShowing());
        assertNull(LocalOtherProfiles.name(NASA, Name.NAME));
        assertEquals("", Settings.LOCAL_OTHER_PROFILE_VALUES.get());
    }

    // ---- helpers ----

    private void keepAvatar() throws Exception {
        LocalOtherProfiles.keep(context, NASA, LocalOtherProfiles.prepare(
                new ByteArrayInputStream(png(64, 64, Color.RED)), Picture.AVATAR));
        idle();
        assertTrue(LocalOtherProfiles.hasPicture(context, NASA, Picture.AVATAR));
    }

    private static void saveNames(String name, String username) {
        assertEquals(SaveResult.SAVED, LocalOtherProfiles.saveProfile(NASA, fields(""), names(name, username)));
        idle();
    }

    private static Map<Metric, String> fields(String followers) {
        EnumMap<Metric, String> fields = new EnumMap<>(Metric.class);
        fields.put(Metric.FOLLOWERS, followers);
        fields.put(Metric.FOLLOWING, "");
        fields.put(Metric.LIKES, "");
        return fields;
    }

    private static Map<Name, String> names(String name, String username) {
        EnumMap<Name, String> names = new EnumMap<>(Name.class);
        names.put(Name.NAME, name);
        names.put(Name.USERNAME, username);
        return names;
    }

    private AlertDialog openEditor() {
        LinearLayout header = column();
        TextView handle = text(header, "@nasa");
        FollowStatus.onHeaderText(handle, commonInfo(NASA));
        idle();
        TextView edit = labelIn(header, FollowStatus.EDIT_TAG);
        assertNotNull(edit);
        assertTrue(edit.performClick());
        idle();
        AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        assertNotNull(dialog);
        return dialog;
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

    @Test public void chatCardSubstitutesOnlyEditedCountsBeforeFormatting() {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        ChatUser user = new ChatUser(NASA);
        Map<Metric, String> kept = fields("1200");
        kept.put(Metric.FOLLOWING, "0");
        assertEquals(SaveResult.SAVED, LocalOtherProfiles.saveProfile(NASA, kept, names("Space Agency", "")));
        assertEquals(0, LocalOtherProfileNames.chatFollowing(user, 37));
        assertEquals(1200, LocalOtherProfileNames.chatFollowers(user, 16));
        assertEquals(16, LocalOtherProfileNames.chatFollowers(new ChatUser("1234"), 16));
        assertEquals(16, LocalOtherProfileNames.chatFollowers(null, 16));
        assertEquals("Space Agency", LocalOtherProfileNames.chatTitle(null, user, "NASA"));
        assertEquals(SaveResult.SAVED, LocalOtherProfiles.saveProfile(NASA, fields("6000"), names("", "")));
        assertEquals(37, LocalOtherProfileNames.chatFollowing(user, 37));
        assertEquals(6000, LocalOtherProfileNames.chatFollowers(user, 16));
        PausedProcess.set(true);
        assertEquals(16, LocalOtherProfileNames.chatFollowers(user, 16));
        PausedProcess.set(false);
        Settings.LOCAL_OTHER_PROFILES.save(false);
        assertEquals(16, LocalOtherProfileNames.chatFollowers(user, 16));
    }

    public static final class GreetingMessage {
        private final long sender;
        GreetingMessage(long sender) { this.sender = sender; }
        public long getSender() { return sender; }
    }

    @Test public void theOpenedGreetingShowsTheSavedNameOnlyForItsOwnSenderAndCard() {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        Object viewer = new Object();
        String card = new String("same contents");
        String other = new String("same contents");
        GreetingMessage message = new GreetingMessage(Long.parseLong(NASA));
        saveNames("Space Agency", "space");
        LocalOtherProfileNames.openGreeting(viewer, card, message);
        assertEquals("Space Agency", LocalOtherProfileNames.greetingSender(viewer, card, "NASA"));
        assertEquals("NASA", LocalOtherProfileNames.greetingSender(viewer, other, "NASA"));
        assertEquals("NASA", LocalOtherProfileNames.greetingSender(new Object(), card, "NASA"));
        assertEquals(Long.parseLong(NASA), message.getSender());
        saveNames("Stars", "");
        assertEquals("Stars", LocalOtherProfileNames.greetingSender(viewer, card, "NASA"));
        PausedProcess.set(true);
        assertEquals("NASA", LocalOtherProfileNames.greetingSender(viewer, card, "NASA"));
        PausedProcess.set(false);
        Settings.LOCAL_OTHER_PROFILES.save(false);
        assertEquals("NASA", LocalOtherProfileNames.greetingSender(viewer, card, "NASA"));
        Settings.LOCAL_OTHER_PROFILES.save(true);
        LocalOtherProfileNames.openGreeting(viewer, card, new GreetingMessage(1234));
        assertEquals("Bob", LocalOtherProfileNames.greetingSender(viewer, card, "Bob"));
        LocalOtherProfileNames.openGreeting(viewer, card, message);
        LocalOtherProfileNames.openGreeting(viewer, card, null);
        assertEquals("Bob", LocalOtherProfileNames.greetingSender(viewer, card, "Bob"));
    }

    @Test public void blockedChatUsesTheLocalNicknameBeforeFormattingTheNotice() {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        ChatUser user = new ChatUser(NASA);
        saveNames("Space Agency", "space");
        assertEquals("Space Agency", LocalOtherProfileNames.chatTitle(null, user, "NASA"));
        assertEquals("Bob", LocalOtherProfileNames.chatTitle(null, new ChatUser("1234"), "Bob"));
        assertEquals("NASA", LocalOtherProfileNames.chatTitle(null, null, "NASA"));
        assertEquals("Me", LocalOtherProfileNames.chatTitle(null, new ChatUser("me"), "Me"));
        assertEquals("Space Agency", LocalOtherProfileNames.chatTitle(null, user, null));
    }

    @Test public void reusingAConversationCardDoesNotCarryOverALocalName() {
        Settings.LOCAL_OTHER_PROFILES.save(true);
        TextView text = new TextView(activity);
        saveNames("Space Agency", "space");
        text.setText(LocalOtherProfileNames.chatTitle(text, new ChatUser(NASA), "User"));
        assertEquals("Space Agency", text.getText().toString());
        text.setText(LocalOtherProfileNames.chatTitle(text, new ChatUser("1234"), "Bob"));
        assertEquals(SaveResult.SAVED, LocalOtherProfiles.saveProfile(NASA, fields(""), names("Stars", "")));
        idle();
        assertEquals("Bob", text.getText().toString());
    }

}
