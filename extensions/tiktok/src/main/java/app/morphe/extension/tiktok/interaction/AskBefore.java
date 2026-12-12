/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.ConcurrentHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

/**
 * Ask before (#639): one switch that puts a short sheet asking if you're sure in front of the
 * actions that are hard to take back by accident.
 *
 * <p>Hushfeed's own Not interested and Block buttons ask through {@link #askFirst}. TikTok's
 * Not interested in its share and long press menu, and TikTok's unfollow, ask from a hook at the
 * top of the click: the hook stops TikTok's click, and a Yes runs that same click again through a
 * bridge the patch fills in, with {@link #passing} letting that one run through untouched. So a
 * Yes sends exactly what TikTok would have sent, and a Cancel sends nothing.
 */
public final class AskBefore {
    private static final String FAMILY = "ask before";
    private static final String USER = "com.ss.android.ugc.aweme.profile.model.User";
    private static final Object NO_FIELD = new Object();
    private static final ConcurrentHashMap<Class<?>, Object> USER_FIELDS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Object> USER_GETTERS = new ConcurrentHashMap<>();

    /** True only while a click a Yes let through runs again. TikTok's clicks run on the main thread. */
    private static boolean passing;

    /** Stands in for the sheet in tests: it gets the question and what a Yes runs. */
    interface Sheet {
        void show(String question, Runnable yes);
    }

    static volatile Sheet sheetForTests;
    /** Stands in for the patch's bridges in tests, which run TikTok's click again. */
    static volatile Runnable againForTests;

    private AskBefore() {
    }

    /**
     * Runs {@code go} now with the switch off. With it on, a sheet asks {@code question} first and
     * {@code go} runs only on Yes.
     *
     * <p>Named apart from every other method that shows text on purpose: SettingsL10nTest follows
     * a String that reaches a view by the method's name, so every caller hands in an English key.
     *
     * @param question the sheet's question, an English key
     */
    public static void askFirst(String question, Runnable go) {
        if (!Settings.ASK_BEFORE_ACTIONS.get()) {
            go.run();
            return;
        }
        Sheet stand = sheetForTests;
        if (stand != null) {
            stand.show(question, go);
            return;
        }
        // Posted, so a share menu that closes as its row is tapped is gone before the sheet shows.
        Utils.runOnMainThread(() -> showAskFirstSheet(question, go));
    }

    private static void showAskFirstSheet(String question, Runnable go) {
        try {
            Activity activity = Utils.getVisibleActivity();
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
                Logger.printDebug(() -> "No screen to ask on, so nothing was sent");
                return;
            }
            SettingsUi.syncDarkMode(activity);
            AlertDialog dialog = new AlertDialog.Builder(activity)
                    .setTitle(L10n.t(question))
                    .setPositiveButton(L10n.t("Yes"), (ignored, which) -> go.run())
                    .setNegativeButton(L10n.t("Cancel"), null)
                    .create();
            dialog.setOnShowListener(ignored -> {
                SettingsUi.styleStandardAlertDialog(dialog);
                if (dialog.getWindow() != null) AccountFacts.tintBars(dialog.getWindow().getDecorView());
                CopySheet.atTheBottom(dialog);
            });
            dialog.show();
        } catch (Throwable error) {
            Logger.printException(() -> "Could not show the Ask before sheet", error);
        }
    }

    /**
     * TikTok's Not interested in the share and long press menu, from the top of its click. True
     * stops TikTok's click: the sheet asks, and a Yes runs the click again.
     */
    public static boolean holdNotInterested(Object action, Object sharePackage, Context context) {
        if (passing) {
            passing = false;
            return false;
        }
        try {
            if (!Settings.ASK_BEFORE_ACTIONS.get()) return false;
            HookStatus.bound(FAMILY, "share menu not interested");
            askFirst("Not interested in this video?",
                    () -> again(() -> runNotInterested(action, sharePackage, context)));
            return true;
        } catch (Throwable failure) {
            HookStatus.threw(FAMILY, "share menu not interested", failure);
            return false;
        }
    }

    /**
     * TikTok's follow button's request, which both follows and unfollows, from its top. Only an
     * unfollow asks, read off the account's follow status before the request changes it; true
     * stops the request, and a Yes sends it again. {@code flag} is TikTok's own boolean.
     */
    public static boolean holdUnfollow(Object delegate, Object callback, int flag) {
        if (passing) {
            passing = false;
            return false;
        }
        try {
            if (!Settings.ASK_BEFORE_ACTIONS.get() || !unfollows(delegate)) return false;
            HookStatus.bound(FAMILY, "unfollow");
            askFirst("Unfollow this account?", () -> again(() -> runUnfollow(delegate, callback, flag != 0)));
            return true;
        } catch (Throwable failure) {
            HookStatus.threw(FAMILY, "unfollow", failure);
            return false;
        }
    }

    /**
     * The request of the Follow button on an account's profile, from its top. The profile's
     * Following button opens TikTok's sheet, and that sheet's Unfollow row sends this request at
     * once; TikTok's own confirm sheets and the button's plain tap send it too. Only an unfollow
     * asks, read off the profile's account before the request changes it; true stops the
     * request, and a Yes sends it again. {@code position} is TikTok's own int, handed back as is.
     */
    public static boolean holdProfileUnfollow(Object button, int position) {
        if (passing) {
            passing = false;
            return false;
        }
        try {
            if (!Settings.ASK_BEFORE_ACTIONS.get() || !isFollowing(accountOf(button))) return false;
            HookStatus.bound(FAMILY, "profile unfollow");
            askFirst("Unfollow this account?", () -> again(() -> runProfileUnfollow(button, position)));
            return true;
        } catch (Throwable failure) {
            HookStatus.threw(FAMILY, "profile unfollow", failure);
            return false;
        }
    }

    /** Runs TikTok's click again, and the hook at its top lets this one run through. */
    private static void again(Runnable click) {
        passing = true;
        try {
            Runnable stand = againForTests;
            if (stand != null) stand.run();
            else click.run();
        } finally {
            passing = false;
        }
    }

    /** Whether the account the button is for is followed now, so the request unfollows it. */
    static boolean unfollows(Object delegate) {
        return isFollowing(userOf(delegate));
    }

    /** Whether TikTok's account is followed now, so a request for it unfollows. */
    private static boolean isFollowing(Object user) {
        Object status = Reflect.property(user, "getFollowStatus", "followStatus");
        if (!(status instanceof Number)) return false;
        int value = ((Number) status).intValue();
        // 1 is following, 2 is following each other. 0 and a pending request (4) follow.
        return value == 1 || value == 2;
    }

    /** The account the follow button stands for: the one field of TikTok's User type it holds. */
    private static Object userOf(Object delegate) {
        if (delegate == null) return null;
        // Map.computeIfAbsent and Map.putIfAbsent are API 24; ConcurrentMap's putIfAbsent reaches API 23.
        Object found = USER_FIELDS.get(delegate.getClass());
        if (found == null) {
            found = userField(delegate.getClass());
            Object raced = USER_FIELDS.putIfAbsent(delegate.getClass(), found);
            if (raced != null) found = raced;
        }
        if (found == NO_FIELD) {
            HookStatus.missingMember(FAMILY, "field", delegate.getClass().getName(), USER);
            return null;
        }
        try {
            return ((Field) found).get(delegate);
        } catch (Throwable failure) {
            HookStatus.threw(FAMILY, "unfollow account", failure);
            return null;
        }
    }

    private static Object userField(Class<?> type) {
        for (Class<?> at = type; at != null && at != Object.class; at = at.getSuperclass()) {
            for (Field field : at.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || !USER.equals(field.getType().getName())) continue;
                field.setAccessible(true);
                return field;
            }
        }
        return NO_FIELD;
    }

    /**
     * The account a profile's Follow button stands for. The button holds no User of its own and
     * asks the profile page for it through its one getter of TikTok's User type.
     */
    private static Object accountOf(Object button) {
        if (button == null) return null;
        // Same API 23 route as userOf: ConcurrentHashMap get and putIfAbsent, never computeIfAbsent.
        Object found = USER_GETTERS.get(button.getClass());
        if (found == null) {
            found = userGetter(button.getClass());
            Object raced = USER_GETTERS.putIfAbsent(button.getClass(), found);
            if (raced != null) found = raced;
        }
        if (found == NO_FIELD) {
            HookStatus.missingMember(FAMILY, "method", button.getClass().getName(), USER);
            return null;
        }
        try {
            return ((Method) found).invoke(button);
        } catch (Throwable failure) {
            HookStatus.threw(FAMILY, "profile unfollow account", failure);
            return null;
        }
    }

    private static Object userGetter(Class<?> type) {
        for (Class<?> at = type; at != null && at != Object.class; at = at.getSuperclass()) {
            for (Method method : at.getDeclaredMethods()) {
                if (Modifier.isStatic(method.getModifiers()) || method.getParameterTypes().length != 0
                        || !USER.equals(method.getReturnType().getName())) continue;
                method.setAccessible(true);
                return method;
            }
        }
        return NO_FIELD;
    }

    /** Replaced at patch time with TikTok's Not interested click on the same action. */
    public static void runNotInterested(Object action, Object sharePackage, Context context) {
    }

    /** Replaced at patch time with TikTok's follow button's request on the same button. */
    public static void runUnfollow(Object delegate, Object callback, boolean flag) {
    }

    /** Replaced at patch time with the profile Follow button's request on the same button. */
    public static void runProfileUnfollow(Object button, int position) {
    }
}
