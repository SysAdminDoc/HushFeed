/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.RectF;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.comment.CommentSearch;
import app.morphe.extension.tiktok.feed.TapOnlyCell;
import app.morphe.extension.tiktok.interaction.GestureActions;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.theme.OwnColor;

/**
 * Search in the bottom bar (#558): one more bottom tab, after TikTok's last one, that opens
 * TikTok's own search page the way its home screen Search shortcut does.
 *
 * <p>TikTok has no Search tab to turn on. Its tab keys name SEARCH, but no tab protocol stands
 * behind that key, and the server's tab layout fills exactly five spots. So the tab is a view of
 * Hushfeed's own in TikTok's bar. On 48.2.3 that bar is a horizontal LinearLayout that TikTok
 * clears and refills with one cell per tab, each 0 wide with a weight of 1. A sixth cell with the
 * same weight takes an even share, and TikTok's tabs keep their order and their child positions,
 * so Home, Friends, Inbox and Profile stay where TikTok's code looks for them.
 *
 * <p>Rides on {@link HomeTabSettingsShortcut}'s front window and layout passes: each pass puts the
 * cell back at the end of a bar TikTok rebuilt, and takes it out when the switch goes off,
 * Hushfeed is paused, or Search instead of Home already turns Home into the search button. Before
 * each frame the cell takes the look of an unselected TikTok tab beside it (where its icon and
 * name sit, the name's size, face and colour, and whether names show at all).
 */
public final class SearchBottomTab {
    private static WeakReference<Cell> added = new WeakReference<>(null);

    private SearchBottomTab() {
    }

    /**
     * Whether the tab shows. It needs the feed tab navigation hooks, which bring the main
     * activity's layout passes, and Search instead of Home makes it a second search button.
     */
    public static boolean isOn() {
        return SettingsStatus.feedNavigationEnabled && Settings.SEARCH_BOTTOM_TAB.get()
                && !Settings.SEARCH_INSTEAD_OF_HOME.get();
    }

    /** Called on each layout pass of the main activity in front. */
    static void apply(Activity activity) {
        try {
            Cell cell = added.get();
            LinearLayout bar = isOn() ? bar(FeedVisibility.homeTabView(activity)) : null;
            if (bar == null) {
                if (cell != null) detach(cell);
                return;
            }
            if (cell == null || cell.getContext() != activity) {
                if (cell != null) detach(cell);
                cell = new Cell(activity);
                added = new WeakReference<>(cell);
            }
            int at = bar.indexOfChild(cell);
            if (at >= 0 && onlyCellsAfter(bar, at)) return;
            // A rebuilt bar, or a tab TikTok added after this one: the cell goes back at the end.
            detach(cell);
            bar.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        } catch (Throwable error) {
            Logger.printException(() -> "Could not add the Search tab to the bottom bar", error);
        }
    }

    /**
     * Whether everything after [at] in [bar] is another Hushfeed cell. The extra button (#659)
     * sits after the Search tab, so the Search tab counts as in place there, and neither moves
     * the other on every pass.
     */
    static boolean onlyCellsAfter(LinearLayout bar, int at) {
        for (int i = at + 1; i < bar.getChildCount(); i++) {
            if (!(bar.getChildAt(i) instanceof Cell)) return false;
        }
        return true;
    }

    /** The bar the Home tab sits in, when it is the horizontal LinearLayout this was built for. */
    @Nullable
    static LinearLayout bar(@Nullable View home) {
        if (home == null) return null;
        ViewParent parent = home.getParent();
        if (!(parent instanceof LinearLayout)) return null;
        LinearLayout bar = (LinearLayout) parent;
        return bar.getOrientation() == LinearLayout.HORIZONTAL ? bar : null;
    }

    /** The main activity followed was destroyed: its bar goes with it, and so does the cell. */
    static void release() {
        Cell cell = added.get();
        if (cell != null) detach(cell);
        added = new WeakReference<>(null);
    }

    private static void detach(View cell) {
        ViewParent parent = cell.getParent();
        if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(cell);
    }

    /**
     * The Search tab, a magnifier over the name Search, or the extra button (#659), the page's
     * mark over its name, drawn like TikTok's tab beside it.
     */
    static class Cell extends FrameLayout implements TapOnlyCell, ViewTreeObserver.OnPreDrawListener {
        /** Which button this is, as {@link BottomBarLayout} calls it. */
        final String key;
        final ImageView icon;
        final TextView name;
        /** The Search tab's magnifier, or null on the extra button. */
        @Nullable
        final CommentSearch.SearchGlyphDrawable glyph;
        /** The extra button's mark, or null on the Search tab. */
        @Nullable
        final ShortcutGlyph shortcut;
        /** Set once TikTok's tab view turns out to have no icon or name getter, so frames cost nothing. */
        private boolean missing;
        /** Where a view of TikTok's tab shows, kept so a frame makes none. */
        private final RectF spot = new RectF();
        @Nullable
        private Class<?> modelType;
        @Nullable
        private Method iconGetter;
        @Nullable
        private Method titleGetter;

        Cell(Context context) {
            this(context, BottomBarLayout.SEARCH, new CommentSearch.SearchGlyphDrawable(context, Color.WHITE), null,
                    BottomTabLabels.nameOr(BottomBarLayout.SEARCH, L10n.t("Search")),
                    view -> GestureActions.openSearchPage(view.getContext()));
        }

        /** The extra button: [mark] over [label], and [click] to open its page. */
        Cell(Context context, String key, ShortcutGlyph mark, String label, OnClickListener click) {
            this(context, key, null, mark, label, click);
        }

        private Cell(Context context, String key, @Nullable CommentSearch.SearchGlyphDrawable glyph,
                @Nullable ShortcutGlyph shortcut, String label, OnClickListener click) {
            super(context);
            this.key = key;
            this.glyph = glyph;
            this.shortcut = shortcut;
            icon = new ImageView(context);
            icon.setImageDrawable(glyph != null ? glyph : shortcut);
            icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            name = new TextView(context);
            name.setText(label);
            name.setSingleLine(true);
            name.setGravity(Gravity.CENTER);
            name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(icon, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
            addView(name, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
            setContentDescription(label);
            setOnClickListener(click);
        }

        /** The mark's color where the tab beside it is {@code tab}. */
        int markColor(int tab) {
            return tab;
        }

        private int markColor() {
            if (glyph != null) return glyph.getColor();
            return shortcut != null ? shortcut.getColor() : 0;
        }

        private void paintMark(int color) {
            if (glyph != null) glyph.setColor(color);
            if (shortcut != null) shortcut.setColor(color);
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            getViewTreeObserver().addOnPreDrawListener(this);
        }

        @Override
        protected void onDetachedFromWindow() {
            getViewTreeObserver().removeOnPreDrawListener(this);
            super.onDetachedFromWindow();
        }

        /** Always lets the frame draw: a change made here shows on the next one. */
        @Override
        public boolean onPreDraw() {
            try {
                follow();
            } catch (Throwable error) {
                missing = true;
                Logger.printException(() -> "Could not draw the Search tab like TikTok's tabs", error);
            }
            return true;
        }

        /** Takes the look of a TikTok tab in the same bar, and says whether anything changed. */
        boolean follow() {
            if (missing) return false;
            ViewParent parent = getParent();
            if (!(parent instanceof ViewGroup)) return false;
            View model = model((ViewGroup) parent);
            if (model == null) return false;
            boolean changed = false;
            TextView title = textOf(model);
            if (title != null) {
                int color = title.getCurrentTextColor();
                // The reader's own color lies over TikTok's names, so it isn't in the one read here (#732).
                int own = OwnColor.of(Settings.COLOR_BOTTOM_BAR);
                if (own != 0) color = color & 0xFF000000 | own & 0xFFFFFF;
                if (name.getCurrentTextColor() != color) {
                    name.setTextColor(color);
                    changed = true;
                }
                int mark = markColor(color);
                if (markColor() != mark) {
                    paintMark(mark);
                    changed = true;
                }
                boolean placed = title.getHeight() > 0 && BottomBarHeight.drawnIn(title, model, spot);
                // A shorter bar draws TikTok's names smaller, with their text size as it was.
                float scale = placed ? spot.height() / title.getHeight() : 1f;
                float size = title.getTextSize() * scale;
                if (Math.abs(name.getTextSize() - size) > 0.01f) {
                    name.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
                    changed = true;
                }
                if (name.getTypeface() != title.getTypeface()) {
                    name.setTypeface(title.getTypeface());
                    changed = true;
                }
                changed |= copyLetters(title);
                // Hide the bottom tab names, or TikTok's own nameless bar, leaves the icon alone.
                int shown = title.getVisibility() == View.VISIBLE ? View.VISIBLE : View.GONE;
                if (name.getVisibility() != shown) {
                    name.setVisibility(shown);
                    changed = true;
                }
                if (placed) changed |= place(name, nameTop(title, scale), ViewGroup.LayoutParams.WRAP_CONTENT);
            }
            View theirs = viewOf(model, iconGetter);
            if (theirs != null && theirs.getWidth() > 0 && theirs.getHeight() > 0) {
                // With the tab names hidden TikTok's icon is drawn lower than it's laid out.
                if (BottomBarHeight.drawnIn(theirs, model, spot)) {
                    LayoutParams params = (LayoutParams) icon.getLayoutParams();
                    int width = Math.round(spot.width()), height = Math.round(spot.height());
                    if (params.width != width || params.height != height) {
                        params.width = width;
                        params.height = height;
                        icon.setLayoutParams(params);
                        changed = true;
                    }
                    changed |= place(icon, Math.round(spot.top), height);
                }
            }
            return changed;
        }

        /**
         * The rest of how TikTok's name is written: its letter spacing, the shadow it keeps over
         * a see-through bar, its font padding and how faded it is. Says whether anything changed.
         */
        private boolean copyLetters(TextView title) {
            boolean changed = false;
            if (name.getLetterSpacing() != title.getLetterSpacing()) {
                name.setLetterSpacing(title.getLetterSpacing());
                changed = true;
            }
            if (name.getShadowRadius() != title.getShadowRadius() || name.getShadowDx() != title.getShadowDx()
                    || name.getShadowDy() != title.getShadowDy() || name.getShadowColor() != title.getShadowColor()) {
                name.setShadowLayer(title.getShadowRadius(), title.getShadowDx(), title.getShadowDy(),
                        title.getShadowColor());
                changed = true;
            }
            if (name.getIncludeFontPadding() != title.getIncludeFontPadding()) {
                name.setIncludeFontPadding(title.getIncludeFontPadding());
                changed = true;
            }
            if (name.getAlpha() != title.getAlpha()) {
                name.setAlpha(title.getAlpha());
                changed = true;
            }
            return changed;
        }

        /**
         * Where the name's top goes so its baseline is TikTok's: their baseline where their name is
         * drawn, less our own baseline's depth once the name has been laid out at its new size.
         * Their top until then, which the next frame corrects.
         */
        private int nameTop(TextView title, float scale) {
            int theirs = title.getBaseline();
            int ours = name.getLayout() != null ? name.getBaseline() : -1;
            if (theirs < 0 || ours < 0) return Math.round(spot.top);
            return Math.round(spot.top + theirs * scale) - ours;
        }

        /** Puts {@code view} at {@code top} from the cell's top, across its middle. */
        private static boolean place(View view, int top, int height) {
            LayoutParams params = (LayoutParams) view.getLayoutParams();
            int gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            if (params.gravity == gravity && params.topMargin == top && params.height == height) return false;
            params.gravity = gravity;
            params.topMargin = top;
            params.height = height;
            view.setLayoutParams(params);
            return true;
        }

        /**
         * The TikTok tab to look like: the first one with an icon and a name that isn't selected,
         * since this tab never is, or the first one with both when every other is selected.
         */
        @Nullable
        private View model(ViewGroup bar) {
            View fallback = null;
            for (int i = 0; i < bar.getChildCount(); i++) {
                View tab = bar.getChildAt(i);
                // One taken off the bar has no width, and nothing in it to go by.
                if (tab == this || tab.getVisibility() != View.VISIBLE || !readable(tab)
                        || (tab.getWidth() == 0 && bar.getWidth() > 0)) continue;
                // TikTok's Create is the same kind of view with no name of its own (#855). With
                // Friends taken off it was the first unselected tab, and copying it left the name
                // in the plain text view's dark grey, at its own size and down at the cell's foot.
                // A name that's hidden still counts: it says this one hides too.
                TextView title = textOf(tab);
                if (title == null || title.getVisibility() == View.VISIBLE && TextUtils.isEmpty(title.getText())) {
                    continue;
                }
                if (!tab.isSelected()) return tab;
                if (fallback == null) fallback = tab;
            }
            return fallback;
        }

        /** Whether the tab view has TikTok's icon and name getters, read once per class. */
        private boolean readable(View tab) {
            Class<?> type = tab.getClass();
            if (type == modelType) return true;
            try {
                Method icon = type.getMethod("getTabIcon");
                Method title = type.getMethod("getTabTitleView");
                modelType = type;
                iconGetter = icon;
                titleGetter = title;
                return true;
            } catch (NoSuchMethodException other) {
                // TikTok's Create button, or a tab of another kind: not a model.
                return false;
            }
        }

        @Nullable
        private TextView textOf(View tab) {
            View title = viewOf(tab, titleGetter);
            return title instanceof TextView ? (TextView) title : null;
        }

        @Nullable
        private static View viewOf(View tab, @Nullable Method getter) {
            if (getter == null) return null;
            try {
                Object value = getter.invoke(tab);
                return value instanceof View ? (View) value : null;
            } catch (ReflectiveOperationException | IllegalArgumentException unreadable) {
                // A getter read off one kind of tab and asked of another answers nothing.
                return null;
            }
        }
    }

    @Nullable
    static Cell cellForTests() {
        return added.get();
    }

    static void resetForTests() {
        release();
    }
}
