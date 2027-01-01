/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import android.os.SystemClock;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * TikTok's watermark, drawn into a saved video on the phone (#873).
 *
 * <p>TikTok's Save video (LX/1Gyi on 48.4.2) reads the post's {@code transcode} answer. For 0 and 3 it
 * saves the file its server already drew the mark into. For 2 it fetches the clean file and draws
 * the mark here, and for 1 it saves the clean file as it is. The save with the watermark always
 * took {@code Video.downloadAddr}, which has no mark in it for 1 and 2, so "Download with watermark"
 * saved a clean video. For those the clean file goes through the step TikTok uses for 2:
 * {@code IWaterMarkService.waterMark} with a {@code WaterMarkBuilder}. Every name here survives
 * obfuscation except the wrapper round the creator, which is found by its type.
 */
final class TikTokStamp {
    private static final String HOST = "com.ss.android.ugc.aweme.";
    private static final String SERVICES = HOST + "framework.services.PluggableExtentionKt";
    static final String SERVICE = HOST + "services.watermark.IWaterMarkService";
    static final String BUILDER = HOST + "services.watermark.WaterMarkBuilder";
    static final String LISTENER = HOST + "services.watermark.WaterMarkListener";
    static final String SHARE_SERVICE = HOST + "share.ShareDependService";
    /** {@code transcode} for the clean file as it is, and for the mark drawn into it on the phone. */
    private static final int CLEAN = 1, DRAWN = 2;
    /** How long the step may go without a word. Its first run loads TikTok's video tools. */
    static final long QUIET_MS = 90_000L;

    interface Drawer {
        void draw(File source, File output) throws IOException;
    }

    interface Services {
        Object find(Class<?> type) throws ReflectiveOperationException;
    }

    static volatile Drawer drawerForTests;
    static volatile Services servicesForTests;

    private TikTokStamp() {}

    /**
     * Whether the copy TikTok's server offers for this post comes without the mark, so it has to
     * be drawn here: TikTok's own answer says so, there's no such copy, or it's the clean file.
     * {@code asked} is false when only Remove watermark being off asks for the mark. TikTok lets
     * people save their own videos without one, and that stays as it is.
     */
    static boolean needed(Object post, Object video, boolean asked) {
        if (VideoDownloads.urls(VideoDownloads.cleanSource(video)).isEmpty()) return false;
        int mode = mode(post);
        if (!asked && mode == CLEAN && OriginalPhotos.own(post)) return false;
        Object stamped = VideoDownloads.stampedAddress(video);
        if (VideoDownloads.urls(stamped).isEmpty()) return true;
        return mode == CLEAN || mode == DRAWN || sameFile(stamped, Reflect.property(video, "getDownloadNoWatermarkAddr", "downloadNoWatermarkAddr"))
                || sameFile(stamped, Reflect.property(video, "getPlayAddr", "playAddr"));
    }

    /** Whether TikTok's own save would draw the mark into this post's video itself. */
    static boolean tikTokDraws(Object post) {
        return mode(post) == DRAWN;
    }

    /** TikTok's answer as the server sent it. The getter is hooked for Remove watermark. */
    private static int mode(Object post) {
        Object permissions = Reflect.property(post, "getAwemeACLShareInfo", "awemeACLShareInfo");
        Object download = Reflect.property(permissions, "getDownloadGeneral", "downloadGeneral");
        Object mode = Reflect.readField(download, "transcode");
        return mode instanceof Number ? ((Number) mode).intValue() : 0;
    }

    private static boolean sameFile(Object one, Object other) {
        if (one == null || other == null) return false;
        String hash = Reflect.string(one, "getFileHash", "fileHash");
        if (hash != null && !hash.isEmpty() && hash.equals(Reflect.string(other, "getFileHash", "fileHash"))) return true;
        Set<String> paths = paths(one);
        return !Collections.disjoint(paths, paths(other));
    }

    /** An address without its host and signature, which differ between two answers for one file. */
    private static Set<String> paths(Object address) {
        Set<String> paths = new HashSet<>();
        for (String url : VideoDownloads.urls(address)) {
            try {
                String path = URI.create(url).getPath();
                // The play and download routes share one path and name the file in the query.
                if (path != null && path.length() > 1 && !path.endsWith("/play/")) paths.add(path);
            } catch (IllegalArgumentException malformed) {
                Logger.printDebug(() -> "A download address isn't a valid URL");
            }
        }
        return paths;
    }

    /** Draws TikTok's mark into {@code source} and writes {@code output}. Runs on a media worker. */
    static void draw(Object post, Object video, File source, File output, SaveProgress progress) throws IOException {
        MediaBudget.check(null);
        MediaBudget.checkDiskSpace(output.getAbsoluteFile().getParentFile(), source.length());
        // It encodes the whole video again, which can outlast the job's own two minutes.
        MediaBudget.deadline().allowAtLeast(MediaBudget.MOVING_CEILING_MS);
        if (progress != null) progress.stamping(0, -1);
        try {
            Drawer stand = drawerForTests;
            if (stand != null) stand.draw(source, output);
            else run(post, video, source, output, progress);
            if (output.length() <= 0) throw new IOException("TikTok's watermark step wrote no file");
        } finally {
            if (progress != null) progress.captionDone();
        }
    }

    private static void run(Object post, Object video, File source, File output, SaveProgress progress) throws IOException {
        CountDownLatch done = new CountDownLatch(1);
        AtomicInteger error = new AtomicInteger();
        AtomicLong heard = new AtomicLong(SystemClock.elapsedRealtime());
        Object service;
        try {
            Class<?> type = Class.forName(SERVICE);
            service = service(type);
            if (service == null) throw new IOException("TikTok has no watermark service");
            Object builder = builder(post, video, source, output, done, error, heard, progress);
            type.getMethod("prepareDataForI18n", builder.getClass()).invoke(service, builder);
            type.getMethod("waterMark", builder.getClass()).invoke(service, builder);
        } catch (InvocationTargetException thrown) {
            throw new IOException("TikTok's watermark step failed to start", thrown.getCause());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError moved) {
            throw new IOException("TikTok's watermark step isn't where it was", moved);
        }
        boolean finished = false;
        try {
            while (!(finished = done.await(500, TimeUnit.MILLISECONDS))) {
                if (progress != null && progress.isCancelled()) {
                    throw new MediaBudget.StopException("Cancelled while the watermark was drawn",
                            MediaBudget.StopException.Reason.CANCELLED);
                }
                MediaBudget.check(null);
                if (SystemClock.elapsedRealtime() - heard.get() > QUIET_MS) {
                    throw new IOException("TikTok's watermark step went quiet");
                }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while the watermark was drawn", interrupted);
        } finally {
            if (!finished) Reflect.invoke(service, "cancelWaterMark");
        }
        if (error.get() != 0) throw new IOException("TikTok's watermark step failed with " + error.get());
    }

    /** What TikTok's own save fills in for a video it draws the mark into (LX/1Rot on 48.4.2). */
    private static Object builder(Object post, Object video, File source, File output, CountDownLatch done,
            AtomicInteger error, AtomicLong heard, SaveProgress progress) throws ReflectiveOperationException, IOException {
        Class<?> type = Class.forName(BUILDER);
        Object builder = type.getConstructor().newInstance();
        Method parameters = null;
        for (Method method : type.getMethods()) {
            if ("setWaterParams".equals(method.getName()) && method.getParameterTypes().length == 2) parameters = method;
        }
        if (parameters == null) throw new NoSuchMethodException("setWaterParams");
        Object creator = creator(Reflect.property(post, "getAuthor", "author"), parameters.getParameterTypes()[0]);
        if (creator == null) throw new IOException("The post has no creator to write on the video");
        parameters.invoke(builder, creator, video);
        type.getMethod("setAddInterMark", boolean.class).invoke(builder, true);
        type.getMethod("setIsRichEndMode", boolean.class).invoke(builder, true);
        type.getMethod("setSaveType", int.class).invoke(builder, -1);
        type.getMethod("setForceInputResolution", boolean.class).invoke(builder, true);
        type.getMethod("setInputPath", String.class).invoke(builder, source.getAbsolutePath());
        type.getMethod("setOutPath", String.class).invoke(builder, output.getAbsolutePath());
        // The label TikTok writes beside its mark on a video made with AI.
        Object label = Reflect.invoke(Reflect.invoke(post, "getAigcInfo"), "getAIGCLabelType");
        if (label instanceof Integer) type.getField("aigcLabelType").set(builder, label);
        Class<?> listener = Class.forName(LISTENER);
        type.getMethod("setListener", listener).invoke(builder, Proxy.newProxyInstance(listener.getClassLoader(),
                new Class<?>[]{listener}, (proxy, method, arguments) -> {
                    switch (method.getName()) {
                        case "onProgress":
                            heard.set(SystemClock.elapsedRealtime());
                            if (progress != null && !progress.isCancelled()) progress.stamping((Integer) arguments[0], 100);
                            return null;
                        case "onSuccess":
                            done.countDown();
                            return null;
                        case "onError":
                            int code = (Integer) arguments[0];
                            error.compareAndSet(0, code == 0 ? -1 : code);
                            done.countDown();
                            return null;
                        case "onCancel":
                            error.compareAndSet(0, -1);
                            done.countDown();
                            return null;
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == arguments[0];
                        case "toString":
                            return "Hushfeed watermark listener";
                        default:
                            return null;
                    }
                }));
        return builder;
    }

    /** The creator as the mark reads it: the share service's wrapper round a user. */
    private static Object creator(Object author, Class<?> wanted) throws ReflectiveOperationException {
        if (author == null) return null;
        Class<?> type = Class.forName(SHARE_SERVICE);
        Object service = service(type);
        if (service == null) return null;
        List<Method> found = new ArrayList<>();
        for (Method method : type.getMethods()) {
            Class<?>[] taken = method.getParameterTypes();
            if (taken.length == 1 && taken[0].isInstance(author) && wanted.isAssignableFrom(method.getReturnType())) {
                found.add(method);
            }
        }
        if (found.size() != 1) throw new NoSuchMethodException("the creator's wrapper: " + found.size() + " methods");
        return found.get(0).invoke(service, author);
    }

    private static Object service(Class<?> type) throws ReflectiveOperationException {
        Services stand = servicesForTests;
        return stand != null ? stand.find(type)
                : Class.forName(SERVICES).getMethod("pluggableSpi", Class.class).invoke(null, type);
    }
}
