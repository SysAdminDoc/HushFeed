/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.captions;

import static android.media.AudioManager.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Looper;
import android.widget.FrameLayout;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.captions.CaptionToolsTest.CaptionActivity;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class NativeAutoCaptionsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private enum State { HIDDEN, EXPANDED }
    private enum Hint { NONE, TAP_TO_EDIT }

    /** Like TikTok's renderer, the state it records is independent of the state it draws. */
    private static final class Renderer implements CaptionTools.RendererForTests {
        final FrameLayout frame;
        int draws;
        State recorded;
        String visible;
        Object hint;

        Renderer(FrameLayout frame) { this.frame = frame; }
        @Override public FrameLayout root() { return frame; }
        @Override public void redraw(String id, Object state, String text, Object edit) {
            draws++;
            recorded = (State) state;
            hint = edit;
            boolean expand = CaptionTools.expandForSound(this, id, state, text);
            visible = expand || state == State.EXPANDED ? text : "";
            CaptionTools.onNativeCaption(this, id, state, text, edit);
        }
    }

    @After public void reset() {
        Settings.AUTO_CAPTIONS_SILENT.save(false);
        CaptionTools.resetForTests();
    }

    @Test public void onlyTheCurrentOrdinaryVideoRedrawsAndTheManualChoiceSurvives() {
        try (var owner = Robolectric.buildActivity(CaptionActivity.class).setup().visible()) {
            var activity = owner.get();
            Utils.setContext(activity);
            CaptionTools.resetForTests();
            FrameLayout content = new FrameLayout(activity);
            Renderer first = new Renderer(new FrameLayout(activity));
            Renderer second = new Renderer(new FrameLayout(activity));
            content.addView(first.root());
            content.addView(second.root());
            activity.setContentView(content);
            owner.windowFocusChanged(true);
            AudioManager audio = (AudioManager) activity.getSystemService(Context.AUDIO_SERVICE);
            audio.setRingerMode(RINGER_MODE_NORMAL);
            Settings.AUTO_CAPTIONS_SILENT.save(true);
            CaptionTools.onVideoChanged("one");
            first.redraw("one", State.HIDDEN, "First", Hint.NONE);
            assertEquals("", first.visible);
            audio.setRingerMode(RINGER_MODE_VIBRATE);
            activity.sendBroadcast(new Intent(RINGER_MODE_CHANGED_ACTION));
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals("First", first.visible);
            assertEquals(State.HIDDEN, first.recorded);
            assertEquals(2, first.draws);
            second.redraw("two", State.HIDDEN, "Opening line", Hint.TAP_TO_EDIT);
            assertEquals("", second.visible);
            CaptionTools.onVideoChanged("two");
            assertEquals("Opening line", second.visible);
            assertEquals("", first.visible);
            audio.setRingerMode(RINGER_MODE_NORMAL);
            activity.sendBroadcast(new Intent(RINGER_MODE_CHANGED_ACTION));
            shadowOf(Looper.getMainLooper()).idle();
            CaptionTools.onVideoChanged("one");
            assertEquals("", first.visible);
            audio.setRingerMode(RINGER_MODE_VIBRATE);
            activity.sendBroadcast(new Intent(RINGER_MODE_CHANGED_ACTION));
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals("First", first.visible);
            CaptionTools.onVideoChanged("two");
            assertEquals("", first.visible);
            assertEquals("Opening line", second.visible);
            assertSame(Hint.TAP_TO_EDIT, second.hint);
            assertEquals(State.HIDDEN, second.recorded);
            second.redraw(null, State.HIDDEN, "Same renderer", Hint.NONE);
            assertEquals("Same renderer", second.visible);
            int oldDraws = first.draws;
            Settings.AUTO_CAPTIONS_SILENT.save(false);
            CaptionTools.onSettingChanged();
            assertEquals("", second.visible);
            assertEquals(oldDraws, first.draws);
            second.redraw(null, State.EXPANDED, "Manual", Hint.NONE);
            int before = second.draws;
            Settings.AUTO_CAPTIONS_SILENT.save(true);
            CaptionTools.onSettingChanged();
            audio.setRingerMode(RINGER_MODE_NORMAL);
            activity.sendBroadcast(new Intent(RINGER_MODE_CHANGED_ACTION));
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals("Manual", second.visible);
            assertEquals(before, second.draws);
        }
    }
}
