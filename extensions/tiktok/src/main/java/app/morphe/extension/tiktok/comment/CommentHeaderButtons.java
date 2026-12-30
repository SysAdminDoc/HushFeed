/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import android.app.Activity;
import android.os.Build;
import android.text.Layout;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceIdCache;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.settings.Settings;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

/**
 * Hides the close and expand buttons at the top of the comments, one switch each (#371). The
 * magnifier over the shrunken video above them is a separate view TikTok shows from its own
 * method, which {@code HIDE_FEED_SEARCH_BUTTON} hides through
 * {@code FeatureControls.shrinkVideoSearchIconShown}.
 *
 * <p>The count bar's bind hands its root here. The buttons sit in the row laid over the bar's
 * container, so each one is looked up by id through the bar's nearest ancestors. A hidden button
 * goes GONE, which lets the buttons beside it take its place, and comes back as it was when its
 * switch is turned off. TikTok sets both buttons' visibility again as the panel changes, so the
 * switches are read again on every layout of the panel while it is attached.
 *
 * <p>The same layouts keep the suggested-search banner clear of the translate button (#479).
 * TikTok sizes the banner to clear the close and expand buttons but never its translate icon, so
 * with Translate button in comments on the banner's text ran under the icon. The banner has two
 * homes. The older header anchor puts it in a holder in the button row, laid out to the start of
 * the expand button, which then ends at the icon instead (BannerFit). The newer top bar puts it in
 * holders in the comment column under the row, with an end margin TikTok works out from the
 * buttons, which grows by however far the holder still reaches past the icon (HolderFit).
 *
 * <p>They also keep the comment filter icon off the translate icon (#558). 48.2.3 lays both out
 * to the start of the expand button with the same margin, so when TikTok shows its filter icon
 * (its newest-first sort, for accounts in that test) and the translate icon shows too, the filter
 * covers translate. The icons that show are lined up toward the title instead (IconLine). The
 * filter TikTok actually shows is another one, though: the bar's own layout puts a filter icon
 * at the end of its title row, CommentPageActionBarAssem finds that one first, and the row ends
 * where the expand button starts, so it covers translate from outside the expand button's row.
 * Its end margin grows the way a banner holder's does (HolderFit), which puts it to the start of
 * the translate icon.
 *
 * <p>And they keep the bar's title, with the arrow that opens the sort menu from it, out from
 * under the expand button (#449, TitleFit).
 */
public final class CommentHeaderButtons {
    /**
     * TikTok's ids, read from the 47.9.3 action bar layout: the close X (CommentPageActionBarAssem)
     * and the expand chevron, which DefaultCommentPageContainerFragment shows only to accounts in
     * the {@code comment_panel_full_page} experiment.
     */
    static final String CLOSE_BUTTON_ID = "48.4.2:e9k";
    static final String EXPAND_BUTTON_ID = "48.4.2:k6a";
    /**
     * The newer top bar's two banner holders in the comment column, both of the 47.9.3 comment
     * panel layout and kept as ViewGroups by CommentPageActionBarAssem: the top bar's own and the
     * one the suggested search lands in.
     */
    static final String TOP_BAR_HOLDER_ID = "48.4.2:h0f";
    static final String SUGGESTION_HOLDER_ID = "48.4.2:h2i";
    /**
     * The comment filter icon at the end of the bar's title row (48.2.3's a4s layout). The expand
     * button's row has one with the same id, but CommentPageActionBarAssem looks the id up from
     * the bar (or the fragment's root, which reaches the bar first) and shows the title row's.
     */
    static final String FILTER_ICON_ID = "48.4.2:h1p";
    /** How many of the bar's ancestors are searched for a button: bar slot, column, container. */
    private static final int DEPTH = 4;
    private static final ResourceIdCache RESOURCE_IDS = new ResourceIdCache();
    private static final WeakHashMap<View, WeakReference<Binding>> BINDINGS = new WeakHashMap<>();

    private CommentHeaderButtons() {
    }

    /** Called for each count bar bind, compact header or not. Never throws. */
    static void onHeaderBound(View bar) {
        try {
            if (bar == null) return;
            WeakReference<Binding> existing = BINDINGS.get(bar);
            Binding binding = existing == null ? null : existing.get();
            if (binding == null) {
                // Bound with every switch off too: TikTok keeps a built panel and never binds it
                // again, so a switch turned on later is only seen by this panel's next layout.
                binding = new Binding(bar);
                BINDINGS.put(bar, new WeakReference<>(binding));
                bar.addOnAttachStateChangeListener(binding);
            }
            binding.watch();
            // The hook runs before TikTok fills the bar in, so apply once it has.
            bar.post(binding);
        } catch (Exception error) {
            Logger.printException(() -> "Could not bind the comment header buttons", error);
        }
    }

    /** Closes the comments if they're open, through TikTok's own X, hidden or not, or with Back. */
    public static boolean closeComments(Activity activity) {
        View sheet = activity == null ? null : FeedVisibility.openCommentSheet(activity);
        if (sheet == null) return false;
        int id = RESOURCE_IDS.resolve(activity.getResources(), activity.getPackageName(), CLOSE_BUTTON_ID, false);
        View close = id == 0 ? null : findIn(sheet, id);
        if (close == null || !close.callOnClick()) activity.onBackPressed();
        return true;
    }

    static void resolveForTests(String name, int id) {
        RESOURCE_IDS.putForTests(Utils.getContext().getPackageName(), name, id);
    }

    /** One button: which one it is, its switch, the view once found and how TikTok had it. */
    private static final class Button {
        final boolean close;
        final BooleanSetting setting;
        WeakReference<View> view;
        boolean searched, hidden;
        int visibility;

        Button(boolean close, BooleanSetting setting) {
            this.close = close;
            this.setting = setting;
        }

        void apply(View bar) {
            View button = view == null ? null : view.get();
            if (button == null && !searched && bar.isAttachedToWindow()) {
                // The buttons are inflated with the panel, so one search per attach finds them.
                searched = true;
                button = findIn(bar, RESOURCE_IDS.resolve(bar.getResources(), bar.getContext().getPackageName(),
                        close ? CLOSE_BUTTON_ID : EXPAND_BUTTON_ID, false));
                view = button == null ? null : new WeakReference<>(button);
            }
            if (button == null) return;
            if (setting.get()) {
                if (button.getVisibility() == View.GONE) return;
                // TikTok's own state, kept each time it shows the button again.
                visibility = button.getVisibility();
                hidden = true;
                button.setVisibility(View.GONE);
            } else {
                restore();
            }
        }

        void restore() {
            View button = view == null ? null : view.get();
            if (hidden && button != null && button.getVisibility() == View.GONE) button.setVisibility(visibility);
            hidden = false;
        }

        void forget() {
            searched = false;
        }
    }

    /**
     * The banner's holder in the expand button's row: the child as wide as the row that TikTok
     * lays out to the start of the expand button (its layout says so for {@code es6}, which is
     * found by that rule rather than by name). An icon that row shows to the start of the expand
     * button (the translate icons) moves the holder's end to that icon, and the holder gets
     * TikTok's own rule back once no icon shows or the switch is off.
     */
    private static final class BannerFit {
        WeakReference<View> holder;
        int tiktoksAnchor;

        void apply(View expand, View icon) {
            if (expand == null || !(expand.getParent() instanceof RelativeLayout)) return;
            RelativeLayout row = (RelativeLayout) expand.getParent();
            int expandId = expand.getId();
            View banner = holder == null ? null : holder.get();
            for (int i = 0; banner == null && i < row.getChildCount(); i++) {
                View child = row.getChildAt(i);
                if (child == expand || !(child.getLayoutParams() instanceof RelativeLayout.LayoutParams)) continue;
                RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) child.getLayoutParams();
                if (params.width == ViewGroup.LayoutParams.MATCH_PARENT && startOf(params, row) == expandId) banner = child;
            }
            if (banner == null || !(banner.getLayoutParams() instanceof RelativeLayout.LayoutParams)) return;
            RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) banner.getLayoutParams();
            if (holder == null || holder.get() != banner) {
                holder = new WeakReference<>(banner);
                tiktoksAnchor = startOf(params, row);
            }
            int anchor = Settings.COMMENT_TRANSLATE_BUTTON.get() && icon != null ? icon.getId() : tiktoksAnchor;
            if (startOf(params, row) == anchor) return;
            params.addRule(RelativeLayout.START_OF, anchor);
            banner.setLayoutParams(params);
        }

        void restore() {
            View banner = holder == null ? null : holder.get();
            if (banner == null || !(banner.getLayoutParams() instanceof RelativeLayout.LayoutParams)
                    || !(banner.getParent() instanceof View)) return;
            RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) banner.getLayoutParams();
            if (startOf(params, (View) banner.getParent()) == tiktoksAnchor) return;
            params.addRule(RelativeLayout.START_OF, tiktoksAnchor);
            banner.setLayoutParams(params);
        }
    }

    /**
     * The view a child is laid out to the start of. Once its row has laid out, RelativeLayout
     * keeps a start rule only as the left (or, right to left, right) rule it resolved it to, and
     * reads 0 for the start rule itself.
     */
    static int startOf(RelativeLayout.LayoutParams params, View row) {
        int start = params.getRule(RelativeLayout.START_OF);
        if (start != 0) return start;
        return params.getRule(row.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
                ? RelativeLayout.RIGHT_OF : RelativeLayout.LEFT_OF);
    }

    /**
     * One of the top bar's banner holders, or the title row's filter icon. TikTok's own end margin
     * is kept each time TikTok sets one; while the fit is on and the translate icon shows in the
     * same band of the screen, the margin grows by however far the view would still reach past the
     * icon's start, and it goes back to TikTok's once no icon shows, the fit is off or the panel
     * detaches. The holders fit while the translate switch is on (#479), the filter icon while
     * Hushfeed isn't paused (#558). A view in the expand button's own row is IconLine's.
     */
    private static final class HolderFit {
        static final int TOP_BAR = 0, SUGGESTION = 1, FILTER = 2;
        final int kind;
        final boolean translateSwitch;
        WeakReference<View> view;
        boolean searched;
        int tiktoks, written = -1;

        HolderFit(int kind) {
            this.kind = kind;
            this.translateSwitch = kind != FILTER;
        }

        void apply(View bar, View icon) {
            View holder = view == null ? null : view.get();
            if (holder == null && !searched && bar.isAttachedToWindow()) {
                searched = true;
                holder = findIn(bar, RESOURCE_IDS.resolve(bar.getResources(), bar.getContext().getPackageName(),
                        kind == TOP_BAR ? TOP_BAR_HOLDER_ID : kind == SUGGESTION ? SUGGESTION_HOLDER_ID : FILTER_ICON_ID, false));
                view = holder == null ? null : new WeakReference<>(holder);
            }
            if (holder == null || !(holder.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return;
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) holder.getLayoutParams();
            int current = params.getMarginEnd();
            // A margin other than the last one written here is TikTok's (or the first look).
            if (current != written) tiktoks = current;
            int target = tiktoks;
            boolean on = translateSwitch ? Settings.COMMENT_TRANSLATE_BUTTON.get() : !Setting.isPaused();
            if (on && icon != null && holder.getParent() != icon.getParent()
                    && holder.isShown() && holder.getHeight() > 0) {
                int[] at = new int[2], iconAt = new int[2];
                holder.getLocationInWindow(at);
                icon.getLocationInWindow(iconAt);
                boolean sameBand = at[1] < iconAt[1] + icon.getHeight() && iconAt[1] < at[1] + holder.getHeight();
                // How far the holder's end, with TikTok's margin, reaches past the icon's start.
                int added = current - tiktoks;
                int reach = holder.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
                        ? iconAt[0] + icon.getWidth() - (at[0] - added)
                        : at[0] + holder.getWidth() + added - iconAt[0];
                if (sameBand && reach > 0) target = tiktoks + reach;
            }
            if (target == current) return;
            params.setMarginEnd(target);
            written = target;
            holder.setLayoutParams(params);
        }

        void restore() {
            View holder = view == null ? null : view.get();
            if (written >= 0 && holder != null && holder.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) holder.getLayoutParams();
                if (params.getMarginEnd() == written) {
                    params.setMarginEnd(tiktoks);
                    holder.setLayoutParams(params);
                }
            }
            written = -1;
        }

        void forget() {
            searched = false;
        }
    }

    /**
     * The bar's title row (48.2.3's aid layout): a row as wide as the bar that centers the
     * "N comments" title and, where the sort menu opens from the title, the small arrow beside
     * it. TikTok lays its buttons over the row and sizes nothing in it around the expand button,
     * so a longer title (a sort picked: Most recent comments, With media) ran under the expand
     * chevron, and the arrow under the chevron took no taps (#449). While the expand button shows
     * and the row's content would cross the start of the first button, the row's end padding
     * grows to that button and the content centers in the room that is left. A title too long
     * even for that room gives up the width it is over by, on one line with an ellipsis, so the
     * arrow stays in reach. TikTok's padding, weights and lines come back once the content fits,
     * the expand button goes, Hushfeed is paused or the panel detaches. A row whose title TikTok
     * already sizes by weight (the title panel's) is left as it is.
     */
    private static final class TitleFit {
        /** A view given a weight so it shrinks, and the weight TikTok had on it. */
        private static final class Squeezed {
            final WeakReference<View> view;
            final float tiktoks;

            Squeezed(View view, float tiktoks) {
                this.view = new WeakReference<>(view);
                this.tiktoks = tiktoks;
            }
        }

        WeakReference<LinearLayout> row;
        boolean searched;
        int tiktoks, written = -1;
        final List<Squeezed> squeezed = new ArrayList<>();
        /** The title put on one line, with the lines, height and ellipsis TikTok had on it. */
        WeakReference<TextView> shortened;
        int maxLines, maxHeight;
        TextUtils.TruncateAt ellipsize;

        void apply(View bar, View expand, View icon) {
            LinearLayout titleRow = row == null ? null : row.get();
            if (titleRow == null && !searched && bar.isAttachedToWindow()) {
                searched = true;
                titleRow = titleRowOf(bar);
                row = titleRow == null ? null : new WeakReference<>(titleRow);
            }
            if (titleRow == null) return;
            TextView title = titleOf(titleRow);
            int current = titleRow.getPaddingEnd();
            // A padding other than the last one written here is TikTok's (or the first look).
            if (current != written) tiktoks = current;
            int target = tiktoks;
            boolean squeeze = false;
            View stop = icon != null ? icon : expand;
            if (!Setting.isPaused() && title != null && (!squeezed.isEmpty() || !sizedByWeight(title))
                    && expand != null && expand.isShown() && stop.isShown()
                    && titleRow.isShown() && titleRow.getWidth() > 0) {
                int[] at = new int[2], stopAt = new int[2];
                titleRow.getLocationInWindow(at);
                stop.getLocationInWindow(stopAt);
                boolean sameBand = at[1] < stopAt[1] + stop.getHeight() && stopAt[1] < at[1] + titleRow.getHeight();
                int width = titleRow.getWidth();
                // The room from the row's start edge to the start of the button.
                int room = titleRow.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
                        ? at[0] + width - (stopAt[0] + stop.getWidth())
                        : stopAt[0] - at[0];
                if (sameBand && room > 0 && room < width) {
                    int start = titleRow.getPaddingStart();
                    int content = contentWidth(titleRow, title);
                    // Where the content ends as TikTok lays it out, from the row's start edge.
                    int end = centers(titleRow)
                            ? start + (width - start - tiktoks + content + 1) / 2
                            : start + content;
                    if (end > room) {
                        target = Math.max(tiktoks, width - room);
                        squeeze = content > room - start;
                    }
                }
            }
            if (target != current) {
                titleRow.setPaddingRelative(titleRow.getPaddingStart(), titleRow.getPaddingTop(),
                        target, titleRow.getPaddingBottom());
                written = target;
            }
            if (squeeze) squeeze(titleRow, title);
            else release();
        }

        /** The title, and the holder TikTok may wrap it and the arrow in, shrink by weight. */
        private void squeeze(LinearLayout titleRow, TextView title) {
            if (!squeezed.isEmpty()) return;
            View view = title;
            while (view != null && view != titleRow) {
                if (view.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                    LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) view.getLayoutParams();
                    squeezed.add(new Squeezed(view, params.weight));
                    params.weight = 1f;
                    view.setLayoutParams(params);
                }
                view = view.getParent() instanceof View ? (View) view.getParent() : null;
            }
            shortened = new WeakReference<>(title);
            maxLines = title.getMaxLines();
            maxHeight = title.getMaxHeight();
            ellipsize = title.getEllipsize();
            title.setMaxLines(1);
            title.setEllipsize(TextUtils.TruncateAt.END);
        }

        private void release() {
            for (Squeezed one : squeezed) {
                View view = one.view.get();
                if (view == null || !(view.getLayoutParams() instanceof LinearLayout.LayoutParams)) continue;
                LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) view.getLayoutParams();
                if (params.weight != 1f) continue;
                params.weight = one.tiktoks;
                view.setLayoutParams(params);
            }
            squeezed.clear();
            TextView title = shortened == null ? null : shortened.get();
            if (title != null) {
                if (maxLines > 0) title.setMaxLines(maxLines);
                else title.setMaxHeight(maxHeight);
                title.setEllipsize(ellipsize);
            }
            shortened = null;
        }

        void restore() {
            LinearLayout titleRow = row == null ? null : row.get();
            if (written >= 0 && titleRow != null && titleRow.getPaddingEnd() == written) {
                titleRow.setPaddingRelative(titleRow.getPaddingStart(), titleRow.getPaddingTop(),
                        tiktoks, titleRow.getPaddingBottom());
            }
            written = -1;
            release();
        }

        void forget() {
            searched = false;
        }
    }

    /** The bar's title row: its first child that lies flat and starts with the title. */
    static LinearLayout titleRowOf(View bar) {
        if (!(bar instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) bar;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof LinearLayout && ((LinearLayout) child).getOrientation() == LinearLayout.HORIZONTAL
                    && titleOf((LinearLayout) child) != null) return (LinearLayout) child;
        }
        return null;
    }

    /** The title a row starts with: straight in the row, or first in the holder TikTok wraps it in. */
    static TextView titleOf(LinearLayout row) {
        if (row.getChildCount() == 0) return null;
        View first = row.getChildAt(0);
        if (first instanceof TextView) return (TextView) first;
        if (first instanceof LinearLayout && ((LinearLayout) first).getChildCount() > 0
                && ((LinearLayout) first).getChildAt(0) instanceof TextView) {
            return (TextView) ((LinearLayout) first).getChildAt(0);
        }
        return null;
    }

    private static boolean sizedByWeight(TextView title) {
        return title.getLayoutParams() instanceof LinearLayout.LayoutParams
                && ((LinearLayout.LayoutParams) title.getLayoutParams()).weight > 0;
    }

    /** Whether a row centers its content. Below API 24 a row can't be asked, and TikTok's centers. */
    private static boolean centers(LinearLayout row) {
        if (Build.VERSION.SDK_INT < 24) return true;
        return (row.getGravity() & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.CENTER_HORIZONTAL;
    }

    /**
     * How wide a title row's content is with nothing holding the title in: the title's whole text
     * with its padding, plus every other view that shows, at the width it has, and their margins.
     */
    static int contentWidth(ViewGroup group, TextView title) {
        int width = 0;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() == View.GONE) continue;
            if (child.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) child.getLayoutParams();
                width += params.leftMargin + params.rightMargin;
            }
            if (child == title) {
                width += (int) Math.ceil(Layout.getDesiredWidth(title.getText(), title.getPaint()))
                        + title.getCompoundPaddingLeft() + title.getCompoundPaddingRight();
            } else if (child instanceof ViewGroup && title.getParent() == child) {
                width += child.getPaddingLeft() + child.getPaddingRight() + contentWidth((ViewGroup) child, title);
            } else {
                width += child.getWidth();
            }
        }
        return width;
    }

    /**
     * The icons the expand button's row lays out to the start of that button: the translate icons
     * and, on 48.2.3, the comment filter icon, all with TikTok's same rule and margin, so two that
     * show at once sit on one spot. Each icon that shows is laid out to the start of the one that
     * shows before it in the row, which leaves translate where it was and puts the filter to its
     * start. An icon gets TikTok's rule back once no icon before it shows, while Hushfeed is
     * paused and when the panel detaches. RelativeLayout passes a rule on a hidden view on to that
     * view's own rule, so an icon still laid out to the start of one that just went away stays
     * where TikTok put it until the next layout.
     */
    private static final class IconLine {
        /** One icon, the rule TikTok gave it and the one written here (0 while it has TikTok's). */
        private static final class Slot {
            final WeakReference<View> icon;
            int tiktoks, written;

            Slot(View icon) {
                this.icon = new WeakReference<>(icon);
            }
        }

        final List<Slot> slots = new ArrayList<>();

        void apply(View expand) {
            if (expand == null || !(expand.getParent() instanceof RelativeLayout)) return;
            RelativeLayout row = (RelativeLayout) expand.getParent();
            boolean paused = Setting.isPaused();
            int before = 0;
            for (int i = 0; i < row.getChildCount(); i++) {
                View child = row.getChildAt(i);
                if (!isRowIcon(child, expand)) continue;
                RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) child.getLayoutParams();
                Slot slot = slotOf(child);
                int current = startOf(params, row);
                // A rule other than the one written here is TikTok's (or the first look).
                if (slot.written == 0 || current != slot.written) {
                    slot.tiktoks = current;
                    slot.written = 0;
                }
                if (slot.tiktoks != expand.getId()) continue;
                boolean shows = child.getVisibility() == View.VISIBLE;
                int target = shows && before != 0 && !paused ? before : slot.tiktoks;
                if (shows) before = child.getId();
                if (current == target) continue;
                params.addRule(RelativeLayout.START_OF, target);
                child.setLayoutParams(params);
                slot.written = target == slot.tiktoks ? 0 : target;
            }
        }

        void restore() {
            for (Slot slot : slots) {
                View icon = slot.icon.get();
                if (slot.written != 0 && icon != null && icon.getParent() instanceof View
                        && icon.getLayoutParams() instanceof RelativeLayout.LayoutParams) {
                    RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) icon.getLayoutParams();
                    if (startOf(params, (View) icon.getParent()) == slot.written) {
                        params.addRule(RelativeLayout.START_OF, slot.tiktoks);
                        icon.setLayoutParams(params);
                    }
                }
                slot.written = 0;
            }
        }

        private Slot slotOf(View icon) {
            for (int i = slots.size() - 1; i >= 0; i--) {
                View known = slots.get(i).icon.get();
                if (known == icon) return slots.get(i);
                if (known == null) slots.remove(i);
            }
            Slot slot = new Slot(icon);
            slots.add(slot);
            return slot;
        }
    }

    /** An icon of the expand button's row that is laid out beside other views, not the banner holder. */
    private static boolean isRowIcon(View child, View expand) {
        return child != expand && child instanceof ImageView && child.getId() != View.NO_ID
                && child.getLayoutParams() instanceof RelativeLayout.LayoutParams
                && child.getLayoutParams().width != ViewGroup.LayoutParams.MATCH_PARENT;
    }

    /**
     * The icon the expand button's row shows farthest to the start of that button, or null: the
     * translate icon, or the filter icon IconLine put to its start.
     */
    static View rowIcon(View expand) {
        if (expand == null || !(expand.getParent() instanceof RelativeLayout)) return null;
        RelativeLayout row = (RelativeLayout) expand.getParent();
        View icon = null;
        int anchor = expand.getId();
        for (int step = 0; step < row.getChildCount(); step++) {
            View next = null;
            for (int i = 0; next == null && i < row.getChildCount(); i++) {
                View child = row.getChildAt(i);
                if (child != icon && isRowIcon(child, expand) && child.getVisibility() == View.VISIBLE
                        && startOf((RelativeLayout.LayoutParams) child.getLayoutParams(), row) == anchor) next = child;
            }
            if (next == null) break;
            icon = next;
            anchor = next.getId();
        }
        return icon;
    }

    /** The view with that id in the bar or its nearest ancestors, or null (also for id 0). */
    private static View findIn(View bar, int id) {
        if (id == 0) return null;
        View own = bar.findViewById(id);
        if (own != null) return own;
        ViewParent parent = bar.getParent();
        for (int depth = 0; depth < DEPTH && parent instanceof ViewGroup; depth++) {
            View found = ((ViewGroup) parent).findViewById(id);
            if (found != null) return found;
            parent = parent.getParent();
        }
        return null;
    }

    private static final class Binding implements Runnable, View.OnAttachStateChangeListener,
            ViewTreeObserver.OnGlobalLayoutListener {
        final WeakReference<View> bar;
        final Button[] buttons = {
                new Button(true, Settings.HIDE_COMMENT_CLOSE_BUTTON),
                new Button(false, Settings.HIDE_COMMENT_EXPAND_BUTTON),
        };
        final IconLine iconLine = new IconLine();
        final BannerFit bannerFit = new BannerFit();
        final HolderFit[] holderFits = {
                new HolderFit(HolderFit.TOP_BAR),
                new HolderFit(HolderFit.SUGGESTION),
                new HolderFit(HolderFit.FILTER),
        };
        final TitleFit titleFit = new TitleFit();
        ViewTreeObserver observer;

        Binding(View view) {
            bar = new WeakReference<>(view);
        }

        void watch() {
            View view = bar.get();
            if (view == null || !view.isAttachedToWindow() || observer != null) return;
            observer = view.getViewTreeObserver();
            observer.addOnGlobalLayoutListener(this);
        }

        void unwatch() {
            if (observer != null && observer.isAlive()) observer.removeOnGlobalLayoutListener(this);
            observer = null;
        }

        @Override public void run() {
            View view = bar.get();
            if (view == null) return;
            try {
                for (Button button : buttons) button.apply(view);
                View expand = buttons[1].view == null ? null : buttons[1].view.get();
                iconLine.apply(expand);
                View icon = rowIcon(expand);
                bannerFit.apply(expand, icon);
                for (HolderFit fit : holderFits) fit.apply(view, icon);
                titleFit.apply(view, expand, icon);
            } catch (Exception error) {
                unwatch();
                for (Button button : buttons) button.restore();
                iconLine.restore();
                bannerFit.restore();
                for (HolderFit fit : holderFits) fit.restore();
                titleFit.restore();
                Logger.printException(() -> "Could not hide a comment header button", error);
            }
        }

        @Override public void onGlobalLayout() { run(); }

        @Override public void onViewAttachedToWindow(View view) {
            for (Button button : buttons) button.forget();
            for (HolderFit fit : holderFits) fit.forget();
            titleFit.forget();
            watch();
            view.post(this);
        }

        @Override public void onViewDetachedFromWindow(View view) {
            unwatch();
            view.removeCallbacks(this);
            for (Button button : buttons) button.restore();
            iconLine.restore();
            bannerFit.restore();
            for (HolderFit fit : holderFits) fit.restore();
            titleFit.restore();
        }
    }
}
