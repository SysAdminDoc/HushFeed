/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.seekbar;

import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.SeekBar;

import androidx.annotation.Nullable;

import java.lang.reflect.Field;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.interaction.FeedSeek;

/**
 * Android updates the slider for TalkBack without starting or ending a drag. TikTok only seeks
 * on release, so the next player tick would undo the change. Use the row's own player instead.
 */
final class SeekbarAccessibility extends View.AccessibilityDelegate {
    private static final WeakHashMap<LinearLayout, Boolean> BOUND = new WeakHashMap<>();

    private final LinearLayout row;
    private SeekbarTime.Tick tick;

    private SeekbarAccessibility(LinearLayout row) {
        this.row = row;
    }

    static void update(LinearLayout row, @Nullable SeekbarTime.Tick tick) {
        boolean usable = tick != null && !tick.hidden && tick.aid != null && !tick.aid.isEmpty()
                && tick.durationMs > 0;
        if (!usable && !BOUND.containsKey(row)) return;
        Object child = Reflect.invoke(row, "getMutableSeekBar");
        if (!(child instanceof SeekBar slider)) return;
        View.AccessibilityDelegate current;
        try {
            current = delegateOf(slider);
        } catch (ReflectiveOperationException | SecurityException unreadable) {
            return; // Can't safely replace an unknown delegate.
        }
        if (!usable) {
            if (current instanceof SeekbarAccessibility ours && ours.row == row) {
                slider.setAccessibilityDelegate(null);
            }
            BOUND.remove(row);
            return;
        }
        if (current == null) {
            current = new SeekbarAccessibility(row);
            slider.setAccessibilityDelegate(current);
            BOUND.put(row, true);
        }
        if (current instanceof SeekbarAccessibility ours && ours.row == row) ours.tick = tick;
    }

    private static View.AccessibilityDelegate delegateOf(View view) throws ReflectiveOperationException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return view.getAccessibilityDelegate();
        Field field = View.class.getDeclaredField("mAccessibilityDelegate");
        field.setAccessible(true);
        return (View.AccessibilityDelegate) field.get(view);
    }

    /** The landscape panel always returns null for getPlayerManager. Its player component owns it. */
    @Nullable
    private static Object player(Object listener, String aid) {
        Object panel = Reflect.readField(listener, "LLLIIIIL");
        if (panel != null) {
            if (!Boolean.FALSE.equals(Reflect.readField(listener, "LLLFZ"))) return null;
            Object current = Reflect.invoke(panel, "getCurrentAweme");
            return matches(listener, "LLJZIJLIL", current, aid) ? panel : null;
        }

        Object component;
        Object landscape = Reflect.readField(listener, "LLJLIL");
        boolean cell = landscape != null && Boolean.FALSE.equals(Reflect.readField(listener, "LLLFF"));
        if (cell) {
            if (!matches(listener, "LLJZIJLIL", Reflect.invoke(landscape, "getCurrentAweme"), aid)) return null;
            component = landscapePlayer(landscape);
        } else if (Boolean.FALSE.equals(Reflect.readField(listener, "LLJLLL"))) {
            component = Reflect.invoke(Reflect.readField(listener, "LLLIILIL"), "getValue");
        } else {
            return null;
        }
        Object holder = Reflect.invoke(Reflect.invoke(component, "Et"), "LJLJLJ");
        Object current = Reflect.invoke(holder, "getAweme");
        return matches(listener, cell ? "LLJZIJLIL" : "LLLFFI", current, aid) ? component : null;
    }

    private static boolean matches(Object listener, String field, Object current, String aid) {
        Object bound = Reflect.readField(listener, field);
        return aid.equals(Reflect.invoke(bound, "getAid")) && aid.equals(Reflect.invoke(current, "getAid"));
    }

    @Nullable
    private static Object landscapePlayer(Object panel) {
        Object scope = Reflect.invoke(panel, "t3");
        if (scope == null) return null;
        try {
            ClassLoader loader = panel.getClass().getClassLoader();
            Class<?> ability = loader.loadClass(
                    "com.ss.android.ugc.aweme.feed.landscape.component.ability.LandscapeFeedPlayerAbility");
            return loader.loadClass("X.050x").getMethod("LIZ", loader.loadClass("X.03Ll"), Class.class, String.class)
                    .invoke(null, scope, ability, null);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            Logger.printException(() -> "Could not find the current landscape player", unavailable);
            return null;
        }
    }

    @Override
    public boolean performAccessibilityAction(View host, int action, Bundle args) {
        boolean set = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                && action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId();
        boolean forward = action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD;
        if ((!set && !forward && action != AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
                || !(host instanceof SeekBar slider) || !(SeekbarTime.isEnabled() || SeekbarHandle.isEnabled())) {
            return super.performAccessibilityAction(host, action, args);
        }
        Object listener = Reflect.invoke(row, "getMOnSeekBarChangeListener");
        if (slider != Reflect.invoke(row, "getMutableSeekBar") || row != Reflect.readField(listener, "LL")
                || !(Reflect.readField(listener, "LLLFZ") instanceof Boolean
                || Reflect.readField(listener, "LLLFF") instanceof Boolean
                || Reflect.readField(listener, "LLJLLL") instanceof Boolean)) {
            return super.performAccessibilityAction(host, action, args);
        }
        if (!slider.isEnabled() || !slider.isShown() || slider.isPressed()
                || !slider.getGlobalVisibleRect(new Rect())
                || !Boolean.TRUE.equals(Reflect.invoke(slider, "getCanDrag"))) return false;
        for (View view = slider; view != null; view = view.getParent() instanceof View parent ? parent : null) {
            if (view.getAlpha() <= 0) return false;
        }

        if (tick == null || tick.aid == null) return false;
        Object panel = player(listener, tick.aid);
        if (panel == null) return false;

        int min = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? slider.getMin() : 0;
        int range = slider.getMax() - min;
        if (range <= 0) return false;
        int target;
        if (set) {
            if (args == null) return false;
            float value = args.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, Float.NaN);
            if (Float.isNaN(value) || Float.isInfinite(value)) return false;
            target = Math.round(value);
        } else {
            // The same 5% step as Android's AbsSeekBar.
            int step = Math.max(1, Math.round(range / 20f));
            target = slider.getProgress() + (forward ? step : -step);
        }
        target = Math.max(min, Math.min(target, slider.getMax()));
        if (target == slider.getProgress()) return false;
        long position = Math.round((target - min) * (double) tick.durationMs / range);
        if (!FeedSeek.seekTo(panel, position, tick.durationMs)) return false;
        slider.setProgress(target);
        return true;
    }
}
