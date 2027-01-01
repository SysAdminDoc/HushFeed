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
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.blockauthor.OverlayGlyphDrawable;
import app.morphe.extension.tiktok.download.CoverSaver;
import app.morphe.extension.tiktok.download.OriginalPhotos;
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
 * Save cover beside Download in a video's share sheet (#146), built on the same native Report
 * carrier as Block this creator. While the switch is on, Download saves only the video.
 */
public final class ShareSaveCover {
    static final String KEY = "hushfeed_save_cover";
    private static final String SAVE_KEY = "save";
    /** Download on a photo post, which opens TikTok's sheet or photo picker. */
    private static final String SAVE_PHOTO_KEY = "save_photo";
    private static final String MARKED = "hushfeed_save_marked";
    static final String CLEAN = "hushfeed_save_clean";
    private static final String FAMILY = "cover saves";
    private static final String POST_PACKAGE = "com.ss.android.ugc.aweme.share.improve.pkg.AwemeSharePackage";
    private static final List<Built> BUILT = new ArrayList<>();
    private static final List<Built> ORIGINALS = new ArrayList<>();

    private ShareSaveCover() {}

    private static final String ORIGINAL = "hushfeedOriginalDownload";

    private static final class Built {
        final WeakReference<Object> action;
        final WeakReference<Object> sharePackage;
        final WeakReference<Object> aweme;
        final String key;
        volatile boolean retired;

        Built(Object action, Object sharePackage, Object aweme) {
            this(action, sharePackage, aweme, KEY);
        }

        Built(Object action, Object sharePackage, Object aweme, String key) {
            this.key = key;
            this.action = new WeakReference<>(action);
            this.sharePackage = new WeakReference<>(sharePackage);
            this.aweme = new WeakReference<>(aweme);
        }

        boolean matches(Object from, Object post) {
            return !retired && post != null && sharePackage.get() == from && aweme.get() == post;
        }
    }

    /** Finished native row. Stale owned actions come out even when off or on another surface. */
    public static List<?> actions(Object sharePackage, List<?> actions) {
        if (actions == null) return null;
        List<Object> row = new ArrayList<>(actions.size() + 2);
        Built reusable = null;
        Built marked = null, clean = null;
        Object post = null;
        try {
            post = post(sharePackage);
            boolean split = split(post);
            // A photo post has no cover of its own, its pictures are what Download saves.
            boolean eligible = CoverSaver.buttonEnabled() && post != null && !OriginalPhotos.isPhotoPost(post)
                    && CoverSaver.hasCover(post);
            if (eligible) ShareActionCatalog.observe(Collections.singletonList(new CatalogEntry()), ShareSurface.VIDEO);
            eligible &= !hidden();
            int slot = -1;
            Object previous = null;
            for (Object item : actions) {
                Built built = find(item);
                if (built == null) {
                    if (!anotherPostsSave(item, post)) row.add(item);
                } else if (!KEY.equals(built.key)) {
                    if (built.matches(sharePackage, post)) {
                        if (slot < 0) {
                            slot = row.size();
                            previous = Reflect.readField(item, ORIGINAL);
                        }
                        if (MARKED.equals(built.key)) marked = built;
                        else clean = built;
                    } else built.retired = true;
                } else if (eligible && reusable == null && built.matches(sharePackage, post)) reusable = built;
                else if (built != reusable) built.retired = true;
            }
            // A new native action wins even if it came after the old pair.
            if (previous != null && saveIndex(row) < 0) row.add(slot, previous);
            if (eligible) {
                Object action = reusable == null ? null : reusable.action.get();
                if (action == null) {
                    Activity activity = Utils.getVisibleActivity();
                    if (activity != null && !activity.isFinishing() && !activity.isDestroyed()) {
                        action = newAction(activity, post);
                        if (action != null) remember(new Built(action, sharePackage, post));
                    }
                }
                if (action != null) {
                    row.add(saveIndex(row) + 1, action);
                    HookStatus.bound(FAMILY, "share sheet button");
                }
            } else if (reusable != null) reusable.retired = true;
            int index = split ? saveIndex(row) : -1;
            if (index >= 0) {
                Object original = row.get(index);
                Object with = marked == null ? null : marked.action.get();
                Object without = clean == null ? null : clean.action.get();
                Activity activity = Utils.getVisibleActivity();
                if (activity != null && !activity.isFinishing() && !activity.isDestroyed()) {
                    if (with == null) with = newAction(activity, post);
                    if (without == null) without = newAction(activity, post);
                    if (with != null && without != null && with != without) {
                        // The native action holds the Activity. Its replacements own it, not
                        // the static registry, which would keep an entire screen alive.
                        with.getClass().getField(ORIGINAL).set(with, original);
                        without.getClass().getField(ORIGINAL).set(without, original);
                        rememberOriginal(original, sharePackage, post);
                        if (marked == null) remember(new Built(with, sharePackage, post, MARKED));
                        if (clean == null) remember(new Built(without, sharePackage, post, CLEAN));
                        row.set(index, with);
                        row.add(index + 1, without);
                    }
                }
            } else {
                if (marked != null) marked.retired = true;
                if (clean != null) clean.retired = true;
            }
            return sameRow(actions, row) ? actions : row;
        } catch (Throwable failure) {
            // The first pass may have stopped midway. Rebuild from the input, keeping
            // only this post's Download even when every other action was discarded.
            row.clear();
            Object original = null;
            int slot = -1;
            for (Object item : actions) {
                Built built = find(item);
                if (built == null) {
                    if (!anotherPostsSave(item, post)) row.add(item);
                } else {
                    if (original == null && !KEY.equals(built.key) && built.matches(sharePackage, post)) {
                        original = Reflect.readField(item, ORIGINAL);
                        slot = row.size();
                    }
                    built.retired = true;
                }
            }
            if (original != null && saveIndex(row) < 0) row.add(slot, original);
            HookStatus.threw(FAMILY, "share sheet button", failure);
            Logger.printException(() -> "Could not add Save cover to the share sheet", failure);
            return sameRow(actions, row) ? actions : row;
        }
    }

    private static boolean sameRow(List<?> before, List<?> after) {
        if (before.size() != after.size()) return false;
        for (int i = 0; i < before.size(); i++) if (before.get(i) != after.get(i)) return false;
        return true;
    }

    /** The native carrier can hide its post. Remember only actions we actually replaced. */
    private static synchronized void rememberOriginal(Object action, Object sharePackage, Object post) {
        if (find(ORIGINALS, action) == null) ORIGINALS.add(new Built(action, sharePackage, post, SAVE_KEY));
    }

    private static boolean anotherPostsSave(Object item, Object post) {
        Built original = find(ORIGINALS, item);
        return original != null && (post == null || original.aweme.get() != post);
    }

    /** Download's place in the row, or -1 so the button leads the row where Download is missing. */
    private static int saveIndex(List<?> row) {
        for (int i = 0; i < row.size(); i++) {
            String key = Reflect.string(row.get(i), "key", "key");
            if (SAVE_KEY.equals(key) || SAVE_PHOTO_KEY.equals(key)) return i;
        }
        return -1;
    }

    private static boolean split(Object post) {
        if (!OriginalPhotos.separateDownloads(post)) return false;
        if (!SettingsStatus.shareSheetEnabled) return true;
        if (Settings.HIDE_SHARE_ACTIONS.get()) return false;
        String own = ShareActionCatalog.canonical(OriginalPhotos.isPhotoPost(post) ? SAVE_PHOTO_KEY : SAVE_KEY);
        for (String entry : ShareModelFilter.hiddenItems().split("[,\n]")) {
            if (own.equals(ShareActionCatalog.canonical(entry))) return false;
        }
        return true;
    }

    private static boolean hidden() {
        if (!SettingsStatus.shareSheetEnabled) return false;
        if (Settings.HIDE_SHARE_ACTIONS.get()) return true;
        String label = ShareActionCatalog.canonical(L10n.t("Save cover"));
        for (String entry : ShareModelFilter.hiddenItems(ShareSurface.VIDEO).split("[,\\n]")) {
            String key = ShareActionCatalog.canonical(entry);
            if (key.equals(ShareActionCatalog.canonical(KEY)) || key.equals("save cover") || key.equals(label)) return true;
        }
        return false;
    }

    private static Object post(Object sharePackage) {
        if (sharePackage == null || !POST_PACKAGE.equals(sharePackage.getClass().getName())
                || !ShareSurface.isPost(Reflect.string(sharePackage, "getItemType", "itemType"))) return null;
        Object aweme = Reflect.readField(sharePackage, "aweme");
        return aweme instanceof Aweme ? aweme : null;
    }

    private static Built find(Object action) { return find(BUILT, action); }

    private static synchronized Built find(List<Built> registry, Object action) {
        Built found = null;
        for (Iterator<Built> each = registry.iterator(); each.hasNext();) {
            Built built = each.next();
            Object held = built.action.get();
            if (held == null) each.remove();
            else if (held == action) found = built;
        }
        return found;
    }

    private static synchronized void remember(Built built) {
        find(null);
        BUILT.add(built);
    }

    public static boolean owns(Object action) { return action != null && find(action) != null; }
    public static String key(Object action) {
        Built built = find(action);
        return built == null ? null : built.key;
    }

    public static String label(Object action) {
        String key = key(action);
        if (key == null) return null;
        if (MARKED.equals(key)) return L10n.t("Download with watermark");
        if (CLEAN.equals(key)) return L10n.t("Download without watermark");
        return L10n.t("Save cover");
    }

    private static NativeShareIcon.Glyph glyph(Object action) {
        return KEY.equals(key(action)) ? CoverGlyphDrawable::new :
                (color, stroke) -> new OverlayGlyphDrawable(OverlayGlyphDrawable.Shape.DOWNLOAD, color, stroke);
    }

    /** Called after the native drawable store on every bind, including already-attached cells. */
    public static Drawable icon(Object action) {
        if (!owns(action)) return null;
        Context context = Utils.getVisibleActivity();
        if (context == null) context = Utils.getContext();
        return glyph(action).make(SettingsUi.textPrimaryOn(SettingsUi.isDarkContext(context)),
                SettingsUi.dp(context, 2));
    }

    public static void bindIcon(Object action, ImageView image) {
        if (!owns(action)) return;
        Drawable icon = NativeShareIcon.restyle(image.getDrawable(), glyph(action));
        if (icon == null) icon = icon(action);
        if (icon != null) image.setImageDrawable(icon);
    }

    /** Only owned carriers are consumed, and never fall through to their original Report behavior. */
    public static boolean click(Object action, Context context, Object sharePackage) {
        Built built = find(action);
        if (built == null) return false;
        try {
            Object post = post(sharePackage);
            if (!built.matches(sharePackage, post)) return true;
            Context from = context instanceof Activity ? context : Utils.getVisibleActivity();
            if (!KEY.equals(built.key)) {
                if (!split(post)) return true;
                boolean marked = MARKED.equals(built.key);
                if (!OriginalPhotos.isPhotoPost(post)) OriginalPhotos.saveFromShare(post, from, marked);
                else OriginalPhotos.savePhotosFromShare(post, from, marked, () -> tiktokDownload(action, sharePackage, context));
                return true;
            }
            if (!CoverSaver.buttonEnabled() || hidden()) return true;
            Saver stand = saverForTests;
            if (stand != null) stand.save(from, post);
            else CoverSaver.save(from, post);
        } catch (Throwable failure) {
            HookStatus.threw(FAMILY, "share sheet button", failure);
            Logger.printException(() -> "Could not save the cover from the share sheet", failure);
        }
        return true;
    }

    /** Runs the native Download that {@code action} took the place of, as a tap on it would. */
    private static boolean tiktokDownload(Object action, Object sharePackage, Context context) {
        Object original = Reflect.readField(action, ORIGINAL);
        if (original == null) return false;
        try {
            Tap stand = tapForTests;
            return stand != null ? stand.tap(original, sharePackage, context)
                    : OwnedShareActions.nativeClick(original, sharePackage, context);
        } catch (RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "photo download", failure);
            Logger.printException(() -> "TikTok's own photo download couldn't be opened", failure);
            return false;
        }
    }

    /** Catalog discovery uses the same localized label without guessing obfuscated getter names. */
    private static final class CatalogEntry {
        public String key() { return KEY; }
        public String getLabel() { return L10n.t("Save cover"); }
    }

    interface Native { Object newAction(Activity activity, Object aweme); }
    interface Saver { void save(Context context, Object aweme); }
    interface Tap { boolean tap(Object original, Object sharePackage, Context context); }
    static volatile Native nativeForTests;
    static volatile Tap tapForTests;
    static volatile Saver saverForTests;

    /** A native Report carrier from the shared bridge the patch fills in. */
    static Object newAction(Activity activity, Object aweme) {
        Native stand = nativeForTests;
        return stand == null ? OwnedShareActions.newAction(activity, aweme) : stand.newAction(activity, aweme);
    }
}
