/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feedfilter;

import app.morphe.extension.shared.diagnostics.FeedFilterCounters;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.translation.DoNotAutoTranslate;
import app.morphe.extension.tiktok.translation.TranslateInto;
import com.ss.android.ugc.aweme.feed.model.Aweme;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Counts what TikTok offers to translate each For You video's captions with, so an export from an
 * account whose captions stay in their own language says which side turned it down (#786).
 *
 * <p>TikTok 48.3.3 shows a track the server sent in the reader's language when there is one. With
 * none it asks for a live translation, and only when all of these hold: the video's original
 * caption language says {@code canTranslateRealtimeSkipTranslationLangCheck}, the reader's language
 * is one its server lists for live translations, and the video came with a track in its original
 * language to translate. A video that fails one can't be translated by the app, whatever its
 * settings say. TikTok's {@code feed_translation_reverse} test turns live translation off as well,
 * and Bring back TikTok's translation answers that one. No language is counted, only the outcome's
 * name.
 */
final class CaptionTranslations {
    /** The export's line for the For You videos that came with captions. */
    static final String SOURCE = "Caption translation";
    /** A track in the reader's language came with the video. */
    static final String READY = "ready";
    /** No such track, and TikTok's own checks let the video be translated live. */
    static final String LIVE = "liveAllowed";
    /** The video may be translated live, but not into the reader's language. */
    static final String LIVE_LANGUAGE = "liveLanguageNotOffered";
    /** The video may be translated live, but came with no track in its original language. */
    static final String LIVE_TRACK = "noOriginalTrack";
    static final String NEITHER = "notOffered";
    /** The captions are in the language TikTok translates into. */
    static final String SAME = "sameLanguage";
    /** Added when the captions' language is on the Don't translate list TikTok last read. */
    static final String KEPT = ":dontTranslateList";
    /** How many videos wait for TikTok to say which language it translates into. */
    static final int WAITING = 64;

    /** One video's captions: their language, the tracks' languages and the server's word on live. */
    private static final class Offer {
        final String original;
        final List<String> tracks;
        /** The language of the track that's in the original one, or null when none came. */
        final String originalTrack;
        final boolean live;

        Offer(String original, List<String> tracks, String originalTrack, boolean live) {
            this.original = original;
            this.tracks = tracks;
            this.originalTrack = originalTrack;
            this.live = live;
        }
    }

    private static final Deque<Offer> PENDING = new ArrayDeque<>();

    private CaptionTranslations() {}

    /** Takes in a video with captions. One without them is the Captions line's business. */
    static synchronized void see(Aweme item) {
        Object video = Reflect.property(item, "getVideo", "video");
        Object model = Reflect.property(video, "getCaptionModel", "captionModel");
        Object language = Reflect.readField(model, "originalCaptionLanguage");
        Object list = Reflect.readField(model, "captionList");
        String original = language == null ? null : Reflect.string(language, "getLanguageCode", "languageCode");
        if (original == null || original.isEmpty() || !(list instanceof List<?>) || ((List<?>) list).isEmpty()) return;
        List<String> tracks = new ArrayList<>();
        // TikTok finds the original track by its language's number, not by its code.
        Object id = Reflect.readField(language, "languageId");
        String originalTrack = null;
        for (Object track : ((List<?>) list).toArray()) {
            String code = track == null ? null : Reflect.string(track, "getLanguageCode", "languageCode");
            if (code == null) continue;
            tracks.add(code);
            if (originalTrack == null && id != null && id.equals(Reflect.readField(track, "languageId"))) {
                originalTrack = code;
            }
        }
        boolean live = Boolean.TRUE.equals(
                Reflect.readField(language, "canTranslateRealtimeSkipTranslationLangCheck"));
        if (PENDING.size() == WAITING) PENDING.removeFirst();
        PENDING.addLast(new Offer(original, tracks, originalTrack, live));
    }

    /**
     * Counts the videos taken in, once TikTok has said which language it translates into. It asks
     * for that as the first video shows, so the first page waits for the second.
     */
    static synchronized void settle() {
        String target = TranslateInto.lastTarget();
        if (target == null || target.isEmpty() || PENDING.isEmpty()) return;
        int counted = PENDING.size();
        for (Offer offer; (offer = PENDING.pollFirst()) != null; ) {
            FeedFilterCounters.sawKind(SOURCE, kind(offer, target));
        }
        FeedFilterCounters.sawList(SOURCE, counted);
    }

    private static String kind(Offer offer, String target) {
        // TikTok compares these codes exactly, capitals included.
        if (offer.original.equals(target)) return SAME;
        String kind = offer.tracks.contains(target) ? READY : offer.live ? liveKind(offer, target) : NEITHER;
        return DoNotAutoTranslate.lastListHolds(offer.original) ? kind + KEPT : kind;
    }

    /** What TikTok makes of a video its server lets be translated live. */
    private static String liveKind(Offer offer, String target) {
        if (!TranslateInto.offersLive(target)) return LIVE_LANGUAGE;
        return offer.originalTrack == null || offer.originalTrack.equals(target) ? LIVE_TRACK : LIVE;
    }

    static synchronized void resetForTests() {
        PENDING.clear();
    }
}
