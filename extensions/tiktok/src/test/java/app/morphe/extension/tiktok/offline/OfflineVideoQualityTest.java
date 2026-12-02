package app.morphe.extension.tiktok.offline;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.Preference;
import android.preference.PreferenceGroup;
import android.preference.PreferenceScreen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.download.AdvancedDownloadsTest;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.DownloadsPreferenceCategory;
import com.ss.android.ugc.aweme.base.model.UrlModel;
import com.ss.android.ugc.aweme.feed.model.Aweme;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * Best quality for Offline videos (#563): TikTok's seven {@code takeLast(1)} trims go through the
 * extension, which saves the sharpest gear when the switch is on, plays the saved one on the
 * offline page, and is TikTok's own trim everywhere else.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class OfflineVideoQualityTest {
    private static final String TITLE = "Best quality for Offline videos";

    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** TikTok's BitRate as the offline row keeps it: a name, a bitrate and an address with its cache key. */
    public static final class Rendition {
        public final String gearName;
        public final int bitRate;
        public final Address playAddr;

        Rendition(String name, int rate) {
            gearName = name;
            bitRate = rate;
            playAddr = new Address("https://example.com/" + name, "key-" + name);
        }

        public String getUrlKey() { return playAddr.getUrlKey(); }

        @Override public String toString() { return gearName; }
    }

    public static final class Address extends UrlModel {
        private final String url;
        private final String key;

        Address(String url, String key) { this.url = url; this.key = key; }

        @Override public List<String> getUrlList() { return Collections.singletonList(url); }
        @Override public String getUrlKey() { return key; }
        @Override public long getSize() { return 1_000L; }

        /** What TikTok's model builder copies into an adaptive entry's file_hash. */
        public String getFileHash() { return "hash-" + key; }
    }

    /**
     * A video TikTok plays adaptively: {@code getBitRate} hands back nothing, the row keeps every
     * gear, and the server may have sent the adaptive model as a string, a map or neither.
     */
    public static final class DashVideo {
        public List<Object> bitRateList;
        public String dVideoModel;
        public Map<?, ?> dVideoModelV2;

        DashVideo(List<?> gears, String model, Map<?, ?> map) {
            bitRateList = new ArrayList<>(gears);
            dVideoModel = model;
            dVideoModelV2 = map;
        }

        public boolean hasDashBitrate() { return true; }
        public List<Object> getRawBitRate() { return bitRateList; }
        public void setVideoModelStr(String model) { dVideoModel = model; }
        public void setVideoModelMap(Map map) { dVideoModelV2 = map; }
    }

    private static String modelJson(List<Rendition> entries) {
        try {
            JSONArray list = new JSONArray();
            for (Rendition gear : entries) {
                list.put(new JSONObject().put("file_hash", gear.playAddr.getFileHash())
                        .put("bitrate", gear.bitRate).put("main_url", "aHR0cHM6Ly9leGFtcGxlLmNvbQ=="));
            }
            JSONObject dynamic = new JSONObject().put("dynamic_type", "segment_base")
                    .put("dynamic_video_list", list)
                    .put("dynamic_audio_list", new JSONArray().put(new JSONObject().put("file_hash", "audio")));
            return new JSONObject().put("video_id", "v1").put("dynamic_video", dynamic).toString();
        } catch (JSONException e) {
            throw new AssertionError(e);
        }
    }

    private static Map<String, Object> modelMap(List<Rendition> entries) {
        List<Object> list = new ArrayList<>();
        for (Rendition gear : entries) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("file_hash", gear.playAddr.getFileHash());
            entry.put("bitrate", gear.bitRate);
            list.add(entry);
        }
        Map<String, Object> dynamic = new LinkedHashMap<>();
        dynamic.put("dynamic_video_list", list);
        dynamic.put("dynamic_audio_list", Collections.singletonList(Collections.singletonMap("file_hash", "audio")));
        Map<String, Object> model = new LinkedHashMap<>();
        model.put("video_id", "v1");
        model.put("dynamic_video", dynamic);
        return model;
    }

    private static List<String> hashesIn(String model) throws JSONException {
        JSONArray list = new JSONObject(model).getJSONObject("dynamic_video").getJSONArray("dynamic_video_list");
        List<String> hashes = new ArrayList<>();
        for (int i = 0; i < list.length(); i++) hashes.add(list.getJSONObject(i).getString("file_hash"));
        return hashes;
    }

    private static List<Object> hashesIn(Map<?, ?> model) {
        List<Object> hashes = new ArrayList<>();
        for (Object entry : (List<?>) ((Map<?, ?>) model.get("dynamic_video")).get("dynamic_video_list")) {
            hashes.add(((Map<?, ?>) entry).get("file_hash"));
        }
        return hashes;
    }

    /** A video with every gear its row kept, which Playback quality leaves whole for exactly this. */
    public static final class Video {
        public final List<Object> bitRateList;

        Video(List<?> gears) { bitRateList = new ArrayList<>(gears); }

        public List<Object> getRawBitRate() { return bitRateList; }
    }

    private final Rendition sharp = new Rendition("1080p", 2_400_000);
    private final Rendition middle = new Rendition("720p", 1_200_000);
    private final Rendition light = new Rendition("540p", 600_000);
    /** TikTok's own order, lightest last, which is what its takeLast(1) saves. */
    private final List<Rendition> gears = Arrays.asList(sharp, middle, light);
    private final Video video = new Video(gears);

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        OfflineVideoQuality.resetForTests();
    }

    @After public void tearDown() {
        Settings.OFFLINE_BEST_QUALITY.resetToDefault();
        SettingsStatus.offlineBestQualityEnabled = false;
        OfflineVideoQuality.resetForTests();
    }

    private static Aweme aweme(String id) {
        return new Aweme() {
            @Override public String getAid() { return id; }
        };
    }

    private static void switchOn() {
        SettingsStatus.offlineBestQualityEnabled = true;
        Settings.OFFLINE_BEST_QUALITY.save(true);
    }

    private static SharedPreferences memory() {
        return RuntimeEnvironment.getApplication()
                .getSharedPreferences(OfflineVideoQuality.PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** Kotlin's takeLast, case by case, the way TikTok's build compiles it. */
    @Test public void takeLastIsKotlinsOwn() {
        List<String> three = Arrays.asList("a", "b", "c");
        IllegalArgumentException below = assertThrows(IllegalArgumentException.class,
                () -> OfflineVideoQuality.takeLast(-1, three));
        assertEquals("Requested element count -1 is less than zero.", below.getMessage());
        assertEquals(Collections.emptyList(), OfflineVideoQuality.takeLast(0, three));
        assertEquals(Collections.emptyList(), OfflineVideoQuality.takeLast(1, Collections.emptyList()));
        assertEquals(Collections.singletonList("c"), OfflineVideoQuality.takeLast(1, three));
        assertEquals(Arrays.asList("b", "c"), OfflineVideoQuality.takeLast(2, three));
        List<?> whole = OfflineVideoQuality.takeLast(3, three);
        assertEquals(three, whole);
        assertNotSame("a count past the size copies the list", three, whole);
        assertEquals(three, OfflineVideoQuality.takeLast(9, three));
        assertEquals(Collections.singletonList("a"), OfflineVideoQuality.takeLast(1, Collections.singletonList("a")));
    }

    /** With nothing to say, both hooks are TikTok's trim, the throw included, switch on or off. */
    @Test public void withNothingToSayBothHooksAreTikToksTrim() {
        Aweme unknown = aweme("never saved");
        for (boolean on : new boolean[]{false, true}) {
            SettingsStatus.offlineBestQualityEnabled = on;
            Settings.OFFLINE_BEST_QUALITY.save(on);
            for (int count = 0; count <= 4; count++) {
                List<?> tiktok = OfflineVideoQuality.takeLast(count, gears);
                assertEquals("page, count " + count, tiktok, OfflineVideoQuality.pageGears(count, gears, unknown, video));
                if (!on || count != 1) {
                    assertEquals("download, count " + count, tiktok,
                            OfflineVideoQuality.downloadGears(count, gears, unknown, video));
                }
            }
            assertThrows(IllegalArgumentException.class,
                    () -> OfflineVideoQuality.downloadGears(-1, gears, aweme("1"), video));
            assertThrows(IllegalArgumentException.class,
                    () -> OfflineVideoQuality.pageGears(-1, gears, aweme("1"), video));
        }
        assertTrue("a trim with nothing to say remembered something", memory().getAll().isEmpty());
    }

    @Test public void withTheSwitchOffTheDownloadKeepsTikToksPickAndRemembersNothing() {
        SettingsStatus.offlineBestQualityEnabled = true;
        assertEquals(Collections.singletonList(light), OfflineVideoQuality.downloadGears(1, gears, aweme("1"), video));
        assertNull(OfflineVideoQuality.remembered("1"));
        assertTrue(memory().getAll().isEmpty());
        assertEquals(Collections.singletonList(light), OfflineVideoQuality.pageGears(1, gears, aweme("1"), video));
    }

    @Test public void withTheSwitchOnTheDownloadSavesTheSharpestAndThePagePlaysIt() {
        switchOn();
        assertEquals(Collections.singletonList(sharp), OfflineVideoQuality.downloadGears(1, gears, aweme("1"), video));
        assertEquals("key-1080p", OfflineVideoQuality.remembered("1"));

        assertEquals("the page asked for a gear the download never saved",
                Collections.singletonList(sharp), OfflineVideoQuality.pageGears(1, gears, aweme("1"), video));
        assertEquals("a video saved before the switch went on lost TikTok's file",
                Collections.singletonList(light), OfflineVideoQuality.pageGears(1, gears, aweme("2"), video));

        Settings.OFFLINE_BEST_QUALITY.save(false);
        assertEquals("a video saved with the switch on stops playing once it is off",
                Collections.singletonList(sharp), OfflineVideoQuality.pageGears(1, gears, aweme("1"), video));
    }

    /** The page's list went through Playback quality, which can narrow it to a gear that wasn't saved. */
    @Test public void thePageFindsTheSavedGearAmongEveryGearTheRowKept() {
        switchOn();
        OfflineVideoQuality.downloadGears(1, gears, aweme("1"), video);
        List<?> played = OfflineVideoQuality.pageGears(1, Collections.singletonList(light), aweme("1"), video);
        assertEquals(1, played.size());
        assertSame(sharp, played.get(0));
    }

    /** The download picks among every gear too, so a lower Playback quality doesn't cap the saved file. */
    @Test public void theDownloadPicksAmongEveryGearTheVideoHas() {
        switchOn();
        List<Rendition> narrowed = Collections.singletonList(light);
        assertEquals(Collections.singletonList(sharp), OfflineVideoQuality.downloadGears(1, narrowed, aweme("1"), video));
    }

    @Test public void aSavedGearTheVideoNoLongerListsFallsBackToTikToksPick() {
        switchOn();
        OfflineVideoQuality.downloadGears(1, gears, aweme("1"), video);
        List<Rendition> others = Arrays.asList(middle, light);
        assertEquals(Collections.singletonList(light),
                OfflineVideoQuality.pageGears(1, others, aweme("1"), new Video(others)));
    }

    /** A video TikTok saves again with the switch off is TikTok's file again, and plays as TikTok's. */
    @Test public void aDownloadWithTheSwitchOffForgetsTheVideosSavedGear() {
        switchOn();
        OfflineVideoQuality.downloadGears(1, gears, aweme("1"), video);
        Settings.OFFLINE_BEST_QUALITY.save(false);
        assertEquals(Collections.singletonList(light), OfflineVideoQuality.downloadGears(1, gears, aweme("1"), video));
        assertNull(OfflineVideoQuality.remembered("1"));
        assertEquals(Collections.singletonList(light), OfflineVideoQuality.pageGears(1, gears, aweme("1"), video));
    }

    /** A switch saved on by a build whose patch found the trims does nothing on one where it didn't. */
    @Test public void theSwitchCountsOnlyWhereThePatchHookedTheTrims() {
        Settings.OFFLINE_BEST_QUALITY.save(true);
        SettingsStatus.offlineBestQualityEnabled = false;
        assertEquals(Collections.singletonList(light), OfflineVideoQuality.downloadGears(1, gears, aweme("1"), video));
        assertNull(OfflineVideoQuality.remembered("1"));
    }

    /** A video that isn't adaptive and hands TikTok an empty list has nothing to choose from. */
    @Test public void aVideoWithNoGearsIsLeftAlone() {
        switchOn();
        List<?> none = Collections.emptyList();
        assertEquals(none, OfflineVideoQuality.downloadGears(1, none, aweme("1"), video));
        assertNull(OfflineVideoQuality.remembered("1"));
        assertEquals(none, OfflineVideoQuality.pageGears(1, none, aweme("1"), video));
    }

    /**
     * An adaptive video's trims get an empty list, which 0.86.0 left alone, so its offline file
     * stayed blurry (#563). The sharpest gear is saved now, both model shapes are narrowed to its
     * entry with the audio left in, and the page plays it back from the row it reads again.
     */
    @Test public void anAdaptiveVideoSavesItsSharpestGearAndThePagePlaysIt() throws JSONException {
        switchOn();
        List<?> none = Collections.emptyList();
        DashVideo download = new DashVideo(gears, modelJson(gears), modelMap(gears));
        assertEquals(Collections.singletonList(sharp), OfflineVideoQuality.downloadGears(1, none, aweme("1"), download));
        assertEquals("key-1080p", OfflineVideoQuality.remembered("1"));
        assertEquals(Collections.singletonList("hash-key-1080p"), hashesIn(download.dVideoModel));
        assertEquals(Collections.singletonList("hash-key-1080p"), hashesIn(download.dVideoModelV2));
        assertEquals("audio", new JSONObject(download.dVideoModel).getJSONObject("dynamic_video")
                .getJSONArray("dynamic_audio_list").getJSONObject(0).getString("file_hash"));

        DashVideo page = new DashVideo(gears, modelJson(gears), null);
        assertEquals(Collections.singletonList(sharp), OfflineVideoQuality.pageGears(1, none, aweme("1"), page));
        assertEquals(Collections.singletonList("hash-key-1080p"), hashesIn(page.dVideoModel));
        assertNull(page.dVideoModelV2);
    }

    /** With no model sent, TikTok builds one from the trimmed raw list, which is the sharpest gear alone. */
    @Test public void anAdaptiveVideoWithNoModelYetKeepsTheSharpestGearToBuildItFrom() {
        switchOn();
        List<?> none = Collections.emptyList();
        DashVideo download = new DashVideo(gears, null, null);
        assertEquals(Collections.singletonList(sharp), OfflineVideoQuality.downloadGears(1, none, aweme("1"), download));
        assertNull(download.dVideoModel);
        assertNull(download.dVideoModelV2);
    }

    /** A model with no entry for the sharpest gear can't be narrowed to it, so the save is TikTok's. */
    @Test public void anAdaptiveModelWithoutTheSharpestGearIsLeftToTikTok() {
        switchOn();
        List<?> none = Collections.emptyList();
        String model = modelJson(Arrays.asList(middle, light));
        DashVideo download = new DashVideo(gears, model, modelMap(gears));
        Map<?, ?> map = download.dVideoModelV2;
        assertEquals(none, OfflineVideoQuality.downloadGears(1, none, aweme("1"), download));
        assertNull(OfflineVideoQuality.remembered("1"));
        assertEquals(model, download.dVideoModel);
        assertSame("the map was narrowed though the string couldn't be", map, download.dVideoModelV2);
    }

    @Test public void withTheSwitchOffAnAdaptiveVideoIsTikToksTrim() {
        SettingsStatus.offlineBestQualityEnabled = true;
        List<?> none = Collections.emptyList();
        String model = modelJson(gears);
        DashVideo download = new DashVideo(gears, model, null);
        assertEquals(none, OfflineVideoQuality.downloadGears(1, none, aweme("1"), download));
        assertNull(OfflineVideoQuality.remembered("1"));
        assertEquals(model, download.dVideoModel);
        assertEquals(none, OfflineVideoQuality.pageGears(1, none, aweme("1"), download));
        assertEquals(model, download.dVideoModel);
    }

    /** An entry without a file hash, as some server models send, is matched by its bitrate. */
    @Test public void aModelEntryWithoutAFileHashIsMatchedByItsBitrate() throws JSONException {
        JSONObject entry = new JSONObject().put("bitrate", 2_400_000);
        assertTrue(OfflineVideoQuality.isEntryFor(entry, sharp));
        assertFalse(OfflineVideoQuality.isEntryFor(entry, middle));
        assertFalse("a hash that differs lost to an equal bitrate", OfflineVideoQuality.isEntryFor(
                new JSONObject().put("bitrate", 2_400_000).put("file_hash", "other"), sharp));
    }

    /** A gear whose address has no url key is known by its name and bitrate, the same on both sides. */
    @Test public void aGearWithNoUrlKeyIsKnownByItsNameAndBitrate() {
        switchOn();
        var high = new AdvancedDownloadsTest.Gear("1080p", 2_000_000, "https://example.com/high");
        var low = new AdvancedDownloadsTest.Gear("540p", 500_000, "https://example.com/low");
        List<AdvancedDownloadsTest.Gear> keyless = Arrays.asList(high, low);
        Video plain = new Video(keyless);
        assertEquals("gear:1080p|2000000", OfflineVideoQuality.keyOf(high));
        assertEquals(Collections.singletonList(high), OfflineVideoQuality.downloadGears(1, keyless, aweme("1"), plain));
        assertEquals(Collections.singletonList(high), OfflineVideoQuality.pageGears(1, keyless, aweme("1"), plain));
        assertNull(OfflineVideoQuality.keyOf(null));
    }

    /**
     * Past the cap the oldest entries go, a tenth at a time, and never the one being saved even
     * when it is the oldest: an editor's remove beats its own put.
     */
    @Test public void theMemoryIsCappedAndDropsTheOldest() {
        int over = OfflineVideoQuality.MAX_REMEMBERED + 1;
        SharedPreferences.Editor fill = memory().edit();
        fill.putString("resaved", "1|old");
        for (int i = 1; i < over; i++) fill.putString("v" + i, (1_000 + i) + "|key" + i);
        fill.commit();
        OfflineVideoQuality.resetForTests();

        OfflineVideoQuality.remember("resaved", "new");
        int kept = OfflineVideoQuality.MAX_REMEMBERED - OfflineVideoQuality.MAX_REMEMBERED / 10;
        assertEquals(kept, memory().getAll().size());
        assertEquals("new", OfflineVideoQuality.remembered("resaved"));
        assertNull("the oldest entry outlived the prune", OfflineVideoQuality.remembered("v1"));
        assertNull(OfflineVideoQuality.remembered("v" + (over - kept)));
        assertEquals("key" + (over - 1), OfflineVideoQuality.remembered("v" + (over - 1)));
    }

    /** The row shows only where the patch hooked the trims, beside the other offline rows, and starts off. */
    @Test public void theRowShowsOnlyWhereTheTrimsWereHooked() {
        boolean offline = SettingsStatus.customOfflineVideosEnabled;
        try (var controller = Robolectric.buildActivity(OfflineWatchedDeleteTest.TestActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);
            SettingsStatus.customOfflineVideosEnabled = true;

            SettingsStatus.offlineBestQualityEnabled = false;
            PreferenceScreen without = activity.getPreferenceManager().createPreferenceScreen(activity);
            new DownloadsPreferenceCategory(activity, without);
            assertNotNull(find(without, "Offline videos limit"));
            assertNull("the row showed on a build where the trims weren't hooked", find(without, TITLE));

            SettingsStatus.offlineBestQualityEnabled = true;
            PreferenceScreen with = activity.getPreferenceManager().createPreferenceScreen(activity);
            new DownloadsPreferenceCategory(activity, with);
            Preference row = find(with, TITLE);
            assertNotNull(row);
            String summary = String.valueOf(row.getSummary());
            assertTrue("the summary doesn't say it takes more storage: " + summary, summary.contains("more storage"));
            assertFalse("the switch needs no restart: " + summary, summary.contains("Restart TikTok"));
            assertFalse("the switch starts on", Settings.OFFLINE_BEST_QUALITY.get());
        } finally {
            SettingsStatus.customOfflineVideosEnabled = offline;
        }
    }

    private static Preference find(PreferenceGroup group, String title) {
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            Preference preference = group.getPreference(i);
            if (preference.getTitle() != null && title.contentEquals(preference.getTitle())) return preference;
            if (preference instanceof PreferenceGroup) {
                Preference nested = find((PreferenceGroup) preference, title);
                if (nested != null) return nested;
            }
        }
        return null;
    }
}
