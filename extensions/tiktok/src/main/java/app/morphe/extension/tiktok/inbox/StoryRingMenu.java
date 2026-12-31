/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.Nullable;

import java.lang.reflect.Proxy;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.navigation.ProfileTabWatchHistory;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * A Visit profile row at the top of the menu a held story ring opens in the stories tray (#866),
 * which TikTok fills with its mute choices alone. A tap on the ring plays the story, so the tray
 * had no way to the profile.
 */
@SuppressWarnings("unused")
public final class StoryRingMenu {
    private static final String FAMILY = "story ring menu";
    /** Kotlin keeps its own names in TikTok, so the row's action is found by this one. */
    private static final String FUNCTION = "kotlin.jvm.functions.Function1";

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
        try {
            Class<?> function = Class.forName(FUNCTION, false, user.getClass().getClassLoader());
            return Proxy.newProxyInstance(function.getClassLoader(), new Class<?>[] {function}, (proxy, method, arguments) -> {
                switch (method.getName()) {
                    case "invoke":
                        open(context, user);
                        return null;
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
