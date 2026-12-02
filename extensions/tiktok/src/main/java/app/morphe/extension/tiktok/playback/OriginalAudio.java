/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.playback;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * Whether TikTok sees a post's AI dubs. A dub reaches a post three ways (mini dramas and other
 * videos TikTok dubs automatically): a track in the app's language, read through
 * Audio.getTtsInfos, a whole dubbed copy of the video, read through Aweme.getTranslatedVideo, or
 * an extra audio stream in the post's own video that the player switches to. With the switch on
 * the first two answer null, the state of a post TikTok never dubbed, so the post's own video and
 * sound play, a save keeps them too, and no dub label shows, and the third switches to the
 * original stream instead. Read as each video is prepared, so the switch needs no restart.
 * Paused, the switch answers off. With diagnostic logging on, {@link #notePost} names which
 * sound each post plays and why.
 */
@SuppressWarnings({"unused", "rawtypes"})
public final class OriginalAudio {
    private OriginalAudio() {
    }

    /** Whether dubs are hidden right now; public so the audit probe can call it. */
    public static boolean on() {
        return SettingsStatus.originalAudioEnabled && Settings.ORIGINAL_AUDIO.get();
    }

    /** TikTok reads a post's AI dub tracks here; null is a post with none. */
    public static List dubTracks(List tracks) {
        if (tracks == null || tracks.isEmpty() || !on()) return tracks;
        Logger.printDebug(() -> "Play original audio: left out " + tracks.size() + " dub tracks");
        return null;
    }

    /** TikTok reads a post's dubbed copy here; null is a post with none (#463). */
    public static Object translatedVideo(Object translated) {
        if (translated == null || !on()) return translated;
        Logger.printDebug(() -> "Play original audio: left out a dubbed copy of the video");
        return null;
    }

    /**
     * The language a playing video's sound switches to. A dub TikTok makes on its servers is an
     * extra audio stream in the post's own video, and TikTok asks for the stream in the app's
     * language; on, the answer is the language of the stream that isn't a dub, which switches a
     * dubbed video back. A null original is one the player doesn't know, and then nothing
     * switches (#463).
     */
    public static String audioLanguage(String requested, String original) {
        if (requested == null || requested.equals(original) || !on()) return requested;
        Logger.printDebug(() -> "Play original audio: kept " + original + " over the " + requested + " dub");
        return original;
    }

    /** The video model key TikTok's player reads a stream's extra dubbed audio from. */
    private static final String STREAM_DUBS = "dynamic_dubbed_audios";

    /** Lines already in the log, so a post TikTok prepares again doesn't repeat its line. */
    private static final Set<String> NAMED = Collections.newSetFromMap(new LinkedHashMap<String, Boolean>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > 64;
        }
    });

    /**
     * Names in the log which sound a post plays and why, as TikTok turns the post into the model
     * that playing and preloading both start from (#463). With the switch and diagnostic logging
     * on, once per post and answer, so a device log proves it without sound.
     */
    public static void notePost(Object aweme) {
        if (aweme == null || !BaseSettings.DEBUG.get() || !on()) return;
        String line;
        try {
            line = soundLine(aweme);
        } catch (RuntimeException failure) {
            Logger.printException(() -> "Play original audio: couldn't read a post's sound", failure);
            return;
        }
        synchronized (NAMED) {
            if (!NAMED.add(line)) return;
        }
        Logger.printDebug(() -> line);
    }

    /**
     * What a post's own fields list for its sound, read past the getters above so nothing is left
     * out first: its id, the languages of its dub tracks, the language of its dubbed copy, whether
     * the stream model TikTok sent carries dubs, and the language its captions call original.
     */
    static String soundLine(Object aweme) {
        List<String> tracks = new ArrayList<>();
        Object listed = Reflect.readField(Reflect.readField(aweme, "audio"), "TtsInfos");
        if (listed instanceof List) {
            for (Object track : new ArrayList<>((List<?>) listed)) {
                tracks.add(orUnknown(text(Reflect.readField(track, "languageCode"))));
            }
        }
        Object copy = Reflect.readField(aweme, "translatedVideo");
        String copyLanguage = null;
        if (copy != null) {
            String code = text(Reflect.readField(copy, "languageCode"));
            copyLanguage = orUnknown(code != null ? code : text(Reflect.readField(copy, "lang")));
        }
        Object video = Reflect.readField(aweme, "_video");
        Object model = Reflect.readField(video, "dVideoModel");
        boolean streamDubs = model instanceof String && ((String) model).contains(STREAM_DUBS);
        return describe(text(Reflect.readField(aweme, "aid")), tracks, copyLanguage, streamDubs,
                originalLanguage(video));
    }

    /**
     * The language a video's captions call original, the one TikTok's own dub switch treats as
     * the video's: the original caption language's code, or the caption with its id.
     */
    private static String originalLanguage(Object video) {
        Object captions = Reflect.readField(video, "captionModel");
        Object original = Reflect.readField(captions, "originalCaptionLanguage");
        String code = text(Reflect.readField(original, "languageCode"));
        Object id = Reflect.readField(original, "languageId");
        Object list = Reflect.readField(captions, "captionList");
        if (code != null || id == null || !(list instanceof List)) return code;
        for (Object caption : new ArrayList<>((List<?>) list)) {
            if (id.equals(Reflect.readField(caption, "languageId"))) {
                return text(Reflect.readField(caption, "languageCode"));
            }
        }
        return null;
    }

    /** The diagnostics line for a post's sound with the switch on. */
    static String describe(String aid, List<String> tracks, String copy, boolean streamDubs, String original) {
        StringBuilder line = new StringBuilder("Play original audio: video ")
                .append(aid != null ? aid : "with no id");
        List<String> leftOut = new ArrayList<>();
        if (!tracks.isEmpty()) leftOut.add("dub tracks in " + joined(tracks, ", "));
        if (copy != null) leftOut.add("a dubbed copy in " + copy);
        if (leftOut.isEmpty() && !streamDubs) {
            line.append(" plays the only sound TikTok sent, with no dub track, dubbed copy or dub in its stream listed");
        } else {
            line.append(" plays its own sound");
            if (!leftOut.isEmpty()) line.append(", left out ").append(joined(leftOut, " and "));
            if (streamDubs) line.append(", and its stream carries dubs, so a switch to one goes back to the original");
        }
        line.append(original != null
                ? "; its captions name " + original + " as the original language"
                : "; its captions name no original language");
        return line.toString();
    }

    private static String joined(List<String> parts, String separator) {
        StringBuilder joined = new StringBuilder();
        for (String part : parts) {
            if (joined.length() > 0) joined.append(separator);
            joined.append(part);
        }
        return joined.toString();
    }

    private static String text(Object value) {
        if (value == null) return null;
        String text = value.toString().trim();
        return text.isEmpty() ? null : text;
    }

    private static String orUnknown(String language) {
        return language != null ? language : "an unnamed language";
    }
}
