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

    public static final class RecyclerView extends FrameLayout {
        final CollectionAdapter adapter = new CollectionAdapter();
        RecyclerView(Context context) { super(context); }
        public Object getAdapter() { return adapter; }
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
