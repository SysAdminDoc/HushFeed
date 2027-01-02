/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import android.content.Context;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Several posts saved one after another as one bounded run (#27): the picks from a profile grid.
 *
 * <p>The run is one job in the media queue, so it waits its turn like any other save, and one
 * {@link SaveProgress} file-count row follows it with "Saving 3 of 12" and Cancel. Cancel lets
 * the post under way finish and leaves the rest. A post that fails is skipped and the next one
 * still saves; a refusal from the disk or the clock ends the run with its reason. The result is
 * one banner that says what came of it.
 *
 * <p>Each post is saved the way Download saves it with the chosen quality: the clean file when
 * Remove watermark is on (TikTok's own when it is off and the quality is Automatic), its sound
 * put back in when the rendition carries it separately, or left out with Save videos without
 * sound. A photo post saves every photo at full size, each Live Photo as its own MP4 (PR #701),
 * or as one video with Save photo posts as a video on, as a single download does; with that
 * switch on, several picked photo posts with no Live Photo can also go out together as one video
 * (#430, {@link Joined}). With Check for already-saved videos on, a
 * video or photo post saved here before is counted and left alone, and a post this run saves is
 * remembered.
 * Each video brings what its switches ask for, as a single save does ({@link Extras}): tags and a
 * caption in the file, and its details, sound and subtitles beside it. A post that lands without
 * one of them still counts as saved, and the banner says so once.
 */
final class BatchSave {
    /** The queue label, which is also the kind the start after a closed TikTok names. */
    static final String LABEL = "picked videos";

    /** What came of one post. */
    enum Result { SAVED, ALREADY_SAVED }

    /** Saves one post, or throws to skip it. The tests put a fake in its place. */
    interface Saver {
        Result save(Context app, Object post, MediaFileWriter.Saved[] last) throws IOException;
    }

    static volatile Saver saverForTests;
    /** Set while a run on this thread has saved a post without something its switches asked for. */
    private static final ThreadLocal<Boolean> MISSING = new ThreadLocal<>();

    private BatchSave() {
    }

    /** Queues the run. False when it couldn't start: no posts, no permission or a full queue. */
    static boolean start(Context context, List<Object> posts) {
        return start(context, posts, false, false);
    }

    /**
     * As {@link #start(Context, List)}, with {@code joinPhotos} saving the picked photo posts as
     * one video (#430) where the first of them was picked, and everything else one per post.
     */
    static boolean start(Context context, List<Object> posts, boolean joinPhotos) {
        return start(context, posts, false, joinPhotos);
    }

    /**
     * The stories picked in {@link StoryPicker} as one run (#393), each video taken the way a
     * single story save takes it ({@link #storySource}).
     */
    static boolean startStories(Context context, List<Object> stories) {
        return start(context, stories, true, false);
    }

    /** Photo posts saved as one video in a run (#430), in the order they were picked. */
    static final class Joined {
        final List<Object> posts;

        Joined(List<Object> posts) {
            this.posts = Collections.unmodifiableList(new ArrayList<>(posts));
        }
    }

    /** Whether a post can go into a joined video: a photo post with no live photo in it. */
    static boolean joinable(Object post) {
        return Reflect.property(post, "getPhotoModeImageInfo", "photoModeImageInfo") != null
                && !OriginalPhotos.anyChosenIsLive(post, null);
    }

    static int joinableCount(List<?> posts) {
        int count = 0;
        for (Object post : posts) if (joinable(post)) count++;
        return count;
    }

    /**
     * The run's items with the joinable photo posts gathered into one {@link Joined} where the
     * first of them was, and every other post left where it was. Fewer than two to join leaves
     * the list as it is.
     */
    static List<Object> joined(List<Object> posts) {
        if (joinableCount(posts) < 2) return posts;
        List<Object> items = new ArrayList<>();
        List<Object> photos = new ArrayList<>();
        int at = -1;
        for (Object post : posts) {
            if (!joinable(post)) {
                items.add(post);
                continue;
            }
            if (at < 0) {
                at = items.size();
                items.add(null);
            }
            photos.add(post);
        }
        items.set(at, new Joined(photos));
        return Collections.unmodifiableList(items);
    }

    /** A run picked in a profile, Liked, Favorites or Reposts grid, which takes up to {@link GridPicker#MAX_PROFILE_PICKED}. */
    static boolean startGrid(Context context, List<Object> posts, boolean joinPhotos) {
        return start(context, posts, false, joinPhotos, GridPicker.MAX_PROFILE_PICKED);
    }

    private static boolean start(Context context, List<Object> posts, boolean stories, boolean joinPhotos) {
        return start(context, posts, stories, joinPhotos, GridPicker.MAX_PICKED);
    }

    private static boolean start(Context context, List<Object> posts, boolean stories, boolean joinPhotos,
            int maxPosts) {
        if (context == null || posts == null || posts.isEmpty()) return false;
        if (android.os.Build.VERSION.SDK_INT < 29
                && context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Utils.showToastLong(L10n.t("None of the picked videos could be saved. Try again."));
            return false;
        }
        // List.copyOf is API 30; the payload's floor is 23.
        List<Object> picked = Collections.unmodifiableList(
                new ArrayList<>(posts.subList(0, Math.min(posts.size(), maxPosts))));
        List<Object> snapshot = joinPhotos && !stories ? joined(picked) : picked;
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        Saver saver = saverForTests != null ? saverForTests
                : stories ? BatchSave::saveStory : BatchSave::saveOne;
        SaveProgress progress = SaveProgress.queuedFiles(snapshot.size());
        MediaJobScheduler.Job job = progress.submit(LABEL, null, snapshot.size(),
                () -> run(app, snapshot, saver, progress), null);
        return job != null;
    }

    /** The run itself, on a media worker. */
    static void run(Context app, List<Object> posts, Saver saver, SaveProgress progress) {
        int[] already = {0};
        MediaFileWriter.Saved[] last = {null};
        startCounting();
        try {
            SaveProgress.Outcome outcome = progress.run(index -> {
                if (saver.save(app, posts.get(index), last) == Result.ALREADY_SAVED) {
                    already[0]++;
                    // Nothing was written for it, but it isn't a file this run lost either.
                    SaveRecords.countedWithoutFile();
                }
            });
            if (outcome.saved == 0 && outcome.cancelled == 0 && outcome.stop == SaveProgress.Stop.NONE) {
                Utils.showToastLong(L10n.t("None of the picked videos could be saved. Try again."));
                return;
            }
            String notice = message(app, outcome, already[0], anyPhotos(posts));
            if (last[0] != null && last[0].inVault) notice += "\n" + L10n.t("Locked vault");
            SaveNotice.saved(withMissing(notice), last[0]);
        } catch (RuntimeException failure) {
            Logger.printException(() -> "The picked videos run failed", failure);
            Utils.showToastLong(L10n.t("None of the picked videos could be saved. Try again."));
        }
    }

    /**
     * What the banner says: how many this run saved, and on a line of its own how many were
     * saved here before. A run cut short gives the count of what's in the gallery, the
     * already-saved ones included, and why the rest aren't.
     */
    static String message(Context context, SaveProgress.Outcome outcome, int already) {
        return message(context, outcome, already, false);
    }

    /** As above, counting posts rather than videos when the run had photo posts in it. */
    private static String message(Context context, SaveProgress.Outcome outcome, int already, boolean photos) {
        String before = already <= 0 ? null : L10n.quantity(context, already, "One was already saved",
                "%1$s were already saved", String.valueOf(already));
        if (!outcome.complete()) {
            String said = SaveProgress.message(outcome, "");
            return before == null ? said : said + "\n" + before;
        }
        int fresh = outcome.saved - Math.max(0, already);
        if (fresh <= 0) return before;
        String saved = photos
                ? L10n.quantity(context, fresh, "Saved one post", "Saved %1$s posts", String.valueOf(fresh))
                : L10n.quantity(context, fresh, "Saved one video", "Saved %1$s videos", String.valueOf(fresh));
        return before == null ? saved : saved + "\n" + before;
    }

    /** Whether to count posts: a photo post is no video, but several joined into one are one video. */
    private static boolean anyPhotos(List<Object> posts) {
        boolean photos = false;
        for (Object post : posts) {
            if (post instanceof Joined) return false;
            if (Reflect.property(post, "getPhotoModeImageInfo", "photoModeImageInfo") != null) photos = true;
        }
        return photos;
    }

    /** Forgets what an earlier run on this thread left out. Each run calls it first. */
    static void startCounting() {
        MISSING.remove();
    }

    /** {@code said}, with a line more when a post landed without something its switches asked for. */
    static String withMissing(String said) {
        return Boolean.TRUE.equals(MISSING.get())
                ? said + "\n" + L10n.t("Some saves are missing their caption, details, sound or subtitles") : said;
    }

    /** The real saver: a photo post's photos, or the video. */
    static Result saveOne(Context app, Object post, MediaFileWriter.Saved[] last) throws IOException {
        return saveOne(app, post, last, false);
    }

    /** The saver for a run of stories: as {@link #saveOne}, with each video from {@link #storySource}. */
    static Result saveStory(Context app, Object story, MediaFileWriter.Saved[] last) throws IOException {
        return saveOne(app, story, last, true);
    }

    private static Result saveOne(Context app, Object post, MediaFileWriter.Saved[] last, boolean story)
            throws IOException {
        if (post instanceof Joined) return saveJoined(app, (Joined) post, last);
        String id = Reflect.string(post, "getAid", "aid");
        if (id == null) throw new IOException("A picked post has no id");
        // Subscriber-only or DRM-sourced: left out of the run before anything is fetched (#544).
        PlayableVideo.checkMarkers(post);
        boolean checkSaved = Settings.CHECK_SAVED_VIDEOS.get();
        if (Reflect.property(post, "getPhotoModeImageInfo", "photoModeImageInfo") != null) {
            if (checkSaved && SavedVideoArchive.find(app, id) != null) return Result.ALREADY_SAVED;
            long photoGeneration = SavedVideoArchive.generation();
            MediaFileWriter.Saved first;
            // As a single save does: Save photo posts as a video makes the video, not the photos.
            // A live photo stays with the photos, as it stays with TikTok's own save.
            if (SlideshowVideo.enabled() && !OriginalPhotos.anyChosenIsLive(post, null)) {
                // A single save of the same post's video is under way; this one would race it.
                if (SlideshowVideo.saving(id)) throw new IOException("This post is already being saved as a video");
                first = SlideshowVideo.makeForRun(app, post);
                last[0] = first;
            } else {
                first = savePhotos(app, post, last, DownloadFilenameFormatter.destinationPath(post, true));
            }
            if (checkSaved) SavedVideoArchive.rememberQuietly(app, id, first, photoGeneration);
            return Result.SAVED;
        }
        if (checkSaved && !VideoStore.privateSave(app) && SavedVideoArchive.find(app, id) != null) return Result.ALREADY_SAVED;
        // A single save of the same video is under way; this one would race it for the file.
        if (VideoDownloads.saving(id)) throw new IOException("This video is already being saved");
        long generation = SavedVideoArchive.generation();

        Object video = Reflect.property(post, "getVideo", "video");
        String quality = Settings.DOWNLOAD_VIDEO_QUALITY.get();
        boolean muted = Settings.DOWNLOAD_WITHOUT_SOUND.get();
        Source source = story ? storySource(video, quality, muted) : source(video, quality, muted);
        // A drama episode the account hasn't unlocked comes with no video and stops here (#463).
        if (source.video.isEmpty()) throw new IOException("This video isn't available as a complete file");
        MediaFileWriter.Saved saved = fetchVideo(app, post, source,
                DownloadFilenameFormatter.destinationPath(post, false), false);
        last[0] = saved;
        if (checkSaved && !saved.inVault) {
            try {
                SavedVideoArchive.remember(app, id, saved, generation);
            } catch (RuntimeException failure) {
                Logger.printException(() -> "Could not remember a video saved in a run", failure);
            }
        }
        return Result.SAVED;
    }

    /**
     * One post of a whole profile save (#549), into {@code folder} at {@code quality}: the video
     * as {@link #saveOne} takes it, or every photo of a photo post at full size, so the folder
     * holds the post itself whatever Save photo posts as a video says. Nothing is looked up in
     * or added to the record of saved posts, so the folder gets every post asked for.
     */
    static void saveInto(Context app, Object post, MediaFileWriter.Saved[] last, String quality, String folder)
            throws IOException {
        String id = Reflect.string(post, "getAid", "aid");
        if (id == null) throw new IOException("A profile post has no id");
        PlayableVideo.checkMarkers(post);
        if (Reflect.property(post, "getPhotoModeImageInfo", "photoModeImageInfo") != null) {
            savePhotos(app, post, last, folder);
            return;
        }
        if (VideoDownloads.saving(id)) throw new IOException("This video is already being saved");
        Source source = source(Reflect.property(post, "getVideo", "video"), quality,
                Settings.DOWNLOAD_WITHOUT_SOUND.get());
        if (source.video.isEmpty()) throw new IOException("This video isn't available as a complete file");
        last[0] = fetchVideo(app, post, source, folder, true);
    }

    /**
     * What the switches ask a saved video to bring with it, read as its turn comes. A video headed
     * for the locked vault goes in with nothing beside it.
     */
    private static final class Extras {
        /** What the details file, the tags and the caption say, or null when none is wanted. */
        final DownloadDetails facts;
        final boolean details;
        final boolean tags;
        final boolean caption;
        final List<SubtitleDownloads.Track> subtitles;
        /** The sound file's name, or null when none is wanted. */
        final String sound;

        Extras(Context app, Object post) {
            boolean vault = VideoStore.privateSave(app);
            details = !vault && Settings.DOWNLOAD_DETAILS.get();
            tags = Settings.DOWNLOAD_TAGS.get();
            caption = Settings.DOWNLOAD_BURN_CAPTION.get();
            facts = details || tags || caption
                    ? new DownloadDetails(post, Settings.DOWNLOAD_DETAILS_JSON.get()) : null;
            subtitles = vault ? Collections.<SubtitleDownloads.Track>emptyList()
                    : VideoDownloads.captions(Reflect.property(post, "getVideo", "video"));
            sound = !vault && AudioDownloads.enabled()
                    ? DownloadFilenameFormatter.formatSelectedAudioName(post) : null;
        }
    }

    /**
     * The video and any separate sound fetched, put together and published in {@code destination}
     * with its {@link Extras}. Android keeps text files out of some folders, so a video with one
     * beside it goes where a single save puts the pair. {@code oneFolder} keeps a whole profile
     * together, which already has a folder a details file can sit in.
     */
    private static MediaFileWriter.Saved fetchVideo(Context app, Object post, Source source, String destination,
            boolean oneFolder) throws IOException {
        Extras extras = new Extras(app, post);
        String name = VideoDownloads.pairedName(DownloadFilenameFormatter.formatSelectedVideoName(post),
                extras.details ? extras.facts : null, extras.subtitles);
        String path = extras.details ? DownloadDetails.pairedPath(destination)
                : oneFolder || extras.subtitles.isEmpty() ? destination : SubtitleDownloads.pairedPath(destination);
        List<File> temporary = new ArrayList<>();
        try {
            File picture = temp(app, temporary);
            RemoteMedia.fetch(source.video, picture, RemoteMedia.Kind.VIDEO);
            PlayableVideo.check(picture);
            File result = picture;
            File sound = null;
            if (!source.audio.isEmpty()) {
                sound = temp(app, temporary);
                RemoteMedia.fetch(source.audio, sound, RemoteMedia.Kind.VIDEO);
                result = temp(app, temporary);
                TrackMuxer.combine(picture, sound, result);
            } else if (source.stripSound) {
                result = temp(app, temporary);
                TrackMuxer.videoOnly(picture, result);
            }
            // Before the tags, so they land on the file that's published.
            if (extras.caption && CaptionBurner.hasText(extras.facts.creator(), extras.facts.caption())) {
                File written = temp(app, temporary);
                if (CaptionBurner.burnOrKeep(result, written, extras.facts.creator(), extras.facts.caption(), null, false)) {
                    result = written;
                } else {
                    MISSING.set(true);
                }
            }
            if (extras.tags) result = VideoDownloads.tagged(app, temporary, result, Mp4Tags.of(extras.facts));
            MediaFileWriter.Saved saved = MediaDates.publish(app, result, name, "video/mp4", path, true,
                    MediaDates.timeToStamp(post));
            if (!saved.inVault) saveBeside(app, extras, source, saved, sound == null ? picture : sound, path, temporary);
            return saved;
        } finally {
            for (File file : temporary) if (!MediaCache.delete(file)) Logger.printInfo(() -> "Could not remove a run's temporary file");
        }
    }

    /** One file beside a saved video. */
    private interface Beside {
        void save() throws IOException;
    }

    /**
     * The details, the sound and the subtitles beside a video that has landed. None of them can
     * take the video back, so one that fails is only noted. When it was the disk, the clock or
     * Cancel, the next post meets the same answer and ends the run.
     */
    private static void saveBeside(Context app, Extras extras, Source source, MediaFileWriter.Saved saved,
            File heard, String path, List<File> temporary) {
        if (extras.details) beside("details", () -> extras.facts.save(app, saved, path));
        if (extras.sound != null) beside("sound", () -> {
            File sound = heard;
            if (!source.apart.isEmpty()) {
                sound = temp(app, temporary);
                RemoteMedia.fetch(source.apart, sound, RemoteMedia.Kind.VIDEO);
            }
            if (!AudioDownloads.write(app, extras.sound, sound, path, false)) throw new IOException("The sound was not saved");
        });
        for (SubtitleDownloads.Track track : extras.subtitles) {
            beside("subtitles", () -> SubtitleDownloads.saveOne(app, track, saved.name, path));
        }
    }

    private static void beside(String what, Beside file) {
        // The run's record counts posts, so a file beside one mustn't take a post's place in it.
        SaveRecords.Record outer = SaveRecords.enter(null);
        try {
            file.save();
        } catch (IOException | RuntimeException failure) {
            MISSING.set(true);
            Logger.printException(() -> "A video of a run was saved without its " + what, failure);
        } finally {
            SaveRecords.exit(outer);
        }
    }

    /**
     * The picked photo posts as one video (#430). It isn't any one post's video, so it's left out
     * of the record of saved posts, and each post can still be saved on its own later.
     */
    private static Result saveJoined(Context app, Joined joined, MediaFileWriter.Saved[] last) throws IOException {
        for (Object post : joined.posts) {
            String id = Reflect.string(post, "getAid", "aid");
            // A single save of one of them is under way; the two would race for its photos.
            if (id != null && SlideshowVideo.saving(id)) throw new IOException("A picked post is already being saved as a video");
            PlayableVideo.checkMarkers(post);
        }
        last[0] = SlideshowVideo.makeJoined(app, joined.posts);
        return Result.SAVED;
    }

    /** Where one video comes from: its addresses, its separate sound's, and whether to strip the sound. */
    static final class Source {
        final List<String> video;
        final List<String> audio;
        final boolean stripSound;
        /** The sound a muted, picture-only rendition left behind, for a sound file beside it. */
        final List<String> apart;

        Source(List<String> video, List<String> audio, boolean stripSound) {
            this(video, audio, stripSound, Collections.<String>emptyList());
        }

        Source(List<String> video, List<String> audio, boolean stripSound, List<String> apart) {
            this.video = video;
            this.audio = audio;
            this.stripSound = stripSound;
            this.apart = apart;
        }
    }

    /**
     * The rendition Download would take for {@code quality} (TikTok's file on Automatic, unless a
     * taller one is listed), with its separate sound when the rendition is picture only and the
     * sound is wanted. A picture-only rendition whose sound can't be found has no complete file,
     * so it comes back empty.
     */
    static Source source(Object video, String quality, boolean muted) {
        Object gear = VideoDownloads.selectedGear(video, quality, false);
        if (gear == null) {
            List<String> urls = VideoDownloads.automaticUrls(video);
            return new Source(urls, Collections.<String>emptyList(), muted && !urls.isEmpty());
        }
        List<String> urls = VideoDownloads.urls(Reflect.property(gear, "getPlayAddr", "playAddr"));
        boolean dash = Boolean.TRUE.equals(Reflect.invoke(video, "hasDashBitrate"));
        if (!dash) return new Source(urls, Collections.<String>emptyList(), muted && !urls.isEmpty());
        if (muted) return new Source(urls, Collections.<String>emptyList(), false, VideoDownloads.audioUrls(video, gear));
        List<String> audio = VideoDownloads.audioUrls(video, gear);
        if (audio.isEmpty()) return new Source(Collections.<String>emptyList(), audio, false);
        return new Source(urls, audio, false);
    }

    /**
     * Where one story of a run comes from, as a single story save takes it. On Automatic that's
     * the tallest rendition other players open ({@link VideoDownloads#storyBest}), since the
     * file TikTok lists for a story can be a shorter copy than the one on screen (#155). A chosen
     * quality, or a story with nothing ranked, takes {@link #source}. Last comes whatever address
     * the story carries, clean before streamed before stamped, as the single save falls back to.
     */
    static Source storySource(Object video, String quality, boolean muted) {
        if ("auto".equals(quality)) {
            Object best = VideoDownloads.storyBest(video);
            List<String> urls = best == null ? Collections.<String>emptyList()
                    : VideoDownloads.urls(Reflect.property(best, "getPlayAddr", "playAddr"));
            if (!urls.isEmpty()) return new Source(urls, Collections.<String>emptyList(), muted);
        }
        Source chosen = source(video, quality, muted);
        if (!chosen.video.isEmpty()) return chosen;
        List<String> carried = StoryDownloads.videoSource(video).urls;
        return new Source(carried, Collections.<String>emptyList(), muted && !carried.isEmpty());
    }

    /**
     * Every photo of a photo post at full size, as Download original photos saves them, with a
     * Live Photo's moving part saved as its own MP4 in the photo's place (PR #701).
     *
     * @return the first photo that landed, which the record of saved posts opens
     */
    private static MediaFileWriter.Saved savePhotos(Context app, Object post, MediaFileWriter.Saved[] last,
            String destination) throws IOException {
        List<List<String>> clips = SlideshowVideo.clips(post);
        List<List<String>> photos = OriginalPhotos.sources(post, clips);
        if (photos.isEmpty()) throw new IOException("The original photos aren't available");
        long time = MediaDates.timeToStamp(post);
        boolean withDetails = Settings.DOWNLOAD_DETAILS.get();
        String path = withDetails ? DownloadDetails.pairedPath(destination) : destination;
        List<Integer> landed = new ArrayList<>();
        MediaFileWriter.Saved first = null;
        for (int i = 0; i < photos.size(); i++) {
            landed.add(i);
            MediaBudget.checkDiskSpace(app.getCacheDir(), -1L);
            List<String> clip = i < clips.size() ? clips.get(i) : Collections.<String>emptyList();
            if (clip.isEmpty() && OriginalPhotos.hasLivePhotoVideo(post, i)) {
                // A Live Photo whose moving part has no address TikTok's server shape allows: the
                // post fails rather than going out as stills only (PR #701).
                throw new IOException("Live Photo " + (i + 1) + " has no downloadable video address");
            }
            if (!clip.isEmpty()) {
                String name = DownloadFilenameFormatter.formatOriginalPhotoName(post, i + 1, "mp4");
                last[0] = saveLiveClip(app, name, clip, path, time);
            } else {
                if (photos.get(i).isEmpty()) throw new IOException("Original photo " + (i + 1) + " isn't available");
                File temp = MediaCache.createTempFile(app, "original-photo-", ".tmp");
                try {
                    String extension = PhotoToJpeg.convert(app, temp,
                            RemoteMedia.fetch(photos.get(i), temp, RemoteMedia.Kind.IMAGE));
                    String mime = "jpg".equals(extension) ? "image/jpeg" : "image/" + extension;
                    String named = DownloadFilenameFormatter.formatOriginalPhotoName(post, i + 1, "tmp");
                    String name = named.substring(0, named.lastIndexOf('.') + 1) + extension;
                    last[0] = MediaDates.publish(app, temp, name, mime, path, false, time);
                } finally {
                    if (!MediaCache.delete(temp)) Logger.printInfo(() -> "Could not remove a run's photo temporary file");
                }
            }
            if (first == null) first = last[0];
        }
        if (withDetails) beside("details", () -> {
            if (!OriginalPhotos.Sidecar.of(post, Settings.DOWNLOAD_DETAILS_JSON.get(), landed, path).write(app, landed)) {
                throw new IOException("The details file was not saved");
            }
        });
        return first;
    }

    /**
     * A Live Photo's moving part (or a video item of a photo post), saved as its own MP4 under the
     * photo's numbered name, the way TikTok's own save of that photo takes the video over the still.
     */
    static MediaFileWriter.Saved saveLiveClip(Context app, String name, List<String> clip,
            String path, long time) throws IOException {
        File temp = MediaCache.createTempFile(app, "original-live-photo-", ".mp4");
        try {
            RemoteMedia.fetch(clip, temp, RemoteMedia.Kind.VIDEO);
            PlayableVideo.check(temp);
            return MediaDates.publish(app, temp, name, "video/mp4", path, true, time);
        } finally {
            if (!MediaCache.delete(temp)) Logger.printInfo(() -> "Could not remove a run's Live Photo temporary file");
        }
    }

    private static File temp(Context context, List<File> files) throws IOException {
        File file = MediaCache.createTempFile(context, "picked-video-", ".mp4");
        files.add(file);
        return file;
    }
}
