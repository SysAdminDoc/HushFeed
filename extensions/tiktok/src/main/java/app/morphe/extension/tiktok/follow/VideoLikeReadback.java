/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.follow;

import android.os.SystemClock;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Compare one outgoing video like with TikTok's own later replies (#269). A page that leaves
 * the video out tells us nothing. Nor does a cached heart, which can have a local override.
 * Neither the request nor an answer is kept alive. The two matching keys never leave memory.
 */
final class VideoLikeReadback {
    private static final long WINDOW_MS = 5 * 60_000L;
    private static final int MAX_READS = 8;
    private static volatile VideoLikeReadback current;

    private final String owner, video;
    private WeakReference<Object> write;
    private final List<WeakReference<Object>> reads = new ArrayList<>();
    private long since = SystemClock.elapsedRealtime();
    private String observation = "no matching later reply";

    private VideoLikeReadback(String owner, String video, Object request) {
        this.owner = owner;
        this.video = video;
        write = new WeakReference<>(request);
    }

    static synchronized void clear() {
        current = null;
    }

    private static VideoLikeReadback active() {
        if (current != null && (SystemClock.elapsedRealtime() - current.since >= WINDOW_MS
                || !current.owner.equals(SignedInUser.id()))) current = null;
        return current;
    }

    private boolean readsVideo(Object request, String path) {
        if (path == null) return false;
        int query = path.indexOf('?');
        switch (query < 0 ? path : path.substring(0, query)) {
            case "/aweme/v1/aweme/detail/":
                // getPath() omits the query. A single-post read must ask for this video.
                return video.equals(FollowDiagnostics.requestValue(request, "aweme_id"));
            case "/aweme/v1/multi/aweme/detail/":
            case "/aweme/v1/aweme/favorite/":
            case "/aweme/v1/aweme/listcollection/":
            case "/aweme/v1/aweme/post/":
            case "/aweme/v1/feed/":
            case "/aweme/v2/feed/": return true;
            default: return false;
        }
    }

    static void started(Object request, String path) {
        if (path == null) return;
        if (path.equals("/aweme/v1/commit/item/digg/") || path.startsWith("/aweme/v1/commit/item/digg/?")) {
            String owner = SignedInUser.id();
            String video = FollowDiagnostics.requestValue(request, "aweme_id");
            String type = FollowDiagnostics.requestValue(request, "type");
            synchronized (VideoLikeReadback.class) {
                // Stop on the unlike's departure, even if its answer never arrives.
                if (owner == null || video == null || !video.matches("[0-9]{1,30}")) current = null;
                else if ("1".equals(type)) current = new VideoLikeReadback(owner, video, request);
                else if (current != null && video.equals(current.video)) current = null;
            }
        } else {
            VideoLikeReadback check = current;
            if (check == null || !check.readsVideo(request, path)) return;
            synchronized (VideoLikeReadback.class) {
                if (active() != check || check.write != null) return;
                if (check.reads.size() == MAX_READS) check.reads.remove(0);
                check.reads.add(new WeakReference<>(request));
            }
        }
    }

    static synchronized void answered(Object request, boolean accepted) {
        if (current == null || current.write == null || current.write.get() != request) return;
        if (!accepted || active() == null) {
            current = null;
            return;
        }
        current.since = SystemClock.elapsedRealtime();
        current.write = null;
    }

    static synchronized void failed(Object request) {
        if (current == null || request == null) return;
        if (current.write != null && current.write.get() == request) current = null;
        else current.reads.remove(current.read(request));
    }

    private WeakReference<Object> read(Object request) {
        for (WeakReference<Object> read : reads) if (read.get() == request) return read;
        return null;
    }

    static void parsed(Object request, String path, Object response) {
        VideoLikeReadback check = current;
        if (check == null || request == null || !check.readsVideo(request, path)) return;
        WeakReference<Object> read;
        synchronized (VideoLikeReadback.class) {
            if (active() != check || (read = check.read(request)) == null) return;
        }
        Integer liked = null;
        try {
            if ("200".equals(FollowDiagnostics.responseCode(response))) {
                liked = check.value(Reflect.readField(response, "LIZIZ"));
            }
        } catch (JSONException | RuntimeException | LinkageError | StackOverflowError unreadable) {
            // Unknown reply shapes carry no evidence. The exception may quote private content.
        }
        synchronized (VideoLikeReadback.class) {
            if (active() != check) return;
            int index = check.reads.indexOf(read);
            if (index < 0) return;
            check.reads.remove(index);
            if (liked == null) return;
            // An older request returning late must not replace this newer observation.
            check.reads.subList(0, index).clear();
            long seconds = (SystemClock.elapsedRealtime() - check.since) / 1000;
            check.observation = seconds + " s later the same video parsed as liked=" + liked;
        }
    }

    private Integer value(Object body) throws JSONException {
        if (body instanceof String) {
            if (((String) body).length() > 1024 * 1024) return null;
            body = new JSONObject((String) body);
        }
        if (!Integer.valueOf(0).equals(flag(field(body, "status_code", "statusCode")))) return null;
        Object detail = field(body, "aweme_detail", "awemeDetail", "aweme");
        if (detail != null) return videoFlag(detail);
        Object rows = field(body, "aweme_list", "items", "awemeList", "aweme_details", "awemeDetails", "awemes");
        int count = rows instanceof JSONArray ? ((JSONArray) rows).length()
                : rows instanceof List ? ((List<?>) rows).size() : 0;
        for (int i = 0; i < Math.min(count, 50); i++) {
            Integer liked = videoFlag(rows instanceof JSONArray ? ((JSONArray) rows).opt(i) : ((List<?>) rows).get(i));
            if (liked != null) return liked;
        }
        return null;
    }

    private Integer videoFlag(Object item) {
        Object id = field(item, "aweme_id", "aid");
        if (!(id instanceof String || id instanceof Long) || !video.equals(id.toString())) return null;
        return flag(field(item, "user_digged", "user_digg", "userDigg"));
    }

    private static Object field(Object object, String... names) {
        for (String name : names) {
            Object value = object instanceof JSONObject ? ((JSONObject) object).opt(name) : Reflect.readField(object, name);
            if (value != null) return value;
        }
        return null;
    }

    private static Integer flag(Object value) {
        if ("0".equals(value) || Integer.valueOf(0).equals(value) || Long.valueOf(0).equals(value)) return 0;
        if ("1".equals(value) || Integer.valueOf(1).equals(value) || Long.valueOf(1).equals(value)) return 1;
        return null;
    }

    static synchronized String line() {
        if (active() == null || current.write != null) return null;
        return "video like check after status_code 0, " + current.observation;
    }
}
