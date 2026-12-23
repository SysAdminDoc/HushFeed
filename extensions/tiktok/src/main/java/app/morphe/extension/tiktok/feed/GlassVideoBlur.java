/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.PixelCopy;
import android.view.Surface;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.tiktok.download.PlayerLayers;
import app.morphe.extension.tiktok.playback.PictureInPicture;
import app.morphe.extension.tiktok.settings.Settings;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.WeakHashMap;

/**
 * Blur the video behind the bar (#231). A view's RenderEffect can only blur what the view draws
 * itself, and the feed's video sits in a surface of its own under the window, so the glass pill
 * could only be frosted, never made to blur the picture. This reads the strip of video behind the
 * pill back from the player's surface with PixelCopy, small, and draws it inside the pill's
 * background through a RenderNode with a blur effect.
 *
 * <p>The video is found the way the frame save finds it: the player's own layer under the feed's
 * SurfaceView ({@link PlayerLayers}) when it draws into one, else the SurfaceView itself, measured
 * as drawn (TikTok scales it up a little). With no SurfaceView to read, a TextureView player (a
 * LIVE preview in For You) is read whole and small through its own copy instead, and the pill's
 * strip cut from that. A window with no video under most of the pill has nothing to read, and
 * the plain glass stays. One bitmap is kept and written in
 * place. It is sampled at an eighth of the pill's size about 20 times a second while the bar is on
 * screen and the window has focus, a few times a second once the picture has stopped changing (a
 * paused video), and not at all once the switch is off, Hushfeed is paused, the bar is hidden or
 * another background replaced the glass. Android 12 added RenderEffect, so below it the switch does nothing.
 *
 * <p>TikTok's own views between the video and the bar (the caption, the sound line, the shade over
 * the video's bottom) are drawn into the bar's strip over the video, in a layer of their own, so
 * they blur with it (#573). The bar's own tabs and whatever is drawn over the bar stay out.
 */
final class GlassVideoBlur {
    /** The sample is this many times smaller than the pill, in each direction. */
    static final int SAMPLE_DIVISOR = 8;
    /** Time between two reads while the picture changes, about 20 a second. */
    static final long SAMPLE_MS = 50;
    /** Time between two reads once the picture has stopped changing. */
    static final long STILL_MS = 500;
    /** Reads in a row with the same picture before it counts as stopped. */
    static final int STILL_SAMPLES = 10;
    /** How long a found video is trusted before the window is searched again. */
    static final long FIND_MS = 1000;
    /** The soonest the loop looks again, while a copy it asked for hasn't been answered yet. */
    static final long SOONEST_MS = 16;
    /** Failed reads in a row before the blur gives the pill back to the plain glass for a while. */
    static final int MAX_FAILURES = 3;
    /** How long the plain glass stays after those failures. */
    static final long RETRY_MS = 3000;
    /**
     * How long the loop waits for a comment sheet that isn't on screen before it stops. TikTok
     * keeps the closed sheet in the window, shown, below the screen, and one that's opening is
     * still down there when its first height comes in.
     */
    static final long AWAY_MS = 1000;
    /** The blur's size in dp, at the pill's own size, for the standard strength. */
    static final float BLUR_DP = 10f;

    /**
     * The blur's size in dp for Blur strength: half of {@link #BLUR_DP} for "light" and five
     * thirds of it for "strong", the steps of HushGram's glass tab bar.
     */
    static float blurDp(String strength) {
        if ("light".equals(strength)) return BLUR_DP / 2f;
        if ("strong".equals(strength)) return BLUR_DP * 5f / 3f;
        return BLUR_DP;
    }

    /** Tells a read finished; java.util.function needs API 24. */
    interface Done {
        void done(boolean copied);
    }

    /**
     * Copies a TextureView's last frame without holding the main thread, answering PixelCopy's
     * result later on the main thread, or returns false when it can't start one. PixelCopy on the
     * phone; a test hands its own, since Robolectric has no texture to read.
     */
    interface TextureCopy {
        boolean request(TextureView view, Bitmap frame, Copied copied);
    }

    /** PixelCopy's answer to a {@link TextureCopy}. */
    interface Copied {
        void copied(int result);
    }

    static TextureCopy textureCopy = TextureSource::pixelCopy;

    /** PixelCopy failures in a row, each read by getBitmap after all, before it isn't asked again. */
    static final int MAX_REFUSALS = 5;

    /** Puts back PixelCopy and forgets its refusals, for tests that swap the copy. */
    static void resetTextureCopy() {
        textureCopy = TextureSource::pixelCopy;
        TextureSource.copyRefused = false;
        TextureSource.refusals = 0;
    }

    /** The video the pill sits over: where it is in the window, how big its buffer is, and how to read it. */
    interface Source {
        /** The video's place in the window. */
        Rect bounds();

        int bufferWidth();

        int bufferHeight();

        void read(Rect from, Bitmap into, Done done);

        /**
         * Whether this is still the video on screen. A swipe hands the next video a new player
         * layer, often under the same SurfaceView, while the last one keeps its final frame, so a
         * source kept for {@link #FIND_MS} went on blurring the video before into the pill.
         */
        boolean current();
    }

    /** Finds the video behind the bar, or null; a test stands in its own, since Robolectric draws no surface. */
    interface Finder {
        Source find(View bar);
    }

    static Finder finder = GlassVideoBlur::findSource;

    private final float density;
    private final WeakReference<android.graphics.drawable.Drawable> ownerDrawable;
    /** The switch this blur runs under: the bar's, or the Stories pill's (#409). */
    private final BooleanSetting toggle;
    /** True for the bar's pill, which follows Blur strength and Bend the video at the edges. */
    private final boolean forBar;
    private boolean banner;

    GlassVideoBlur withBackdropViews() {
        banner = true;
        return this;
    }

    private boolean commentSheet() {
        return !banner && toggle == Settings.GLASS_SHEETS;
    }
    private final Rect pillInWindow = new Rect();
    private final Rect inSight = new Rect();
    private final int[] spot = new int[2];
    private final Runnable tick = this::tick;
    private final ViewTreeObserver.OnWindowFocusChangeListener focus = this::focused;
    private WeakReference<View> bar = new WeakReference<>(null);
    private ViewTreeObserver watched;
    private Bitmap sample;
    private int[] pixels = new int[0];
    private int[] before = new int[0];
    private Painter painter;
    /** The strip the last draw put in the pill, null when it drew none. */
    private RenderNode drawn;
    private boolean hasFrame;
    private boolean copying;
    private boolean running;
    private int still;
    private int failures;
    private long lastRead;
    private long lastFind;
    private long retryAt;
    /** When the comment sheet was first seen off the screen, or -1 while it's on it. */
    private long awaySince = -1;
    private Source source;
    /** The last state written to the debug log, so each change is logged once. */
    private String state;
    /** Reads asked for since this blur was made, for the tests. */
    int reads;

    /** {@code owner} is the background drawing this; the blur stops once the bar holds another. */
    GlassVideoBlur(float density, android.graphics.drawable.Drawable owner) {
        this(density, owner, Settings.GLASS_VIDEO_BLUR, true);
    }

    /**
     * A blur that runs while {@code toggle} is on. One that isn't {@code forBar} draws at the
     * standard strength and never bends: the Stories pill (#409) has no rows of its own for those.
     */
    GlassVideoBlur(float density, android.graphics.drawable.Drawable owner, BooleanSetting toggle, boolean forBar) {
        this.density = density;
        this.ownerDrawable = new WeakReference<>(owner);
        this.toggle = toggle;
        this.forBar = forBar;
        this.banner = toggle == Settings.GLASS_FEED_TABS;
    }

    /**
     * True while this blur's switch is on, Hushfeed isn't paused and the phone can draw it. The
     * comment sheet's also runs for Comment sheet blur alone (#792).
     */
    boolean on() {
        return supported() && (toggle.get() || commentSheet() && GlassSheets.commentBlur() > 0);
    }

    /** True where this build can draw the blur: RenderEffect starts with Android 12. */
    static boolean supported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
    }

    /** True while the switch is on, Hushfeed isn't paused and the phone can draw it. */
    static boolean wanted() {
        return supported() && Settings.GLASS_VIDEO_BLUR.get();
    }

    /**
     * Where the picture shows inside a video view at {@code video}: the whole view for a buffer at
     * least as tall for its width as the view, else the band TikTok fits a wider, landscape buffer
     * into, as wide as the view and centred top to bottom. The pill sat over the black under a
     * landscape video and still blurred the buffer's bottom rows into it.
     */
    static Rect picture(Rect video, int bufferWidth, int bufferHeight) {
        if ((long) bufferWidth * video.height() <= (long) bufferHeight * video.width()) return video;
        int height = Math.round(video.width() * (float) bufferHeight / bufferWidth);
        int top = video.centerY() - height / 2;
        return new Rect(video.left, top, video.right, top + height);
    }

    /**
     * The part of the video the pill covers, in the video buffer's pixels, or null when the pill
     * isn't over the video. A pill hanging a little past the video's edge (a full width bar a few
     * pixels lower than a scaled video) reads the part that is over it, as long as that is at least
     * three quarters of the pill. Both rects are in the window's coordinates. A buffer as tall as
     * or taller than the view fills it; a wider one, a landscape video, is shown fitted across with
     * black above and under ({@link #picture}), and a pill over that black reads nothing.
     */
    static Rect sourceRect(Rect pill, Rect video, int bufferWidth, int bufferHeight) {
        return sourceRect(pill, video, bufferWidth, bufferHeight, false);
    }

    static Rect sourceRect(Rect pill, Rect video, int bufferWidth, int bufferHeight, boolean comments) {
        if (pill == null || video == null || pill.isEmpty() || video.isEmpty()
                || bufferWidth <= 0 || bufferHeight <= 0) {
            return null;
        }
        video = picture(video, bufferWidth, bufferHeight);
        Rect over = new Rect(pill);
        if (!over.intersect(video)
                || (long) over.width() * over.height() * 4 < (long) pill.width() * pill.height() * 3) {
            // Comments can shrink a square or landscape post above the sheet entirely. Use
            // the same frame as a backdrop there. The bar must still skip black bands.
            return comments ? centerCrop(pill, bufferWidth, bufferHeight) : null;
        }
        float scaleX = bufferWidth / (float) video.width();
        float scaleY = bufferHeight / (float) video.height();
        Rect from = new Rect(
                Math.max(0, Math.round((over.left - video.left) * scaleX)),
                Math.max(0, Math.round((over.top - video.top) * scaleY)),
                Math.min(bufferWidth, Math.round((over.right - video.left) * scaleX)),
                Math.min(bufferHeight, Math.round((over.bottom - video.top) * scaleY)));
        return from.isEmpty() ? null : from;
    }

    /**
     * Where the view draws in its window, after its own and its parents' scale and offsets. TikTok
     * scales the feed's player view up to fill the screen (about 1.07 on the S22), so its corner plus
     * its unscaled width and height ended above the bar and every pill looked off the video.
     */
    static Rect boundsInWindow(View view) {
        RectF box = new RectF(0, 0, view.getWidth(), view.getHeight());
        View at = view;
        while (true) {
            android.graphics.Matrix matrix = at.getMatrix();
            if (!matrix.isIdentity()) matrix.mapRect(box);
            box.offset(at.getLeft(), at.getTop());
            if (!(at.getParent() instanceof View)) break;
            at = (View) at.getParent();
            box.offset(-at.getScrollX(), -at.getScrollY());
        }
        return new Rect(Math.round(box.left), Math.round(box.top), Math.round(box.right), Math.round(box.bottom));
    }

    private static Rect centerCrop(Rect area, int width, int height) {
        float scale = Math.min(width / (float) area.width(), height / (float) area.height());
        int w = Math.max(1, Math.min(width, Math.round(area.width() * scale)));
        int h = Math.max(1, Math.min(height, Math.round(area.height() * scale)));
        int x = (width - w) / 2, y = (height - h) / 2;
        return new Rect(x, y, x + w, y + h);
    }

    /** The sample's width and height for a pill of this size: an eighth each way, at least a pixel. */
    static int[] sampleSize(int pillWidth, int pillHeight) {
        return new int[]{Math.max(1, pillWidth / SAMPLE_DIVISOR), Math.max(1, pillHeight / SAMPLE_DIVISOR)};
    }

    /** True when the pill's blur has a picture to draw. */
    boolean hasFrame() {
        return hasFrame;
    }

    /**
     * The blurred strip the last {@link #drawBehind} drew into the pill, pill-sized and drawn at
     * the pill's corner, or null when it drew none. The glass lens magnifies it.
     */
    RenderNode drawnBackdrop() {
        return drawn;
    }

    /** True while the sampling loop is scheduled. */
    boolean sampling() {
        return running;
    }

    /** True while a window's focus listener is held, for the tests. */
    boolean watchingWindow() {
        return watched != null;
    }

    /**
     * Lets go of the window and the picture, for an owner that comes and goes, a notice (#545):
     * the focus listener comes off the window it was put on, which outlives the notice, and the
     * strip is dropped. A loop still scheduled ends on its next pass, and a later draw starts it
     * all again.
     */
    void release() {
        if (watched != null && watched.isAlive()) watched.removeOnWindowFocusChangeListener(focus);
        watched = null;
        source = null;
        bar.clear();
        hasFrame = false;
        drawn = null;
        // A read in flight still writes into the strip, so only one at rest is freed.
        if (sample != null && !copying) {
            sample.recycle();
            sample = null;
        }
    }

    /**
     * Called from the glass background's draw, with the pill's bounds in the bar. Starts the
     * sampling when it isn't running, and draws the blurred strip into the pill's shape once
     * there is a picture, clipped to the pill's {@code radius} corners. Draws nothing when the
     * blur can't run, which leaves the plain glass.
     */
    void drawBehind(Canvas canvas, View view, Rect pill, float radius) {
        drawn = null;
        if (pill.isEmpty()) return;
        if (commentSheet()) {
            List<View> photos = GlassSheets.photosUnder(view);
            if (!photos.isEmpty()) {
                drawPhotos(canvas, view, pill, radius, photos);
                return;
            }
        }
        if (!on()) return;
        if (capturing && banner) return;
        // A closed comment sheet can still draw, below the screen, with nothing to read for.
        if (!commentSheet() || inSight(view)) begin(view);
        if (!canvas.isHardwareAccelerated() || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        Bitmap frame = hasFrame ? sample : null;
        if (frame == null && !forBar && !banner) return;
        List<View> behind = (forBar || banner) && !capturing && windowToPill(view, pill, toPill, pillWindow)
                ? viewsBehind(view, pillWindow) : null;
        if (frame == null && (behind == null || behind.isEmpty())) return;
        if (painter == null) painter = new Painter();
        float blur = forBar ? blurDp(Settings.GLASS_BLUR_STRENGTH.get())
                : commentSheet() ? GlassSheets.commentBlurDp() : BLUR_DP;
        painter.draw(canvas, frame, pill, radius, blur * density, forBar && GlassRefraction.wanted(), density,
                behind, toPill);
        drawn = painter.node;
    }

    /**
     * A photo post under the comments, drawn from TikTok's own pages where they are on the screen:
     * blurred, or as it is with only the opacity turned down. TikTok clears a video's caption,
     * buttons and tabs away as the comments open and leaves a photo post's in place, so black goes
     * under the photo to cover them (#792). Nothing is read, since the pages draw themselves.
     */
    private void drawPhotos(Canvas canvas, View view, Rect pill, float radius, List<View> photos) {
        if (running || hasFrame) release();
        if (capturing || !windowToPill(view, pill, toPill, pillWindow)) return;
        int saved = canvas.save();
        try {
            canvas.clipRect(pill);
            canvas.drawColor(Color.BLACK);
            if (on() && canvas.isHardwareAccelerated() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (painter == null) painter = new Painter();
                painter.draw(canvas, null, pill, radius, GlassSheets.commentBlurDp() * density, false, density,
                        photos, toPill);
                drawn = painter.node;
            } else {
                canvas.translate(pill.left, pill.top);
                drawViewsOnce(canvas, photos, toPill);
            }
        } finally {
            canvas.restoreToCount(saved);
        }
    }

    /** True while the views behind a pill are being drawn into it, so a pill in them draws no views of its own. */
    private static boolean capturing;
    /** A detached layer can fail while the next post already has a caption. Main thread only. */
    private static final WeakHashMap<View, Long> retryAfter = new WeakHashMap<>();
    private final Matrix toPill = new Matrix();
    private final Rect pillWindow = new Rect();

    /**
     * Fills {@code out} with the matrix from window pixels to the corner of {@code pill}, which is
     * in {@code bar}'s pixels, and {@code pillInWindow} with the pill's place in the window for
     * {@link #viewsBehind}. False when the bar is scaled to nothing.
     */
    static boolean windowToPill(View bar, Rect pill, Matrix out, Rect pillInWindow) {
        toWindow(bar, out);
        RectF box = new RectF(pill);
        out.mapRect(box);
        pillInWindow.set(Math.round(box.left), Math.round(box.top), Math.round(box.right), Math.round(box.bottom));
        if (!out.invert(out)) return false;
        out.postTranslate(-pill.left, -pill.top);
        return true;
    }

    /**
     * Fills {@code out} with the matrix from {@code view}'s own pixels to its window's, after its
     * own and its parents' scale, offsets and scrolling, the way {@link #boundsInWindow} walks.
     */
    static Matrix toWindow(View view, Matrix out) {
        out.reset();
        View at = view;
        while (true) {
            Matrix own = at.getMatrix();
            if (!own.isIdentity()) out.postConcat(own);
            out.postTranslate(at.getLeft(), at.getTop());
            if (!(at.getParent() instanceof View)) break;
            at = (View) at.getParent();
            out.postTranslate(-at.getScrollX(), -at.getScrollY());
        }
        return out;
    }

    /**
     * The views a pill at {@code pillInWindow} sits over, in the order they're drawn: at each
     * level from {@code bar} up to the window's root, the shown siblings drawn before the branch
     * that holds the bar, with no more lift than it, that reach under the pill. The video itself
     * comes from the player's surface, so a SurfaceView or TextureView there is left to the
     * sample. The feed's caption, sound line and the shade TikTok lays over the video's bottom
     * sit in these, and they went under the blurred video in the pill instead of into its blur
     * (#573).
     */
    static List<View> viewsBehind(View bar, Rect pillInWindow) {
        List<View> found = new ArrayList<>();
        View branch = bar;
        while (branch.getParent() instanceof ViewGroup) {
            ViewGroup parent = (ViewGroup) branch.getParent();
            int index = parent.indexOfChild(branch);
            float lift = branch.getZ();
            List<View> level = new ArrayList<>();
            for (int i = 0; i < index; i++) {
                View sibling = parent.getChildAt(i);
                if (sibling.getVisibility() != View.VISIBLE || sibling.getAlpha() <= 0f
                        || sibling.getZ() > lift || sibling.getWidth() == 0 || sibling.getHeight() == 0
                        || sibling instanceof SurfaceView || sibling instanceof TextureView) {
                    continue;
                }
                if (Rect.intersects(boundsInWindow(sibling), pillInWindow)) level.add(sibling);
            }
            // An outer level is drawn before everything inside the branch that holds the bar.
            found.addAll(0, level);
            branch = parent;
        }
        return found;
    }

    /**
     * Draws {@code views} into {@code canvas}, whose origin is the pill's corner, each where it
     * shows in the window ({@code windowToPill} maps the window onto the pill). Each view draws
     * the way its parent has it draw: at its place, scrolled.
     */
    static void drawViews(Canvas canvas, List<View> views, Matrix windowToPill) {
        Matrix at = new Matrix();
        for (View view : views) {
            Long retry = retryAfter.get(view);
            if (retry != null && SystemClock.uptimeMillis() < retry) continue;
            int saved = canvas.save();
            try {
                toWindow(view, at);
                at.postConcat(windowToPill);
                canvas.concat(at);
                canvas.translate(-view.getScrollX(), -view.getScrollY());
                view.draw(canvas);
                if (retry != null) retryAfter.remove(view);
            } catch (RuntimeException failure) {
                retryAfter.put(view, SystemClock.uptimeMillis() + RETRY_MS);
                if (retry == null) Logger.printException(() -> "Skipping a layer behind the glass bar", failure);
            } finally {
                canvas.restoreToCount(saved);
            }
        }
    }

    /** Don't capture another bar recursively while drawing the layers behind this one. */
    static void drawViewsOnce(Canvas canvas, List<View> views, Matrix windowToPill) {
        if (capturing) return;
        capturing = true;
        try {
            drawViews(canvas, views, windowToPill);
        } finally {
            capturing = false;
        }
    }

    /** Lets a test start with the views drawn again after a failure. */
    static void resetCaptureForTests() {
        capturing = false;
        retryAfter.clear();
    }

    /** Starts the loop when it isn't already going. */
    void start(View view) {
        if (running || !on()) return;
        bar = new WeakReference<>(view);
        running = true;
        awaySince = -1;
        view.postOnAnimation(tick);
    }

    /**
     * The comment sheet behind {@code view} is opening. Its background isn't drawn again for that,
     * so the loop starts here, or the photo under it is drawn in.
     */
    void opening(View view) {
        if (!GlassSheets.photosUnder(view).isEmpty()) {
            view.invalidate();
            return;
        }
        if (!on()) return;
        // A loop still going since the last close counts from here, or it would take the sheet for
        // closed while it's on its way up.
        awaySince = -1;
        begin(view);
    }

    /** Starts the loop for a comment sheet found on screen with none going. Cheap on every layout. */
    void resume(View view) {
        if (running || !on() || !inSight(view) || !GlassSheets.photosUnder(view).isEmpty()) return;
        begin(view);
    }

    private void begin(View view) {
        bar = new WeakReference<>(view);
        watch(view);
        start(view);
    }

    /** True when any of {@code view} is inside its window and every parent it's cut to. */
    private boolean inSight(View view) {
        return view.getGlobalVisibleRect(inSight);
    }

    /** Whether a comment sheet has been off the screen long enough to be closed. */
    private boolean parked(View view, long now) {
        if (inSight(view)) {
            awaySince = -1;
            return false;
        }
        if (awaySince < 0) awaySince = now;
        return now - awaySince >= AWAY_MS;
    }

    private void watch(View view) {
        ViewTreeObserver observer = view.getViewTreeObserver();
        if (observer == watched || !observer.isAlive()) return;
        if (watched != null && watched.isAlive()) watched.removeOnWindowFocusChangeListener(focus);
        observer.removeOnWindowFocusChangeListener(focus);
        observer.addOnWindowFocusChangeListener(focus);
        watched = observer;
    }

    private void focused(boolean hasFocus) {
        View view = bar.get();
        if (hasFocus && view != null) start(view);
    }

    private void tick() {
        try {
            step(SystemClock.uptimeMillis());
        } catch (RuntimeException failure) {
            running = false;
            letGo(bar.get());
            Logger.printException(() -> "Could not blur the video behind the bar", failure);
        }
    }

    /** One pass of the loop: stops when the bar is out of sight, else reads when it's time. */
    void step(long now) {
        View view = bar.get();
        if (!goOn(view)) {
            running = false;
            return;
        }
        if (commentSheet() && parked(view, now)) {
            // Closed: nothing stays behind it, and the next video never opens under this one's picture.
            boolean shown = hasFrame;
            running = false;
            release();
            if (shown) view.invalidate();
            return;
        }
        if (awaySince >= 0) {
            view.postDelayed(tick, SAMPLE_MS);
            return;
        }
        if (!copying && now >= retryAt && now - lastRead >= pause()) read(view, now);
        view.postDelayed(tick, untilNextRead(now));
    }

    private long pause() {
        return still >= STILL_SAMPLES ? STILL_MS : SAMPLE_MS;
    }

    /**
     * How long the loop can sleep. It woke on every frame the screen drew, 120 times a second on
     * a fast one, to read 20 times, and 60 times for each read once the picture had stopped
     * (#759). Never past {@link #STILL_MS}, so it still ends soon after the bar goes.
     */
    private long untilNextRead(long now) {
        long due = Math.max(lastRead + pause(), retryAt);
        return Math.max(SOONEST_MS, Math.min(STILL_MS, due - now));
    }

    private boolean goOn(View view) {
        return view != null && on() && view.isShown() && view.hasWindowFocus()
                && view.getBackground() != null && view.getBackground() == ownerDrawable.get();
    }

    private void read(View view, long now) {
        lastRead = now;
        if (source != null && !source.current()) {
            // TikTok can bind the next post to the same caption view.
            if (forBar) retryAfter.clear();
            // Another video now: its picture, not the last one's, or none until it's read.
            source = null;
            letGo(view);
            still = 0;
        }
        if (source == null || now - lastFind >= FIND_MS) {
            Source found = finder.find(view);
            // The same video found again keeps the bitmap it's read into.
            if (found == null || !found.equals(source)) source = found;
            lastFind = now;
        }
        Source video = source;
        android.graphics.drawable.Drawable background = view.getBackground();
        Rect pill = background instanceof android.graphics.drawable.InsetDrawable
                ? ((android.graphics.drawable.InsetDrawable) background).getDrawable().getBounds()
                : background.getBounds();
        if (video == null || pill.isEmpty()) {
            // Ordinary views can scroll without invalidating the bar or the banner.
            if ((forBar || banner) && drawn != null) view.invalidate();
            note("none", "no video found behind the bar");
            letGo(view);
            return;
        }
        view.getLocationInWindow(spot);
        pillInWindow.set(spot[0] + pill.left, spot[1] + pill.top, spot[0] + pill.right, spot[1] + pill.bottom);
        Rect from = sourceRect(pillInWindow, video.bounds(), video.bufferWidth(), video.bufferHeight(),
                commentSheet());
        if (from == null) {
            note("off", "the pill " + pillInWindow + " isn't over the video " + video.bounds());
            letGo(view);
            return;
        }
        int[] size = sampleSize(pill.width(), pill.height());
        if (sample == null || sample.getWidth() != size[0] || sample.getHeight() != size[1]) {
            if (sample != null) sample.recycle();
            sample = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
            pixels = new int[size[0] * size[1]];
            before = new int[size[0] * size[1]];
            hasFrame = false;
        }
        copying = true;
        reads++;
        try {
            video.read(from, sample, copied -> finished(view, copied));
        } catch (RuntimeException refused) {
            // PixelCopy turns down a surface that's already gone, a swipe at the same moment.
            copying = false;
            failed(view, now);
        }
    }

    private void finished(View view, boolean copied) {
        copying = false;
        if (source == null || bar.get() != view) return;
        if (!copied) {
            failed(view, lastRead);
            return;
        }
        failures = 0;
        note("reading", "reading the video behind the bar");
        sample.getPixels(pixels, 0, sample.getWidth(), 0, 0, sample.getWidth(), sample.getHeight());
        still = Arrays.equals(pixels, before) ? still + 1 : 0;
        System.arraycopy(pixels, 0, before, 0, pixels.length);
        hasFrame = true;
        view.invalidate();
    }

    private void failed(View view, long now) {
        source = null;
        if (++failures >= MAX_FAILURES) {
            // Nothing readable behind the pill: the plain glass shows until the next try.
            note("failed", "the video behind the bar can't be read, plain glass for now");
            failures = 0;
            letGo(view);
            retryAt = now + RETRY_MS;
        }
    }

    /**
     * Drops the picture and redraws the bar, so the pill shows the plain glass now. The bar is
     * only redrawn when a read lands, and it sits still while the feed scrolls under it, so a
     * pill dragged off the video kept the last blurred frame in it until the next video played
     * (#408).
     */
    private void letGo(View view) {
        if (!hasFrame) return;
        hasFrame = false;
        if (view != null) view.invalidate();
    }

    private void note(String now, String line) {
        if (now.equals(state)) return;
        state = now;
        Logger.printDebug(() -> "Glass blur: " + line);
    }

    /**
     * The video behind the bar: the player's layer under the SurfaceView it draws into, else the
     * SurfaceView, else a TextureView with a picture in it. The SurfaceViews go first, so the
     * ordinary feed video reads the way it always has.
     */
    @android.annotation.TargetApi(26)
    static Source findSource(View bar) {
        List<View> videos = PictureInPicture.videoViews(bar.getRootView());
        for (View video : videos) {
            if (!(video instanceof SurfaceView)) continue;
            SurfaceView surface = (SurfaceView) video;
            Rect bounds = boundsInWindow(video);
            PlayerLayers.Layer layer = PlayerLayers.under(surface);
            if (layer != null) {
                return new LayerSource(surface, layer.surface, bounds, layer.width, layer.height);
            }
            Rect frame = surface.getHolder().getSurfaceFrame();
            if (frame != null && !frame.isEmpty()) {
                return new ViewSource(surface, bounds, frame.width(), frame.height());
            }
        }
        for (View video : videos) {
            if (!(video instanceof TextureView) || !((TextureView) video).isAvailable()) continue;
            Rect bounds = boundsInWindow(video);
            if (!bounds.isEmpty()) return new TextureSource((TextureView) video, bounds);
        }
        return null;
    }

    /** Whether {@code view} is shown and still draws where it did at {@code bounds}. */
    private static boolean stillAt(View view, Rect bounds) {
        return view.isShown() && boundsInWindow(view).equals(bounds);
    }

    /** The whole-frame copy a TextureView is read into: its drawn size cut by {@link #SAMPLE_DIVISOR}, at least a pixel. */
    static int[] frameSize(Rect bounds) {
        return sampleSize(bounds.width(), bounds.height());
    }

    /** Whole-frame copies made since the process started, for the tests. */
    static int framesMade;

    /** The bitmap a source copies the whole video into, made on its first read and kept with it. */
    private static Bitmap newFrame(int[] size) {
        framesMade++;
        return Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
    }

    private static final Paint STRIP_PAINT = new Paint(Paint.FILTER_BITMAP_FLAG);

    /** Draws the part {@code from} of {@code frame} over all of {@code into}, smoothed. */
    static void copyStrip(Bitmap frame, Rect from, Bitmap into) {
        into.eraseColor(0);
        new Canvas(into).drawBitmap(frame, from, new Rect(0, 0, into.getWidth(), into.getHeight()), STRIP_PAINT);
    }

    private static Handler mainHandler() {
        return new Handler(Looper.getMainLooper());
    }

    /**
     * The player's own layer. Its Surface is copied whole into a small frame of the layer's shape
     * and the pill's strip cut from that, because the buffer behind it needn't be the size the
     * player gave the layer: on 47.9.2 the S22's feed layer is placed at 1080x1920 and fed 720x1280
     * frames, so a strip asked for at the placed size lay outside the buffer and every read failed
     * (#259).
     */
    @android.annotation.TargetApi(26)
    private static final class LayerSource implements Source {
        private final SurfaceView view;
        private final Surface surface;
        private final Rect bounds;
        private final int[] size;
        private Bitmap frame;

        LayerSource(SurfaceView view, Surface surface, Rect bounds, int width, int height) {
            this.view = view;
            this.surface = surface;
            this.bounds = bounds;
            size = sampleSize(width, height);
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof LayerSource)) return false;
            LayerSource that = (LayerSource) other;
            return view == that.view && surface == that.surface && bounds.equals(that.bounds)
                    && Arrays.equals(size, that.size);
        }

        @Override public int hashCode() {
            return bounds.hashCode();
        }

        @Override public Rect bounds() {
            return bounds;
        }

        @Override public int bufferWidth() {
            return size[0];
        }

        @Override public int bufferHeight() {
            return size[1];
        }

        @Override public boolean current() {
            if (!surface.isValid() || !stillAt(view, bounds)) return false;
            PlayerLayers.Layer layer = PlayerLayers.under(view);
            return layer != null && layer.surface == surface;
        }

        @Override public void read(Rect from, Bitmap into, Done done) {
            if (frame == null) frame = newFrame(size);
            PixelCopy.request(surface, frame, result -> {
                boolean copied = result == PixelCopy.SUCCESS;
                if (copied) copyStrip(frame, from, into);
                done.done(copied);
            }, mainHandler());
        }
    }

    @android.annotation.TargetApi(26)
    private static final class ViewSource implements Source {
        private final SurfaceView view;
        private final Rect bounds;
        private final int width;
        private final int height;

        ViewSource(SurfaceView view, Rect bounds, int width, int height) {
            this.view = view;
            this.bounds = bounds;
            this.width = width;
            this.height = height;
        }

        @Override public Rect bounds() {
            return bounds;
        }

        @Override public int bufferWidth() {
            return width;
        }

        @Override public int bufferHeight() {
            return height;
        }

        @Override public boolean current() {
            return view.getHolder().getSurface().isValid() && stillAt(view, bounds);
        }

        @Override public void read(Rect from, Bitmap into, Done done) {
            PixelCopy.request(view, from, into, result -> done.done(result == PixelCopy.SUCCESS), mainHandler());
        }
    }

    /**
     * A TextureView player: a LIVE preview in For You, and every feed video while Play SDR instead
     * of HDR has TikTok draw its videos in the window (#575). The whole picture is copied, small,
     * into one kept bitmap, and the pill's strip is cut from that. The buffer this source reports
     * is that small copy, so the strip maps straight onto it.
     *
     * <p>The copy is PixelCopy's, from a Surface on the view's SurfaceTexture: PixelCopy reads the
     * frame the player last queued there on the render thread and answers later, as it does for a
     * SurfaceView. TextureView's own getBitmap makes the main thread wait for the render thread
     * to copy the frame, and at 20 reads a second that doubled the slow frames on the feed with
     * both switches on (#698). A phone whose PixelCopy can't read a SurfaceTexture falls back to
     * getBitmap for the rest of the run.
     */
    @android.annotation.TargetApi(26)
    private static final class TextureSource implements Source {
        private final TextureView view;
        private final Rect bounds;
        private final int[] size;
        private Bitmap frame;

        /** Set once PixelCopy has failed that many times on a TextureView whose getBitmap then worked. */
        static boolean copyRefused;
        private static int refusals;
        /** The Surface kept on the last TextureView's SurfaceTexture, so a source found again reuses it. */
        private static android.graphics.SurfaceTexture surfaceOf;
        private static Surface surface;

        TextureSource(TextureView view, Rect bounds) {
            this.view = view;
            this.bounds = bounds;
            size = frameSize(bounds);
        }

        @Override public boolean equals(Object other) {
            return other instanceof TextureSource && view == ((TextureSource) other).view
                    && bounds.equals(((TextureSource) other).bounds);
        }

        @Override public int hashCode() {
            return bounds.hashCode();
        }

        /** A Surface on the view's SurfaceTexture, made once per texture, or null when it has none. */
        private static Surface surfaceFor(TextureView view) {
            android.graphics.SurfaceTexture texture = view.getSurfaceTexture();
            if (texture == null) return null;
            if (texture != surfaceOf || surface == null || !surface.isValid()) {
                if (surface != null) surface.release();
                surface = new Surface(texture);
                surfaceOf = texture;
            }
            return surface;
        }

        @Override public Rect bounds() {
            return bounds;
        }

        @Override public int bufferWidth() {
            return size[0];
        }

        @Override public int bufferHeight() {
            return size[1];
        }

        @Override public boolean current() {
            return view.isAvailable() && stillAt(view, bounds);
        }

        @Override public void read(Rect from, Bitmap into, Done done) {
            if (!view.isAvailable()) {
                done.done(false);
                return;
            }
            if (frame == null) frame = newFrame(size);
            if (copyRefused || !textureCopy.request(view, frame, result -> {
                if (result == PixelCopy.SUCCESS) {
                    refusals = 0;
                    copyStrip(frame, from, into);
                    done.done(true);
                } else if (view.isAvailable() && view.getBitmap(frame) != null) {
                    // getBitmap read what PixelCopy wouldn't. A player that hadn't queued a frame
                    // yet fails once; a phone whose PixelCopy can't read a texture fails every time.
                    if (++refusals >= MAX_REFUSALS) {
                        copyRefused = true;
                        Logger.printInfo(() -> "Glass blur reads the TextureView on the main thread: PixelCopy answered " + result);
                    }
                    copyStrip(frame, from, into);
                    done.done(true);
                } else {
                    done.done(false);
                }
            })) readNow(from, into, done);
        }

        /** PixelCopy's read of the frame the player last queued on the view's SurfaceTexture. */
        static boolean pixelCopy(TextureView view, Bitmap frame, Copied copied) {
            Surface target = surfaceFor(view);
            if (target == null) return false;
            PixelCopy.request(target, frame, copied::copied, mainHandler());
            return true;
        }

        private void readNow(Rect from, Bitmap into, Done done) {
            if (view.getBitmap(frame) == null) {
                done.done(false);
                return;
            }
            copyStrip(frame, from, into);
            done.done(true);
        }
    }

    /** The blurred strip: the sample, stretched over the pill in a render node whose blur effect does the rest. */
    @android.annotation.TargetApi(31)
    private static final class Painter {
        private final RenderNode node = new RenderNode("glass-video-blur");
        /**
         * TikTok's views behind the pill, in a layer of their own: the feed's SurfaceView clears
         * its own area when drawn, and in the strip's node that would wipe the video under them.
         */
        private final RenderNode views = new RenderNode("glass-views-behind");
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Path clip = new Path();
        private final RectF box = new RectF();
        private final GlassRefraction refraction = new GlassRefraction();
        private float effect = -1f;
        private boolean bent;
        private int bentWidth, bentHeight;
        private float bentRadius;

        /** {@code behind}, when not null, are the views over the video under the pill, blurred with it (#573). */
        void draw(Canvas canvas, Bitmap sample, Rect pill, float radius, float blur, boolean bend, float density,
                List<View> behind, Matrix windowToPill) {
            int width = pill.width(), height = pill.height();
            node.setPosition(0, 0, width, height);
            RecordingCanvas recording = node.beginRecording(width, height);
            try {
                box.set(0, 0, width, height);
                if (sample != null) recording.drawBitmap(sample, null, box, paint);
                if (behind != null && !behind.isEmpty()) {
                    views.setPosition(0, 0, width, height);
                    views.setUseCompositingLayer(true, null);
                    RecordingCanvas inner = views.beginRecording(width, height);
                    try {
                        drawViewsOnce(inner, behind, windowToPill);
                    } finally {
                        views.endRecording();
                    }
                    recording.drawRenderNode(views);
                }
            } finally {
                node.endRecording();
            }
            bend = bend && !refraction.broken();
            if (blur != effect || bend != bent
                    || (bend && (width != bentWidth || height != bentHeight || radius != bentRadius))) {
                RenderEffect blurred = RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP);
                node.setRenderEffect(bend ? refraction.over(blurred, width, height, radius, density) : blurred);
                effect = blur;
                bent = bend && !refraction.broken();
                bentWidth = width;
                bentHeight = height;
                bentRadius = radius;
            }
            box.set(pill);
            clip.rewind();
            clip.addRoundRect(box, radius, radius, Path.Direction.CW);
            int saved = canvas.save();
            canvas.clipPath(clip);
            canvas.translate(pill.left, pill.top);
            canvas.drawRenderNode(node);
            canvas.restoreToCount(saved);
        }
    }
}
