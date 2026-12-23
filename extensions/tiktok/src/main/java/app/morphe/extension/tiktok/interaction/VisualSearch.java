/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.app.Activity;
import android.graphics.Bitmap;
import android.view.View;
import android.widget.ImageView;

import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.download.FrameSaver;
import app.morphe.extension.tiktok.settings.L10n;

/**
 * Opens TikTok's own visual search with the picture on screen: the frame a video shows, or the
 * photo of a photo post. It's what TikTok's "Search this image" button does, for someone who hid
 * that button and still wants the search now and then (#784).
 */
public final class VisualSearch {
    private static final String SERVICE_MANAGER = "com.ss.android.ugc.aweme.framework.services.ServiceManager";
    static final String SERVICE = "com.ss.android.ugc.aweme.search.df.api.visualsearch.ISearchVisualSearchService";

    /** TikTok's visual search. A test stands in its own. */
    interface Service {
        Object get() throws Exception;
    }

    static Service service = VisualSearch::fromTikTok;

    /** One picture at a time: a second tap while the first is read would open the page twice. */
    private static final AtomicBoolean BUSY = new AtomicBoolean();

    private VisualSearch() {
    }

    /** Whether a post is in front and this TikTok has a visual search to hand it to. */
    public static boolean canSearch() {
        try {
            if (GestureActions.offTheFeed() || GestureActions.showsNoPost()) return false;
            return GestureActions.onScreenAweme() != null && available(service.get());
        } catch (Exception | LinkageError missing) {
            Logger.printInfo(() -> "Visual search: TikTok's service isn't there: " + missing);
            return false;
        }
    }

    /** Reads the picture on screen and opens TikTok's visual search with it. */
    public static void open(Activity activity) {
        Object aweme = GestureActions.onScreenAweme();
        if (aweme == null) {
            notOpened();
            return;
        }
        if (refusedByCreator(aweme)) {
            Utils.showToastShort(L10n.t("Image search is off for this post"));
            return;
        }
        if (!BUSY.compareAndSet(false, true)) return;
        WeakReference<Activity> screen = new WeakReference<>(activity);
        ScreenPicture.Reader reader = picture -> {
            BUSY.set(false);
            search(screen.get(), aweme, picture);
        };
        try {
            if (GestureActions.isPhotoPost(aweme)) {
                photo(activity, reader);
                return;
            }
            FrameSaver.onScreen(activity, aweme, PictureTranslate.MAX_SIDE, frame -> {
                // No frame at all is what a photo post TikTok didn't mark as one looks like.
                if (frame == null) photo(activity, reader);
                else reader.read(frame);
            });
        } catch (RuntimeException | OutOfMemoryError failure) {
            Logger.printException(() -> "Could not read the picture to search", failure);
            reader.read(null);
        }
    }

    /** The photo in the middle of the screen, which is the page a photo post is on. */
    private static void photo(Activity activity, ScreenPicture.Reader reader) {
        View content = activity.findViewById(android.R.id.content);
        ImageView picture = content == null ? null
                : ScreenPicture.at(content, content.getWidth() / 2, content.getHeight() / 2);
        if (picture == null) reader.read(null);
        else ScreenPicture.read(activity, picture, null, reader);
    }

    private static void search(Activity activity, Object aweme, Bitmap picture) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (picture == null) {
            Utils.showToastShort(L10n.t("The picture couldn't be read. Try again."));
            return;
        }
        try {
            Object found = service.get();
            Method opener = available(found) ? opener(serviceType(found), activity, aweme) : null;
            if (opener == null) {
                Logger.printInfo(() -> "Visual search: no way in on " + found);
                notOpened();
                return;
            }
            // A photo's bitmap is the one on screen, so the page gets a copy it may do as it likes with.
            Bitmap copy = PictureTranslate.ready(picture);
            opener.invoke(found, activity, copy, aweme, GestureActions.enterFromOf(aweme));
            Logger.printInfo(() -> "Visual search opened with a picture of "
                    + copy.getWidth() + "x" + copy.getHeight());
        } catch (Exception | LinkageError | OutOfMemoryError failure) {
            Throwable cause = failure instanceof InvocationTargetException && failure.getCause() != null
                    ? failure.getCause() : failure;
            Logger.printException(() -> "Could not open visual search", cause);
            notOpened();
        }
    }

    private static void notOpened() {
        Utils.showToastShort(L10n.t("TikTok didn't open that page"));
    }

    /**
     * Whether the person who posted it took the post out of visual search. TikTok sends 1 when
     * it's allowed and nothing at all for most posts, so only a plain 0 is a no.
     */
    static boolean refusedByCreator(Object aweme) {
        Object info = Reflect.property(aweme, "getVisualSearchInfo", "visualSearchInfo");
        if (info == null) return false;
        Object allowed = Reflect.property(info, "getAuthorVisualSearchEnable", "authorVisualSearchEnable");
        return allowed instanceof Number number && number.intValue() == 0;
    }

    private static boolean available(Object found) throws ReflectiveOperationException {
        // Until its feature module is in, TikTok answers with a stand-in that says no here.
        return found != null
                && Boolean.TRUE.equals(serviceType(found).getMethod("isFeatureAvailable").invoke(found));
    }

    /** The interface when the service has it: its implementation may not be a public class. */
    private static Class<?> serviceType(Object found) {
        for (Class<?> type : found.getClass().getInterfaces()) {
            if (SERVICE.equals(type.getName())) return type;
        }
        return found.getClass();
    }

    /**
     * The way in that takes the screen, a picture, the post it's from and the feed's name, and
     * nothing else. TikTok's names for its methods change with every build, so it goes by shape.
     */
    static Method opener(Class<?> type, Activity activity, Object aweme) {
        Method found = null;
        for (Method method : type.getMethods()) {
            Class<?>[] takes = method.getParameterTypes();
            if (takes.length != 4 || method.getReturnType() != void.class) continue;
            if (takes[1] != Bitmap.class || takes[3] != String.class) continue;
            if (!takes[0].isInstance(activity) || !takes[2].isInstance(aweme)) continue;
            // Two of them would mean the shape no longer says which one is right.
            if (found != null) return null;
            found = method;
        }
        return found;
    }

    private static Object fromTikTok() throws Exception {
        Class<?> manager = Class.forName(SERVICE_MANAGER);
        Object services = manager.getMethod("get").invoke(null);
        return manager.getMethod("getService", Class.class).invoke(services, Class.forName(SERVICE));
    }
}
