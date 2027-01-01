/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.content.Context;
import android.net.Uri;
import android.view.View;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.navigation.ProfileTabWatchHistory;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * A Visit profile row at the top of the menu a held story ring opens in the stories tray (#866),
 * which TikTok fills with its mute choices alone. A tap on the ring plays the story, so the tray
 * had no way to the profile. TikTok's servers pick one of two menus for an account: a sheet with
 * several mutes, or a small popup at the ring with a single one.
 */
@SuppressWarnings("unused")
public final class StoryRingMenu {
    private static final String FAMILY = "story ring menu";
    /** Kotlin keeps its own names in TikTok, so the row's action is found by this one. */
    private static final String FUNCTION = "kotlin.jvm.functions.Function1";
    /** The popup's rows take no argument, and answer whether the popup closes. */
    private static final String POPUP_FUNCTION = "kotlin.jvm.functions.Function0";
    private static final String ICON = "icon_person";

    /** The account whose ring is held, for the popup TikTok builds next without being given it. */
    private static WeakReference<Object> held = new WeakReference<>(null);
    private static WeakReference<Context> heldOn = new WeakReference<>(null);

    private StoryRingMenu() {
    }

    /** The row's words, or null to leave the menu as TikTok made it. */
    @Nullable
    public static CharSequence profileRow(@Nullable Context context, @Nullable Object user) {
        if (context == null || !Settings.STORY_RING_VISIT_PROFILE.get()) return null;
        if (address(user) == null) {
            HookStatus.bound(FAMILY, "no account");
            return null;
        }
        HookStatus.bound(FAMILY, "row added");
        return L10n.t(context, "Visit profile");
    }

    /** What the row does, as the Kotlin function TikTok's menu runs. Null leaves the row to close the menu. */
    @Nullable
    public static Object profileAction(Context context, Object user) {
        return action(FUNCTION, null, context, user);
    }

    /** The ring TikTok is about to open its popup for. */
    public static void holding(@Nullable View ring, @Nullable Object user) {
        held = new WeakReference<>(user);
        heldOn = new WeakReference<>(ring == null ? null : ring.getContext());
    }

    /** The popup's groups of rows, with Visit profile ahead of TikTok's own, or as they came. */
    public static List<?> popupRows(List<?> groups) {
        Object user = held.get();
        Context context = heldOn.get();
        holding(null, null);
        try {
            CharSequence words = user == null ? null : profileRow(context, user);
            if (words == null) return groups;
            List<?> first = (List<?>) groups.get(0);
            Object action = action(POPUP_FUNCTION, Boolean.TRUE, context, user);
            if (action == null) return groups;
            List<Object> rows = new ArrayList<>(first);
            rows.add(0, popupRow(first.get(0).getClass(), words, action));
            List<Object> changed = new ArrayList<>(groups);
            changed.set(0, rows);
            return changed;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "popup row", failure);
            return groups;
        }
    }

    /** One row: words, action, icon in front, icon behind, color, and that it can be tapped and stays on one line. */
    private static Object popupRow(Class<?> type, CharSequence words, Object action) throws ReflectiveOperationException {
        int icon = Math.max(0, ResourceUtils.getIdentifier(ResourceType.RAW, ICON));
        for (Constructor<?> constructor : type.getDeclaredConstructors()) {
            if (constructor.getParameterTypes().length != 10) continue;
            constructor.setAccessible(true);
            return constructor.newInstance(words, action, icon, null, 0, null, 0, true, true, null);
        }
        throw new NoSuchMethodException("the popup's row no longer takes ten values");
    }

    @Nullable
    private static Object action(String name, @Nullable Object answer, Context context, Object user) {
        try {
            Class<?> function = Class.forName(name, false, user.getClass().getClassLoader());
            return Proxy.newProxyInstance(function.getClassLoader(), new Class<?>[] {function}, (proxy, method, arguments) -> {
                switch (method.getName()) {
                    case "invoke":
                        open(context, user);
                        return answer;
                    case "toString":
                        return "Hushfeed Visit profile row";
                    case "hashCode":
                        return System.identityHashCode(proxy);
                    case "equals":
                        return arguments != null && arguments.length == 1 && proxy == arguments[0];
                    default:
                        throw new IllegalStateException("Unexpected story ring row call " + method.getName());
                }
            });
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "row action", failure);
            return null;
        }
    }

    static void open(Context context, Object user) {
        String address = address(user);
        try {
            if (address == null) throw new IllegalStateException("the account has no id");
            ProfileTabWatchHistory.openRoute(context, address);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "open profile", failure);
            Logger.printException(() -> "Could not open a story ring's profile", failure);
            Utils.showToastShort(L10n.t("Couldn't open that profile. Try again."));
        }
    }

    /** TikTok's own address for an account's profile, or null without the account's id. */
    @Nullable
    static String address(@Nullable Object user) {
        if (user == null) return null;
        String uid = Reflect.string(user, "getUid", "uid");
        if (uid == null || uid.isEmpty() || "0".equals(uid)) return null;
        String secure = Reflect.string(user, "getSecUid", "secUid");
        String address = "aweme://user/profile/" + Uri.encode(uid);
        return secure == null || secure.isEmpty() ? address : address + "?sec_user_id=" + Uri.encode(secure);
    }
}
