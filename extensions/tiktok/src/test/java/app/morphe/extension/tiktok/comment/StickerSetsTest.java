package app.morphe.extension.tiktok.comment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceGroup;
import android.preference.PreferenceScreen;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.CommentsPreferenceCategory;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * TikTok's own sticker sets in the sticker panel (#640): with the switch on the panel's sets lose
 * the ones nobody made and you didn't add, in the curated sets section and the sticker sets
 * section alike, and keep every set a person made, added or subscribed to. The fake sets carry
 * StickerSetInfo's field names, which Gson keeps.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class StickerSetsTest {
    private static final String TITLE = "Hide TikTok's sticker sets";
    /** StickerSetInfo's setKind for a curated set; every other kind goes to the sticker sets section. */
    private static final int CURATED = 1;

    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** StickerSetInfo's fields this reads, under the same names and types. */
    static final class FakeSet {
        Long setId;
        String name;
        Integer setKind;
        Boolean viewerHasAdded;
        Long authorUid;
        FakeCreator creatorUserInfo;
        String tierId;
        Integer stickerType;
        Integer setStatus;

        FakeSet(long id, Integer kind) {
            setId = id;
            name = "set " + id;
            setKind = kind;
        }
    }

    /** StickerSetCreatorInfo's uid. */
    static final class FakeCreator {
        Long uid;

        FakeCreator(Long uid) {
            this.uid = uid;
        }
    }

    /** A class with none of the fields, as a renamed model would be. */
    static final class Unrelated {
        int setKindRenamed = 1;
    }

    public static final class TestActivity extends PreferenceActivity {
        @Override public void onCreate(android.os.Bundle state) {
            setTheme(android.R.style.Theme_Material_NoActionBar);
            super.onCreate(state);
        }
    }

    @After public void restore() {
        PausedProcess.set(false);
        HookStatus.clear();
        StickerSets.resetForTests();
        Settings.HIDE_TIKTOK_STICKER_SETS.resetToDefault();
    }

    private static FakeSet tikToks(long id) {
        return new FakeSet(id, CURATED);
    }

    private static FakeSet madeBy(long id, long author) {
        FakeSet set = new FakeSet(id, CURATED);
        set.authorUid = author;
        return set;
    }

    @Test public void theSwitchStartsOffAndTheListIsTikToks() {
        assertFalse(Settings.HIDE_TIKTOK_STICKER_SETS.defaultValue);
        List<FakeSet> sets = Arrays.asList(tikToks(1), madeBy(2, 42));
        assertSame(sets, StickerSets.panelSets(sets));
    }

    @Test public void withTheSwitchOnTikToksOwnSetsAreLeftOutInOrder() {
        Settings.HIDE_TIKTOK_STICKER_SETS.save(true);
        FakeSet first = tikToks(1);
        FakeSet mine = madeBy(2, 42);
        FakeSet added = tikToks(3);
        added.viewerHasAdded = true;
        FakeSet second = tikToks(4);
        FakeSet someoneElses = tikToks(5);
        someoneElses.creatorUserInfo = new FakeCreator(7L);
        FakeSet subscription = tikToks(6);
        subscription.tierId = "tier";
        List<FakeSet> sets = Arrays.asList(first, mine, added, second, someoneElses, subscription);

        List<?> shown = StickerSets.panelSets(sets);

        assertEquals(Arrays.asList(mine, added, someoneElses, subscription), shown);
        assertEquals("TikTok's list is left as it was", 6, sets.size());
    }

    /**
     * TikTok 48.2.1 puts its own sets in the sticker sets section, not the curated one (the S22's
     * "Frog" and "The unbearable gang" on an account with no sets of its own), so a set nobody
     * made goes whatever its kind, and one a person made stays whatever its kind.
     */
    @Test public void setsOutsideTheCuratedSectionNobodyMadeAreTikToksToo() {
        Settings.HIDE_TIKTOK_STICKER_SETS.save(true);
        FakeSet noKind = new FakeSet(1, null);
        FakeSet unknownKind = new FakeSet(2, 0);
        FakeSet otherKind = new FakeSet(3, 2);
        FakeSet madeUnknown = new FakeSet(4, 0);
        madeUnknown.authorUid = 42L;
        FakeSet addedUnknown = new FakeSet(5, null);
        addedUnknown.viewerHasAdded = true;
        List<FakeSet> sets = Arrays.asList(noKind, unknownKind, otherKind, madeUnknown, addedUnknown);

        assertEquals(Arrays.asList(madeUnknown, addedUnknown), StickerSets.panelSets(sets));
    }

    @Test public void theHookReportsEvenAnEmptyList() {
        StickerSets.panelSets(Collections.emptyList());
        String report = String.join(" ", HookStatus.report());
        assertTrue("the panel was reached, so HOOK STATUS says so: " + report, report.contains("sticker sets"));
    }

    @Test public void aCreatorOrAuthorWithNoRealIdIsNobody() {
        Settings.HIDE_TIKTOK_STICKER_SETS.save(true);
        FakeSet zeroAuthor = madeBy(1, 0);
        FakeSet emptyCreator = tikToks(2);
        emptyCreator.creatorUserInfo = new FakeCreator(null);
        FakeSet addedFalse = tikToks(3);
        addedFalse.viewerHasAdded = false;
        FakeSet emptyTier = tikToks(4);
        emptyTier.tierId = "";
        assertTrue(StickerSets.panelSets(Arrays.asList(zeroAuthor, emptyCreator, addedFalse, emptyTier)).isEmpty());
    }

    @Test public void aSetItCanNotReadIsKept() {
        Settings.HIDE_TIKTOK_STICKER_SETS.save(true);
        Unrelated unrelated = new Unrelated();
        List<Object> sets = new ArrayList<>(Arrays.asList(unrelated, null, "text"));
        assertSame(sets, StickerSets.panelSets(sets));
        String report = String.join(" ", HookStatus.report());
        assertTrue(report, report.contains("setKind"));
    }

    @Test public void noListOrAnEmptyOneComesBackAsIs() {
        Settings.HIDE_TIKTOK_STICKER_SETS.save(true);
        assertNull(StickerSets.panelSets(null));
        List<Object> empty = Collections.emptyList();
        assertSame(empty, StickerSets.panelSets(empty));
    }

    @Test public void pausedTheSetsAreTikToks() {
        Settings.HIDE_TIKTOK_STICKER_SETS.save(true);
        PausedProcess.set(true);
        List<FakeSet> sets = Arrays.asList(tikToks(1), madeBy(2, 42));
        assertSame(sets, StickerSets.panelSets(sets));
    }

    @Test public void theHookReportsWhatItDid() {
        Settings.HIDE_TIKTOK_STICKER_SETS.save(true);
        StickerSets.panelSets(Arrays.asList(tikToks(1)));
        String report = String.join(" ", HookStatus.report());
        assertTrue(report, report.contains("sticker sets"));
    }

    @Test public void theRowShowsOnTheCommentsPageOnlyWhereThePanelWasHooked() {
        boolean hooked = SettingsStatus.hideTikTokStickerSetsEnabled;
        try (var controller = Robolectric.buildActivity(TestActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);

            SettingsStatus.hideTikTokStickerSetsEnabled = false;
            PreferenceScreen without = activity.getPreferenceManager().createPreferenceScreen(activity);
            new CommentsPreferenceCategory(activity, without);
            assertNull(byTitle(without, TITLE));

            SettingsStatus.hideTikTokStickerSetsEnabled = true;
            assertTrue("the page opens for this switch alone", CommentsPreferenceCategory.isAvailable());
            PreferenceScreen with = activity.getPreferenceManager().createPreferenceScreen(activity);
            new CommentsPreferenceCategory(activity, with);
            Preference row = byTitle(with, TITLE);
            assertNotNull(row);
            assertEquals(Settings.HIDE_TIKTOK_STICKER_SETS.key, row.getKey());
            String summary = row.getSummary().toString();
            assertFalse(summary, summary.indexOf((char) 0x2014) >= 0 || summary.indexOf((char) 0x2013) >= 0);
        } finally {
            SettingsStatus.hideTikTokStickerSetsEnabled = hooked;
        }
    }

    /** The one row with this title, or null when there's none. */
    private static Preference byTitle(PreferenceGroup group, String title) {
        List<Preference> found = new ArrayList<>();
        collect(group, title, found);
        assertTrue("rows titled " + title + ": " + found.size(), found.size() <= 1);
        return found.isEmpty() ? null : found.get(0);
    }

    private static void collect(PreferenceGroup group, String title, List<Preference> found) {
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            Preference child = group.getPreference(i);
            if (child.getTitle() != null && title.contentEquals(child.getTitle())) found.add(child);
            if (child instanceof PreferenceGroup) collect((PreferenceGroup) child, title, found);
        }
    }
}
