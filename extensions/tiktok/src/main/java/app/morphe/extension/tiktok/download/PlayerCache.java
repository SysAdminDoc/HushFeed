/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import com.ss.android.ugc.aweme.feed.model.Aweme;

/**
 * Saving with no connection (#647). TikTok's media loader keeps each video the player plays, and
 * each one Offline videos downloads, under the url key of the file it came from, and it can copy
 * a whole one out to a path. A save takes the file it chose from there when the phone already
 * has all of it, and with no connection it takes the largest whole copy of any of the video's
 * files the phone has. TikTok's own Download asks for a connection twice before it starts and
 * says "No internet connection" without one: the menu asks the action ({@link #needsNetwork}),
 * then the download's own check asks the phone ({@link #connectedOrOnPhone}). Both let a video
 * this save can make from the phone through.
 */
public final class PlayerCache {
    /** TikTok's media loader. One instance, made by TikTok as it starts. */
    static final String LOADER = "com.ss.mediakit.medialoader.AVMDLDataLoader";
    /** The share and long press menus' Download action, by its key. */
    private static final String SAVE_ACTION = "save";

    private PlayerCache() {}

    /**
     * Hooked where TikTok's menus ask an action whether it needs a connection, with TikTok's
     * answer (non-zero for yes). The Download of a video the phone holds whole doesn't, with none.
     */
    public static boolean needsNetwork(int needs, Object action) {
        if (needs == 0) return false;
        try {
            if (!SAVE_ACTION.equals(Reflect.invoke(action, "key"))) return true;
            // With a connection TikTok's check passes anyway, so the cache isn't read for nothing.
            if (Utils.isNetworkConnected()) return true;
            Object aweme = videoOf(action);
            boolean onPhone = aweme != null && VideoDownloads.savesFromPhone(aweme);
            Logger.printInfo(() -> "Download with no connection: " + (onPhone ? "the phone has the video" : "nothing on the phone"));
            return !onPhone;
        } catch (RuntimeException | LinkageError failure) {
            Logger.printException(() -> "Could not check the phone for the video", failure);
            return true;
        }
    }

    /**
     * Hooked where TikTok's download check asks whether the phone is online, with the answer
     * (non-zero for yes) and the video. Without a connection, a video the phone holds whole counts
     * as online, so the check goes on to its storage checks and the save starts.
     */
    public static boolean connectedOrOnPhone(int connected, Object aweme) {
        if (connected != 0) return true;
        try {
            boolean onPhone = aweme != null && VideoDownloads.savesFromPhone(aweme);
            Logger.printInfo(() -> "Download check with no connection: " + (onPhone ? "the phone has the video" : "nothing on the phone"));
            return onPhone;
        } catch (RuntimeException | LinkageError failure) {
            Logger.printException(() -> "Could not check the phone for the video", failure);
            return false;
        }
    }

    /** The video an action holds: its one instance field of TikTok's video type. */
    private static Object videoOf(Object action) {
        for (Class<?> type = action == null ? null : action.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers()) || !Aweme.class.isAssignableFrom(field.getType())) continue;
                try {
                    field.setAccessible(true);
                    Object value = field.get(action);
                    if (value != null) return value;
                } catch (ReflectiveOperationException | RuntimeException unreadable) {
                    return null;
                }
            }
        }
        return null;
    }

    /** The key a file of the video is cached under, or null. */
    static String keyOf(Object address) {
        return Reflect.string(address, "getUrlKey", "urlKey");
    }

    /**
     * Bytes of the whole copy cached under the key: 0 when there's none, only part of one, or no
     * loader to ask.
     */
    static long whole(String key) {
        if (key == null || key.isEmpty()) return 0;
        try {
            Object loader = loader();
            if (loader == null) return 0;
            Object info = loader.getClass().getMethod("getCacheInfo", String.class).invoke(loader, key);
            if (info == null) return 0;
            long cached = info.getClass().getField("mCacheSize").getLong(info);
            long length = info.getClass().getField("mContentLenght").getLong(info);
            return length > 0 && cached == length ? length : 0;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unreadable) {
            Logger.printInfo(() -> "TikTok's player cache can't be read: " + unreadable);
            return 0;
        }
    }

    /** Of the keys, the one with the largest whole copy on the phone, or null. */
    static String largest(List<String> keys) {
        String best = null;
        long most = 0;
        for (String key : keys) {
            long length = whole(key);
            if (length > most) { most = length; best = key; }
        }
        return best;
    }

    /**
     * Copies the whole copy cached under the key into the target, in place of what's there. False,
     * with the target gone, when there's none or the copy didn't come out whole.
     */
    static boolean copy(String key, File target) {
        long length = whole(key);
        if (length <= 0 || target == null) return false;
        try {
            // The loader writes the file itself.
            if (!MediaCache.deletePartial(target)) return false;
            Object loader = loader();
            Object copied = loader.getClass().getMethod("copyFile", String.class, String.class)
                    .invoke(loader, key, target.getPath());
            // The loader answers the bytes it wrote (an older one 0 for done, -1 when it isn't
            // running); the file's own length is what says it's whole.
            if (copied instanceof Long && (Long) copied >= 0 && target.length() == length) {
                Logger.printInfo(() -> "Saved from TikTok's player cache: " + length + " bytes");
                return true;
            }
            Logger.printInfo(() -> "TikTok's player cache copy came out " + target.length() + " of " + length + " bytes (" + copied + ")");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            Logger.printInfo(() -> "TikTok's player cache copy failed: " + failure);
        }
        MediaCache.deletePartial(target);
        return false;
    }

    /**
     * The keys of the video's own files a whole copy on the phone could be under. Split tracks
     * (DASH) hold the picture without the sound, so those renditions stay out; a ByteVC2 file
     * plays only in TikTok. An address listed twice is asked once.
     */
    static List<String> keys(Object video) {
        List<String> keys = new ArrayList<>();
        if (video == null) return keys;
        if (!Boolean.TRUE.equals(Reflect.invoke(video, "hasDashBitrate"))) {
            Object rates = QualitySelector.rawGears(video);
            if (rates instanceof List<?>) for (Object gear : (List<?>) rates) add(keys, Reflect.property(gear, "getPlayAddr", "playAddr"));
        }
        for (QualitySelector.SourceGear source : QualitySelector.sources(video)) add(keys, source.getPlayAddr());
        add(keys, Reflect.property(video, "getPlayAddr", "playAddr"));
        add(keys, Reflect.property(video, "getDownloadNoWatermarkAddr", "downloadNoWatermarkAddr"));
        return keys;
    }

    private static void add(List<String> keys, Object address) {
        String key = keyOf(address);
        if (key != null && !key.contains("bytevc2") && !keys.contains(key)) keys.add(key);
    }

    /** Even a partial first segment means the player already has a head start. */
    public static boolean hasBufferedBytes(String key) throws ReflectiveOperationException {
        Object loader = loader();
        if (loader == null) throw new IllegalStateException("Player cache unavailable");
        Object info = loader.getClass().getMethod("getCacheInfo", String.class).invoke(loader, key);
        return info != null && info.getClass().getField("mCacheSize").getLong(info) > 0;
    }

    private static Object loader() throws ReflectiveOperationException {
        Class<?> type = Class.forName(LOADER, false, PlayerCache.class.getClassLoader());
        return type.getMethod("getInstance").invoke(null);
    }
}
