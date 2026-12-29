/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.interaction;

import android.content.Context;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.preference.LogBufferManager;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.feed.SeeThroughStatusBar;
import app.morphe.extension.tiktok.navigation.ForYouTabSettingsShortcut;
import app.morphe.extension.tiktok.playback.SdrPlayback;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * Puts the whole of a video on screen instead of cropping it to the window.
 *
 * <p>TikTok works out how big the video view should be and keeps the answer in a real named
 * {@code VideoAdaptionResult}, which the feed cell then writes into the view's layout
 * parameters. On a 9:16 phone the answer fills the window exactly. On anything squarer, a Fold
 * opened up, a Titan, a Clicks, split view, the answer is larger than the window in one
 * direction and the sides or the ends are cut off. Same shape, same arithmetic, but taking the
 * smaller scale rather than the larger one, so the video sits inside the window whole.
 */
public final class VideoFit {
    private VideoFit() {}

    /**
     * What the five switches ask for: the whole video inside the window, the window covered by
     * cropping, the window covered by stretching the whole video to it (#406), the window covered
     * by a little of each (#421), the window covered with the middle of the video at its own
     * shape (#421), or nothing.
     */
    enum Mode { LEAVE_ALONE, FIT, FILL, STRETCH, BLEND, KEEP_MIDDLE }

    /**
     * Fit wins when more than one switch is on, then fill. The page keeps them apart, and a
     * restored backup that carries two should show the whole video rather than crop it. Keep the
     * middle needs Android 13 for its shader, and below that crops and stretches like blend.
     */
    static Mode mode() {
        if (Settings.FIT_VIDEO_TO_SCREEN.get()) {
            return Settings.FIT_FILLS_TALL_SCREEN.get() && tallWindow() ? Mode.FILL : Mode.FIT;
        }
        if (Settings.FILL_VIDEO_TO_SCREEN.get()) return Mode.FILL;
        if (Settings.STRETCH_VIDEO_TO_SCREEN.get()) return Mode.STRETCH;
        if (Settings.BLEND_VIDEO_TO_SCREEN.get()) return Mode.BLEND;
        if (Settings.KEEP_MIDDLE_VIDEO_TO_SCREEN.get()) {
            return KeepMiddle.supported() ? Mode.KEEP_MIDDLE : Mode.BLEND;
        }
        return Mode.LEAVE_ALONE;
    }

    /**
     * Whether TikTok's window is phone shaped, narrower than {@link PhotoSlideFit#SQUARISH} wide
     * over tall: a folded phone's front screen, where Fill a tall screen instead crops to cover,
     * and not the opened inner screen or a phone turned sideways, which keep the whole video
     * (#345). The app's own configuration follows a fold, an unfold and split view as they happen.
     */
    static boolean tallWindow() {
        Context context = Utils.getContext();
        if (context == null) return false;
        android.content.res.Configuration configuration = context.getResources().getConfiguration();
        return tallWindow(configuration.screenWidthDp, configuration.screenHeightDp);
    }

    static boolean tallWindow(int widthDp, int heightDp) {
        return widthDp > 0 && heightDp > 0 && !PhotoSlideFit.squarish(widthDp, heightDp);
    }

    /** Whether the video is shown whole, Fit's way, so a picture it shrank stays whole. */
    public static boolean fitsWhole() {
        return SettingsStatus.videoFitEnabled && mode() == Mode.FIT;
    }

    /**
     * The mode {@code view} is sized by. Keep the middle crops and stretches like blend wherever
     * its shader can't reach the picture: TikTok still playing on a SurfaceView, until a restart
     * lets {@link #videoSurfaceGate} answer. The video and its cover both go by the same answer,
     * so the cover never takes a size the video doesn't.
     */
    static Mode modeFor(View view) {
        Mode mode = mode();
        return mode == Mode.KEEP_MIDDLE && !KeepMiddle.canWarp(view) ? Mode.BLEND : mode;
    }

    /**
     * Whether the video is asked to cover the screen and the patch that does it is in. An opened
     * video keeps a strip under its comment bar that the feed doesn't have, so the overlay pass
     * gives that strip to the video too while this holds (#406).
     */
    public static boolean fillsScreen() {
        if (!SettingsStatus.videoFitEnabled) return false;
        Mode mode = mode();
        return mode == Mode.FILL || mode == Mode.STRETCH || mode == Mode.BLEND || mode == Mode.KEEP_MIDDLE;
    }

    /**
     * How tall TikTok's strip of top tabs is, For You, Following and the rest, measured from the
     * bottom of the status bar, for when no tab has been bound yet. On the S22 the strip runs
     * from the bottom of its 75 pixel bar to 238, 163 pixels at 2.8125 a dp.
     */
    static final int TOP_TABS_DP = 58;

    /**
     * How much of the top of the feed's space Keep the video below the top tabs holds back for
     * the status bar and the tabs (#647), or 0 when it holds nothing back. Fit only, and only
     * in the main feed: an opened video, search and the profile's player have no tabs over them.
     * The space's top is read inside the page rather than from the window, because the feed
     * sizes the next page before it scrolls into view, and sizes a page it took out of the pager
     * before putting it back, when the page is its own root and still holds the top it had in
     * the pager. That top says nothing about where it goes, so it stays out too. The tabs are
     * looked for in the activity's window, which a page out of the pager isn't in.
     */
    static int topReserve(View view, Mode mode, int spaceHeight) {
        if (mode != Mode.FIT || !Settings.FIT_BELOW_TOP_TABS.get()) return 0;
        android.app.Activity activity = activityOf(view);
        if (!FeedVisibility.isMainFeed(activity)) return 0;
        View pager = null;
        int top = 0;
        ViewParent parent = view.getParent();
        for (int level = 0; level < CHAIN_LEVELS && parent instanceof View; level++) {
            View above = (View) parent;
            ViewParent next = above.getParent();
            // The page's own top is where the pager has scrolled it to, so it stays out, and so
            // does the top of a page out of the pager (#647).
            if (scrollsPages(next)) {
                pager = (View) next;
                break;
            }
            if (next == null) break;
            top += above.getTop();
            parent = next;
        }
        View measured = pager != null ? pager : view;
        if (pager != null) {
            int[] at = new int[2];
            pager.getLocationInWindow(at);
            top += at[1];
        }
        return topReserve(topTabsBottom(activity, measured), top, spaceHeight);
    }

    /** How far down {@code activity}'s window TikTok's strip of top tabs ends. {@code measured} is a view in it. */
    public static int topTabsBottom(android.app.Activity activity, View measured) {
        float density = measured.getResources().getDisplayMetrics().density;
        int guess = SeeThroughStatusBar.statusBarHeight(measured) + Math.round(TOP_TABS_DP * density);
        View window = activity.getWindow() != null ? activity.getWindow().getDecorView() : measured;
        return tabsBottom(ForYouTabSettingsShortcut.shownTopTab(window), guess);
    }

    /**
     * How far down the window TikTok's strip of top tabs ends, read from a tab it bound: the
     * lowest bottom of the tab and the views around it that are still strip sized, short of a
     * quarter of the window, so the page holding the strip stays out. {@code guess} when no tab
     * shows.
     */
    static int tabsBottom(View tab, int guess) {
        if (tab == null) return guess;
        int limit = tab.getRootView().getHeight() / 4;
        int bottom = 0;
        int[] at = new int[2];
        View strip = tab;
        while (strip != null && strip.getHeight() > 0 && strip.getHeight() < limit) {
            strip.getLocationInWindow(at);
            bottom = Math.max(bottom, at[1] + strip.getHeight());
            ViewParent up = strip.getParent();
            strip = up instanceof View ? (View) up : null;
        }
        return bottom > 0 ? bottom : guess;
    }

    /**
     * What's held back of a space starting {@code top} pixels down the window, for tabs ending
     * {@code tabs} down it: the part of the tabs over the space. Nothing past a quarter of the
     * space, which would mean the space isn't the feed's page at all.
     */
    static int topReserve(int tabs, int top, int spaceHeight) {
        int reserve = tabs - Math.max(0, top);
        return reserve > 0 && reserve < spaceHeight / 4 ? reserve : 0;
    }

    /** Whether a video this tall, centred in the whole space, has its top under the tabs. */
    static boolean underTabs(int reserve, int height, int spaceHeight) {
        return reserve > 0 && (spaceHeight - height) / 2 < reserve;
    }

    private static android.app.Activity activityOf(View view) {
        Context context = view.getContext();
        while (context instanceof android.content.ContextWrapper) {
            if (context instanceof android.app.Activity) return (android.app.Activity) context;
            context = ((android.content.ContextWrapper) context).getBaseContext();
        }
        return null;
    }

    /** Whether the mode changes the video's shape, which the cover then has to follow. */
    static boolean reshapes(Mode mode) {
        return mode == Mode.STRETCH || mode == Mode.BLEND || mode == Mode.KEEP_MIDDLE;
    }

    /**
     * Every App AB int TikTok reads passes here (#421). Only {@link KeepMiddle#SURFACE_VIEW_GATE}
     * and search's {@link KeepMiddle#SEARCH_SURFACE_VIEW_GATE} are answered while Keep the middle
     * is on, so TikTok plays into a TextureView the window draws and the shader reaches. One
     * SurfaceView anywhere leaves every video cropped and stretched until a restart (#468), so
     * search gets its low bit taken off too. Whatever answer the feed's key ends up with is noted,
     * the see-through bottom bar's own 0 and Play SDR instead of HDR's (#575) included, since
     * those hooks may run after this one. The slide from a search result into the opened video
     * goes through a SurfaceView of its own too, so it's turned off the same way.
     */
    public static int videoSurfaceGate(String key, int value) {
        if (KeepMiddle.SEAMLESS_OPEN_GATE.equals(key)) {
            if (value == 0 || !KeepMiddle.wanted()) return value;
            Logger.printInfo(() -> "Search results open without TikTok's overlay layer to keep the middle unstretched: "
                    + key + " came back " + value);
            return 0;
        }
        if (KeepMiddle.SEARCH_SURFACE_VIEW_GATE.equals(key)) {
            if ((value & 1) == 0 || !KeepMiddle.wanted()) return value;
            Logger.printInfo(() -> "Search video drawn in the app's window to keep its middle unstretched: "
                    + key + " came back " + value);
            return value & ~1;
        }
        if (!KeepMiddle.SURFACE_VIEW_GATE.equals(key)) return value;
        int answer = value;
        if (answer != 0 && KeepMiddle.wanted()) {
            answer = 0;
            Logger.printInfo(() -> "Feed video drawn in the app's window to keep its middle unstretched: "
                    + key + " came back " + value);
        }
        if (answer == 0 || (Settings.SEE_THROUGH_BOTTOM_BAR.get() && Settings.SEE_THROUGH_VIDEO_IN_WINDOW.get())
                || SdrPlayback.inWindow()) {
            KeepMiddle.videoInWindow = true;
        }
        return answer;
    }

    /** Draws a video kept in the middle with the shader, and gives any other one its own drawing back. */
    private static void warpFor(Mode mode, View view, int videoWidth, int videoHeight, int width, int height) {
        if (mode == Mode.KEEP_MIDDLE) {
            KeepMiddle.warp(view, videoWidth, videoHeight, width, height);
        } else {
            KeepMiddle.clear(view);
        }
    }

    /** What the last decision on this thread settled: which result, the height for it and where it sits. */
    private static final class Fitted {
        final Object result;
        final int height;
        /** The offsets that centre it, in the order the host asks: across, then down. */
        final float[] offsets;
        int offsetsRemaining = 2;

        Fitted(Object result, int height, float[] offsets) {
            this.result = result;
            this.height = height;
            this.offsets = offsets;
        }
    }

    /**
     * The height that goes with the width last handed back, and the result it was for.
     *
     * <p>One slot per thread rather than a map keyed by the result. The result is a data class
     * whose {@code hashCode} is built from its width and height, and the width is written before
     * the height is asked for, so a map would look under the old hash and find nothing. The
     * result is told apart by identity, and the three reads happen back to back on the thread
     * that made the decision.
     */
    private static final ThreadLocal<Fitted> LAST = new ThreadLocal<>();

    /**
     * TRUE while the post the feed cell is sizing isn't a video. A photo post's picture sits in
     * the same views a video plays in and TikTok hands the helpers its result the same way, so a
     * fill grew the picture past the screen and a cell recycled from a filled video kept that
     * size; the picture looked zoomed until the post was opened from the profile (#624). Set at
     * the top of each of the cell's methods that call the helpers, so it always speaks for the
     * cell being sized, and only while a switch is on.
     */
    private static final ThreadLocal<Boolean> NOT_A_VIDEO = new ThreadLocal<>();
    /** Results for a tall video whose offset was taken off, two or more for each video. */
    private static final AtomicLong MIDDLED = new AtomicLong();
    /** Results handed back unchanged because the post wasn't a video. */
    private static final AtomicLong PHOTOS = new AtomicLong();

    /** TikTok's {@code awemeType} for a photo post, what its own {@code isPhotoMode} checks. */
    static final int PHOTO_POST = 150;

    /**
     * Called by the feed cell's adaption component with the post it shows, before it hands the
     * helpers a result. Anything that can't be read counts as a video, which is what every post
     * was taken for before.
     */
    public static void cellPost(Object post) {
        try {
            boolean photo = (mode() != Mode.LEAVE_ALONE || WideVideo.wanted() || Settings.CENTER_TALL_VIDEOS.get())
                    && notAVideo(post);
            NOT_A_VIDEO.set(photo ? Boolean.TRUE : null);
            WideVideo.post(photo ? null : post);
        } catch (Throwable failure) {
            NOT_A_VIDEO.remove();
            WideVideo.post(null);
            Logger.printException(() -> "Could not tell whether the post is a video", failure);
        }
    }

    /** Called by the feed cell's adaption component when the video's first frame is on screen. */
    public static void firstFrame(Object post) {
        try {
            WideVideo.firstFrame(post);
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not draw the wide video's backdrop", failure);
        }
    }

    /** A photo post by its type, or a post carrying photo or text-post content instead of a video. */
    static boolean notAVideo(Object post) {
        if (post == null) return false;
        Object type = Reflect.invoke(post, "getAwemeType");
        if (type instanceof Integer && (Integer) type == PHOTO_POST) return true;
        return Reflect.invoke(post, "getPhotoModeImageInfo") != null
                || Reflect.invoke(post, "getPhotoModeTextInfo") != null;
    }

    /**
     * The result the feed cell should apply: a copy sized to sit inside the window when the
     * switch is on and the video overflows it, and otherwise the result TikTok chose.
     *
     * <p>The feed cell does not size its video through {@code saveResultInner}; it hands the
     * result and the view to a pair of static helpers, one that writes the size and offsets into
     * the view and one that says whether the view already matches. Both get the result through
     * this, so the size they apply and the size they compare against are the same one. A copy is
     * handed back rather than the result changed in place, because the result is not this code's
     * to write and the copy is what the class offers for exactly that.
     *
     * <p>Anything that cannot be read or does not add up hands TikTok's own result back.
     *
     * <p>A tall video left at TikTok's size is put in the middle of its space with Center tall
     * videos on. A landscape or square one is then moved and given its backdrop by
     * {@link WideVideo}, whichever size it ended up with.
     */
    public static Object fitted(View view, Object result) {
        if (view == null || result == null) return result;
        Object sized = sized(view, result);
        try {
            notePicture(view, sized);
            if (sized == result) {
                Object middle = middled(view, result);
                if (middle != null) return middle;
            }
            // An offset worked out here for a view its container can't centre counts from the top.
            return WideVideo.placed(view, sized, sized != result && !centred(view));
        } catch (Exception exception) {
            Logger.printException(() -> "Could not place the video", exception);
            return sized;
        }
    }

    /**
     * TikTok's own result for a tall video with the offset down taken off, or null to leave it as
     * it is (#796). TikTok moves a 9:16 video by half the room it leaves, up to the top of its
     * space on most phones and down to the bottom on some, and its offsets count from the middle.
     * One taller than its space is cropped, and there the offset picks which part shows.
     */
    private static Object middled(View view, Object result) {
        if (!Settings.CENTER_TALL_VIDEOS.get() || Boolean.TRUE.equals(NOT_A_VIDEO.get())) return null;
        report();
        Object down = Reflect.invoke(result, "getTranslateY");
        if (!(down instanceof Float) || (Float) down == 0f) return null;
        int width = size(result, "getWidth");
        int height = size(result, "getHeight");
        int picture = WideVideo.pictureHeight(result, width, height);
        if (width <= 0 || picture <= width || !leavesRoom(view, result, picture, (Float) down)) return null;
        Object across = Reflect.invoke(result, "getTranslateX");
        Object middle = copyOf(result, width, height, across instanceof Float ? (Float) across : null, 0f);
        if (middle != null) MIDDLED.incrementAndGet();
        return middle;
    }

    /**
     * Whether the picture is shorter than the space TikTok placed it in. The result says how tall
     * that is. The views above the video don't yet: a page taken over from a shorter video keeps
     * that one's height until it's laid out again, 1660 for 2061 on the S22. A result without the
     * number is one TikTok made for the cover's frames, and it only moves a picture up when that
     * leaves room.
     */
    private static boolean leavesRoom(View view, Object result, int picture, float down) {
        Object operator = Reflect.invoke(result, "getResultOperator");
        Object space = operator == null ? null : Reflect.invoke(operator, "getAdjustContainerHeight");
        if (space instanceof Float && (Float) space > 0f) return picture < (Float) space;
        return down < 0f || picture < containerHeight(view);
    }

    /**
     * Video views taller than the picture in them, with the height each was given and the picture's,
     * for the switches that take the blanks around it, which have to know a short picture from one
     * that fills its view.
     */
    private static final Map<View, int[]> PICTURES = Collections.synchronizedMap(new WeakHashMap<>());

    private static void notePicture(View view, Object result) {
        int height = Settings.SEE_THROUGH_BOTTOM_BAR.get() || Settings.SEE_THROUGH_STATUS_BAR.get()
                || Settings.HIDE_STATUS_BAR.get() || Settings.COLLAPSE_BOTTOM_BAR.get()
                ? size(result, "getHeight") : 0;
        int picture = height <= 0 ? 0 : WideVideo.pictureHeight(result, size(result, "getWidth"), height);
        if (picture > 0 && picture < height) PICTURES.put(view, new int[]{height, picture});
        else PICTURES.remove(view);
    }

    /** How tall the picture in a video view is: the view's height, unless TikTok left bars inside it. */
    public static int pictureHeight(View view) {
        int height = view.getHeight();
        int[] noted = PICTURES.get(view);
        return noted != null && noted[0] == height ? noted[1] : height;
    }

    private static Object sized(View view, Object result) {
        try {
            // The switches before the reads: this runs twice for every video the feed binds, off
            // is the default, and the reflection below is only worth paying for with one on.
            Mode mode = modeFor(view);
            if (mode == Mode.LEAVE_ALONE) return untouched(view, result);
            if (Boolean.TRUE.equals(NOT_A_VIDEO.get())) {
                PHOTOS.incrementAndGet();
                return untouched(view, result);
            }
            int videoWidth = size(result, "getWidth");
            int videoHeight = size(result, "getHeight");
            if (videoWidth <= 0 || videoHeight <= 0) return untouched(view, result);
            int containerWidth = containerWidth(view);
            int containerHeight = containerHeight(view);
            if (containerWidth <= 0 || containerHeight <= 0) return untouched(view, result);
            // Below the top tabs (#647): the space starts where the tabs end, and a video that
            // fits the window but not that space is fitted to it.
            int reserve = topReserve(view, mode, containerHeight);
            int room = containerHeight - reserve;
            String cell = reserve > 0 ? "feed below the top tabs" : "feed";
            boolean resize = wants(mode, videoWidth, videoHeight, containerWidth, room);
            int width = resize ? widthFor(mode, videoWidth, videoHeight, containerWidth, room) : videoWidth;
            int height = resize ? heightFor(mode, videoWidth, videoHeight, containerWidth, room) : videoHeight;
            if (!resize && !underTabs(reserve, height, containerHeight)) {
                note(cell, mode, view, videoWidth, videoHeight, containerWidth, room, LEAVE, LEAVE);
                return untouched(view, result);
            }
            // Centred by the layout when the container can do it, and by the offsets otherwise,
            // then moved down by half the part held back, which centres it in the room under it.
            boolean centred = centre(view);
            float shift = reserve / 2f;
            float[] offsets = centred ? new float[]{0f, shift} : offsets(width, height, containerWidth, room);
            if (!centred) offsets[1] += reserve;
            Object copy = copyOf(result, width, height, offsets[0], offsets[1]);
            if (copy == null) return untouched(view, result);
            note(cell, mode, view, videoWidth, videoHeight, containerWidth, room, width, height);
            if (centred) watch(view, true, videoWidth, videoHeight, width, height, shift);
            shapeCover(view, reshapes(mode));
            warpFor(mode, view, videoWidth, videoHeight, width, height);
            return copy;
        } catch (Exception exception) {
            Logger.printException(() -> "Could not fit the video to the window", exception);
            return untouched(view, result);
        }
    }

    /**
     * The result again at the given size and offsets. The operator travels across unchanged. Null
     * when the class has no {@code copy} of the shape a data class generates, which is what says
     * the result is not one this knows how to remake.
     */
    static Object copyOf(Object result, int width, int height, Float across, Float down) {
        Method copy = copyMethodOf(result.getClass());
        if (copy == null) return null;
        Object operator = Reflect.invoke(result, "getResultOperator");
        try {
            return copy.invoke(result, width, height, across, down, operator);
        } catch (Exception exception) {
            Logger.printException(() -> "Could not copy the adaption result", exception);
            return null;
        }
    }

    /*
     * Each result class's copy method, or NO_COPY, found once: a bound video asks twice with Fit
     * on, and every ask used to copy out all the class's declared methods.
     */
    private static final Object NO_COPY = new Object();
    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, Object> COPY_METHODS =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static Method copyMethodOf(Class<?> type) {
        Object found = COPY_METHODS.get(type);
        if (found == null) {
            found = NO_COPY;
            // What the class declares, made accessible, rather than what it makes public: the copy
            // is the one a data class generates whatever access R8 leaves it or its class with.
            for (Method candidate : type.getDeclaredMethods()) {
                if (!candidate.getName().equals("copy")) continue;
                Class<?>[] parameters = candidate.getParameterTypes();
                if (parameters.length != 5) continue;
                if (parameters[0] != int.class || parameters[1] != int.class) continue;
                if (parameters[2] != Float.class || parameters[3] != Float.class) continue;
                try {
                    candidate.setAccessible(true);
                    found = candidate;
                } catch (RuntimeException refused) {
                    Logger.printException(() -> "Could not open the adaption result's copy", refused);
                }
                break;
            }
            COPY_METHODS.put(type, found);
        }
        return found == NO_COPY ? null : (Method) found;
    }

    /**
     * A video large enough to fill was pinned wherever the container puts a child that does
     * not fit. A smaller one has to say where it goes, or the bars all end up on one side, and
     * a larger one made here has to say it too, or the crop shows a corner. The host sets the
     * size, not the gravity, so this stays here.
     *
     * @return whether the container centres its children, which a frame does once told to; a
     *         container of another kind is centred through the offsets instead.
     */
    private static boolean centre(View view) {
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (!(params instanceof FrameLayout.LayoutParams)) return false;
        FrameLayout.LayoutParams frame = (FrameLayout.LayoutParams) params;
        if (frame.gravity == Gravity.CENTER) return true;
        GRAVITY_BEFORE.put(view, frame.gravity);
        frame.gravity = Gravity.CENTER;
        view.setLayoutParams(frame);
        return true;
    }

    /** Whether the view's container centres it. */
    private static boolean centred(View view) {
        ViewGroup.LayoutParams params = view.getLayoutParams();
        return params instanceof FrameLayout.LayoutParams
                && ((FrameLayout.LayoutParams) params).gravity == Gravity.CENTER;
    }

    /**
     * The gravity each view had before {@link #centre} replaced it. TikTok reuses a cell's video
     * view, and its layout parameters, for the next video, and lays its own result out with
     * offsets that assume its own gravity: a result left alone on a view centred here for an
     * earlier video was centred twice, and a video TikTok had cropped showed an edge instead of
     * the middle. Weak, because a view that is gone has nothing to give back.
     */
    private static final Map<View, Integer> GRAVITY_BEFORE =
            Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * Gives a view centred here its own gravity back, for a result left as TikTok made it. Only
     * while the view still carries the centring: a gravity TikTok has set since, or layout
     * parameters it has replaced, are TikTok's own and stay as they are. On the S22, 45 videos with
     * fill on never showed TikTok keeping the centring, so this is for a build or a screen that
     * does.
     */
    private static void uncentre(View view) {
        if (GRAVITY_BEFORE.isEmpty()) return;
        Integer before = GRAVITY_BEFORE.remove(view);
        if (before == null) return;
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (!(params instanceof FrameLayout.LayoutParams)) return;
        FrameLayout.LayoutParams frame = (FrameLayout.LayoutParams) params;
        if (frame.gravity != Gravity.CENTER) return;
        frame.gravity = before;
        view.setLayoutParams(frame);
    }

    /** TikTok's own result for the feed cell, on a view with its own gravity. */
    private static Object untouched(View view, Object result) {
        unwatch(view);
        uncentre(view);
        shapeCover(view, false);
        KeepMiddle.clear(view);
        return result;
    }

    /** {@link #LEAVE} for the story cell, on a view with its own gravity. */
    private static int leave(View view) {
        unwatch(view);
        uncentre(view);
        shapeCover(view, false);
        KeepMiddle.clear(view);
        return LEAVE;
    }

    // ---------------------------------------------------------------------------------------
    // The cover. The feed hands the cover image the same result as the video, so it gets the
    // same size, but the image inside keeps its shape and crops to that size where the video
    // stretches to it. Stretch on, the cover showed a cropped picture that jumped wider or
    // narrower the moment the stretched video replaced it (#421). A cover the video is stretched
    // over is drawn stretched to its size too, and gets TikTok's crop back once it isn't.

    /** The covers drawn stretched here. Weak, because a cover that is gone has nothing to give back. */
    private static final Map<View, Boolean> STRETCHED_COVERS =
            Collections.synchronizedMap(new WeakHashMap<>());

    /** The scale type TikTok's feed cover is drawn with, which Fresco also starts every image at. */
    static final String COVER_CROP = "CENTER_CROP";
    /** Drawn to the view's own size, whatever the picture's shape. */
    static final String COVER_STRETCH = "FIT_XY";

    /**
     * Draws a cover stretched to its view while the video over it is, and with TikTok's crop
     * again once it isn't. Anything but TikTok's image view is left alone: the video view has no
     * scale type of its own and is stretched by its size alone.
     */
    static void shapeCover(View view, boolean stretched) {
        if (!(view instanceof ImageView)) return;
        try {
            if (stretched) {
                // Set again each time: TikTok's next load into a recycled cover may set its own.
                if (scaleCover(view, COVER_STRETCH)) STRETCHED_COVERS.put(view, Boolean.TRUE);
            } else if (!STRETCHED_COVERS.isEmpty() && STRETCHED_COVERS.remove(view) != null) {
                scaleCover(view, COVER_CROP);
            }
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not shape the video cover", failure);
        }
    }

    /** Each image class's scale setter, or NO_SETTER, found once. */
    private static final Object NO_SETTER = new Object();
    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, Object> SCALE_SETTERS =
            new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Sets the image's scale type by its name, through the setter TikTok's image view has for
     * one: {@code setActualImageScaleType}, taking an enum whose constants kept Fresco's names.
     * False for a view without one, or an enum without the name.
     */
    static boolean scaleCover(View view, String scale) throws ReflectiveOperationException {
        Method setter = scaleSetterOf(view.getClass());
        if (setter == null) return false;
        for (Object constant : setter.getParameterTypes()[0].getEnumConstants()) {
            if (((Enum<?>) constant).name().equals(scale)) {
                setter.invoke(view, constant);
                return true;
            }
        }
        return false;
    }

    private static Method scaleSetterOf(Class<?> type) {
        Object found = SCALE_SETTERS.get(type);
        if (found == null) {
            found = NO_SETTER;
            for (Method candidate : type.getMethods()) {
                if (!candidate.getName().equals("setActualImageScaleType")) continue;
                Class<?>[] parameters = candidate.getParameterTypes();
                if (parameters.length == 1 && parameters[0].isEnum()) {
                    found = candidate;
                    break;
                }
            }
            SCALE_SETTERS.put(type, found);
        }
        return found == NO_SETTER ? null : (Method) found;
    }

    // ---------------------------------------------------------------------------------------
    // A fit worked out against a space that then changed size. TikTok works its result out for
    // the space it means to give the video and can hand it over before that space has been laid
    // out at the new size, so the size read here is the old one. #29's Pixel 9 showed a video
    // fitted to 1500 pixels of height and centred in about 2213. TikTok doesn't hand the result
    // over again once the layout catches up, because its own result hasn't changed, so the space
    // around a fitted video is watched, and a new size works the fit out again from TikTok's size.

    /** How many of the offsets a view was given are told from TikTok's own. */
    private static final int OFFSETS_KEPT = 8;

    /** What a fitted video was given, and the space and TikTok size it was worked out from. */
    static final class Watch implements View.OnLayoutChangeListener {
        // Both weak: the watch is kept in a map keyed weakly by the video, and the space holds
        // the video, so a strong reference to either would keep the entry alive for good.
        final WeakReference<View> video;
        final WeakReference<View> space;
        /** The feed cell's video, which may sit below the top tabs; the story cell's never does. */
        final boolean feed;
        final int videoWidth;
        final int videoHeight;
        int width;
        int height;
        /** How far down the result moved the video to sit below the top tabs, or 0. */
        float shift;
        /** Where {@link WideVideo} puts the video in its range, and how far that moved it. */
        float place;
        float drift;
        int spaceWidth;
        int spaceHeight;
        /** The offsets this gave the view of late, to tell them from one that's TikTok's own. */
        final List<Float> given;

        Watch(View video, View space, boolean feed, int videoWidth, int videoHeight, int width, int height,
              float shift, List<Float> given) {
            this.video = new WeakReference<>(video);
            this.space = new WeakReference<>(space);
            this.feed = feed;
            this.videoWidth = videoWidth;
            this.videoHeight = videoHeight;
            this.width = width;
            this.height = height;
            this.shift = shift;
            this.spaceWidth = space.getWidth();
            this.spaceHeight = space.getHeight();
            this.given = given;
            gave();
        }

        /** Notes the offset the video has now as one from here. */
        void gave() {
            float offset = shift + drift;
            if (given.contains(offset)) return;
            if (given.size() >= OFFSETS_KEPT) given.remove(0);
            given.add(offset);
        }

        @Override
        public void onLayoutChange(View space, int left, int top, int right, int bottom,
                                   int oldLeft, int oldTop, int oldRight, int oldBottom) {
            // A watch whose video left this space goes first, whatever size the pass reported:
            // a recycled page that never changes size again would keep it forever otherwise.
            View view = video.get();
            if (view == null || view.getParent() != space) {
                space.removeOnLayoutChangeListener(this);
                return;
            }
            int width = right - left;
            int height = bottom - top;
            if (width <= 0 || height <= 0 || (width == spaceWidth && height == spaceHeight)) return;
            // After the layout pass that reported the size, not inside it.
            Utils.runOnMainThread(() -> refit(view, this));
        }
    }

    private static final Map<View, Watch> WATCHES = Collections.synchronizedMap(new WeakHashMap<>());

    /** Watches the space a centred video was just fitted in, in place of any earlier watch on it. */
    private static void watch(View view, boolean feed, int videoWidth, int videoHeight, int width, int height,
                              float shift) {
        ViewParent parent = view.getParent();
        if (!(parent instanceof View)) return;
        Watch before = WATCHES.get(view);
        unwatch(view);
        View space = (View) parent;
        Watch watch = new Watch(view, space, feed, videoWidth, videoHeight, width, height, shift,
                before != null ? before.given : new ArrayList<>());
        space.addOnLayoutChangeListener(watch);
        WATCHES.put(view, watch);
    }

    /** {@link WideVideo} moved the video just fitted by {@code drift} on top of the fit's own offset. */
    static void drifted(View view, float place, float drift) {
        Watch watch = WATCHES.get(view);
        if (watch == null) return;
        watch.place = place;
        watch.drift = drift;
        watch.gave();
    }

    /**
     * Whether the switch on grows {@code view}'s video, at TikTok's own size, in a space of
     * {@code width} by {@code height}. Stretch, blend and Keep the middle take a video only where
     * its shape is close enough to the space's, so one grown in the space it has now may be left
     * alone in a larger one (#821).
     */
    public static boolean growsInto(View view, int width, int height) {
        if (!SettingsStatus.videoFitEnabled || view == null || width <= 0 || height <= 0) return false;
        Mode mode = modeFor(view);
        if (mode == Mode.LEAVE_ALONE) return false;
        Watch watch = WATCHES.get(view);
        int videoWidth = watch != null ? watch.videoWidth : view.getWidth();
        int videoHeight = watch != null ? watch.videoHeight : view.getHeight();
        if (videoWidth <= 0 || videoHeight <= 0) return false;
        int room = watch != null && watch.feed ? height - topReserve(view, mode, height) : height;
        return room > 0 && wants(mode, videoWidth, videoHeight, width, room);
    }

    /**
     * How tall TikTok made {@code view}'s video, where a switch here gave it a size of its own
     * worked out from the space around it; {@code drawn} where none did.
     */
    public static int ownHeight(View view, int drawn) {
        Watch watch = WATCHES.get(view);
        return watch != null && (watch.width != watch.videoWidth || watch.height != watch.videoHeight)
                ? watch.videoHeight : drawn;
    }

    private static void unwatch(View view) {
        if (WATCHES.isEmpty()) return;
        Watch watch = WATCHES.remove(view);
        if (watch == null) return;
        View space = watch.space.get();
        if (space != null) space.removeOnLayoutChangeListener(watch);
    }

    /**
     * Works the fit out again for the space's new size and gives the video that size. Only while
     * a switch is still on and the video still has exactly the size this gave it: a size anyone
     * else has given it since is theirs, and TikTok's next pass over the video decides again.
     */
    static void refit(View view, Watch watch) {
        try {
            if (WATCHES.get(view) != watch) return;
            Mode mode = modeFor(view);
            ViewGroup.LayoutParams params = view.getLayoutParams();
            if (mode == Mode.LEAVE_ALONE || !(params instanceof FrameLayout.LayoutParams)
                    || params.width != watch.width || params.height != watch.height
                    || ((FrameLayout.LayoutParams) params).gravity != Gravity.CENTER) {
                unwatch(view);
                return;
            }
            int spaceWidth = containerWidth(view);
            int spaceHeight = containerHeight(view);
            if (spaceWidth <= 0 || spaceHeight <= 0) return;
            watch.spaceWidth = spaceWidth;
            watch.spaceHeight = spaceHeight;
            int reserve = watch.feed ? topReserve(view, mode, spaceHeight) : 0;
            int room = spaceHeight - reserve;
            boolean change = wants(mode, watch.videoWidth, watch.videoHeight, spaceWidth, room);
            int width = change ? widthFor(mode, watch.videoWidth, watch.videoHeight, spaceWidth, room) : watch.videoWidth;
            int height = change ? heightFor(mode, watch.videoWidth, watch.videoHeight, spaceWidth, room) : watch.videoHeight;
            float shift = change || underTabs(reserve, height, spaceHeight) ? reserve / 2f : 0f;
            float drift = WideVideo.shift(watch.place, width, height, WideVideo.top(height, spaceHeight, shift, false),
                    spaceHeight, view.getResources().getDisplayMetrics().density);
            boolean moved = shift + drift != watch.shift + watch.drift
                    && view.getTranslationY() == watch.shift + watch.drift;
            // Over the comments TikTok has the video somewhere else, and asks for this at the close.
            watch.shift = shift;
            watch.drift = drift;
            watch.gave();
            if (width == params.width && height == params.height && !moved) return;
            if (moved) view.setTranslationY(shift + drift);
            if (width != params.width || height != params.height) {
                params.width = width;
                params.height = height;
                view.setLayoutParams(params);
            }
            watch.width = width;
            watch.height = height;
            warpFor(change ? mode : Mode.LEAVE_ALONE, view, watch.videoWidth, watch.videoHeight, width, height);
            note("after the space changed", mode, view, watch.videoWidth, watch.videoHeight,
                    spaceWidth, room, width, height);
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not fit the video to its new space", failure);
        }
    }

    /**
     * Where a fitted video stands with its comments closed. TikTok reads the offset off the view
     * once, the first time the comments move it, and goes back to that at every close. The blank
     * over the video is gone by then and the fit worked out again for the taller space, so the
     * video came back lower than it was and stayed there (S22, 2026-12-23: 119 for 81.5).
     * {@code remembered} is what TikTok read; an offset that never came from here stays.
     */
    public static float restingOffset(View view, float remembered) {
        try {
            Watch watch = view != null ? WATCHES.get(view) : null;
            if (watch == null || remembered != 0f && !watch.given.contains(remembered)) return remembered;
            return watch.shift + watch.drift;
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not tell where a fitted video stands", failure);
            return remembered;
        }
    }

    /** The offsets that centre a video of this size in the container: half the difference, each way. */
    static float[] offsets(int width, int height, int containerWidth, int containerHeight) {
        return new float[]{(containerWidth - width) / 2f, (containerHeight - height) / 2f};
    }

    /**
     * The width the video should be, for the one path that sizes a view from inside the result:
     * {@code saveResultInner}, which the story cell uses. That method reads its own fields, so
     * there is no result to swap for a copy and the size is changed in place instead. The fields
     * are final, so nothing out here can write them; the patch does, from inside the class that
     * declares them, and asks here for what to write, or {@link #LEAVE} to write nothing.
     *
     * <p>The matching height is worked out here too and kept for {@link #fittedHeightFor}, because
     * asking twice would mean the second answer was worked out from a width already changed.
     */
    public static int fitWidthFor(Object result, View view) {
        LAST.remove();
        if (view == null || result == null) return LEAVE;
        try {
            Mode mode = modeFor(view);
            if (mode == Mode.LEAVE_ALONE) return leave(view);
            int videoWidth = size(result, "getWidth");
            int videoHeight = size(result, "getHeight");
            if (videoWidth <= 0 || videoHeight <= 0) return leave(view);
            int containerWidth = containerWidth(view);
            int containerHeight = containerHeight(view);
            if (containerWidth <= 0 || containerHeight <= 0) return leave(view);
            // Already inside the window, or already covering it: nothing to bring back or add.
            if (!wants(mode, videoWidth, videoHeight, containerWidth, containerHeight)) {
                note("story", mode, view, videoWidth, videoHeight, containerWidth, containerHeight, LEAVE, LEAVE);
                return leave(view);
            }

            int width = widthFor(mode, videoWidth, videoHeight, containerWidth, containerHeight);
            int height = heightFor(mode, videoWidth, videoHeight, containerWidth, containerHeight);
            boolean centred = centre(view);
            float[] offsets = centred
                    ? new float[]{0f, 0f} : offsets(width, height, containerWidth, containerHeight);
            LAST.set(new Fitted(result, height, offsets));
            note("story", mode, view, videoWidth, videoHeight, containerWidth, containerHeight, width, height);
            if (centred) watch(view, false, videoWidth, videoHeight, width, height, 0f);
            shapeCover(view, reshapes(mode));
            warpFor(mode, view, videoWidth, videoHeight, width, height);
            return width;
        } catch (Exception exception) {
            Logger.printException(() -> "Could not fit the video to the window", exception);
            LAST.remove();
            return leave(view);
        }
    }

    /**
     * What {@link #fitWidthFor} answers when the result is to be left exactly as TikTok wrote
     * it: the switch off, a video that already fits, or anything it could not read. The patch
     * branches past every write on it, so none of the host's fields is touched on that path.
     * It used to answer the width it had read, which was 0 for a result it could not read, and
     * the patch wrote that back: a build that renamed the getters would have laid every story
     * out at nothing by nothing.
     */
    public static final int LEAVE = -1;

    /**
     * The height that goes with the width already handed back, or the one TikTok chose.
     *
     * <p>Left in place rather than taken, because the two offsets are asked about after this and
     * the entry is what says the video was fitted. The second offset read clears it.
     */
    public static int fittedHeightFor(Object result) {
        Fitted fitted = fittedFor(result);
        return fitted != null ? fitted.height : size(result, "getHeight");
    }

    /**
     * The offset that centres the video this code sized, and whatever the host had otherwise.
     *
     * <p>TikTok's offsets are what centre a video it cropped. One that fits has nothing hanging
     * over an edge, so those would push it off the other side, and one cropped here needs its
     * own. The host asks twice, across and then down, and the second answer ends the decision.
     */
    public static Float fittedTranslation(Object result, Float translation) {
        Fitted fitted = fittedFor(result);
        if (fitted == null) return translation;
        float offset = fitted.offsets[2 - fitted.offsetsRemaining];
        if (--fitted.offsetsRemaining == 0) LAST.remove();
        return Float.valueOf(offset);
    }

    /** The decision made for exactly this result on this thread, if the last one was for it. */
    private static Fitted fittedFor(Object result) {
        Fitted fitted = LAST.get();
        return fitted != null && result != null && fitted.result == result ? fitted : null;
    }

    static int size(Object result, String getter) {
        if (result == null) return 0;
        Object value = Reflect.invoke(result, getter);
        return value instanceof Integer ? (Integer) value : 0;
    }

    /**
     * Whether the video at this size needs changing: it overflows for fit, or leaves a gap for
     * fill. Fill only takes a video standing the same way as the window. A wide video on a tall
     * window covered it by losing three quarters of its width (#394), and a square one more than
     * half; the switch is for the strip under a tall video, and the rest stay whole unless Fill
     * wide videos too asks for them as well (#505).
     */
    static boolean wants(Mode mode, int width, int height, int containerWidth, int containerHeight) {
        if (mode == Mode.FIT) return width > containerWidth || height > containerHeight;
        if (mode == Mode.FILL) {
            return (sameWay(width, height, containerWidth, containerHeight) || fillsWideVideos())
                    && (width < containerWidth || height < containerHeight);
        }
        if (mode == Mode.STRETCH) {
            return sameWay(width, height, containerWidth, containerHeight)
                    && closeInShape(width, height, containerWidth, containerHeight, MAX_STRETCH)
                    && (width != containerWidth || height != containerHeight);
        }
        if (mode == Mode.BLEND) {
            // Only half the gap is stretched, so the shapes may be twice as far apart, as a
            // ratio, before that half is as much as stretch takes on its own.
            return sameWay(width, height, containerWidth, containerHeight)
                    && closeInShape(width, height, containerWidth, containerHeight, MAX_STRETCH * MAX_STRETCH)
                    && (blendWidth(width, height, containerWidth, containerHeight) != width
                    || blendHeight(width, height, containerWidth, containerHeight) != height);
        }
        if (mode == Mode.KEEP_MIDDLE) {
            // The shader makes up a gap in height only, the strip under a tall video, and no
            // more of it than stretching the edge twice as tall covers.
            return sameWay(width, height, containerWidth, containerHeight)
                    && KeepMiddle.plan(width, height, containerWidth, containerHeight) != null
                    && (width != containerWidth || height != containerHeight);
        }
        return false;
    }

    /**
     * How far stretch pulls a video out of shape before it leaves the video alone. A 9:16 video
     * on a 20:9 phone is a quarter off, and past a third faces look plainly squashed.
     */
    static final double MAX_STRETCH = 4.0 / 3.0;

    /** Whether the two shapes are within {@code limit} of each other, either way. */
    static boolean closeInShape(int width, int height, int containerWidth, int containerHeight, double limit) {
        double video = width / (double) height;
        double space = containerWidth / (double) containerHeight;
        double apart = video > space ? video / space : space / video;
        return apart <= limit + 1e-9;
    }

    /**
     * Whether Fill also takes a video standing the other way from the window, a landscape or
     * square one on a phone held upright (#505). Fill's own: Fit's Fill a tall screen instead,
     * which also fills, keeps them whole.
     */
    static boolean fillsWideVideos() {
        return Settings.FILL_VIDEO_TO_SCREEN.get() && Settings.FILL_WIDE_VIDEOS.get();
    }

    /** Both taller than wide, or both wider than tall. A square either way stands neither. */
    static boolean sameWay(int width, int height, int containerWidth, int containerHeight) {
        return (height > width && containerHeight > containerWidth)
                || (width > height && containerWidth > containerHeight);
    }

    /** Stretch takes the window's own size, each side scaled on its own. */
    static int widthFor(Mode mode, int width, int height, int containerWidth, int containerHeight) {
        // Keep the middle is laid out at the window's size too, and its shader draws the shape back.
        if (mode == Mode.STRETCH || mode == Mode.KEEP_MIDDLE) return containerWidth;
        if (mode == Mode.BLEND) return blendWidth(width, height, containerWidth, containerHeight);
        return mode == Mode.FILL
                ? fillWidth(width, height, containerWidth, containerHeight)
                : fitWidth(width, height, containerWidth, containerHeight);
    }

    static int heightFor(Mode mode, int width, int height, int containerWidth, int containerHeight) {
        if (mode == Mode.STRETCH || mode == Mode.KEEP_MIDDLE) return containerHeight;
        if (mode == Mode.BLEND) return blendHeight(width, height, containerWidth, containerHeight);
        return mode == Mode.FILL
                ? fillHeight(width, height, containerWidth, containerHeight)
                : fitHeight(width, height, containerWidth, containerHeight);
    }

    /** The width the video needs to cover the container without changing shape: the larger scale. */
    static int fillWidth(int width, int height, int containerWidth, int containerHeight) {
        if (wider(width, height, containerWidth, containerHeight)) {
            return atLeastOne(Math.round(containerHeight * (double) width / height));
        }
        return containerWidth;
    }

    /** The matching height. */
    static int fillHeight(int width, int height, int containerWidth, int containerHeight) {
        if (wider(width, height, containerWidth, containerHeight)) return containerHeight;
        return atLeastOne(Math.round(containerWidth * (double) height / width));
    }

    /**
     * The shape a blend gives the video: halfway between the video's own and the window's, as a
     * ratio, so the stretch from the video's shape to it and the crop from it to the window are
     * the same amount. A 9:16 video on a 20:9 phone is a quarter off; blended it is cropped by
     * about a ninth and stretched by about a ninth, where fill crops a quarter and stretch
     * stretches a quarter.
     */
    static double blendShape(int width, int height, int containerWidth, int containerHeight) {
        return Math.sqrt((width / (double) height) * (containerWidth / (double) containerHeight));
    }

    /** The width of the box in the blended shape that covers the container. */
    static int blendWidth(int width, int height, int containerWidth, int containerHeight) {
        double shape = blendShape(width, height, containerWidth, containerHeight);
        if (shape * containerHeight > containerWidth) {
            return atLeastOne(Math.round(containerHeight * shape));
        }
        return containerWidth;
    }

    /** The matching height. */
    static int blendHeight(int width, int height, int containerWidth, int containerHeight) {
        double shape = blendShape(width, height, containerWidth, containerHeight);
        if (shape * containerHeight > containerWidth) return containerHeight;
        return atLeastOne(Math.round(containerWidth / shape));
    }

    /** The width the video needs to sit inside the container without changing shape. */
    static int fitWidth(int width, int height, int containerWidth, int containerHeight) {
        if (wider(width, height, containerWidth, containerHeight)) return containerWidth;
        return atLeastOne(Math.round(containerHeight * (double) width / height));
    }

    /** The matching height. */
    static int fitHeight(int width, int height, int containerWidth, int containerHeight) {
        if (wider(width, height, containerWidth, containerHeight)) {
            return atLeastOne(Math.round(containerWidth * (double) height / width));
        }
        return containerHeight;
    }

    /**
     * Whether the video is the wider shape of the two, which is what decides the side that
     * touches. Cross multiplied so the comparison stays exact.
     */
    private static boolean wider(int width, int height, int containerWidth, int containerHeight) {
        return (long) width * containerHeight > (long) height * containerWidth;
    }

    private static int atLeastOne(long value) {
        return value < 1 ? 1 : (int) value;
    }

    /**
     * How many levels up to look for something that has been measured. The video sits a
     * couple of frames inside the cell, and past that the answer stops being the cell.
     */
    static final int LEVELS = 4;

    /**
     * The window the video has to fit in. The nearest laid out ancestor is the cell, which
     * fills the window; on a first bind nothing above it has a size yet, and the fallback is
     * the view's own resources rather than the application's, because in split view only the
     * activity's configuration reports the half of the screen TikTok actually has.
     */
    private static int containerWidth(View view) {
        int width = measuredAncestor(view, true);
        if (width > 0) return width;
        return metrics(view, true);
    }

    static int containerHeight(View view) {
        int height = measuredAncestor(view, false);
        if (height > 0) return height;
        return metrics(view, false);
    }

    private static int measuredAncestor(View view, boolean horizontal) {
        ViewParent parent = view.getParent();
        for (int level = 0; level < LEVELS && parent instanceof View; level++) {
            View candidate = (View) parent;
            int size = horizontal ? candidate.getWidth() : candidate.getHeight();
            if (size > 0) return size;
            parent = candidate.getParent();
        }
        return 0;
    }

    private static int metrics(View view, boolean horizontal) {
        Context context = view.getContext();
        if (context == null) context = Utils.getContext();
        if (context == null) return 0;
        DisplayMetrics display = context.getResources().getDisplayMetrics();
        return horizontal ? display.widthPixels : display.heightPixels;
    }

    // ---------------------------------------------------------------------------------------
    // The diagnostic report. A screenshot shows that a fit went wrong but not what it was
    // measured against: #29's Pixel 9 showed a 9:16 video fitted to 1500 pixels of height and
    // centred in about 2213, so something above the video was 1500 tall when the fit was worked
    // out. The last few decisions are kept with the size of every view above the video.

    /** How many decisions the report keeps. */
    static final int KEPT = 8;
    /** How far up the report walks, which reaches past the levels the fit itself looks at. */
    private static final int CHAIN_LEVELS = 8;

    /** One decision line and how many times in a row it came out the same. */
    private static final class Decision {
        final String line;
        int times = 1;

        Decision(String line) {
            this.line = line;
        }
    }

    private static final ArrayDeque<Decision> DECISIONS = new ArrayDeque<>();
    private static final AtomicLong RESIZED = new AtomicLong();
    private static final AtomicLong LEFT = new AtomicLong();
    private static volatile boolean reporting;

    /**
     * Keeps one decision made with a switch on. {@code width} is {@link #LEAVE} for a video left
     * at TikTok's size. The feed asks twice for every video it binds, once to apply and once to
     * compare, so a decision the same as the one before it adds to that one's count.
     */
    private static void note(String cell, Mode mode, View view, int videoWidth, int videoHeight,
                             int spaceWidth, int spaceHeight, int width, int height) {
        try {
            report();
            String label = mode == Mode.FIT ? "Fit" : mode == Mode.FILL ? "Fill"
                    : mode == Mode.BLEND ? "Crop and stretch"
                    : mode == Mode.KEEP_MIDDLE ? "Keep the middle" : "Stretch";
            String line = label + ", " + cell + ": TikTok's size "
                    + videoWidth + "x" + videoHeight + ", space " + spaceWidth + "x" + spaceHeight
                    + (width == LEAVE ? ", left as it was" : ", made " + width + "x" + height)
                    + ". Above the video: " + chain(view);
            (width == LEAVE ? LEFT : RESIZED).incrementAndGet();
            synchronized (DECISIONS) {
                Decision last = DECISIONS.peekLast();
                if (last != null && last.line.equals(line)) {
                    last.times++;
                    return;
                }
                if (DECISIONS.size() == KEPT) DECISIONS.removeFirst();
                DECISIONS.addLast(new Decision(line));
            }
        } catch (Throwable ignored) {
            // A decision missing from the report beats a layout pass that throws.
        }
    }

    /** Puts the section in the diagnostic report, once a switch here has had a video to look at. */
    private static void report() {
        if (reporting) return;
        reporting = true;
        LogBufferManager.registerReportSection(Report.INSTANCE);
    }

    /** Each view above the video with its size, up to the page the feed scrolls, then the window. */
    static String chain(View view) {
        StringBuilder out = new StringBuilder();
        ViewParent parent = view.getParent();
        for (int level = 0; level < CHAIN_LEVELS && parent instanceof View; level++) {
            View above = (View) parent;
            if (out.length() > 0) out.append(", ");
            out.append(nameOf(above.getClass())).append(' ')
                    .append(above.getWidth()).append('x').append(above.getHeight());
            parent = above.getParent();
            if (scrollsPages(parent)) {
                out.append(" (the page)");
                break;
            }
        }
        View root = view.getRootView();
        if (root != null && root != view) {
            out.append(out.length() > 0 ? "; " : "").append("window ")
                    .append(root.getWidth()).append('x').append(root.getHeight());
        }
        return out.length() > 0 ? out.toString() : "nothing";
    }

    private static String nameOf(Class<?> type) {
        String name = type.getSimpleName();
        return name.isEmpty() ? type.getName() : name;
    }

    /** Whether this is the list or pager the feed's pages sit in, by the class it extends. */
    private static boolean scrollsPages(ViewParent parent) {
        for (Class<?> type = parent == null ? null : parent.getClass();
             type != null && type != Object.class; type = type.getSuperclass()) {
            String name = type.getName();
            if (name.endsWith("ViewPager") || name.endsWith("ViewPager2") || name.endsWith("RecyclerView")) {
                return true;
            }
        }
        return false;
    }

    /** The VIDEO FIT section of the diagnostic report. */
    static final class Report implements LogBufferManager.ReportSection {
        static final Report INSTANCE = new Report();

        @Override public String title() {
            return "VIDEO FIT";
        }

        @Override public List<String> lines() {
            List<String> lines = new ArrayList<>();
            // The saved choices: Pause reads them all as off, and says so on a line of its own.
            boolean fit = Settings.FIT_VIDEO_TO_SCREEN.savedValue();
            boolean fill = Settings.FILL_VIDEO_TO_SCREEN.savedValue();
            boolean stretch = Settings.STRETCH_VIDEO_TO_SCREEN.savedValue();
            boolean blend = Settings.BLEND_VIDEO_TO_SCREEN.savedValue();
            boolean middle = Settings.KEEP_MIDDLE_VIDEO_TO_SCREEN.savedValue();
            lines.add("Fit the video to the screen: " + (fit ? "on" : "off"));
            lines.add("Fill the screen with the video: " + (fill ? "on" : "off"));
            lines.add("Stretch the video to the screen: " + (stretch ? "on" : "off"));
            lines.add("Crop and stretch to fill the screen: " + (blend ? "on" : "off"));
            lines.add("Keep the middle unstretched: " + (middle ? "on" : "off"));
            if (Settings.FIT_FILLS_TALL_SCREEN.savedValue()) {
                lines.add("Fill a tall screen instead: on"
                        + (tallWindow() ? ", this window is tall" : ", this window is squarish"));
            }
            if (Settings.FIT_BELOW_TOP_TABS.savedValue()) lines.add("Keep the video below the top tabs: on");
            if (Settings.FILL_WIDE_VIDEOS.savedValue()) lines.add("Fill wide videos too: on");
            if (Settings.CENTER_TALL_VIDEOS.savedValue()) {
                lines.add("Center tall videos: on, " + MIDDLED.get() + " checks moved one to the middle");
            }
            if ((fit || fill || stretch || blend || middle) && mode() == Mode.LEAVE_ALONE) {
                lines.add("Hushfeed is paused, so videos keep TikTok's size");
            } else if (middle && mode() == Mode.BLEND && !blend) {
                lines.add("Keep the middle needs Android 13, so videos are cropped and stretched instead");
            } else if (middle && mode() == Mode.KEEP_MIDDLE && !KeepMiddle.videoInWindow) {
                lines.add("TikTok still plays videos on a layer of their own, so they're cropped and "
                        + "stretched until TikTok restarts");
            } else if (middle && mode() == Mode.KEEP_MIDDLE && KeepMiddle.ownLayerSeen) {
                lines.add("TikTok played a video on a layer of its own after the restart, so videos "
                        + "and their covers are cropped and stretched");
            }
            // Counted per check, and the feed checks twice for each video it shows.
            lines.add("Fit checks since TikTok started: " + RESIZED.get() + " resized the video, "
                    + LEFT.get() + " left it at TikTok's size");
            long photos = PHOTOS.get();
            if (photos > 0) lines.add("Photo posts left at TikTok's size: " + photos + " checks");
            synchronized (DECISIONS) {
                if (!DECISIONS.isEmpty()) lines.add("The last " + DECISIONS.size() + ", oldest first:");
                for (Decision decision : DECISIONS) {
                    lines.add(decision.times == 1 ? decision.line
                            : decision.line + " (" + decision.times + " in a row)");
                }
            }
            return lines;
        }
    }

    static void resetReportForTests() {
        synchronized (DECISIONS) {
            DECISIONS.clear();
        }
        RESIZED.set(0);
        LEFT.set(0);
        PHOTOS.set(0);
        MIDDLED.set(0);
        NOT_A_VIDEO.remove();
        WideVideo.resetForTests();
    }
}
