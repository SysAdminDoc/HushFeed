/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.util.TypedValue;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Feed text sizes on TikTok Lite (#860): Lite's caption view and its author row's name and date,
 * sized while Lite binds a video, and given back their own size when the setting goes to 0.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "mdpi")
public class LiteFeedTextSizeTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private int previousAuthor;
    private int previousDescription;

    @Before public void setUp() {
        LiteFeedTextSize.resetForTests();
        PausedProcess.set(false);
        previousAuthor = Settings.FEED_AUTHOR_TEXT_SIZE.savedValue();
        previousDescription = Settings.FEED_DESCRIPTION_TEXT_SIZE.savedValue();
        Settings.FEED_AUTHOR_TEXT_SIZE.save(0);
        Settings.FEED_DESCRIPTION_TEXT_SIZE.save(0);
    }

    @After public void reset() {
        LiteFeedTextSize.resetForTests();
        PausedProcess.set(false);
        Settings.FEED_AUTHOR_TEXT_SIZE.save(previousAuthor);
        Settings.FEED_DESCRIPTION_TEXT_SIZE.save(previousDescription);
    }

    private static TextView text(Activity activity, float sp) {
        TextView view = new TextView(activity);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        return view;
    }

    private static float px(Activity activity, float sp) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, activity.getResources().getDisplayMetrics());
    }

    @Test public void theCaptionTakesTheSizeAndItsLinksGrowWithIt() {
        try (var owner = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = owner.get();
            TextView caption = text(activity, 15);
            float links = px(activity, 14);
            // Default: Lite's sizes, the links' size handed back as Lite picked it.
            assertEquals(links, LiteFeedTextSize.caption(caption, links), 0.001f);
            assertEquals(px(activity, 15), caption.getTextSize(), 0.001f);

            Settings.FEED_DESCRIPTION_TEXT_SIZE.save(30);
            float answered = LiteFeedTextSize.caption(caption, links);
            assertEquals(px(activity, 30), caption.getTextSize(), 0.001f);
            assertEquals(links * 2, answered, 0.001f);

            // A recycled cell binds its next video with the setting back at 0: Lite's own size again.
            Settings.FEED_DESCRIPTION_TEXT_SIZE.save(0);
            assertEquals(links, LiteFeedTextSize.caption(caption, links), 0.001f);
            assertEquals(px(activity, 15), caption.getTextSize(), 0.001f);
        }
    }

    /** Lite lays a photo post's caption out with a paint of its own, off the main thread. */
    @Test public void aPhotoCaptionsPaintAndItsLineHeightTakeTheSize() {
        try (var owner = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = owner.get();
            android.text.TextPaint paint = new android.text.TextPaint();
            paint.setTextSize(px(activity, 15));
            assertEquals(20, LiteFeedTextSize.photoCaption(paint, 20));
            assertEquals(px(activity, 15), paint.getTextSize(), 0.001f);

            Settings.FEED_DESCRIPTION_TEXT_SIZE.save(30);
            LiteFeedTextSize.photoFont(paint);
            assertEquals(px(activity, 30), paint.getTextSize(), 0.001f);
            // Lite gives the paint its font again before it lays the text out.
            paint.setTextSize(px(activity, 15));
            assertEquals(40, LiteFeedTextSize.photoCaption(paint, 20));
            assertEquals(px(activity, 30), paint.getTextSize(), 0.001f);
            assertEquals(20, LiteFeedTextSize.photoCaption(null, 20));
        }
    }

    @Test public void aSizeLiteWritesOverOursIsTheOneGivenBack() {
        try (var owner = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = owner.get();
            TextView name = text(activity, 15);
            TextView date = text(activity, 13);
            Settings.FEED_AUTHOR_TEXT_SIZE.save(20);
            LiteFeedTextSize.authorRow(name, date);
            assertEquals(px(activity, 20), name.getTextSize(), 0.001f);
            assertEquals(px(activity, 20), date.getTextSize(), 0.001f);

            // Lite's next bind gives the name its font again, which sets its own size.
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            Settings.FEED_AUTHOR_TEXT_SIZE.save(0);
            LiteFeedTextSize.authorRow(name, date);
            assertEquals(px(activity, 16), name.getTextSize(), 0.001f);
            assertEquals(px(activity, 13), date.getTextSize(), 0.001f);
        }
    }

    @Test public void aChangedAuthorSizeReachesTheRowOnScreenAndNotACaption() {
        try (var owner = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = owner.get();
            LinearLayout root = new LinearLayout(activity);
            TextView name = text(activity, 15);
            TextView date = text(activity, 13);
            TextView caption = text(activity, 15);
            root.addView(name);
            root.addView(date);
            root.addView(caption);
            activity.setContentView(root);
            LiteFeedTextSize.authorRow(name, date);
            LiteFeedTextSize.caption(caption, px(activity, 14));

            Settings.FEED_AUTHOR_TEXT_SIZE.save(24);
            Settings.FEED_DESCRIPTION_TEXT_SIZE.save(24);
            LiteFeedTextSize.onSettingChanged();
            assertEquals(px(activity, 24), name.getTextSize(), 0.001f);
            assertEquals(px(activity, 24), date.getTextSize(), 0.001f);
            // The caption's links and fold were laid out at its old size; it waits for its next bind.
            assertEquals(px(activity, 15), caption.getTextSize(), 0.001f);
        }
    }
}
