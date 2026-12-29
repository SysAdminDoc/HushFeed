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
import java.lang.reflect.Proxy;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Hold for the menu in landscape (#732): a hold in the middle of a landscape video opens TikTok's
 * hold sheet the way a hold in portrait does, so it lists the hold rows (Not interested, Save
 * video) and Hushfeed's Open profile row. A hold on either side keeps TikTok's 2x.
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
    /** What TikTok's portrait hold sets on its sheet's extras. */
    static final String COMMON_SHARE = "use_common_share";
    /** Kotlin keeps its own names in TikTok, so the sheet callback's type is found by this one. */
    private static final String FUNCTION = "kotlin.jvm.functions.Function1";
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

    /**
     * The extras TikTok's own feed hold hands its sheet (DialogController.LLJIJIL on 48.4.2). No
     * is_portrait: the sheet builds the rows a portrait hold gets, Not interested and Save video
     * included.
     */
    static Bundle holdExtras(String eventType) {
        Bundle extras = new Bundle();
        extras.putString("event_type", eventType == null || eventType.isEmpty() ? FEED_EVENT : eventType);
        extras.putString("enter_method", "long_press");
        extras.putString("panel_source", "long_press");
        extras.putBoolean(COMMON_SHARE, true);
        extras.putBoolean(MARKER, true);
        return extras;
    }

    /** The extras for the landscape panel, which lays itself out for the wide window. */
    static Bundle panelExtras(String eventType) {
        Bundle extras = holdExtras(eventType);
        extras.remove(COMMON_SHARE);
        extras.putBoolean("is_portrait", false);
        return extras;
    }

    /**
     * Finds the viewer's fragment and panel and TikTok's ShareService, then opens the hold sheet
     * through {@link #openSheet}.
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
        Method get = Reflect.requiredMethod(manager, "get", FAMILY);
        Object services = Reflect.invokeRequired(get, null, FAMILY);
        Method getService = Reflect.requiredMethod(manager, "getService", FAMILY, Class.class);
        Object service = services == null ? null : Reflect.invokeRequired(getService, services, FAMILY, share);
        if (service == null) return false;
        Object eventType = Reflect.invoke(panel, "getEventType");
        return openSheet(service, share, viewer, fragment, post, panel, eventType instanceof String type ? type : null);
    }

    /**
     * TikTok's portrait hold asks ShareService for its sheet with the activity, the fragment, the
     * post, whether it's the viewer's own, the panel, the hold's extras and a callback that gets the
     * sheet, or null when none shows (LJIIL on 48.4.2). The landscape viewer is one of TikTok's
     * fragment activities and its panel is one that sheet takes, so this asks the same, found by
     * that shape: the sheet lays out the hold rows and runs through Hushfeed's rows like a portrait
     * hold (#732). The landscape three-dot menu's panel (LJJLJLI, with the panel's own class) is
     * what opens when that sheet is missing or won't show, so a hold always gets a menu.
     */
    static boolean openSheet(Object service, Class<?> share, Activity viewer, Object fragment, Aweme post,
            Object panel, String eventType) throws ReflectiveOperationException {
        Method landscape = only(share, types -> types.length == 5 && takes(types, viewer, fragment, post)
                && PANEL.equals(types[3].getName()) && types[3].isInstance(panel) && types[4] == Bundle.class);
        Method hold = only(share, types -> types.length == 7 && takes(types, viewer, fragment, post)
                && types[3] == boolean.class && types[4].isInstance(panel) && types[5] == Bundle.class
                && FUNCTION.equals(types[6].getName()));
        if (hold == null) {
            HookStatus.missingMember(FAMILY, "method", SHARE_SERVICE, "hold sheet");
            return openLandscape(landscape, service, viewer, fragment, post, panel, eventType);
        }
        Object shown = sheetShown(hold.getParameterTypes()[6], () -> {
            Logger.printInfo(() -> "[Morphe LandscapeHoldMenu] TikTok's hold sheet didn't show, opening the landscape panel");
            try {
                openLandscape(landscape, service, viewer, fragment, post, panel, eventType);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                HookStatus.threw(FAMILY, "landscape share panel", failure);
            }
        });
        hold.setAccessible(true);
        hold.invoke(service, viewer, fragment, post, false, panel, holdExtras(eventType), shown);
        return true;
    }

    private static boolean openLandscape(Method landscape, Object service, Activity viewer, Object fragment,
            Aweme post, Object panel, String eventType) throws ReflectiveOperationException {
        if (landscape == null) {
            HookStatus.missingMember(FAMILY, "method", SHARE_SERVICE, "landscape share panel");
            return false;
        }
        landscape.setAccessible(true);
        landscape.invoke(service, viewer, fragment, post, panel, panelExtras(eventType));
        return true;
    }

    /**
     * The sheet callback TikTok's hold hands in, as Kotlin's Function1: it gets the sheet once one
     * shows, or null when TikTok won't show one (a post it refuses, a closing activity), which
     * runs {@code refused}.
     */
    static Object sheetShown(Class<?> function, Runnable refused) {
        return Proxy.newProxyInstance(function.getClassLoader(), new Class<?>[] {function}, (proxy, method, arguments) -> {
            switch (method.getName()) {
                case "invoke":
                    if (arguments != null && arguments.length == 1 && arguments[0] == null) refused.run();
                    return null;
                case "toString":
                    return "Hushfeed landscape hold sheet";
                case "hashCode":
                    return System.identityHashCode(proxy);
                case "equals":
                    return arguments != null && arguments.length == 1 && proxy == arguments[0];
                default:
                    throw new IllegalStateException("Unexpected hold sheet callback " + method.getName());
            }
        });
    }

    private interface Shape {
        boolean test(Class<?>[] types);
    }

    private static boolean takes(Class<?>[] types, Activity viewer, Object fragment, Aweme post) {
        return types[0].isInstance(viewer) && types[1].isInstance(fragment) && types[2].isInstance(post);
    }

    /** The service's one public method with the shape, or null when none or more than one has it. */
    private static Method only(Class<?> share, Shape shape) {
        Method found = null;
        for (Method method : share.getMethods()) {
            if (!shape.test(method.getParameterTypes())) continue;
            if (found != null) return null;
            found = method;
        }
        return found;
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
