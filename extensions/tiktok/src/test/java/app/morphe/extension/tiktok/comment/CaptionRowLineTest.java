/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.PhotoModeImageInfo;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

/** The labels and See translation under the caption above comments (#784). */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class CaptionRowLineTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** A video with strips, and a language of its own. */
    public static final class Post extends Aweme {
        private final String id;
        private String desc = "Hola";
        final List<Object> anchors = new ArrayList<>();
        String language = "es";

        Post(String id) { this.id = id; }

        @Override public String getAid() { return id; }
        @Override public String getDesc() { return desc; }
        @Override public void setDesc(String desc) { this.desc = desc; }
        @Override public void setTextExtra(List spans) { }
        @Override public void setContentDesc(String lines) { }
        @Override public void setContentDescExtra(List spans) { }
        @Override public PhotoModeImageInfo getPhotoModeImageInfo() { return null; }
        @Override public Aweme clone() { return new Post(id); }
        public List<?> getAnchors() { return anchors; }
        public String getDescLanguage() { return language; }
    }

    public static final class Anchor {
        private final String key;
        private final String words;

        Anchor(String key, String words) {
            this.key = key;
            this.words = words;
        }

        public String getComponentKey() { return key; }
        public String getKeyword() { return words; }
    }

    /** What TikTok's list hands a cell. */
    public static final class Item {
        final Aweme aweme;

        Item(Aweme aweme) { this.aweme = aweme; }
        public Aweme getAweme() { return aweme; }
    }

    /** TikTok's states, by their own names. */
    enum State { INITIALIZED, ORIGINAL, TRANSLATING, TRANSLATED }

    /** The caption row above comments: a column with the caption in it, bound the way TikTok's is. */
    public static final class Row extends LinearLayout {
        final TextView caption;
        int binds;

        Row(Context context) {
            super(context);
            LinearLayout column = new LinearLayout(context);
            column.setOrientation(VERTICAL);
            caption = new TextView(context);
            caption.setTextColor(0xFF223344);
            column.addView(caption);
            addView(column);
        }

        public void a(Aweme aweme, Item params, String more) {
            CaptionRowLine.bound(this, aweme, params, more);
            Aweme shown = (Aweme) CaptionTranslation.captionAweme(aweme);
            caption.setText(shown.getDesc());
            binds++;
        }
    }

    private static final class Feed implements CaptionRowLine.Feed {
        State state = State.ORIGINAL;
        int translated;
        int restored;

        @Override public Object state(Object row) { return state; }
        @Override public void translate(Object row) { translated++; state = State.TRANSLATING; }
        @Override public void original(Object row) { restored++; state = State.ORIGINAL; }
    }

    private Feed feed;
    private CaptionTranslationTest.Tiktok tiktok;
    private Row row;

    @Before public void setUp() {
        reset();
        feed = new Feed();
        tiktok = new CaptionTranslationTest.Tiktok();
        CaptionRowLine.feed = feed;
        CaptionTranslation.source = tiktok;
        Settings.CAPTION_ABOVE_COMMENTS.save(true);
        Settings.CAPTION_ROW_LABELS.save(true);
        row = new Row(RuntimeEnvironment.getApplication());
    }

    @After public void tearDown() {
        reset();
    }

    private static void reset() {
        Settings.CAPTION_ABOVE_COMMENTS.resetToDefault();
        Settings.CAPTION_ROW_LABELS.resetToDefault();
        CaptionRowLine.resetForTests();
        CaptionTranslation.resetForTests();
    }

    private List<String> line() {
        View line = row.findViewWithTag(CaptionRowLine.TAG);
        if (line == null || line.getVisibility() != View.VISIBLE) return Collections.emptyList();
        List<String> words = new ArrayList<>();
        ViewGroup group = (ViewGroup) line;
        for (int i = 0; i < group.getChildCount(); i++) words.add(((TextView) group.getChildAt(i)).getText().toString());
        return words;
    }

    private View link() {
        ViewGroup line = row.findViewWithTag(CaptionRowLine.TAG);
        return line.getChildAt(line.getChildCount() - 1);
    }

    @Test public void theToolsAVideoWasMadeWithAreNamedUnderItsCaption() {
        Post post = new Post("tools");
        post.anchors.addAll(Arrays.asList(new Anchor("anchor_capcut", "CapCut"), new Anchor("anchor_poi", "Lisbon"),
                new Anchor("anchor_effect", "Green Screen"), new Anchor("anchor_template", " ")));
        row.a(post, new Item(post), "more");
        assertEquals("a place isn't a tool, and a strip with no words says nothing",
                Collections.singletonList("CapCut · Green Screen"), line());
        assertTrue("the line sits under the caption, in the same column",
                row.findViewWithTag(CaptionRowLine.TAG).getParent() == row.getChildAt(0));

        // The row is reused for a plain video, and then with the switch off.
        Post plain = new Post("plain");
        row.a(plain, new Item(plain), "more");
        assertEquals(Collections.emptyList(), line());
        row.a(post, new Item(post), "more");
        Settings.CAPTION_ROW_LABELS.save(false);
        row.a(post, new Item(post), "more");
        assertNull("off leaves nothing of ours behind", row.findViewWithTag(CaptionRowLine.TAG));
    }

    @Test public void seeTranslationIsTheFeedsOwnAndTheCaptionFollows() {
        Post post = new Post("translated");
        Object feedRow = new Object();
        CaptionRowLine.feedRow(feedRow, new Item(post));
        row.a(post, new Item(post), "more");
        assertEquals(Collections.singletonList("See translation"), line());

        link().performClick();
        assertEquals("the feed's own row was asked", 1, feed.translated);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        assertEquals("nothing to bind before TikTok has the text", 1, row.binds);

        feed.state = State.TRANSLATED;
        tiktok.translated = true;
        tiktok.plainText = "Hello";
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        assertEquals("Hello", row.caption.getText().toString());
        assertEquals("one more bind, no more looking", 2, row.binds);
        assertEquals(Collections.singletonList("Show original"), line());

        link().performClick();
        assertEquals(1, feed.restored);
        tiktok.translated = false;
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        assertEquals("Hola", row.caption.getText().toString());
        assertEquals(Collections.singletonList("See translation"), line());
    }

    @Test public void aCaptionNobodyWouldTranslateHasNoLink() {
        Post post = new Post("quiet");
        row.a(post, new Item(post), "more");
        assertEquals("no feed row holds this one, as with comments opened from the inbox", Collections.emptyList(), line());

        Object feedRow = new Object();
        CaptionRowLine.feedRow(feedRow, new Item(post));
        post.language = "en";
        row.a(post, new Item(post), "more");
        assertEquals("already in the reader's language", Collections.emptyList(), line());

        post.language = "es";
        feed.state = State.INITIALIZED;
        row.a(post, new Item(post), "more");
        assertEquals("TikTok offers nothing", Collections.emptyList(), line());

        feed.state = State.ORIGINAL;
        CaptionRowLine.feedRow(feedRow, new Item(new Post("another")));
        row.a(post, new Item(post), "more");
        assertEquals("the feed's row moved on to another video", Collections.emptyList(), line());
        CaptionRowLine.feedRow(feedRow, new Item(post));
        row.a(post, new Item(post), "more");
        assertNotNull(link());
        assertEquals(Collections.singletonList("See translation"), line());
    }

    @Test public void aTranslationForAPostTheRowHasLeftIsDropped() {
        Post post = new Post("left");
        Object feedRow = new Object();
        CaptionRowLine.feedRow(feedRow, new Item(post));
        row.a(post, new Item(post), "more");
        link().performClick();
        Post next = new Post("next");
        row.a(next, new Item(next), "more");
        tiktok.translated = true;
        tiktok.plainText = "Hello";
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        assertEquals("the row belongs to the next post now", 2, row.binds);
    }
}
