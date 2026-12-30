/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.settings.StringSetting;
import app.morphe.extension.tiktok.feed.BottomBarPicture;
import app.morphe.extension.tiktok.navigation.BottomBarHeight;
import app.morphe.extension.tiktok.navigation.BottomBarTabs;
import app.morphe.extension.tiktok.settings.Settings;

/** The reader's own bar at its real size, in the look being picked. A tap or a finger moves the highlight. */
final class BottomBarPreview extends ViewGroup {
    private static final int SLIDE_MS = 280;
    private static final float SLIDE_SWELL = 0.08f;

    private final BottomBarPicture picture;
    private List<BottomBarTabs.Tab> tabs;
    private final Rect all = new Rect();
    private final Rect bar = new Rect();
    private final Rect room = new Rect();
    private final RectF slot = new RectF();
    private final RectF highlight = new RectF();
    private final int videoHeight;
    private int barHeight;
    private Map<Setting<?>, Object> values = Collections.emptyMap();
    /** The icons, names and height the tabs were made for. */
    private String madeFor;
    private BottomBarPicture.Look look = new BottomBarPicture.Look();
    private boolean highlighted;
    private boolean slides;
    private boolean swells;
    /** Null while the tabs don't tick. */
    private String tick;
    private int selected;
    /** The highlight's middle, in slots from the first. */
    private float at;
    private float swell = 1f;
    private int ticked;
    private ValueAnimator slide;
    /** How far a finger presses the glass in, a little under 0 as it wobbles back. */
    private float press;
    private ValueAnimator pressing;
    private boolean held;
    private float finger;
    private int downOn;
    private boolean lens;

    BottomBarPreview(Context context, int videoDp) {
        super(context);
        setWillNotDraw(false);
        picture = new BottomBarPicture(getResources().getDisplayMetrics().density);
        videoHeight = SettingsUi.dp(context, videoDp);
        setTabs(BottomBarTabs.now(context));
    }

    /** Shows {@code next}, with Home picked. */
    void setTabs(List<BottomBarTabs.Tab> next) {
        if (slide != null) slide.cancel();
        tabs = next;
        selected = 0;
        for (int i = 0; i < tabs.size(); i++) if (tabs.get(i).isHome()) selected = i;
        at = ticked = selected;
        madeFor = null;
        if (!values.isEmpty()) show(values);
    }

    private View tab(Context context, int index) {
        String label = tabs.get(index).name;
        LinearLayout tab = new LinearLayout(context);
        tab.setOrientation(LinearLayout.VERTICAL);
        tab.setGravity(Gravity.CENTER);
        ImageView icon = new ImageView(context);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = Math.min(SettingsUi.dp(context, 24), barHeight * 11 / 20);
        tab.addView(icon, new LinearLayout.LayoutParams(size, size));
        if (tabs.get(index).showsName() && !on(values, Settings.HIDE_BOTTOM_TAB_LABELS)) {
            TextView name = SettingsUi.text(context, label, 10, Color.WHITE, Typeface.NORMAL);
            name.setGravity(Gravity.CENTER);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            tab.addView(name, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        tab.setContentDescription(label);
        tab.setFocusable(true);
        tab.setOnClickListener(view -> pick(index));
        showIcon(tab, index);
        return tab;
    }

    private void showIcon(ViewGroup tab, int index) {
        ((ImageView) tab.getChildAt(0)).setImageDrawable(tabs.get(index).icon(getContext(),
                word(values, Settings.BOTTOM_TAB_ICON_STYLE), index == selected, true, Color.WHITE));
        tab.setSelected(index == selected);
    }

    static boolean on(Map<Setting<?>, Object> values, BooleanSetting setting) {
        return Boolean.TRUE.equals(values.get(setting));
    }

    static String word(Map<Setting<?>, Object> values, StringSetting setting) {
        Object word = values.get(setting);
        return word == null ? setting.defaultValue : (String) word;
    }

    static BottomBarPicture.Look look(Map<Setting<?>, Object> values) {
        BottomBarPicture.Look look = new BottomBarPicture.Look();
        look.seeThrough = on(values, Settings.SEE_THROUGH_BOTTOM_BAR);
        look.floating = look.seeThrough && on(values, Settings.FLOATING_BOTTOM_BAR);
        look.glass = look.floating && on(values, Settings.LIQUID_GLASS_BOTTOM_BAR);
        look.pillHeight = word(values, Settings.GLASS_BAR_HEIGHT);
        look.pillWidth = word(values, Settings.GLASS_BAR_WIDTH);
        look.corners = word(values, Settings.GLASS_CORNERS);
        look.opacity = word(values, Settings.GLASS_OPACITY);
        look.blur = on(values, Settings.GLASS_VIDEO_BLUR);
        look.blurStrength = word(values, Settings.GLASS_BLUR_STRENGTH);
        look.edgeLight = on(values, Settings.GLASS_EDGE_LIGHT);
        look.videoStops = "none".equals(word(values, Settings.FEED_VIDEOS_UNDER_BAR));
        look.moves = look.glass && BottomBarPicture.canMove() && on(values, Settings.GLASS_BAR_MOTION);
        look.hidesLine = on(values, Settings.HIDE_BOTTOM_BAR_LINE);
        return look;
    }

    void show(Map<Setting<?>, Object> values) {
        this.values = values;
        look = look(values);
        highlighted = on(values, Settings.GLASS_TAB_LENS);
        slides = highlighted && on(values, Settings.GLASS_TAB_SLIDE);
        swells = highlighted && on(values, Settings.GLASS_LIQUID_HOLD);
        tick = on(values, Settings.GLASS_HAPTICS) ? word(values, Settings.GLASS_HAPTIC_STYLE) : null;
        String height = word(values, Settings.BOTTOM_BAR_HEIGHT);
        String made = height + word(values, Settings.BOTTOM_TAB_ICON_STYLE) + on(values, Settings.HIDE_BOTTOM_TAB_LABELS);
        if (!made.equals(madeFor)) {
            madeFor = made;
            barHeight = SettingsUi.dp(getContext(), BottomBarHeight.heightFor(height));
            removeAllViews();
            for (int i = 0; i < tabs.size(); i++) addView(tab(getContext(), i));
        }
        requestLayout();
        invalidate();
    }

    /** Opens the tab at {@code index} the way TikTok would. Create and the like never stay picked. */
    private void pick(int index) {
        if (tabs.get(index).staysPicked && index != selected) {
            int was = selected;
            selected = index;
            showIcon((ViewGroup) getChildAt(was), was);
            showIcon((ViewGroup) getChildAt(index), index);
        }
        slideTo(selected);
    }

    private void slideTo(float target) {
        if (slide != null) slide.cancel();
        float from = at;
        float held = swell;
        slide = ValueAnimator.ofFloat(0f, 1f).setDuration(SLIDE_MS);
        slide.addUpdateListener(animation -> {
            float done = (float) animation.getAnimatedValue();
            float passing = from == target ? 0f : SLIDE_SWELL * (float) Math.sin(Math.PI * done);
            swell = Math.max(1f + passing, 1f + (held - 1f) * (1f - done));
            moveTo(from + (target - from) * done);
        });
        slide.start();
    }

    private void moveTo(float next) {
        at = next;
        int over = Math.round(next);
        if (over != ticked) {
            ticked = over;
            if (highlighted && tick != null) BottomBarPicture.tick(this, tick);
        }
        place();
    }

    private void hold(boolean now) {
        if (now == held || now && !swells && !look.moves) return;
        held = now;
        float from = press;
        long lasts = BottomBarPicture.pressMs(now);
        if (pressing != null) pressing.cancel();
        pressing = ValueAnimator.ofFloat(0f, 1f).setDuration(lasts);
        pressing.setInterpolator(new LinearInterpolator());
        pressing.addUpdateListener(animation -> {
            press = BottomBarPicture.press(Math.round(lasts * (float) animation.getAnimatedValue()), now, from);
            place();
        });
        pressing.start();
    }

    /** Puts the highlight where it belongs now, with the tabs under it grown by a held finger. */
    private void place() {
        float each = room.width() / (float) Math.max(1, tabs.size());
        float place = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? tabs.size() - 1 - at : at;
        slot.set(room.left + place * each, room.top, room.left + (place + 1) * each, room.bottom);
        lens = highlighted && picture.highlight(slot, tabs.size(), bar, look, highlight);
        float pressed = swells ? press : 0f;
        if (lens) picture.swell(highlight, look, swell, pressed);
        for (int i = 0; i < getChildCount(); i++) picture.press(getChildAt(i), highlight, lens ? pressed : 0f);
        invalidate();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        return true;
    }

    // TalkBack and a keyboard click the tabs themselves.
    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent event) {
        if (tabs.isEmpty() || room.width() <= 0) return false;
        float along = (event.getX() - room.left) / room.width() * tabs.size();
        if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) along = tabs.size() - along;
        float middle = Math.max(0f, Math.min(tabs.size() - 1f, along - 0.5f));
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (event.getY() < bar.top - SettingsUi.dp(getContext(), 8)) return false;
                getParent().requestDisallowInterceptTouchEvent(true);
                downOn = Math.round(middle);
                finger = event.getX();
                hold(true);
                if (swells) slideTo(middle);
                return true;
            case MotionEvent.ACTION_MOVE:
                finger = event.getX();
                if (slides || swells) {
                    if (slide != null) slide.cancel();
                    swell = slides ? 1f + SLIDE_SWELL : 1f;
                    moveTo(middle);
                } else {
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                hold(false);
                // Without Slide across the tabs, TikTok opens only the tab the finger went down on.
                if (slides || Math.round(middle) == downOn) pick(Math.round(middle));
                else slideTo(selected);
                return true;
            case MotionEvent.ACTION_CANCEL:
                hold(false);
                slideTo(selected);
                return true;
            default:
                return true;
        }
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = videoHeight + barHeight;
        all.set(0, 0, width, height);
        bar.set(0, videoHeight, width, height);
        picture.tabRoom(bar, look, room);
        int each = MeasureSpec.makeMeasureSpec(room.width() / Math.max(1, tabs.size()), MeasureSpec.EXACTLY);
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).measure(each, MeasureSpec.makeMeasureSpec(room.height(), MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(width, height);
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        for (int i = 0; i < getChildCount(); i++) {
            View tab = getChildAt(i);
            int place = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? tabs.size() - 1 - i : i;
            int x = room.left + place * tab.getMeasuredWidth();
            tab.layout(x, room.top, x + tab.getMeasuredWidth(), room.top + tab.getMeasuredHeight());
        }
        place();
    }

    @Override protected void onDraw(Canvas canvas) {
        picture.draw(canvas, all, bar, look, lens ? highlight : null, press, finger);
    }

    @Override protected void onDetachedFromWindow() {
        if (slide != null) slide.cancel();
        if (pressing != null) pressing.cancel();
        super.onDetachedFromWindow();
    }

    String selectedForTests() {
        return tabs.get(selected).name;
    }

    float lensWidthForTests() {
        return highlight.width();
    }

    float highlightForTests() {
        return at;
    }
}
