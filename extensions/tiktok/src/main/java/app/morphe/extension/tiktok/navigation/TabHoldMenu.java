/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.comment.CommentSearch;
import app.morphe.extension.tiktok.feed.GlassSheets;
import app.morphe.extension.tiktok.feed.SeeThroughBottomBar;
import app.morphe.extension.tiktok.interaction.GestureActions;
import app.morphe.extension.tiktok.interaction.VisualSearch;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.TikTokActivityHook;
import app.morphe.extension.tiktok.settings.preference.LocalWatchHistoryPreference;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

/**
 * The small menu a held Home, Inbox or Profile tab opens right above itself (#762), with the
 * actions the reader picked for that tab. A tap outside or Back closes it.
 *
 * <p>The holds themselves stay where they were: {@link HomeTabSettingsShortcut},
 * {@link InboxTabReadReceipts} and {@link ProfileTabWatchHistory} put the long press on the tab
 * and ask this first. While the switch is off, or no action is picked for a tab, {@link #isOn} is
 * false and each of them does what it always did. When the menu can't be shown, {@link #show}
 * answers false and the older hold runs.
 */
public final class TabHoldMenu {
    enum Tab { HOME, INBOX, PROFILE }

    /** One row: its name in the reader's language, its mark, and what a tap does. */
    static final class Item {
        final String label;
        final Drawable mark;
        final Action action;

        Item(String label, Drawable mark, Action action) {
            this.label = label;
            this.mark = mark;
            this.action = action;
        }
    }

    interface Action {
        void run() throws Exception;
    }

    private static final String SERVICE_MANAGER_CLASS = "com.ss.android.ugc.aweme.framework.services.ServiceManager";
    private static final String PROFILE_SERVICE_CLASS = "com.ss.android.ugc.aweme.profile.IProfileService";
    /** The account sheet's own opener, the one TikTok's Profile hold calls. */
    private static final String ACCOUNT_SHEET = "showInChooseAccountBottomSheet";
    /** TikTok's call leaves out the last six of the origin's parts with this mask. */
    private static final int ORIGIN_DEFAULTS = 0xfc;

    private static final int ROW_MIN_DP = 50;
    private static final int GAP_DP = 8;
    private static final int MARGIN_DP = 8;
    private static final int MIN_WIDTH_DP = 176;
    private static final int MAX_WIDTH_DP = 300;

    private static WeakReference<Dialog> open = new WeakReference<>(null);

    private TabHoldMenu() {
    }

    /** Whether holding the tab opens a menu: the switch is on and the tab has an action picked. */
    static boolean isOn(Tab tab) {
        if (!Settings.TAB_HOLD_MENU.get() || !SettingsStatus.feedNavigationEnabled) return false;
        switch (tab) {
            case HOME:
                return Settings.HOLD_HOME_SEARCH.get() || Settings.HOLD_HOME_FOLLOWING.get()
                        || Settings.HOLD_HOME_FRIENDS.get() || Settings.HOLD_HOME_OTHER_TABS.get()
                        || Settings.HOLD_HOME_REFRESH.get() || Settings.HOLD_HOME_CREATE.get()
                        || Settings.HOLD_HOME_IMAGE_SEARCH.get() || Settings.HOLD_HOME_SETTINGS.get();
            case INBOX:
                return Settings.HOLD_INBOX_READ_RECEIPTS.get() && SettingsStatus.hideReadReceiptsEnabled;
            default:
                return Settings.HOLD_PROFILE_SETTINGS.get() || Settings.HOLD_PROFILE_WATCH_HISTORY.get()
                        || Settings.HOLD_PROFILE_ACTIVITY_CENTER.get() || Settings.HOLD_PROFILE_SWITCH_ACCOUNT.get();
        }
    }

    /** Whether the held tab's menu has a row for these settings, so there's a way back to them. */
    static boolean leadsToSettings(Tab tab) {
        return isOn(tab) && (tab == Tab.HOME ? Settings.HOLD_HOME_SETTINGS.get()
                : tab == Tab.PROFILE && Settings.HOLD_PROFILE_SETTINGS.get());
    }

    /** Shows the tab's menu above it. False when it isn't on or can't be shown. */
    static boolean show(Tab tab) {
        try {
            if (!isOn(tab)) return false;
            Activity activity = HomeTabSettingsShortcut.front();
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return false;
            View anchor = tab == Tab.HOME ? FeedVisibility.homeTabView(activity)
                    : tab == Tab.INBOX ? FeedVisibility.inboxTabView(activity)
                    : FeedVisibility.profileTabView(activity);
            if (anchor == null || !anchor.isAttachedToWindow()) return false;
            SettingsUi.syncDarkMode(activity);
            List<Item> items = items(activity, tab, anchor);
            if (items.isEmpty()) return false;
            dismiss();
            Dialog dialog = build(activity, anchor, items);
            dialog.show();
            open = new WeakReference<>(dialog);
            Logger.printInfo(() -> "Held tab menu shown for " + tab + " with " + items.size() + " rows");
            return true;
        } catch (Throwable error) {
            Logger.printException(() -> "Could not show the held tab's menu", error);
            return false;
        }
    }

    /** The rows picked for the tab that lead somewhere right now. */
    static List<Item> items(Activity activity, Tab tab, View anchor) {
        List<Item> items = new ArrayList<>();
        if (tab == Tab.HOME) {
            homeItems(activity, items);
        } else if (tab == Tab.INBOX) {
            boolean hidden = Settings.HIDE_READ_RECEIPTS.get();
            items.add(new Item(L10n.t(activity, hidden ? "Show read receipts" : "Hide read receipts"),
                    mark(activity, ShortcutGlyph.Kind.CHECKS), () -> InboxTabReadReceipts.flip(anchor)));
        } else {
            profileItems(activity, items);
        }
        return items;
    }

    private static void homeItems(Activity activity, List<Item> items) {
        if (Settings.HOLD_HOME_SEARCH.get()) {
            items.add(new Item(L10n.t(activity, "Search"),
                    new CommentSearch.SearchGlyphDrawable(activity, SettingsUi.textPrimary()),
                    () -> GestureActions.openSearchPage(activity)));
        }
        if (Settings.HOLD_HOME_FOLLOWING.get() && FeedTabs.has(NavigationTabOptions.FOLLOWING)) {
            items.add(feedTab(activity, NavigationTabOptions.FOLLOWING, ShortcutGlyph.Kind.PERSON));
        }
        if (Settings.HOLD_HOME_FRIENDS.get()) {
            // Friends is a feed tab on some accounts and a bottom tab on others.
            String bottom = StartPage.tagFor(StartPage.FRIENDS);
            if (FeedTabs.has(NavigationTabOptions.FRIENDS)) {
                items.add(feedTab(activity, NavigationTabOptions.FRIENDS, ShortcutGlyph.Kind.PEOPLE));
            } else if (StartPage.FRIENDS_TAB_TAG.equals(bottom)) {
                items.add(new Item(L10n.t(activity, "Friends"), mark(activity, ShortcutGlyph.Kind.PEOPLE),
                        () -> orSaySo(FeedTabs.openTag(activity, bottom))));
            }
        }
        if (Settings.HOLD_HOME_OTHER_TABS.get()) {
            List<String> keys = FeedTabs.keys();
            // Alone on the strip, For You's name is taken off, and then the other tabs here are
            // ones kept for this menu.
            boolean forYouNamed = !Settings.HIDE_FEED_TAB_STRIP.get()
                    && !(keys.size() > 1 && NavigationTabsFilter.shouldHideLoneForYouHeader());
            for (String key : keys) {
                if (NavigationTabOptions.FOLLOWING.equals(key) || NavigationTabOptions.FRIENDS.equals(key)) continue;
                // With its name on screen For You is one tap away, and Home itself goes back to it.
                if (NavigationTabOptions.HOT.equals(key) && forYouNamed) continue;
                items.add(feedTab(activity, key, ShortcutGlyph.Kind.FEED));
            }
        }
        if (Settings.HOLD_HOME_REFRESH.get()) {
            items.add(new Item(L10n.t(activity, "Refresh For You"), mark(activity, ShortcutGlyph.Kind.REFRESH),
                    () -> orSaySo(FeedRefresh.startOver(activity))));
        }
        if (Settings.HOLD_HOME_CREATE.get()) {
            items.add(new Item(L10n.t(activity, "Create"), mark(activity, ShortcutGlyph.Kind.PLUS),
                    () -> orSaySo(GestureActions.openCamera(activity))));
        }
        // Only over a post: the picture on screen is what it searches for.
        if (Settings.HOLD_HOME_IMAGE_SEARCH.get() && VisualSearch.canSearch()) {
            items.add(new Item(L10n.t(activity, "Search this image"), mark(activity, ShortcutGlyph.Kind.IMAGE_SEARCH),
                    () -> VisualSearch.open(activity)));
        }
        if (Settings.HOLD_HOME_SETTINGS.get()) items.add(settings(activity));
    }

    private static void profileItems(Activity activity, List<Item> items) {
        if (Settings.HOLD_PROFILE_SETTINGS.get()) items.add(settings(activity));
        if (Settings.HOLD_PROFILE_WATCH_HISTORY.get()) {
            items.add(new Item(L10n.t(activity, "Watch history"), mark(activity, ShortcutGlyph.Kind.CLOCK), () -> {
                // The list kept on the phone when the Profile hold is set to open that one (#172).
                if (ProfileTabWatchHistory.opensLocalHistory()) LocalWatchHistoryPreference.showOverFeed(activity);
                else ProfileTabWatchHistory.openTikTokWatchHistory(activity);
            }));
        }
        if (Settings.HOLD_PROFILE_ACTIVITY_CENTER.get()) {
            items.add(new Item(L10n.t(activity, "Activity center"), mark(activity, ShortcutGlyph.Kind.BELL),
                    () -> ProfileTabWatchHistory.openActivityCenter(activity)));
        }
        // TikTok's own hold shows its sheet only to someone signed in.
        if (Settings.HOLD_PROFILE_SWITCH_ACCOUNT.get() && StartPage.signedIn()) {
            items.add(new Item(L10n.t(activity, "Switch account"), mark(activity, ShortcutGlyph.Kind.SWITCH),
                    () -> openAccountSheet(activity)));
        }
    }

    private static Item settings(Context context) {
        return new Item(L10n.t(context, "Hushfeed settings"), mark(context, ShortcutGlyph.Kind.GEAR),
                TikTokActivityHook::openSettings);
    }

    private static Item feedTab(Activity activity, String key, ShortcutGlyph.Kind kind) {
        List<TabOption> named = NavigationTabOptions.optionsForKeys(java.util.Collections.singleton(key));
        String label = named.isEmpty() ? key : L10n.t(activity, named.get(0).label);
        return new Item(label, mark(activity, kind), () -> orSaySo(FeedTabs.open(activity, key)));
    }

    private static ShortcutGlyph mark(Context context, ShortcutGlyph.Kind kind) {
        return new ShortcutGlyph(context, kind, SettingsUi.textPrimary());
    }

    private static void orSaySo(boolean opened) {
        if (!opened) Utils.showToastShort(L10n.t("TikTok didn't open that page"));
    }

    /**
     * Shows TikTok's own account sheet the way its Profile hold does. The sheet does the switching
     * once the reader picks an account in it; nothing here touches an account.
     */
    static void openAccountSheet(Activity activity) throws ReflectiveOperationException {
        Class<?> managers = FeedTabs.classes.named(SERVICE_MANAGER_CLASS);
        Class<?> profiles = FeedTabs.classes.named(PROFILE_SERVICE_CLASS);
        Object manager = managers.getMethod("get").invoke(null);
        Object profile = managers.getMethod("getService", Class.class).invoke(manager, profiles);
        Object fragments = activity.getClass().getMethod("getSupportFragmentManager").invoke(activity);
        for (Method method : profiles.getMethods()) {
            Class<?>[] takes = method.getParameterTypes();
            if (!ACCOUNT_SHEET.equals(method.getName()) || takes.length != 6) continue;
            Object from = sheetOrigin(takes[1]);
            method.invoke(profile, fragments, from, "switch_account_long_press", null, null, null);
            return;
        }
        throw new NoSuchMethodException(ACCOUNT_SHEET);
    }

    /** Where the sheet was opened from, in TikTok's own class: two names and four left out. */
    private static Object sheetOrigin(Class<?> type) throws ReflectiveOperationException {
        Constructor<?> maker = type.getDeclaredConstructor(String.class, String.class, String.class,
                String.class, String.class, String.class, int.class);
        maker.setAccessible(true);
        return maker.newInstance("homepage_hot", "long_press", null, null, null, null, ORIGIN_DEFAULTS);
    }

    private static Dialog build(Activity activity, View anchor, List<Item> items) {
        Dialog dialog = new Dialog(activity, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        dialog.setTitle(L10n.t(activity, "Menu on a held bottom tab"));
        dialog.setCanceledOnTouchOutside(true);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = SettingsUi.dp(activity, 6);
        list.setPadding(0, pad, 0, pad);
        for (Item item : items) list.addView(row(activity, dialog, item));
        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        scroll.addView(list);
        dialog.setContentView(scroll);

        View root = anchor.getRootView();
        int[] at = new int[2];
        root.getLocationOnScreen(at);
        Rect screen = new Rect(at[0], at[1], at[0] + root.getWidth(), at[1] + root.getHeight());
        anchor.getLocationOnScreen(at);
        int margin = SettingsUi.dp(activity, MARGIN_DP);
        int bottom = barTop(anchor) - SettingsUi.dp(activity, GAP_DP);
        int widest = Math.min(SettingsUi.dp(activity, MAX_WIDTH_DP), screen.width() - 2 * margin);
        int tallest = Math.max(SettingsUi.dp(activity, ROW_MIN_DP), bottom - statusBar(root) - screen.top - margin);
        list.setMinimumWidth(Math.min(widest, SettingsUi.dp(activity, MIN_WIDTH_DP)));
        scroll.measure(View.MeasureSpec.makeMeasureSpec(widest, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(tallest, View.MeasureSpec.AT_MOST));
        int width = scroll.getMeasuredWidth();
        int height = scroll.getMeasuredHeight();
        int left = left(at[0], anchor.getWidth(), width, screen.left, screen.right, margin);
        place(dialog, left, bottom - height, width, height);
        return dialog;
    }

    private static View row(Context context, Dialog dialog, Item item) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int side = SettingsUi.dp(context, 16);
        row.setPaddingRelative(side, SettingsUi.dp(context, 6), side, SettingsUi.dp(context, 6));
        row.setMinimumHeight(SettingsUi.dp(context, ROW_MIN_DP));
        ImageView mark = new ImageView(context);
        mark.setImageDrawable(item.mark);
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = SettingsUi.dp(context, 24);
        row.addView(mark, new LinearLayout.LayoutParams(size, size));
        TextView name = new TextView(context);
        name.setText(item.label);
        name.setTextSize(SettingsUi.TEXT_TITLE);
        name.setTextColor(SettingsUi.textPrimary());
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout.LayoutParams beside = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        beside.setMarginStart(SettingsUi.dp(context, 14));
        row.addView(name, beside);
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(SettingsUi.rippleTint()), null,
                new ColorDrawable(Color.WHITE)));
        row.setOnClickListener(view -> {
            dialog.dismiss();
            run(item);
        });
        return row;
    }

    private static void run(Item item) {
        try {
            Logger.printInfo(() -> "Held tab menu: " + item.label);
            item.action.run();
        } catch (Throwable error) {
            Throwable cause = error instanceof InvocationTargetException && error.getCause() != null
                    ? error.getCause() : error;
            Logger.printException(() -> "The held tab's menu could not run a row", cause);
            Utils.showToastShort(L10n.t("TikTok didn't open that page"));
        }
    }

    /** The top of the bar the tab sits in, or of the floating pill where that stands higher. */
    static int barTop(View tab) {
        int[] at = new int[2];
        tab.getLocationOnScreen(at);
        int top = at[1];
        for (ViewParent up = tab.getParent(); up instanceof View; up = up.getParent()) {
            View bar = (View) up;
            int rise = SeeThroughBottomBar.riseOver(bar);
            if (rise <= 0) continue;
            bar.getLocationOnScreen(at);
            top = Math.min(top, at[1] - rise);
        }
        return top;
    }

    /**
     * Where the menu's left edge goes: level with the outer edge of the first or last tab in the
     * bar, centered over any other, and never closer to the screen's edge than {@code margin}.
     */
    static int left(int tab, int tabWidth, int width, int screenLeft, int screenRight, int margin) {
        int left;
        if (tab - screenLeft < tabWidth / 2) {
            left = tab;
        } else if (screenRight - (tab + tabWidth) < tabWidth / 2) {
            left = tab + tabWidth - width;
        } else {
            left = tab + (tabWidth - width) / 2;
        }
        return Math.max(screenLeft + margin, Math.min(left, screenRight - margin - width));
    }

    private static int statusBar(View root) {
        return root.getRootWindowInsets() == null ? 0 : root.getRootWindowInsets().getSystemWindowInsetTop();
    }

    /** Puts the window at a spot on the screen, dressed like Hushfeed's other popups and undimmed. */
    private static void place(Dialog dialog, int left, int top, int width, int height) {
        Window window = dialog.getWindow();
        if (window == null) return;
        window.setBackgroundDrawable(SettingsUi.dialogPanel(dialog.getContext()));
        GlassSheets.ownDialog(window, SettingsUi.liftedSurface());
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setLayout(width, height);
        WindowManager.LayoutParams at = window.getAttributes();
        at.gravity = Gravity.TOP | Gravity.LEFT;
        at.x = left;
        at.y = top;
        window.setAttributes(at);
        View decor = window.getDecorView();
        decor.setPadding(0, 0, 0, 0);
        // The window's own origin can sit under the status bar or beside a cutout, so the first
        // layout's real spot is read and the difference taken out before anything is drawn.
        decor.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                decor.getViewTreeObserver().removeOnPreDrawListener(this);
                int[] now = new int[2];
                decor.getLocationOnScreen(now);
                if (now[0] == left && now[1] == top) return true;
                WindowManager.LayoutParams moved = window.getAttributes();
                moved.x += left - now[0];
                moved.y += top - now[1];
                window.setAttributes(moved);
                return false;
            }
        });
    }

    /** Closes a menu on screen, as when the main screen it belongs to goes. */
    static void dismiss() {
        Dialog dialog = open.get();
        open = new WeakReference<>(null);
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
    }

    @Nullable
    static Dialog openForTests() {
        return open.get();
    }
}
