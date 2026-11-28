// Forked from: https://github.com/MidTano/metra-tiktok-sponsorblock/blob/0830bb4f05cc2499250241fe105922007910492e/extensions/tiktok/src/main/java/app/morphe/extension/tiktok/adskip/AdSegmentStore.java
/*
 * Copyright 2026 Metra contributors
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.adskip;

import android.content.Context;
import android.util.AtomicFile;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Persistent binary store of marked ad segments ({@code metra_ad_segments.bin}).
 * Rebuilds the immutable {@link AdMatcher.Index} atomically on each change.
 */
final class AdSegmentStore {
    private static final int MAGIC = 0x4D414453; // "MADS"
    private static final int VERSION = 1;
    private static final String FILE = "metra_ad_segments.bin";

    private static final Object LOCK = new Object();
    private static List<AdSegment> segments;
    private static volatile AdMatcher.Index index;
    private static volatile int generation;

    private AdSegmentStore() {}

    static List<AdSegment> all() {
        synchronized (LOCK) {
            ensureLoaded();
            return new ArrayList<>(segments);
        }
    }

    static int size() {
        synchronized (LOCK) {
            ensureLoaded();
            return segments.size();
        }
    }

    static int enabledCount() {
        synchronized (LOCK) {
            ensureLoaded();
            int n = 0;
            for (AdSegment s : segments) if (s.enabled) n++;
            return n;
        }
    }

    static AdMatcher.Index index() {
        AdMatcher.Index current = index;
        if (current != null) return current;
        synchronized (LOCK) {
            ensureLoaded();
            return index;
        }
    }

    static AdMatcher.Index indexAt(int expectedGeneration) {
        synchronized (LOCK) {
            ensureLoaded();
            return generation == expectedGeneration ? index : null;
        }
    }

    static int generation() {
        return generation;
    }

    /** Imports segments not already present by sound fingerprint. */
    static int importAll(List<AdSegment> incoming) {
        synchronized (LOCK) {
            ensureLoaded();
            int added = 0;
            long id = System.currentTimeMillis();
            for (AdSegment s : segments) if (s.id >= id) id = s.id + 1;
            for (AdSegment in : incoming) {
                boolean known = false;
                for (AdSegment s : segments) {
                    if (sameSound(s, in.hashes, in.times)) {
                        known = true;
                        break;
                    }
                }
                if (known) continue;
                AdSegment copy = new AdSegment(id++, in.name, in.createdAt > 0 ? in.createdAt : System.currentTimeMillis(),
                        in.durationMs, in.sourceAid, in.hashes, in.times, in.frames, in.enabled, in.skips, in.lastSkipAt);
                segments.add(copy);
                added++;
            }
            if (added > 0) changed();
            return added;
        }
    }

    static AdSegment add(String name, long durationMs, String sourceAid, Landmarks.Print print) {
        synchronized (LOCK) {
            ensureLoaded();
            long id = System.currentTimeMillis();
            for (AdSegment s : segments) if (s.id >= id) id = s.id + 1;
            AdSegment segment = new AdSegment(id, name, System.currentTimeMillis(), durationMs, sourceAid,
                    java.util.Arrays.copyOf(print.hashes, print.count),
                    java.util.Arrays.copyOf(print.times, print.count), print.frames, true, 0, 0);
            segments.add(segment);
            changed();
            return segment;
        }
    }

    static void remove(long id) {
        synchronized (LOCK) {
            ensureLoaded();
            for (int i = 0; i < segments.size(); i++) {
                if (segments.get(i).id == id) {
                    segments.remove(i);
                    break;
                }
            }
            changed();
        }
    }

    static void setEnabled(long id, boolean enabled) {
        synchronized (LOCK) {
            ensureLoaded();
            for (AdSegment s : segments) {
                if (s.id != id) continue;
                if (s.enabled != enabled) {
                    s.enabled = enabled;
                    changed();
                }
                return;
            }
        }
    }

    static void rename(long id, String name) {
        synchronized (LOCK) {
            ensureLoaded();
            for (AdSegment s : segments) if (s.id == id) s.name = name;
            save();
        }
    }

    private static boolean sameSound(AdSegment s, int[] hashes, int[] times) {
        return java.util.Arrays.equals(s.hashes, hashes) && java.util.Arrays.equals(s.times, times);
    }

    // An older HushFeed bundle can leave downloaded marks in its local file.
    static boolean isLegacySharedOnly(String sourceAid, String serverId) {
        return !serverId.isEmpty() && (sourceAid == null || sourceAid.isEmpty() || sourceAid.equals(serverId));
    }

    static void clear() {
        synchronized (LOCK) {
            ensureLoaded();
            segments.clear();
            changed();
        }
    }

    /** Counts a skip and the time it saved. Saved later with the next change or by {@link #flushStats}. */
    static void recordSkip(AdSegment segment, long savedMs) {
        // The lifetime counters start from the segments' counts; they must be read before this
        // skip is added to the segment, or the first skip counts twice.
        AdSkipStats.seedOnce();
        synchronized (LOCK) {
            segment.skips++;
            segment.lastSkipAt = System.currentTimeMillis();
            statsDirty = true;
        }
        AdSkipStats.record(savedMs);
        Utils.runOnMainThreadDelayed(AdSegmentStore::flushStats, 5_000);
    }

    private static boolean statsDirty;

    static void flushStats() {
        synchronized (LOCK) {
            if (!statsDirty) return;
            statsDirty = false;
        }
        Utils.runOnBackgroundThread(() -> {
            synchronized (LOCK) {
                save();
            }
        });
    }

    private static void changed() {
        generation++;
        index = AdMatcher.Index.build(segments);
        save();
    }

    private static void ensureLoaded() {
        if (segments != null) return;
        segments = new ArrayList<>();
        File file = file();
        if (file != null) {
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(new AtomicFile(file).openRead()))) {
                if (in.readInt() != MAGIC) throw new IOException("Not an ad list");
                int version = in.readInt();
                if (version != VERSION) throw new IOException("Ad list version " + version);
                int count = in.readInt();
                for (int i = 0; i < count; i++) {
                    long id = in.readLong();
                    String name = in.readUTF();
                    long created = in.readLong();
                    long duration = in.readLong();
                    String aid = in.readUTF();
                    boolean enabled = in.readBoolean();
                    int skips = in.readInt();
                    long lastSkip = in.readLong();
                    int frames = in.readInt();
                    int n = in.readInt();
                    if (n < 0 || n > 2_000_000) throw new IOException("Bad hash count");
                    int[] hashes = new int[n];
                    int[] times = new int[n];
                    for (int k = 0; k < n; k++) hashes[k] = in.readInt();
                    for (int k = 0; k < n; k++) times[k] = in.readInt();
                    AdSegment seg = new AdSegment(id, name, created, duration, aid.isEmpty() ? null : aid,
                            hashes, times, frames, enabled, skips, lastSkip);
                    String legacyServerId = in.readUTF();
                    if (isLegacySharedOnly(aid, legacyServerId)) continue;
                    segments.add(seg);
                }
            } catch (java.io.FileNotFoundException missing) {
                if (file.exists()) Logger.printException(() -> "Ad skip: could not open the ad list", missing);
            } catch (Exception failure) {
                Logger.printException(() -> "Ad skip: could not read the ad list", failure);
                File broken = new File(file.getParentFile(), FILE + ".broken");
                //noinspection ResultOfMethodCallIgnored
                file.renameTo(broken);
                segments.clear();
            }
        }
        index = AdMatcher.Index.build(segments);
    }

    private static void save() {
        File file = file();
        if (file == null) return;
        AtomicFile atomic = new AtomicFile(file);
        FileOutputStream raw = null;
        try {
            raw = atomic.startWrite();
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(raw));
            out.writeInt(MAGIC);
            out.writeInt(VERSION);
            out.writeInt(segments.size());
            for (AdSegment s : segments) {
                out.writeLong(s.id);
                out.writeUTF(s.name == null ? "" : s.name);
                out.writeLong(s.createdAt);
                out.writeLong(s.durationMs);
                out.writeUTF(s.sourceAid == null ? "" : s.sourceAid);
                out.writeBoolean(s.enabled);
                out.writeInt(s.skips);
                out.writeLong(s.lastSkipAt);
                out.writeInt(s.frames);
                out.writeInt(s.hashes.length);
                for (int h : s.hashes) out.writeInt(h);
                for (int t : s.times) out.writeInt(t);
                out.writeUTF(""); // Keep the on-disk record compatible with older local backups.
            }
            out.flush();
            atomic.finishWrite(raw);
        } catch (IOException failure) {
            if (raw != null) atomic.failWrite(raw);
            Logger.printException(() -> "Ad skip: could not save the ad list", failure);
            return;
        }
    }

    private static File file() {
        Context context = Utils.getContext();
        return context == null ? null : new File(context.getFilesDir(), FILE);
    }

    static List<AdSegment> unmodifiable(List<AdSegment> list) {
        return Collections.unmodifiableList(list);
    }
}
