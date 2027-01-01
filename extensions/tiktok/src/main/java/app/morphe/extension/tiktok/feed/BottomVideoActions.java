/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.feed;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Reuse TikTok's complete button slots so touch, counts and accessibility stay together.
 *
 * <p>A pass moves the slots first ({@link #attach}), so the caption goes up over the row, and puts
 * the row in its place last ({@link #place}), once the pages have the height they're drawn at. The
 * place is an offset, never a margin: a margin asks for a layout of the whole page, which TikTok
 * answers by showing the strip under the pages again, which changed the margin back (#781).
 */
final class BottomVideoActions extends LinearLayout {
    private static final Map<View, WeakReference<BottomVideoActions>> ROWS = new WeakHashMap<>();
    private static final Map<View, Integer> ACTIONS = new WeakHashMap<>();
    /** The icon's 50dp and the count under it, without the 16dp TikTok keeps below the count. */
    private static final int ICON_DP = 50, LINE_DP = 18;
    /** Kept between the row and what's under it, so the progress line can still be dragged. */
    private static final int GAP_DP = 14;
    private final List<Slot> slots = new ArrayList<>();
    private final FrameLayout cell;
    private WeakReference<View> bar = new WeakReference<>(null);
    private int rise;
    private int time;
    /** Whether Clear display or the comments have the row off the screen. */
    private boolean away;

    private static final class Slot {
        final View view;
        final ViewGroup parent;
        final int index;
        final ViewGroup.LayoutParams params;

        Slot(View view, ViewGroup parent) {
            this.view = view;
            this.parent = parent;
            index = parent.indexOfChild(view);
            params = view.getLayoutParams();
        }
    }

    private BottomVideoActions(FrameLayout cell) {
        super(cell.getContext());
        this.cell = cell;
        setGravity(Gravity.CENTER);
        setOrientation(HORIZONTAL);
        setClipChildren(false);
    }

    private static int buttonHeight(View view) {
        float font = Math.max(1f, view.getResources().getConfiguration().fontScale);
        return px(view, Math.round(ICON_DP + LINE_DP * font));
    }

    /**
     * The buttons on show share the row in equal parts, each with its icon in the middle of its
     * part. A LinearLayout goes by the width in every slot's layout params, and TikTok writes that
     * too: with the heart's slot back at the width of its content, the heart took that much off
     * the others first. TikTok also keeps the icon at one end of its slot, the heart's at the
     * other end than the rest, so Like and Save stood close together with Share far off (#781).
     *
     * <p>A slot is measured at its own height, since TikTok's counts have 16dp of padding under
     * them and clip their text when held to the row's height.
     */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(width, MeasureSpec.getSize(heightSpec));
        int part = width / Math.max(1, shownSlots());
        for (int i = 0; i < getChildCount(); i++) {
            View slot = getChildAt(i);
            if (slot.getVisibility() == GONE) continue;
            // An empty slot is still measured, or it never passes on that its button came back.
            slot.measure(MeasureSpec.makeMeasureSpec(shows(slot) ? part : 0, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int width = right - left;
        int height = bottom - top;
        int shown = shownSlots();
        List<View> showing = new ArrayList<>();
        List<int[]> middles = new ArrayList<>();
        int line = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View slot = getChildAt(i);
            if (slot.getVisibility() == GONE) continue;
            if (!shows(slot)) {
                slot.layout(0, 0, 0, height);
                continue;
            }
            // Where the icon lands in the slot is only known once the slot is laid out.
            slot.layout(0, 0, slot.getMeasuredWidth(), slot.getMeasuredHeight());
            int[] middle = iconMiddle(slot);
            showing.add(slot);
            middles.add(middle);
            line = Math.max(line, middle[1]);
        }
        for (int i = 0; i < showing.size(); i++) {
            View slot = showing.get(i);
            int middle = Math.round(width * (2 * i + 1) / (2f * shown));
            if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) middle = width - middle;
            slot.offsetLeftAndRight(middle - middles.get(i)[0]);
            // Share's icon is smaller, so its middle is higher up than the others'.
            slot.offsetTopAndBottom(line - middles.get(i)[1]);
        }
        // The page can change height with no pass after it.
        lift();
    }

    private int shownSlots() {
        int shown = 0;
        for (int i = 0; i < getChildCount(); i++) if (shows(getChildAt(i))) shown++;
        return shown;
    }

    /** Whether TikTok has a button in {@code slot} on this video, however deep in there it hides one. */
    private static boolean shows(View slot) {
        if (slot.getVisibility() == GONE) return false;
        if (!(slot instanceof ViewGroup group) || group.getChildCount() == 0) return true;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (shows(group.getChildAt(i))) return true;
        }
        return false;
    }

    /** The middle of the icon in {@code slot}, across and down, or of what's in there when nothing is icon-sized. */
    private static int[] iconMiddle(View slot) {
        List<View> icons = new ArrayList<>();
        View icon = picture(slot);
        if (icon == null) VideoOverlayHider.collectIcons(slot, icons);
        for (int i = 0; i < icons.size() && icon == null; i++) {
            if (inView(icons.get(i), slot)) icon = icons.get(i);
        }
        if (icon == null && slot instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount() && icon == null; i++) {
                if (group.getChildAt(i).getVisibility() != GONE) icon = group.getChildAt(i);
            }
        }
        if (icon == null) return new int[] {slot.getWidth() / 2, 0};
        float across = icon.getWidth() / 2f, down = icon.getHeight() / 2f;
        for (View at = icon; at != slot; at = (View) at.getParent()) {
            across += at.getLeft();
            down += at.getTop();
        }
        return new int[] {Math.round(across), Math.round(down)};
    }

    /**
     * The first picture on show in {@code view}, whatever its size: after a change of screen scale
     * TikTok's 50dp icons can measure more than collectIcons takes for an icon.
     */
    @Nullable
    private static View picture(View view) {
        if (view.getVisibility() != VISIBLE) return null;
        if (view instanceof ImageView) return view.getWidth() > 0 && view.getHeight() > 0 ? view : null;
        if (!(view instanceof ViewGroup group)) return null;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = picture(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    private static boolean inView(View icon, View slot) {
        for (View at = icon; at != slot; at = (View) at.getParent()) {
            if (at.getVisibility() != VISIBLE) return false;
        }
        return true;
    }

    static boolean active() {
        return !ROWS.isEmpty();
    }

    /** The room {@code cell}'s row takes from the caption, 0 without one. */
    static int space(View cell) {
        WeakReference<BottomVideoActions> ref = ROWS.get(cell);
        BottomVideoActions row = ref == null ? null : ref.get();
        return row == null ? 0 : buttonHeight(row) + px(row, GAP_DP);
    }

    private static int px(View view, int dp) {
        return Math.round(dp * view.getResources().getDisplayMetrics().density);
    }

    static void collect(Map<FrameLayout, List<View>> targets, FrameLayout cell, View button,
                        int slotId, int depth) {
        int action = button.getId();
        for (int i = 0; i <= depth && button.getParent() instanceof ViewGroup parent; i++) {
            if (parent == cell) return;
            if (parent.getId() == slotId) {
                List<View> slots = targets.get(cell);
                if (slots == null) {
                    slots = new ArrayList<>();
                    targets.put(cell, slots);
                }
                ACTIONS.put(parent, action);
                for (int j = 0; j < slots.size(); j++) {
                    View existing = slots.get(j);
                    if (existing == parent) return;
                    if (action != View.NO_ID && Integer.valueOf(action).equals(ACTIONS.get(existing))) {
                        // A fresh binding in the column wins over the previous
                        // one still attached to our bottom row, in either order.
                        if (existing.getParent() instanceof BottomVideoActions) slots.set(j, parent);
                        return;
                    }
                }
                slots.add(parent);
                return;
            }
            button = parent;
        }
    }

    /** Gives every page in {@code targets} its row, and takes back the ones that changed or went. */
    static void attach(View root, Map<FrameLayout, List<View>> targets) {
        for (View cell : new ArrayList<>(ROWS.keySet())) {
            if (cell == null || cell.getRootView() != root.getRootView()) continue;
            BottomVideoActions row = ROWS.get(cell).get();
            if (row == null) ROWS.remove(cell);
            else if (row.getParent() != cell || !row.matches(targets.get(cell))) {
                row.restore(cell, targets.get(cell));
            }
        }
        for (Map.Entry<FrameLayout, List<View>> entry : targets.entrySet()) {
            FrameLayout cell = entry.getKey();
            if (ROWS.containsKey(cell)) continue;
            BottomVideoActions row = new BottomVideoActions(cell);
            for (View slot : entry.getValue()) {
                if (!(slot.getParent() instanceof ViewGroup parent) || parent instanceof BottomVideoActions
                        || slot.getRootView() != cell.getRootView()) continue;
                row.slots.add(new Slot(slot, parent));
                parent.removeView(slot);
                row.addView(slot, new LayoutParams(0, buttonHeight(cell), 1f));
            }
            if (row.slots.isEmpty()) continue;
            cell.addView(row, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, buttonHeight(cell), Gravity.BOTTOM));
            ROWS.put(cell, new WeakReference<>(row));
        }
    }

    /**
     * Puts every row over {@code bar}, by the height its page has now. Asks for no layout: run
     * again with nothing changed, it changes nothing.
     */
    static void place(View root, @Nullable View bar, int rise, int time) {
        for (View cell : new ArrayList<>(ROWS.keySet())) {
            if (cell == null || cell.getRootView() != root.getRootView()) continue;
            BottomVideoActions row = ROWS.get(cell).get();
            if (row == null || row.getParent() != cell) continue;
            row.bar = new WeakReference<>(bar);
            row.rise = rise;
            row.time = time;
            row.fit(cell);
            row.lift();
        }
    }

    /**
     * Hides the rows while Clear display is on or the comments are open, which only clear
     * TikTok's own column.
     * Invisible rather than gone, so their return needs no layout.
     */
    static void clear(View root, boolean cleared) {
        for (View view : rows(root)) {
            BottomVideoActions row = (BottomVideoActions) view;
            // A row the fade at 0 already took away is the fade's to give back.
            if (row.away == cleared || cleared && row.getVisibility() != VISIBLE) continue;
            row.away = cleared;
            row.setVisibility(cleared ? INVISIBLE : VISIBLE);
        }
    }

    /** The rows in {@code root}'s window, which nothing done to TikTok's column reaches. */
    static List<View> rows(View root) {
        List<View> rows = new ArrayList<>();
        for (WeakReference<BottomVideoActions> held : ROWS.values()) {
            BottomVideoActions row = held.get();
            if (row != null && row.getRootView() == root.getRootView()) rows.add(row);
        }
        return rows;
    }

    /**
     * Lays the row out along the page's lower edge, right here. A row just added would otherwise
     * miss its first frame, and one that makes room for the arrow a bar put away leaves in the
     * corner (#766) would ask for a layout on every frame of the bar's slide.
     */
    private void fit(View cell) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) getLayoutParams();
        int end = CollapsibleBar.roomAtEnd(cell);
        if (params.getMarginEnd() != end) {
            params.setMarginEnd(end);
            params.resolveLayoutDirection(cell.getLayoutDirection());
        }
        if (cell.getWidth() == 0 || cell.isInLayout()) return;
        int left = cell.getPaddingLeft() + params.leftMargin;
        int right = cell.getWidth() - cell.getPaddingRight() - params.rightMargin;
        int bottom = cell.getHeight() - cell.getPaddingBottom();
        int top = bottom - params.height;
        if (left == getLeft() && top == getTop() && right == getRight() && bottom == getBottom()) return;
        measure(MeasureSpec.makeMeasureSpec(right - left, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(params.height, MeasureSpec.EXACTLY));
        layout(left, top, right, bottom);
    }

    private void lift() {
        if (getParent() != cell) return;
        float offset = -over();
        if (getTranslationY() != offset) setTranslationY(offset);
    }

    /**
     * How far up from the page's lower edge the buttons end, over whatever covers it there. The
     * time over the progress line asks for its room from the page's edge, the bar's included, so
     * only the larger of the two counts, as it does for the caption.
     */
    private float over() {
        int covered = 0;
        View over = bar.get();
        if (over != null && over.getRootView() == getRootView() && keepsPlace(over)
                && cell.getParent() instanceof View pager) {
            // By the page's own place, not where a swipe has it, or the row slides as it goes by.
            float edge = SeeThroughBottomBar.topInWindow(pager) + pager.getPaddingTop() + cell.getHeight();
            covered = Math.max(0, Math.min(over.getHeight() + VideoUnderGestureBar.reachOver(cell),
                    Math.round(edge - CollapsibleBar.edge(over))));
        }
        int reach = Math.min(covered, VideoUnderGestureBar.reachOver(cell));
        return px(this, GAP_DP) + rise + reach + Math.max(covered - reach, time);
    }

    /** Whether TikTok's layout still gives {@code bar} its place, on screen or faded out for now. */
    private static boolean keepsPlace(View bar) {
        for (View at = bar; ; at = (View) at.getParent()) {
            if (at.getVisibility() == GONE) return false;
            if (!(at.getParent() instanceof View)) return true;
        }
    }

    /** Whether {@code view}'s cell has one of these rows under it. */
    static boolean under(View view) {
        for (android.view.ViewParent parent = view.getParent(); parent instanceof View; parent = parent.getParent()) {
            if (space((View) parent) > 0) return true;
        }
        return false;
    }

    /** Whether {@code button} stands in one of these rows rather than in the rail. */
    static boolean holds(View button) {
        for (android.view.ViewParent parent = button.getParent(); parent != null; parent = parent.getParent()) {
            if (parent instanceof BottomVideoActions) return true;
        }
        return false;
    }

    private boolean matches(List<View> wanted) {
        if (wanted == null || wanted.size() != slots.size()) return false;
        for (int i = 0; i < slots.size(); i++) {
            Slot slot = slots.get(i);
            if (slot.view != wanted.get(i) || slot.view.getParent() != this
                    || slot.parent.getRootView() != getRootView()) return false;
        }
        return true;
    }

    private static boolean hasAction(List<View> slots, Integer action) {
        for (View slot : slots) if (action.equals(ACTIONS.get(slot))) return true;
        return false;
    }

    private void restore(View cell, List<View> wanted) {
        boolean detached = getParent() != cell;
        ROWS.remove(cell);
        // Indexes were taken after the previous removal. Undo in reverse order.
        for (int i = slots.size() - 1; i >= 0; i--) {
            Slot slot = slots.get(i);
            if (slot.view.getParent() != this) continue;
            removeView(slot.view);
            Integer action = ACTIONS.remove(slot.view);
            // After a partial rebuild, recover only known actions in the surviving column.
            if (detached && (action == null || action == View.NO_ID
                    || slot.parent.getRootView() != cell.getRootView())) continue;
            if (action != null && action != View.NO_ID) {
                if (slot.parent.findViewById(action) != null) continue;
                // While swapping columns TikTok can keep both parents attached.
                // Restore only the slot that still owns this action in the cell.
                if (wanted != null && !wanted.contains(slot.view) && hasAction(wanted, action)) continue;
            }
            slot.parent.addView(slot.view, Math.min(slot.index, slot.parent.getChildCount()), slot.params);
        }
        if (getParent() == cell) ((ViewGroup) cell).removeView(this);
    }
}
