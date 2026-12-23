/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.profile;

import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Takes the blue "+" off your own picture on your own profile (#783). TikTok adds it to the
 * avatar's view some time after the bind and shows it again on later ones, so the avatar's
 * layout passes are watched for it.
 */
public final class ProfilePhotoPlus {
    private static final String FAMILY = "profile photo plus";
    /** What every badge TikTok puts on an avatar answers to. Its name survives R8 on 48.3.3. */
    static final String BADGE_METHOD = "setContainerView";

    /** The values never hold the view strongly, or no profile would ever be let go. */
    private static final Map<View, Keeper> KEPT = new WeakHashMap<>();

    private ProfilePhotoPlus() {
    }

    /** From the bind of the avatar at the top of a profile, with that profile's account. */
    static void bound(View avatar, @Nullable String uid) {
        if (!(avatar instanceof ViewGroup)) return;
        Keeper keeper;
        synchronized (KEPT) {
            keeper = KEPT.get(avatar);
            if (keeper == null) {
                if (uid == null || !uid.equals(SignedInUser.id())) return;
                keeper = new Keeper();
                KEPT.put(avatar, keeper);
                avatar.addOnLayoutChangeListener(keeper);
            }
        }
        keeper.uid = uid;
        keeper.keep((ViewGroup) avatar);
    }

    /** Changing the switch also updates the profile already open under Settings. */
    public static void refresh() {
        List<View> avatars;
        synchronized (KEPT) {
            avatars = new ArrayList<>(KEPT.keySet());
        }
        Utils.runOnMainThread(() -> {
            for (View avatar : avatars) {
                Keeper keeper;
                synchronized (KEPT) {
                    keeper = KEPT.get(avatar);
                }
                if (keeper != null) keeper.keep((ViewGroup) avatar);
            }
        });
    }

    /**
     * The "+" showing on {@code avatar}: a badge of its own with one icon in it and nothing else,
     * in the lower half and well smaller than the picture. A LIVE or Thoughts mark holds more.
     */
    @Nullable static View plusOn(ViewGroup avatar) {
        for (int index = avatar.getChildCount() - 1; index >= 0; index--) {
            View child = avatar.getChildAt(index);
            if (child.getVisibility() != View.VISIBLE || !(child instanceof ViewGroup badge)) continue;
            if (badge.getChildCount() != 1 || !(badge.getChildAt(0) instanceof ImageView)) continue;
            if (child.getWidth() <= 0 || child.getWidth() * 2 > avatar.getWidth()) continue;
            if (child.getTop() + child.getBottom() <= avatar.getHeight()) continue;
            if (isBadge(child.getClass())) return child;
        }
        return null;
    }

    private static boolean isBadge(Class<?> type) {
        for (Method method : type.getMethods()) {
            if (BADGE_METHOD.equals(method.getName()) && method.getParameterTypes().length == 1) return true;
        }
        return false;
    }

    private static final class Keeper implements View.OnLayoutChangeListener {
        @Nullable String uid;
        /** The "+" put away from here, so only that one comes back. */
        private WeakReference<View> hidden = new WeakReference<>(null);

        @Override public void onLayoutChange(View view, int left, int top, int right, int bottom,
                int oldLeft, int oldTop, int oldRight, int oldBottom) {
            keep((ViewGroup) view);
        }

        void keep(ViewGroup avatar) {
            try {
                if (LocalProfileAppearance.ownProfile(uid, Settings.HIDE_PROFILE_PHOTO_PLUS)) {
                    View plus = plusOn(avatar);
                    if (plus == null) return;
                    plus.setVisibility(View.GONE);
                    hidden = new WeakReference<>(plus);
                    HookStatus.bound(FAMILY, "hidden");
                    return;
                }
                View plus = hidden.get();
                hidden = new WeakReference<>(null);
                if (plus != null && plus.getParent() == avatar) plus.setVisibility(View.VISIBLE);
            } catch (RuntimeException error) {
                Logger.printException(() -> "Could not hide the + on your profile photo", error);
            }
        }
    }
}
