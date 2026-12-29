/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 *
 * Modified for HushPine (PineDrama), 2026, and for Hushfeed (TikTok).
 */
package app.morphe.extension.tiktok.settings.preference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.Preference;
import android.preference.TwoStatePreference;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsPagesTest;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.pictures.PicturePair;
import app.morphe.extension.tiktok.settings.preference.pictures.Sketches;

/**
 * The help sheet's pictures of what a visual setting changes (HushGram's SettingPicturesTest, by
 * way of HushPine): each one is a real row on its page with a "?" that opens it, every sketch
 * draws in each look with its two frames different, right to left mirrors it, and a sketch that
 * fails leaves the sheet as it was. Also what a page keeps in sight under a row: a greyed row
 * only what to turn on first, and a choice only its value in the accent.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w480dp-h960dp-night-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SuppressWarnings("deprecation")
public class SettingPicturesTest {
    /** Every category page with rows of its own. */
    private static final String[] SECTIONS = {"FEED_FILTER", "FEED_NAVIGATION", "INTERFACE", "PLAYBACK",
            "SCREEN_TIME", "COMMENTS", "DOWNLOADS", "SHARE", "INBOX", "PRIVACY", "REGION", "BEHAVIOR",
            "DIAGNOSTICS"};
    private static final String DESCRIPTION = "Hides the follow button beside the creator's picture in the feed.";

    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private final Map<Field, Boolean> statuses = new LinkedHashMap<>();
    private final List<Setting<?>> turnedOn = new ArrayList<>();
    private ActivityController<SettingsPagesTest.PageActivity> controller;

    @Before public void installEveryPatch() throws Exception {
        for (Field field : SettingsStatus.class.getDeclaredFields()) {
            if (field.getType() == boolean.class && Modifier.isStatic(field.getModifiers())) {
                field.setAccessible(true);
                statuses.put(field, field.getBoolean(null));
                field.setBoolean(null, true);
            }
        }
        SettingPictures.forgetFailuresForTests();
    }

    @After public void restore() throws Exception {
        for (var entry : statuses.entrySet()) entry.getKey().setBoolean(null, entry.getValue());
        for (Setting<?> setting : turnedOn) setting.resetToDefault();
        Settings.SEE_THROUGH_STATUS_BAR.resetToDefault();
        if (controller != null) controller.close();
        ShadowAlertDialog.reset();
        SettingPictures.forgetFailuresForTests();
    }

    private Activity activity() {
        controller = Robolectric.buildActivity(SettingsPagesTest.PageActivity.class).setup().visible();
        Utils.setContext(controller.get());
        return controller.get();
    }

    private static TikTokPreferenceFragment attach(Activity activity, String section) {
        TikTokPreferenceFragment fragment = new TikTokPreferenceFragment();
        Bundle arguments = new Bundle();
        arguments.putString("morphe_settings_section", section);
        fragment.setArguments(arguments);
        activity.getFragmentManager().beginTransaction().replace(android.R.id.content, fragment).commit();
        activity.getFragmentManager().executePendingTransactions();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        return fragment;
    }

    private static View rendered(ListView list, int position) {
        list.setSelectionFromTop(position, 0);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        View row = list.getChildAt(position - list.getFirstVisiblePosition());
        assertNotNull("the row didn't render", row);
        return row;
    }

    private static int positionOf(ListView list, String key) {
        for (int position = 0; position < list.getAdapter().getCount(); position++) {
            Object item = list.getAdapter().getItem(position);
            if (item instanceof Preference && key.equals(((Preference) item).getKey())) return position;
        }
        return -1;
    }

    @Test public void directRouteHelpInDark() throws Exception {
        captureDirectRouteHelp("dark");
    }

    @Test @Config(qualifiers = "w480dp-h960dp-notnight-mdpi")
    public void directRouteHelpInLight() throws Exception {
        captureDirectRouteHelp("light");
    }

    private void captureDirectRouteHelp(String theme) throws Exception {
        Activity host = activity();
        routeHelp(host, theme, "REGION", Settings.NETWORK_PROXY.key, "region-proxy");
        routeHelp(host, theme, "PRIVACY", Settings.EXPAND_SHORT_SHARE_LINKS.key, "privacy-full-link");
    }

    private void routeHelp(Activity host, String theme, String section, String key, String file) throws Exception {
        TikTokPreferenceFragment page = attach(host, section);
        ListView list = page.getView().findViewById(android.R.id.list);
        int position = positionOf(list, key);
        assertTrue(key, position >= 0);
        TwoStatePreference toggle = (TwoStatePreference) list.getItemAtPosition(position);
        boolean checked = toggle.isChecked();
        TextView title = rendered(list, position).findViewById(android.R.id.title);
        assertTrue(key, badged(title));
        String path = "pages/" + theme + "/" + file;
        app.morphe.extension.tiktok.UiCapture.save(page.getView(), path + ".png");
        assertTrue(key, press(title, title.getWidth() - 2));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        AlertDialog sheet = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(key, sheet);
        try {
            assertTrue(sheet.isShowing());
            assertEquals("Opening help changed the switch", checked, toggle.isChecked());
            TextView message = sheet.findViewById(android.R.id.message);
            assertNotNull(message);
            assertTrue(message.isShown() && message.length() > 0);
            app.morphe.extension.tiktok.UiCapture.save(sheet.getWindow().getDecorView(), path + "-help.png");
        } finally {
            sheet.dismiss();
            ShadowAlertDialog.reset();
        }
    }

    private static boolean press(TextView title, float x) {
        long now = SystemClock.uptimeMillis();
        float y = title.getHeight() / 2f;
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0);
        MotionEvent up = MotionEvent.obtain(now, now + 50, MotionEvent.ACTION_UP, x, y, 0);
        boolean taken = title.dispatchTouchEvent(down);
        title.dispatchTouchEvent(up);
        down.recycle();
        up.recycle();
        return taken;
    }

    private static boolean badged(TextView title) {
        Drawable end = title.getCompoundDrawablesRelative()[2];
        return end instanceof RowMarks.Mark || end instanceof RowMarks.Beside;
    }

    /** The parents a sketched row waits on, turned on, so the second walk finds each one usable. */
    private void turnOnParents() {
        for (String key : Sketches.keys()) {
            Setting<?> setting = Setting.getSettingFromPath(key);
            if (setting == null) continue;
            for (Setting<?> parent : setting.getParentSettings()) {
                if (parent instanceof BooleanSetting && !((BooleanSetting) parent).get()) {
                    ((BooleanSetting) parent).save(true);
                    turnedOn.add(parent);
                }
            }
        }
    }

    /**
     * What [row]'s sheet says under its picture, from the row's own summary: a switch's description
     * without the line saying what to turn on first, a choice's note under its value, or nothing.
     * A number's row keeps everything it says in sight, so its sheet is the picture alone.
     */
    private static String expectedText(Preference row) {
        if (row.getSummary() == null || row instanceof NumberInputPreference) return null;
        String text = String.valueOf(row.getSummary());
        String waiting = row.isEnabled() ? null : RowMarks.waiting(row);
        if (waiting != null && text.endsWith(waiting)) text = text.substring(0, text.length() - waiting.length()).trim();
        if (row instanceof TwoStatePreference) {
            boolean state = row instanceof TogglePreference && ((TogglePreference) row).summaryIsStatus();
            return state || text.isEmpty() ? null : text;
        }
        int end = text.indexOf('\n');
        return end < 0 || end + 1 >= text.length() ? null : text.substring(end + 1);
    }

    /**
     * Each sketched row, as the settings start and again with the switches it waits on turned on:
     * a real setting on its page with a "?", greyed or not, that opens its picture over its text.
     */
    @Test public void everyPictureIsARealRowOnItsPageWithAQuestionMarkThatOpensIt() {
        Set<String> found = new TreeSet<>();
        Set<String> opened = new TreeSet<>();
        int greyed = 0;
        for (boolean parentsOn : new boolean[]{false, true}) {
            if (parentsOn) turnOnParents();
            for (String section : SECTIONS) {
                Activity activity = activity();
                TikTokPreferenceFragment page = attach(activity, section);
                ListView list = page.getView().findViewById(android.R.id.list);
                for (int position = 0; position < list.getAdapter().getCount(); position++) {
                    Object item = list.getAdapter().getItem(position);
                    if (!(item instanceof Preference)) continue;
                    Preference row = (Preference) item;
                    String key = row.getKey();
                    if (key == null || row.getTitle() == null || !SettingPictures.has(key)) continue;
                    assertNotNull(key + " is a setting", Setting.getSettingFromPath(key));
                    found.add(key);
                    String name = section + ": " + row.getTitle();
                    TextView title = rendered(list, position).findViewById(android.R.id.title);
                    assertTrue(name + " has its ?", badged(title));
                    assertFalse("the start of the title is the row's", RowMarks.onMark(title, 1));
                    assertTrue(name + "'s ? takes the tap", press(title, title.getWidth() - 2));
                    Shadows.shadowOf(Looper.getMainLooper()).idle();
                    AlertDialog sheet = ShadowAlertDialog.getLatestAlertDialog();
                    assertNotNull(name + "'s ? opens the sheet", sheet);
                    assertSheet(sheet, String.valueOf(row.getTitle()), expectedText(row));
                    sheet.dismiss();
                    ShadowAlertDialog.reset();
                    opened.add(key);
                    if (!row.isEnabled()) greyed++;
                }
                controller.close();
                controller = null;
            }
        }
        Set<String> pictured = new TreeSet<>(Sketches.keys());
        // It's in Modify bottom bar, where BottomBarEditorPreferenceTest opens its picture.
        assertTrue(pictured.remove("tab_hold_menu"));
        // These are in its Appearance tab, where BottomBarLookPreferenceTest opens their pictures.
        assertTrue(pictured.removeAll(BottomBarLookPreferenceTest.PICTURED));
        Set<String> missing = new TreeSet<>(pictured);
        missing.removeAll(found);
        assertEquals("pictures whose row is on no page", new TreeSet<>(), missing);
        assertEquals("every picture opens from its row's ?", pictured, opened);
        assertTrue("no greyed row with a picture was checked", greyed > 0);
    }

    /** [sheet] for a row titled [title]: its picture over [text], or over no text. */
    private static void assertSheet(AlertDialog sheet, String title, String text) {
        View picture = RowMarks.picture(sheet);
        assertNotNull(title + "'s sheet shows its picture", picture);
        assertTrue(picture instanceof PicturePair);
        assertEquals(View.VISIBLE, picture.getVisibility());
        String said = String.valueOf(picture.getContentDescription());
        assertTrue(title + "'s picture is described: " + said, said.startsWith("Picture: " + title + ", "));
        assertTrue(said, said.contains(", then "));
        TextView body = sheet.findViewById(android.R.id.message);
        ViewGroup column = (ViewGroup) picture.getParent();
        assertSame("the picture sits in the sheet with the text", column, body.getParent());
        assertTrue("over the text", column.indexOfChild(picture) < column.indexOfChild(body));
        if (text == null) {
            assertEquals(title + ": no text of its own to tell", View.GONE, body.getVisibility());
        } else {
            assertEquals(View.VISIBLE, body.getVisibility());
            assertEquals(text, String.valueOf(body.getText()));
        }
    }

    /** A row with no picture: its sheet is the title and the text, as before. */
    @Test public void theShareDownloadChoiceShowsItsBeforeAndAfter() throws Exception {
        Activity host = activity();
        for (String key : new String[]{"download_watermark_buttons", "hide_feed_follow_button", "hide_feed_save_button"}) {
            AlertDialog sheet = RowMarks.show(host, "Share and feed buttons", DESCRIPTION, key);
            try {
                View pair = RowMarks.picture(sheet);
                assertNotNull(key, pair);
                assertTrue(pair instanceof PicturePair);
                app.morphe.extension.tiktok.UiCapture.save(pair, key + ".png", 342, 300);
            } finally {
                sheet.dismiss();
            }
        }
    }

    @Test public void aRowWithNoPictureIsAsBefore() {
        Activity activity = activity();
        assertFalse(SettingPictures.has("hide_vpn"));
        assertFalse(SettingPictures.has(null));
        AlertDialog sheet = RowMarks.show(activity, "Hide a VPN connection", DESCRIPTION, "hide_vpn");
        assertNull("no picture", RowMarks.picture(sheet));
        TextView body = sheet.findViewById(android.R.id.message);
        assertEquals(DESCRIPTION, String.valueOf(body.getText()));
        assertEquals(View.VISIBLE, body.getVisibility());
        sheet.dismiss();
        AlertDialog plain = RowMarks.show(activity, "Hide a VPN connection", DESCRIPTION);
        assertNull("the old way in shows none", RowMarks.picture(plain));
        plain.dismiss();

        AlertDialog pictured = RowMarks.show(activity, "Hide the bottom tab names", DESCRIPTION,
                "hide_bottom_tab_labels");
        PicturePair pair = (PicturePair) RowMarks.picture(pictured);
        assertNotNull(pair);
        assertEquals("Picture: Hide the bottom tab names, Off, then On", String.valueOf(pair.getContentDescription()));
        assertEquals("Off", String.valueOf(pair.firstLabel().getText()));
        assertEquals("On", String.valueOf(pair.secondLabel().getText()));
        pictured.dismiss();
    }

    /** A choice's frames are named for the two ends it shows, not Off and On. */
    @Test public void aChoiceNamesItsTwoEnds() {
        Activity activity = activity();
        PicturePair pair = (PicturePair) SettingPictures.view(activity, "seekbar_time_placement", "Where the time goes");
        assertNotNull(pair);
        assertEquals("Beside the bar", String.valueOf(pair.firstLabel().getText()));
        assertEquals("Above the bar", String.valueOf(pair.secondLabel().getText()));
        assertEquals("Picture: Where the time goes, Beside the bar, then Above the bar",
                String.valueOf(pair.getContentDescription()));
        PicturePair bar = (PicturePair) SettingPictures.view(activity, "bottom_bar_height", "Bottom bar height");
        assertNotNull(bar);
        assertEquals("Shorter", String.valueOf(bar.firstLabel().getText()));
        assertEquals("Taller", String.valueOf(bar.secondLabel().getText()));
    }

    /** [sketch]'s frame, [on] or off, as a phone 168 px wide. */
    private static Bitmap frame(Sketches.Sketch sketch, boolean on, PicturePair.Palette palette) {
        int width = 168;
        int height = Math.round(PicturePair.phoneHeight(width));
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        PicturePair.drawPhone(new Canvas(bitmap), new RectF(0, 0, width, height), sketch, on, palette);
        return bitmap;
    }

    private static int differing(Bitmap a, Bitmap b) {
        int count = 0;
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                if (distance(a.getPixel(x, y), b.getPixel(x, y)) > 24) count++;
            }
        }
        return count;
    }

    private static int distance(int a, int b) {
        return Math.abs(Color.red(a) - Color.red(b)) + Math.abs(Color.green(a) - Color.green(b))
                + Math.abs(Color.blue(a) - Color.blue(b));
    }

    private static View laidOut(View view, int width) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
        return view;
    }

    private static Bitmap drawn(View view, int background) {
        Bitmap bitmap = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(background);
        view.draw(canvas);
        return bitmap;
    }

    /**
     * Every sketch in the dark and light looks: it draws, its frames differ, and the pair as the
     * sheet shows it is saved under build/pictures to look at.
     */
    @Test public void everySketchDrawsInEveryLookAndItsFramesDiffer() throws Exception {
        Activity activity = activity();
        Map<String, ScreenColors> looks = new LinkedHashMap<>();
        looks.put("dark", ScreenColors.DARK);
        looks.put("light", ScreenColors.LIGHT);
        File folder = new File("build/pictures");
        assertTrue(folder.isDirectory() || folder.mkdirs());
        assertTrue("every visual row, not a sample", Sketches.keys().size() >= 80);
        for (String key : Sketches.keys()) {
            Sketches.Sketch sketch = Sketches.of(key);
            assertNotNull(key, sketch);
            for (Map.Entry<String, ScreenColors> look : looks.entrySet()) {
                PicturePair.Palette palette = SettingPictures.palette(look.getValue());
                Bitmap off = frame(sketch, false, palette);
                Bitmap on = frame(sketch, true, palette);
                int changed = differing(off, on);
                assertTrue(key + " in " + look.getKey() + ": off and on differ in " + changed + " px", changed >= 20);
            }
            // The sheet's own picture, in the page's look now (dark here).
            PicturePair pair = (PicturePair) SettingPictures.view(activity, key, key);
            assertNotNull(key, pair);
            Bitmap picture = drawn(laidOut(pair, 2 * PicturePair.HALF_DP), ScreenColors.DARK.background);
            assertFalse(key + " drew", pair.failed());
            try (FileOutputStream png = new FileOutputStream(new File(folder, key + ".png"))) {
                assertTrue(picture.compress(Bitmap.CompressFormat.PNG, 100, png));
            }
        }
    }

    /** The changed part is the accent, and everything around it takes the look's own colors. */
    @Test public void thePictureTakesTheLooksColors() {
        PicturePair.Palette dark = SettingPictures.palette(ScreenColors.DARK);
        PicturePair.Palette light = SettingPictures.palette(ScreenColors.LIGHT);
        assertEquals(ScreenColors.DARK.accent | 0xff000000, dark.accent);
        assertEquals(ScreenColors.LIGHT.background | 0xff000000, light.screen);
        assertTrue("a light screen is light", luminance(light.screen) > luminance(dark.screen));
        for (PicturePair.Palette palette : new PicturePair.Palette[]{dark, light}) {
            assertNotEquals("quiet blocks show on the screen", palette.screen, palette.block);
            assertNotEquals(palette.block, palette.accent);
            assertTrue("text lines are louder than blocks",
                    Math.abs(luminance(palette.line) - luminance(palette.screen))
                            > Math.abs(luminance(palette.block) - luminance(palette.screen)));
        }
    }

    private static double luminance(int color) {
        return 0.2126 * Color.red(color) + 0.7152 * Color.green(color) + 0.0722 * Color.blue(color);
    }

    /** Right to left, the pair reads the other way: what's on the left in LTR is on the right. */
    @Test public void rightToLeftMirrorsThePicture() {
        Activity activity = activity();
        activity.getApplicationInfo().flags |= ApplicationInfo.FLAG_SUPPORTS_RTL;
        String key = "hide_feed_follow_button";
        int width = 2 * PicturePair.HALF_DP;
        PicturePair ltr = (PicturePair) SettingPictures.view(activity, key, "Hide the follow button");
        PicturePair rtl = (PicturePair) SettingPictures.view(activity, key, "Hide the follow button");
        FrameLayout left = new FrameLayout(activity);
        FrameLayout right = new FrameLayout(activity);
        left.addView(ltr);
        right.addView(rtl);
        right.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        laidOut(left, width);
        laidOut(right, width);
        assertEquals(View.LAYOUT_DIRECTION_RTL, rtl.frames().getLayoutDirection());
        Bitmap a = drawn(ltr.frames(), ScreenColors.DARK.background);
        Bitmap b = drawn(rtl.frames(), ScreenColors.DARK.background);
        int mirrored = 0, same = 0, total = a.getWidth() * a.getHeight();
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                if (distance(a.getPixel(x, y), b.getPixel(a.getWidth() - 1 - x, y)) > 48) mirrored++;
                if (distance(a.getPixel(x, y), b.getPixel(x, y)) > 48) same++;
            }
        }
        assertTrue("the right to left frames are the mirror image: " + mirrored + " of " + total + " px differ",
                mirrored < total / 100);
        assertTrue("and not the same picture: " + same + " px differ", same > total / 100);
        assertTrue("Off's label is on the right", rtl.firstLabel().getLeft() > rtl.secondLabel().getLeft());
        assertTrue(ltr.firstLabel().getLeft() < ltr.secondLabel().getLeft());
    }

    /** A sketch that throws is reported once and hidden; the sheet still shows. */
    @Test public void aSketchThatFailsHidesItselfAndTheSheetStays() {
        Activity activity = activity();
        List<Throwable> heard = new ArrayList<>();
        Sketches.Sketch broken = new Sketches.Sketch((phone, on) -> {
            throw new IllegalStateException("a sketch that fails");
        }, null, null);
        PicturePair pair = new PicturePair(activity, broken, SettingPictures.palette(ScreenColors.DARK),
                "Off", "On", "Picture: broken, Off, then On", heard::add);
        FrameLayout holder = new FrameLayout(activity);
        holder.addView(pair);
        laidOut(holder, 2 * PicturePair.HALF_DP);
        drawn(holder, Color.BLACK);
        assertTrue(pair.failed());
        assertEquals(1, heard.size());
        // It hides once it's on a window, as in the sheet, where what it posts runs.
        activity.setContentView(holder);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("the picture hides", View.GONE, pair.getVisibility());
        pair.frames().draw(new Canvas(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)));
        assertEquals("and doesn't try again", 1, heard.size());

        AlertDialog sheet = RowMarks.show(activity, "Hide the follow button", DESCRIPTION, "hide_feed_follow_button");
        assertNotNull(sheet);
        assertTrue(sheet.isShowing());
        assertEquals(DESCRIPTION, String.valueOf(((TextView) sheet.findViewById(android.R.id.message)).getText()));
        sheet.dismiss();
    }

    /**
     * A greyed switch keeps only the line saying what to turn on first in sight; its description
     * waits behind its "?", which still opens while the row is greyed (S22, 12-12: Shade behind
     * the status bar showed its whole description over the line).
     */
    @Test public void aGreyedRowShowsWhatToTurnOnFirstAndItsDescriptionWaitsBehindTheQuestionMark() {
        Settings.SEE_THROUGH_STATUS_BAR.save(false);
        Activity activity = activity();
        TikTokPreferenceFragment page = attach(activity, "INTERFACE");
        ListView list = page.getView().findViewById(android.R.id.list);
        int position = positionOf(list, Settings.STATUS_BAR_SHADE.key);
        assertTrue("Shade behind the status bar isn't on Feed screen", position >= 0);
        Preference shade = (Preference) list.getAdapter().getItem(position);
        assertFalse("the shade isn't greyed with See-through status bar off", shade.isEnabled());
        View row = rendered(list, position);
        TextView summary = row.findViewById(android.R.id.summary);
        assertEquals(View.VISIBLE, summary.getVisibility());
        assertEquals("Turn on See-through status bar first.", String.valueOf(summary.getText()));
        TextView title = row.findViewById(android.R.id.title);
        assertTrue("the greyed row has no ?", badged(title));
        assertTrue("the greyed row's ? takes no tap", press(title, title.getWidth() - 2));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        AlertDialog sheet = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(sheet);
        assertEquals("A soft dark fade behind the clock and status icons, so they stay easy to read over a "
                        + "bright video. Needs See-through status bar.",
                String.valueOf(((TextView) sheet.findViewById(android.R.id.message)).getText()));
        sheet.dismiss();
    }

    /**
     * A choice keeps its value in sight, in the accent, and its note waits behind its "?" (S22,
     * 12-12: Video text color printed its description in pink, and Bottom bar height had no "?").
     */
    @Test public void aChoiceKeepsItsValueInSightAndItsNoteBehindTheQuestionMark() {
        Activity activity = activity();
        TikTokPreferenceFragment page = attach(activity, "INTERFACE");
        ListView list = page.getView().findViewById(android.R.id.list);
        int position = positionOf(list, Settings.FEED_TEXT_COLOR.key);
        assertTrue("Video text color isn't on Feed screen", position >= 0);
        View row = rendered(list, position);
        TextView summary = row.findViewById(android.R.id.summary);
        assertEquals("the note shows under the value", "TikTok's color", String.valueOf(summary.getText()));
        TextView title = row.findViewById(android.R.id.title);
        assertTrue("the choice has no ?", badged(title));
        assertTrue(press(title, title.getWidth() - 2));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        AlertDialog sheet = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(sheet);
        assertEquals("Colors the description, the author's name and the post date on videos.",
                String.valueOf(((TextView) sheet.findViewById(android.R.id.message)).getText()));
        sheet.dismiss();
    }

    /** Where a choice's note stays in sight, under a screen reader, only the value is the accent. */
    @Test public void onlyTheChoicesValueIsTheAccent() {
        CharSequence painted = SettingsListAdapter.valueInAccent("White\nColors the description.", 0xFFFF0050);
        assertTrue(painted instanceof Spanned);
        Spanned spans = (Spanned) painted;
        ForegroundColorSpan[] value = spans.getSpans(0, 5, ForegroundColorSpan.class);
        assertEquals(1, value.length);
        assertEquals(0xFFFF0050, value[0].getForegroundColor());
        assertEquals(5, spans.getSpanEnd(value[0]));
        assertEquals("the note took the accent", 0, spans.getSpans(6, painted.length(), ForegroundColorSpan.class).length);
        Spanned alone = (Spanned) SettingsListAdapter.valueInAccent("White", 0xFFFF0050);
        assertEquals(5, alone.getSpanEnd(alone.getSpans(0, 5, ForegroundColorSpan.class)[0]));
    }

    /**
     * Show descriptions under each setting (#676) prints a switch's description and a choice's
     * note under the row's name, and no row keeps its "?". The switch sits under Colors and
     * language.
     */
    @Test public void descriptionsUnderEachSettingPrintThemAllAndDropTheQuestionMarks() {
        Settings.SEE_THROUGH_STATUS_BAR.save(true);
        Activity activity = activity();
        TikTokPreferenceFragment look = attach(activity, "LOOK");
        ListView lookList = look.getView().findViewById(android.R.id.list);
        assertTrue("the switch isn't under Colors and language",
                positionOf(lookList, Settings.SETTINGS_DESCRIPTIONS_UNDER_TITLES.key) >= 0);
        assertFalse(Settings.SETTINGS_DESCRIPTIONS_UNDER_TITLES.get());

        Settings.SETTINGS_DESCRIPTIONS_UNDER_TITLES.save(true);
        turnedOn.add(Settings.SETTINGS_DESCRIPTIONS_UNDER_TITLES);
        TikTokPreferenceFragment page = attach(activity, "INTERFACE");
        ListView list = page.getView().findViewById(android.R.id.list);
        int shade = positionOf(list, Settings.STATUS_BAR_SHADE.key);
        assertTrue("Shade behind the status bar isn't on Feed screen", shade >= 0);
        View row = rendered(list, shade);
        TextView summary = row.findViewById(android.R.id.summary);
        assertEquals(View.VISIBLE, summary.getVisibility());
        assertTrue(String.valueOf(summary.getText()),
                String.valueOf(summary.getText()).startsWith("A soft dark fade behind the clock and status icons"));
        assertFalse("the switch kept its ?", badged(row.findViewById(android.R.id.title)));

        int color = positionOf(list, Settings.FEED_TEXT_COLOR.key);
        row = rendered(list, color);
        summary = row.findViewById(android.R.id.summary);
        assertEquals("TikTok's color\nColors the description, the author's name and the post date on videos.",
                String.valueOf(summary.getText()));
        assertFalse("the choice kept its ?", badged(row.findViewById(android.R.id.title)));
    }

    /**
     * The "?" answers a touch anywhere in the 48 dp square around it (#676): one just under the
     * title, where the row took it as a tap on the switch, opens the sheet and leaves the switch.
     */
    @Test public void aTouchJustUnderTheQuestionMarkOpensItsSheetAndLeavesTheSwitch() {
        Settings.SEE_THROUGH_STATUS_BAR.save(true);
        boolean before = Settings.STATUS_BAR_SHADE.get();
        Activity activity = activity();
        TikTokPreferenceFragment page = attach(activity, "INTERFACE");
        ListView list = page.getView().findViewById(android.R.id.list);
        int position = positionOf(list, Settings.STATUS_BAR_SHADE.key);
        assertTrue("Shade behind the status bar isn't on Feed screen", position >= 0);
        View row = rendered(list, position);
        TextView title = row.findViewById(android.R.id.title);
        assertTrue("the switch has no ?", badged(title));

        float left = 0;
        float top = 0;
        for (View at = title; at != row; at = (View) at.getParent()) {
            left += at.getLeft();
            top += at.getTop();
        }
        Drawable mark = title.getCompoundDrawablesRelative()[2];
        float x = left + title.getWidth() - title.getPaddingRight() - mark.getBounds().width() / 2f;
        float y = top + title.getHeight() + SettingsUi.dp(activity, 2);
        float middle = top + title.getHeight() / 2f;
        assertTrue("the touch isn't inside the 48 dp square", y - middle <= SettingsUi.dp(activity, RowMarks.TARGET_DP / 2));
        assertTrue("the row ends above the touch", y < row.getHeight());
        assertTrue(RowMarks.nearMark(row, title, x, y));
        assertFalse("a touch at the row's start counts as the ?", RowMarks.nearMark(row, title, left + 1, y));

        long now = SystemClock.uptimeMillis();
        float listX = row.getLeft() + x;
        float listY = row.getTop() + y;
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, listX, listY, 0);
        MotionEvent up = MotionEvent.obtain(now, now + 50, MotionEvent.ACTION_UP, listX, listY, 0);
        list.dispatchTouchEvent(down);
        list.dispatchTouchEvent(up);
        down.recycle();
        up.recycle();
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        AlertDialog sheet = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull("the near miss opened nothing", sheet);
        assertTrue(String.valueOf(((TextView) sheet.findViewById(android.R.id.message)).getText())
                .startsWith("A soft dark fade behind the clock and status icons"));
        sheet.dismiss();
        assertEquals("the near miss flipped the switch", before, Settings.STATUS_BAR_SHADE.get());
        assertEquals(before, ((TwoStatePreference) list.getAdapter().getItem(position)).isChecked());
    }
}
