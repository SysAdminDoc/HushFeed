/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.share;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.OverlayGlyphDrawable;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.ghostmode.StorySeen;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

import com.ss.android.ugc.aweme.feed.model.Aweme;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/**
 * Mark as seen in a story's share sheet while Ghost mode hides story views (#875), built on the
 * same native Report carrier as Save cover. A tap sends TikTok's view report for that story alone,
 * through {@link StorySeen}.
 */
public final class ShareMarkSeen {
    static final String KEY = "hushfeed_mark_seen";
    private static final String FAMILY = "ghost mode";
    private static final List<Built> BUILT = new ArrayList<>();

    private ShareMarkSeen() {}

    /** A carrier and the story its sheet was opened on, both held weakly. */
    private static final class Built {
        final WeakReference<Object> action;
        final WeakReference<Aweme> story;

        Built(Object action, Aweme story) {
            this.action = new WeakReference<>(action);
            this.story = new WeakReference<>(story);
        }
    }

    /** The finished row with Mark as seen after Download, or the row it was given on anything else. */
    public static List<?> actions(Object sharePackage, List<?> actions) {
        try {
            if (actions == null) return null;
            Object post = Reflect.readField(sharePackage, "aweme");
            if (!StorySeen.offered(post)) return actions;
            ShareActionCatalog.observe(Collections.singletonList(new CatalogEntry()), ShareSurface.VIDEO);
            if (hidden()) return actions;
            for (Object item : actions) if (owns(item)) return actions;
            Activity activity = Utils.getVisibleActivity();
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return actions;
            Object action = newAction(activity, post);
            if (action == null) return actions;
            synchronized (BUILT) {
                BUILT.add(new Built(action, (Aweme) post));
            }
            List<Object> row = new ArrayList<>(actions);
            row.add(place(row), action);
            HookStatus.bound(FAMILY, "mark as seen");
            return row;
        } catch (Throwable failure) {
            HookStatus.threw(FAMILY, "mark as seen", failure);
            Logger.printException(() -> "Could not add Mark as seen to the share sheet", failure);
            return actions;
        }
    }

    /** Right after Download, else leading the row. */
    private static int place(List<?> row) {
        for (int i = 0; i < row.size(); i++) {
            if ("save".equals(Reflect.string(row.get(i), "key", "key"))) return i + 1;
        }
        return 0;
    }

    private static boolean hidden() {
        if (!SettingsStatus.shareSheetEnabled) return false;
        if (Settings.HIDE_SHARE_ACTIONS.get()) return true;
        String label = ShareActionCatalog.canonical(L10n.t("Mark as seen"));
        for (String entry : ShareModelFilter.hiddenItems(ShareSurface.VIDEO).split("[,\\n]")) {
            String key = ShareActionCatalog.canonical(entry);
            if (key.equals(ShareActionCatalog.canonical(KEY)) || key.equals("mark as seen") || key.equals(label)) return true;
        }
        return false;
    }

    private static Built find(Object action) {
        if (action == null) return null;
        synchronized (BUILT) {
            Built found = null;
            for (Iterator<Built> each = BUILT.iterator(); each.hasNext();) {
                Built built = each.next();
                Object held = built.action.get();
                if (held == null) each.remove();
                else if (held == action) found = built;
            }
            return found;
        }
    }

    public static boolean owns(Object action) { return find(action) != null; }
    public static String key(Object action) { return owns(action) ? KEY : null; }
    public static String label(Object action) { return owns(action) ? L10n.t("Mark as seen") : null; }

    public static void bindIcon(Object action, ImageView image) {
        if (!owns(action)) return;
        Drawable icon = NativeShareIcon.restyle(image.getDrawable(), ShareMarkSeen::eye);
        if (icon == null) {
            Context context = image.getContext();
            icon = eye(SettingsUi.textPrimaryOn(SettingsUi.isDarkContext(context)), SettingsUi.dp(context, 2));
        }
        image.setImageDrawable(icon);
    }

    private static Drawable eye(int color, float stroke) {
        return new OverlayGlyphDrawable(OverlayGlyphDrawable.Shape.EYE, color, stroke);
    }

    /** Only owned carriers are consumed, and never fall through to their original Report behavior. */
    public static boolean click(Object action, Context context, Object sharePackage) {
        Built built = find(action);
        if (built == null) return false;
        boolean sent = false;
        try {
            Aweme story = built.story.get();
            sent = story != null && Utils.isNetworkConnected() && StorySeen.send(story);
        } catch (Throwable failure) {
            HookStatus.threw(FAMILY, "mark as seen", failure);
            Logger.printException(() -> "Could not mark the story as seen", failure);
        }
        Utils.showToastShort(sent
                ? L10n.t("Marked as seen. They can see you watched this story.")
                : L10n.t("Couldn't mark it as seen. Try again."));
        return true;
    }

    /** Catalog discovery uses the same localized label without guessing obfuscated getter names. */
    private static final class CatalogEntry {
        public String key() { return KEY; }
        public String getLabel() { return L10n.t("Mark as seen"); }
    }

    interface Native { Object newAction(Activity activity, Object aweme); }
    static volatile Native nativeForTests;

    /** A native Report carrier from the shared bridge the patch fills in. */
    static Object newAction(Activity activity, Object aweme) {
        Native stand = nativeForTests;
        return stand == null ? OwnedShareActions.newAction(activity, aweme) : stand.newAction(activity, aweme);
    }
}
