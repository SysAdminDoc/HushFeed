package app.morphe.extension.tiktok.privacy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.Arrays;
import java.util.Collections;

import app.morphe.extension.tiktok.privacy.AccountListExport.AccountList;
import app.morphe.extension.tiktok.privacy.AccountListExport.BlockedPage;
import app.morphe.extension.tiktok.privacy.AccountListExport.Row;

import org.json.JSONException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Export your account lists (#863): each list's file is RFC 4180 CSV behind a header row, and the
 * block list is read page by page from the index each answer gives.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class AccountListExportTest {
    @Test
    public void filesQuoteCommasQuotesAndNewlinesBehindTheirHeader() {
        String likes = AccountListExport.csv(AccountList.LIKES, Arrays.asList(
                new Row("7300000000000000001", "maker.one", null, "Hi, \"you\"\nthere", 1_700_000_000L),
                // No creator named and no time: the link and date cells stay empty, and a caption
                // that reads like a formula is kept as text.
                new Row("7300000000000000002", null, null, "=cmd", 0L)));
        assertEquals("\uFEFFlink,video_id,author_username,posted_at,caption\r\n"
                + "https://www.tiktok.com/@maker.one/video/7300000000000000001,7300000000000000001,maker.one,"
                + "2023-11-14T22:13:20Z,\"Hi, \"\"you\"\"\nthere\"\r\n"
                + ",7300000000000000002,,,'=cmd\r\n", likes);

        String blocked = AccountListExport.csv(AccountList.BLOCKED, Collections.singletonList(
                new Row("6800000000000000001", "blocked.one", "Name, Jr", null, 0L)));
        assertEquals("\uFEFFusername,nickname,profile_url,user_id\r\n"
                + "blocked.one,\"Name, Jr\",https://www.tiktok.com/@blocked.one,6800000000000000001\r\n", blocked);

        assertEquals("\uFEFFcomment_id,posted_at,text\r\n",
                AccountListExport.csv(AccountList.COMMENTS, Collections.emptyList()));
        assertEquals("tiktok-reposts-me.two-20261230-2300.csv",
                AccountListExport.fileName(AccountList.REPOSTS, "Me.Two", "20261230-2300"));
    }

    @Test
    public void blockListPagesCarryTheNextIndexAndRefuseErrors() throws Exception {
        BlockedPage page = AccountListExport.parseBlocked("{\"status_code\":0,\"has_more\":1,\"index\":10,"
                + "\"block_list\":[{\"uid\":\"6800000000000000001\",\"unique_id\":\"blocked.one\",\"nickname\":\"One\"},"
                + "{\"uid\":\"0\",\"unique_id\":\"ghost\"},{\"unique_id\":\"no.id\"},"
                + "{\"uid\":\"6800000000000000002\",\"unique_id\":\"blocked.two\"}]}", 0);
        assertEquals(2, page.accounts.size());
        assertEquals("6800000000000000001", page.accounts.get(0).id);
        assertEquals("blocked.one", page.accounts.get(0).handle);
        assertEquals("One", page.accounts.get(0).nickname);
        assertEquals("blocked.two", page.accounts.get(1).handle);
        assertEquals(10, page.next);
        assertTrue(page.more);

        // An answer whose index doesn't move goes on past the accounts it gave.
        BlockedPage stuck = AccountListExport.parseBlocked("{\"has_more\":true,\"index\":10,"
                + "\"block_list\":[{\"uid\":\"6800000000000000003\"}]}", 10);
        assertEquals(11, stuck.next);

        BlockedPage end = AccountListExport.parseBlocked("{\"status_code\":0,\"has_more\":false,\"block_list\":null}", 20);
        assertTrue(end.accounts.isEmpty());
        assertFalse(end.more);

        for (String refused : new String[]{"{\"status_code\":8,\"block_list\":[]}", "{\"status_code\":0,\"has_more\":0}"}) {
            try {
                AccountListExport.parseBlocked(refused, 0);
                fail("read " + refused);
            } catch (JSONException expected) {
                // An error, or an answer without the list, is never an empty block list.
            }
        }
    }
}
