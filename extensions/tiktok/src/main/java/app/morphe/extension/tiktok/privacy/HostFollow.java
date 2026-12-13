/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.privacy;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Executor;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.settings.L10n;

/**
 * Follow from Hushfeed's LIVE menu (#413, #554): the LIVE's small window and a LIVE watched with
 * Watch LIVEs unseen show none of the room's own Follow. A tap sends the request TikTok's own
 * Follow sends, through TikTok's general request service, the way Account cleanup's unfollow
 * goes, so it needs Account cleanup patched. A second tap while one is out sends nothing more.
 */
public final class HostFollow {
    /** The accounts whose follow is out, by id. */
    private static final Set<String> SENDING = new HashSet<>();

    /** Stand-ins for a test: TikTok's services, and where a request's thread comes from. */
    static volatile AccountCleanupSources.Services servicesForTests;
    static volatile Executor executorForTests;

    private HostFollow() {
    }

    /** Whether a follow can go out now: someone is signed in and the build has the request service. */
    public static boolean available() {
        if (SignedInUser.id() == null) return false;
        return servicesForTests != null || AccountCleanupSources.networkService() != null;
    }

    /**
     * Follows the account {@code uid} (by {@code secUid} when known). {@code onFollowed} runs on
     * the main thread once TikTok says the follow took, before the toast. Never throws.
     */
    public static void follow(String uid, String secUid, Runnable onFollowed) {
        String key = secUid != null && !secUid.isEmpty() ? secUid : uid;
        if (key == null || key.isEmpty()) return;
        synchronized (SENDING) {
            if (!SENDING.add(key)) return;
        }
        Runnable work = () -> {
            boolean followed = false;
            try {
                AccountCleanupSources.Services services = servicesForTests;
                AccountCleanupSources.followOne(services != null ? services : AccountCleanupSources.TIKTOK, uid, secUid);
                followed = true;
            } catch (Throwable ex) {
                Logger.printInfo(() -> "LIVE menu Follow: not followed: " + ex.getMessage());
            }
            boolean done = followed;
            Utils.runOnMainThread(() -> finish(key, done, onFollowed));
        };
        try {
            Executor executor = executorForTests;
            if (executor != null) executor.execute(work);
            else new Thread(work, "Hushfeed LIVE follow").start();
        } catch (RuntimeException failure) {
            synchronized (SENDING) {
                SENDING.remove(key);
            }
            Logger.printException(() -> "Could not send the LIVE menu's follow", failure);
        }
    }

    private static void finish(String key, boolean followed, Runnable onFollowed) {
        synchronized (SENDING) {
            SENDING.remove(key);
        }
        if (!followed) {
            Utils.showToastShort(L10n.t("Couldn't follow. Try again."));
            return;
        }
        try {
            if (onFollowed != null) onFollowed.run();
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not mark the LIVE's host as followed", ex);
        }
        Utils.showToastShort(L10n.t("Followed the host"));
    }
}
