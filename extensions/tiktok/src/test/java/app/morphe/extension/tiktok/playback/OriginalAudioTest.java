package app.morphe.extension.tiktok.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import java.util.ArrayList;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowLog;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

@RunWith(RobolectricTestRunner.class)
public class OriginalAudioTest {
    /** Stands in for a post's TtsInfos list; the hook only passes it on or drops it. */
    private final List<Object> dubs = new ArrayList<>();

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        SettingsStatus.originalAudioEnabled = true;
        dubs.add(new Object());
    }

    @After public void tearDown() {
        setPaused(false);
        SettingsStatus.originalAudioEnabled = false;
        Settings.ORIGINAL_AUDIO.save(Settings.ORIGINAL_AUDIO.defaultValue);
    }

    @Test public void offByDefaultTikTokKeepsItsDubs() {
        assertFalse(Settings.ORIGINAL_AUDIO.defaultValue);
        assertFalse(OriginalAudio.on());
        assertSame(dubs, OriginalAudio.dubTracks(dubs));
    }

    /** On, a dubbed post reads like one TikTok never dubbed: no track list at all. */
    @Test public void onAPostHasNoDubTracks() {
        Settings.ORIGINAL_AUDIO.save(true);
        assertTrue(OriginalAudio.on());
        assertNull(OriginalAudio.dubTracks(dubs));
        assertNull(OriginalAudio.dubTracks(null));
    }

    @Test public void pausedTikTokKeepsItsDubs() {
        Settings.ORIGINAL_AUDIO.save(true);
        setPaused(true);
        assertSame(dubs, OriginalAudio.dubTracks(dubs));
    }

    /** A switch saved on by an earlier build does nothing after a repatch without the patch. */
    @Test public void aSavedSwitchDoesNothingWithoutItsPatch() {
        Settings.ORIGINAL_AUDIO.save(true);
        SettingsStatus.originalAudioEnabled = false;
        assertSame(dubs, OriginalAudio.dubTracks(dubs));
    }

    /** Read as each video is prepared, so turning it off brings the dub back on the next one. */
    @Test public void turningItOffTakesEffectAtTheNextVideo() {
        Settings.ORIGINAL_AUDIO.save(true);
        assertNull(OriginalAudio.dubTracks(dubs));
        Settings.ORIGINAL_AUDIO.save(false);
        assertSame(dubs, OriginalAudio.dubTracks(dubs));
    }

    /** The dubbed copy of a video follows the same switch as the dub tracks (#463). */
    @Test public void theDubbedCopyOfAVideoGoesAwayOnlyWhileTheSwitchIsOn() {
        Object copy = new Object();
        assertSame(copy, OriginalAudio.translatedVideo(copy));

        Settings.ORIGINAL_AUDIO.save(true);
        assertNull(OriginalAudio.translatedVideo(copy));
        assertNull(OriginalAudio.translatedVideo(null));

        setPaused(true);
        assertSame(copy, OriginalAudio.translatedVideo(copy));
        setPaused(false);

        SettingsStatus.originalAudioEnabled = false;
        assertSame(copy, OriginalAudio.translatedVideo(copy));
    }

    /**
     * A dub TikTok makes on its servers is a stream of the video itself, and the player switches
     * to the one in the app's language. On, it switches to the video's own language (#463).
     */
    @Test public void aDubbedStreamSwitchGoesToTheOriginalOnlyWhileTheSwitchIsOn() {
        assertEquals("id", OriginalAudio.audioLanguage("id", "ko"));

        Settings.ORIGINAL_AUDIO.save(true);
        assertEquals("ko", OriginalAudio.audioLanguage("id", "ko"));
        assertEquals("ko", OriginalAudio.audioLanguage("ko", "ko"));
        // No known original: nothing to switch to, so the player finds nothing and stays put.
        assertNull(OriginalAudio.audioLanguage("id", null));
        // TikTok asking for no language at all stays a request for none.
        assertNull(OriginalAudio.audioLanguage(null, "ko"));

        setPaused(true);
        assertEquals("id", OriginalAudio.audioLanguage("id", "ko"));
        setPaused(false);

        SettingsStatus.originalAudioEnabled = false;
        assertEquals("id", OriginalAudio.audioLanguage("id", "ko"));
    }

    /**
     * The reporter's drama on an Indonesian account: TikTok sent one sound and listed no dub, while
     * its captions call Chinese the original. The line says so, so a log proves it without sound.
     */
    @Test public void aPostWithOnlyTheSoundTikTokSentSaysSoAndNamesItsOriginalLanguage() {
        Post post = post("7673789440308858126");
        post._video.captionModel = captions(null, 1L, caption(23L, "ind-ID"), caption(1L, "cmn-Hans-CN"));

        assertEquals("Play original audio: video 7673789440308858126 plays the only sound TikTok sent, "
                + "with no dub track, dubbed copy or dub in its stream listed; "
                + "its captions name cmn-Hans-CN as the original language", soundLine(post));
    }

    /** Read from the fields themselves, so what the switch leaves out is still named (#463). */
    @Test public void dubTracksAndADubbedCopyAreNamedAsLeftOut() {
        Settings.ORIGINAL_AUDIO.save(true);
        Post post = post("1");
        post.audio.TtsInfos = new ArrayList<>();
        post.audio.TtsInfos.add(track("id"));
        post.audio.TtsInfos.add(track("en"));
        post.translatedVideo = new Copy();
        post.translatedVideo.lang = "id";
        post._video.captionModel = captions("ko", 0L);

        assertEquals("Play original audio: video 1 plays its own sound, left out dub tracks in id, en "
                + "and a dubbed copy in id; its captions name ko as the original language", soundLine(post));
    }

    @Test public void aStreamThatCarriesDubsSaysTheSwitchToOneGoesBack() {
        Post post = post("2");
        post._video.dVideoModel = "{\"dynamic_dubbed_audios\":[{\"language\":\"id\"}]}";

        assertEquals("Play original audio: video 2 plays its own sound, and its stream carries dubs, "
                + "so a switch to one goes back to the original; its captions name no original language",
                soundLine(post));
    }

    @Test public void theLineIsLoggedOncePerPostOnlyWithTheSwitchAndDiagnosticsOn() {
        BaseSettings.DEBUG.save(true);
        ShadowLog.clear();
        try {
            Post post = post("4242");
            notePost(post);
            assertEquals("switch off", 0, linesFor("video 4242 "));

            Settings.ORIGINAL_AUDIO.save(true);
            BaseSettings.DEBUG.save(false);
            notePost(post);
            assertEquals("diagnostics off", 0, linesFor("video 4242 "));

            BaseSettings.DEBUG.save(true);
            notePost(post);
            notePost(post);
            assertEquals("TikTok prepares a post more than once", 1, linesFor("video 4242 "));
        } finally {
            BaseSettings.DEBUG.resetToDefault();
            ShadowLog.clear();
        }
    }

    private static int linesFor(String text) {
        int lines = 0;
        for (ShadowLog.LogItem item : ShadowLog.getLogs()) {
            if (item.msg != null && item.msg.contains(text)) lines++;
        }
        return lines;
    }

    // Called by name so these tests compile against a build without the line.
    private static String soundLine(Object post) {
        return ReflectionHelpers.callStaticMethod(OriginalAudio.class, "soundLine",
                ClassParameter.from(Object.class, post));
    }

    private static void notePost(Object post) {
        ReflectionHelpers.callStaticMethod(OriginalAudio.class, "notePost",
                ClassParameter.from(Object.class, post));
    }

    /** A post shaped like TikTok's feed model, with only its own sound and no captions. */
    private static Post post(String aid) {
        Post post = new Post();
        post.aid = aid;
        post.audio = new Audio();
        post._video = new Video();
        return post;
    }

    private static Track track(String language) {
        Track track = new Track();
        track.languageCode = language;
        return track;
    }

    private static CaptionModel captions(String originalCode, long originalId, Caption... list) {
        CaptionModel captions = new CaptionModel();
        captions.originalCaptionLanguage = new CaptionLanguage();
        captions.originalCaptionLanguage.languageCode = originalCode;
        captions.originalCaptionLanguage.languageId = originalId;
        captions.captionList = new ArrayList<>(java.util.Arrays.asList(list));
        return captions;
    }

    private static Caption caption(long id, String code) {
        Caption caption = new Caption();
        caption.languageId = id;
        caption.languageCode = code;
        return caption;
    }

    // The field names are TikTok's own (Aweme, Audio, TtsInfos, TranslatedVideo, Video, CaptionModel).
    public static final class Post {
        public String aid;
        public Audio audio;
        public Copy translatedVideo;
        public Video _video;
    }

    public static final class Audio {
        public List<Object> TtsInfos;
    }

    public static final class Track {
        public String languageCode;
    }

    public static final class Copy {
        public String lang;
        public String languageCode;
    }

    public static final class Video {
        public String dVideoModel;
        public CaptionModel captionModel;
    }

    public static final class CaptionModel {
        public CaptionLanguage originalCaptionLanguage;
        public List<Caption> captionList;
    }

    public static final class CaptionLanguage {
        public String languageCode;
        public long languageId;
    }

    public static final class Caption {
        public long languageId;
        public String languageCode;
    }

    private static void setPaused(boolean value) {
        ReflectionHelpers.callStaticMethod(Setting.class, "setPausedForProcess",
                ClassParameter.from(boolean.class, value));
    }
}
