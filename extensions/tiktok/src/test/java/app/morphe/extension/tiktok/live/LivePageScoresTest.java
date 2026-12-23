/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import com.bytedance.android.live.base.model.user.User;
import com.bytedance.android.livesdk.model.message.Contributor;
import com.bytedance.android.livesdk.model.message.RoomUserSeqMessage;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * #552: what TikTok's server answers the LIVE sheets drawn as web pages, in the shapes 48.3.3's
 * Viewer rankings page and battle models read, and what the page gets of it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class LivePageScoresTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final long ROOM = 7571234567890123456L;
    private static final long ANNA = 7200000000000000011L;
    private static final long BEN = 7200000000000000012L;
    private static final String RANKING = "https://webcast.tiktokv.com/webcast/ranklist/online_audience/"
            + "?anchor_id=42&room_id=" + ROOM + "&source=0&rank_type=1";
    private static final String BATTLE = "https://webcast.tiktokv.com/webcast/battle/info/?battle_id=9";

    private Locale locale;
    private boolean controls;
    private boolean counts;

    @Before public void setUp() {
        locale = Locale.getDefault();
        Locale.setDefault(Locale.US);
        controls = SettingsStatus.liveControlsEnabled;
        counts = SettingsStatus.exactCountsEnabled;
        SettingsStatus.liveControlsEnabled = true;
        SettingsStatus.exactCountsEnabled = true;
        Settings.SHOW_EXACT_COUNTS.save(true);
        Settings.SHOW_EXACT_BATTLE_SCORES.save(true);
        LivePageScores.clearForTests();
        HookStatus.clear();
    }

    @After public void tearDown() {
        Locale.setDefault(locale);
        SettingsStatus.liveControlsEnabled = controls;
        SettingsStatus.exactCountsEnabled = counts;
        Settings.SHOW_EXACT_COUNTS.save(false);
        Settings.SHOW_EXACT_BATTLE_SCORES.save(false);
        LivePageScores.clearForTests();
        HookStatus.clear();
    }

    private static JSONObject row(long user, long score, String text) throws Exception {
        return new JSONObject().put("rank", 1).put("score", score).put("gap_description", text)
                .put("user", new JSONObject().put("id", user).put("id_str", String.valueOf(user)).put("nickname", "A"));
    }

    private static byte[] ranking(JSONObject... rows) throws Exception {
        JSONArray ranks = new JSONArray();
        for (JSONObject row : rows) ranks.put(row);
        return new JSONObject().put("status_code", 0).put("data", new JSONObject().put("ranks", ranks)
                .put("self_info", new JSONObject().put("score", 900).put("gap_description", "100+")))
                .toString().getBytes(StandardCharsets.UTF_8);
    }

    private static JSONObject read(byte[] body) throws Exception {
        return new JSONObject(new String(body, StandardCharsets.UTF_8));
    }

    private static String shown(byte[] body, int row) throws Exception {
        return read(body).getJSONObject("data").getJSONArray("ranks").getJSONObject(row).getString("gap_description");
    }

    @Test public void everyRankingRowShowsItsOwnWholeScore() throws Exception {
        byte[] page = LivePageScores.body(RANKING,
                ranking(row(ANNA, 1_211_980, "100+"), row(BEN, 1_448, "1.4K"), row(3, 12, "12")));
        assertEquals("1,211,980", shown(page, 0));
        assertEquals("1,448", shown(page, 1));
        assertEquals("a text that cut nothing stays", "12", shown(page, 2));
        // The rest of the answer is what the server sent, big IDs and the numbers themselves included.
        JSONObject first = read(page).getJSONObject("data").getJSONArray("ranks").getJSONObject(0);
        assertEquals(1_211_980, first.getLong("score"));
        assertEquals(ANNA, first.getJSONObject("user").getLong("id"));
        assertEquals("the line about your own place stays", "100+",
                read(page).getJSONObject("data").getJSONObject("self_info").getString("gap_description"));
        // The answer that arrived and the rows it changed.
        assertEquals("[LIVE page scores: 2 found, 0 missing]", HookStatus.report().toString());
    }

    @Test public void eitherSwitchIsEnoughForARankingRowAndNoneLeavesTheAnswerAlone() throws Exception {
        byte[] answer = ranking(row(ANNA, 1_211_980, "100+"));
        Settings.SHOW_EXACT_COUNTS.save(false);
        assertEquals("1,211,980", shown(LivePageScores.body(RANKING, answer), 0));
        Settings.SHOW_EXACT_COUNTS.save(true);
        Settings.SHOW_EXACT_BATTLE_SCORES.save(false);
        assertEquals("1,211,980", shown(LivePageScores.body(RANKING, answer), 0));
        Settings.SHOW_EXACT_COUNTS.save(false);
        assertSame("the same bytes with both off", answer, LivePageScores.body(RANKING, answer));
    }

    @Test public void aScoreTheServerCutComesFromTheSameRoomsHeader() throws Exception {
        LiveMentions.onMessage(new RoomUserSeqMessage(ROOM,
                new Contributor(new User(ANNA, "Anna"), 1_211_983), new Contributor(new User(BEN, "Ben"), 90)));
        byte[] answer = ranking(row(ANNA, 100, "100+"), row(BEN, 100, "100+"), row(3, 100, "100+"));
        byte[] page = LivePageScores.body(RANKING, answer);
        assertEquals("1,211,983", shown(page, 0));
        assertEquals("a header score under the text's own floor is another count", "100+", shown(page, 1));
        assertEquals("a viewer the header never had keeps TikTok's text", "100+", shown(page, 2));
        assertEquals("[LIVE page scores: 3 found, 0 missing]", HookStatus.report().toString());

        // The same viewer in another room, and in a list that counts something else.
        String elsewhere = RANKING.replace("room_id=" + ROOM, "room_id=7571234567890123999");
        assertSame(answer, LivePageScores.body(elsewhere, answer));
        assertSame(answer, LivePageScores.body(BATTLE + "&room_id=" + ROOM, answer));
        // The next room's header replaces the last one's.
        LiveMentions.onMessage(new RoomUserSeqMessage(ROOM + 1, new Contributor(new User(BEN, "Ben"), 5_000)));
        assertSame(answer, LivePageScores.body(RANKING, answer));
    }

    /** A row the way the prefetch worker hands it over: a map, with its numbers as doubles. */
    private static Map<String, Object> saved(long user, double score, String text) {
        Map<String, Object> person = new HashMap<>();
        person.put("id_str", String.valueOf(user));
        Map<String, Object> row = new HashMap<>();
        row.put("user", person);
        row.put("score", score);
        row.put("gap_description", text);
        return row;
    }

    @Test public void theListFetchedBeforeTheSheetOpensHasWholeScoresToo() {
        Map<String, Object> anna = saved(ANNA, 51d, "10+");
        Map<String, Object> ben = saved(BEN, 10d, "10+");
        Map<String, Object> cut = saved(3, 2_104d, "1K+");
        Map<String, Object> own = saved(4, 40d, "10+");
        List<Object> ranks = new ArrayList<>(Arrays.asList(anna, ben, cut));
        Map<String, Object> data = new HashMap<>();
        data.put("ranks", ranks);
        data.put("self_info", own);
        Map<String, Object> page = new HashMap<>();
        page.put("data", data);
        page.put("nothing", null);
        LivePageScores.prefetched(page);
        assertEquals("51", anna.get("gap_description"));
        assertEquals("a score TikTok cut too keeps its text", "10+", ben.get("gap_description"));
        assertEquals("2,104", cut.get("gap_description"));
        assertEquals("the row of whoever is watching stays", "10+", own.get("gap_description"));
        // The page is handed the same maps, lists and numbers it was before.
        assertSame(data, page.get("data"));
        assertSame(ranks, data.get("ranks"));
        assertSame(anna, ranks.get(0));
        assertEquals(51d, anna.get("score"));
        assertEquals("nothing else was added", 2, page.size());
    }

    @Test public void aBattlesListFetchedBeforehandLosesTheScoreRuleToo() {
        Map<String, Object> rule = new HashMap<>();
        rule.put("normal_control_applied", true);
        rule.put("team", 2d);
        Map<String, Object> page = new HashMap<>();
        page.put("armies", new ArrayList<>(Arrays.asList(rule)));
        LivePageScores.prefetched(page);
        assertEquals(false, rule.get("normal_control_applied"));
        assertEquals(2d, rule.get("team"));
    }

    @Test public void anotherPagesSavedDataAndSwitchesThatAreOffChangeNothing() {
        Map<String, Object> shop = new HashMap<>();
        shop.put("rows", new ArrayList<>(Arrays.asList(saved(ANNA, 1_448d, "1K+"))));
        Map<String, Object> before = new HashMap<>(shop);
        LivePageScores.prefetched(shop);
        assertEquals(before, shop);
        assertEquals("1K+", ((Map<?, ?>) ((List<?>) shop.get("rows")).get(0)).get("gap_description"));
        LivePageScores.prefetched(null);

        Settings.SHOW_EXACT_COUNTS.save(false);
        Settings.SHOW_EXACT_BATTLE_SCORES.save(false);
        Map<String, Object> anna = saved(ANNA, 1_448d, "1K+");
        Map<String, Object> list = new HashMap<>();
        list.put("ranks", new ArrayList<>(Arrays.asList(anna)));
        LivePageScores.prefetched(list);
        assertEquals("1K+", anna.get("gap_description"));
    }

    /** The battle info answer's rule and rows, by BattleInfoResponse's own names. */
    private static JSONObject battle() throws Exception {
        return new JSONObject().put("data", new JSONObject()
                .put("armies", new JSONObject().put("42", new JSONObject().put("host_score", 1_350_112)
                        .put("user_armies", new JSONArray()
                                .put(new JSONObject().put("user_id", ANNA).put("score", 1_350_093).put("nickname", "Anna"))
                                .put(new JSONObject().put("user_id", BEN).put("score", 15).put("nickname", "Ben")))))
                .put("fuzzy_display_config_v2", new JSONObject().put("normal_control_applied", true)
                        .put("threshold", 1_000_000).put("origin_display_to_user_list", new JSONArray()))
                .put("fuzzy_display_config", new JSONObject().put("text", "1M+").put("threshold", 1_000_000)
                        .put("diff_text", "???").put("diff_threshold", 500)));
    }

    @Test public void aBattlesHighScoreRuleNeverReachesItsPage() throws Exception {
        JSONObject data = read(LivePageScores.body(BATTLE, battle().toString().getBytes(StandardCharsets.UTF_8)))
                .getJSONObject("data");
        assertFalse(data.getJSONObject("fuzzy_display_config_v2").getBoolean("normal_control_applied"));
        assertEquals("the rule's other parts stay", 1_000_000, data.getJSONObject("fuzzy_display_config_v2").getInt("threshold"));
        JSONObject older = data.getJSONObject("fuzzy_display_config");
        assertEquals("no score reaches the older rule's text", Integer.MAX_VALUE, older.getInt("threshold"));
        assertEquals("a power-up's own limit stays", 500, older.getInt("diff_threshold"));
        assertEquals("???", older.getString("diff_text"));
        assertEquals(1_350_093, data.getJSONObject("armies").getJSONObject("42").getJSONArray("user_armies")
                .getJSONObject(0).getLong("score"));
        assertEquals("[LIVE page scores: 2 found, 0 missing]", HookStatus.report().toString());
    }

    @Test public void theBattleRuleStaysWithOnlyExactCountsOn() throws Exception {
        Settings.SHOW_EXACT_BATTLE_SCORES.save(false);
        byte[] answer = battle().toString().getBytes(StandardCharsets.UTF_8);
        assertSame(answer, LivePageScores.body(BATTLE, answer));
    }

    @Test public void anAnswerTikTokMadeJsonOfIsChangedInPlace() throws Exception {
        JSONObject answer = battle();
        LivePageScores.json(BATTLE, answer);
        assertFalse(answer.getJSONObject("data").getJSONObject("fuzzy_display_config_v2").getBoolean("normal_control_applied"));
        LivePageScores.json(BATTLE, null);
        LivePageScores.json(null, answer);
    }

    @Test public void whatIsntAScoreAnswerGoesThroughAsItCame() throws Exception {
        for (String text : new String[] {"", "[1]", "{\"score\":", "{\"data\":{\"fans\":\"1M+\"}}",
                "{\"data\":{\"score\":12,\"fans\":\"1M+\",\"score_note\":\"Send 100+ more\"}}"}) {
            byte[] body = text.getBytes(StandardCharsets.UTF_8);
            assertSame(text, body, LivePageScores.body(RANKING, body));
        }
        byte[] protobuf = {8, 0, 18, 5, 's', 'c', 'o', 'r', 'e'};
        assertSame(protobuf, LivePageScores.body(RANKING, protobuf));
        assertNull(LivePageScores.body(RANKING, null));
        byte[] elsewhere = ranking(row(ANNA, 1_211_980, "100+"));
        assertSame(elsewhere, LivePageScores.body("https://example.com/rank", elsewhere));
        assertSame(elsewhere, LivePageScores.body(null, elsewhere));
    }

    @Test public void aCutTextStandsForTheNumbersAboveIt() {
        assertArrayEquals(new long[] {100, Long.MAX_VALUE}, LivePageScores.range("100+"));
        assertArrayEquals(new long[] {1_000_000, Long.MAX_VALUE}, LivePageScores.range("1M+"));
        assertArrayEquals(new long[] {1_100_000, 1_300_000}, LivePageScores.range("1.2M"));
        assertArrayEquals(new long[] {14_000, 16_000}, LivePageScores.range("15K"));
        assertNull("a whole number", LivePageScores.range("12"));
        assertNull(LivePageScores.range("1,448"));
        assertNull(LivePageScores.range("Send 5 more"));
    }
}
