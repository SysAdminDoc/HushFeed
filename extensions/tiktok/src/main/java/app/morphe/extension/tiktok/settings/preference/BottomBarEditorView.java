/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.feed.BottomBarPicture;
import app.morphe.extension.tiktok.interaction.Haptics;
import app.morphe.extension.tiktok.navigation.BottomBarHeight;
import app.morphe.extension.tiktok.navigation.BottomBarLayout;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * The bottom bar as it will be, under every button that isn't on it. A held button follows the
 * finger, and the ones on the bar make room for it.
 */
final class BottomBarEditorView extends LinearLayout {
    /** Shorter than Android's long press: the wait is only there to tell a drag from a scroll. */
    private static final int HOLD_MS = 180;
    private static final int SLIDE_MS = 160;
    /** What the screen's own bars, the tabs, the help and the dialog's buttons take of its height. */
    private static final int AROUND_DP = 270;
    /** The least the options scroll in: two of them. */
    private static final int OPTIONS_DP = 104;
    /** Home, and Profile or Settings, always stay on the bar. */
    private static final int FEWEST_ON_BAR = 2;
    static final int LONGEST_NAME = 30;
    // Android takes an id of an action of the app's own only with its top byte set.
    private static final int ACTION_REMOVE = 0x7f7f5002;
    private static final int ACTION_LEFT = 0x7f7f5003;
    private static final int ACTION_RIGHT = 0x7f7f5004;

    private final List<String> all;
    private List<String> bar;
    /** The look the bar is drawn in, saved or not. */
    private Map<Setting<?>, Object> look;
    private String style;
    private boolean hidesNames;
    private final Tray tray;
    private final ScrollView trayScroll;
    private final Strip strip;
    private final TextView status;
    private final TextView rename;
    private final Switch blockNew;
    private final BottomBarBehavior behavior;
    /** The names to save, by button. Only the ones the reader changed. */
    private Map<String, String> names;
    /** Whether a tap on a button changes its name, and nothing can be dragged. */
    private boolean renaming;
    private final int touchSlop;

    private float downX;
    private float downY;
    private float lastX;
    private float lastY;
    /** The button under the finger, until the touch turns out to be a scroll or ends. */
    private Tile pressed;
    private String dragged;
    /** The bar as it was when the drag began. */
    private List<String> before;
    private BitmapDrawable ghost;
    private final Runnable pickUp = this::startDrag;

    BottomBarEditorView(Context context, List<String> all, List<String> bar, Map<Setting<?>, Object> look,
            Map<String, String> names, boolean canName) {
        super(context);
        takeLook(look);
        this.names = new LinkedHashMap<>(names);
        this.all = all;
        this.bar = new ArrayList<>(bar);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setOrientation(VERTICAL);

        tray = new Tray(context);
        trayScroll = new ScrollView(context);
        LinearLayout page = new LinearLayout(context);
        page.setOrientation(VERTICAL);
        page.addView(tray, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        trayScroll.addView(page, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LayoutParams trayParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        addView(trayScroll, trayParams);

        TextView heading = SettingsUi.text(context, L10n.t(context, "Your bottom bar"), SettingsUi.TEXT_LABEL,
                SettingsUi.heading(), Typeface.BOLD);
        SettingsUi.markHeading(heading);
        LayoutParams headingParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        LinearLayout top = new LinearLayout(context);
        top.setGravity(Gravity.CENTER_VERTICAL);
        headingParams.setMargins(0, SettingsUi.dp(context, canName ? 4 : 14), 0, SettingsUi.dp(context, canName ? 0 : 6));
        top.addView(heading, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        rename = SettingsUi.text(context, L10n.t(context, "Rename"), SettingsUi.TEXT_BODY_SMALL,
                SettingsUi.accent(), Typeface.NORMAL);
        SettingsUi.styleTextAction(rename, true);
        rename.setPadding(SettingsUi.dp(context, 12), 0, SettingsUi.dp(context, 12), 0);
        rename.setOnClickListener(view -> setRenaming(!renaming));
        if (canName) top.addView(rename, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        addView(top, headingParams);

        strip = new Strip(context);
        addView(strip, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        status = SettingsUi.text(context, "", SettingsUi.TEXT_LABEL, SettingsUi.textSecondary(), Typeface.NORMAL);
        status.setMinLines(2);
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        LayoutParams statusParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        statusParams.topMargin = SettingsUi.dp(context, 8);
        addView(status, statusParams);

        LinearLayout options = new LinearLayout(context);
        options.setOrientation(VERTICAL);
        TextView behaviorHeading = SettingsUi.text(context, L10n.t(context, "Behavior"), SettingsUi.TEXT_LABEL,
                SettingsUi.heading(), Typeface.BOLD);
        SettingsUi.markHeading(behaviorHeading);
        LayoutParams behaviorParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        behaviorParams.setMargins(0, SettingsUi.dp(context, 4), 0, SettingsUi.dp(context, 6));
        options.addView(behaviorHeading, behaviorParams);
        blockNew = switchRow(context, options, this::isEnabled, L10n.t(context, "Block new bottom tabs"),
                L10n.t(context, "Hide bottom tabs TikTok adds later unless you allow them."),
                Settings.BOTTOM_NAVIGATION_BLOCK_NEW_TABS.key);
        behavior = new BottomBarBehavior(context, options, this::isEnabled);

        fillTray();
        strip.show();

        // Every button shows in full, and the options get what's left. A small screen has no room
        // for them under the bar, so there they scroll with the buttons.
        LayoutParams optionsParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        int width = SettingsUi.dialogWidth(context) - 2 * SettingsUi.dp(context, BottomBarEditorPreference.SIDE_DP);
        int room = roomAbove(width, top, strip, status);
        if (room < tray.heightFor(width, all.size() - FEWEST_ON_BAR) + SettingsUi.dp(context, OPTIONS_DP)) {
            optionsParams.topMargin = SettingsUi.dp(context, 14);
            if (room < tray.heightFor(width, 1)) {
                // A phone on its side: only the bar stays under the buttons.
                removeView(top);
                removeView(status);
                heading.setVisibility(INVISIBLE);
                status.setMinLines(0);
                page.addView(status, 0, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
                if (canName) page.addView(top, headingParams);
                ((LayoutParams) strip.getLayoutParams()).topMargin = SettingsUi.dp(context, 8);
            }
            page.addView(options, optionsParams);
            trayParams.weight = 1f;
        } else {
            // Room for the scrollbar beside the switches.
            options.setPaddingRelative(0, 0, SettingsUi.dp(context, 10), 0);
            ScrollView optionsScroll = new ScrollView(context);
            optionsScroll.setScrollbarFadingEnabled(false);
            optionsScroll.addView(options, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            optionsParams.weight = 1f;
            addView(optionsScroll, optionsParams);
        }
    }

    /** What the screen has left for the buttons and the options, next to {@code others}. */
    private int roomAbove(int width, View... others) {
        int left = getResources().getDisplayMetrics().heightPixels - SettingsUi.dp(getContext(), AROUND_DP);
        for (View other : others) {
            other.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            LayoutParams params = (LayoutParams) other.getLayoutParams();
            left -= other.getMeasuredHeight() + params.topMargin + params.bottomMargin;
        }
        return left;
    }

    private void takeLook(Map<Setting<?>, Object> next) {
        look = next;
        style = BottomBarPreview.word(next, Settings.BOTTOM_TAB_ICON_STYLE);
        hidesNames = BottomBarPreview.on(next, Settings.HIDE_BOTTOM_TAB_LABELS);
    }

    /** Draws the bar the way {@code next} has it. */
    void setLook(Map<Setting<?>, Object> next) {
        if (next.equals(look)) return;
        dropGhost();
        takeLook(next);
        redraw();
    }

    Map<BooleanSetting, Boolean> picks() {
        return behavior.picks();
    }

    void setPicks(Map<BooleanSetting, Boolean> picks) {
        behavior.setPicks(picks);
    }

    /** A title with what it does behind the "?" the settings pages have, and room for a control at the end. */
    static LinearLayout helpRow(Context context, LinearLayout into, String title, String says, String key) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(SettingsUi.dp(context, 52));
        LinearLayout words = new LinearLayout(context);
        words.setOrientation(VERTICAL);
        TextView name = SettingsUi.text(context, title, SettingsUi.TEXT_BODY_SMALL,
                SettingsUi.textPrimary(), Typeface.NORMAL);
        words.addView(name, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        if (RowMarks.wanted(context)) {
            name.setMinHeight(SettingsUi.dp(context, 48));
            name.setGravity(Gravity.CENTER_VERTICAL);
            RowMarks.help(row, name, says, key);
        } else {
            words.addView(SettingsUi.text(context, says, SettingsUi.TEXT_CAPTION, SettingsUi.textSecondary(),
                    Typeface.NORMAL), new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }
        words.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        row.addView(words, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        LayoutParams rowParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        into.addView(row, rowParams);
        return row;
    }

    static Switch switchRow(Context context, LinearLayout into, BottomBarLookView.Check usable, String name, String says, String key) {
        LinearLayout row = helpRow(context, into, name, says, key);
        Switch control = new Switch(context);
        control.setTag(key);
        control.setContentDescription(RowMarks.wanted(context) ? name
                : L10n.f(context, "%1$s, %2$s", name, says));
        SettingsUi.styleSwitch(control);
        LayoutParams params = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        params.setMarginStart(SettingsUi.dp(context, 12));
        row.addView(control, params);
        row.setOnClickListener(view -> {
            if (usable.now()) control.toggle();
        });
        row.setFocusable(false);
        return control;
    }

    boolean blocksNew() {
        return blockNew.isChecked();
    }

    void setBlocksNew(boolean block) {
        blockNew.setChecked(block);
    }

    Map<String, String> names() {
        return new LinkedHashMap<>(names);
    }

    void setNames(Map<String, String> next) {
        dropGhost();
        names = new LinkedHashMap<>(next);
        redraw();
    }

    boolean isRenaming() {
        return renaming;
    }

    void setRenaming(boolean on) {
        if (!isEnabled() || on == renaming) return;
        dropGhost();
        renaming = on;
        rename.setText(L10n.t(getContext(), on ? "Done" : "Rename"));
        status.setText(on ? L10n.t(getContext(), "Tap a button to change its name.") : "");
        redraw();
    }

    /** The name a button has once this is saved. */
    private String nameOf(String key) {
        String own = names.get(key);
        return own == null || own.isEmpty() ? BottomBarLayout.usualName(getContext(), key) : own;
    }

    private void askName(String key) {
        if (!isEnabled()) return;
        if (!BottomBarLayout.hasName(key)) {
            status.setText(L10n.t(getContext(), "TikTok shows no name under this button."));
            return;
        }
        BottomBarNameDialog.show(getContext(), BottomBarLayout.usualName(getContext(), key), names.get(key), name -> {
            if (name.isEmpty()) names.remove(key);
            else names.put(key, name);
            redraw();
        });
    }

    private void redraw() {
        fillTray();
        strip.clear();
        strip.show();
    }

    /** The feed's bar has white icons whatever the settings' theme. */
    private Drawable icon(String key, boolean onBar) {
        return BottomBarLayout.icon(getContext(), key, style, onBar && BottomBarLayout.HOME.equals(key),
                onBar || SettingsUi.isDarkMode(), onBar ? Color.WHITE : SettingsUi.textPrimary());
    }

    List<String> bar() {
        return new ArrayList<>(dragged == null ? bar : before);
    }

    void setBar(List<String> keys) {
        dropGhost();
        bar = new ArrayList<>(keys);
        status.setText("");
        fillTray();
        strip.show();
    }

    CharSequence status() {
        return status.getText();
    }

    private void fillTray() {
        tray.removeAllViews();
        for (String key : all) if (!bar.contains(key)) tray.addView(new Tile(getContext(), key, false));
    }

    /** Puts {@code key} at {@code at} on the bar, and takes off a tab it can't be there with. */
    private static List<String> with(List<String> bar, String key, int at) {
        List<String> next = new ArrayList<>(bar);
        next.remove(key);
        for (String other = BottomBarLayout.pushedOffBy(key, next); other != null;
                other = BottomBarLayout.pushedOffBy(key, next)) next.remove(other);
        next.add(Math.max(0, Math.min(at, next.size())), key);
        return next;
    }

    private static List<String> without(List<String> bar, String key) {
        List<String> next = new ArrayList<>(bar);
        next.remove(key);
        return next;
    }

    /** Takes {@code next} as the bar, or says why it can't be. */
    boolean change(List<String> next) {
        List<String> old = bar();
        boolean usable = false;
        String said = "";
        if (!BottomBarLayout.keepsHome(next)) {
            said = L10n.t(getContext(), "Home has to stay on the bar. You can still move it.");
            next = old;
        } else if (!BottomBarLayout.leadsToSettings(next)) {
            said = L10n.t(getContext(), "Keep Profile or Settings on the bar. They lead back to these settings.");
            next = old;
        } else {
            usable = true;
            for (String key : next) {
                if (old.contains(key)) continue;
                String other = BottomBarLayout.pushedOffBy(key, old);
                if (other != null) {
                    said = L10n.f(getContext(), "TikTok has one spot for Friends, Discover, Community and Shop. "
                            + "This takes the place of %1$s.", nameOf(other));
                } else if (BottomBarLayout.isForVideo(key)) {
                    said = L10n.t(getContext(), "Shows on Home and Friends, where the videos are.");
                }
            }
        }
        dragged = null;
        bar = new ArrayList<>(next);
        fillTray();
        strip.show();
        status.setText(said);
        return usable;
    }

    void putOn(String key) {
        change(with(bar(), key, bar.size()));
    }

    void takeOff(String key) {
        change(without(bar(), key));
    }

    void moveTo(String key, int to) {
        change(with(bar(), key, to));
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (!isEnabled()) return true;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = lastX = event.getX();
                downY = lastY = event.getY();
                pressed = tileAt(downX, downY);
                if (renaming) pressed = null;
                if (pressed != null) postDelayed(pickUp, HOLD_MS);
                return false;
            case MotionEvent.ACTION_MOVE:
                lastX = event.getX();
                lastY = event.getY();
                if (dragged != null) return true;
                if (pressed == null || Math.hypot(lastX - downX, lastY - downY) < touchSlop) return false;
                if (!pressed.onBar && (trayScroll.canScrollVertically(1) || trayScroll.canScrollVertically(-1))) {
                    letGo();
                    return false;
                }
                startDrag();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                letGo();
                if (dragged == null) return false;
                end(event.getActionMasked() == MotionEvent.ACTION_UP);
                return true;
            default:
                return dragged != null;
        }
    }

    // The buttons take taps themselves. Only a drag comes here.
    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled() || dragged == null) return false;
        lastX = event.getX();
        lastY = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                follow();
                break;
            case MotionEvent.ACTION_UP:
                follow();
                end(true);
                break;
            case MotionEvent.ACTION_CANCEL:
                end(false);
                break;
            default:
                break;
        }
        return true;
    }

    private void letGo() {
        removeCallbacks(pickUp);
        pressed = null;
    }

    private Tile tileAt(float x, float y) {
        int[] corner = new int[2];
        for (ViewGroup group : new ViewGroup[]{strip, tray}) {
            if (group == tray && (y < trayScroll.getTop() || y >= trayScroll.getBottom())) continue;
            place(group, corner);
            for (int i = 0; i < group.getChildCount(); i++) {
                View tile = group.getChildAt(i);
                float left = corner[0] + tile.getLeft();
                float top = corner[1] + tile.getTop();
                if (x >= left && x < left + tile.getWidth() && y >= top && y < top + tile.getHeight()) return (Tile) tile;
            }
        }
        return null;
    }

    /** Where {@code view} starts from this view's corner. */
    private void place(View view, int[] corner) {
        corner[0] = corner[1] = 0;
        for (View at = view; at != this; at = (View) at.getParent()) {
            corner[0] += at.getLeft() - (at == view ? 0 : at.getScrollX());
            corner[1] += at.getTop() - (at == view ? 0 : at.getScrollY());
        }
    }

    private void startDrag() {
        Tile tile = pressed;
        letGo();
        if (tile == null || dragged != null || !isEnabled()) return;
        getParent().requestDisallowInterceptTouchEvent(true);
        Haptics.performHapticFeedback(this, HapticFeedbackConstants.LONG_PRESS);
        status.setText("");
        before = new ArrayList<>(bar);
        dragged = tile.key;
        if (!tile.onBar) tile.setAlpha(0.3f);
        ghost = lifted(tile.key);
        follow();
    }

    /** The button as it's carried: a card of its own, over the rest. */
    private BitmapDrawable lifted(String key) {
        Tile tile = new Tile(getContext(), key, false);
        GradientDrawable card = SettingsUi.roundedSurface(getContext(), SettingsUi.RADIUS_CARD, true);
        card.setStroke(SettingsUi.dp(getContext(), 2), SettingsUi.accent());
        tile.setBackground(card);
        int width = SettingsUi.dp(getContext(), 88);
        tile.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        tile.layout(0, 0, width, tile.getMeasuredHeight());
        Bitmap image = Bitmap.createBitmap(width, Math.max(1, tile.getHeight()), Bitmap.Config.ARGB_8888);
        tile.draw(new Canvas(image));
        return new BitmapDrawable(getResources(), image);
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (ghost != null) ghost.draw(canvas);
    }

    private void follow() {
        int width = ghost.getBitmap().getWidth();
        int height = ghost.getBitmap().getHeight();
        // Held a little above the finger, which would cover it.
        int left = Math.round(lastX - width / 2f);
        int top = Math.max(0, Math.round(lastY - height * 0.8f));
        ghost.setBounds(left, top, left + width, top + height);
        invalidate();

        boolean over = lastY > strip.getTop() - SettingsUi.dp(getContext(), 28);
        List<String> next = without(before, dragged);
        if (over) next = with(next, dragged, strip.slotAt(lastX - strip.getLeft(), with(next, dragged, 0).size()));
        strip.setOver(over);
        if (next.equals(bar)) return;
        bar = next;
        strip.show();
        if (over) Haptics.performHapticFeedback(this, HapticFeedbackConstants.CLOCK_TICK);
    }

    private void end(boolean dropped) {
        List<String> next = dropped ? bar : before;
        dropGhost();
        bar = before;
        change(next);
    }

    private void dropGhost() {
        letGo();
        ghost = null;
        invalidate();
        dragged = null;
        strip.setOver(false);
    }

    @Override protected void onDetachedFromWindow() {
        letGo();
        super.onDetachedFromWindow();
    }

    /** One button: its icon over its name. */
    final class Tile extends LinearLayout {
        final String key;
        final boolean onBar;
        private final TextView name;

        Tile(Context context, String key, boolean onBar) {
            super(context);
            this.key = key;
            this.onBar = onBar;
            setTag(key);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            int side = SettingsUi.dp(context, onBar ? 2 : 1);
            int end = onBar ? 0 : SettingsUi.dp(context, 10);
            setPadding(side, end, side, end);
            if (!onBar) setMinimumHeight(SettingsUi.dp(context, 76));
            setBackground(onBar ? SettingsUi.pressAndFocusOver(context, SettingsUi.RADIUS_CARD, new ColorDrawable(Color.TRANSPARENT))
                    : SettingsUi.focusableSurface(context, SettingsUi.RADIUS_CARD, false));

            ImageView icon = new ImageView(context);
            icon.setImageDrawable(BottomBarEditorView.this.icon(key, onBar));
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            int size = onBar ? Math.min(SettingsUi.dp(context, 24), barHeight() * 11 / 20) : SettingsUi.dp(context, 26);
            addView(icon, new LayoutParams(size, size));

            String label = nameOf(key);
            boolean asks = renaming && BottomBarLayout.hasName(key);
            name = SettingsUi.text(context, label, onBar ? 10 : SettingsUi.TEXT_CAPTION,
                    onBar ? Color.WHITE : asks ? SettingsUi.accent() : SettingsUi.textPrimary(), Typeface.NORMAL);
            // The accent can be hard to read over the bar's picture.
            if (onBar && asks) name.setPaintFlags(name.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
            name.setGravity(Gravity.CENTER);
            name.setMaxLines(onBar ? 1 : 2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams nameParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            nameParams.topMargin = onBar ? 0 : SettingsUi.dp(context, 4);
            addView(name, nameParams);

            setContentDescription(label);
            setFocusable(true);
            setClickable(true);
            if (renaming) setOnClickListener(view -> askName(key));
            else if (!onBar) setOnClickListener(view -> putOn(key));
            showName();
        }

        /** A name breaks between its words, never inside one. */
        int widestWord() {
            float widest = 0;
            for (String word : name.getText().toString().split("\\s+")) {
                widest = Math.max(widest, name.getPaint().measureText(word));
            }
            return (int) Math.ceil(widest);
        }

        /** Hidden names still show while they're being changed. */
        void showName() {
            name.setVisibility(onBar && (!BottomBarLayout.hasName(key) || hidesNames && !renaming) ? GONE : VISIBLE);
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName(Button.class.getName());
            if (renaming) {
                info.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
                info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                        AccessibilityNodeInfo.ACTION_CLICK, L10n.t(getContext(), "Rename")));
                return;
            }
            if (!onBar) {
                info.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
                info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                        AccessibilityNodeInfo.ACTION_CLICK, L10n.t(getContext(), "Add to the bar")));
                return;
            }
            info.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
            info.setClickable(false);
            int at = bar.indexOf(key);
            if (at > 0) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(ACTION_LEFT,
                    L10n.t(getContext(), "Move left")));
            if (at < bar.size() - 1) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(ACTION_RIGHT,
                    L10n.t(getContext(), "Move right")));
            if (!BottomBarLayout.HOME.equals(key)) {
                info.addAction(new AccessibilityNodeInfo.AccessibilityAction(ACTION_REMOVE,
                        L10n.t(getContext(), "Take off the bar")));
            }
        }

        @Override public boolean performAccessibilityAction(int action, Bundle arguments) {
            if (!BottomBarEditorView.this.isEnabled()) return false;
            // The bar runs the other way in a right to left language.
            int left = strip.getLayoutDirection() == LAYOUT_DIRECTION_RTL ? 1 : -1;
            switch (action) {
                case ACTION_REMOVE: takeOff(key); return true;
                case ACTION_LEFT: moveTo(key, bar.indexOf(key) + left); return true;
                case ACTION_RIGHT: moveTo(key, bar.indexOf(key) - left); return true;
                default: return super.performAccessibilityAction(action, arguments);
            }
        }
    }

    /** The buttons to pick from, as many side by side as fit. */
    private static final class Tray extends ViewGroup {
        private final int gap;

        Tray(Context context) {
            super(context);
            gap = SettingsUi.dp(context, 8);
        }

        private int columns(int width) {
            int least = SettingsUi.dp(getContext(), 60);
            for (int i = 0; i < getChildCount(); i++) least = Math.max(least, ((Tile) getChildAt(i)).widestWord());
            // A long name of the reader's own doesn't make every button wide.
            least = Math.min(least, SettingsUi.dp(getContext(), 96));
            return Math.max(2, (width + gap) / (least + SettingsUi.dp(getContext(), 2) + gap));
        }

        /** How tall {@code count} buttons like the ones here are. */
        int heightFor(int width, int count) {
            int columns = columns(width);
            int rows = (count + columns - 1) / columns;
            return Math.max(0, rows * (tallest(width, columns) + gap) - gap);
        }

        private int tallest(int width, int columns) {
            int each = MeasureSpec.makeMeasureSpec((width - gap * (columns - 1)) / columns, MeasureSpec.EXACTLY);
            int tallest = 0;
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).measure(each, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                tallest = Math.max(tallest, getChildAt(i).getMeasuredHeight());
            }
            return tallest;
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int columns = columns(width);
            int each = MeasureSpec.makeMeasureSpec((width - gap * (columns - 1)) / columns, MeasureSpec.EXACTLY);
            int tallest = tallest(width, columns);
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).measure(each, MeasureSpec.makeMeasureSpec(tallest, MeasureSpec.EXACTLY));
            }
            int rows = (getChildCount() + columns - 1) / columns;
            setMeasuredDimension(width, Math.max(0, rows * (tallest + gap) - gap));
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int columns = columns(right - left);
            for (int i = 0; i < getChildCount(); i++) {
                View tile = getChildAt(i);
                int x = (i % columns) * (tile.getMeasuredWidth() + gap);
                if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) x = right - left - x - tile.getMeasuredWidth();
                int y = (i / columns) * (tile.getMeasuredHeight() + gap);
                tile.layout(x, y, x + tile.getMeasuredWidth(), y + tile.getMeasuredHeight());
            }
        }
    }

    /** How tall the bar in the picked look is, without the video above it. */
    private int barHeight() {
        return SettingsUi.dp(getContext(), BottomBarHeight.heightFor(BottomBarPreview.word(look, Settings.BOTTOM_BAR_HEIGHT)));
    }

    /**
     * The bar in its look, under an edge of the video: a slot of the same width for each button.
     * The dragged one's slot is left empty.
     */
    private final class Strip extends ViewGroup {
        /** A pill stands 4dp over its bar. The rest is about the room it has below. */
        private static final int VIDEO_DP = 8;

        private final Map<String, Tile> tiles = new HashMap<>();
        private final BottomBarPicture picture = new BottomBarPicture(getResources().getDisplayMetrics().density);
        private final Rect all = new Rect();
        private final Rect place = new Rect();
        private final Rect room = new Rect();
        private final RectF home = new RectF();
        private final RectF highlight = new RectF();
        private boolean over;

        Strip(Context context) {
            super(context);
            setWillNotDraw(false);
            BottomBarLookView.roundOff(this);
        }

        void setOver(boolean over) {
            if (this.over == over) return;
            this.over = over;
            GradientDrawable edge = null;
            if (over) {
                edge = new GradientDrawable();
                edge.setCornerRadius(SettingsUi.dp(getContext(), SettingsUi.RADIUS_SETTINGS_CARD));
                edge.setStroke(SettingsUi.dp(getContext(), 2), SettingsUi.accent());
            }
            setForeground(edge);
        }

        @Override protected void onDraw(Canvas canvas) {
            BottomBarPicture.Look drawn = BottomBarPreview.look(look);
            int at = bar.indexOf(BottomBarLayout.HOME);
            boolean lens = false;
            if (at >= 0 && BottomBarPreview.on(look, Settings.GLASS_TAB_LENS)) {
                float each = room.width() / (float) bar.size();
                if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) at = bar.size() - 1 - at;
                home.set(room.left + at * each, room.top, room.left + (at + 1) * each, room.bottom);
                lens = picture.highlight(home, bar.size(), place, drawn, highlight);
            }
            picture.draw(canvas, all, place, drawn, lens ? highlight : null, 0f, 0f);
        }

        /** Has the next {@link #show} make every tile again. */
        void clear() {
            tiles.clear();
            removeAllViews();
        }

        void show() {
            for (String key : new ArrayList<>(tiles.keySet())) {
                if (!bar.contains(key)) removeView(tiles.remove(key));
            }
            for (int i = 0; i < bar.size(); i++) {
                String key = bar.get(i);
                Tile tile = tiles.get(key);
                if (tile == null) {
                    tile = new Tile(getContext(), key, true);
                    tiles.put(key, tile);
                }
                // The order TalkBack and a keyboard go through them.
                if (indexOfChild(tile) != i) {
                    removeView(tile);
                    addView(tile, Math.min(i, getChildCount()));
                }
                tile.setAlpha(key.equals(dragged) ? 0f : 1f);
            }
            requestLayout();
        }

        /** Which of {@code slots} places {@code x} is over. */
        int slotAt(float x, int slots) {
            if (room.width() <= 0) return 0;
            float along = (x - room.left) / room.width();
            if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) along = 1f - along;
            return Math.max(0, Math.min(slots - 1, (int) Math.floor(along * slots)));
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int video = SettingsUi.dp(getContext(), VIDEO_DP);
            BottomBarPicture.Look drawn = BottomBarPreview.look(look);
            place.set(0, video, width, video + barHeight());
            picture.tabRoom(place, drawn, room);
            int each = MeasureSpec.makeMeasureSpec(room.width() / Math.max(1, bar.size()), MeasureSpec.EXACTLY);
            int tallest = 0;
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).setPadding(getChildAt(i).getPaddingLeft(), 0, getChildAt(i).getPaddingRight(), 0);
                getChildAt(i).measure(each, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                tallest = Math.max(tallest, getChildAt(i).getMeasuredHeight());
            }
            // Large text can need more than the bar has.
            place.bottom += Math.max(0, tallest - room.height());
            picture.tabRoom(place, drawn, room);
            all.set(0, 0, width, place.bottom);
            // A button takes taps from the whole height, with its icon and name where the bar has them.
            for (int i = 0; i < getChildCount(); i++) {
                View tile = getChildAt(i);
                tile.setPadding(tile.getPaddingLeft(), room.top, tile.getPaddingRight(), all.bottom - room.bottom);
                tile.measure(each, MeasureSpec.makeMeasureSpec(all.height(), MeasureSpec.EXACTLY));
            }
            setMeasuredDimension(width, all.height());
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            for (int i = 0; i < bar.size(); i++) {
                Tile tile = tiles.get(bar.get(i));
                if (tile == null) continue;
                int width = tile.getMeasuredWidth();
                int slot = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? bar.size() - 1 - i : i;
                int x = room.left + slot * width;
                float was = tile.getWidth() == 0 ? x : tile.getLeft() + tile.getTranslationX();
                tile.layout(x, 0, x + width, tile.getMeasuredHeight());
                if (Math.abs(was - x) < 1f) continue;
                tile.setTranslationX(was - x);
                tile.animate().translationX(0f).setDuration(SLIDE_MS).start();
            }
        }
    }
}
