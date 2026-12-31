/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import android.content.Context;
import android.util.TypedValue;
import android.graphics.Paint;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.LineHeightSpan;
import android.widget.TextView;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

/** TikTok's text view gives each line the height of its style, whatever size the text is (#732). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class TextLineHeightTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** A stand-in for TikTok's view, which reads its line height as each text goes in. */
    private static final class TuxText extends TextView {
        int line, texts;

        TuxText(Context context) {
            super(context);
        }

        @Override public void setText(CharSequence text, BufferType type) {
            line = TextLineHeight.of(this, 18);
            texts++;
            SpannableString lined = new SpannableString(text);
            for (Object old : lined.getSpans(0, lined.length(), Line.class)) lined.removeSpan(old);
            lined.setSpan(new Line(), 0, lined.length(), Spanned.SPAN_INCLUSIVE_EXCLUSIVE);
            super.setText(lined, type);
        }
    }

    /** What carries the height in a text. */
    private static final class Line implements LineHeightSpan {
        @Override public void chooseHeight(CharSequence text, int start, int end, int top, int height,
                Paint.FontMetricsInt metrics) { }
    }

    @After public void tearDown() {
        Settings.FEED_AUTHOR_TEXT_SIZE.resetToDefault();
        FeedTextSize.resetForTests();
    }

    private static TuxText text() {
        TuxText text = new TuxText(RuntimeEnvironment.getApplication());
        text.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13);
        text.setText("nasa");
        return text;
    }

    @Test public void theCreatorsNameKeepsItsWholeLineAtABiggerSize() {
        TuxText name = text(), other = text();
        assertEquals(18, name.line);
        Settings.FEED_AUTHOR_TEXT_SIZE.save(39);
        FeedTextSize.authorBound(name);
        assertEquals("the name that's up", 54, name.line);
        assertEquals("nasa", name.getText().toString());
        name.setText("The next creator");
        assertEquals(54, name.line);
        other.setText("a text no setting sizes");
        assertEquals(18, other.line);

        int before = name.texts;
        FeedTextSize.authorBound(name);
        assertEquals("nothing to redo", before, name.texts);

        Settings.FEED_AUTHOR_TEXT_SIZE.save(0);
        FeedTextSize.authorBound(name);
        assertEquals("TikTok's own size", 18, name.line);
    }

    @Test public void aSmallerSizeAndAStyleWithNoHeightStayTikToks() throws Exception {
        TuxText text = text();
        TextLineHeight.scale(text, 0.7f);
        assertEquals(18, text.line);
        TextLineHeight.scale(text, 2f);
        assertEquals(36, text.line);
        assertEquals("no fixed height", 0, TextLineHeight.of(text, 0));

        int[] elsewhere = new int[1];
        Thread worker = new Thread(() -> elsewhere[0] = TextLineHeight.of(text, 18));
        worker.start();
        worker.join();
        assertEquals("text laid out ahead of time", 18, elsewhere[0]);
        TextLineHeight.scale(text, 1f);
        assertEquals(18, text.line);

        TextView plain = new TextView(RuntimeEnvironment.getApplication());
        plain.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        plain.setText("a text with its font's own line");
        CharSequence before = plain.getText();
        TextLineHeight.scale(plain, 2f);
        assertSame("nothing to put in again", before, plain.getText());
    }
}
