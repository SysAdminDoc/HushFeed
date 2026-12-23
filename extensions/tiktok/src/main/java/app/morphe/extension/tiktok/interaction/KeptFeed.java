/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.os.SystemClock;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.download.DramaEpisodes;
import app.morphe.extension.tiktok.feedfilter.FeedItemsFilter;
import app.morphe.extension.tiktok.settings.Settings;

import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.FeedItemList;

/**
 * For You where it was left, after the app was closed (#761).
 *
 * <p>When the app leaves the screen, the videos around the one on screen go to a file, each as the
 * JSON TikTok's own feed cache keeps a video as. On the next start they take the place of the
 * list TikTok caches for a cold start, and the pager is put on the same video before it's first
 * drawn. TikTok adds its first page from the server below a cold start list, so new videos carry
 * on under the last one. Nothing is asked of the server beyond what a start always asks.
 *
 * <p>A video's links run out after a day or so. The player leaves out the ones past their time and
 * plays from TikTok's own play address, which every video carries and which answers with a fresh
 * link, so an old video still plays.
 *
 * <p>The file is used once: it goes before the list is handed over, so a list TikTok can't take
 * can't spoil the start after it.
 *
 * <p>TikTok swiped out of Recents often keeps its process, and it asks for a cold start list only
 * once per process. The next opening is a start to whoever left, so TikTok is made to ask again.
 * It also stashes the videos nobody saw as it closes, and would open with those.
 */
@SuppressWarnings("unused")
public final class KeptFeed {
    static final String FILE_NAME = "hushfeed-for-you";
    private static final String FAMILY = "kept For You list";
    private static final int FORMAT = 1;
    /** How many videos above the one on screen are kept. */
    static final int ABOVE = 20;
    /** How many videos below the one on screen are kept. */
    static final int BELOW = 30;
    /** The most JSON the file holds before it's packed. A video is around 100 KB of it. */
    static final int MOST_BYTES = 8 * 1024 * 1024;
    /** A list older than this is dropped, and the feed starts over. */
    static final long MOST_AGE_MS = 48 * 60 * 60 * 1000L;
    /** How long a quick return waits for the list to be written. TikTok holds its own request for 1.5 s. */
    private static final int SAVE_WAIT_MS = 1200;
    /** What TikTok marks a video read back from its feed cache with. */
    private static final int FROM_CACHE = 1;
    private static final Charset UTF_8 = Charset.forName("UTF-8");

    /** Turns a video into text and back. */
    interface Codec {
        String write(Object video) throws Exception;

        Object read(String json) throws Exception;
    }

    /** So a test can stand in for the app's Gson. */
    static volatile Codec codecForTests;
    /** So a test can change the app version a list belongs to. */
    static volatile String versionForTests;

    private static final Object LOCK = new Object();
    // Guarded by LOCK.
    private static boolean looked;
    private static Saved unpacked;
    private static FeedItemList ready;
    private static String readyId;

    /** The video the first delivery opens at, or null when there's nothing to put back. */
    private static volatile String opening;
    /** Whether For You's activity was closed in this process, and no list has gone in since. */
    private static volatile boolean closed;
    /** The latest write, which may still be going. */
    private static volatile Future<?> saving;

    // The main thread's own.
    private static WeakReference<Activity> home = new WeakReference<>(null);
    private static WeakReference<Object> panel = new WeakReference<>(null);
    private static WeakReference<Application> followed = new WeakReference<>(null);
    private static Activity front;
    private static String lastSaved;

    private KeptFeed() {
    }

    /** What the file holds. */
    static final class Saved {
        String version;
        String account;
        long at;
        /** The video on screen. */
        String current;
        List<String> videos = new ArrayList<>();
    }

    private static boolean isOn() {
        return Settings.KEEP_FOR_YOU_LIST.get();
    }

    /**
     * Called on TikTok's own worker thread, before it reads its cold start list. True leaves that
     * list where it is, along with the first video it would get ready to play.
     */
    public static boolean replacesColdStart() {
        try {
            return look(false);
        } catch (Throwable problem) {
            HookStatus.threw(FAMILY, "cold start", problem);
            return false;
        }
    }

    /**
     * Called on the main thread before For You's first request, which asks for the cold start list
     * only once per process. True makes TikTok ask as it does on a start.
     */
    public static boolean opensAgain() {
        return closed && isOn();
    }

    /**
     * Called on the main thread as TikTok stashes the videos nobody saw, which it does when For You
     * closes. Its next first request takes the stash before anything else, so with a list of our own
     * waiting it has to stay empty. True leaves {@code unwatched} out of it. TikTok empties the
     * stash with null.
     */
    public static boolean keepsItsOwn(Object unwatched) {
        try {
            if (unwatched == null || !opensAgain()) return false;
            Future<?> write = saving;
            if (write != null && !write.isDone()) return true;
            File file = file();
            return file != null && file.exists();
        } catch (Throwable problem) {
            HookStatus.threw(FAMILY, "stash", problem);
            return false;
        }
    }

    /**
     * Called on a worker thread as the feed takes its cold start list. Answers the kept list, once,
     * or {@code own}.
     */
    public static Object coldStart(Object own) {
        try {
            if (closed) {
                closed = false;
                awaitSave();
                startOver();
            }
            if (!look(true)) return own;
            FeedItemList list;
            synchronized (LOCK) {
                list = ready;
                ready = null;
                if (list == null) return own;
                opening = readyId;
            }
            File file = file();
            if (file != null && file.exists() && !file.delete()) {
                // It would come back on every start from here on.
                opening = null;
                return own;
            }
            HookStatus.bound(FAMILY, list.items.size() + " videos put back");
            return list;
        } catch (Throwable problem) {
            HookStatus.threw(FAMILY, "hand over", problem);
            opening = null;
            return own;
        }
    }

    /** Forgets that this process already looked for a list. */
    private static void startOver() {
        synchronized (LOCK) {
            looked = false;
            unpacked = null;
            ready = null;
            readyId = null;
        }
    }

    /** A return right after closing the app can get here before the list is written. */
    private static void awaitSave() {
        Future<?> write = saving;
        if (write == null) return;
        try {
            write.get(SAVE_WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (Exception late) {
            Logger.printInfo(() -> "The kept For You list isn't written yet: " + late);
        }
    }

    /**
     * Reads the file the first time, and answers whether a list is waiting. Until {@code last},
     * an account that doesn't match may only mean TikTok's account service isn't up yet, so that
     * isn't settled before then.
     */
    private static boolean look(boolean last) {
        synchronized (LOCK) {
            if (!looked) {
                looked = true;
                try {
                    load(last);
                } catch (Throwable problem) {
                    ready = null;
                    delete();
                    Logger.printException(() -> "Couldn't read the kept For You list", problem);
                }
                if (looked) unpacked = null;
            }
            return ready != null;
        }
    }

    private static void load(boolean last) throws Exception {
        long started = SystemClock.elapsedRealtime();
        File file = file();
        if (file == null || !file.exists()) return;
        Saved saved = unpacked;
        if (saved == null && isOn() && file.length() <= MOST_BYTES) saved = read(file);
        String why = saved == null ? "the option is off or the file is too big"
                : reject(saved, version(), System.currentTimeMillis());
        if (why == null && !saved.account.equals(account())) {
            if (!last) {
                looked = false;
                unpacked = saved;
                return;
            }
            why = "another account is signed in";
        }
        if (why != null) {
            String reason = why;
            delete();
            Logger.printInfo(() -> "Kept For You list dropped: " + reason);
            return;
        }
        Codec codec = codec();
        List<Object> videos = new ArrayList<>();
        for (String json : saved.videos) {
            try {
                Object video = codec.read(json);
                if (video != null) videos.add(video);
            } catch (Exception unreadable) {
                // One this build can't read back is left out.
            }
        }
        String next = saved.current;
        List<String> order = ids(videos);
        FeedItemList list = new FeedItemList();
        list.items = videos;
        list.hasMore = 1;
        // The same rules TikTok's own cached list goes through, so a video hidden since stays hidden.
        list = videos.isEmpty() ? null : FeedItemsFilter.filterCachedFeedList(list);
        if (list == null || list.items == null || list.items.isEmpty()) {
            delete();
            Logger.printInfo(() -> "Kept For You list dropped: the filters hide all of it");
            return;
        }
        Object request = Reflect.invoke(list.items.get(0), "getRequestId");
        if (request instanceof String && !((String) request).isEmpty()) list.requestId = (String) request;
        ready = list;
        readyId = openAt(order, ids(list.items), next);
        int count = list.items.size();
        long took = SystemClock.elapsedRealtime() - started;
        Logger.printInfo(() -> "Kept For You list read: " + count + " videos in " + took + " ms");
    }

    /** Why {@code saved} can't be put back, or null when it can. */
    static String reject(Saved saved, String version, long now) {
        if (!saved.version.equals(version)) return "TikTok was updated";
        if (saved.at > now || now - saved.at > MOST_AGE_MS) return "it's too old";
        return saved.videos.isEmpty() ? "it's empty" : null;
    }

    /**
     * The video to open at: {@code wanted}, or the nearest one after it that's still in
     * {@code kept}, or the last one before it.
     */
    static String openAt(List<String> order, List<String> kept, String wanted) {
        int at = Math.max(0, order.indexOf(wanted));
        for (int i = at; i < order.size(); i++) {
            if (kept.contains(order.get(i))) return order.get(i);
        }
        return kept.isEmpty() ? null : kept.get(kept.size() - 1);
    }

    /**
     * Called on the main thread right after For You took a refreshed list, before it's drawn.
     * {@code setCurrentItem} is the name of the panel's own (position, smooth) pager move.
     */
    public static void arrived(Object forYou, List<?> videos, String setCurrentItem) {
        try {
            panel = new WeakReference<>(forYou);
            home = new WeakReference<>(Utils.getActivity());
            closed = false;
            follow();
            String wanted = opening;
            opening = null;
            if (wanted == null) return;
            Object own = Reflect.invoke(forYou, "getAwemeList");
            int at = ids(own instanceof List ? (List<?>) own : videos).indexOf(wanted);
            // Zero is where the pager is already.
            if (at > 0) {
                forYou.getClass().getMethod(setCurrentItem, int.class, boolean.class).invoke(forYou, at, false);
            }
            HookStatus.bound(FAMILY, at < 0 ? "the video wasn't in the list" : "opened at video " + (at + 1));
        } catch (Throwable problem) {
            HookStatus.threw(FAMILY, "position", problem);
        }
    }

    /** Watches for the app leaving the screen, once per process. */
    private static void follow() {
        Context context = Utils.getContext();
        Context app = context == null ? null : context.getApplicationContext();
        if (!(app instanceof Application) || followed.get() == app) return;
        followed = new WeakReference<>((Application) app);
        ((Application) app).registerActivityLifecycleCallbacks(SCREENS);
    }

    private static final Application.ActivityLifecycleCallbacks SCREENS = new Application.ActivityLifecycleCallbacks() {
        @Override public void onActivityResumed(Activity activity) {
            front = activity;
        }

        @Override public void onActivityPaused(Activity activity) {
            if (front == activity) front = null;
        }

        @Override public void onActivityStopped(Activity activity) {
            // Another of TikTok's screens resumes before the one under it stops.
            if (front == null && !activity.isChangingConfigurations()) leave();
        }

        @Override public void onActivityCreated(Activity activity, Bundle state) { }
        @Override public void onActivityStarted(Activity activity) { }
        @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }

        @Override public void onActivityDestroyed(Activity activity) {
            if (activity != home.get() || activity.isChangingConfigurations()) return;
            home = new WeakReference<>(null);
            panel = new WeakReference<>(null);
            // The list goes to the next opening, so the place it's left at next is new again.
            lastSaved = null;
            closed = true;
        }
    };

    /** Takes what's on screen on the main thread and writes it on another. */
    private static void leave() {
        try {
            Object forYou = panel.get();
            if (forYou == null) return;
            if (!isOn()) {
                if (lastSaved != null) Utils.runOnBackgroundThread(KeptFeed::delete);
                lastSaved = null;
                return;
            }
            Object list = Reflect.invoke(forYou, "getAwemeList");
            Object current = Reflect.invoke(forYou, "getCurrentAweme");
            String account = account();
            if (!(list instanceof List) || current == null || account == null) return;
            List<Object> videos = new ArrayList<>((List<?>) list);
            String id = id(current);
            int at = ids(videos).indexOf(id);
            if (at < 0) return;
            // The app leaves the screen many times without the feed having moved.
            String state = account + ' ' + id + ' ' + videos.size() + ' ' + id(videos.get(videos.size() - 1));
            if (state.equals(lastSaved)) return;
            lastSaved = state;
            FutureTask<?> write = new FutureTask<>(() -> save(videos, at, account), null);
            saving = write;
            if (!Utils.runOnBackgroundThread(write)) write.cancel(false);
        } catch (Throwable problem) {
            HookStatus.threw(FAMILY, "leaving the app", problem);
        }
    }

    /** Writes the videos around {@code at}. The ones nearest it go first toward the size limit. */
    static void save(List<?> videos, int at, String account) {
        try {
            Codec codec = codec();
            int first = Math.max(0, at - ABOVE);
            int last = Math.min(videos.size() - 1, at + BELOW);
            byte[][] kept = new byte[videos.size()][];
            int room = MOST_BYTES;
            for (int step = 0; step <= Math.max(at - first, last - at) && room > 0; step++) {
                for (int side = 0; side < (step == 0 ? 1 : 2); side++) {
                    int index = side == 0 ? at + step : at - step;
                    if (index < first || index > last || !worthKeeping(videos.get(index))) continue;
                    byte[] json = json(codec, videos.get(index));
                    if (json == null) continue;
                    room -= json.length;
                    if (room <= 0) break;
                    kept[index] = json;
                }
            }
            List<byte[]> written = new ArrayList<>();
            for (int i = first; i <= last; i++) if (kept[i] != null) written.add(kept[i]);
            if (written.isEmpty()) {
                delete();
                return;
            }
            // An ad or a LIVE isn't kept, so one on screen hands its place to the next video.
            int open = at;
            while (open <= last && kept[open] == null) open++;
            if (open > last) open = at;
            while (kept[open] == null) open--;
            write(written, id(videos.get(open)), account);
            Logger.printInfo(() -> "Kept " + written.size() + " For You videos for the next start");
        } catch (Throwable problem) {
            Logger.printException(() -> "Couldn't keep the For You list", problem);
        }
    }

    private static byte[] json(Codec codec, Object video) {
        try {
            String json = codec.write(video);
            return json == null ? null : json.getBytes(UTF_8);
        } catch (Exception | LinkageError unwritable) {
            // The feed can change a video while it's read here. The rest are still kept.
            return null;
        }
    }

    /**
     * Whether a video means anything a day later. TikTok's own cold start list leaves out LIVEs,
     * stories, ads and the cards it puts between videos too.
     */
    private static boolean worthKeeping(Object item) {
        return item instanceof Aweme && FeedItemsFilter.isPlainVideo((Aweme) item);
    }

    private static void write(List<byte[]> videos, String current, String account) throws IOException {
        File file = file();
        if (file == null) return;
        File part = new File(file.getPath() + ".part");
        synchronized (LOCK) {
            try (OutputStream raw = new FileOutputStream(part);
                 DataOutputStream out = new DataOutputStream(new GZIPOutputStream(raw, 16 * 1024))) {
                out.writeInt(FORMAT);
                out.writeUTF(version());
                out.writeUTF(account);
                out.writeLong(System.currentTimeMillis());
                out.writeUTF(current == null ? "" : current);
                out.writeInt(videos.size());
                for (byte[] video : videos) {
                    out.writeInt(video.length);
                    out.write(video);
                }
            }
            // A start never sees half a list.
            file.delete();
            if (!part.renameTo(file)) {
                part.delete();
                throw new IOException("The list couldn't be put in place");
            }
        }
    }

    /** The file's contents. Throws when it isn't one of these or is cut short. */
    static Saved read(File file) throws IOException {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new FileInputStream(file), 16 * 1024))) {
            if (in.readInt() != FORMAT) throw new IOException("Another format");
            Saved saved = new Saved();
            saved.version = in.readUTF();
            saved.account = in.readUTF();
            saved.at = in.readLong();
            saved.current = in.readUTF();
            int count = in.readInt();
            if (count < 0 || count > ABOVE + BELOW + 1) throw new IOException("Too many videos");
            int room = MOST_BYTES;
            for (int i = 0; i < count; i++) {
                int length = in.readInt();
                if (length < 0 || (room -= length) < 0) throw new IOException("Too long");
                byte[] video = new byte[length];
                in.readFully(video);
                saved.videos.add(new String(video, UTF_8));
            }
            return saved;
        }
    }

    private static void delete() {
        synchronized (LOCK) {
            File file = file();
            if (file == null) return;
            file.delete();
            new File(file.getPath() + ".part").delete();
        }
    }

    /** Out of Android's backup: the list belongs to this phone and to one account. */
    static File file() {
        Context context = Utils.getContext();
        File folder = context == null ? null : context.getNoBackupFilesDir();
        return folder == null ? null : new File(folder, FILE_NAME);
    }

    /** The account the list belongs to, empty when signed out, or null when it can't be told. */
    private static String account() {
        String id = SignedInUser.id();
        return id != null ? id : SignedInUser.confirmedGuest() ? "" : null;
    }

    private static String version() {
        String forTests = versionForTests;
        if (forTests != null) return forTests;
        String name = Utils.getAppVersionName();
        return name == null ? "" : name;
    }

    private static List<String> ids(List<?> videos) {
        List<String> ids = new ArrayList<>();
        if (videos != null) for (Object video : videos) ids.add(id(video));
        return ids;
    }

    private static String id(Object video) {
        Object id = video instanceof Aweme ? ((Aweme) video).getAid() : null;
        return id instanceof String ? (String) id : "";
    }

    /** TikTok's own Gson both ways, the one its feed cache writes and reads a video with. */
    private static Codec codec() throws ReflectiveOperationException {
        Codec forTests = codecForTests;
        if (forTests != null) return forTests;
        Object gson = DramaEpisodes.tiktokGson();
        Method write = toJson(gson.getClass());
        Method read = DramaEpisodes.fromJson(gson.getClass());
        Method mark = Class.forName("com.ss.android.ugc.aweme.feed.model.AwemeBizOptExtKt")
                .getMethod("setAwemeCacheType", Aweme.class, int.class);
        return new Codec() {
            @Override public String write(Object video) throws Exception {
                return (String) write.invoke(gson, video);
            }

            @Override public Object read(String json) throws Exception {
                Object video = read.invoke(gson, json, Aweme.class);
                if (video != null) mark.invoke(null, video, FROM_CACHE);
                return video;
            }
        };
    }

    /** Gson's toJson(Object), found by shape since its name is shortened. */
    static Method toJson(Class<?> type) throws NoSuchMethodException {
        Method found = null;
        for (Method method : type.getMethods()) {
            Class<?>[] parameters = method.getParameterTypes();
            if (method.getReturnType() != String.class || parameters.length != 1 || parameters[0] != Object.class) continue;
            if (found != null) throw new NoSuchMethodException(type.getName() + " has two toJson shapes");
            found = method;
        }
        if (found == null) throw new NoSuchMethodException(type.getName() + " has no toJson");
        return found;
    }

    /** So a test starts as a new process does. */
    static void restartForTests() {
        startOver();
        opening = null;
        closed = false;
        saving = null;
        home = new WeakReference<>(null);
        panel = new WeakReference<>(null);
        front = null;
        lastSaved = null;
        Application app = followed.get();
        if (app != null) app.unregisterActivityLifecycleCallbacks(SCREENS);
        followed = new WeakReference<>(null);
    }
}
