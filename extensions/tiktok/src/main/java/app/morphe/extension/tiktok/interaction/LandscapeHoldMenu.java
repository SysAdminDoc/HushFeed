/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.app.Activity;
import android.os.Bundle;
import android.view.MotionEvent;

import com.ss.android.ugc.aweme.feed.model.Aweme;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Hold for the menu in landscape (#732): a hold in the middle of a landscape video opens TikTok's
 * share panel the way a hold in portrait does, as a long press, so it lists the hold rows and
 * Hushfeed's Open profile and Clear display rows. A hold on either side keeps TikTok's 2x.
 */
public final class LandscapeHoldMenu {
    private static final String FAMILY = "full screen next videos";
    private static final String LANDSCAPE = "com.ss.android.ugc.aweme.feed.landscape.";
    static final String FRAGMENT = LANDSCAPE + "LandscapeFeedFragment";
    static final String PANEL = LANDSCAPE + "LandscapeFragmentPanel";
    private static final String SERVICE_MANAGER = "com.ss.android.ugc.aweme.framework.services.ServiceManager";
    private static final String SHARE_SERVICE = "com.ss.android.ugc.aweme.share.ShareService";
    /** Set on the panel's extras so the hold rows know this landscape panel came from a hold. */
    static final String MARKER = "hushfeed_landscape_hold";
    /** What TikTok's viewer calls itself when nothing on screen says otherwise. */
    private static final String FEED_EVENT = "homepage_hot";

    /** Opens the panel for the held cell and post; a test stands in its own. */
    interface Opener {
        boolean open(Activity viewer, Object cell, Aweme post) throws ReflectiveOperationException;
    }

    static Opener opener = LandscapeHoldMenu::openPanel;

    /** The cell whose press opened the menu, so its release skips TikTok's speed restore once. */
    private static WeakReference<Object> taken;

    private LandscapeHoldMenu() {}

    /**
     * Runs before the landscape cell's own long press (1Sij.onLongPress on 48.4.2). True takes the
     * press: the menu opened and TikTok's 2x never starts.
     */
    public static boolean press(Object cell, MotionEvent event) {
        taken = null;
        try {
            if (cell == null || !Settings.FULL_SCREEN_HOLD_MENU.get() || GestureStrip.pressed()) return false;
            Activity viewer = LandscapeControls.viewer(Utils.getVisibleActivity());
            if (viewer == null) return leftToTikTok("no landscape viewer in front");
            // Placed against the viewer's own landscape window: the main activity under it keeps
            // its portrait width, and a middle press read as the right third there.
            if (GestureActions.sideOf(event, viewer) != GestureActions.SIDE_MIDDLE) return leftToTikTok("a side");
            Aweme post = LandscapeControls.currentPost(viewer);
            if (post == null || post.getAid() == null || post.getAid().isEmpty()) {
                return leftToTikTok("no video on the viewer's page");
            }
            if (!opener.open(viewer, cell, post)) return leftToTikTok("the menu didn't open");
            taken = new WeakReference<>(cell);
            HookStatus.bound(FAMILY, "landscape hold menu");
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "landscape hold menu", failure);
            return false;
        }
    }

    /** A hold the menu leaves to TikTok's 2x, said in the log so a phone check can tell why. */
    private static boolean leftToTikTok(String why) {
        Logger.printDebug(() -> "[Morphe LandscapeHoldMenu] hold left to TikTok: " + why);
        return false;
    }

    /**
     * Runs before the release that puts back the speed the long press saved (1Sij.LIZIZ on
     * 48.4.2). A press the menu took saved none, so its release is skipped once.
     */
    public static boolean release(Object cell) {
        WeakReference<Object> held = taken;
        if (held == null || cell == null || held.get() != cell) return false;
        taken = null;
        return true;
    }

    /** Whether a share package is the one a landscape hold opened. */
    public static boolean heldMenu(Object pkg) {
        Object extras = Reflect.readField(pkg, "extras");
        return extras instanceof Bundle bundle && bundle.getBoolean(MARKER, false);
    }

    /** The extras TikTok's own feed hold hands its panel, in landscape. */
    static Bundle extras(String eventType) {
        Bundle extras = new Bundle();
        extras.putString("event_type", eventType == null || eventType.isEmpty() ? FEED_EVENT : eventType);
        extras.putBoolean("is_portrait", false);
        extras.putString("enter_method", "long_press");
        extras.putString("panel_source", "long_press");
        extras.putBoolean(MARKER, true);
        return extras;
    }

    /**
     * The landscape three-dot menu (LandscapeVideoViewCell.onChanged on "video_share_click") asks
     * ShareService for the panel with the activity, the viewer's fragment, the post, the
     * fragment's panel and its extras (LJJLJLI on 48.4.2). This asks the same, found by that shape,
     * with the extras a hold carries.
     */
    static boolean openPanel(Activity viewer, Object cell, Aweme post) throws ReflectiveOperationException {
        Object fragment = fieldValue(cell, value -> FRAGMENT.equals(value.getClass().getName()));
        Object panel = fragment == null ? null : fieldValue(fragment, value -> PANEL.equals(value.getClass().getName()));
        if (panel == null) {
            HookStatus.missingMember(FAMILY, "field", cell.getClass().getName(), "landscape fragment panel");
            return false;
        }
        Class<?> manager = Reflect.requiredClass(SERVICE_MANAGER, FAMILY);
        Class<?> share = Reflect.requiredClass(SHARE_SERVICE, FAMILY);
        if (manager == null || share == null) return false;
        Method open = null;
        for (Method method : share.getMethods()) {
            Class<?>[] types = method.getParameterTypes();
            if (types.length != 5 || !PANEL.equals(types[3].getName()) || types[4] != Bundle.class
                    || !types[0].isInstance(viewer) || !types[1].isInstance(fragment)
                    || !types[2].isInstance(post) || !types[3].isInstance(panel)) continue;
            if (open != null) {
                open = null;
                break;
            }
            open = method;
        }
        if (open == null) {
            HookStatus.missingMember(FAMILY, "method", SHARE_SERVICE, "landscape share panel");
            return false;
        }
        Method get = Reflect.requiredMethod(manager, "get", FAMILY);
        Object services = Reflect.invokeRequired(get, null, FAMILY);
        Method getService = Reflect.requiredMethod(manager, "getService", FAMILY, Class.class);
        Object service = services == null ? null : Reflect.invokeRequired(getService, services, FAMILY, share);
        if (service == null) return false;
        Object eventType = Reflect.invoke(panel, "getEventType");
        open.setAccessible(true);
        open.invoke(service, viewer, fragment, post, panel,
                extras(eventType instanceof String type ? type : null));
        return true;
    }

    private interface Match {
        boolean test(Object value);
    }

    /** The first value held in an instance field of the object's classes that matches. */
    private static Object fieldValue(Object owner, Match match) throws IllegalAccessException {
        for (Class<?> type = owner.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (field.getType().isPrimitive() || Modifier.isStatic(field.getModifiers())) continue;
                field.setAccessible(true);
                Object value = field.get(owner);
                if (value != null && match.test(value)) return value;
            }
        }
        return null;
    }
}
