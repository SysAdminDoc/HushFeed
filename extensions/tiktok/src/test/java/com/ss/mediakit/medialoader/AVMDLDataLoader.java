package com.ss.mediakit.medialoader;

import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TikTok's media loader, as much of it as a save from the phone reads (#647): what it holds under
 * each key, how long each file is meant to be, and a copy out to a path.
 */
public class AVMDLDataLoader {
    /** The bytes held under each key: a whole file, or the start of one. */
    public static final Map<String, byte[]> HELD = new ConcurrentHashMap<>();
    /** The length each key's file is meant to be, where it differs from what's held. */
    public static final Map<String, Long> LENGTHS = new ConcurrentHashMap<>();
    /** The keys copied out, in order. */
    public static final List<String> COPIED = Collections.synchronizedList(new ArrayList<>());

    private static final AVMDLDataLoader INSTANCE = new AVMDLDataLoader();

    public static AVMDLDataLoader getInstance() {
        return INSTANCE;
    }

    public static void reset() {
        HELD.clear();
        LENGTHS.clear();
        COPIED.clear();
    }

    public AVMDLFileInfo getCacheInfo(String key) {
        byte[] held = HELD.get(key);
        if (held == null) return null;
        AVMDLFileInfo info = new AVMDLFileInfo();
        info.mCacheSize = held.length;
        Long length = LENGTHS.get(key);
        info.mContentLenght = length != null ? length : held.length;
        info.mFilePath = "/data/user/0/com.zhiliaoapp.musically/cache/video/" + key;
        return info;
    }

    public long copyFile(String key, String destination) {
        byte[] held = HELD.get(key);
        if (held == null) return -1;
        COPIED.add(key);
        try (FileOutputStream output = new FileOutputStream(destination)) {
            output.write(held);
        } catch (IOException failure) {
            return -1;
        }
        return held.length;
    }
}
