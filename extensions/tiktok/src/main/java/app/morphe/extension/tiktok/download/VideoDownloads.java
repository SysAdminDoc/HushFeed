/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.download;

import android.content.Context;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;

final class VideoDownloads {
    private static final Set<String> ACTIVE = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    /** The videos whose already-saved choice is on screen, a subset of {@link #ACTIVE}. */
    private static final Set<String> ASKING = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    private VideoDownloads() {}

    /**
     * One save of a video, into the row that follows it. Not Consumer: java.util.function arrived
     * at API 24 and D8 can't backport a type, so on Android 6 every save through here threw
     * NoClassDefFoundError with the video's id still held. Lint doesn't flag it.
     */
    private interface Save {
        void accept(SaveProgress progress);
    }

    /**
     * The rendition a download takes: the chosen quality, or on Automatic the highest when
     * captions need a file of our own, or one taller than TikTok's file
     * ({@link #tallerThanTikToksFile}); null leaves the save to TikTok. Read from every rendition
     * TikTok received ({@link QualitySelector#rawGears}).
     */
    static Object selectedGear(Object video, String quality, boolean withCaptions) {
        // Every listed playback rendition is clean, even when subtitles need a local file.
        if (!DownloadsPatch.shouldRemoveWatermark()) return null;
        Object rates = QualitySelector.rawGears(video);
        if (!(rates instanceof List<?>)) return null;
        if (!"auto".equals(quality)) return QualitySelector.chooseForFile(video, (List<?>) rates, quality);
        return withCaptions ? QualitySelector.chooseForFile(video, (List<?>) rates, "highest") : tallerThanTikToksFile(video);
    }

    /**
     * The rendition an Automatic save takes in place of TikTok's file: the tallest other players
     * open, when it's taller than TikTok's. TikTok's clean address is often its 720p H.264 copy
     * with a 1080p HEVC listed beside it (#240). Null with the watermark kept, since only TikTok's
     * stamped copy has the mark, when TikTok's height is unknown and the rendition isn't past the
     * usual 720p (so an unknown file is never swapped for a shorter one), and for split tracks with
     * no sound to pair, which would turn a save that works into a refusal.
     */
    private static Object tallerThanTikToksFile(Object video) {
        if (!DownloadsPatch.shouldRemoveWatermark()) return null;
        Object gear = storyGear(video);
        if (gear == null || !videoAddress(gear)) return null;
        if (QualitySelector.ownHeight(video) <= 0 && QualitySelector.heightOf(gear) <= QualitySelector.TALL_ENOUGH) return null;
        boolean dash = Boolean.TRUE.equals(Reflect.invoke(video, "hasDashBitrate"));
        if (dash && !Settings.DOWNLOAD_WITHOUT_SOUND.get() && audioUrls(video, gear).isEmpty()) return null;
        return gear;
    }

    /** With the already-saved check on every video Download is this save's, and so is its cover. */
    static boolean savesTheCover() {
        return Settings.CHECK_SAVED_VIDEOS.get();
    }

    /** The pick that is TikTok's own file, for {@link #startPicked}. */
    static final Object AUTOMATIC = new Object();
    static final Object WATERMARKED = new Object();
    static final Object CLEAN = new Object();

    static boolean start(Object aweme, Context context) {
        return start(aweme, context, true);
    }

    /**
     * {@code withCover} is false for a story's save, which goes through here too and has never
     * made a cover.
     */
    static boolean start(Object aweme, Context context, boolean withCover) {
        return start(aweme, context, withCover, null);
    }

    /**
     * {@link #start} from TikTok's own save, which carries on by itself on false. A video TikTok
     * draws its watermark into on the phone is left to it when nothing else is asked of the save.
     */
    static boolean startForTikTok(Object aweme, Context context) {
        return start(aweme, context, true, null, true);
    }

    /**
     * The save at a rendition picked for it ({@link QualityChoice}), or {@link #AUTOMATIC}.
     * TikTok's own save has already stood aside for the choice, so this one never hands back to
     * it: true unless it couldn't start at all.
     */
    static boolean startPicked(Object aweme, Context context, Object pick) {
        return start(aweme, context, true, pick);
    }

    /**
     * The rendition a story's Automatic save takes: the tallest other players open, or null when
     * TikTok's clean address is as tall or the video lists none. A story has no TikTok save to
     * defer to, and the address it fell back to is whichever rendition the player streamed, often
     * far below the tallest (#155).
     */
    static Object storyGear(Object video) {
        if (!DownloadsPatch.shouldRemoveWatermark() && !urls(stampedAddress(video)).isEmpty()) return null;
        Object rates = QualitySelector.rawGears(video);
        if (!(rates instanceof List<?>)) return null;
        Object gear = QualitySelector.chooseForFile(video, (List<?>) rates, "highest");
        return gear != null && QualitySelector.ownHeight(video) < QualitySelector.heightOf(gear) ? gear : null;
    }

    /**
     * The best file a story's Automatic save can be made from: the rendition TikTok's story player
     * streams, or anything better that other players open. Every candidate the story carries is
     * ranked together, so the result is never shorter than what the player shows when the player's
     * pick is a codec other players open:
     *
     * <ul>
     *   <li>each gear in the raw rendition list (H.264 or HEVC; ByteVC2 only TikTok decodes),</li>
     *   <li>the Video's own H.264 and HEVC play addresses,</li>
     *   <li>the clean download address.</li>
     * </ul>
     *
     * Taller wins, then the larger file at that height (the same story at the same height, so more
     * bytes are more bits), then the higher listed bitrate. On 47.5.3 the story player can stream
     * a 1080p HEVC gear while the clean address is a 720p H.264 copy. Null for a DASH story, which
     * has its own path, for a story with no duration (a photo story whose play address is its
     * music), or when nothing usable is listed.
     */
    static Object storyBest(Object video) {
        if (!DownloadsPatch.shouldRemoveWatermark() && !urls(stampedAddress(video)).isEmpty()) return null;
        if (video == null) return null;
        if (Boolean.TRUE.equals(Reflect.invoke(video, "hasDashBitrate"))) return null;
        // A photo story carries its music as the Video's play address and lists no duration.
        Object duration = Reflect.invoke(video, "getDuration");
        if (duration instanceof Number && ((Number) duration).intValue() <= 0) return null;
        List<Object> candidates = new ArrayList<>();
        Object rates = QualitySelector.rawGears(video);
        if (rates instanceof List<?>) {
            for (Object gear : (List<?>) rates) {
                if (QualitySelector.hasUsableAddress(gear) && QualitySelector.playable(gear)
                        && videoAddress(gear)) candidates.add(gear);
            }
        }
        for (QualitySelector.SourceGear source : QualitySelector.sources(video)) {
            if (source.getPlayAddr() != null && QualitySelector.hasUsableAddress(source)
                    && videoAddress(source)) candidates.add(source);
        }
        Object clean = Reflect.property(video, "getDownloadNoWatermarkAddr", "downloadNoWatermarkAddr");
        if (clean != null) {
            QualitySelector.SourceGear cleanGear = new QualitySelector.SourceGear("download_no_watermark", clean, 0);
            if (QualitySelector.hasUsableAddress(cleanGear) && videoAddress(cleanGear)) candidates.add(cleanGear);
        }
        Object best = null;
        for (Object candidate : candidates) {
            if (best == null || storyBetter(candidate, best)) best = candidate;
        }
        if (best != null) {
            Object chosen = best;
            Logger.printInfo(() -> "[Story save] " + candidates.size() + " candidates, saving "
                    + QualitySelector.describe(chosen) + " codec=" + QualitySelector.codec(chosen)
                    + " size=" + QualitySelector.size(chosen));
        }
        return best;
    }

    /**
     * Whether a candidate's address is a video file other players open: not an audio track, and
     * not a ByteVC2 file filed under another name (its key names the codec it holds).
     */
    private static boolean videoAddress(Object gear) {
        Object address = Reflect.property(gear, "getPlayAddr", "playAddr");
        String key = Reflect.string(address, "getUrlKey", "urlKey");
        if (key != null && key.contains("bytevc2")) return false;
        List<String> list = urls(address);
        String first = list.isEmpty() ? "" : list.get(0);
        return !first.contains(".mp3") && !first.contains("mime_type=audio");
    }

    /**
     * A story's save on Automatic at {@link #storyBest}, with the progress row, details, tags and
     * the other switches the save honors. False when another quality is set (that save keeps
     * {@link #start}'s choice), on a photo story, or when no rendition is usable, so the story's
     * older paths run.
     */
    static boolean startStoryBest(Object aweme, Context context) {
        if (!"auto".equals(Settings.DOWNLOAD_VIDEO_QUALITY.get())) return false;
        if (Reflect.property(aweme, "getPhotoModeImageInfo", "photoModeImageInfo") != null) return false;
        if (!OriginalPhotos.sources(aweme).isEmpty()) return false;
        Object best = storyBest(Reflect.property(aweme, "getVideo", "video"));
        if (best == null || urls(Reflect.property(best, "getPlayAddr", "playAddr")).isEmpty()) return false;
        return start(aweme, context, false, best);
    }

    private static boolean storyBetter(Object candidate, Object current) {
        int a = QualitySelector.heightOf(candidate), b = QualitySelector.heightOf(current);
        if (a != b) return a > b;
        long sizeA = QualitySelector.size(candidate), sizeB = QualitySelector.size(current);
        if (sizeA != sizeB) return sizeA > sizeB;
        return gearBitrate(candidate) > gearBitrate(current);
    }

    private static long gearBitrate(Object gear) {
        if (gear instanceof QualitySelector.SourceGear) return 0;
        Object rate = Reflect.property(gear, "getBitRate", "bitRate");
        return rate instanceof Number ? ((Number) rate).longValue() : 0;
    }

    /**
     * A story's save at {@link #storyGear}. False, with nothing said, when that rendition can't
     * make a complete file, so the story's own save runs from its addresses instead.
     */
    static boolean startStory(Object aweme, Context context, Object gear) {
        if (gear == null || urls(Reflect.property(gear, "getPlayAddr", "playAddr")).isEmpty()) return false;
        Object video = Reflect.property(aweme, "getVideo", "video");
        boolean dash = Boolean.TRUE.equals(Reflect.invoke(video, "hasDashBitrate"));
        if (dash && !Settings.DOWNLOAD_WITHOUT_SOUND.get() && audioUrls(video, gear).isEmpty()) return false;
        return start(aweme, context, false, gear);
    }

    /** Whether a save of this video holds it, from its wait in line to its end. */
    static boolean saving(String id) {
        return ACTIVE.contains(id);
    }

    /** What a press on a video whose save holds it is told. */
    static String busyMessage(String id) {
        return ASKING.contains(id) ? L10n.t("The saved-video choice is still open")
                : MediaJobScheduler.busyMessage("video " + id);
    }

    /** The subtitle tracks a save of this video writes beside it. */
    static List<SubtitleDownloads.Track> captions(Object video) {
        return SettingsStatus.subtitleToolsEnabled && Settings.DOWNLOAD_SUBTITLES.get()
                ? SubtitleDownloads.tracks(video, Settings.SUBTITLE_LANGUAGE.get(), Locale.getDefault())
                : Collections.emptyList();
    }

    /**
     * The address the picker's Automatic row fetches: the highest rendition when captions need a
     * file of our own, otherwise TikTok's file, as its label says.
     */
    static Object automaticSource(Object video) {
        Object gear = captions(video).isEmpty() ? null : selectedGear(video, "auto", true);
        return gear != null ? Reflect.property(gear, "getPlayAddr", "playAddr") : automaticAddress(video);
    }

    private static boolean start(Object aweme, Context context, boolean withCover, Object pick) {
        return start(aweme, context, withCover, pick, false);
    }

    private static boolean start(Object aweme, Context context, boolean withCover, Object pick, boolean fromTikTok) {
        if (context == null) return false;
        boolean vault = VideoStore.privateSave(context);
        if (!vault && android.os.Build.VERSION.SDK_INT < 29
                && context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) return false;
        Object video = Reflect.property(aweme, "getVideo", "video");
        List<SubtitleDownloads.Track> captions = vault ? Collections.emptyList() : captions(video);
        // A pick is the rendition itself, or TikTok's file the way Automatic takes it.
        String quality = pick == null ? Settings.DOWNLOAD_VIDEO_QUALITY.get() : "auto";
        boolean muted = Settings.DOWNLOAD_WITHOUT_SOUND.get();
        boolean withDetails = !vault && Settings.DOWNLOAD_DETAILS.get();
        boolean detailsAsJson = Settings.DOWNLOAD_DETAILS_JSON.get();
        boolean withTags = Settings.DOWNLOAD_TAGS.get();
        long publicationTime = MediaDates.timeToStamp(aweme);
        boolean burnCaption = Settings.DOWNLOAD_BURN_CAPTION.get();
        boolean checkSaved = !vault && Settings.CHECK_SAVED_VIDEOS.get();
        // Read as the save is accepted: a forget in settings while it runs leaves it unrecorded.
        long archiveGeneration = SavedVideoArchive.generation();
        boolean showProgress = Settings.DOWNLOAD_PROGRESS.get();
        boolean explicit = pick == WATERMARKED || pick == CLEAN;
        // The copy with TikTok's watermark: asked for by name, or what Remove watermark off means.
        boolean wantsStamp = pick == WATERMARKED || (pick == null || pick == AUTOMATIC) && !DownloadsPatch.shouldRemoveWatermark()
                && !app.morphe.extension.shared.settings.HushfeedPause.isPaused();
        // TikTok's server may have no such copy. Then its mark is drawn into the clean file here (#873).
        boolean drawStamp = wantsStamp && Reflect.property(aweme, "getPhotoModeImageInfo", "photoModeImageInfo") == null
                && TikTokStamp.needed(aweme, video, explicit);
        boolean stampedFallback = !explicit && stampedFallbackWanted();
        // TikTok's own save has no second try, so a fallback to the stamped copy needs the save
        // here. So does a caption written in, which needs a file of our own to write it into, and
        // a pick, which TikTok's save has already stood aside for.
        boolean extras = VideoStore.handlesVideo(context) || pick != null || withDetails || withTags || checkSaved
                || showProgress || stampedFallback || burnCaption;
        // Writing the caption in encodes the whole video again, the slow part of such a save, so
        // it gets the progress row and its Cancel whether or not the row was asked for.
        boolean showRow = showProgress || burnCaption || drawStamp;
        // Photo posts can carry a video model too. Quality, mute and subtitle choices must
        // not intercept their save before OriginalPhotos or TikTok's still/live-photo job.
        if (Reflect.property(aweme, "getPhotoModeImageInfo", "photoModeImageInfo") != null) return false;
        // The picker's Automatic row is TikTok's file by name. Off the picker, Automatic with
        // nothing taller listed and nothing else asked for is TikTok's own download.
        // Each Share action names a specific file. Neither can fall back to the other or
        // to an arbitrary cached rendition, even when the ordinary save allows that.
        boolean fromClean = pick == CLEAN || drawStamp;
        Object cleanFile = fromClean ? cleanAddress(video) : null;
        Object selected = fromClean && urls(cleanFile).isEmpty() ? cleanRendition(video)
                : explicit || drawStamp ? null : pick == AUTOMATIC
                ? (captions.isEmpty() ? null : selectedGear(video, quality, true))
                : pick != null ? pick : selectedGear(video, quality, !captions.isEmpty());
        // TikTok's own Download needs a connection, so with none this save takes over a video the
        // phone holds whole (#647).
        boolean keepStamp = pick == WATERMARKED || drawStamp || wantsStamp && !urls(stampedAddress(video)).isEmpty();
        boolean fromPhone = !explicit && !keepStamp && !Utils.isNetworkConnected()
                && PlayerCache.largest(PlayerCache.keys(video)) != null;
        if (selected == null && captions.isEmpty() && !muted && !extras && !fromPhone && !keepStamp) return false;
        if (fromTikTok && drawStamp && captions.isEmpty() && !muted && !extras && TikTokStamp.tikTokDraws(aweme)) return false;
        Object chosen = pick == WATERMARKED && !drawStamp ? stampedAddress(video)
                : selected != null ? Reflect.property(selected, "getPlayAddr", "playAddr")
                : fromClean ? cleanFile : automaticAddress(video);
        List<String> videoUrls = List.copyOf(urls(chosen));
        String chosenKey = PlayerCache.keyOf(chosen);
        List<String> stampedUrls = stampedFallback ? stampedFallbackUrls(video, videoUrls) : Collections.emptyList();
        // What a save gets when the mark can't be drawn: whatever TikTok's server calls its copy.
        List<String> serverUrls = drawStamp ? stampedFallbackUrls(video, videoUrls) : Collections.emptyList();
        boolean dash = selected != null && Boolean.TRUE.equals(Reflect.invoke(video, "hasDashBitrate"));
        List<String> audioUrls = dash ? List.copyOf(audioUrls(video, selected)) : Collections.emptyList();
        boolean unavailable = (videoUrls.isEmpty() || (dash && !muted && audioUrls.isEmpty())) && !fromPhone;
        if (unavailable && !checkSaved) {
            // A details file can't come from TikTok's own save, so that save is refused here. A
            // progress row alone is no reason to refuse one TikTok could still have made. After a
            // pick there's no TikTok save left to run.
            if (withDetails || pick != null || vault) {
                Utils.showToastLong(L10n.t("No full file for this video. Try again later."));
                return true;
            }
            Utils.showToastShort(L10n.t(
                    "No full file at this quality, so TikTok saves it"));
            return false;
        }
        String id = Reflect.string(aweme, "getAid", "aid");
        if (id == null) return false;
        Context app = context.getApplicationContext();
        String name, path;
        DownloadDetails facts = withDetails || withTags || burnCaption ? new DownloadDetails(aweme, detailsAsJson) : null;
        DownloadDetails details = withDetails ? facts : null;
        Map<String, String> tags = withTags ? Mp4Tags.of(facts) : Collections.emptyMap();
        try {
            name = pairedName(DownloadFilenameFormatter.formatSelectedVideoName(aweme), details, captions);
            String destination = DownloadFilenameFormatter.destinationPath(aweme, false);
            path = withDetails ? DownloadDetails.pairedPath(destination)
                    : captions.isEmpty() ? destination : SubtitleDownloads.pairedPath(destination);
        } catch (RuntimeException exception) {
            // Working out the name is reflection over TikTok's model, so it can throw. Leaving
            // the id in ACTIVE here would refuse every later attempt on this video in silence.
            Logger.printException(() -> "Could not work out the download name", exception);
            if (extras) Utils.showToastLong(L10n.t("Couldn't save. Try again, or choose Automatic."));
            return extras;
        }
        String audioName = null;
        if (!vault && AudioDownloads.enabled()) {
            try {
                audioName = DownloadFilenameFormatter.formatSelectedAudioName(aweme);
            } catch (RuntimeException exception) {
                Logger.printException(() -> "Could not work out the sound download name", exception);
            }
        }
        final String audioNameSnapshot = audioName;
        List<SubtitleDownloads.Track> captionSnapshot = List.copyOf(captions);
        String key = "video " + id;
        if (!ACTIVE.add(id)) {
            // Said rather than swallowed, so a second tap doesn't read as a broken button.
            Utils.showToastShort(busyMessage(id));
            return true;
        }
        // Everything from here is one save of this video until it lets go of the id: its wait in
        // line, the already-saved check, the choice that check may ask for and the save itself.
        // Whichever of them ends it lets go, and letting go a second time does nothing.
        AtomicBoolean held = new AtomicBoolean(true);
        Runnable release = () -> {
            if (!held.compareAndSet(true, false)) return;
            ASKING.remove(id);
            ACTIVE.remove(id);
        };
        // The video, the sound beside it when wanted, then each subtitle track. From three files
        // up, or with progress asked for, a row follows the save from the moment it is accepted.
        int files = 1 + (details != null ? 1 : 0) + (audioNameSnapshot != null ? 1 : 0) + captionSnapshot.size();
        Save save = progress -> {
            // A source is needed for a new copy, but a remembered file can still be opened
            // after TikTok stops supplying a download address for this post.
            if (unavailable) {
                Utils.showToastLong(L10n.t("No full file for this video. Try again later."));
                return;
            }
            // A copy of the file TikTok's player already holds whole is saved at once and the saved
            // notice follows it, so it isn't announced as well (#732). A save that ends up
            // fetched says where it's going before the fetch starts.
            String saving = L10n.f("Saving video to %1$s", vault ? L10n.t("Locked vault") : path);
            boolean[] told = {false};
            Runnable tell = () -> {
                if (told[0]) return;
                told[0] = true;
                Utils.showToastShort(saving);
            };
            if (explicit || keepStamp || dash || PlayerCache.whole(chosenKey) <= 0) tell.run();
            List<File> temporary = new ArrayList<>();
            // The row offers Cancel, which lets the file under way finish and leaves the rest.
            // The video is the save itself: when it fails nothing else is tried; a sound or a
            // track that fails is skipped, and the result says so.
            int firstSubtitle = files - captionSnapshot.size();
            MediaFileWriter.Saved[] published = {null};
            File[] picture = {null};
            File[] sound = {null};
            int[] subtitles = {0};
            boolean[] soundSkipped = {false};
            boolean[] soundSaved = {false};
            boolean[] remembered = {!checkSaved};
            boolean[] stamped = {false};
            boolean[] serverCopy = {false};
            PlayableVideo.Problem[] refused = {null};
            try {
                SaveProgress.Outcome outcome = progress.run(index -> {
                    if (index == 0) {
                        try {
                            picture[0] = temp(app, temporary);
                            // Whether the picture and the sound are separate files to be put
                            // together. TikTok's stamped copy is one file with both in it.
                            boolean separate = dash;
                            // The file TikTok's player already holds whole is copied rather than
                            // fetched again (#647). A split picture has no sound, so it's fetched.
                            boolean onPhone = !explicit && !keepStamp && !dash && PlayerCache.copy(chosenKey, picture[0]) && playableCopy(picture[0]);
                            if (!onPhone) tell.run();
                            if (!onPhone) try {
                                try {
                                    RemoteMedia.fetch(videoUrls, picture[0], RemoteMedia.Kind.VIDEO, progress::transfer);
                                    progress.transfer(0, -1);
                                    if (dash && !muted) {
                                        // The sound is a separate stream here and the save is not
                                        // finished without it, so a failure to fetch it fails the whole thing.
                                        sound[0] = temp(app, temporary);
                                        RemoteMedia.fetch(audioUrls, sound[0], RemoteMedia.Kind.VIDEO);
                                    }
                                } catch (MediaBudget.StopException stop) {
                                    // A cancel, or out of time or space, is the save's answer.
                                    throw stop;
                                } catch (IOException clean) {
                                    if (stampedUrls.isEmpty()) throw clean;
                                    Logger.printException(() -> "The clean video couldn't be fetched, so TikTok's watermarked copy is saved instead", clean);
                                    sound[0] = null;
                                    RemoteMedia.fetch(stampedUrls, picture[0], RemoteMedia.Kind.VIDEO, progress::transfer);
                                    progress.transfer(0, -1);
                                    separate = false;
                                    stamped[0] = true;
                                }
                            } catch (MediaBudget.StopException stop) {
                                throw stop;
                            } catch (IOException unreachable) {
                                // No connection: the largest whole copy of the video the phone
                                // holds, any rendition, sound and all (#647).
                                if (explicit || keepStamp || !PlayerCache.copy(PlayerCache.largest(PlayerCache.keys(video)), picture[0])) throw unreachable;
                                Logger.printInfo(() -> "The video couldn't be fetched, so the copy on the phone is saved: " + unreachable);
                                sound[0] = null;
                                separate = false;
                                stamped[0] = false;
                            }
                            // Encrypted, or no picture to play (#544): it stays out of the
                            // gallery, and the temporary files go below.
                            PlayableVideo.check(picture[0]);
                            File result = picture[0];
                            if (separate && !muted) {
                                result = temp(app, temporary);
                                TrackMuxer.combine(picture[0], sound[0], result);
                            } else if (separate && AudioDownloads.enabled() && !audioUrls.isEmpty()) {
                                // Muted, but the sound is wanted beside it as an .m4a. That is a
                                // second file, so losing it is not a reason to lose the video as well.
                                try {
                                    File soundFile = temp(app, temporary);
                                    RemoteMedia.fetch(audioUrls, soundFile, RemoteMedia.Kind.VIDEO);
                                    sound[0] = soundFile;
                                } catch (IOException | RuntimeException exception) {
                                    Logger.printException(() -> "Could not fetch the sound to save beside a muted video", exception);
                                }
                            } else if (!separate && muted) {
                                // One file with both tracks in it, so the picture is copied out on its own.
                                result = temp(app, temporary);
                                TrackMuxer.videoOnly(picture[0], result);
                            }
                            if (drawStamp) {
                                try {
                                    File drawn = temp(app, temporary);
                                    TikTokStamp.draw(aweme, video, result, drawn, progress);
                                    result = drawn;
                                } catch (MediaBudget.StopException stop) {
                                    throw stop;
                                } catch (IOException undrawn) {
                                    if (serverUrls.isEmpty()) throw undrawn;
                                    Logger.printException(() -> "TikTok's watermark couldn't be drawn, so its own copy is saved instead", undrawn);
                                    result = temp(app, temporary);
                                    RemoteMedia.fetch(serverUrls, result, RemoteMedia.Kind.VIDEO, progress::transfer);
                                    progress.transfer(0, -1);
                                    PlayableVideo.check(result);
                                    if (muted) {
                                        File silent = temp(app, temporary);
                                        TrackMuxer.videoOnly(result, silent);
                                        result = silent;
                                    }
                                    serverCopy[0] = true;
                                }
                            }
                            // Before the tags, so they land on the file that's published.
                            if (burnCaption) result = captioned(app, temporary, result, facts, progress);
                            if (!tags.isEmpty()) result = tagged(app, temporary, result, tags);
                            published[0] = MediaDates.publish(app, result, name, "video/mp4", path, true, publicationTime);
                        } catch (PlayableVideo.Refused refusal) {
                            refused[0] = refusal.problem;
                            progress.stop();
                            throw refusal;
                        } catch (IOException | RuntimeException failure) {
                            progress.stop();
                            throw failure;
                        }
                        if (checkSaved && !published[0].inVault) {
                            try {
                                SavedVideoArchive.remember(app, id, published[0], archiveGeneration);
                                remembered[0] = true;
                            } catch (RuntimeException failure) {
                                Logger.printException(() -> "Could not remember the saved video", failure);
                            }
                        }
                    } else if (published[0].inVault) {
                        progress.stop();
                    } else if (index == 1 && details != null) {
                        details.save(app, published[0], path);
                    } else if (index < firstSubtitle) {
                        // The sound is already on disk: the separate stream when the video has
                        // one, otherwise the video itself, which still carries it because the
                        // copy that dropped it went to a different file. Fetching it again would
                        // download twice. Its word goes on the video's banner below, which a
                        // banner or toast of its own would be taken down by or come up over.
                        // The writer answers false for a failure; the count has to know, or a
                        // lost sound would read as a save with everything in it.
                        if (!AudioDownloads.write(app, audioNameSnapshot, sound[0] == null ? picture[0] : sound[0], path, false)) {
                            soundSkipped[0] = true;
                            throw new IOException("The sound beside the video was not saved");
                        }
                        soundSaved[0] = true;
                    } else {
                        SubtitleDownloads.saveOne(app, captionSnapshot.get(index - firstSubtitle), published[0].name, path);
                        subtitles[0]++;
                    }
                });
                if (refused[0] != null) {
                    PlayableVideo.tell(refused[0]);
                } else if (published[0] == null && (burnCaption || drawStamp) && outcome.cancelled > 0
                        && outcome.stop == SaveProgress.Stop.NONE) {
                    // Cancel while the caption or the mark was drawn, which stops at once and leaves
                    // nothing in the gallery.
                    Utils.showToastShort(L10n.t("Save cancelled. Nothing was saved."));
                } else if (published[0] == null) {
                    Utils.showToastLong(outcome.stop == SaveProgress.Stop.SERVER_WAIT
                            ? SaveProgress.message(outcome, "")
                            : outcome.stop == SaveProgress.Stop.NETWORK
                            ? L10n.t("Save stopped when Wi-Fi dropped. Retry on Wi-Fi.")
                            : L10n.t("Couldn't save. Try again, or choose Automatic."));
                } else {
                    // The video's own words when everything landed or only a track is missing,
                    // since they name the tracks that came; the count for anything else.
                    String own = subtitleResult(captionSnapshot.size(), subtitles[0], path);
                    if (details != null) own = L10n.f("Video and details saved to %1$s", path);
                    // Said over everything else, since it's not the file that was asked for.
                    if (stamped[0]) own = L10n.f("No clean copy yet. Saved the watermarked one to %1$s", path);
                    if (serverCopy[0]) own = L10n.f("No watermark added. Saved TikTok's copy to %1$s", path);
                    boolean onlyTracks = details == null && outcome.cancelled == 0
                            && outcome.stop == SaveProgress.Stop.NONE && !soundSkipped[0];
                    String said = onlyTracks ? own : SaveProgress.message(outcome, own);
                    SaveNotice.savedVideo(withNotes(said, own, soundSaved[0] ? AudioDownloads.savedLine(path) : null,
                            soundSkipped[0], stamped[0] || serverCopy[0], remembered[0]), published[0]);
                }
            } catch (RuntimeException exception) {
                Logger.printException(() -> "Selected-quality download failed", exception);
                Utils.showToastLong(L10n.t("Couldn't save. Try again, or choose Automatic."));
            } finally {
                for (File file : temporary) if (!MediaCache.delete(file)) Logger.printInfo(() -> "Could not remove video temporary file");
            }
        };
        // Save again on the already-saved choice, on the main thread. The choice keeps the id
        // held for this second job, which lets go when it ends, or at once when the line is full.
        Runnable saveAgain = () -> {
            ASKING.remove(id);
            if (withCover) CoverSaver.beside(app, aweme);
            SaveProgress again = SaveProgress.queued(files, showRow);
            again.submit("video", key, () -> save.accept(again), release);
            again.acknowledge(null, L10n.t("Waiting to save video"));
        };
        SaveProgress first = SaveProgress.queued(files, showRow);
        AtomicBoolean asking = new AtomicBoolean();
        MediaJobScheduler.Job job = first.submit("video", key, () -> {
            if (checkSaved) {
                try {
                    MediaFileWriter.Saved previous = SavedVideoArchive.find(app, id);
                    if (previous != null) {
                        // The choice owns the save from here, so the end of this job leaves
                        // the id held, and a row that came up for a save goes before it asks.
                        first.dismiss();
                        asking.set(true);
                        ASKING.add(id);
                        SavedVideoArchive.offer(previous, saveAgain, release);
                        return;
                    }
                } catch (RuntimeException failure) {
                    Logger.printException(() -> "Could not check for an already-saved video", failure);
                    Utils.showToastLong(L10n.t("The already-saved check failed. Try again."));
                    return;
                }
                if (withCover) Utils.runOnMainThread(() -> CoverSaver.beside(app, aweme));
            }
            save.accept(first);
        }, () -> {
            if (!asking.get()) release.run();
        });
        if (job == null) return extras;
        // The save's own start says where it is going a moment later; only a wait needs a word now.
        first.acknowledge(null, L10n.t("Waiting to save video"));
        return true;
    }

    /**
     * What to say once the file is written. Three separate sentences rather than one built
     * from pieces: a translator needs the whole sentence to move the words around inside it.
     */
    /**
     * Everything a finished save has to say, on its one banner: what landed, then where the
     * sound went or that it didn't, a watermarked copy a count left out, and a save the
     * already-saved check couldn't note. Each was a toast after the banner, which Android queued
     * behind "Saving" and brought up over the banner, or which the banner took down (#299).
     */
    static String withNotes(String said, String own, String soundLine, boolean soundSkipped,
            boolean stamped, boolean remembered) {
        StringBuilder text = new StringBuilder(said);
        if (soundLine != null) text.append('\n').append(soundLine);
        if (soundSkipped) text.append('\n').append(L10n.t("The sound couldn't be saved. Try again."));
        // A count took the first line, so the watermark is said on its own.
        if (stamped && !said.equals(own)) text.append('\n').append(own);
        if (!remembered) text.append('\n').append(L10n.t("Saved, but a later save may make a second copy"));
        return text.toString();
    }

    /** The video's name, cut to keep a single stem even when a subtitle's language needs more bytes than .mp4. */
    static String pairedName(String original, DownloadDetails details, List<SubtitleDownloads.Track> captions) {
        int dot = original.lastIndexOf('.');
        if (dot <= 0 || details == null && captions.isEmpty()) return original;
        String extension = original.substring(dot);
        int reserve = extension.length();
        if (details != null) reserve = Math.max(reserve, details.extension().length());
        for (SubtitleDownloads.Track track : captions) {
            reserve = Math.max(reserve, MediaFileWriter.utf8Length(track.language) + ".srt".length() + 1);
        }
        return MediaFileWriter.fitStem(original.substring(0, dot), reserve) + extension;
    }

    private static String subtitleResult(int wanted, int saved, String path) {
        if (wanted == 0) return L10n.t("Video saved");
        if (saved == wanted) {
            return L10n.f("Video saved with %1$s subtitles in %2$s", saved, path);
        }
        return L10n.f("Saved in %1$s with %2$s of %3$s subtitles",
                path, saved, wanted);
    }

    private static File temp(Context context, List<File> files) throws IOException {
        File file = MediaCache.createTempFile(context, "selected-video-", ".mp4");
        files.add(file);
        return file;
    }

    /**
     * The video with its details written in, or the same file when they can't be. The tags are a
     * nicety, so a file this can't rewrite is still saved, just without them.
     */
    static File tagged(Context context, List<File> files, File video, Map<String, String> tags) throws IOException {
        try {
            File withTags = temp(context, files);
            if (Mp4Tags.write(video, withTags, tags)) return withTags;
            Logger.printInfo(() -> "Saved the video without tags: its layout isn't one they can be written into");
        } catch (MediaBudget.StopException stop) {
            // Out of time or space is the save's answer, not the tags'.
            throw stop;
        } catch (IOException | RuntimeException exception) {
            Logger.printException(() -> "Could not write the video's tags, so it's saved without them", exception);
        }
        return video;
    }

    /**
     * The video with the creator and the first line of its caption written on it, or the same
     * file when it can't be. Like the tags it's a nicety, so a phone whose codecs won't do it
     * still gets the video, and is told it's going out without. Only a stop ends the save here.
     */
    private static File captioned(Context context, List<File> files, File video, DownloadDetails facts,
            SaveProgress progress) throws IOException {
        File output = temp(context, files);
        try {
            return CaptionBurner.burnOrKeep(video, output, facts.creator(), facts.caption(), progress) ? output : video;
        } finally {
            // The tags and the publish after it are ordinary saving again, without Cancel.
            if (progress != null) progress.captionDone();
        }
    }

    /**
     * Automatic, taken over for a switch like details or progress, keeps to the file TikTok's
     * own save would have made: the stamped one while Remove watermark is off. It fetched the
     * clean one whatever that switch said.
     */
    static List<String> automaticUrls(Object video) {
        return urls(automaticAddress(video));
    }

    /**
     * TikTok's watermarked copy, in the order its own Save video looks for one (#873). The getter
     * can be hooked to return a playback rendition, so the original download is read as a field.
     */
    static Object stampedAddress(Object video) {
        Object scene = MarkedCopy.of(video);
        if (scene != null) return scene;
        if (video != null && Reflect.field(video.getClass(), "downloadAddr") != null) {
            return Reflect.readField(video, "downloadAddr");
        }
        return Reflect.invoke(video, "getDownloadAddr");
    }

    /** The address {@link #automaticUrls} reads, or null when none has a usable URL. */
    static Object automaticAddress(Object video) {
        if (!DownloadsPatch.shouldRemoveWatermark()) {
            Object stamped = stampedAddress(video);
            if (!urls(stamped).isEmpty()) return stamped;
        }
        return sourceAddress(video);
    }

    /**
     * The stamped copy as a fallback is for a save that asked for the clean one. With Remove
     * watermark off a failed fetch of a picked quality isn't a missing clean file, and the notice
     * would blame the watermark for it.
     */
    static boolean stampedFallbackWanted() {
        return Settings.DOWNLOAD_WATERMARK_FALLBACK.get() && DownloadsPatch.shouldRemoveWatermark();
    }

    /**
     * TikTok's stamped copy, for when the clean file can't be fetched: the addresses of
     * {@code downloadAddr} that the clean save isn't already trying. Remove watermark only ever
     * fills {@code downloadNoWatermarkAddr}, so this one stays TikTok's own. Empty when the save
     * is the stamped copy already, as Automatic is with Remove watermark off.
     */
    static List<String> stampedFallbackUrls(Object video, List<String> clean) {
        List<String> stamped = new ArrayList<>(urls(stampedAddress(video)));
        stamped.removeAll(clean);
        return List.copyOf(stamped);
    }

    /** Every address the video itself can be fetched from, best first. */
    static List<String> sourceUrls(Object video) {
        return urls(sourceAddress(video));
    }

    /**
     * Whether a save of this post can come from the phone with no connection (#647): a video, not
     * a photo post, with a whole copy of one of its files in TikTok's player cache.
     */
    static boolean savesFromPhone(Object aweme) {
        if (Reflect.property(aweme, "getPhotoModeImageInfo", "photoModeImageInfo") != null) return false;
        return PlayerCache.largest(PlayerCache.keys(Reflect.property(aweme, "getVideo", "video"))) != null;
    }

    /** Whether a file copied from the player cache plays as it is: not encrypted, with a picture. */
    private static boolean playableCopy(File file) {
        try {
            return PlayableVideo.problemWith(file) == null;
        } catch (IOException unreadable) {
            Logger.printInfo(() -> "The copy from the player cache can't be read: " + unreadable);
            return false;
        }
    }

    private static Object cleanRendition(Object video) {
        Object rates = QualitySelector.rawGears(video);
        return rates instanceof List<?> ? QualitySelector.chooseForFile(video, (List<?>) rates, "highest") : null;
    }

    /** The clean file {@link #CLEAN} fetches, by address, or null when the video lists none. */
    static Object cleanSource(Object video) {
        Object clean = cleanAddress(video);
        return !urls(clean).isEmpty() ? clean : Reflect.property(cleanRendition(video), "getPlayAddr", "playAddr");
    }

    private static Object cleanAddress(Object video) {
        Object clean = Reflect.property(video, "getDownloadNoWatermarkAddr", "downloadNoWatermarkAddr");
        if (!urls(clean).isEmpty()) return clean;
        return Reflect.property(video, "getPlayAddr", "playAddr");
    }

    /** The clean download address, then the stamped one, then the play address: the first with a usable URL. */
    private static Object sourceAddress(Object video) {
        for (String[] field : new String[][]{{"getDownloadNoWatermarkAddr", "downloadNoWatermarkAddr"},
                {"getDownloadAddr", "downloadAddr"}, {"getPlayAddr", "playAddr"}}) {
            Object address = Reflect.property(video, field[0], field[1]);
            if (!urls(address).isEmpty()) return address;
        }
        return null;
    }

    static List<String> audioUrls(Object video, Object gear) {
        Object raw = Reflect.readField(video, "bitRateAudio");
        if (!(raw instanceof List<?>)) return Collections.emptyList();
        String wanted = "";
        String extra = Reflect.string(gear, "getVideoExtra", "videoExtra");
        if (extra != null) {
            try { wanted = new JSONObject(extra).optString("audio_file_id"); }
            catch (org.json.JSONException exception) { return Collections.emptyList(); }
        }
        List<String> selected = Collections.emptyList();
        long bestRate = -1;
        for (Object track : (List<?>) raw) {
            Object meta = Reflect.property(track, "getAudioMeta", "audioMeta");
            if (!wanted.isEmpty() && !wanted.equals(Reflect.string(meta, "getFileId", "fileId"))) continue;
            Object addresses = Reflect.property(meta, "getUrlList", "urlList");
            List<String> candidates = new ArrayList<>();
            for (String[] field : new String[][]{{"getMainUrl", "mainUrl"}, {"getBackupUrl", "backupUrl"}, {"getFallbackUrl", "fallbackUrl"}}) {
                String url = Reflect.string(addresses, field[0], field[1]);
                if (MediaTransport.hasAllowedShape(url)) candidates.add(url);
            }
            Object rate = Reflect.property(meta, "getBitrate", "bitrate");
            long value = rate instanceof Number ? ((Number) rate).longValue() : 0;
            if (!candidates.isEmpty() && value > bestRate) { selected = candidates; bestRate = value; }
        }
        return selected;
    }

    /** The https addresses inside a UrlModel, in the order it lists them. */
    static List<String> urls(Object address) {
        Object raw = Reflect.property(address, "getUrlList", "urlList");
        List<String> result = new ArrayList<>();
        if (raw instanceof List<?>) for (Object url : (List<?>) raw) {
            if (url instanceof String && MediaTransport.hasAllowedShape((String) url)) {
                result.add((String) url);
            }
        }
        return result;
    }
}
