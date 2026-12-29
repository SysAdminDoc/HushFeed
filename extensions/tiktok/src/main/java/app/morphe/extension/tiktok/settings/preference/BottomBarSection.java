/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A heading in {@link BottomBarEditorView} that folds the rows under it away. */
final class BottomBarSection extends LinearLayout {
    final LinearLayout rows;
    private final LinearLayout heading;
    private final ImageView arrow;

    BottomBarSection(Context context, String title, Runnable tapped) {
        super(context);
        setOrientation(VERTICAL);
        heading = new LinearLayout(context) {
            @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                info.setClassName(Button.class.getName());
                info.addAction(isOpen() ? AccessibilityNodeInfo.AccessibilityAction.ACTION_COLLAPSE
                        : AccessibilityNodeInfo.AccessibilityAction.ACTION_EXPAND);
            }

            @Override public boolean performAccessibilityAction(int action, Bundle arguments) {
                if (action != AccessibilityNodeInfo.ACTION_EXPAND && action != AccessibilityNodeInfo.ACTION_COLLAPSE) {
                    return super.performAccessibilityAction(action, arguments);
                }
                return (action == AccessibilityNodeInfo.ACTION_COLLAPSE) == isOpen() && performClick();
            }
        };
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setMinimumHeight(SettingsUi.dp(context, 48));
        heading.setBackground(SettingsUi.pressAndFocusOver(context, SettingsUi.RADIUS_CARD, new ColorDrawable(Color.TRANSPARENT)));
        TextView words = SettingsUi.text(context, title, SettingsUi.TEXT_LABEL, SettingsUi.heading(), Typeface.BOLD);
        words.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        heading.addView(words, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        arrow = new ImageView(context);
        arrow.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = SettingsUi.dp(context, 24);
        heading.addView(arrow, new LayoutParams(size, size));
        heading.setContentDescription(title);
        heading.setFocusable(true);
        heading.setOnClickListener(view -> tapped.run());
        addView(heading, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        rows = new LinearLayout(context);
        rows.setOrientation(VERTICAL);
        addView(rows, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        setOpen(false);
    }

    boolean isOpen() {
        return rows.getVisibility() == VISIBLE;
    }

    void setOpen(boolean open) {
        rows.setVisibility(open ? VISIBLE : GONE);
        arrow.setImageDrawable(new SettingsMenuPreference.ChevronDrawable(getContext(), open ? -1 : 1));
    }

    LinearLayout headingForTests() {
        return heading;
    }
}
