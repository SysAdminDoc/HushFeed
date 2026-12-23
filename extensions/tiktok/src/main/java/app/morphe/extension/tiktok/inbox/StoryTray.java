/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.WeakHashMap;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * What the stories trays at the top of the Inbox and the Following feed show, and how big their
 * circles are (#449). The cells reach this from {@link InboxFilter}'s bind hooks.
 *
 * <p>A circle is resized by scaling it from its top edge, so it never reaches above the tray, and
 * the name under it moves down or up by what the circle gained or lost while keeping its own size.
 * The cell's side and bottom margins take the same difference, so the next circle and a tray that
 * wraps its cells follow, and the cell stops clipping what now reaches past its old edges and its
 * padding. The
 * Inbox's tray has a height TikTok wrote in pixels, which {@link #trayHeight} moves along (#768).
 * Everything written is put back when the size goes back to TikTok's.
 */
public final class StoryTray {
    /** FollowingFeedSkylightProtocol's homepage_follow scene on 48.3.3. */
    private static final int FOLLOWING = 2;
    /** Not one of TikTok's scenes: the patch says it for the Inbox's own tray. */
    static final int INBOX = -1;
    static final String SHOWS_STORIES = "stories";
    static final String SHOWS_LIVES = "lives";
    static final String SIZE_SMALL = "small";
    static final String SIZE_LARGE = "large";
    static final float SMALL_SCALE = 0.8f;
    static final float LARGE_SCALE = 1.2f;
    /** How far a view may start above the bottom edge of a circle this tall and still count as under it. */
    private static int slop(int height) {
        // A LIVE's name starts 3 pixels up into its 276 pixel ring.
        return Math.max(2, height / 20);
    }

    private StoryTray() {
    }

    private static final class Circle {
        final int position;
        final Object item;
        final long posted;
        final long first;

        Circle(int position, Object item, long[] times) {
            this.position = position;
            this.item = item;
            this.posted = times[0];
            this.first = times[1];
        }
    }

    /**
     * Each tray and its viewer share the list its model publishes (#738): FeedSkylightListViewModel
     * for Following, SkylightListViewModel for the Inbox.
     * Only exchange dated, followed story circles. A LIVE, the viewer's own circle and any
     * unfamiliar item keep their positions. Never edit the cache or a creator's playback list.
     */
    public static List<?> newestFirst(List<?> items, int scene) {
        try {
            if (!sorts(scene) || items == null || items.size() < 2
                    || !Settings.SHOW_NEWEST_FOLLOWING_STORIES.get()) return items;
            String own = SignedInUser.id();
            if (own == null || own.isEmpty()) return items;
            List<Circle> circles = new ArrayList<>();
            int position = 0;
            for (Object item : items) {
                long[] times = storyTimes(item, own);
                if (times != null) circles.add(new Circle(position, item, times));
                position++;
            }
            if (circles.size() < 2) return items;
            List<Circle> sorted = new ArrayList<>(circles);
            Collections.sort(sorted, (a, b) -> Long.compare(b.posted, a.posted));
            boolean moved = !sorted.equals(circles);
            long[] newest = new long[sorted.size()];
            long[] oldest = new long[sorted.size()];
            for (int i = 0; i < newest.length; i++) {
                newest[i] = sorted.get(i).posted;
                oldest[i] = sorted.get(i).first;
            }
            StoryPages.ordered(scene, items.size(), newest, oldest, moved);
            if (!moved) return items;
            List<Object> result = new ArrayList<>(items);
            for (int i = 0; i < circles.size(); i++) {
                result.set(circles.get(i).position, sorted.get(i).item);
            }
            return result;
        } catch (Throwable ex) {
            HookStatus.threw("story tray", "story order", ex);
            Logger.printException(() -> "Could not sort the stories tray", ex);
            return items;
        }
    }

    /** The list the Inbox's widgets share, which its tray and viewer can show before their own (#738). */
    public static List<?> newestInInbox(List<?> items) {
        return newestFirst(items, INBOX);
    }

    /** The trays put in order. TikTok asks for the same models in scenes that aren't trays. */
    static boolean sorts(int scene) {
        return scene == FOLLOWING || scene == INBOX;
    }

    /** When somebody's newest story went up and their oldest one TikTok has loaded, or null to leave the item. */
    @Nullable
    private static long[] storyTimes(Object item, String own) {
        if (!"story".equals(Reflect.invoke(item, "getCellType"))
                || !Boolean.FALSE.equals(Reflect.invoke(item, "isUnfollow"))) return null;
        Object uid = Reflect.invoke(item, "getUid");
        if (!(uid instanceof String) || ((String) uid).isEmpty() || own.equals(uid)) return null;
        Object collection = Reflect.invoke(item, "getStoryCollection");
        Object story = Reflect.invoke(collection, "getUserStory");
        if (story == null || Boolean.TRUE.equals(Reflect.invoke(story, "isStoryGuideCard"))
                || Boolean.TRUE.equals(Reflect.invoke(story, "getFakeSelfStoryCollection"))) return null;
        // StoryFeedViewModel compares the collection's milliseconds with a post's seconds * 1000.
        Object latest = Reflect.invoke(story, "getLastStoryCreatedAt");
        long millis = latest instanceof Long ? (long) latest : 0L;
        Object posts = Reflect.invoke(story, "getStories");
        long first = Long.MAX_VALUE;
        if (posts instanceof Iterable) {
            for (Object post : (Iterable<?>) posts) {
                Object created = Reflect.invoke(post, "getCreateTime");
                if (!(created instanceof Long) || (long) created <= 0) continue;
                millis = Math.max(millis, (long) created * 1000L);
                first = Math.min(first, (long) created * 1000L);
            }
        }
        return millis > 0 ? new long[]{millis, Math.min(first, millis)} : null;
    }

    /** Stories only: the LIVE circles leave both trays. */
    static boolean hidesLives() {
        return SHOWS_STORIES.equals(Settings.STORY_TRAY_SHOWS.get());
    }

    /** LIVEs only: the story circles leave both trays, all but the viewer's own. */
    static boolean hidesStory(boolean own) {
        return !own && SHOWS_LIVES.equals(Settings.STORY_TRAY_SHOWS.get());
    }

    /**
     * The viewer's own circle. The Inbox's item answers {@code isMe()}; the Following feed's item
     * has only {@code getUid()}, which is held against the signed-in account's.
     */
    static boolean isOwn(Object item) {
        Object me = Reflect.invoke(item, "isMe");
        if (me instanceof Boolean) return (Boolean) me;
        Object uid = Reflect.invoke(item, "getUid");
        String own = SignedInUser.id();
        return uid instanceof String && own != null && !own.isEmpty() && own.equals(uid);
    }

    static float scale() {
        String size = Settings.STORY_CIRCLE_SIZE.get();
        if (SIZE_SMALL.equals(size)) return SMALL_SCALE;
        if (SIZE_LARGE.equals(size)) return LARGE_SCALE;
        return 1f;
    }

    /** What a resized cell looked like before, so TikTok's size can be put back exactly. */
    private static final class Sized {
        final View circle;
        final int[] margins;
        final List<ViewGroup> unclipped = new ArrayList<>();
        /** The parents that cut what they draw at their own padding, as TikTok's tile does. */
        final List<ViewGroup> unpadded = new ArrayList<>();
        final List<View> moved = new ArrayList<>();
        /**
         * What TikTok draws inside the circle, over its lower half or over its top edge, sized along
         * with it: a LIVE's picture, which is a view of its own beside the ring, its badge, and the
         * note over a Thoughts circle (#796).
         */
        final List<View> marks = new ArrayList<>();
        /** The marks that sit in the middle of the circle: a LIVE's picture in its ring. */
        final List<Picture> pictures = new ArrayList<>();
        /** What the circle gained in height, or lost, which its name moved by. */
        int shift;

        Sized(View circle, int[] margins) {
            this.circle = circle;
            this.margins = margins;
        }
    }

    /** A value TikTok writes to a view this writes to as well. */
    private static final class Own {
        private float value;
        private float written = Float.NaN;

        /** TikTok's value, {@code now} being what the view has: another than the one written here is TikTok's. */
        float read(float now) {
            if (now != written) value = now;
            return value;
        }

        float write(float next) {
            written = next;
            return next;
        }

        boolean changed(float now) {
            return now != written;
        }
    }

    /**
     * A LIVE's picture, a view of its own in the middle of its ring. TikTok has it breathe, writing
     * its scale anew on every frame between 0.92 and 1 around the picture's own middle, so the size
     * goes on top of what TikTok wrote before each frame is drawn, and the picture is moved with the
     * ring instead of turned around a point outside it.
     */
    private static final class Picture implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
        final View view;
        private final Own scaleX = new Own(), scaleY = new Own(), x = new Own(), y = new Own();
        private float scale = 1f;

        Picture(View view) {
            this.view = view;
            view.addOnAttachStateChangeListener(this);
            if (view.isAttachedToWindow()) onViewAttachedToWindow(view);
        }

        void place(float scale, float acrossBy, float downBy) {
            this.scale = scale;
            view.setPivotX(view.getWidth() / 2f);
            view.setPivotY(view.getHeight() / 2f);
            view.setTranslationX(x.write(x.read(view.getTranslationX()) + acrossBy));
            view.setTranslationY(y.write(y.read(view.getTranslationY()) + downBy));
            grow();
        }

        private void grow() {
            view.setScaleX(scaleX.write(scaleX.read(view.getScaleX()) * scale));
            view.setScaleY(scaleY.write(scaleY.read(view.getScaleY()) * scale));
        }

        void release() {
            view.removeOnAttachStateChangeListener(this);
            onViewDetachedFromWindow(view);
            view.setTranslationX(x.read(view.getTranslationX()));
            view.setTranslationY(y.read(view.getTranslationY()));
            float across = scaleX.read(view.getScaleX());
            float down = scaleY.read(view.getScaleY());
            unscale(view);
            view.setScaleX(across);
            view.setScaleY(down);
        }

        @Override
        public boolean onPreDraw() {
            if (scaleX.changed(view.getScaleX()) || scaleY.changed(view.getScaleY())) grow();
            return true;
        }

        @Override
        public void onViewAttachedToWindow(View attached) {
            attached.getViewTreeObserver().addOnPreDrawListener(this);
        }

        @Override
        public void onViewDetachedFromWindow(View detached) {
            detached.getViewTreeObserver().removeOnPreDrawListener(this);
        }
    }

    /**
     * Sizes a cell again after each layout, and holds what it looked like. The cell holds this, and
     * the map only knows where it is: what it holds is in the cell, so a map holding it would keep
     * every cell there ever was.
     */
    private static final class Keeper implements View.OnLayoutChangeListener {
        @Nullable
        Sized sized;

        @Override
        public void onLayoutChange(View view, int left, int top, int right, int bottom,
                                   int oldLeft, int oldTop, int oldRight, int oldBottom) {
            apply(view);
        }
    }

    private static final WeakHashMap<View, WeakReference<Keeper>> KEEPERS = new WeakHashMap<>();

    @Nullable
    private static Keeper keeperOf(View cell) {
        WeakReference<Keeper> keeper = KEEPERS.get(cell);
        return keeper != null ? keeper.get() : null;
    }

    @Nullable
    private static Sized sizedOf(View cell) {
        Keeper keeper = keeperOf(cell);
        return keeper != null ? keeper.sized : null;
    }

    /**
     * Sizes the circle of a cell TikTok is binding, now if the cell has been laid out and again
     * after every layout, since a cell bound off screen has no size yet and TikTok may lay it out
     * again with its own values.
     */
    static void size(View cell) {
        if (cell == null) return;
        if (keeperOf(cell) == null) {
            Keeper keeper = new Keeper();
            KEEPERS.put(cell, new WeakReference<>(keeper));
            cell.addOnLayoutChangeListener(keeper);
        }
        apply(cell);
    }

    /** The size the cells on screen were last given. */
    private static float applied = 1f;

    /** Sizes the cells already on screen again when the pick changed since, so it needs no new bind. */
    static void refresh() {
        float scale = scale();
        if (scale == applied) return;
        applied = scale;
        for (View cell : new ArrayList<>(KEEPERS.keySet())) {
            if (cell != null) apply(cell);
        }
    }

    static void apply(View cell) {
        try {
            float scale = scale();
            Keeper keeper = keeperOf(cell);
            if (keeper == null) return;
            Sized sized = keeper.sized;
            if (sized == null && scale == 1f) return;
            // A hidden cell keeps the sizes its hiding wrote; it's sized again once it shows.
            if (cell.getVisibility() == View.GONE || !(cell instanceof ViewGroup)) return;
            if (sized != null && scale == 1f) {
                keeper.sized = null;
                restore(cell, sized);
                return;
            }
            if (cell.getWidth() == 0 || cell.getHeight() == 0) return;
            if (sized == null) {
                View avatar = findAvatar((ViewGroup) cell);
                if (avatar == null) {
                    avatar = findRound((ViewGroup) cell, (ViewGroup) cell);
                    if (avatar != null) avatar = ringAround(cell, avatar);
                }
                if (avatar == null) {
                    HookStatus.bound("story tray", "no circle in " + cell.getClass().getSimpleName());
                    return;
                }
                ViewGroup.LayoutParams params = cell.getLayoutParams();
                if (!(params instanceof ViewGroup.MarginLayoutParams)) return;
                ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
                sized = new Sized(circleOf((ViewGroup) cell, avatar), new int[]{margins.getMarginStart(),
                        margins.getMarginEnd(), margins.leftMargin, margins.rightMargin, margins.bottomMargin});
                keeper.sized = sized;
            }
            place((ViewGroup) cell, sized, scale);
            HookStatus.bound("story tray", scale < 1f ? "circles small" : "circles large");
        } catch (Throwable ex) {
            Logger.printException(() -> "Story circle size failed", ex);
        }
    }

    private static void place(ViewGroup cell, Sized sized, float scale) {
        View circle = sized.circle;
        circle.setPivotX(circle.getWidth() / 2f);
        circle.setPivotY(0f);
        if (circle.getScaleX() != scale) circle.setScaleX(scale);
        if (circle.getScaleY() != scale) circle.setScaleY(scale);

        int height = drawnHeight(circle);
        int shift = Math.round((scale - 1f) * height);
        int side = Math.round((scale - 1f) * circle.getWidth() / 2f);
        sized.shift = shift;
        // A grown circle pushes its name past the cell's own bottom edge, which the list clips.
        if (shift > 0 && cell.getParent() instanceof ViewGroup) {
            ViewGroup list = (ViewGroup) cell.getParent();
            if (list.getClipChildren()) {
                list.setClipChildren(false);
                sized.unclipped.add(list);
            }
        }
        int circleTop = topIn(cell, circle);
        int nameTop = circleTop + height - slop(height);
        List<View> under = new ArrayList<>();
        List<View> marks = new ArrayList<>();
        for (View child = circle; child != cell && child.getParent() instanceof ViewGroup;
             child = (View) child.getParent()) {
            ViewGroup parent = (ViewGroup) child.getParent();
            if (parent.getClipChildren()) {
                parent.setClipChildren(false);
                sized.unclipped.add(parent);
            }
            if (parent.getClipToPadding()) {
                parent.setClipToPadding(false);
                sized.unpadded.add(parent);
            }
            for (int index = 0; index < parent.getChildCount(); index++) {
                View sibling = parent.getChildAt(index);
                if (sibling == child) continue;
                int top = topIn(cell, sibling) + highest(sibling);
                if (top >= nameTop) under.add(sibling);
                else if (sibling.getVisibility() == View.VISIBLE && (overTop(cell, sibling, circleTop, height)
                        || sibling.getWidth() <= circle.getWidth()
                        && (top >= circleTop + height / 2 || inside(cell, sibling, circle)))) marks.add(sibling);
            }
        }
        float middle = leftIn(cell, circle) + circle.getWidth() / 2f;
        List<View> pictures = new ArrayList<>();
        for (View view : marks) {
            if (fillsMiddle(cell, view, circle)) pictures.add(view);
        }
        marks.removeAll(pictures);
        for (View view : sized.marks) {
            if (!marks.contains(view)) unscale(view);
        }
        sized.marks.clear();
        for (Picture picture : new ArrayList<>(sized.pictures)) {
            if (pictures.remove(picture.view)) continue;
            sized.pictures.remove(picture);
            picture.release();
        }
        for (View view : pictures) sized.pictures.add(new Picture(view));
        for (Picture picture : sized.pictures) {
            View view = picture.view;
            picture.place(scale, (scale - 1f) * (leftIn(cell, view) + view.getWidth() / 2f - middle),
                    (scale - 1f) * (topIn(cell, view) + view.getHeight() / 2f - circleTop));
        }
        for (View view : marks) {
            // Around the circle's own fixed point, so the mark keeps its place on the ring.
            view.setPivotX(middle - leftIn(cell, view) - view.getTranslationX());
            view.setPivotY(circleTop - topIn(cell, view) - view.getTranslationY());
            view.setScaleX(scale);
            view.setScaleY(scale);
            sized.marks.add(view);
        }
        for (View view : sized.moved) {
            if (!under.contains(view)) view.setTranslationY(0f);
        }
        sized.moved.clear();
        for (View view : under) {
            if (view.getTranslationY() != shift) view.setTranslationY(shift);
            sized.moved.add(view);
        }

        ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) cell.getLayoutParams();
        int[] base = sized.margins;
        setMargins(cell, margins, base[0] + side, base[1] + side, base[2] + side, base[3] + side, base[4] + shift);
    }

    private static void restore(View cell, Sized sized) {
        unscale(sized.circle);
        for (Picture picture : sized.pictures) picture.release();
        for (View view : sized.marks) unscale(view);
        for (View view : sized.moved) view.setTranslationY(0f);
        for (ViewGroup group : sized.unclipped) group.setClipChildren(true);
        for (ViewGroup group : sized.unpadded) group.setClipToPadding(true);
        ViewGroup.LayoutParams params = cell.getLayoutParams();
        if (params instanceof ViewGroup.MarginLayoutParams) {
            int[] base = sized.margins;
            setMargins(cell, (ViewGroup.MarginLayoutParams) params, base[0], base[1], base[2], base[3], base[4]);
        }
    }

    /** Back to its own size, turning and growing around its middle again. */
    private static void unscale(View view) {
        view.setScaleX(1f);
        view.setScaleY(1f);
        if (Build.VERSION.SDK_INT >= 28) {
            view.resetPivot();
        } else {
            view.setPivotX(view.getWidth() / 2f);
            view.setPivotY(view.getHeight() / 2f);
        }
    }

    /** Writes the margins only when one differs, so the layout this asks for doesn't ask again. */
    private static void setMargins(View cell, ViewGroup.MarginLayoutParams margins,
                                   int start, int end, int left, int right, int bottom) {
        if (margins.getMarginStart() == start && margins.getMarginEnd() == end && margins.leftMargin == left
                && margins.rightMargin == right && margins.bottomMargin == bottom) {
            return;
        }
        margins.leftMargin = left;
        margins.rightMargin = right;
        margins.bottomMargin = bottom;
        margins.setMarginStart(start);
        margins.setMarginEnd(end);
        cell.setLayoutParams(margins);
    }

    /** The height TikTok gave a list that sits in a box of its own inside the tray's row, and the one it has now. */
    private static final WeakHashMap<View, int[]> BOXED = new WeakHashMap<>();

    /**
     * The height the Inbox's tray takes for its circles' size (#768). TikTok writes the tray's
     * height in pixels, its own circle's plus a little, so smaller circles left what they lost as
     * a gap over the chats and larger ones ran out of room for their names. {@code height} is
     * TikTok's own for this row. A row that wraps, or holds no resized circle, keeps it.
     */
    static int trayHeight(View row, int height) {
        if (height <= 0 || !(row instanceof ViewGroup) || (KEEPERS.isEmpty() && BOXED.isEmpty())) return height;
        ViewGroup group = (ViewGroup) row;
        if (holdsCircle(group)) return height + gained(group, height);
        for (int index = 0; index < group.getChildCount(); index++) {
            View child = group.getChildAt(index);
            if (!(child instanceof ViewGroup)) continue;
            if (holdsCircle((ViewGroup) child)) return height + fitBoxed((ViewGroup) child, height);
            if (BOXED.containsKey(child)) fitBoxed((ViewGroup) child, height);
        }
        return height;
    }

    private static boolean holdsCircle(ViewGroup group) {
        for (int index = 0; index < group.getChildCount(); index++) {
            if (sizedOf(group.getChildAt(index)) != null) return true;
        }
        return false;
    }

    /** Gives a list inside the row's box the same change, and answers what that was. */
    private static int fitBoxed(ViewGroup list, int height) {
        ViewGroup.LayoutParams params = list.getLayoutParams();
        int gained = holdsCircle(list) ? gained(list, height) : 0;
        if (params == null || params.height <= 0) return gained;
        int[] known = BOXED.get(list);
        // Another number than the one written here is TikTok's, so it's what to go back to.
        int own = known != null && params.height == known[1] ? known[0] : params.height;
        int fitted = own + gained;
        if (gained == 0) BOXED.remove(list);
        else BOXED.put(list, new int[]{own, fitted});
        if (params.height != fitted) {
            params.height = fitted;
            list.setLayoutParams(params);
        }
        return gained;
    }

    /**
     * What the tray gains with its circles, or loses. It never goes shorter than the circle that
     * needs the most, or than what a cell with no circle shows.
     */
    private static int gained(ViewGroup list, int height) {
        int circles = Integer.MIN_VALUE;
        int others = Integer.MIN_VALUE;
        for (int index = 0; index < list.getChildCount(); index++) {
            View cell = list.getChildAt(index);
            if (cell.getVisibility() == View.GONE || cell.getHeight() == 0) continue;
            Sized sized = sizedOf(cell);
            if (sized != null) circles = Math.max(circles, sized.shift);
            else others = Math.max(others, cell.getTop() + lowest(cell) - height);
        }
        if (circles == Integer.MIN_VALUE) return 0;
        return circles >= 0 ? circles : Math.min(0, Math.max(circles, others));
    }

    /** How far down a view draws something, from its own top. */
    private static int lowest(View view) {
        if (view.getVisibility() != View.VISIBLE || view.getHeight() == 0) return 0;
        if (!(view instanceof ViewGroup) || ((ViewGroup) view).getChildCount() == 0) return view.getHeight();
        ViewGroup group = (ViewGroup) view;
        int lowest = 0;
        for (int index = 0; index < group.getChildCount(); index++) {
            View child = group.getChildAt(index);
            int bottom = lowest(child);
            if (bottom > 0) lowest = Math.max(lowest, child.getTop() + bottom);
        }
        return lowest;
    }

    /** How far down a view starts to draw something, from its own top. */
    private static int highest(View view) {
        if (!(view instanceof ViewGroup) || view.getBackground() != null) return 0;
        ViewGroup group = (ViewGroup) view;
        int highest = Integer.MAX_VALUE;
        for (int index = 0; index < group.getChildCount(); index++) {
            View child = group.getChildAt(index);
            if (child.getVisibility() != View.VISIBLE || child.getHeight() == 0) continue;
            highest = Math.min(highest, child.getTop() + highest(child));
        }
        return highest == Integer.MAX_VALUE ? 0 : highest;
    }

    /**
     * How high the circle is: its view's height, or down to where the lowest circle ends in a box
     * that's higher than it's wide. Two people LIVE together have theirs in one as high as the cell,
     * their names over its foot.
     */
    private static int drawnHeight(View circle) {
        if (circle.getHeight() * 10 <= circle.getWidth() * 11) return circle.getHeight();
        int lowest = lowest(circle);
        return lowest > 0 ? lowest : circle.getHeight();
    }

    /** Whether {@code view} is at least half as wide as the circle and in the middle of it. */
    private static boolean fillsMiddle(View cell, View view, View circle) {
        int across = 2 * (leftIn(cell, view) - leftIn(cell, circle)) + view.getWidth() - circle.getWidth();
        int down = 2 * (topIn(cell, view) - topIn(cell, circle)) + view.getHeight() - circle.getHeight();
        return view.getWidth() * 2 >= circle.getWidth() && inside(cell, view, circle)
                && Math.abs(across) * 10 <= circle.getWidth() && Math.abs(down) * 10 <= circle.getWidth();
    }

    /** TikTok's avatar view in a tray cell, the ring drawn with it: the first view whose class names an avatar. */
    static View findAvatar(ViewGroup group) {
        for (int index = 0; index < group.getChildCount(); index++) {
            View child = group.getChildAt(index);
            if (!(child instanceof TextView) && child.getClass().getName().contains("Avatar")) return child;
            if (child instanceof ViewGroup) {
                View found = findAvatar((ViewGroup) child);
                if (found != null) return found;
            }
        }
        return null;
    }

    /**
     * The circle of a cell with no avatar view, as a LIVE's and the Widget one are: the first square
     * view at least half as wide as the cell that has a name under it.
     */
    private static View findRound(ViewGroup cell, ViewGroup group) {
        for (int index = 0; index < group.getChildCount(); index++) {
            View child = group.getChildAt(index);
            if (child instanceof TextView || child.getVisibility() != View.VISIBLE) continue;
            int width = child.getWidth();
            int height = child.getHeight();
            if (width * 2 >= cell.getWidth() && Math.abs(width - height) * 10 <= width) {
                List<View> names = new ArrayList<>();
                collectTextUnder(cell, cell, topIn(cell, child) + height - slop(height), names);
                if (!names.isEmpty()) return child;
            }
            if (child instanceof ViewGroup) {
                View found = findRound(cell, (ViewGroup) child);
                if (found != null) return found;
            }
        }
        return null;
    }

    /**
     * The ring drawn around {@code round} by a view of its own beside it, or {@code round} without
     * one. The Following feed's LIVE cell has the picture before its ring, the Inbox's after it.
     */
    private static View ringAround(View cell, View round) {
        ViewGroup parent = (ViewGroup) round.getParent();
        for (int index = 0; index < parent.getChildCount(); index++) {
            View child = parent.getChildAt(index);
            int width = child.getWidth();
            if (child.getVisibility() == View.VISIBLE && !(child instanceof TextView)
                    && width > round.getWidth() && width * 4 <= round.getWidth() * 5
                    && Math.abs(width - child.getHeight()) * 10 <= width && inside(cell, round, child)) {
                return child;
            }
        }
        return round;
    }

    /**
     * The widest part of the cell that holds the avatar and none of the text under it, so a LIVE
     * label or a badge drawn over the circle grows with it while the name keeps its size.
     */
    private static View circleOf(ViewGroup cell, View avatar) {
        List<View> names = new ArrayList<>();
        collectTextUnder(cell, cell, topIn(cell, avatar) + avatar.getHeight() - slop(avatar.getHeight()), names);
        View circle = avatar;
        while (circle.getParent() instanceof ViewGroup && circle.getParent() != cell) {
            ViewGroup parent = (ViewGroup) circle.getParent();
            boolean holdsName = false;
            for (View name : names) {
                if (isWithin(name, parent)) {
                    holdsName = true;
                    break;
                }
            }
            if (holdsName) break;
            circle = parent;
        }
        return circle;
    }

    private static void collectTextUnder(ViewGroup cell, ViewGroup group, int from, List<View> found) {
        for (int index = 0; index < group.getChildCount(); index++) {
            View child = group.getChildAt(index);
            if (child instanceof TextView && topIn(cell, child) >= from) found.add(child);
            else if (child instanceof ViewGroup) collectTextUnder(cell, (ViewGroup) child, from, found);
        }
    }

    private static boolean isWithin(View view, ViewGroup group) {
        for (Object at = view.getParent(); at instanceof View; at = ((View) at).getParent()) {
            if (at == group) return true;
        }
        return false;
    }

    /** Whether {@code view} starts above a circle this tall and ends on it, as a Thoughts note does. */
    private static boolean overTop(View cell, View view, int circleTop, int height) {
        int top = topIn(cell, view);
        int bottom = top + view.getHeight();
        return top < circleTop && bottom > circleTop && bottom < circleTop + height;
    }

    /** Whether {@code view} lies within the square {@code circle} fills. */
    private static boolean inside(View cell, View view, View circle) {
        int left = leftIn(cell, view) - leftIn(cell, circle);
        int top = topIn(cell, view) - topIn(cell, circle);
        return view.getWidth() > 0 && left >= 0 && top >= 0 && left + view.getWidth() <= circle.getWidth()
                && top + view.getHeight() <= circle.getHeight();
    }

    /** A view's top inside the cell, from layout alone, so a translation this wrote never counts. */
    private static int topIn(View cell, View view) {
        int top = 0;
        for (View at = view; at != null && at != cell; at = at.getParent() instanceof View ? (View) at.getParent() : null) {
            top += at.getTop();
        }
        return top;
    }

    /** A view's left edge inside the cell, from layout alone. */
    private static int leftIn(View cell, View view) {
        int left = 0;
        for (View at = view; at != null && at != cell; at = at.getParent() instanceof View ? (View) at.getParent() : null) {
            left += at.getLeft();
        }
        return left;
    }

    /** Forgets every resized cell, for the tests. */
    static void resetForTests() {
        KEEPERS.clear();
        BOXED.clear();
        applied = 1f;
        StoryPages.resetForTests();
    }
}
