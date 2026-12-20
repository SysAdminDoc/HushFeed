/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import android.os.Handler;
import android.os.Looper;
import android.view.View;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.BlockAuthorOverlay;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Local, exact sticker matches in comments and replies (#640). */
public final class StickerFilter {
    private static final String FAMILY = "comment stickers";
    private static final int TRENDING_LIMIT = 2048;
    private static final Map<View, WeakReference<Object>> CELLS = new WeakHashMap<>();
    private static volatile Set<String> trending = Collections.emptySet();
    private static String saved;
    private static Set<String> blocked = Collections.emptySet();

    private StickerFilter() {}

    /** Only the final tab projection changes. Keep the original list for TikTok's data loaders. */
    public static List<?> panelTabs(List<?> tabs) {
        if (tabs == null || !Settings.HIDE_TRENDING_STICKER_TAB.get()) return tabs;
        ArrayList<Object> kept = new ArrayList<>(tabs.size());
        for (Object tab : tabs) {
            if (tab instanceof Enum && "POPULAR_STICKER".equals(((Enum<?>) tab).name())) continue;
            kept.add(tab);
        }
        if (kept.isEmpty() || kept.size() == tabs.size()) return tabs;
        HookStatus.bound(FAMILY, "trending tab hidden");
        return kept;
    }

    /** The same page arrives from the sticker store or its disk cache. No request of our own. */
    public static void trendingPage(List<?> items, int cursor) {
        if (items == null) return;
        try {
            Set<String> ids = new LinkedHashSet<>();
            for (Object item : items) {
                Object base = Reflect.readField(item, "stickerBase");
                if (base == null) continue;
                Object external = Reflect.readField(base, "thirdPartyStickerId");
                String id = validId(external) ? ((String) external).trim() : null;
                if (id == null) {
                    Object number = Reflect.readField(base, "id");
                    if (number instanceof Long && (Long) number > 0) id = number.toString();
                }
                if (id != null) ids.add(id);
                if (ids.size() >= TRENDING_LIMIT) break;
            }
            synchronized (StickerFilter.class) {
                if (cursor != 0) ids.addAll(trending);
                if (ids.equals(trending)) return;
                if (ids.size() > TRENDING_LIMIT) ids = new LinkedHashSet<>(
                        new ArrayList<>(ids).subList(0, TRENDING_LIMIT));
                trending = ids;
            }
            // A cached page can arrive before the switch is on. Only redraw active filters.
            if (!Settings.HIDE_TRENDING_STICKER_COMMENTS.get()) return;
            HookStatus.bound(FAMILY, "trending list");
            if (Looper.myLooper() == Looper.getMainLooper()) refresh();
            else new Handler(Looper.getMainLooper()).post(StickerFilter::refresh);
        } catch (RuntimeException failure) {
            Logger.printException(() -> "Could not read the trending stickers", failure);
        }
    }

    private static boolean validId(Object value) {
        if (!(value instanceof String)) return false;
        String id = ((String) value).trim();
        return !id.isEmpty() && id.length() <= 256 && !id.equals("0") && !id.equals("-1")
                && !id.equals("null") && id.indexOf(',') < 0 && id.indexOf('\n') < 0;
    }

    static String id(Object comment) {
        Object sticker = Reflect.property(comment, "getStickerStruct", "stickerStruct");
        return stickerId(sticker);
    }

    private static String stickerId(Object sticker) {
        Object value = Reflect.property(sticker, "getId", "id");
        return validId(value) ? ((String) value).trim() : null;
    }

    private static synchronized Set<String> blocked() {
        String raw = Settings.BLOCKED_STICKER_IDS.get();
        if (!raw.equals(saved)) {
            Set<String> ids = new LinkedHashSet<>();
            for (String part : raw.split("[,\n]")) {
                if (!part.trim().isEmpty()) ids.add(part.trim());
            }
            blocked = ids;
            saved = raw;
        }
        return blocked;
    }

    static boolean blocked(String id) {
        return blocked().contains(id);
    }

    /** Undo removes this one ID even if the list has changed since the tap. */
    static boolean change(String id, boolean hide) {
        Set<String> ids = new LinkedHashSet<>(blocked());
        if (hide) ids.add(id);
        else ids.remove(id);
        if (!BlockAuthorOverlay.saveAction(Settings.BLOCKED_STICKER_IDS, android.text.TextUtils.join(",", ids))) return false;
        refresh();
        return true;
    }

    static boolean active() {
        return Settings.HIDE_TRENDING_STICKER_COMMENTS.get() || !Settings.BLOCKED_STICKER_IDS.get().isEmpty();
    }

    static boolean matches(Object comment) {
        if (!active()) return false;
        Object sticker = Reflect.property(comment, "getStickerStruct", "stickerStruct");
        if (sticker == null) return false;
        String id = stickerId(sticker);
        if (id != null && blocked(id)) return true;
        if (!Settings.HIDE_TRENDING_STICKER_COMMENTS.get()) return false;
        if (id != null && trending.contains(id)) return true;
        Object origin = Reflect.property(sticker, "getStickerEnterMethod", "stickerEnterMethod");
        return "dm_popular_sticker_tab".equals(origin) || "favourite_tab_popular".equals(origin);
    }

    static boolean watches(View cell) {
        return active() || Settings.BLOCK_STICKER_FROM_COMMENT.get() || CELLS.containsKey(cell);
    }

    /** Keep only the current sticker bindings, so a block and Undo affect the open sheet too. */
    static boolean onCellBound(View cell, Object comment) {
        if ((!active() && !Settings.BLOCK_STICKER_FROM_COMMENT.get())
                || Reflect.property(comment, "getStickerStruct", "stickerStruct") == null) {
            CELLS.remove(cell);
            return false;
        }
        CELLS.put(cell, new WeakReference<>(comment));
        return matches(comment) && !CommentTools.isOwnComment(comment, CommentTools.signedInUserId());
    }

    private static void refresh() {
        for (View cell : new ArrayList<>(CELLS.keySet())) {
            WeakReference<Object> reference = CELLS.get(cell);
            Object comment = reference == null ? null : reference.get();
            if (comment != null) {
                TranslatedCommentFilter.onCellBound(cell, comment);
                CommentSearch.onCellBound(cell, comment);
            }
        }
    }
}
