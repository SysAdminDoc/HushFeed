package app.morphe.extension.tiktok.settings.preference;

import static org.junit.Assert.*;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Looper;
import android.preference.Preference;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.BuildDetailsTest;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.Map;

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

/**
 * The main page's bar carries Hushfeed's logo and name by Back, with the search button at its end.
 * The old header row under the bar is empty now, and a search swaps the brand for its own title.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w360dp-h640dp-night-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SuppressWarnings("deprecation")
public class SettingsHeaderTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private final Map<Field, Boolean> statuses = new LinkedHashMap<>();
    private ActivityController<Page> owner;

    public static class Page extends Activity {
        @Override public void onCreate(Bundle state) {
            boolean dark = (getResources().getConfiguration().uiMode & 0x30) == 0x20;
            setTheme(dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
            Utils.setIsDarkModeEnabled(dark);
            super.onCreate(state);
        }
    }

    @Before public void installControls() throws Exception {
        for (Field field : SettingsStatus.class.getDeclaredFields()) {
            if (field.getType() == boolean.class && Modifier.isStatic(field.getModifiers())) {
                field.setAccessible(true);
                statuses.put(field, field.getBoolean(null));
                field.setBoolean(null, true);
            }
        }
    }

    @After public void restore() throws Exception {
        if (owner != null) owner.close();
        for (var entry : statuses.entrySet()) entry.getKey().setBoolean(null, entry.getValue());
        Utils.setIsDarkModeEnabled(true);
    }

    private TikTokPreferenceFragment openHome() {
        owner = Robolectric.buildActivity(Page.class).setup().visible();
        Activity activity = owner.get();
        Utils.setContext(activity);
        TikTokPreferenceFragment home = new TikTokPreferenceFragment();
        activity.getFragmentManager().beginTransaction().replace(android.R.id.content, home).commit();
        activity.getFragmentManager().executePendingTransactions();
        idle();
        layout(home);
        return home;
    }

    private static void idle() { Shadows.shadowOf(Looper.getMainLooper()).idle(); }

    private static void layout(TikTokPreferenceFragment page) {
        View root = page.getView();
        root.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 360, 640);
        idle();
    }

    private static ListView list(TikTokPreferenceFragment page) {
        return page.getView().findViewById(android.R.id.list);
    }

    private static int position(ListView list, String key) {
        for (int position = 0; position < list.getAdapter().getCount(); position++) {
            Object item = list.getAdapter().getItem(position);
            if (item instanceof Preference && key.equals(((Preference) item).getKey())) return position;
        }
        return -1;
    }

    private static int dp(View view, float value) {
        return Math.round(value * view.getResources().getDisplayMetrics().density);
    }

    @Test public void theHeaderRowLeadsTheMainPageEmptyAndTakesNoTap() {
        TikTokPreferenceFragment home = openHome();
        ListView list = list(home);
        Preference header = home.findPreference(SettingsHeader.KEY);
        assertTrue("the main page has no header row", header instanceof SettingsHeader);
        assertEquals("the header isn't the first row", 0, position(list, SettingsHeader.KEY));
        assertFalse(header.isSelectable());
        assertFalse(header.isPersistent());
        assertFalse(list.getAdapter().isEnabled(0));
        // The logo and the name went up into the bar (HushGram's 2026-12-28 redesign): the row is empty.
        View row = list.getChildAt(0);
        assertEquals("the header row still takes room", 0, row.getHeight());
        assertNull("the version line is still on the page", list.findViewWithTag("hushfeed-header-version"));
        assertNull("the logo is still in the list", list.findViewWithTag(SettingsHeader.ICON));
    }

    @Test public void darkBrandMatchesTheSpec() { assertBrandMatchesTheSpec(ScreenColors.DARK); }

    @Test @Config(qualifiers = "w360dp-h640dp-notnight-mdpi")
    public void lightBrandMatchesTheSpec() { assertBrandMatchesTheSpec(ScreenColors.LIGHT); }

    private void assertBrandMatchesTheSpec(ScreenColors colors) {
        TikTokPreferenceFragment home = openHome();
        assertSame(colors, ScreenColors.current());
        View page = home.getView();
        LinearLayout brand = page.findViewWithTag(SettingsHeader.BRAND);
        assertNotNull("the bar has no brand", brand);
        assertEquals(View.VISIBLE, brand.getVisibility());
        // Back, then the logo and the name on one line, then the search button.
        LinearLayout toolbar = page.findViewWithTag("hushfeed_toolbar");
        assertSame(toolbar, brand.getParent());
        assertEquals(1, toolbar.indexOfChild(brand));
        assertEquals(LinearLayout.HORIZONTAL, brand.getOrientation());
        assertEquals(Gravity.CENTER_VERTICAL, brand.getGravity() & Gravity.VERTICAL_GRAVITY_MASK);
        assertEquals(2, brand.getChildCount());

        ImageView icon = (ImageView) brand.getChildAt(0);
        assertSame(icon, page.findViewWithTag(SettingsHeader.ICON));
        assertEquals(dp(icon, 26), icon.getWidth());
        assertEquals(dp(icon, 26), icon.getHeight());
        assertEquals(View.VISIBLE, icon.getVisibility());
        assertEquals(ImageView.ScaleType.FIT_CENTER, icon.getScaleType());
        assertEquals("the icon is decoration", View.IMPORTANT_FOR_ACCESSIBILITY_NO, icon.getImportantForAccessibility());
        assertNotNull(icon.getDrawable());

        TextView name = (TextView) brand.getChildAt(1);
        assertSame(name, page.findViewWithTag(SettingsHeader.NAME));
        assertEquals("the name isn't 10 dp past the logo", dp(name, 10), name.getLeft() - icon.getRight());
        assertEquals("Hushfeed", name.getText().toString());
        assertEquals(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 20,
                name.getResources().getDisplayMetrics()), name.getTextSize(), 0.01f);
        assertEquals(Typeface.create("sans-serif-medium", Typeface.NORMAL), name.getTypeface());
        assertEquals(View.TEXT_ALIGNMENT_VIEW_START, name.getTextAlignment());
        assertTrue("the name isn't a heading", name.isAccessibilityHeading());
        assertTrue("the name lost TikTok's colours", ShimmerTitle.wears(name));
        assertEquals(1, name.getMaxLines());
        assertEquals(android.text.TextUtils.TruncateAt.END, name.getEllipsize());
        assertNotNull(name.getLayout());
        assertEquals("the name was cut", 1, name.getLineCount());
        assertEquals("the name isn't centred on the logo", icon.getTop() + icon.getHeight() / 2,
                name.getTop() + name.getHeight() / 2, 1);
        assertSame("the search button doesn't end the bar", page.findViewWithTag(SettingsHeaderPreference.SEARCH_BUTTON_TAG),
                toolbar.getChildAt(toolbar.getChildCount() - 1));
    }

    @Test @Config(fontScale = 1.5f)
    public void theLogoMakesWayForTheNameAtLargeText() {
        TikTokPreferenceFragment home = openHome();
        View page = home.getView();
        assertEquals(View.GONE, page.findViewWithTag(SettingsHeader.ICON).getVisibility());
        TextView name = page.findViewWithTag(SettingsHeader.NAME);
        assertEquals(View.VISIBLE, name.getVisibility());
        assertEquals("the name was cut", 1, name.getLineCount());
        assertFalse("the name ran out of room", name.getLayout().getEllipsisCount(0) > 0);
    }

    @Test public void theLauncherIconShowsOnlyWhenTheBuildGaveTikTokHushfeedsIcon() throws Exception {
        TikTokPreferenceFragment home = openHome();
        Activity activity = home.getActivity();
        ScreenColors colors = ScreenColors.current();
        Bitmap mark = ((BitmapDrawable) SettingsIcons.icon(activity, SettingsIcons.PATCHED, 0)).getBitmap();
        String record = BuildDetailsTest.metadata();
        String listed = "resource_patches=changeAppName,customLauncherIcon";

        Drawable launcher = SettingsHeader.icon(activity, colors, record);
        assertNotNull(launcher);
        assertFalse("the patched mark stood in for the launcher icon",
                launcher instanceof BitmapDrawable && ((BitmapDrawable) launcher).getBitmap() == mark);

        for (String without : new String[]{record.replace(listed, "resource_patches=none"),
                record.replace(listed, "resource_patches=changeAppName"), record.replace(listed + "\n", ""), ""}) {
            Drawable drawn = SettingsHeader.icon(activity, colors, without);
            assertTrue("a build without the icon patch showed an icon it may not carry",
                    drawn instanceof BitmapDrawable && ((BitmapDrawable) drawn).getBitmap() == mark);
            assertEquals("the mark isn't in the heading colour", colors.heading | 0xFF000000, inkOf(drawn));
        }
    }

    @Test public void aSearchTakesTheBarAndEndingItGivesTheBrandBack() throws Exception {
        TikTokPreferenceFragment home = openHome();
        View page = home.getView();
        View search = page.findViewWithTag(SettingsHeaderPreference.SEARCH_BUTTON_TAG);
        assertEquals(View.VISIBLE, search.getVisibility());
        assertTrue("the bar's search button doesn't open the search", search.performClick());
        idle();
        Field input = TikTokPreferenceFragment.class.getDeclaredField("searchInput");
        input.setAccessible(true);
        ((SettingsSearchInputPreference) input.get(home)).setQuery("speed");
        var update = TikTokPreferenceFragment.class.getDeclaredMethod("updateSearchResults", String.class);
        update.setAccessible(true);
        update.invoke(home, "speed");
        idle();
        layout(home);
        ListView list = list(home);
        assertEquals(0, position(list, SettingsHeader.KEY));
        assertTrue(position(list, "action_search_settings") > 0);
        TextView title = page.findViewWithTag(SettingsHeaderPreference.SEARCH_TITLE_TAG);
        assertEquals(View.VISIBLE, title.getVisibility());
        assertEquals("Search settings", title.getText().toString());
        assertEquals(View.GONE, page.findViewWithTag(SettingsHeader.BRAND).getVisibility());
        assertEquals(View.GONE, search.getVisibility());
        assertTrue(home.closeInlineSearch());
        idle();
        assertEquals(0, position(list(home), SettingsHeader.KEY));
        assertEquals(View.VISIBLE, page.findViewWithTag(SettingsHeader.BRAND).getVisibility());
        assertEquals(View.GONE, title.getVisibility());
        assertEquals(View.VISIBLE, search.getVisibility());
    }

    /** The colour of the drawable's most opaque pixel, drawn at 64 dp in an enabled view. */
    private static int inkOf(Drawable drawable) {
        Bitmap bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        drawable.setState(new int[]{android.R.attr.state_enabled});
        drawable.setBounds(0, 0, 64, 64);
        drawable.draw(new Canvas(bitmap));
        int best = 0;
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                int pixel = bitmap.getPixel(x, y);
                if (Color.alpha(pixel) > Color.alpha(best)) best = pixel;
            }
        }
        bitmap.recycle();
        assertEquals("nothing was drawn", 255, Color.alpha(best));
        return best;
    }
}
