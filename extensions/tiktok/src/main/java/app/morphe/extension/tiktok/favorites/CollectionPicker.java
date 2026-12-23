/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.favorites;

import android.view.View;

import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.settings.Settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class CollectionPicker {
    private CollectionPicker() {}

    public static int count() {
        return Setting.isPaused() ? 3 : Settings.QUICK_COLLECTION_COUNT.get();
    }

    public static int moreAt() { return count() + 1; }

    public static boolean openAll() { return Settings.OPEN_ALL_COLLECTIONS.get(); }

    public static void hideCreate(View view) {
        if (view != null && Settings.HIDE_CREATE_COLLECTION.get()) view.setVisibility(View.GONE);
    }

    /**
     * Whether Profile > Favorites > Collections starts with its create row (#783). TikTok puts it
     * first when the list is yours, and {@code mine} is that answer.
     */
    public static int createRow(int mine) {
        return Settings.HIDE_CREATE_COLLECTION.get() ? 0 : mine;
    }

    static boolean customizeSheet() {
        return !Setting.isPaused() && (Settings.HIDE_CREATE_COLLECTION.get()
                || !Settings.COLLECTION_ORDER.get().trim().isEmpty());
    }

    /** Only reorder TikTok's local copy. The same collection objects still handle the taps. */
    public static void orderQuick(List<Object> rows) {
        if (Setting.isPaused() || rows == null || rows.size() < 2) return;
        String order = Settings.COLLECTION_ORDER.get().trim();
        if (order.isEmpty()) return;
        Map<String, Integer> positions = new HashMap<>();
        for (String text : order.split("[|\\n]")) {
            String name = text.trim().toLowerCase(Locale.ROOT);
            if (!name.isEmpty() && !positions.containsKey(name)) positions.put(name, positions.size());
        }
        if (positions.isEmpty()) return;

        // Sort only named collections, leaving any unrelated controls in their own slots.
        List<Integer> slots = new ArrayList<>();
        List<Object> named = new ArrayList<>();
        Map<Object, Integer> rank = new java.util.IdentityHashMap<>();
        for (int i = 0; i < rows.size(); i++) {
            Object row = rows.get(i);
            String name = CollectionSheetSearch.nameOf(row);
            if (name == null) continue;
            Integer index = positions.get(name.trim().toLowerCase(Locale.ROOT));
            rank.put(row, index == null ? positions.size() : index);
            slots.add(i);
            named.add(row);
        }
        Collections.sort(named, (a, b) -> Integer.compare(rank.get(a), rank.get(b)));
        for (int i = 0; i < named.size(); i++) rows.set(slots.get(i), named.get(i));
    }
}
