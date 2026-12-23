/*
 * Copyright 2026 HushThreads contributors
 * https://github.com/SysAdminDoc/HushThreads
 *
 * Modified for Hushfeed (TikTok), 2026.
 */
package app.morphe.extension.tiktok.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Typeface;
import android.os.Looper;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristics;
import android.text.TextPaint;
import android.util.TypedValue;
import android.widget.Toast;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import app.morphe.extension.shared.ToastText;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;

/** A toast says all of its message on Android 12 and later, which cut a text toast after two lines. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ToastTextTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final String LONG_NAME = "Saved holiday_in_the_mountains_with_everyone_2026-12-22_1080p_final.mp4 to "
            + "Download/TikTok/Holidays. Tap it to watch.";

    private Context context;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
    }

    @Test public void aMessageThatFitsIsOneToast() {
        String fits = "Couldn't undo the clear. Try again.";
        assertEquals(Collections.singletonList(fits), ToastText.parts(context, fits));
    }

    /** The S22 cut a message like this after "setti", with the rest of it gone. */
    @Test public void aLongerMessageBreaksBetweenItsSentences() {
        assertEquals(Arrays.asList("Saving...", "To cancel, open Downloads in Hushfeed settings."),
                ToastText.parts(context, "Saving... To cancel, open Downloads in Hushfeed settings."));
    }

    /** Android 11 and older draw the whole toast, so nothing is split there. */
    @Test @Config(sdk = 30) public void anOlderPhoneGetsTheWholeMessageAtOnce() {
        assertEquals(Collections.singletonList(LONG_NAME), ToastText.parts(context, LONG_NAME));
    }

    @Test public void largerTextLeavesLessInEachToast() {
        String message = "Couldn't undo the clear. Try again in a minute.";
        assertEquals(1, ToastText.parts(context, message).size());
        RuntimeEnvironment.setFontScale(1.5f);
        assertEquals(Arrays.asList("Couldn't undo the clear.", "Try again in a minute."),
                ToastText.parts(context, message));
    }

    /** A value nobody chose the length of: a file name, a folder, an address. */
    @Test public void aLongNameGoesOnInTheNextToastWithNothingDropped() {
        for (String message : new String[]{LONG_NAME, "One line\nanother line\na third line that would be cut"}) {
            List<String> parts = ToastText.parts(context, message);
            assertTrue(message, parts.size() > 1);
            assertEquals("", left(message, parts));
            for (String part : parts) assertTrue(part, SettingsL10nTest.toastLines(part) <= 2);
        }
    }

    /** Everything Hushfeed says, in every language, long or not. */
    @Test public void everyTextInEveryLanguageShowsWhole() {
        List<String> wrong = new ArrayList<>();
        int split = 0;
        for (String language : L10nTranslations.LANGUAGES) {
            for (String text : L10nTranslations.of(language).values()) {
                if (text.trim().isEmpty()) continue;
                List<String> parts = ToastText.parts(context, text);
                if (parts.size() > 1) split++;
                String left = left(text, parts);
                if (!left.isEmpty()) wrong.add(language + ": " + left);
            }
        }
        assertTrue(wrong.size() + ": " + wrong.subList(0, Math.min(10, wrong.size())), wrong.isEmpty());
        assertTrue("nothing was long enough to split", split > 100);
    }

    /**
     * Android lays a toast out in the direction of its first letter, so an Arabic message's second
     * toast that starts with "TikTok" would have its words in the wrong order.
     */
    @Test public void everyToastOfAMessageReadsTheWayTheMessageDoes() {
        List<String> turned = new ArrayList<>();
        int split = 0;
        for (String text : L10nTranslations.of("ar").values()) {
            List<String> parts = ToastText.parts(context, text);
            if (parts.size() < 2) continue;
            split++;
            for (String part : parts) {
                if (rightToLeft(part) != rightToLeft(text)) turned.add(part);
            }
        }
        assertTrue("nothing was long enough to split", split > 100);
        assertTrue(turned.size() + " toasts turned around, such as " + turned.subList(0, Math.min(3, turned.size())),
                turned.isEmpty());
        for (String part : ToastText.parts(context, LONG_NAME)) {
            assertTrue("a message in one direction needs no mark: " + part, LONG_NAME.contains(part));
        }
    }

    private static boolean rightToLeft(String text) {
        return TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(text, 0, text.length());
    }

    /** Hushfeed's own toasts go through the split, in order. */
    @Test public void aToastShowsEachPart() {
        ShadowToast.reset();
        Utils.showToastLong(LONG_NAME);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        List<String> parts = ToastText.parts(context, LONG_NAME);
        assertTrue(parts.size() > 1);
        assertEquals(parts.size(), ShadowToast.shownToastCount());
        for (String part : parts) assertTrue(part, ShadowToast.showedToast(part));
        assertEquals(parts.get(parts.size() - 1), ShadowToast.getTextOfLatestToast());
    }

    /** The rest of a sentence cut in two shares its toast with the next one, with the space between them. */
    @Test public void aSentenceCutInTwoKeepsTheSpaceAfterIt() {
        List<String> parts = ToastText.parts(context, LONG_NAME);
        String last = parts.get(parts.size() - 1);
        assertTrue(last, last.endsWith("Holidays. Tap it to watch."));
    }

    /** Android's own font size table, which from Android 14 makes small text grow by more than the setting says. */
    @Test public void theFontSizeCountsAsAndroidDrawsIt() {
        RuntimeEnvironment.setFontScale(1.5f);
        Resources resources = context.getResources();
        float drawn = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14, resources.getDisplayMetrics())
                / (14 * resources.getDisplayMetrics().density);
        assertTrue("the table isn't in use: " + drawn, drawn > 1.55f);
        assertEveryPartFits(SettingsL10nTest.TOAST_LINE / drawn, 400);
    }

    /**
     * Samsung draws a toast itself, in 16sp letters on a line 245dp long, and stops them growing at
     * a font size of 1.3 (One UI 8's SystemUI, and an S22 at 1.5). A message that fits there was
     * split in two, with one word alone in the second toast.
     */
    @Test @Config(sdk = 36) public void aSamsungToastStopsGrowingWithTheFontSize() {
        String message = "Diagnostic report copied to the clipboard";
        for (float size : new float[]{1.3f, 1.5f, 2f}) {
            RuntimeEnvironment.setFontScale(size);
            ShadowBuild.setManufacturer("samsung");
            assertEquals("at " + size, Collections.singletonList(message), ToastText.parts(context, message));
            Resources resources = context.getResources();
            float letters = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16, resources.getDisplayMetrics())
                    / resources.getDisplayMetrics().density * Math.min(1, 1.3f / size);
            assertEveryPartFits(245 / letters, 400);
        }
        ShadowBuild.setManufacturer("Google");
        assertTrue("another phone's toast has no such limit", ToastText.parts(context, message).size() > 1);
    }

    /** Which One UI brought that limit isn't known, so an older Samsung is treated like any other phone. */
    @Test public void anOlderSamsungIsNotTrustedToStop() {
        RuntimeEnvironment.setFontScale(1.5f);
        List<String> anyPhone = ToastText.parts(context, LONG_NAME);
        ShadowBuild.setManufacturer("samsung");
        assertEquals(anyPhone, ToastText.parts(context, LONG_NAME));
    }

    /** Android's Bold text setting draws a toast's letters wider. */
    @Test public void boldTextLeavesLessInEachToast() {
        Resources resources = context.getResources();
        Configuration bold = new Configuration(resources.getConfiguration());
        bold.fontWeightAdjustment = 300;
        resources.updateConfiguration(bold, resources.getDisplayMetrics());
        assertEveryPartFits(SettingsL10nTest.TOAST_LINE, 700);
    }

    private void assertEveryPartFits(float line, int weight) {
        TextPaint paint = new TextPaint();
        paint.setTextSize(100);
        paint.setTypeface(Typeface.create(Typeface.DEFAULT, weight, false));
        List<String> cut = new ArrayList<>();
        for (String text : L10nTranslations.of("de").values()) {
            for (String part : ToastText.parts(context, text)) {
                if (StaticLayout.Builder.obtain(part, 0, part.length(), paint, Math.round(100 * line)).build()
                        .getLineCount() > 2) cut.add(part);
            }
        }
        assertTrue(cut.size() + " toasts are cut: " + cut.subList(0, Math.min(5, cut.size())), cut.isEmpty());
    }

    /** Ten sentences that each take a toast of their own. */
    private static final String TEN = "The first of ten sentences, each of them a toast of its own. "
            + "The second of ten sentences, each of them a toast of its own. "
            + "The third of ten sentences, each of them a toast of its own. "
            + "The fourth of ten sentences, each of them a toast of its own. "
            + "The fifth of ten sentences, each of them a toast of its own. "
            + "The sixth of ten sentences, each of them a toast of its own. "
            + "The seventh of ten sentences, each of them a toast of its own. "
            + "The eighth of ten sentences, each of them a toast of its own. "
            + "The ninth of ten sentences, each of them a toast of its own. "
            + "The tenth of ten sentences, each of them a toast of its own.";

    /** Android drops an app's sixth toast without a word, so the rest wait until one is gone. */
    @Test public void aMessageOfTenToastsNeverHasMoreThanFourWaitingInAndroid() {
        List<String> parts = ToastText.parts(context, TEN);
        assertEquals(10, parts.size());
        ShadowToast.reset();
        Utils.showToastLong(TEN);
        List<String> shown = new ArrayList<>();
        for (int gone = 0; gone < parts.size(); gone++) {
            idle(Duration.ZERO);
            assertEquals(Math.min(parts.size(), gone + 4), ShadowToast.shownToastCount());
            Toast oldest = Shadows.shadowOf(RuntimeEnvironment.getApplication()).getShownToasts().get(gone);
            shown.add(ShadowToast.getTextOfLatestToast());
            hide(oldest);
        }
        idle(Duration.ofMinutes(5));
        assertEquals(parts.size(), ShadowToast.shownToastCount());
        for (String part : parts) assertTrue(part, ShadowToast.showedToast(part));
        assertEquals(parts.subList(3, 10), shown.subList(0, 7));
    }

    /** A toast Android dropped is never hidden, and the ones behind it come up all the same. */
    @Test public void aToastThatNeverGoesDoesNotHoldUpTheRest() {
        ShadowToast.reset();
        Utils.showToastLong(TEN);
        idle(Duration.ofSeconds(7));
        assertEquals("the four were given up on while they could still be up", 4, ShadowToast.shownToastCount());
        idle(Duration.ofMinutes(5));
        assertEquals(10, ShadowToast.shownToastCount());
        assertEquals("The tenth of ten sentences, each of them a toast of its own.",
                ShadowToast.getTextOfLatestToast());
    }

    /** Twenty saves in a row don't keep old messages coming up for a minute after the last of them. */
    @Test public void onlyTheNewestMessageWaitsBehindTheOnesAndroidHas() {
        ShadowToast.reset();
        for (int save = 1; save <= 20; save++) Utils.showToastShort("Saved video " + save);
        idle(Duration.ofMinutes(5));
        assertEquals(Arrays.asList("Saved video 1", "Saved video 2", "Saved video 3", "Saved video 4",
                "Saved video 20"), shown());
    }

    /** A message that has begun is finished, whatever comes after it. */
    @Test public void aMessageThatHasBegunIsFinishedBeforeTheNewestOne() {
        ShadowToast.reset();
        Utils.showToastLong(TEN);
        Utils.showToastShort("Saved video 1");
        Utils.showToastShort("Saved video 2");
        idle(Duration.ofMinutes(5));
        List<String> expected = new ArrayList<>(ToastText.parts(context, TEN));
        expected.add("Saved video 2");
        assertEquals(expected, shown());
    }

    private static List<String> shown() {
        List<String> shown = new ArrayList<>();
        for (Toast toast : Shadows.shadowOf(RuntimeEnvironment.getApplication()).getShownToasts()) {
            shown.add(ReflectionHelpers.getField(Shadows.shadowOf(toast), "text"));
        }
        return shown;
    }

    /** The save banner takes the toasts down, and the ones still waiting would come up over it. */
    @Test public void takingTheToastsDownDropsTheOnesStillWaiting() {
        ShadowToast.reset();
        Utils.showToastLong(TEN);
        idle(Duration.ZERO);
        List<Toast> up = new ArrayList<>(Shadows.shadowOf(RuntimeEnvironment.getApplication()).getShownToasts());
        Utils.cancelToasts();
        for (Toast toast : up) {
            assertTrue("a toast stayed up", Shadows.shadowOf(toast).isCancelled());
            hide(toast);
        }
        idle(Duration.ofMinutes(5));
        assertEquals(4, ShadowToast.shownToastCount());

        Utils.showToastLong(TEN);
        idle(Duration.ZERO);
        assertEquals("the ones taken down still count", 8, ShadowToast.shownToastCount());
    }

    private static void idle(Duration time) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(time);
    }

    /** What Android does when {@code toast} has left the screen; the test's Android never takes one down. */
    private static void hide(Toast toast) {
        List<Toast.Callback> callbacks = ReflectionHelpers.getField(toast, "mCallbacks");
        for (Toast.Callback callback : new ArrayList<>(callbacks)) callback.onToastHidden();
    }

    /** What {@code parts} left out of {@code text} or ran together, or nothing when it's all there. */
    private static String left(String text, List<String> parts) {
        int at = 0;
        for (String shown : parts) {
            // A part can start with a direction mark of its own, which shows nothing.
            boolean marked = text.indexOf(shown, at) < 0 && (shown.charAt(0) == 0x200E || shown.charAt(0) == 0x200F);
            String part = marked ? shown.substring(1) : shown;
            int start = text.indexOf(part, at);
            if (start < 0) return "\"" + part + "\" isn't in: " + text;
            if (!text.substring(at, start).trim().isEmpty()) return "lost \"" + text.substring(at, start) + "\" of: " + text;
            at = start + part.length();
        }
        return text.substring(at).trim().isEmpty() ? "" : "lost \"" + text.substring(at) + "\" of: " + text;
    }
}
