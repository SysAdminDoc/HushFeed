/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.shared.diagnostics;

import android.app.Activity;
import android.content.Context;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.view.FrameMetrics;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.Window;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import app.morphe.extension.shared.GlobalLayoutHook;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.settings.preference.LogBufferManager;

/**
 * How long the main screen's frames took while a feed capture ran, for the capture file and the
 * exported report.
 *
 * <p>A stutter report reads the same from a slow phone as from a Hushfeed listener that runs on
 * every frame, and the report had hook status, exits and routes but no frame data. A capture
 * now listens to the main activity's window through Android's frame metrics (Android 7 and
 * newer) on a thread of its own, counts the frames and how many ran past one frame at 120 Hz and
 * one, two and six frames at 60 Hz, and lists the layout and pre-draw listeners of Hushfeed's own
 * that sit on that window. The layout listeners installed through
 * {@link app.morphe.extension.shared.GlobalLayoutHook} are also timed per feature, so a report can
 * tell Hushfeed's share of the frame time from TikTok's. What the capture cost the phone goes
 * beside it: TikTok's processor time over it, and the phone's heat level and battery current at
 * its start and end. Nothing listens or times outside a capture, and nothing leaves the phone but
 * the report the user saves.
 */
public final class FramePacing implements LogBufferManager.ReportSection {
    static final String TITLE = "FRAMES";
    /** The lines a frame is held to, in nanoseconds: 8.3 ms (120 Hz), 16.7 ms, 33 ms and 100 ms. */
    static final long OVER_HALF = 8_300_000L, OVER_ONE = 16_700_000L, OVER_TWO = 33_000_000L,
            OVER_SIX = 100_000_000L;
    /** A single layout callback past this is counted on its own line. */
    static final long SLOW_CALLBACK = 4_000_000L;
    /** Listener names listed per kind; a window rarely holds more of Hushfeed's. */
    static final int MAX_NAMES = 40;
    /** Features listed in the timing line, the costliest first. */
    static final int MAX_TIMED = 12;
    private static final String OWN_PREFIX = "app.morphe.extension.";
    private static final FramePacing INSTANCE = new FramePacing();

    /** Frame counts. Written on the frame thread, read on any. */
    static final class Stats {
        private long frames;
        private long totalNs;
        private long overHalf;
        private long overOne;
        private long overTwo;
        private long overSix;
        private long unreported;
        /** Frames that came with their stage times, and those times summed. */
        private long staged;
        private long mainNs, drawNs, renderNs, gpuNs;
        private boolean gpuKnown;
        /** Frames held to their own deadline (Android 12 and up), and the ones past it. */
        private long withDeadline, overDeadline, firstDraws;

        /**
         * One frame's stages: main thread (input, animation, layout), recording the draw, the
         * render thread's sync, commands and swap, and the GPU, -1 below Android 12, against
         * the frame's own {@code deadlineNs}, also -1 there. A window's first frame does extra
         * work and has no deadline to keep, so it isn't held to one.
         */
        synchronized void stages(long totalNs, long main, long draw, long render, long gpu, long deadlineNs,
                boolean firstDraw) {
            staged++;
            mainNs += Math.max(0, main);
            drawNs += Math.max(0, draw);
            renderNs += Math.max(0, render);
            if (gpu >= 0) {
                gpuNs += gpu;
                gpuKnown = true;
            }
            if (deadlineNs <= 0) return;
            if (firstDraw) {
                firstDraws++;
                return;
            }
            withDeadline++;
            if (totalNs >= deadlineNs) overDeadline++;
        }

        synchronized void add(long frameNs) {
            frames++;
            totalNs += frameNs;
            if (frameNs > OVER_HALF) overHalf++;
            if (frameNs > OVER_ONE) overOne++;
            if (frameNs > OVER_TWO) overTwo++;
            if (frameNs > OVER_SIX) overSix++;
        }

        synchronized long totalNs() {
            return totalNs;
        }

        /** Frames Android drew but couldn't hand over in time, so their length isn't known. */
        synchronized void missed(int count) {
            if (count > 0) unreported += count;
        }

        synchronized List<String> lines(long seconds, boolean running) {
            List<String> lines = new ArrayList<>();
            lines.add("frames: " + frames + " in " + seconds + " s" + (running ? ", capture running" : ""));
            lines.add("frames_over_8.3ms: " + share(overHalf, frames));
            lines.add("frames_over_16.7ms: " + share(overOne, frames));
            lines.add("frames_over_33ms: " + share(overTwo, frames));
            lines.add("frames_over_100ms: " + share(overSix, frames));
            if (unreported > 0) lines.add("frames_not_reported: " + unreported);
            if (withDeadline > 0 || firstDraws > 0) {
                lines.add("frames_over_their_deadline: " + share(overDeadline, withDeadline)
                        + (firstDraws > 0 ? ", first draws left out: " + firstDraws : ""));
            }
            if (staged > 0) {
                // Side by side and never one named the cause: the stages overlap, the render
                // thread working on one frame while the main thread starts the next.
                lines.add("frame_stage_avg_ms: main thread " + ms(mainNs / staged) + ", draw " + ms(drawNs / staged)
                        + ", render thread " + ms(renderNs / staged)
                        + (gpuKnown ? ", gpu " + ms(gpuNs / staged) : "")
                        + " (stages overlap)");
            }
            return lines;
        }
    }

    /** A count and its share of all frames, to a tenth of a percent: "12 (3.4%)". */
    static String share(long count, long of) {
        if (of <= 0) return count + " (-)";
        return count + " (" + String.format(Locale.US, "%.1f", count * 100.0 / of) + "%)";
    }

    private static String ms(long ns) {
        return String.format(Locale.US, "%.1f", ns / 1_000_000.0);
    }

    /** Time in Hushfeed's timed layout and pre-draw callbacks, per feature. Written on the main thread, read on any. */
    static final class Times {
        /** Per callback class: calls, total ns, longest ns, calls past {@link #SLOW_CALLBACK}. */
        private final Map<String, long[]> byClass = new HashMap<>();

        synchronized void add(String owner, long ns) {
            long[] row = byClass.get(owner);
            if (row == null) {
                row = new long[4];
                byClass.put(owner, row);
            }
            row[0]++;
            row[1] += ns;
            if (ns > row[2]) row[2] = ns;
            if (ns > SLOW_CALLBACK) row[3]++;
        }

        /** The total line, against the frame time when frames were counted, and one line per feature. */
        synchronized List<String> lines(long frameNs) {
            Map<String, long[]> byFeature = new HashMap<>();
            long total = 0;
            for (Map.Entry<String, long[]> entry : byClass.entrySet()) {
                String name = shortName(entry.getKey());
                if (name == null) name = entry.getKey();
                long[] row = entry.getValue();
                long[] feature = byFeature.get(name);
                if (feature == null) {
                    feature = new long[4];
                    byFeature.put(name, feature);
                }
                feature[0] += row[0];
                feature[1] += row[1];
                feature[2] = Math.max(feature[2], row[2]);
                feature[3] += row[3];
                total += row[1];
            }
            List<String> lines = new ArrayList<>();
            lines.add("hushfeed_layout_time_ms: " + ms(total)
                    + (frameNs > 0 ? " of " + ms(frameNs) + " ms frame time" : ""));
            if (byFeature.isEmpty()) {
                lines.add("hushfeed_layout_time: none ran");
                return lines;
            }
            List<Map.Entry<String, long[]>> sorted = new ArrayList<>(byFeature.entrySet());
            Collections.sort(sorted, (a, b) -> Long.compare(b.getValue()[1], a.getValue()[1]));
            List<String> parts = new ArrayList<>();
            for (Map.Entry<String, long[]> entry : sorted) {
                if (parts.size() == MAX_TIMED) {
                    parts.add("and " + (sorted.size() - MAX_TIMED) + " more");
                    break;
                }
                long[] row = entry.getValue();
                parts.add(entry.getKey() + " " + row[0] + " calls " + ms(row[1]) + " ms, longest " + ms(row[2])
                        + " ms" + (row[3] > 0 ? ", " + row[3] + " over 4 ms" : ""));
            }
            lines.add("hushfeed_layout_time: " + String.join("; ", parts));
            return lines;
        }
    }

    /** The running capture's timing, or null outside one; read on every timed layout. */
    @Nullable private static volatile Times timing;

    /** Whether layout callbacks are being timed: only while a capture runs. Any thread. */
    public static boolean timing() {
        return timing != null;
    }

    /**
     * One timed callback's time: a layout callback from
     * {@link app.morphe.extension.shared.GlobalLayoutHook}, or a {@link TimedPreDraw}.
     */
    public static void timed(String owner, long ns) {
        Times times = timing;
        if (times != null && owner != null) times.add(owner, ns);
    }

    /**
     * A pre-draw listener of Hushfeed's own, timed while a capture runs. It runs before every
     * frame rather than on a layout pass, so its time is reported apart, as its feature's name
     * with ".preDraw" after it (#859).
     */
    public static final class TimedPreDraw implements ViewTreeObserver.OnPreDrawListener {
        private final ViewTreeObserver.OnPreDrawListener listener;
        private final String owner;
        private final String timedAs;

        public TimedPreDraw(ViewTreeObserver.OnPreDrawListener listener) {
            this.listener = listener;
            owner = listener.getClass().getName();
            String name = shortName(owner);
            timedAs = (name == null ? owner : name) + ".preDraw";
        }

        /** The class that made the listener, which the listener list names. */
        public String owner() {
            return owner;
        }

        @Override
        public boolean onPreDraw() {
            if (!timing()) return listener.onPreDraw();
            long started = System.nanoTime();
            try {
                return listener.onPreDraw();
            } finally {
                timed(timedAs, System.nanoTime() - started);
            }
        }
    }

    /**
     * What the phone says about its own load at one moment. A reading Android can't give is left
     * out of the report rather than shown as a zero.
     */
    static final class Load {
        static final int UNKNOWN = Integer.MIN_VALUE;
        final long atMs;
        /** TikTok's processor time since it started, all threads. */
        final long processorMs;
        /** Android's heat level, 0 for none to 6 for shutting down, from Android 10 on. */
        final int heat;
        /** Current into the battery, or out of it below zero, as the phone's gauge reports it. */
        final int current;

        Load(long atMs, long processorMs, int heat, int current) {
            this.atMs = atMs;
            this.processorMs = processorMs;
            this.heat = heat;
            this.current = current;
        }

        static Load read(Context context) {
            int heat = UNKNOWN, current = UNKNOWN;
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
                    if (power != null) heat = power.getCurrentThermalStatus();
                }
                BatteryManager battery = (BatteryManager) context.getSystemService(Context.BATTERY_SERVICE);
                // 0 is what a phone without the gauge answers below Android 9.
                int now = battery == null ? 0
                        : battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
                if (now != 0) current = now;
            } catch (RuntimeException unanswered) {
                Logger.printInfo(() -> "Frame pacing: the phone's load couldn't be read", unanswered);
            }
            return new Load(SystemClock.elapsedRealtime(), Process.getElapsedCpuTime(), heat, current);
        }

        /** From {@code start} to {@code end}, one line per reading both of them have. */
        static List<String> lines(Load start, Load end) {
            List<String> lines = new ArrayList<>();
            long took = end.atMs - start.atMs, busy = end.processorMs - start.processorMs;
            if (took > 0 && busy > 0) {
                lines.add("processor_time_ms: " + busy + " in " + took + " ms, "
                        + Math.round(busy * 100.0 / took) + "% of one core");
            }
            if (start.heat >= 0 && end.heat >= 0) {
                lines.add("heat_level: " + start.heat + " at the start, " + end.heat
                        + " at the end (0 none, 6 shutting down)");
            }
            if (start.current != UNKNOWN && end.current != UNKNOWN) {
                lines.add("battery_current: " + start.current + " at the start, " + end.current
                        + " at the end (microamps on most phones, below 0 draining)");
            }
            return lines;
        }
    }

    /** One capture's listening. */
    private static final class Session {
        final Stats stats = new Stats();
        final Times times = new Times();
        /** The main screen's refresh rate when the capture started, or 0 when unknown. */
        float refreshHz;
        final long startedAt = SystemClock.elapsedRealtime();
        /** The phone's load when the capture started, or null when there was no main screen. */
        @Nullable Load load;
        @Nullable Activity activity;
        @Nullable HandlerThread thread;
        @Nullable Object listener;
        /** Why there are no frames, or null when the window is being listened to. */
        @Nullable String without;
        List<String> layoutListeners = Collections.emptyList();
        List<String> preDrawListeners = Collections.emptyList();
        boolean listenersRead;
    }

    @Nullable private static Session running;
    /** The last capture's lines once it stopped, for a report saved after it. */
    private static List<String> last = Collections.emptyList();

    private FramePacing() {
    }

    /** Starts listening to the main activity's window. Main thread. A running capture is ended first. */
    public static synchronized void start(@Nullable Activity activity) {
        LogBufferManager.registerReportSection(INSTANCE);
        if (running != null) stop();
        Session session = new Session();
        running = session;
        if (Build.VERSION.SDK_INT < 24) {
            session.without = "not available below Android 7 (API 24)";
            return;
        }
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            session.without = "none, the main screen wasn't open when the capture started";
            return;
        }
        session.activity = activity;
        session.refreshHz = refreshHz(activity);
        session.load = Load.read(activity);
        try {
            Frames.listen(session, activity.getWindow());
            timing = session.times;
        } catch (RuntimeException refused) {
            // Android refuses a window drawn without hardware acceleration.
            quit(session);
            session.without = "none, Android didn't report frames for the main screen ("
                    + refused.getClass().getSimpleName() + ")";
            Logger.printInfo(() -> "Frame pacing: no frame metrics for the main screen", refused);
        }
    }

    /** Stops listening and keeps what was counted. Main thread. Returns the lines, empty when nothing ran. */
    public static synchronized List<String> stop() {
        Session session = running;
        if (session == null) return last;
        timing = null;
        readListeners(session);
        if (session.listener != null && Build.VERSION.SDK_INT >= 24 && session.activity != null) {
            Frames.stop(session, session.activity.getWindow());
        }
        quit(session);
        last = linesOf(session, false);
        session.activity = null;
        running = null;
        return last;
    }

    /** Whether a frame listener is on the main window now. Only while a capture runs. */
    public static synchronized boolean isListening() {
        return running != null && running.listener != null;
    }

    /** The running capture's lines so far, else the last one's, else none. */
    public static synchronized List<String> current() {
        Session session = running;
        if (session == null) return last;
        return linesOf(session, true);
    }

    @Override
    public String title() {
        return TITLE;
    }

    @Override
    public List<String> lines() {
        return current();
    }

    private static List<String> linesOf(Session session, boolean live) {
        if (session.without != null) return Collections.singletonList("frames: " + session.without);
        if (live) readListeners(session);
        long seconds = Math.max(0, (SystemClock.elapsedRealtime() - session.startedAt) / 1000L);
        List<String> lines = session.stats.lines(seconds, live);
        if (session.refreshHz > 0) {
            lines.add("display_refresh_hz: " + Math.round(session.refreshHz));
        }
        if (session.load != null && session.activity != null) {
            lines.addAll(Load.lines(session.load, Load.read(session.activity)));
        }
        lines.addAll(session.times.lines(session.stats.totalNs()));
        lines.add("hushfeed_layout_listeners: " + names(session.layoutListeners, session.listenersRead));
        lines.add("hushfeed_predraw_listeners: " + names(session.preDrawListeners, session.listenersRead));
        return lines;
    }

    /** The refresh rate of the screen the activity is on, or 0 when Android won't say. */
    @SuppressWarnings("deprecation")
    private static float refreshHz(Activity activity) {
        try {
            return activity.getWindowManager().getDefaultDisplay().getRefreshRate();
        } catch (RuntimeException unknown) {
            return 0f;
        }
    }

    private static String names(List<String> names, boolean read) {
        if (!read) return "not readable on this phone";
        return names.isEmpty() ? "none" : String.join(", ", names);
    }

    /** Which of Hushfeed's listeners are on the main window's tree now. Main thread. */
    private static void readListeners(Session session) {
        Activity activity = session.activity;
        if (activity == null) return;
        try {
            View decor = activity.getWindow().peekDecorView();
            if (decor == null) return;
            ViewTreeObserver observer = decor.getViewTreeObserver();
            List<String> layout = ownListeners(observer, "mOnGlobalLayoutListeners");
            List<String> preDraw = ownListeners(observer, "mOnPreDrawListeners");
            if (layout == null || preDraw == null) return;
            session.layoutListeners = layout;
            session.preDrawListeners = preDraw;
            session.listenersRead = true;
        } catch (RuntimeException unreadable) {
            Logger.printInfo(() -> "Frame pacing: could not read the window's listeners", unreadable);
        }
    }

    /**
     * Hushfeed's listeners in one of the tree observer's lists, by class and how many, or null
     * when Android won't let the list be read. The list is a private copy-on-write wrapper whose
     * items sit in its {@code mData}.
     */
    @Nullable
    static List<String> ownListeners(ViewTreeObserver observer, String field) {
        Object wrapper;
        try {
            Field held = ViewTreeObserver.class.getDeclaredField(field);
            held.setAccessible(true);
            wrapper = held.get(observer);
            if (wrapper == null) return Collections.emptyList();
            Field data = wrapper.getClass().getDeclaredField("mData");
            data.setAccessible(true);
            Object items = data.get(wrapper);
            if (!(items instanceof List)) return null;
            return ownNames(new ArrayList<>((List<?>) items));
        } catch (ReflectiveOperationException | RuntimeException unreadable) {
            return null;
        }
    }

    /** Hushfeed's own listeners among these, each as its outer class with a count, sorted. */
    static List<String> ownNames(List<?> listeners) {
        Map<String, Integer> counts = new TreeMap<>();
        for (Object listener : listeners) {
            if (listener == null) continue;
            // A shared layout hook or a timed pre-draw listener is named after the feature that
            // made it, not the wrapper.
            String name = shortName(listener instanceof GlobalLayoutHook.Listener
                    ? ((GlobalLayoutHook.Listener) listener).owner()
                    : listener instanceof TimedPreDraw
                    ? ((TimedPreDraw) listener).owner() : listener.getClass().getName());
            if (name == null) continue;
            Integer count = counts.get(name);
            counts.put(name, count == null ? 1 : count + 1);
        }
        List<String> names = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (names.size() == MAX_NAMES) {
                names.add("and " + (counts.size() - MAX_NAMES) + " more");
                break;
            }
            names.add(entry.getValue() == 1 ? entry.getKey() : entry.getKey() + " x" + entry.getValue());
        }
        return names;
    }

    /**
     * A class of Hushfeed's own as the report names it, "feed.VideoOverlayHider", or null for
     * anyone else's. A lambda or an anonymous class is named after the class that made it.
     */
    @Nullable
    static String shortName(String className) {
        if (className == null || !className.startsWith(OWN_PREFIX)) return null;
        String name = className.substring(OWN_PREFIX.length());
        if (name.startsWith("tiktok.")) name = name.substring("tiktok.".length());
        int nested = name.indexOf('$');
        if (nested > 0) name = name.substring(0, nested);
        return name;
    }

    /** The calls that need Android 7, kept apart so nothing older loads them. */
    @RequiresApi(24)
    private static final class Frames {
        private Frames() {
        }

        static void listen(Session session, Window window) {
            HandlerThread thread = new HandlerThread("Hushfeed frames");
            thread.start();
            session.thread = thread;
            Stats stats = session.stats;
            Window.OnFrameMetricsAvailableListener listener = (where, metrics, dropped) -> {
                stats.missed(dropped);
                long total = metrics.getMetric(FrameMetrics.TOTAL_DURATION);
                stats.add(total);
                stats.stages(total,
                        metrics.getMetric(FrameMetrics.INPUT_HANDLING_DURATION)
                                + metrics.getMetric(FrameMetrics.ANIMATION_DURATION)
                                + metrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION),
                        metrics.getMetric(FrameMetrics.DRAW_DURATION),
                        metrics.getMetric(FrameMetrics.SYNC_DURATION)
                                + metrics.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION)
                                + metrics.getMetric(FrameMetrics.SWAP_BUFFERS_DURATION),
                        Build.VERSION.SDK_INT >= 31 ? metrics.getMetric(FrameMetrics.GPU_DURATION) : -1L,
                        Build.VERSION.SDK_INT >= 31 ? metrics.getMetric(FrameMetrics.DEADLINE) : -1L,
                        metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L);
            };
            window.addOnFrameMetricsAvailableListener(listener, new Handler(thread.getLooper()));
            session.listener = listener;
        }

        static void stop(Session session, Window window) {
            Object listener = session.listener;
            session.listener = null;
            if (!(listener instanceof Window.OnFrameMetricsAvailableListener)) return;
            try {
                window.removeOnFrameMetricsAvailableListener((Window.OnFrameMetricsAvailableListener) listener);
            } catch (RuntimeException gone) {
                // The window went with its activity, and the listener with it.
            }
        }
    }

    /** Ends the frame thread, which holds nothing once the listener is off. */
    private static void quit(Session session) {
        HandlerThread thread = session.thread;
        session.thread = null;
        if (thread != null) thread.quitSafely();
    }

    static synchronized void resetForTests() {
        if (running != null) stop();
        timing = null;
        last = Collections.emptyList();
    }
}
