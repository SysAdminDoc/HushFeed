/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.favorites;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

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

/** The search field over the "Add to collection" sheet (#623). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "en")
public class CollectionSheetSearchTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** Stands in for TikTok's CollectionDetail, which keeps its name in a field called name. */
    public static final class CollectionDetail {
        final String name;
        CollectionDetail(String name) { this.name = name; }
    }

    /** A row of the sheet's list, holding its collection in a field whose name TikTok changes. */
    public static final class Row {
        final CollectionDetail LIZ;
        final int LIZIZ;
        Row(String name) { this(name == null ? null : new CollectionDetail(name), 1); }
        Row(CollectionDetail detail, int type) { LIZ = detail; LIZIZ = type; }
        @Override public String toString() { return LIZ == null ? "tile" : LIZ.name; }
    }

    /** TikTok's base adapter: rows go in through setData and come out of getData. */
    public static class BaseAdapter {
        List<Object> mmItems = new ArrayList<>();
        int handed;
        public List<Object> getData() { return mmItems; }
        public void setData(List<Object> rows) { mmItems = rows; handed++; }
    }

    public static final class CollectionAdapter extends BaseAdapter {}

    /**
     * Lays its rows out the way a LinearLayoutManager does: the first layout starts them at the top
     * padding, and every later layout keeps the first row where it was, padding change or not.
     * Scrolling toward the start moves them down, no further than the top padding.
     */
    public static final class RecyclerView extends FrameLayout {
        private static final int NONE = Integer.MIN_VALUE;
        final CollectionAdapter adapter = new CollectionAdapter();
        private int anchor = NONE;
        RecyclerView(Context context) { super(context); }
        public Object getAdapter() { return adapter; }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            if (getChildCount() == 0) return;
            if (anchor == NONE) anchor = getPaddingTop();
            int y = anchor;
            for (int index = 0; index < getChildCount(); index++) {
                View row = getChildAt(index);
                row.layout(getPaddingLeft(), y, getPaddingLeft() + row.getMeasuredWidth(), y + row.getMeasuredHeight());
                y += row.getMeasuredHeight();
            }
        }

        @Override public void scrollBy(int x, int y) {
            if (anchor == NONE || y >= 0) return;
            int next = Math.min(anchor - y, getPaddingTop());
            if (next <= anchor) return;
            for (int index = 0; index < getChildCount(); index++) getChildAt(index).offsetTopAndBottom(next - anchor);
            anchor = next;
        }

        @Override public boolean canScrollVertically(int direction) {
            return direction < 0 && anchor != NONE && anchor < getPaddingTop();
        }

        /** As if the user had scrolled the rows up until the first one's top sits at {@code y}. */
        void scrolledTo(int y) {
            anchor = y;
            requestLayout();
        }
    }

    private ActivityController<Activity> owner;
    private Activity activity;
    private FrameLayout root;
    private RecyclerView list;
    private final Row tile = new Row((String) null);
    private final Row roadTrip = new Row("Road trip");
    private final Row food = new Row("Food ideas");
    private final Row cats = new Row("CATS");

    @Before public void setUp() {
        Settings.COLLECTION_SHEET_SEARCH.save(true);
        owner = Robolectric.buildActivity(Activity.class).setup().visible();
        activity = owner.get();
        root = new FrameLayout(activity);
        list = new RecyclerView(activity);
        list.setPadding(0, 10, 0, 0);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(400, 600);
        params.topMargin = 100;
        params.leftMargin = 20;
        root.addView(list, params);
        list.adapter.mmItems = new ArrayList<>(Arrays.asList(tile, roadTrip, food, cats));
        activity.setContentView(root, new ViewGroup.LayoutParams(-1, -1));
        idle();
    }

    @After public void tearDown() {
        owner.pause().stop().destroy();
        Settings.COLLECTION_SHEET_SEARCH.resetToDefault();
        Settings.COLLECTION_ORDER.resetToDefault();
        Settings.QUICK_COLLECTION_COUNT.resetToDefault();
        Settings.HIDE_CREATE_COLLECTION.resetToDefault();
        Settings.OPEN_ALL_COLLECTIONS.resetToDefault();
    }

    @Test public void shortListUsesTheSameLimitForItemsAndMore() {
        assertEquals(3, CollectionPicker.count());
        assertEquals(4, CollectionPicker.moreAt());
        assertFalse(CollectionPicker.openAll());
        Settings.QUICK_COLLECTION_COUNT.save(1);
        assertEquals(1, CollectionPicker.count());
        assertEquals(2, CollectionPicker.moreAt());
        Settings.QUICK_COLLECTION_COUNT.save(5);
        assertEquals(5, CollectionPicker.count());
        assertEquals(6, CollectionPicker.moreAt());
        Settings.OPEN_ALL_COLLECTIONS.save(true);
        assertTrue(CollectionPicker.openAll());
    }

    @Test public void quickListMovesExactNamesBeforeTakingTheFirstPageAndKeepsTiesStable() {
        List<Object> rows = new ArrayList<>(Arrays.asList(
                food.LIZ, roadTrip.LIZ, new CollectionDetail("Food"), cats.LIZ));
        CollectionPicker.orderQuick(rows);
        assertEquals(food.LIZ, rows.get(0));
        Settings.COLLECTION_ORDER.save(" cats |Food|Cats|Unknown");
        CollectionPicker.orderQuick(rows);
        assertEquals(cats.LIZ, rows.get(0));
        assertEquals("Food", ((CollectionDetail) rows.get(1)).name);
        assertEquals(food.LIZ, rows.get(2));
        assertEquals(roadTrip.LIZ, rows.get(3));
    }

    @Test public void theProfileListLosesItsCreateRowOnlyWhileTheSwitchIsOn() {
        assertEquals(1, CollectionPicker.createRow(1));
        Settings.HIDE_CREATE_COLLECTION.save(true);
        assertEquals(0, CollectionPicker.createRow(1));
        assertEquals("someone else's list never had one", 0, CollectionPicker.createRow(0));
        PausedProcess.set(true);
        assertEquals(1, CollectionPicker.createRow(1));
        PausedProcess.set(false);
        assertTrue("a loaded profile keeps the row, and nothing says so", Settings.HIDE_CREATE_COLLECTION.rebootApp);
    }

    @Test public void moreCanHideCreateAndOrderNamedRowsWithoutTurningOnSearch() {
        Settings.COLLECTION_SHEET_SEARCH.save(false);
        Settings.HIDE_CREATE_COLLECTION.save(true);
        Settings.COLLECTION_ORDER.save("Cats\nRoad trip");
        Row create = new Row(null, 0);
        list.adapter.mmItems = new ArrayList<>(Arrays.asList(create, food, roadTrip, cats));
        CollectionSheetSearch.sheet(root);
        idle();
        assertNull(field());
        assertEquals(Arrays.asList(cats, roadTrip, food), list.adapter.mmItems);
        View button = new View(activity);
        CollectionPicker.hideCreate(button);
        assertEquals(View.GONE, button.getVisibility());
    }

    @Test public void aNewPageAndClearingSearchKeepTheChosenOrderAndTilePolicy() {
        Settings.HIDE_CREATE_COLLECTION.save(true);
        Settings.COLLECTION_ORDER.save("New\nCats");
        list.adapter.mmItems = new ArrayList<>(Arrays.asList(new Row(null, 0), food, roadTrip, cats));
        CollectionSheetSearch.sheet(root);
        idle();
        type("trip");
        assertEquals(Arrays.asList(roadTrip), list.adapter.mmItems);
        Row next = new Row("New");
        list.adapter.mmItems.add(next);
        root.getViewTreeObserver().dispatchOnGlobalLayout();
        idle();
        type("");
        assertEquals(Arrays.asList(next, cats, food, roadTrip), list.adapter.mmItems);
    }

    private void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private EditText field() {
        View found = root.findViewWithTag(CollectionSheetSearch.FIELD_TAG);
        return found instanceof EditText ? (EditText) found : null;
    }

    private void type(String text) {
        field().setText(text);
        idle();
    }

    @Test public void anyWordOfTheQueryAnywhereInTheNameCaseAside() {
        assertTrue(CollectionSheetSearch.matches("Road trip", "trip"));
        assertTrue(CollectionSheetSearch.matches("Road trip", "  beach TRIP "));
        assertTrue(CollectionSheetSearch.matches("CATS", "cat"));
        assertFalse(CollectionSheetSearch.matches("Food ideas", "trip beach"));
        assertTrue("an empty query keeps everything", CollectionSheetSearch.matches("Food ideas", " "));
        assertTrue("a row with no name always stays", CollectionSheetSearch.matches(null, "trip"));
        assertEquals("Road trip", CollectionSheetSearch.nameOf(roadTrip));
        assertNull(CollectionSheetSearch.nameOf(tile));
        assertNull(CollectionSheetSearch.nameOf("not a row"));
    }

    @Test public void offByDefaultAndOffAddsNothing() {
        Settings.COLLECTION_SHEET_SEARCH.resetToDefault();
        assertFalse(Settings.COLLECTION_SHEET_SEARCH.get());
        CollectionSheetSearch.sheet(root);
        idle();
        assertNull(field());
        assertEquals(10, list.getPaddingTop());
    }

    @Test public void theFieldSitsOnTheListsTopEdgeWithTheRowsUnderIt() {
        CollectionSheetSearch.sheet(root);
        idle();
        EditText field = field();
        assertNotNull(field);
        assertEquals("the field goes over the list", root.indexOfChild(list) + 1, root.indexOfChild(field));
        assertEquals(400, field.getWidth());
        assertEquals(list.getLeft(), field.getLeft() + Math.round(field.getTranslationX()));
        assertEquals(list.getTop(), field.getTop() + Math.round(field.getTranslationY()));
        assertTrue(field.getHeight() > 0);
        assertEquals("the rows start under the field", 10 + field.getHeight(), list.getPaddingTop());
        assertEquals("Search collections", field.getHint().toString());
    }

    /**
     * On the S22 the sheet's first frame had the field over the first collection, and the rows
     * only moved under it once the keyboard opened and closed (#623). The rows TikTok laid out
     * before the field came now make room for it before the field is ever drawn.
     */
    @Test public void theRowsStartUnderTheFieldFromTheFirstFrame() {
        List<View> rows = new ArrayList<>();
        for (int index = 0; index < 3; index++) {
            View row = new View(activity);
            list.addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 50));
            rows.add(row);
        }
        idle();
        assertEquals("TikTok's rows start at the list's own padding", 10, rows.get(0).getTop());

        CollectionSheetSearch.sheet(root);
        EditText field = field();
        assertNotNull(field);
        assertTrue("the list makes room before the first draw: " + list.getPaddingTop(), list.getPaddingTop() > 10);
        assertEquals("the rows move down at once", list.getPaddingTop(), rows.get(0).getTop());

        idle();
        assertTrue(field.getHeight() > 0);
        assertEquals(10 + field.getHeight(), list.getPaddingTop());
        int fieldBottom = field.getTop() + Math.round(field.getTranslationY()) + field.getHeight();
        assertEquals("the first row starts under the field, past the list's own top padding",
                fieldBottom + 10, list.getTop() + rows.get(0).getTop());
        assertEquals(50, rows.get(1).getTop() - rows.get(0).getTop());
    }

    @Test public void aListAlreadyScrolledKeepsItsPlace() {
        View row = new View(activity);
        list.addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 50));
        list.scrolledTo(-20);
        idle();
        assertEquals(-20, row.getTop());
        CollectionSheetSearch.sheet(root);
        idle();
        assertEquals("a scrolled list isn't pulled back to its top", -20, row.getTop());
    }

    @Test public void typingNarrowsTheRowsAndClearingGivesThemAllBack() {
        CollectionSheetSearch.sheet(root);
        idle();
        type("TRIP cat");
        assertEquals(Arrays.asList(tile, roadTrip, cats), list.adapter.getData());
        type("food");
        assertEquals(Arrays.asList(tile, food), list.adapter.getData());
        type("");
        assertEquals(Arrays.asList(tile, roadTrip, food, cats), list.adapter.getData());
        int handed = list.adapter.handed;
        type("");
        assertEquals("an empty field leaves TikTok's rows alone", handed, list.adapter.handed);
    }

    @Test public void rowsTikTokAddsOrTakesOutUnderASearchAreKeptInStep() {
        CollectionSheetSearch.sheet(root);
        idle();
        type("trip");
        assertEquals(Arrays.asList(tile, roadTrip), list.adapter.getData());

        // The next page lands in the list the adapter holds, the narrowed one.
        Row tripTwo = new Row("Trip two");
        Row dogs = new Row("Dogs");
        list.adapter.getData().addAll(Arrays.asList(tripTwo, dogs));
        root.getViewTreeObserver().dispatchOnGlobalLayout();
        idle();
        assertEquals(Arrays.asList(tile, roadTrip, tripTwo), list.adapter.getData());

        // A new collection made from the tile goes in right after it.
        Row newTrip = new Row("New trip");
        list.adapter.getData().add(1, newTrip);
        list.adapter.getData().remove(roadTrip);
        root.getViewTreeObserver().dispatchOnGlobalLayout();
        idle();
        assertEquals(Arrays.asList(tile, newTrip, tripTwo), list.adapter.getData());

        type("");
        assertEquals(Arrays.asList(tile, newTrip, food, cats, tripTwo, dogs), list.adapter.getData());
    }

    @Test public void aListTikTokHandsOverUnderASearchReplacesTheWholeSet() {
        CollectionSheetSearch.sheet(root);
        idle();
        type("trip");
        Row tripTwo = new Row("Trip two");
        Row dogs = new Row("Dogs");
        list.adapter.setData(new ArrayList<>(Arrays.asList(tile, dogs, tripTwo)));
        root.getViewTreeObserver().dispatchOnGlobalLayout();
        idle();
        assertEquals(Arrays.asList(tile, tripTwo), list.adapter.getData());
        type("");
        assertEquals(Arrays.asList(tile, dogs, tripTwo), list.adapter.getData());
    }
}
