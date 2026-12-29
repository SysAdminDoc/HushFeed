/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.shared.diagnostics;

import android.app.Activity;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.settings.preference.LogBufferManager;

/**
 * How long the main screen's frames took while a feed capture ran, for the capture file and the
 * exported report.
 *
 * <p>A stutter report reads the same from a slow phone as from a Hushfeed listener that runs on
 * every frame, and the report had hook status, exits and routes but no frame data. A capture
 * now listens to the main activity's window through Android's frame metrics (Android 7 and
 * newer) on a thread of its own, counts the frames and how many ran past one, two and six
 * frames' worth of time at 60 Hz, and lists the layout and pre-draw listeners of Hushfeed's own
 * that sit on that window. Nothing listens outside a capture.
 */
public final class FramePacing implements LogBufferManager.ReportSection {
    static final String TITLE = "FRAMES";
    /** The three lines a frame is held to, in nanoseconds: 16.7 ms, 33 ms and 100 ms. */
    static final long OVER_ONE = 16_700_000L, OVER_TWO = 33_000_000L, OVER_SIX = 100_000_000L;
    /** Listener names listed per kind; a window rarely holds more of Hushfeed's. */
    static final int MAX_NAMES = 40;
    private static final String OWN_PREFIX = "app.morphe.extension.";
    private static final FramePacing INSTANCE = new FramePacing();

    /** Frame counts. Written on the frame thread, read on any. */
    static final class Stats {
        private long frames;
        private long overOne;
        private long overTwo;
        private long overSix;
        private long unreported;

        synchronized void add(long totalNs) {
            frames++;
            if (totalNs > OVER_ONE) overOne++;
            if (totalNs > OVER_TWO) overTwo++;
            if (totalNs > OVER_SIX) overSix++;
        }

        /** Frames Android drew but couldn't hand over in time, so their length isn't known. */
        synchronized void missed(int count) {
            if (count > 0) unreported += count;
        }

        synchronized List<String> lines(long seconds, boolean running) {
            List<String> lines = new ArrayList<>();
            lines.add("frames: " + frames + " in " + seconds + " s" + (running ? ", capture running" : ""));
            lines.add("frames_over_16.7ms: " + share(overOne, frames));
            lines.add("frames_over_33ms: " + share(overTwo, frames));
            lines.add("frames_over_100ms: " + share(overSix, frames));
            if (unreported > 0) lines.add("frames_not_reported: " + unreported);
            return lines;
        }
    }

    /** A count and its share of all frames, to a tenth of a percent: "12 (3.4%)". */
    static String share(long count, long of) {
        if (of <= 0) return count + " (-)";
        return count + " (" + String.format(Locale.US, "%.1f", count * 100.0 / of) + "%)";
    }

    /** One capture's listening. */
    private static final class Session {
        final Stats stats = new Stats();
        final long startedAt = SystemClock.elapsedRealtime();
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
        try {
            Frames.listen(session, activity.getWindow());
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
        lines.add("hushfeed_layout_listeners: " + names(session.layoutListeners, session.listenersRead));
        lines.add("hushfeed_predraw_listeners: " + names(session.preDrawListeners, session.listenersRead));
        return lines;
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
            String name = listener.getClass().getName();
            if (!name.startsWith(OWN_PREFIX)) continue;
            name = name.substring(OWN_PREFIX.length());
            if (name.startsWith("tiktok.")) name = name.substring("tiktok.".length());
            // A lambda or an anonymous class is named after the class that made it.
            int nested = name.indexOf('$');
            if (nested > 0) name = name.substring(0, nested);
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
                stats.add(metrics.getMetric(FrameMetrics.TOTAL_DURATION));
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
        last = Collections.emptyList();
    }
}
