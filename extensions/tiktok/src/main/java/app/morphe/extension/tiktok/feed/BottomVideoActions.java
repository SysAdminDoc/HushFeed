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
import android.widget.LinearLayout;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Reuse TikTok's complete button slots so touch, counts and accessibility stay together. */
final class BottomVideoActions extends LinearLayout {
    private static final Map<View, WeakReference<BottomVideoActions>> ROWS = new WeakHashMap<>();
    private static final Map<View, Integer> ACTIONS = new WeakHashMap<>();
    private final List<Slot> slots = new ArrayList<>();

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
        setGravity(Gravity.CENTER);
        setOrientation(HORIZONTAL);
        setClipChildren(false);
    }

    /**
     * The buttons on show share the row in equal parts, each with its icon in the middle of its
     * part. A LinearLayout goes by the width in every slot's layout params, and TikTok writes that
     * too: with the heart's slot back at the width of its content, the heart took that much off
     * the others first. TikTok also keeps the icon at one end of its slot, the heart's at the
     * other end than the rest, so Like and Save stood close together with Share far off (#781).
     */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = MeasureSpec.getSize(heightSpec);
        setMeasuredDimension(width, height);
        int part = width / Math.max(1, shownSlots());
        for (int i = 0; i < getChildCount(); i++) {
            View slot = getChildAt(i);
            if (slot.getVisibility() == GONE) continue;
            // An empty slot is still measured, or it never passes on that its button came back.
            slot.measure(MeasureSpec.makeMeasureSpec(shows(slot) ? part : 0, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int width = right - left;
        int height = bottom - top;
        int shown = shownSlots();
        int at = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View slot = getChildAt(i);
            if (slot.getVisibility() == GONE) continue;
            if (!shows(slot)) {
                slot.layout(0, 0, 0, height);
                continue;
            }
            int middle = Math.round(width * (2 * at++ + 1) / (2f * shown));
            if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) middle = width - middle;
            // Where the icon lands in the slot is only known once the slot is laid out.
            slot.layout(0, 0, slot.getMeasuredWidth(), height);
            slot.offsetLeftAndRight(middle - iconMiddle(slot));
        }
    }

    private int shownSlots() {
        int shown = 0;
        for (int i = 0; i < getChildCount(); i++) if (shows(getChildAt(i))) shown++;
        return shown;
    }

    /** Whether TikTok has a button in {@code slot} on this video. */
    private static boolean shows(View slot) {
        if (slot.getVisibility() == GONE) return false;
        if (!(slot instanceof ViewGroup group) || group.getChildCount() == 0) return true;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (group.getChildAt(i).getVisibility() != GONE) return true;
        }
        return false;
    }

    /** The middle of the icon in {@code slot}, or of what's in there when nothing is icon-sized. */
    private static int iconMiddle(View slot) {
        List<View> icons = new ArrayList<>();
        VideoOverlayHider.collectIcons(slot, icons);
        View icon = null;
        for (int i = 0; i < icons.size() && icon == null; i++) {
            if (inView(icons.get(i), slot)) icon = icons.get(i);
        }
        if (icon == null && slot instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount() && icon == null; i++) {
                if (group.getChildAt(i).getVisibility() != GONE) icon = group.getChildAt(i);
            }
        }
        if (icon == null) return slot.getWidth() / 2;
        float middle = icon.getWidth() / 2f;
        for (View at = icon; at != slot; at = (View) at.getParent()) middle += at.getLeft();
        return Math.round(middle);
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

    static int space(View cell) {
        WeakReference<BottomVideoActions> ref = ROWS.get(cell);
        BottomVideoActions row = ref == null ? null : ref.get();
        return row == null ? 0 : row.getLayoutParams().height;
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

    static void arrange(View root, Map<FrameLayout, List<View>> targets, View tabs, int rise, int time) {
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
            float density = cell.getResources().getDisplayMetrics().density;
            int height = Math.round(64 * density);
            int inset = Math.round(14 * density) + rise + time;
            if (tabs != null && tabs.isShown()) {
                int covered = Math.round(SeeThroughBottomBar.topInWindow(cell) + cell.getHeight()
                        - CollapsibleBar.edge(tabs));
                inset += Math.max(0, Math.min(tabs.getHeight() + reach(cell), covered));
            }
            // Clear of the arrow a bar put away leaves in the corner (#766).
            int end = CollapsibleBar.roomAtEnd(cell);
            if (ROWS.containsKey(cell)) {
                BottomVideoActions row = ROWS.get(cell).get();
                FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) row.getLayoutParams();
                if (params.bottomMargin != inset || params.height != height || params.getMarginEnd() != end) {
                    params.bottomMargin = inset;
                    params.height = height;
                    params.setMarginEnd(end);
                    row.setLayoutParams(params);
                }
                continue;
            }
            BottomVideoActions row = new BottomVideoActions(cell);
            for (View slot : entry.getValue()) {
                if (!(slot.getParent() instanceof ViewGroup parent) || parent instanceof BottomVideoActions
                        || slot.getRootView() != cell.getRootView()) continue;
                row.slots.add(new Slot(slot, parent));
                parent.removeView(slot);
                row.addView(slot, new LayoutParams(0, height, 1f));
            }
            if (row.slots.isEmpty()) continue;
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                    LayoutParams.MATCH_PARENT, height, Gravity.BOTTOM);
            params.bottomMargin = inset;
            params.setMarginEnd(end);
            cell.addView(row, params);
            ROWS.put(cell, new WeakReference<>(row));
        }
    }

    /** How far the cell runs on under the phone's gesture bar, below the tabs. */
    private static int reach(FrameLayout cell) {
        return VideoUnderGestureBar.reachOver(cell);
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
        if (getParent() == cell && cell instanceof FrameLayout parent) parent.removeView(this);
    }
}
