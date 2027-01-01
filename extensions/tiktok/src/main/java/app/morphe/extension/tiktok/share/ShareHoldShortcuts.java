/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.share;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.PathShape;
import android.net.Uri;
import android.os.Bundle;
import android.widget.ImageView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.download.ScrollLoader;
import app.morphe.extension.tiktok.interaction.BioMentions;
import app.morphe.extension.tiktok.interaction.GestureActions;
import app.morphe.extension.tiktok.interaction.LandscapeControls;
import app.morphe.extension.tiktok.interaction.LandscapeHoldMenu;
import app.morphe.extension.tiktok.interaction.RepeatSection;
import app.morphe.extension.tiktok.navigation.FeedTabSwitch;
import app.morphe.extension.tiktok.navigation.NavigationTabOptions;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

import com.ss.android.ugc.aweme.feed.model.Aweme;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/**
 * Open profile, a switch to the other feed (#732) and Repeat a section in the video hold menu, right
 * after Full screen: a way to the creator and to Following or For You that leaves Clear display on,
 * and the start and end {@link RepeatSection} loops between. All ride TikTok's native Report carrier
 * the way {@link ShareFullScreen} does, and a retired carrier still takes its tap, so a late tap
 * never opens Report.
 */
final class ShareHoldShortcuts {
    static final String PROFILE_KEY = "hushfeed_open_profile";
    static final String FEED_KEY = "hushfeed_other_feed";
    static final String REPEAT_KEY = "hushfeed_repeat_section";
    /** How long the hold menu gets to close before the start and end choice opens over it. */
    private static final long SHEET_WAIT_MS = 1500;
    private static final String FAMILY = ShareModelFilter.FAMILY;
    private static final String POST = "com.ss.android.ugc.aweme.share.improve.pkg.AwemeSharePackage";

    enum Kind { PROFILE, FEED, REPEAT }

    private static final List<Row> CARRIERS = new ArrayList<>();
    private static volatile Row profile;
    private static volatile Row feed;
    private static volatile Row repeat;

    private static final class Row {
        final Kind kind;
        final WeakReference<Object> action;
        final WeakReference<Activity> activity;
        final WeakReference<Object> sheet;
        final WeakReference<Aweme> clip;
        final String id;
        /** The profile's handle, the feed's key, or the id of the video to repeat. */
        final String target;

        Row(Kind kind, Object action, Activity activity, Object pkg, Aweme clip, String target) {
            this.kind = kind;
            this.action = new WeakReference<>(action);
            this.activity = new WeakReference<>(activity);
            this.sheet = new WeakReference<>(pkg);
            this.clip = new WeakReference<>(clip);
            this.id = clip.getAid();
            this.target = target;
        }

        boolean matches(Activity from, Object pkg, Aweme post, String now) {
            return post != null && from == activity.get() && pkg == sheet.get() && post == clip.get()
                    && id != null && id.equals(post.getAid()) && target.equals(now);
        }
    }

    private ShareHoldShortcuts() {}

    static boolean profileWanted() {
        return SettingsStatus.shareSheetEnabled && Settings.PROFILE_IN_HOLD_MENU.get();
    }

    static boolean feedWanted() {
        return SettingsStatus.shareSheetEnabled && SettingsStatus.feedNavigationEnabled
                && Settings.FEED_TAB_IN_HOLD_MENU.get();
    }

    private static synchronized Row find(Object action) {
        Row owner = null;
        for (int i = CARRIERS.size() - 1; i >= 0; i--) {
            Row row = CARRIERS.get(i);
            Object held = row.action.get();
            if (held == null) CARRIERS.remove(i);
            else if (held == action) owner = row;
        }
        return owner;
    }

    static boolean owns(Object action) {
        return action != null && find(action) != null;
    }

    static String key(Object action) {
        Row row = find(action);
        if (row == null) return null;
        return row.kind == Kind.PROFILE ? PROFILE_KEY : row.kind == Kind.FEED ? FEED_KEY : REPEAT_KEY;
    }

    static String label(Object action) {
        Row row = find(action);
        if (row == null) return null;
        if (row.kind == Kind.PROFILE) return L10n.t("Open profile");
        if (row.kind == Kind.REPEAT) return L10n.t("Repeat a section");
        return NavigationTabOptions.HOT.equals(row.target) ? L10n.t("Go to For You") : L10n.t("Go to Following");
    }

    /** The held post, for a video or photo hold; in the landscape viewer, only one Hold for the menu opened. */
    private static Aweme post(Activity activity, Object pkg) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()
                || pkg == null || !POST.equals(pkg.getClass().getName())
                || !ShareSurface.isPost(Reflect.string(pkg, "getItemType", "itemType"))
                || !Boolean.TRUE.equals(ShareModelFilter.longPress(pkg))
                || (LandscapeControls.viewer(activity) != null && !LandscapeHoldMenu.heldMenu(pkg))) return null;
        Object post = Reflect.readField(pkg, "aweme");
        if (!(post instanceof Aweme clip) || clip.getAid() == null || clip.getAid().isEmpty()) return null;
        return clip;
    }

    private static String handle(Aweme clip) {
        Object author = Reflect.invoke(clip, "getAuthor");
        String handle = Reflect.string(author, "getUniqueId", "uniqueId");
        return BioMentions.profileLink(handle) == null ? null : handle;
    }

    /**
     * A video held on a creator's profile or your own, where Open profile only reopens the page
     * you're on (#732). The hold sheet copies its page into the package's enter_from (48.4.2
     * {@code 1H2Z}); the post's own source covers a package without it.
     */
    private static boolean onProfile(Object pkg, Aweme post) {
        Object extras = Reflect.readField(pkg, "extras");
        String page = extras instanceof Bundle bundle ? bundle.getString("enter_from") : null;
        if (page == null || page.isEmpty()) page = GestureActions.enterFromOf(post);
        return OTHER_PROFILE.equals(page) || OWN_PROFILE.equals(page);
    }

    private static final String OTHER_PROFILE = "others_homepage";
    private static final String OWN_PROFILE = "personal_homepage";

    /** Puts the rows at the front of the finished list; Full screen goes ahead of them after. */
    static synchronized List<?> pin(Object pkg, List<?> items) {
        if (items == null) return null;
        List<Object> clean = null;
        try {
            boolean wantProfile = profileWanted();
            boolean wantFeed = feedWanted();
            boolean wantRepeat = RepeatSection.wanted();
            if (!wantProfile && !wantFeed && !wantRepeat && CARRIERS.isEmpty()) return items;
            for (int i = 0; i < items.size(); i++) {
                Object item = items.get(i);
                if (owns(item)) {
                    if (clean == null) clean = new ArrayList<>(items.subList(0, i));
                } else if (clean != null) clean.add(item);
            }
            Activity from = Utils.getVisibleActivity();
            Aweme post = wantProfile || wantFeed || wantRepeat ? post(from, pkg) : null;
            String user = wantProfile && post != null && !onProfile(pkg, post) ? handle(post) : null;
            String other = wantFeed && post != null && FeedVisibility.isMainFeed(from)
                    ? FeedTabSwitch.otherFeed(from, GestureActions.enterFromOf(post)) : null;
            String video = wantRepeat && post != null && RepeatSection.offeredFor(post.getAid()) ? post.getAid() : null;
            Row madeProfile = row(Kind.PROFILE, profile, from, pkg, post, user);
            Row madeFeed = row(Kind.FEED, feed, from, pkg, post, other);
            Row madeRepeat = row(Kind.REPEAT, repeat, from, pkg, post, video);
            // An unrelated share sheet mustn't cancel the rows of a hold menu still on screen.
            if (madeProfile != null || !wantProfile || sameSheet(profile, pkg)) profile = madeProfile;
            if (madeFeed != null || !wantFeed || sameSheet(feed, pkg)) feed = madeFeed;
            if (madeRepeat != null || !wantRepeat || sameSheet(repeat, pkg)) repeat = madeRepeat;
            List<Object> front = new ArrayList<>(3);
            for (Row made : new Row[] {madeProfile, madeFeed, madeRepeat}) {
                Object carrier = made == null ? null : made.action.get();
                if (carrier != null) front.add(carrier);
            }
            if (!front.isEmpty()) {
                if (clean == null) clean = new ArrayList<>(items);
                clean.addAll(0, front);
                HookStatus.bound(FAMILY, "hold menu shortcuts");
            }
        } catch (RuntimeException | LinkageError failure) {
            profile = null;
            feed = null;
            repeat = null;
            HookStatus.threw(FAMILY, "hold menu shortcuts", failure);
        }
        return clean == null ? items : clean;
    }

    private static boolean sameSheet(Row row, Object pkg) {
        return row != null && row.sheet.get() == pkg;
    }

    /** The row for this hold: the one already built for it, a new carrier, or null for none. */
    private static Row row(Kind kind, Row previous, Activity from, Object pkg, Aweme post, String target) {
        if (post == null || target == null) return null;
        if (previous != null && previous.matches(from, pkg, post, target) && previous.action.get() != null) {
            return previous;
        }
        Object carrier = OwnedShareActions.newAction(from, post);
        if (carrier == null) return null;
        Row made = new Row(kind, carrier, from, pkg, post, target);
        CARRIERS.add(made);
        return made;
    }

    static boolean click(Object action, Context context, Object pkg) {
        Row row = find(action);
        if (row == null) return false;
        try {
            Row live = row.kind == Kind.PROFILE ? profile : row.kind == Kind.FEED ? feed : repeat;
            boolean wanted = row.kind == Kind.PROFILE ? profileWanted()
                    : row.kind == Kind.FEED ? feedWanted() : RepeatSection.wanted();
            if (live != row || !wanted) return true;
            Activity from = Utils.getVisibleActivity();
            if (context instanceof Activity && context != from) return true;
            Aweme post = post(from, pkg);
            if (post == null || !row.matches(from, pkg, post, row.target)) return true;
            if (row.kind == Kind.PROFILE) {
                profile = null;
                if (openProfile(from, row.target)) return true;
                Utils.showToastShort(L10n.t("Couldn't open that profile. Try again."));
                return true;
            }
            if (row.kind == Kind.REPEAT) {
                repeat = null;
                Runnable open = () -> {
                    if (!RepeatSection.choose(from, row.target)) Utils.showToastShort(L10n.t("That video isn't playing anymore"));
                };
                ScrollLoader.whenFocused(from, SHEET_WAIT_MS, open, open);
                return true;
            }
            feed = null;
            if (FeedTabSwitch.open(from, row.target)) return true;
        } catch (RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "hold menu shortcut tap", failure);
        }
        if (row.kind == Kind.REPEAT) return true;
        if (row.kind == Kind.FEED) Utils.showToastShort(L10n.t("Couldn't switch feeds. Try again."));
        else Utils.showToastShort(L10n.t("Couldn't open that profile. Try again."));
        return true;
    }

    /** TikTok's own profile link, opened inside TikTok. */
    private static boolean openProfile(Activity from, String handle) {
        String link = BioMentions.profileLink(handle);
        if (from == null || link == null) return false;
        try {
            from.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(from.getPackageName()));
            return true;
        } catch (RuntimeException failure) {
            HookStatus.threw(FAMILY, "hold menu profile", failure);
            return false;
        }
    }

    static void bindIcon(Object action, ImageView image) {
        Row row = find(action);
        if (row == null) return;
        NativeShareIcon.Glyph glyph = row.kind == Kind.PROFILE ? ShareHoldShortcuts::person
                : row.kind == Kind.FEED ? ShareHoldShortcuts::swap : ShareHoldShortcuts::loop;
        Drawable icon = NativeShareIcon.restyle(image.getDrawable(), glyph);
        Context context = image.getContext();
        if (icon == null) {
            int color = SettingsUi.textPrimaryOn(SettingsUi.isDarkContext(context));
            float stroke = SettingsUi.dp(context, 2);
            icon = glyph.make(color, stroke);
        }
        image.setImageDrawable(icon);
    }

    /** A head and shoulders. */
    private static Drawable person(int color, float stroke) {
        Path path = new Path();
        path.addCircle(15, 10, 5, Path.Direction.CW);
        path.moveTo(6, 25);
        path.quadTo(6, 17, 15, 17);
        path.quadTo(24, 17, 24, 25);
        return glyph(path, color, stroke);
    }

    /** Two arrows trading places. */
    private static Drawable swap(int color, float stroke) {
        Path path = new Path();
        path.moveTo(6, 11);
        path.lineTo(23, 11);
        path.moveTo(19, 7);
        path.lineTo(23, 11);
        path.lineTo(19, 15);
        path.moveTo(24, 19);
        path.lineTo(7, 19);
        path.moveTo(11, 15);
        path.lineTo(7, 19);
        path.lineTo(11, 23);
        return glyph(path, color, stroke);
    }

    /** Two arrows chasing each other round a loop. */
    private static Drawable loop(int color, float stroke) {
        Path path = new Path();
        path.moveTo(7, 15);
        path.lineTo(7, 13);
        path.quadTo(7, 9, 11, 9);
        path.lineTo(23, 9);
        path.moveTo(19, 5);
        path.lineTo(23, 9);
        path.lineTo(19, 13);
        path.moveTo(23, 15);
        path.lineTo(23, 17);
        path.quadTo(23, 21, 19, 21);
        path.lineTo(7, 21);
        path.moveTo(11, 17);
        path.lineTo(7, 21);
        path.lineTo(11, 25);
        return glyph(path, color, stroke);
    }

    private static Drawable glyph(Path path, int color, float stroke) {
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
