/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.inbox.VideoLikes;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/** Who liked a video (#879), from a page of notifications to the line above the creator's name. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LikedByLineTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final int NAME = 901, POST_TIME = 902;
    private static final int REPOST_LIKE = 20119, LIKE = 41;

    public static final class User {
        public final String uid, nickname, uniqueId;
        User(String uid, String nickname, String uniqueId) {
            this.uid = uid;
            this.nickname = nickname;
            this.uniqueId = uniqueId;
        }
    }
    public static final class Title { public List<Object> fromUsers; public int mergeCount; }
    public static final class Ui { public final Title titleTemplate = new Title(); }
    public static final class Aweme {
        private final String aid;
        Aweme(String aid) { this.aid = aid; }
        public String getAid() { return aid; }
    }
    public static final class Extra { public Aweme aweme; public Object comment; }
    public static final class Template {
        public final Extra extraData = new Extra();
        public final Ui uiTemplate = new Ui();
        public String schemaUrl;
    }
    public static final class Notice {
        public int type;
        public String accountType;
        public long createTime;
        public final Template templateNotice = new Template();
    }
    public static final class Items { public List<Object> items = new ArrayList<>(); }
    public static final class Response { public List<Object> notices = new ArrayList<>(); }
    public static final class Params {
        private final Aweme aweme;
        Params(String aid) { aweme = new Aweme(aid); }
        public Aweme getAweme() { return aweme; }
    }
    public static final class Row {
        private final View view;
        Row(View view) { this.view = view; }
        public View getContainerView() { return view; }
    }

    private Context context;
    private LinearLayout column;
    private LinearLayout creator;
    private Row row;

    @Before public void start() {
        context = Utils.getContext();
        SettingsStatus.videoLikesEnabled = true;
        Settings.VIDEO_LIKES.save(true);
        SignedInUser.idForTests = "me";
        VideoLikes.clear(context);
        LikedByLine.setIds(NAME, POST_TIME);
        column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        creator = new LinearLayout(context);
        for (int id : new int[]{NAME, POST_TIME}) {
            TextView text = new TextView(context);
            text.setId(id);
            creator.addView(text);
        }
        column.addView(creator);
        row = new Row(creator);
    }

    @After public void finish() {
        VideoLikes.clear(context);
        LikedByLine.setIds(0, 0);
        SignedInUser.idForTests = null;
        Settings.VIDEO_LIKES.save(false);
        SettingsStatus.videoLikesEnabled = false;
    }

    private static Notice notice(int type, String video, int count, long at, User... users) {
        Notice notice = new Notice();
        notice.type = type;
        notice.createTime = at;
        if (video != null) notice.templateNotice.extraData.aweme = new Aweme(video);
        notice.templateNotice.uiTemplate.titleTemplate.fromUsers = new ArrayList<>(Arrays.asList(users));
        notice.templateNotice.uiTemplate.titleTemplate.mergeCount = count;
        return notice;
    }

    private static void page(Notice... notices) {
        Items items = new Items();
        items.items.addAll(Arrays.asList(notices));
        Response response = new Response();
        response.notices.add(items);
        VideoLikes.onPage(null, response, null);
        ShadowLooper.idleMainLooper();
    }

    /** The line above the creator's row, or null when none shows. */
    private String line() {
        View above = column.getChildAt(0);
        assertSame(creator, column.getChildAt(column.getChildCount() - 1));
        return above == creator || above.getVisibility() != View.VISIBLE ? null
                : ((TextView) above).getText().toString().replaceAll("[\\u200e\\u200f\\u202a-\\u202c]", "");
    }

    @Test public void namesFromNotificationsShowOnTheirVideoAndStay() {
        LikedByLine.onRowBound(row, new Params("v1"));
        assertNull(line());

        // The video comes with the notice or only as its link, and a liked comment isn't a liked video.
        Notice linked = notice(0, null, 1, 30, new User("u3", "Cleo", "cleo"));
        linked.accountType = "social_upvote_digg_ui";
        linked.templateNotice.schemaUrl = "aweme://aweme/detail/2002?refer=x";
        Notice comment = notice(LIKE, "v1", 1, 99, new User("u9", "Zoe", "zoe"));
        comment.templateNotice.extraData.comment = new Object();
        page(notice(REPOST_LIKE, "v1", 1, 10, new User("u1", "Anna", "anna")), linked, comment,
                notice(33, "v1", 1, 98, new User("u8", "Yan", "yan")));
        assertEquals("Liked by Anna", line());

        // A later notice counts more people than it names. Anna is in it again, and only once here.
        page(notice(LIKE, "v1", 5, 20, new User("u2", "Ben", "ben"), new User("u1", "Anna", "anna")));
        assertEquals("Liked by Ben, Anna and 3 more", line());

        // The same row for the next video shows that one's, and nothing on a video nobody liked.
        LikedByLine.onRowBound(row, new Params("2002"));
        assertEquals("Liked by Cleo", line());
        LikedByLine.onRowBound(row, new Params("v3"));
        assertNull(line());
        assertEquals(2, column.getChildCount());
    }

    @Test public void anotherAccountTheSwitchAndClearTakeTheLineAway() {
        page(notice(LIKE, "v1", 2, 20, new User("u2", "Ben", "ben"), new User("u1", "Anna", "anna")));
        LikedByLine.onRowBound(row, new Params("v1"));
        assertEquals("Liked by Ben and Anna", line());

        SignedInUser.idForTests = "other";
        LikedByLine.onRowBound(row, new Params("v1"));
        assertNull(line());

        SignedInUser.idForTests = "me";
        Settings.VIDEO_LIKES.save(false);
        LikedByLine.onRowBound(row, new Params("v1"));
        assertNull(line());

        Settings.VIDEO_LIKES.save(true);
        LikedByLine.onRowBound(row, new Params("v1"));
        assertEquals("Liked by Ben and Anna", line());
        VideoLikes.clear(context);
        ShadowLooper.idleMainLooper();
        assertNull(line());
        assertTrue(VideoLikes.isEmpty(context));
    }
}
