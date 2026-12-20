/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.profile;

import static app.morphe.extension.tiktok.navigation.ProfileTabWatchHistory.WATCH_HISTORY_URI;
import static org.junit.Assert.*;

import com.ss.android.ugc.profile.platform.base.data.Action;
import com.ss.android.ugc.profile.platform.base.data.ProfileCommonInfo;
import com.ss.android.ugc.profile.platform.base.data.ProfileComponents;
import com.ss.android.ugc.profile.platform.base.data.ProfileUser;
import com.ss.android.ugc.profile.platform.base.data.UserProfileInfo;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.settings.Settings;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class ProfileHistoryShortcutsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private static final String SEARCH = WATCH_HISTORY_URI.replace("watch_history.html", "search_history.html");
    private static final String BASE = "advanced_feature_base_item";

    public static final class Node extends ProfileComponents {
        public JSONObject bizData;
    }

    private static Action open(String route) {
        Action action = new Action();
        action.type = "router";
        action.router = new Action.RouterInfo();
        action.router.url = route;
        return action;
    }

    private static Node chip(String kind, int id, String route) throws Exception {
        Node node = new Node();
        node.componentId = BASE;
        node.componentName = BASE + "_" + kind;
        node.actions = List.of(open(route));
        node.bizData = new JSONObject().put("feature_id", id)
                .put("describe", new JSONObject().put("text", kind).put("starling_key", kind))
                .put("icon", new JSONObject().put("icon_key", "Clock").put("icon_url", "discard"))
                .put("extra", "discard");
        return node;
    }

    /** Decodes the component the way the native model's field annotations specify. */
    public static final class Reader {
        static boolean switchAccount;

        public static Object read(String json, Class<?> model) throws Exception {
            if (switchAccount) SignedInUser.idForTests = "22";
            if (model != ProfileComponents.class) return null;
            JSONObject data = new JSONObject(json);
            Node node = new Node();
            node.componentName = data.getString("name");
            node.componentId = data.getString("component_id");
            node.bizData = data.getJSONObject("biz_data");
            JSONObject action = data.getJSONArray("actions").getJSONObject(0);
            if (!action.getString("type").equals("router")) return null;
            node.actions = List.of(open(action.getJSONObject("router").getString("url")));
            return node;
        }
    }

    private static Node row(ProfileComponents... pills) {
        Node row = new Node();
        row.componentName = "advanced_feature";
        row.components = new ArrayList<>(Arrays.asList(pills));
        return row;
    }

    private static Node convert(String uid, Node row) {
        ProfileUser user = new ProfileUser();
        user.common = new ProfileCommonInfo();
        user.common.userProfileInfo = new UserProfileInfo();
        user.common.userProfileInfo.uid = uid;
        user.headerComponents = row;
        ProfileShortcuts.onProfileData(user, Reader.class);
        return row;
    }

    @Before public void signIn() {
        SignedInUser.idForTests = "11";
        Reader.switchAccount = false;
    }

    @After public void reset() {
        SignedInUser.idForTests = null;
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(false);
        Settings.KEEP_PROFILE_SEARCH_HISTORY.save(false);
        Settings.PROFILE_SHORTCUT_PICKS.save("");
        Settings.HIDDEN_PROFILE_SHORTCUTS.save("");
        Settings.PROFILE_SHORTCUT_CATALOG.save("");
    }

    @Test public void keepsTheOriginalPageAndNativeIdentityOnlyAfterThatAccountSawIt() throws Exception {
        assertFalse(Settings.KEEP_PROFILE_WATCH_HISTORY.get());
        assertFalse(Settings.KEEP_PROFILE_SEARCH_HISTORY.get());
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(true);
        Node original = chip("watch_history", 10, WATCH_HISTORY_URI);
        convert("22", row(original));
        assertTrue(convert("11", row()).components.isEmpty());
        convert("11", row(original));
        SignedInUser.idForTests = "22";
        assertTrue(convert("22", row()).components.isEmpty());
        assertTrue(convert("11", row()).components.isEmpty());
        SignedInUser.idForTests = "11";
        assertTrue(convert(null, row()).components.isEmpty());
        Node missing = row();
        List<?> same = missing.components;
        convert("11", missing);
        convert("11", missing);
        assertSame(same, missing.components);
        assertEquals(1, same.size());
        Node kept = (Node) same.get(0);
        assertNotSame(original, kept);
        assertEquals(original.componentName, kept.componentName);
        assertEquals(BASE, kept.componentId);
        assertEquals(10, kept.bizData.getInt("feature_id"));
        assertEquals("Clock", kept.bizData.getJSONObject("icon").getString("icon_key"));
        assertFalse(kept.bizData.toString().contains("discard"));
        assertEquals(WATCH_HISTORY_URI, ((Action) kept.actions.get(0)).router.url);
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(false);
        assertTrue(convert("11", row()).components.isEmpty());
    }

    @Test public void independentlyRestoresAnObservedSearchPillAndHonorsBothHideLists() throws Exception {
        Settings.KEEP_PROFILE_SEARCH_HISTORY.save(true);
        Node search = chip("search_history", 11, SEARCH);
        search.componentName = BASE;
        convert("11", row(search, chip("watch_history", 10, WATCH_HISTORY_URI)));
        Settings.PROFILE_SHORTCUT_PICKS.save("feature 11");
        assertTrue(convert("11", row()).components.isEmpty());
        Settings.PROFILE_SHORTCUT_PICKS.save("");
        Settings.HIDDEN_PROFILE_SHORTCUTS.save("search history");
        assertTrue(convert("11", row()).components.isEmpty());
        Settings.HIDDEN_PROFILE_SHORTCUTS.save("order center");
        Node fixed = row();
        Node orders = chip("orders", 13, WATCH_HISTORY_URI);
        orders.componentName = "advanced_feature_order_center";
        fixed.components = List.of(orders);
        convert("11", fixed);
        assertEquals(1, fixed.components.size());
        assertEquals(SEARCH, ((Action) ((Node) fixed.components.get(0)).actions.get(0)).router.url);
        assertSame(search, convert("11", row(search)).components.get(0));
    }

    @Test public void rejectsOtherActionsAndUntrustedAddressesAndNeverRecreatesAWithdrawnAction() throws Exception {
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(true);
        Node other = chip("creator_studio", 1, WATCH_HISTORY_URI);
        Node mixed = chip("watch_history", 2, WATCH_HISTORY_URI);
        mixed.actions = List.of(open(WATCH_HISTORY_URI), open("other"));
        Node wrong = chip("watch_history", 3, WATCH_HISTORY_URI);
        ((Action) wrong.actions.get(0)).type = "sheet";
        for (Node bad : List.of(other, mixed, wrong,
                chip("watch_history", 4, WATCH_HISTORY_URI + "&redirect=elsewhere"),
                chip("watch_history", 5, WATCH_HISTORY_URI.replace("true", "false")),
                chip("watch_history", 6, WATCH_HISTORY_URI.replace("inapp.tiktokv.com", "example.org")))) {
            convert("11", row(bad));
            assertTrue(convert("11", row()).components.isEmpty());
        }
        Node good = chip("watch_history", 10, WATCH_HISTORY_URI);
        convert("11", row(good));
        assertEquals(1, convert("11", row()).components.size());
        good.actions = List.of();
        assertEquals(1, convert("11", row(good)).components.size());
        assertTrue(convert("11", row()).components.isEmpty());
    }

    @Test public void anAccountSwitchWhileDecodingDropsTheRestoration() throws Exception {
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(true);
        convert("11", row(chip("watch_history", 10, WATCH_HISTORY_URI)));
        Reader.switchAccount = true;
        assertTrue(convert("11", row()).components.isEmpty());
        assertEquals("22", SignedInUser.idForTests);
    }

    @Test public void reusedRowsCannotPromoteRestoredObjectsToNativeShortcuts() throws Exception {
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(true);
        convert("11", row(chip("watch_history", 10, WATCH_HISTORY_URI)));
        Node restored = convert("11", row());
        assertEquals(1, restored.components.size());
        Node reused = row((Node) restored.components.get(0));
        SignedInUser.idForTests = "22";
        assertTrue(convert("22", restored).components.isEmpty());
        assertTrue(convert("22", row()).components.isEmpty());
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(false);
        assertTrue(convert("33", reused).components.isEmpty());
    }

    @Test public void multipleRowsNeverDuplicateAPill() throws Exception {
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(true);
        Node first = row(chip("watch_history", 10, WATCH_HISTORY_URI));
        Node second = row();
        Node header = row(first, second);
        header.componentName = "header";
        convert("11", header);
        assertEquals(1, first.components.size());
        assertTrue(second.components.isEmpty());
    }

    @Test public void failingSecondReadCannotPublishAnOldAccountsFirstAction() throws Exception {
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(true);
        Settings.KEEP_PROFILE_SEARCH_HISTORY.save(true);
        convert("11", row(chip("watch_history", 10, WATCH_HISTORY_URI)));
        var prefs = app.morphe.extension.shared.Utils.getContext()
                .getSharedPreferences("hushfeed_history_shortcuts", 0);
        prefs.edit().putInt("11.search_history", 1).apply();
        Reader.switchAccount = true;
        try {
            assertTrue(convert("11", row()).components.isEmpty());
        } finally {
            prefs.edit().remove("11.search_history").apply();
        }
    }

    @Test public void aWithdrawalWhileDisabledStillExpiresTheOldAction() throws Exception {
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(true);
        Node watch = chip("watch_history", 10, WATCH_HISTORY_URI);
        convert("11", row(watch));
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(false);
        watch.actions = List.of();
        convert("11", row(watch));
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(true);
        assertTrue(convert("11", row()).components.isEmpty());
    }

    @Test public void aRenamedOrMixedActionSupersedesTheOldPillEvenWhenHidden() throws Exception {
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(true);
        Node alias = chip("watch_history", 20, WATCH_HISTORY_URI);
        alias.componentName = "advanced_feature_watch_history";
        alias.actions = List.of();
        Node mixed = chip("other", 21, WATCH_HISTORY_URI);
        mixed.componentName = BASE;
        mixed.actions = List.of(open(WATCH_HISTORY_URI), open("other"));
        for (Node next : List.of(alias, mixed)) {
            convert("11", row(chip("watch_history", 10, WATCH_HISTORY_URI)));
            assertEquals(1, convert("11", row(next)).components.size());
            assertTrue(convert("11", row()).components.isEmpty());
        }
    }

    @Test public void changingARestoredActionDoesNotBringBackItsPreviousRouter() throws Exception {
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(true);
        convert("11", row(chip("watch_history", 10, WATCH_HISTORY_URI)));
        Node shown = convert("11", row());
        ((Node) shown.components.get(0)).actions = List.of();
        assertTrue(convert("11", shown).components.isEmpty());
        assertTrue(convert("11", row()).components.isEmpty());
    }

    @Test public void replacementObservedWhileDisabledCannotBypassNewHidePick() throws Exception {
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(true);
        convert("11", row(chip("watch_history", 10, WATCH_HISTORY_URI)));
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(false);
        Node replacement = chip("watch_history", 20, WATCH_HISTORY_URI);
        replacement.componentName = BASE;
        convert("11", row(replacement));
        Settings.PROFILE_SHORTCUT_PICKS.save("feature 20");
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(true);
        assertTrue(convert("11", row()).components.isEmpty());
    }

    @Test public void genericHistoryItemWithAnotherIdSupersedesItsNamedPredecessor() throws Exception {
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(true);
        convert("11", row(chip("watch_history", 10, WATCH_HISTORY_URI)));
        Node replacement = chip("watch_history", 20, WATCH_HISTORY_URI);
        replacement.componentName = BASE;
        replacement.actions = List.of();
        assertEquals(1, convert("11", row(replacement)).components.size());
        assertTrue(convert("11", row()).components.isEmpty());
    }

    @Test public void nativeChipReusedAcrossProfilesDoesNotSeedAnotherAccount() throws Exception {
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(true);
        Node shared = convert("11", row(chip("watch_history", 10, WATCH_HISTORY_URI)));
        SignedInUser.idForTests = "22";
        convert("22", shared);
        assertTrue(convert("22", row()).components.isEmpty());
    }

    @Test public void enablingKeepAfterSwitchingAccountsCannotAdoptAnOldNativeObject() throws Exception {
        Node shared = convert("11", row(chip("watch_history", 10, WATCH_HISTORY_URI)));
        SignedInUser.idForTests = "22";
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(true);
        convert("22", shared);
        assertTrue(convert("22", row()).components.isEmpty());
    }

    @Test public void aRenamedNativeItemWithTheSameLabelReplacesTheOldAction() throws Exception {
        Settings.KEEP_PROFILE_WATCH_HISTORY.save(true);
        convert("11", row(chip("watch_history", 10, WATCH_HISTORY_URI)));
        Node replacement = chip("watch_history", 20, WATCH_HISTORY_URI + "&new=1");
        replacement.componentName = "advanced_feature_history";
        assertEquals(1, convert("11", row(replacement)).components.size());
        assertTrue(convert("11", row()).components.isEmpty());
    }
}
