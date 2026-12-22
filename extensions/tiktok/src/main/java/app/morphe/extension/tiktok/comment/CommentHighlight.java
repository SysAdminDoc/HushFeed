/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.View;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Highlighted commenters (#763): comments and replies by the usernames on the reader's list get a
 * colored edge and a light tint in every comment section.
 *
 * <p>The mark is drawn in the row's overlay, over whatever TikTok put there, so the row's own
 * background, its press and the flash TikTok gives a comment it scrolls to are left as they are.
 * A recycled row loses the mark on the bind that hands it someone else's comment.
 */
public final class CommentHighlight {
    /** The edge's width in dp, and how much of the accent lies over the rest of the row. */
    private static final float EDGE_DP = 3f;
    private static final int TINT_ALPHA = 0x1C;

    private static final Map<View, Mark> MARKS = new WeakHashMap<>();
    /** What each row on screen shows, so a change to the list reaches the open comments. */
    private static final Map<View, WeakReference<Object>> CELLS = new WeakHashMap<>();
    private static volatile String cachedRaw;
    private static volatile Set<String> cachedNames = Collections.emptySet();

    private CommentHighlight() {}

    /** Whether a bind has anything to do here: someone is listed, or a row still wears a mark. */
    static boolean watches() {
        return OneCommenter.offered() || !names().isEmpty() || !MARKS.isEmpty();
    }

    static void onCellBound(View cell, Object comment) {
        try {
            CELLS.put(cell, new WeakReference<>(comment));
            mark(cell, comment);
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not highlight a comment", failure);
        }
    }

    /** Goes over the rows on screen again, after the list changed. */
    public static void refresh() {
        for (Map.Entry<View, WeakReference<Object>> row : new ArrayList<>(CELLS.entrySet())) {
            Object comment = row.getValue().get();
            if (row.getKey() != null) mark(row.getKey(), comment);
        }
    }

    static boolean listed(String username) {
        String name = plain(username);
        return !name.isEmpty() && names().contains(name);
    }

    /** Puts a username on the list or takes it off, and shows it right away. */
    static void change(String username, boolean add) {
        String name = plain(username);
        if (name.isEmpty()) return;
        Set<String> names = new LinkedHashSet<>(names());
        if (!(add ? names.add(name) : names.remove(name))) return;
        Settings.HIGHLIGHTED_COMMENTERS.save(TextUtils.join(", ", names));
        refresh();
    }

    private static void mark(View cell, Object comment) {
        Object user = comment == null || names().isEmpty() ? null : Reflect.property(comment, "getUser", "user");
        boolean wanted = user != null && listed(Reflect.string(user, "getUniqueId", "uniqueId"));
        Mark mark = MARKS.get(cell);
        if (wanted == (mark != null)) return;
        if (wanted) {
            mark = new Mark(cell);
            MARKS.put(cell, mark);
            cell.getOverlay().add(mark);
        } else {
            MARKS.remove(cell);
            cell.getOverlay().remove(mark);
        }
        cell.invalidate();
    }

    /** The list as TikTok writes usernames: no @, in lower case. */
    private static Set<String> names() {
        String raw = Settings.HIGHLIGHTED_COMMENTERS.get();
        if (raw == null) raw = "";
        if (!raw.equals(cachedRaw)) {
            Set<String> names = new LinkedHashSet<>();
            for (String part : raw.split(",")) {
                String name = plain(part);
                if (!name.isEmpty()) names.add(name);
            }
            cachedNames = names;
            cachedRaw = raw;
        }
        return cachedNames;
    }

    private static String plain(String username) {
        if (username == null) return "";
        String name = username.trim();
        if (name.startsWith("@")) name = name.substring(1).trim();
        return name.toLowerCase(Locale.ROOT);
    }

    /** The edge on the side the row starts at, and the tint. Sized from the row as it draws. */
    static final class Mark extends Drawable {
        private final WeakReference<View> row;
        private final Paint paint = new Paint();

        Mark(View row) {
            this.row = new WeakReference<>(row);
        }

        @Override public void draw(Canvas canvas) {
            View view = row.get();
            if (view == null || view.getWidth() == 0 || view.getHeight() == 0) return;
            int accent = SettingsUi.accentOn(SettingsUi.isDarkContext(view.getContext()));
            float width = view.getWidth();
            float height = view.getHeight();
            float edge = SettingsUi.strokePx(view.getContext(), EDGE_DP);
            boolean fromRight = view.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            paint.setColor((accent & 0x00FFFFFF) | (TINT_ALPHA << 24));
            canvas.drawRect(0, 0, width, height, paint);
            paint.setColor(accent);
            canvas.drawRect(fromRight ? width - edge : 0, 0, fromRight ? width : edge, height, paint);
        }

        @Override public void setAlpha(int alpha) {}

        @Override public void setColorFilter(ColorFilter filter) {}

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
