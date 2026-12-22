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
import android.os.Looper;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowToast;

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
            assertEquals(letters(message), letters(String.join("", parts)));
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
                if (!letters(text).equals(letters(String.join("", parts)))) wrong.add(language + " lost some of: " + text);
            }
        }
        assertTrue(wrong.size() + ": " + wrong.subList(0, Math.min(10, wrong.size())), wrong.isEmpty());
        assertTrue("nothing was long enough to split", split > 100);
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

    private static String letters(String text) {
        return text.replaceAll("\\s+", "");
    }
}
