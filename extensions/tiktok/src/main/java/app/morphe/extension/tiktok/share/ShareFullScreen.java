/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.share;

import android.app.Activity;
import android.content.Context;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.PathShape;
import android.widget.ImageView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.interaction.LandscapeControls;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

import com.ss.android.ugc.aweme.feed.model.Aweme;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/** Full screen stays first in the video hold menu, even when the sheet opens at one row (#753). */
final class ShareFullScreen {
    static final String KEY = "hushfeed_full_screen";
    private static final String FAMILY = "full screen next videos";
    private static final String POST = "com.ss.android.ugc.aweme.share.improve.pkg.AwemeSharePackage";

    // Retired carriers must still consume clicks. Otherwise a delayed tap would open Report.
    private static final List<WeakReference<Object>> CARRIERS = new ArrayList<>();
    private static volatile ShareFullScreen active;
    private final WeakReference<Object> action;
    private final WeakReference<Activity> activity;
    private final WeakReference<Object> sheet;
    private final WeakReference<Aweme> clip;
    private final String id;

    private ShareFullScreen(Object action, Activity activity, Object pkg, Aweme clip) {
        this.action = new WeakReference<>(action);
        this.activity = new WeakReference<>(activity);
        this.sheet = new WeakReference<>(pkg);
        this.clip = new WeakReference<>(clip);
        id = clip.getAid();
    }

    static synchronized boolean owns(Object action) {
        boolean owned = false;
        for (int i = CARRIERS.size() - 1; i >= 0; i--) {
            Object held = CARRIERS.get(i).get();
            if (held == null) CARRIERS.remove(i);
            else if (held == action) owned = true;
        }
        return owned;
    }

    private static Aweme video(Activity activity, Object pkg) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()
                || pkg == null || !POST.equals(pkg.getClass().getName())
                || !"aweme".equals(Reflect.string(pkg, "getItemType", "itemType"))
                || !Boolean.TRUE.equals(ShareModelFilter.longPress(pkg))
                || LandscapeControls.viewer(activity) != null) return null;
        Object post = Reflect.readField(pkg, "aweme");
        return post instanceof Aweme clip && LandscapeControls.eligibleVideo(clip) ? clip : null;
    }

    private boolean matches(Activity from, Object pkg, Aweme post) {
        return post != null && from == activity.get() && pkg == sheet.get()
                && post == clip.get() && id.equals(post.getAid());
    }

    /** Keep a hold action in an otherwise empty snapshot, then pin it once after menu sorting. */
    static synchronized List<?> pin(Object pkg, List<?> items) {
        if (items == null) return null;
        List<Object> clean = null;
        try {
            boolean enabled = Settings.fullScreenInHoldMenu();
            if (!enabled && CARRIERS.isEmpty()) return items;
            for (int i = 0; i < items.size(); i++) {
                Object item = items.get(i);
                if (owns(item)) {
                    if (clean == null) clean = new ArrayList<>(items.subList(0, i));
                } else if (clean != null) clean.add(item);
            }
            Activity from = Utils.getVisibleActivity();
            Aweme post = enabled ? video(from, pkg) : null;
            ShareFullScreen previous = active;
            if (post == null) {
                // Building an unrelated share sheet mustn't cancel a visible hold action.
                if (!enabled || previous != null && previous.sheet.get() == pkg) active = null;
                return clean == null ? items : clean;
            }
            Object carrier = previous != null && previous.matches(from, pkg, post) ? previous.action.get() : null;
            if (carrier == null) {
                active = null;
                carrier = OwnedShareActions.newAction(from, post);
                if (carrier != null) {
                    ShareFullScreen row = new ShareFullScreen(carrier, from, pkg, post);
                    CARRIERS.add(row.action);
                    active = row;
                }
            }
            if (carrier != null) {
                if (clean == null) clean = new ArrayList<>(items);
                clean.add(0, carrier);
                HookStatus.bound(FAMILY, "long-press row");
            }
        } catch (RuntimeException | LinkageError failure) {
            active = null;
            HookStatus.threw(FAMILY, "long-press row", failure);
        }
        return clean == null ? items : clean;
    }

    static boolean click(Object action, Context context, Object pkg) {
        if (!owns(action)) return false;
        try {
            ShareFullScreen row = active;
            if (row == null || row.action.get() != action || !Settings.fullScreenInHoldMenu()) return true;
            Activity from = Utils.getVisibleActivity();
            if (context instanceof Activity && context != from) return true;
            Aweme post = video(from, pkg);
            if (!row.matches(from, pkg, post)) return true;
            active = null;
            if (LandscapeControls.openVideo(from, post)) return true;
        } catch (RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "long-press tap", failure);
        }
        Utils.showToastShort(L10n.t("Couldn't open full screen. Try again."));
        return true;
    }

    static String label() { return L10n.t("Full screen"); }

    static void bindIcon(ImageView image) {
        Drawable icon = NativeShareIcon.restyle(image.getDrawable(), ShareFullScreen::rotate);
        Context context = image.getContext();
        if (icon == null) icon = rotate(SettingsUi.textPrimaryOn(SettingsUi.isDarkContext(context)),
                SettingsUi.dp(context, 2));
        image.setImageDrawable(icon);
    }

    /** A phone turning sideways, distinct from Clear display's four corners. */
    private static Drawable rotate(int color, float stroke) {
        Path path = new Path();
        path.addRoundRect(6, 6, 16, 24, 2, 2, Path.Direction.CW);
        path.moveTo(19, 14);
        path.lineTo(22, 14);
        path.quadTo(24, 14, 24, 16);
        path.lineTo(24, 22);
        path.quadTo(24, 24, 22, 24);
        path.lineTo(19, 24);
        path.moveTo(19, 6);
        path.quadTo(23, 6, 23, 10);
        path.moveTo(21, 9);
        path.lineTo(23, 11);
        path.lineTo(25, 9);
        ShapeDrawable icon = new ShapeDrawable(new PathShape(path, 30, 30));
        icon.setIntrinsicWidth(Math.round(15 * stroke));
        icon.setIntrinsicHeight(Math.round(15 * stroke));
        Paint paint = icon.getPaint();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(2);
        paint.setColor(color);
        return icon;
    }
}
