package app.morphe.extension.tiktok.feedfilter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Import creators to hide (#863): the names in a Hushfeed CSV, a plain list or TikTok's data
 * export, each once, and what joining them to the local list comes to under its limits.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class CreatorImportTest {
    @Test
    public void readsHushfeedCsvPlainListsAndTikToksBlockList() throws Exception {
        // Export your account lists' blocked file: a byte order mark, CRLF, and a nickname with a
        // comma, quotes and a line break inside its quotes.
        String csv = "\uFEFFusername,nickname,profile_url,user_id\r\n"
                + "blocked.one,\"Name, \"\"Jr\"\"\nsecond line\",https://www.tiktok.com/@blocked.one,6800000000000000001\r\n"
                + ",No handle,https://www.tiktok.com/@from.link,6800000000000000002\r\n"
                + ",,,6800000000000000003\r\n"
                + "Blocked.One,Again,,6800000000000000001\r\n";
        assertEquals(Arrays.asList("blocked.one", "from.link", "6800000000000000003"), names(csv));

        String plain = "# people to hide\n"
                + "@first\n"
                + "https://www.tiktok.com/@second?lang=en\n"
                + "third, @fourth\n"
                + "https://vm.tiktok.com/ZMabc123/\n"
                + "I liked @fifth a lot\n"
                + "not a name!\n"
                + "Username: sixth\n"
                + "@FIRST\n";
        assertEquals(Arrays.asList("first", "second", "third", "fourth", "fifth", "sixth"), names(plain));

        // Export followers and following's JSON file: the username, or the user ID without one.
        String followJson = "[\n  {\"username\": \"json.one\", \"nickname\": \"A, B\", \"profile_url\": "
                + "\"https://www.tiktok.com/@json.one\", \"user_id\": \"6800000000000000004\", \"sec_uid\": \"MS4\", "
                + "\"you_follow\": true, \"follows_you\": false},\n  {\"username\": \"\", \"user_id\": "
                + "\"6800000000000000005\", \"you_follow\": true}\n]\n";
        assertEquals(Arrays.asList("json.one", "6800000000000000005"), names(followJson));

        String export = "{\"Profile\":{\"Profile Info\":{\"ProfileMap\":{\"userName\":\"me\"}}},"
                + "\"App Settings\":{\"Settings\":{\"SettingsMap\":{}},\"Block List\":{\"BlockList\":["
                + "{\"Date\":\"2024-01-02 10:00:00\",\"UserName\":\"blocked.json\"},"
                + "{\"Date\":\"2024-01-03 10:00:00\",\"UserName\":\"second.json\"}]}}}";
        assertEquals(Arrays.asList("blocked.json", "second.json"), names(export));

        // Older exports name the group Block, and TikTok sends the file in a zip.
        ByteArrayOutputStream zipped = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(zipped)) {
            zip.putNextEntry(new ZipEntry("TikTok_Data/user_data_tiktok.json"));
            zip.write("{\"App Settings\":{\"Block\":{\"BlockList\":[{\"Date\":\"x\",\"UserName\":\"old.block\"}]}}}"
                    .getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        assertEquals(Collections.singletonList("old.block"),
                CreatorImport.read(new ByteArrayInputStream(zipped.toByteArray())).names);
        assertEquals(Collections.emptyList(), names("{\"App Settings\":{\"Block\":{\"BlockList\":null}}}"));
    }

    @Test
    public void mergeLeavesOutHiddenNamesAndStopsAtTheListLimit() {
        CreatorImport.Merge merge = CreatorImport.merge("Alpha, 123",
                new CreatorImport.Names(Arrays.asList("alpha", "beta", "gamma", "delta"), 0),
                name -> "gamma".equals(name));
        assertEquals("Alpha, 123, beta, delta", merge.value);
        assertEquals(2, merge.added);
        assertEquals(2, merge.already);
        assertEquals(0, merge.full);

        List<String> nearlyFull = new ArrayList<>();
        for (int index = 0; index < FeedRuleLimits.MAX_ENTRIES - 1; index++) nearlyFull.add("c" + index);
        String current = AdvancedFeedRules.joinCreatorEntries(nearlyFull);
        merge = CreatorImport.merge(current, new CreatorImport.Names(Arrays.asList("x", "y"), 3), name -> false);
        assertEquals(1, merge.added);
        assertEquals(4, merge.full);
        assertEquals(current + ", x", merge.value);
        assertNull(FeedRuleLimits.creatorProblem(merge.value));
    }

    private static List<String> names(String file) throws Exception {
        return CreatorImport.read(new ByteArrayInputStream(file.getBytes(StandardCharsets.UTF_8))).names;
    }
}
