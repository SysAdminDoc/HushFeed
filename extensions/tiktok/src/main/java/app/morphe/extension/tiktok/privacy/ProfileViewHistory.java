/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.privacy;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.inbox.SuggestedAccountCells;

/** One local cutoff per account. TikTok keeps the visits and the list's paging cursors. */
public final class ProfileViewHistory {
    public static final String PREFS_NAME = "hushfeed_profile_visits";

    private ProfileViewHistory() {}

    public static boolean clear() {
        return save(System.currentTimeMillis());
    }

    public static boolean restore() {
        return save(0);
    }

    public static boolean cleared() {
        return cutoff() > 0;
    }

    private static String account() {
        String id = SignedInUser.id();
        return id != null && id.matches("[1-9][0-9]{0,19}") ? id : null;
    }

    private static SharedPreferences store() {
        Context context = Utils.getContext();
        return context == null ? null : context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static boolean save(long time) {
        try {
            String owner = account();
            SharedPreferences store = store();
            if (owner == null || store == null || !owner.equals(SignedInUser.id())) return false;
            SharedPreferences.Editor editor = store.edit();
            if (time == 0) editor.remove(owner);
            else editor.putLong(owner, time);
            editor.apply();
            return true;
        } catch (RuntimeException failure) {
            Logger.printException(() -> "Could not change the profile view cutoff", failure);
            return false;
        }
    }

    private static long cutoff() {
        try {
            String owner = account();
            SharedPreferences store = store();
            return owner == null || store == null ? 0 : store.getLong(owner, 0);
        } catch (RuntimeException failure) {
            Logger.printException(() -> "Could not read the profile view cutoff", failure);
            return 0;
        }
    }

    /** Convert epoch seconds through nanoseconds to milliseconds. A sentinel isn't a visit. */
    private static long millis(long time) {
        if (time >= 1_000_000_000_000_000_000L) return time / 1_000_000;
        if (time >= 1_000_000_000_000_000L) return time / 1000;
        if (time >= 1_000_000_000_000L) return time;
        return time >= 1_000_000_000L ? time * 1000 : 0;
    }

    /** All sections, including later pages, bind the same cell. Undo a previous collapse on reuse. */
    public static void bind(View row, long lastViewTime) {
        if (row == null || row.getLayoutParams() == null) return;
        long visit = millis(lastViewTime);
        long before = !Setting.isPaused() && visit > 0 ? cutoff() : 0;
        // A seconds-only stamp in the same second might be a new visit.
        if (lastViewTime < 1_000_000_000_000L) before -= before % 1000;
        SuggestedAccountCells.apply(row, visit > 0 && visit < before);
    }
}
