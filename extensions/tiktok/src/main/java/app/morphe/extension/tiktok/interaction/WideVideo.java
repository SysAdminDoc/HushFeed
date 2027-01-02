/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.download.FrameSaver;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Landscape and square videos in the upright feed, on an OLED screen (#756). They leave the same
 * two black bars every time, so the edges between bar and picture sit on the same pixels for hours.
 *
 * <p>Shift wide videos moves each one up or down by an amount of its own, up to {@link #SHIFT_DP}.
 * It goes into the offset TikTok's cell gives the video, its cover and the frames behind them, so
 * those move together and the caption, the buttons and the touches stay where they are.
 *
 * <p>Blurred backdrop reads one {@link #STILL_WIDTH} by {@link #STILL_HEIGHT} still of the video's
 * first frame, blurs those few pixels once and lets the space behind the video draw them scaled up
 * under a dark layer. Nothing is blurred or read again while the video plays.
 *
 * <p>Ambient light (#883) goes in the same place, for a video of any shape with black around it. It
 * reads that still over and over and eases from one to the next, and instead of one picture over
 * the whole space each bar gets the video's own nearest edge, mirrored and fading to black.
 */
final class WideVideo {
    /** The furthest a video goes from where TikTok put it. */
    static final float SHIFT_DP = 32f;
    /** A bar thinner than this isn't worth a shift or a backdrop. */
    static final float MIN_BAR_DP = 24f;

    /** The still's size: about 9 KB, and the shape of the videos this is for. */
    static final int STILL_WIDTH = 64;
    static final int STILL_HEIGHT = 36;
    /** The dark layer over the backdrop, so it lights the screen far less than the video does. */
    static final int DIM = 0xA6000000;
    /** A still whose brightest pixel is under this is a fade from black, so it's read again. */
    static final int DARK = 24;
    static final long READ_AGAIN_MS = 700L;
    static final int READS = 3;

    /** Time between two reads for the ambient light, and once the picture has stopped changing. */
    static final long LIGHT_MS = 125L;
    static final long LIGHT_STILL_MS = 500L;
    /** Reads in a row that changed nothing before the picture counts as stopped. */
    static final int LIGHT_STILL_READS = 10;
    /** How far each read takes the light toward the picture it read, so a cut doesn't flash. */
    static final float LIGHT_EASE = 0.3f;
    /** The most of the picture, from its edge in, that a bar mirrors. */
    static final float LIGHT_SHARE = 0.35f;
    /** The dark over the light: next to the video, and {@link #LIGHT_FADE_DP} or a bar away from it. */
    static final int LIGHT_NEAR = 0x4D000000;
    static final int LIGHT_FAR = 0xE6000000;
    static final float LIGHT_FADE_DP = 160f;

    /** Reads a small still of a view's video. */
    interface Stills {
        void read(View video, int width, int height, FrameSaver.StillReader reader);
    }

    /** The player's frame on a phone; a test stands in its own, since Robolectric plays no video. */
    static Stills stills = FrameSaver::still;

    /** Changes with every start, so a video doesn't sit in the same place every day. */
    static long salt = System.nanoTime();
    /** The post the cell on this thread is sizing, while either switch is on and it's a video. */
    private static final ThreadLocal<String> POST = new ThreadLocal<>();
    /** The views moved here, with the post each was moved for. */
    private static final Map<View, String> MOVED = Collections.synchronizedMap(new WeakHashMap<>());
    /** Videos the feed has sized, with the backdrop they're due or have. */
    private static final Map<View, Backdrop> BACKDROPS = Collections.synchronizedMap(new WeakHashMap<>());

    private WideVideo() {}

    static boolean wanted() {
        return Settings.SHIFT_WIDE_VIDEOS.get() || backdrops();
    }

    private static boolean backdrops() {
        return Settings.WIDE_VIDEO_BACKDROP.get() || Settings.AMBIENT_LIGHT.get();
    }

    /** The post the cell is about to size, or null when it isn't a video. */
    static void post(Object post) {
        POST.set(post == null || !wanted() ? null : Reflect.string(post, "getAid", "aid"));
    }

    /**
     * {@code result} with the video's own shift added to its offset, or as it was. TikTok compares
     * a view with the result it asks for again, so the same post always gets the same shift.
     *
     * @param fromTop whether the result's offset counts from the top of the space, for a view its
     *                container doesn't centre. TikTok's own results count from the middle.
     */
    static Object placed(View view, Object result, boolean fromTop) {
        String post = POST.get();
        Object offset = post == null ? null : Reflect.invoke(result, "getTranslateY");
        if (!(offset instanceof Float)) return leave(view, result);
        int width = VideoFit.size(result, "getWidth");
        int height = VideoFit.size(result, "getHeight");
        int space = VideoFit.containerHeight(view);
        float down = (Float) offset;
        int picture = pictureHeight(result, width, height);
        float top = top(picture, space, down, fromTop) + (fromTop ? (height - picture) / 2f : 0f);
        float density = view.getResources().getDisplayMetrics().density;
        // A video view as tall as its space covers it, so nothing behind it would show.
        boolean light = Settings.AMBIENT_LIGHT.get();
        float black = light ? widestBar(width, height, top, VideoFit.containerWidth(view), space)
                : Settings.WIDE_VIDEO_BACKDROP.get() ? bar(width, height, top, space) : 0f;
        if (picture == height && black >= MIN_BAR_DP * density) {
            offer(view, post, width, height, light);
        } else {
            takeBack(view);
        }
        float place = Settings.SHIFT_WIDE_VIDEOS.get() && !movedWithParent(view, post) ? placeOf(post) : 0f;
        float shift = shift(place, width, picture, top, space, density);
        VideoFit.drifted(view, place, shift);
        if (shift == 0f) {
            MOVED.remove(view);
            return result;
        }
        Object across = Reflect.invoke(result, "getTranslateX");
        Object moved = VideoFit.copyOf(result, width, height,
                across instanceof Float ? (Float) across : null, down + shift);
        if (moved == null) return result;
        MOVED.put(view, post);
        return moved;
    }

    private static Object leave(View view, Object result) {
        MOVED.remove(view);
        takeBack(view);
        return result;
    }

    /**
     * How tall the picture is in a view of this size. TikTok can give the video the whole space and
     * let the player leave the bars inside it (its MATCH_PARENT result), while the cover next to it
     * is only as tall as the picture, so both are measured by the picture and move together.
     */
    static int pictureHeight(Object result, int width, int height) {
        Object operator = Reflect.invoke(result, "getResultOperator");
        Object align = operator == null ? null : Reflect.invoke(operator, "getAlignType");
        if (!(align instanceof Enum) || !"MATCH_PARENT".equals(((Enum<?>) align).name())) return height;
        Object params = Reflect.invoke(operator, "getVideoAdaptionParams");
        Object ratio = params == null ? null : Reflect.invoke(params, "getVideoRatio");
        if (!(ratio instanceof Float) || !((Float) ratio > 0f)) return height;
        return Math.min(height, (int) (width * (Float) ratio));
    }

    /** The cover sits inside a frame the cell moves too, so moving both would move it twice. */
    private static boolean movedWithParent(View view, String post) {
        ViewParent parent = view.getParent();
        for (int level = 0; level < VideoFit.LEVELS && parent instanceof View; level++) {
            if (post.equals(MOVED.get(parent))) return true;
            parent = parent.getParent();
        }
        return false;
    }

    /** Where in its range a post's video sits, from -1 at the top to 1 at the bottom. */
    static float placeOf(String post) {
        return new Random(salt ^ post.hashCode() * 0x9E3779B97F4A7C15L).nextFloat() * 2f - 1f;
    }

    /** How far below the top of its space a video {@code down} its offset starts. */
    static float top(int height, int space, float down, boolean fromTop) {
        return fromTop ? down : (space - height) / 2f + down;
    }

    /**
     * How far a video's {@code place} moves it. Only a landscape or square one with bars above and
     * below, and never more than half the thinner bar.
     */
    static float shift(float place, int width, int height, float top, int space, float density) {
        float bar = bar(width, height, top, space);
        if (bar < MIN_BAR_DP * density) return 0f;
        return Math.round(place * Math.min(SHIFT_DP * density, bar / 2f));
    }

    /** The thinner bar over or under a landscape or square video, or 0 for any other. */
    static float bar(int width, int height, float top, int space) {
        if (width < height || height <= 0) return 0f;
        return Math.max(0f, Math.min(top, space - height - top));
    }

    /** The widest bar on any side of a video of any shape. A video off to one side counts as centred. */
    static float widestBar(int width, int height, float top, int spaceWidth, int space) {
        if (width <= 0 || height <= 0) return 0f;
        return Math.max(Math.max(top, space - height - top), (spaceWidth - width) / 2f);
    }

    // ---------------------------------------------------------------------------------------
    // The backdrop.

    /** Notes that {@code video} is due a backdrop for {@code post} once it has a frame. */
    private static void offer(View video, String post, int width, int height, boolean light) {
        View surface = surfaceIn(video);
        if (surface == null) return;
        View space = spaceAround(video, width, height);
        Backdrop now = BACKDROPS.get(video);
        boolean same = now != null && now.post.equals(post) && now.light == light;
        if (same && now.space.get() == space) return;
        takeBack(video);
        if (space == null) return;
        Backdrop due = new Backdrop(post, surface, space, light, width < height);
        BACKDROPS.put(video, due);
        // The video is already playing, so its first frame won't be told again.
        if (same && now.started) due.read(READS);
    }

    /** Takes the backdrop off the space around {@code video}, giving it its own background back. */
    private static void takeBack(View video) {
        if (BACKDROPS.isEmpty()) return;
        Backdrop gone = BACKDROPS.remove(video);
        if (gone != null) gone.remove();
    }

    /** Called by the feed cell when the first frame of {@code post} is on screen. */
    static void firstFrame(Object post) {
        if (BACKDROPS.isEmpty() || post == null || !backdrops()) return;
        String id = Reflect.string(post, "getAid", "aid");
        for (Backdrop due : new ArrayList<>(BACKDROPS.values())) {
            if (due.post.equals(id) && !due.started) due.read(READS);
        }
    }

    /** The view the player draws into: the video view itself, or the one inside it. */
    static View surfaceIn(View view) {
        if (view instanceof SurfaceView || view instanceof TextureView) return view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = surfaceIn(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    /** The nearest view around the video that's taller or wider than it. */
    private static View spaceAround(View video, int width, int height) {
        ViewParent parent = video.getParent();
        for (int level = 0; level < VideoFit.LEVELS && parent instanceof View; level++) {
            View around = (View) parent;
            if (around.getHeight() > height || around.getWidth() > width) return around;
            parent = around.getParent();
        }
        return null;
    }

    /** One video's still or light, from when it's due until its cell takes another video. */
    private static final class Backdrop {
        final String post;
        // Weak: the map's key is the video, which the space holds.
        final WeakReference<View> surface;
        final WeakReference<View> space;
        final boolean light;
        private final int stillWidth;
        private final int stillHeight;
        private final Rect inSight = new Rect();
        Behind shown;
        boolean started;
        private boolean gone;
        /** Reads in a row that left the light as it was. */
        private int unchanged;

        Backdrop(String post, View surface, View space, boolean light, boolean upright) {
            this.post = post;
            this.light = light;
            stillWidth = upright ? STILL_HEIGHT : STILL_WIDTH;
            stillHeight = upright ? STILL_WIDTH : STILL_HEIGHT;
            this.surface = new WeakReference<>(surface);
            this.space = new WeakReference<>(space);
        }

        void read(int reads) {
            started = true;
            View from = surface.get();
            if (gone || from == null) return;
            if (light) {
                follow();
                return;
            }
            stills.read(from, stillWidth, stillHeight, still -> {
                if (gone) return;
                if (still != null && (reads <= 1 || !dark(still))) {
                    show(still);
                } else if (reads > 1) {
                    new Handler(Looper.getMainLooper()).postDelayed(() -> read(reads - 1), READ_AGAIN_MS);
                }
            });
        }

        private void show(Bitmap still) {
            View behind = space.get();
            if (behind == null) return;
            blur(still);
            shown = new Still(still, behind.getBackground());
            behind.setBackground(shown);
            Logger.printDebug(() -> "Blurred backdrop behind a wide video, from a "
                    + stillWidth + "x" + stillHeight + " still");
        }

        /** One step of the light: reads the video if it's in sight, and comes back for the next. */
        private void follow() {
            View from = surface.get();
            View behind = space.get();
            if (gone || from == null || behind == null) return;
            if (!Settings.AMBIENT_LIGHT.get()) {
                BACKDROPS.values().remove(this);
                remove();
                return;
            }
            if (behind.getWindowVisibility() != View.VISIBLE || !behind.getGlobalVisibleRect(inSight)) {
                waitForADraw(behind);
                return;
            }
            stills.read(from, stillWidth, stillHeight, still -> {
                if (gone) return;
                if (still != null) light(still, from, behind);
                long pause = still == null || unchanged >= LIGHT_STILL_READS ? LIGHT_STILL_MS : LIGHT_MS;
                // A TextureView is read on this thread, so half as often.
                later(from instanceof TextureView ? 2 * pause : pause);
            });
        }

        private void later(long pause) {
            new Handler(Looper.getMainLooper()).postDelayed(this::follow, pause);
        }

        /** Out of sight or in the background nothing runs: the window's next draw looks again. */
        private void waitForADraw(View behind) {
            behind.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override public boolean onPreDraw() {
                    behind.getViewTreeObserver().removeOnPreDrawListener(this);
                    if (!gone) later(LIGHT_STILL_MS);
                    return true;
                }
            });
        }

        private void light(Bitmap still, View from, View behind) {
            blur(still);
            if (!(shown instanceof Light) || behind.getBackground() != shown) {
                shown = new Light(still.getWidth(), still.getHeight(), from, behind);
                behind.setBackground(shown);
                Logger.printDebug(() -> "Ambient light around a video");
            }
            boolean changed = ((Light) shown).toward(pixels(still));
            still.recycle();
            unchanged = changed ? 0 : unchanged + 1;
            if (changed) behind.invalidate();
        }

        void remove() {
            gone = true;
            View behind = space.get();
            if (behind != null && shown != null && behind.getBackground() == shown) {
                behind.setBackground(shown.before);
            }
            shown = null;
        }
    }

    static boolean dark(Bitmap still) {
        for (int pixel : pixels(still)) {
            if (Math.max(Color.red(pixel), Math.max(Color.green(pixel), Color.blue(pixel))) >= DARK) return false;
        }
        return true;
    }

    private static int[] pixels(Bitmap still) {
        int[] pixels = new int[still.getWidth() * still.getHeight()];
        still.getPixels(pixels, 0, still.getWidth(), 0, 0, still.getWidth(), still.getHeight());
        return pixels;
    }

    /** Three averages over 9 pixels each way, close to a Gaussian, on the few pixels the still has. */
    static void blur(Bitmap still) {
        int width = still.getWidth();
        int height = still.getHeight();
        int[] from = pixels(still);
        int[] to = new int[from.length];
        for (int pass = 0; pass < 3; pass++) {
            average(from, to, width, height, 1, width);
            average(to, from, height, width, width, 1);
        }
        still.setPixels(from, 0, width, 0, 0, width, height);
    }

    /** Averages each line of {@code length} pixels {@code step} apart, the edge pixel repeated past it. */
    private static void average(int[] from, int[] to, int length, int lines, int step, int lineStep) {
        final int reach = 4;
        for (int line = 0; line < lines; line++) {
            for (int i = 0; i < length; i++) {
                int red = 0;
                int green = 0;
                int blue = 0;
                for (int near = i - reach; near <= i + reach; near++) {
                    int pixel = from[line * lineStep + Math.max(0, Math.min(length - 1, near)) * step];
                    red += Color.red(pixel);
                    green += Color.green(pixel);
                    blue += Color.blue(pixel);
                }
                int count = 2 * reach + 1;
                to[line * lineStep + i * step] = Color.rgb(red / count, green / count, blue / count);
            }
        }
    }

    /** What a backdrop puts behind a video, with the background the space had. */
    private abstract static class Behind extends Drawable {
        final Drawable before;

        Behind(Drawable before) {
            this.before = before;
        }
    }

    /** The space's background: the still cropped to cover it, under {@link #DIM}. */
    static final class Still extends Behind {
        private final Bitmap still;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Rect from = new Rect();

        Still(Bitmap still, Drawable before) {
            super(before);
            this.still = still;
        }

        @Override protected void onBoundsChange(Rect bounds) {
            int width = still.getWidth();
            int height = still.getHeight();
            from.set(0, 0, width, height);
            if (bounds.isEmpty()) return;
            if ((long) width * bounds.height() > (long) height * bounds.width()) {
                int kept = Math.max(1, Math.round(height * (float) bounds.width() / bounds.height()));
                from.left = (width - kept) / 2;
                from.right = from.left + kept;
            } else {
                int kept = Math.max(1, Math.round(width * (float) bounds.height() / bounds.width()));
                from.top = (height - kept) / 2;
                from.bottom = from.top + kept;
            }
        }

        @Override public void draw(Canvas canvas) {
            canvas.drawBitmap(still, from, getBounds(), paint);
            canvas.save();
            canvas.clipRect(getBounds());
            canvas.drawColor(DIM);
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override public void setColorFilter(ColorFilter filter) {
            paint.setColorFilter(filter);
        }

        @Override public int getOpacity() {
            return PixelFormat.OPAQUE;
        }
    }

    /**
     * Ambient light: each bar shows the picture's nearest edge mirrored into it, so the colors go on
     * from where the video stops, and fades to black further out. It starts from black.
     */
    static final class Light extends Behind {
        private final WeakReference<View> video;
        private final WeakReference<View> space;
        private final Bitmap glow;
        private final float[] channels;
        private final int[] colors;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint shade = new Paint();
        private final Matrix mirror = new Matrix();
        private final RectF picture = new RectF();
        private final float fade;

        Light(int width, int height, View video, View space) {
            super(space.getBackground());
            this.video = new WeakReference<>(video);
            this.space = new WeakReference<>(space);
            glow = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            glow.eraseColor(Color.BLACK);
            colors = new int[width * height];
            channels = new float[colors.length * 3];
            fade = LIGHT_FADE_DP * space.getResources().getDisplayMetrics().density;
        }

        /** Takes the light a step toward {@code next}. False when it was there already. */
        boolean toward(int[] next) {
            boolean moved = false;
            for (int i = 0; i < colors.length; i++) {
                int pixel = next[i];
                int at = i * 3;
                moved |= ease(at, Color.red(pixel)) | ease(at + 1, Color.green(pixel)) | ease(at + 2, Color.blue(pixel));
                colors[i] = Color.rgb(Math.round(channels[at]), Math.round(channels[at + 1]), Math.round(channels[at + 2]));
            }
            if (moved) glow.setPixels(colors, 0, glow.getWidth(), 0, 0, glow.getWidth(), glow.getHeight());
            return moved;
        }

        private boolean ease(int at, int to) {
            float left = to - channels[at];
            if (Math.abs(left) < 1f) return false;
            channels[at] += left * LIGHT_EASE;
            return true;
        }

        @Override public void draw(Canvas canvas) {
            if (before != null) {
                before.setBounds(getBounds());
                before.draw(canvas);
            }
            View from = video.get();
            View behind = space.get();
            if (from == null || behind == null || !placeIn(from, behind, picture) || picture.isEmpty()) return;
            Rect whole = getBounds();
            canvas.save();
            canvas.clipRect(whole);
            bar(canvas, whole.top, picture.top, picture.top, true);
            bar(canvas, picture.bottom, whole.bottom, picture.bottom, true);
            bar(canvas, whole.left, picture.left, picture.left, false);
            bar(canvas, picture.right, whole.right, picture.right, false);
            canvas.restore();
        }

        /** Lights the bar from {@code start} to {@code end}, whose side at {@code edge} is the picture's. */
        private void bar(Canvas canvas, float start, float end, float edge, boolean upright) {
            float length = end - start;
            if (length < 1f) return;
            float across = upright ? picture.height() : picture.width();
            int pixels = upright ? glow.getHeight() : glow.getWidth();
            // A narrow bar mirrors as much of the picture as it's wide, a deep one at most this share.
            float scale = -length / (Math.min(LIGHT_SHARE, length / across) * pixels);
            boolean first = edge == end;
            float from = first ? edge : edge - scale * pixels;
            if (upright) {
                mirror.setScale(picture.width() / glow.getWidth(), scale);
                mirror.postTranslate(picture.left, from);
            } else {
                mirror.setScale(scale, picture.height() / glow.getHeight());
                mirror.postTranslate(from, picture.top);
            }
            float far = edge + (first ? -1f : 1f) * Math.max(length, fade);
            shade.setShader(upright
                    ? new LinearGradient(0f, edge, 0f, far, LIGHT_NEAR, LIGHT_FAR, Shader.TileMode.CLAMP)
                    : new LinearGradient(edge, 0f, far, 0f, LIGHT_NEAR, LIGHT_FAR, Shader.TileMode.CLAMP));
            canvas.save();
            if (upright) canvas.clipRect(picture.left, start, picture.right, end);
            else canvas.clipRect(start, picture.top, end, picture.bottom);
            canvas.drawBitmap(glow, mirror, paint);
            canvas.drawPaint(shade);
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) {
        }

        @Override public void setColorFilter(ColorFilter filter) {
        }

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** Where {@code view} draws inside {@code around}, its own and its parents' moves and scales included. */
    static boolean placeIn(View view, View around, RectF out) {
        out.set(0f, 0f, view.getWidth(), view.getHeight());
        for (View at = view; at != around; ) {
            if (!at.getMatrix().isIdentity()) at.getMatrix().mapRect(out);
            out.offset(at.getLeft(), at.getTop());
            if (!(at.getParent() instanceof View)) return false;
            at = (View) at.getParent();
            out.offset(-at.getScrollX(), -at.getScrollY());
        }
        return true;
    }

    static void resetForTests() {
        POST.remove();
        MOVED.clear();
        for (Backdrop gone : new ArrayList<>(BACKDROPS.values())) gone.remove();
        BACKDROPS.clear();
    }
}
