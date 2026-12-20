/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.favorites;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A search field at the top of the "Add to collection" sheet (#623). Typing narrows the sheet's
 * list to the collections whose name holds any word typed, case aside. Rows that aren't a named
 * collection, like the tile that makes a new one, always stay.
 *
 * <p>The list is a RecyclerView whose adapter keeps its rows in a list it hands out through
 * getData and takes back through setData, and every row a tap acts on is read from that list.
 * The search hands the adapter the matching rows and keeps the whole list aside. When TikTok
 * changes the list itself (another page of collections, a refresh) the search takes the new rows
 * in and narrows them again. Clearing the field gives the adapter the whole list back.
 */
public final class CollectionSheetSearch {
    static final String FAMILY = "collection search";
    static final String FIELD_TAG = "hushfeed_collection_search";
    private static final String RECYCLER_VIEW = "RecyclerView";
    private static final String COLLECTION_DETAIL = "CollectionDetail";

    private static final Map<Class<?>, Field> DETAIL_FIELDS = new HashMap<>();
    private static final Map<Class<?>, Field> NAME_FIELDS = new HashMap<>();
    private static final Map<String, Method> METHODS = new HashMap<>();

    private CollectionSheetSearch() {}

    /** Called as the sheet's view is set up, with its root. */
    public static void sheet(View root) {
        try {
            boolean on = Settings.COLLECTION_SHEET_SEARCH.get() || CollectionPicker.customizeSheet();
            HookStatus.bound(FAMILY, on ? "sheet watched" : "left");
            if (!on || root == null) return;
            Watcher watcher = new Watcher(root);
            root.getViewTreeObserver().addOnGlobalLayoutListener(watcher);
            watcher.onGlobalLayout();
        } catch (Throwable ex) {
            HookStatus.threw(FAMILY, "sheet", ex);
            Logger.printException(() -> "Could not add the collection search", ex);
        }
    }

    /** Whether a collection called {@code name} matches {@code query}: any of its words, anywhere, case aside. */
    static boolean matches(String name, String query) {
        if (query == null || query.trim().isEmpty()) return true;
        if (name == null) return true;
        String haystack = name.toLowerCase(Locale.ROOT);
        for (String word : query.trim().toLowerCase(Locale.ROOT).split("\\s+")) {
            if (!word.isEmpty() && haystack.contains(word)) return true;
        }
        return false;
    }

    /** The collection name a row shows, or null for a row that isn't a named collection. */
    static String nameOf(Object row) {
        if (row == null) return null;
        try {
            Object collection = row;
            if (!row.getClass().getSimpleName().equals(COLLECTION_DETAIL)) {
                Field detail = detailField(row.getClass());
                collection = detail == null ? null : detail.get(row);
            }
            if (collection == null) return null;
            Field name = nameField(collection.getClass());
            Object value = name == null ? null : name.get(collection);
            return value instanceof String ? (String) value : null;
        } catch (Throwable ex) {
            return null;
        }
    }

    /** The chooser adapter binds type zero to Create, type two to a collection. */
    static boolean isCreate(Object row) {
        if (row == null || detailField(row.getClass()) == null) return false;
        try {
            for (Field field : row.getClass().getDeclaredFields()) {
                if (field.getType() == int.class && !java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
                    field.setAccessible(true);
                    return field.getInt(row) == 0;
                }
            }
        } catch (IllegalAccessException failure) {
            HookStatus.threw(FAMILY, "create tile", failure);
        }
        return false;
    }

    static List<Object> narrow(List<?> rows, String query) {
        List<Object> kept = new ArrayList<>(rows.size());
        for (Object row : rows) {
            if (matches(nameOf(row), query)) kept.add(row);
        }
        return kept;
    }

    private static synchronized Field detailField(Class<?> type) {
        if (DETAIL_FIELDS.containsKey(type)) return DETAIL_FIELDS.get(type);
        Field found = null;
        for (Class<?> current = type; current != null && found == null; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (field.getType().getSimpleName().equals(COLLECTION_DETAIL)) {
                    field.setAccessible(true);
                    found = field;
                    break;
                }
            }
        }
        DETAIL_FIELDS.put(type, found);
        return found;
    }

    private static synchronized Field nameField(Class<?> type) {
        if (NAME_FIELDS.containsKey(type)) return NAME_FIELDS.get(type);
        Field found = null;
        try {
            found = type.getDeclaredField("name");
            found.setAccessible(true);
            if (found.getType() != String.class) found = null;
        } catch (NoSuchFieldException ignored) {
            // A row whose collection has no name stays in the list.
        }
        NAME_FIELDS.put(type, found);
        return found;
    }

    /** Whether the view is a RecyclerView, read by name so nothing here needs RecyclerView itself. */
    static boolean isRecyclerView(View view) {
        for (Class<?> type = view.getClass(); type != null; type = type.getSuperclass()) {
            if (RECYCLER_VIEW.equals(type.getSimpleName())) return true;
        }
        return false;
    }

    static View findList(View view) {
        if (isRecyclerView(view)) return view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int index = 0; index < group.getChildCount(); index++) {
            View found = findList(group.getChildAt(index));
            if (found != null) return found;
        }
        return null;
    }

    /** Calls a method found by name and argument count, on the class or any above it. */
    static Object invoke(Object target, String name, Object... args) throws Exception {
        String key = target.getClass().getName() + '#' + name + '/' + args.length;
        Method method;
        synchronized (METHODS) {
            method = METHODS.get(key);
            if (method == null) {
                for (Class<?> type = target.getClass(); type != null && method == null; type = type.getSuperclass()) {
                    for (Method declared : type.getDeclaredMethods()) {
                        if (declared.getName().equals(name) && declared.getParameterTypes().length == args.length) {
                            declared.setAccessible(true);
                            method = declared;
                            break;
                        }
                    }
                }
                if (method == null) throw new NoSuchMethodException(key);
                METHODS.put(key, method);
            }
        }
        return method.invoke(target, args);
    }

    /** One sheet: finds its list once it's there, then keeps the field and the narrowed rows in step. */
    static final class Watcher implements ViewTreeObserver.OnGlobalLayoutListener {
        private final View root;
        private View list;
        private EditText field;
        private int listPaddingTop;
        private String query = "";
        /** Every row TikTok gave the adapter, while a search is narrowing them. */
        private List<Object> all;
        /** The list the adapter was last handed, and the rows it held then. */
        private List<?> shown;
        private List<Object> shownRows;
        private boolean applying;

        Watcher(View root) { this.root = root; }

        @Override public void onGlobalLayout() {
            try {
                if (list == null && !attach()) return;
                takeInChanges();
            } catch (Throwable ex) {
                HookStatus.threw(FAMILY, "layout", ex);
                Logger.printException(() -> "Collection search layout failed", ex);
                root.getViewTreeObserver().removeOnGlobalLayoutListener(this);
            }
        }

        private boolean attach() throws Exception {
            View found = findList(root);
            if (found == null || !(found.getParent() instanceof ViewGroup)) return false;
            Object adapter = invoke(found, "getAdapter");
            if (adapter == null) return false;
            invoke(adapter, "getData");
            list = found;
            if (Settings.COLLECTION_SHEET_SEARCH.get()) {
                addField((ViewGroup) found.getParent());
                HookStatus.bound(FAMILY, "field added");
            }
            return true;
        }

        private void addField(ViewGroup parent) {
            Context context = parent.getContext();
            boolean dark = SettingsUi.isDarkContext(context);
            EditText box = new EditText(context);
            box.setTag(FIELD_TAG);
            box.setHint(L10n.t(context, "Search collections"));
            box.setSingleLine(true);
            box.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            box.setInputType(InputType.TYPE_CLASS_TEXT);
            box.setGravity(Gravity.CENTER_VERTICAL);
            box.setTextSize(TypedValue.COMPLEX_UNIT_SP, SettingsUi.TEXT_BODY_SMALL);
            box.setTextColor(SettingsUi.textPrimaryOn(dark));
            box.setHintTextColor(SettingsUi.textSecondaryOn(dark));
            GradientDrawable background = new GradientDrawable();
            background.setCornerRadius(SettingsUi.dp(context, SettingsUi.RADIUS_FIELD));
            background.setStroke(Math.max(1, Math.round(context.getResources().getDisplayMetrics().density)),
                    SettingsUi.textSecondaryOn(dark));
            box.setBackground(background);
            int padding = SettingsUi.dp(context, 12);
            box.setPadding(padding, padding, padding, padding);
            box.setMinimumHeight(SettingsUi.dp(context, 48));
            box.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable typed) {
                    search(typed == null ? "" : typed.toString());
                }
            });
            box.setOnEditorActionListener((view, actionId, event) -> {
                if (actionId != EditorInfo.IME_ACTION_SEARCH) return false;
                InputMethodManager keyboard = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (keyboard != null) keyboard.hideSoftInputFromWindow(view.getWindowToken(), 0);
                view.clearFocus();
                return true;
            });
            field = box;
            int index = parent.indexOfChild(list);
            if (parent instanceof LinearLayout && ((LinearLayout) parent).getOrientation() == LinearLayout.VERTICAL) {
                // A column takes the field as a row right above the list.
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                int margin = SettingsUi.dp(context, 16);
                params.setMargins(margin, SettingsUi.dp(context, 8), margin, SettingsUi.dp(context, 8));
                parent.addView(box, index, params);
                return;
            }
            // Anywhere else the field sits over the top of the list, which moves its rows down by
            // the field's height, so the two never overlap and no other view has to move.
            listPaddingTop = list.getPaddingTop();
            parent.addView(box, index + 1, new ViewGroup.LayoutParams(
                    Math.max(1, list.getWidth()), ViewGroup.LayoutParams.WRAP_CONTENT));
            View.OnLayoutChangeListener follow = (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> place();
            list.addOnLayoutChangeListener(follow);
            box.addOnLayoutChangeListener(follow);
            place();
        }

        /** Keeps an overlaid field on the list's top edge, as wide as the list, with the rows under it. */
        private void place() {
            if (field == null || list == null || field.getParent() instanceof LinearLayout) return;
            field.setTranslationX(list.getLeft() - field.getLeft());
            field.setTranslationY(list.getTop() - field.getTop());
            ViewGroup.LayoutParams params = field.getLayoutParams();
            if (list.getWidth() > 0 && params.width != list.getWidth()) {
                params.width = list.getWidth();
                field.setLayoutParams(params);
            }
            int was = list.getPaddingTop();
            int top = listPaddingTop + fieldHeight();
            if (was == top) return;
            // A RecyclerView keeps the rows it laid out where they are when only its padding
            // changes: its layout manager anchors on the first row's old top. The rows of the
            // sheet's first frame stayed under the field until the keyboard made the list lay
            // out from scratch. While the list sits at its top, move them down with the padding.
            boolean atTop = !list.canScrollVertically(-1);
            list.setPadding(list.getPaddingLeft(), top, list.getPaddingRight(), list.getPaddingBottom());
            if (atTop && top > was) list.scrollBy(0, was - top);
        }

        /**
         * The field's height, measured at the list's width before its first layout, so the rows
         * make room for it in the frame the field first shows in.
         */
        private int fieldHeight() {
            if (field.getHeight() > 0) return field.getHeight();
            int width = Math.max(1, list.getWidth());
            field.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            return field.getMeasuredHeight();
        }

        void search(String typed) {
            try {
                query = typed == null ? "" : typed.trim();
                List<?> rows = data();
                if (rows == null) return;
                if (all == null) {
                    if (query.isEmpty()) return;
                    all = new ArrayList<>(rows);
                } else if (rows != shown) {
                    all = new ArrayList<>(rows);
                } else if (!same(rows, shownRows)) {
                    merge(rows);
                }
                apply();
            } catch (Throwable ex) {
                HookStatus.threw(FAMILY, "search", ex);
                Logger.printException(() -> "Collection search failed", ex);
            }
        }

        /** Hands the adapter the rows the search keeps, or every row once the field is empty. */
        private void apply() throws Exception {
            boolean custom = CollectionPicker.customizeSheet();
            List<Object> next = query.isEmpty() ? new ArrayList<>(all) : narrow(all, query);
            if (custom) {
                if (Settings.HIDE_CREATE_COLLECTION.get()) {
                    for (int i = next.size() - 1; i >= 0; i--) {
                        if (isCreate(next.get(i))) next.remove(i);
                    }
                }
                CollectionPicker.orderQuick(next);
            }
            applying = true;
            try {
                invoke(invoke(list, "getAdapter"), "setData", next);
            } finally {
                applying = false;
            }
            if (query.isEmpty() && !custom) {
                all = null;
                shown = null;
                shownRows = null;
            } else {
                shown = next;
                shownRows = new ArrayList<>(next);
            }
        }

        /**
         * Takes in rows TikTok changed under a search. A new list replaces the whole set. Rows
         * TikTok took out of ours leave it, and rows it put in join it after the row before them.
         */
        private void takeInChanges() throws Exception {
            if (applying || (all == null && !CollectionPicker.customizeSheet())) return;
            List<?> rows = data();
            if (rows == null || same(rows, shownRows)) return;
            if (all == null || rows != shown) {
                all = new ArrayList<>(rows);
            } else if (!same(rows, shownRows)) {
                merge(rows);
            } else {
                return;
            }
            list.post(() -> {
                try {
                    if (all != null) apply();
                } catch (Throwable ex) {
                    HookStatus.threw(FAMILY, "refresh", ex);
                }
            });
        }

        private void merge(List<?> rows) {
            Map<Object, Boolean> before = identities(shownRows);
            Map<Object, Boolean> now = identities(rows);
            List<Object> kept = new ArrayList<>(all.size());
            for (Object row : all) {
                if (!before.containsKey(row) || now.containsKey(row)) kept.add(row);
            }
            // Rows past the last one the list had already are the next page, which goes at the end
            // of the whole list. A row that came in between known ones goes right after the row
            // before it, like a collection made from the tile at the top.
            int lastKnown = -1;
            for (int index = 0; index < rows.size(); index++) {
                if (indexOf(kept, rows.get(index)) >= 0) lastKnown = index;
            }
            int at = 0;
            for (int position = 0; position < rows.size(); position++) {
                Object row = rows.get(position);
                int index = indexOf(kept, row);
                if (index >= 0) {
                    at = index + 1;
                } else if (position > lastKnown) {
                    kept.add(row);
                } else {
                    kept.add(at++, row);
                }
            }
            all = kept;
        }

        private static Map<Object, Boolean> identities(List<?> rows) {
            Map<Object, Boolean> set = new IdentityHashMap<>();
            for (Object row : rows) set.put(row, Boolean.TRUE);
            return set;
        }

        private static int indexOf(List<?> rows, Object row) {
            for (int index = 0; index < rows.size(); index++) {
                if (rows.get(index) == row) return index;
            }
            return -1;
        }

        private static boolean same(List<?> rows, List<?> other) {
            if (other == null || rows.size() != other.size()) return false;
            for (int index = 0; index < rows.size(); index++) {
                if (rows.get(index) != other.get(index)) return false;
            }
            return true;
        }

        private List<?> data() throws Exception {
            Object adapter = invoke(list, "getAdapter");
            Object rows = adapter == null ? null : invoke(adapter, "getData");
            return rows instanceof List ? (List<?>) rows : null;
        }

        EditText field() { return field; }
    }
}
