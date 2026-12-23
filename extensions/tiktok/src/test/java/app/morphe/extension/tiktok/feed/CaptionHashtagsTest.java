package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.ClickableSpan;
import android.view.View;

import com.ss.android.ugc.aweme.model.TextExtraStruct;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Captions without their hashtags (#777): what goes, what stays, and where the links end up. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class CaptionHashtagsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @Before public void turnOn() {
        Settings.HIDE_CAPTION_HASHTAGS.save(true);
    }

    @After public void restore() {
        PausedProcess.set(false);
        Settings.HIDE_CAPTION_HASHTAGS.resetToDefault();
        HookStatus.clear();
    }

    private static void leaves(String caption, String rest) {
        assertEquals("from \"" + caption + "\"", rest, CaptionHashtags.captionText(caption).toString());
    }

    @Test public void theRestStaysWithoutAGap() {
        leaves("My cat #cat #fyp", "My cat");
        leaves("#fyp My cat", "My cat");
        leaves("My #cat sleeps", "My sleeps");
        leaves("My cat #cat, asleep", "My cat, asleep");
        leaves("My cat #cat.", "My cat.");
        leaves("My cat #cat#fyp#foryou", "My cat");
        leaves("My cat #cat, #fyp | #foryou", "My cat");
        leaves("My cat #cat/#fyp", "My cat");
        leaves("Mein Hund#dog", "Mein Hund");
        leaves("Paid (#ad) for this", "Paid for this");
        leaves("One #a two #b three #c", "One two three");
        leaves("My cat\u00A0#cat \u200B#fyp ", "My cat");
        leaves("私の猫 ＃猫 寝てる", "私の猫 寝てる");
        leaves("मेरी बिल्ली #हिन्दी", "मेरी बिल्ली");
    }

    @Test public void aLineOfHashtagsGoesWithItsLine() {
        leaves("My cat\n#cat #fyp", "My cat");
        leaves("My cat\n\n\n#cat\n#fyp\n", "My cat");
        leaves("#cat #fyp\nMy cat", "My cat");
        leaves("First\n#cat\nSecond", "First\nSecond");
        leaves("First\n\n#cat\n\nSecond", "First\n\nSecond");
        leaves("First #cat\nSecond", "First\nSecond");
        leaves("First\n#cat Second", "First\nSecond");
    }

    @Test public void onlyHashtagsLeaveNothing() {
        leaves("#cat #fyp #foryou", "");
        leaves("  #cat\n#fyp\n", "");
        leaves("#cat", "");
    }

    @Test public void whatIsNoHashtagStays() {
        for (String caption : new String[]{"", "My cat", "We're #1", "Room # 5", "C# is fun", "#", "# #",
                "https://example.com/page#top", "example.com/?a=#top", "Two\n\nparagraphs  apart "}) {
            assertSame(caption, CaptionHashtags.captionText(caption));
        }
    }

    @Test public void aLinkMakesAnyHashtagOne() {
        // "#1" and "#🔥" are hashtags when TikTok links them.
        SpannableString caption = new SpannableString("We won #1 today #\uD83D\uDD25");
        caption.setSpan(new Link(), 7, 9, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        caption.setSpan(new Link(), 16, 19, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        assertEquals("We won today", CaptionHashtags.captionText(caption).toString());
    }

    @Test public void theOtherLinksMoveWithTheirWords() {
        String text = "#one hi @anna #two and @ben #three";
        SpannableString caption = new SpannableString(text);
        Link anna = new Link();
        Link ben = new Link();
        for (String tag : new String[]{"#one", "#two", "#three"}) over(caption, new Link(), tag);
        over(caption, anna, "@anna");
        over(caption, ben, "@ben");

        Spanned rest = (Spanned) CaptionHashtags.captionText(caption);

        assertEquals("hi @anna and @ben", rest.toString());
        assertEquals("a hashtag's link stayed", 2, rest.getSpans(0, rest.length(), ClickableSpan.class).length);
        assertEquals("@anna", rest.subSequence(rest.getSpanStart(anna), rest.getSpanEnd(anna)).toString());
        assertEquals("@ben", rest.subSequence(rest.getSpanStart(ben), rest.getSpanEnd(ben)).toString());
        assertEquals("TikTok's own caption changed", text, caption.toString());
    }

    @Test public void aPhotoPostsLinksMoveWithTheirWords() {
        String text = "#one hi @anna #1 and @ben #three";
        TextExtraStruct anna = link(text, "@anna");
        TextExtraStruct ben = link(text, "@ben");
        List<?> links = Arrays.asList(link(text, "#one"), anna, link(text, "#1"), ben, link(text, "#three"));

        String rest = CaptionHashtags.photoText(text, links).toString();
        List<?> moved = CaptionHashtags.photoLinks(text, links);

        assertEquals("hi @anna and @ben", rest);
        assertEquals(2, moved.size());
        assertEquals("@anna", words(rest, moved.get(0)));
        assertEquals("@ben", words(rest, moved.get(1)));
        assertEquals("TikTok's own link moved", text.indexOf("@anna"), anna.start);
        assertEquals(text.indexOf("@ben") + 4, ben.end);
    }

    @Test public void withoutHashtagsAPhotoPostKeepsItsOwnList() {
        String text = "hi @anna";
        List<?> links = Collections.singletonList(link(text, "@anna"));
        assertSame(text, CaptionHashtags.photoText(text, links));
        assertSame(links, CaptionHashtags.photoLinks(text, links));
        assertNull(CaptionHashtags.photoText(null, links));
        assertSame(links, CaptionHashtags.photoLinks(null, links));
        assertNull(CaptionHashtags.photoLinks("#cat", null));
    }

    /** TikTok folds a long caption to a short text and puts "more" behind it. */
    @Test public void moreStaysWhenItHasMoreToShow() {
        CharSequence full = CaptionHashtags.captionText("A long story #a that goes on and on #b");
        assertEquals("A long story", CaptionHashtags.shortCaption(full, "A long story #a").toString());
        assertNull("nothing but hashtags was behind more",
                CaptionHashtags.shortCaption(CaptionHashtags.captionText("My cat #cat #fyp"), "My cat #cat"));
        assertNull(CaptionHashtags.shortCaption(CaptionHashtags.captionText("#cat #fyp"), "#cat"));
        assertNull(CaptionHashtags.shortCaption("text", null));
        assertEquals("#a", CaptionHashtags.shortCaption(null, "#a"));
    }

    @Test public void anEmptyCaptionTakesNoRoom() {
        assertTrue(CaptionHashtags.hidesCaption(lines(CaptionHashtags.captionText("#cat #fyp"))));
        assertFalse(CaptionHashtags.hidesCaption(lines("My cat")));
        assertFalse(CaptionHashtags.hidesCaption(null));
        Settings.HIDE_CAPTION_HASHTAGS.save(false);
        assertFalse("off, an empty caption is TikTok's to lay out", CaptionHashtags.hidesCaption(lines("")));
    }

    @Test public void offOrPausedTheCaptionIsTikToks() {
        String text = "My cat #cat";
        List<?> links = new ArrayList<>(Collections.singletonList(link(text, "#cat")));
        Settings.HIDE_CAPTION_HASHTAGS.save(false);
        assertUntouched(text, links);
        Settings.HIDE_CAPTION_HASHTAGS.save(true);
        PausedProcess.set(true);
        assertUntouched(text, links);
    }

    private static void assertUntouched(String text, List<?> links) {
        assertSame(text, CaptionHashtags.captionText(text));
        assertSame(text, CaptionHashtags.photoText(text, links));
        assertSame(links, CaptionHashtags.photoLinks(text, links));
        assertSame(text, CaptionHashtags.shortCaption("My cat #cat and more", text));
    }

    private static Layout lines(CharSequence text) {
        return StaticLayout.Builder.obtain(text, 0, text.length(), new TextPaint(), 400).build();
    }

    private static void over(SpannableString caption, Object span, String words) {
        int start = caption.toString().indexOf(words);
        caption.setSpan(span, start, start + words.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static TextExtraStruct link(String text, String words) {
        TextExtraStruct link = new TextExtraStruct();
        link.start = text.indexOf(words);
        link.end = link.start + words.length();
        return link;
    }

    private static String words(String text, Object link) {
        return text.substring(((TextExtraStruct) link).start, ((TextExtraStruct) link).end);
    }

    private static final class Link extends ClickableSpan {
        @Override public void onClick(View view) {
        }
    }
}
