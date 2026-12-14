/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.profile;

import android.content.Context;
import android.util.AtomicFile;

import androidx.annotation.Nullable;

import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.AwemeStatistics;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.comment.CommentExport;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Keep stats of your videos (#690): the views, likes, comments, shares and saves TikTok sent for
 * your own posts, noted with the time each time your profile's videos load, in a file on the
 * phone. Nothing is asked of TikTok: the counts come in the list TikTok already loaded to draw
 * your grid. From those notes it works out how fast each video grew and which times of day your
 * videos did best in their first days.
 *
 * <p>A video is noted at most once every {@link #MIN_GAP_MS}, so scrolling a grid doesn't write
 * the same counts again. Each signed-in account keeps its own notes, the newest {@link #VIDEO_LIMIT}
 * videos with at most {@link #SAMPLE_LIMIT} notes each.
 */
public final class OwnVideoStats {
    static final String FILE_NAME = "hushfeed_own_video_stats.json";
    static final long MIN_GAP_MS = 20 * 60_000L;
    static final int VIDEO_LIMIT = 300;
    static final int SAMPLE_LIMIT = 120;
    /** A video's first days, where its speed says how well its posting time worked. */
    static final long EARLY_FROM_MS = 6 * 3_600_000L;
    public static final long EARLY_TO_MS = 72 * 3_600_000L;
    /** How long the writer waits for more notes before it saves. */
    static final long FLUSH_DELAY_MS = 4_000;

    private static final Object LOCK = new Object();
    /** So a test can keep the file in a folder of its own. */
    @Nullable static volatile File fileForTests;
    /** When each video was last noted, keyed by owner and video, so a grid scroll stays cheap. */
    private static final Map<String, Long> LAST_NOTED = new HashMap<>();
    /** Notes waiting for the writer: owner, then video, then its notes. */
    private static final Map<String, Map<String, Pending>> PENDING = new LinkedHashMap<>();
    private static boolean flushQueued;
    @Nullable private static JSONObject loaded;

    private OwnVideoStats() {
    }

    /** One note of a video's counts. */
    public static final class Sample {
        public final long time;
        public final long views;
        public final long likes;
        public final long comments;
        public final long shares;
        public final long saves;

        Sample(long time, long views, long likes, long comments, long shares, long saves) {
            this.time = time;
            this.views = views;
            this.likes = likes;
            this.comments = comments;
            this.shares = shares;
            this.saves = saves;
        }
    }

    /** A video and its notes, oldest note first. */
    public static final class Video {
        public final String id;
        /** When it was posted, in milliseconds, or 0 when TikTok didn't say. */
        public final long posted;
        public final String caption;
        public final List<Sample> samples;

        Video(String id, long posted, String caption, List<Sample> samples) {
            this.id = id;
            this.posted = posted;
            this.caption = caption;
            this.samples = samples;
        }

        @Nullable
        public Sample latest() {
            return samples.isEmpty() ? null : samples.get(samples.size() - 1);
        }

        /** Views an hour since it was posted, from the latest note, or -1 when that can't be told. */
        public double viewsPerHour() {
            Sample last = latest();
            if (last == null || posted <= 0 || last.time <= posted) return -1;
            return last.views / Math.max(1.0, (last.time - posted) / 3_600_000.0);
        }

        /** Views an hour in its first days, from the latest note made then, or -1 without one. */
        public double earlyViewsPerHour() {
            if (posted <= 0) return -1;
            for (int index = samples.size() - 1; index >= 0; index--) {
                Sample sample = samples.get(index);
                long age = sample.time - posted;
                if (age >= EARLY_FROM_MS && age <= EARLY_TO_MS) return sample.views / (age / 3_600_000.0);
            }
            return -1;
        }

        /**
         * Views gained over about the last day: from the note closest to a day before the latest,
         * as long as it's at least 12 hours older. -1 when there's no such note.
         */
        public long viewsLastDay() {
            Sample last = latest();
            if (last == null) return -1;
            Sample best = null;
            long target = last.time - 24 * 3_600_000L;
            for (Sample sample : samples) {
                if (last.time - sample.time < 12 * 3_600_000L) continue;
                if (best == null || Math.abs(sample.time - target) < Math.abs(best.time - target)) best = sample;
            }
            return best == null ? -1 : Math.max(0, last.views - best.views);
        }
    }

    /** A three-hour stretch of the day and how the videos posted in it did. */
    public static final class Window {
        /** The first hour, 0 to 21, in the phone's time zone. */
        public final int startHour;
        public final double viewsPerHour;
        public final int videos;

        Window(int startHour, double viewsPerHour, int videos) {
            this.startHour = startHour;
            this.viewsPerHour = viewsPerHour;
            this.videos = videos;
        }
    }

    private static final class Pending {
        final long posted;
        final String caption;
        final List<Sample> samples = new ArrayList<>();

        Pending(long posted, String caption) {
            this.posted = posted;
            this.caption = caption;
        }
    }

    public static boolean on() {
        return Settings.OWN_VIDEO_STATS.get();
    }

    /**
     * From the profile list's read: one of {@code owner}'s own posts with the counts TikTok sent.
     * Cheap when the video was noted lately, and never throws.
     */
    public static void seen(String owner, Aweme item) {
        try {
            String id = item.getAid();
            AwemeStatistics statistics = item.getStatistics();
            if (id == null || id.isEmpty() || statistics == null) return;
            long now = System.currentTimeMillis();
            String key = owner + "/" + id;
            synchronized (LOCK) {
                Long last = LAST_NOTED.get(key);
                if (last != null && now - last < MIN_GAP_MS) return;
                LAST_NOTED.put(key, now);
            }
            long created = item.getCreateTime();
            String caption = item.getDesc();
            note(owner, id, created > 100_000_000_000L ? created : created * 1000L, caption == null ? "" : caption,
                    new Sample(now, statistics.getPlayCount(), statistics.getDiggCount(), statistics.getCommentCount(),
                            statistics.getShareCount(), statistics.getCollectCount()));
        } catch (Throwable failure) {
            Logger.printException(() -> "Video stats couldn't note a post", failure);
        }
    }

    /** Queues a note and has the writer save it shortly, with whatever else comes in meanwhile. */
    static void note(String owner, String id, long posted, String caption, Sample sample) {
        synchronized (LOCK) {
            Map<String, Pending> videos = PENDING.get(owner);
            if (videos == null) {
                videos = new LinkedHashMap<>();
                PENDING.put(owner, videos);
            }
            Pending pending = videos.get(id);
            if (pending == null) {
                pending = new Pending(posted, caption.length() > 120 ? caption.substring(0, 120) : caption);
                videos.put(id, pending);
            }
            pending.samples.add(sample);
            if (flushQueued) return;
            flushQueued = true;
        }
        boolean started = Utils.runOnOwnThread("Hushfeed-video-stats", () -> {
            try {
                Thread.sleep(FLUSH_DELAY_MS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            flush();
        });
        if (!started) flush();
    }

    /** Writes every queued note to the file. */
    static void flush() {
        synchronized (LOCK) {
            flushQueued = false;
            if (PENDING.isEmpty()) return;
            JSONObject root = root();
            try {
                for (Map.Entry<String, Map<String, Pending>> owner : PENDING.entrySet()) {
                    JSONObject videos = child(child(root, "accounts"), owner.getKey());
                    for (Map.Entry<String, Pending> entry : owner.getValue().entrySet()) {
                        Pending pending = entry.getValue();
                        JSONObject video = videos.optJSONObject(entry.getKey());
                        if (video == null) {
                            video = new JSONObject();
                            videos.put(entry.getKey(), video);
                        }
                        if (pending.posted > 0) video.put("p", pending.posted);
                        video.put("c", pending.caption);
                        JSONArray samples = video.optJSONArray("s");
                        if (samples == null) samples = new JSONArray();
                        for (Sample sample : pending.samples) {
                            samples.put(new JSONArray().put(sample.time).put(sample.views).put(sample.likes)
                                    .put(sample.comments).put(sample.shares).put(sample.saves));
                        }
                        video.put("s", thin(samples));
                    }
                    trimVideos(videos);
                }
                PENDING.clear();
                save(root);
            } catch (JSONException unwritable) {
                PENDING.clear();
                Logger.printException(() -> "Video stats couldn't be noted", unwritable);
            }
        }
    }

    /**
     * Keeps at most {@link #SAMPLE_LIMIT} notes: the first and the newest half stay, and every
     * other note of the older half goes, so the early growth keeps some detail.
     */
    static JSONArray thin(JSONArray samples) {
        if (samples.length() <= SAMPLE_LIMIT) return samples;
        JSONArray kept = new JSONArray();
        int length = samples.length();
        int recent = length / 2;
        for (int index = 0; index < length; index++) {
            if (index == 0 || index >= length - recent || index % 2 == 0) kept.put(samples.opt(index));
        }
        return kept.length() < length ? thin(kept) : kept;
    }

    /** Keeps the newest {@link #VIDEO_LIMIT} videos by when they were posted. */
    private static void trimVideos(JSONObject videos) {
        if (videos.length() <= VIDEO_LIMIT) return;
        List<Map.Entry<String, Long>> byPost = new ArrayList<>();
        for (Iterator<String> keys = videos.keys(); keys.hasNext(); ) {
            String id = keys.next();
            JSONObject video = videos.optJSONObject(id);
            byPost.add(new AbstractMap.SimpleEntry<>(id, video == null ? 0 : video.optLong("p", 0)));
        }
        Collections.sort(byPost, (a, b) -> Long.compare(a.getValue(), b.getValue()));
        for (int index = 0; index < byPost.size() - VIDEO_LIMIT; index++) videos.remove(byPost.get(index).getKey());
    }

    /** {@code owner}'s videos, newest post first. */
    public static List<Video> videos(String owner) {
        flush();
        synchronized (LOCK) {
            List<Video> out = new ArrayList<>();
            JSONObject accounts = root().optJSONObject("accounts");
            JSONObject videos = accounts == null ? null : accounts.optJSONObject(owner);
            if (videos == null) return out;
            for (Iterator<String> keys = videos.keys(); keys.hasNext(); ) {
                String id = keys.next();
                JSONObject video = videos.optJSONObject(id);
                if (video == null) continue;
                List<Sample> samples = new ArrayList<>();
                JSONArray notes = video.optJSONArray("s");
                for (int index = 0; notes != null && index < notes.length(); index++) {
                    JSONArray note = notes.optJSONArray(index);
                    if (note == null || note.length() < 6) continue;
                    samples.add(new Sample(note.optLong(0), note.optLong(1), note.optLong(2), note.optLong(3),
                            note.optLong(4), note.optLong(5)));
                }
                Collections.sort(samples, (a, b) -> Long.compare(a.time, b.time));
                out.add(new Video(id, video.optLong("p", 0), video.optString("c", ""), samples));
            }
            Collections.sort(out, (a, b) -> Long.compare(b.posted, a.posted));
            return out;
        }
    }

    /**
     * The three-hour stretches of the day by how fast the videos posted in them grew in their
     * first days, fastest first. Only videos noted in their first days count.
     */
    public static List<Window> bestWindows(List<Video> videos, TimeZone zone) {
        double[] total = new double[8];
        int[] count = new int[8];
        Calendar calendar = Calendar.getInstance(zone, Locale.ROOT);
        for (Video video : videos) {
            double rate = video.earlyViewsPerHour();
            if (rate < 0) continue;
            calendar.setTimeInMillis(video.posted);
            int slot = calendar.get(Calendar.HOUR_OF_DAY) / 3;
            total[slot] += rate;
            count[slot]++;
        }
        List<Window> windows = new ArrayList<>();
        for (int slot = 0; slot < 8; slot++) {
            if (count[slot] > 0) windows.add(new Window(slot * 3, total[slot] / count[slot], count[slot]));
        }
        Collections.sort(windows, (a, b) -> Double.compare(b.viewsPerHour, a.viewsPerHour));
        return windows;
    }

    static final String[] CSV_COLUMNS = {
            "video_id", "video_url", "posted", "caption", "noted", "hours_since_posted", "views", "likes",
            "comments", "shares", "saves"
    };

    /** Every note of {@code owner}'s videos as CSV rows, newest video first, with UTC times. */
    public static String csv(String owner, @Nullable String handle) {
        StringBuilder out = new StringBuilder();
        out.append((char) 0xFEFF);
        for (int index = 0; index < CSV_COLUMNS.length; index++) {
            if (index > 0) out.append(',');
            out.append(CSV_COLUMNS[index]);
        }
        out.append("\r\n");
        for (Video video : videos(owner)) {
            String profile = FollowLists.profileUrl(handle);
            String url = profile.isEmpty() ? "" : profile + "/video/" + video.id;
            for (Sample sample : video.samples) {
                CommentExport.appendField(out, video.id).append(',');
                CommentExport.appendField(out, url).append(',');
                CommentExport.appendField(out, utc(video.posted)).append(',');
                CommentExport.appendField(out, video.caption).append(',');
                CommentExport.appendField(out, utc(sample.time)).append(',');
                out.append(video.posted > 0 && sample.time >= video.posted
                        ? String.format(Locale.ROOT, "%.1f", (sample.time - video.posted) / 3_600_000.0) : "").append(',');
                out.append(sample.views).append(',').append(sample.likes).append(',').append(sample.comments)
                        .append(',').append(sample.shares).append(',').append(sample.saves).append("\r\n");
            }
        }
        return out.toString();
    }

    /** Takes {@code owner}'s notes out and hands them back, for Undo, or null when there were none. */
    @Nullable
    public static String clear(String owner) {
        flush();
        synchronized (LOCK) {
            JSONObject accounts = root().optJSONObject("accounts");
            Object taken = accounts == null ? null : accounts.remove(owner);
            if (taken == null) return null;
            for (Iterator<String> keys = LAST_NOTED.keySet().iterator(); keys.hasNext(); ) {
                if (keys.next().startsWith(owner + "/")) keys.remove();
            }
            save(root());
            return taken.toString();
        }
    }

    /** Puts back what {@link #clear} took. */
    public static void restore(String owner, String taken) {
        synchronized (LOCK) {
            try {
                child(root(), "accounts").put(owner, new JSONObject(taken));
                save(root());
            } catch (JSONException unreadable) {
                Logger.printException(() -> "Video stats couldn't be put back", unreadable);
            }
        }
    }

    private static JSONObject child(JSONObject parent, String name) throws JSONException {
        JSONObject child = parent.optJSONObject(name);
        if (child == null) {
            child = new JSONObject();
            parent.put(name, child);
        }
        return child;
    }

    private static String utc(long time) {
        if (time <= 0) return "";
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(new Date(time));
    }

    private static JSONObject root() {
        JSONObject held = loaded;
        if (held != null) return held;
        JSONObject read = new JSONObject();
        File file = file();
        if (file != null && file.exists()) {
            try {
                read = new JSONObject(new String(new AtomicFile(file).readFully(), StandardCharsets.UTF_8));
            } catch (IOException | JSONException unreadable) {
                Logger.printException(() -> "Video stats couldn't be read, so they start over", unreadable);
                read = new JSONObject();
            }
        }
        loaded = read;
        return read;
    }

    private static void save(JSONObject root) {
        File file = file();
        if (file == null) return;
        AtomicFile atomic = new AtomicFile(file);
        FileOutputStream out = null;
        try {
            out = atomic.startWrite();
            out.write(root.toString().getBytes(StandardCharsets.UTF_8));
            atomic.finishWrite(out);
        } catch (IOException failure) {
            if (out != null) atomic.failWrite(out);
            Logger.printException(() -> "Video stats couldn't be saved", failure);
        }
    }

    @Nullable
    private static File file() {
        File forTests = fileForTests;
        if (forTests != null) return forTests;
        Context context = Utils.getContext();
        return context == null ? null : new File(context.getFilesDir(), FILE_NAME);
    }

    static void resetForTests() {
        synchronized (LOCK) {
            loaded = null;
            LAST_NOTED.clear();
            PENDING.clear();
            flushQueued = false;
        }
    }
}
