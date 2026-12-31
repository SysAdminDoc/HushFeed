/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.feedfilter.SoundIdentity;
import app.morphe.extension.tiktok.settings.L10n;

/**
 * Hands the current video's sound to YouTube Music as a search.
 *
 * <p>TikTok once offered to save a sound to a YouTube Music playlist and took the option away.
 * YouTube Music has no API a phone can add to a playlist with short of an account token, and
 * Hushfeed holds no account of anyone's, so this stops at the search: the sound's title and
 * artist, as TikTok's own sound page shows them, opened in YouTube Music's search box. What the
 * reader does there is theirs. Nothing is sent anywhere else, and nothing is fetched first: the
 * title and artist are already in the video model, so the gesture answers at once.
 */
public final class YouTubeMusicSearch {
    static final String PACKAGE = "com.google.android.apps.youtube.music";
    /** Morphe's patched YouTube Music, which installs under its own name (#865). */
    static final String MORPHE_PACKAGE = "app.morphe.android.apps.youtube.music";
    /** Google's app first, so a phone with both opens the one it came with. */
    private static final String[] PACKAGES = {PACKAGE, MORPHE_PACKAGE};
    static final String SEARCH_URL = "https://music.youtube.com/search?q=";

    private YouTubeMusicSearch() {
    }

    /** Opens YouTube Music's search for the sound of {@code aweme}. Says why when it cannot. */
    public static boolean open(Object aweme, Context context) {
        if (context == null) return false;
        Object music = aweme == null ? null : Reflect.property(aweme, "getMusic", "music");
        String query = query(aweme);
        if (query == null) {
            Utils.showToastShort(L10n.t("This video's sound has no title to look for"));
            return false;
        }
        if (isOriginal(music)) {
            // "original sound - handle" is the video's own audio. Searched, it finds nothing or
            // somebody else's song, so it is said instead of sent.
            Utils.showToastShort(L10n.t("This original sound isn't on YouTube Music"));
            return false;
        }
        return openQuery(query, context);
    }

    /**
     * Opens YouTube Music's search for {@code query}, such as a song Shazam named: Google's app
     * when it's there, else Morphe's.
     */
    static boolean openQuery(String query, Context context) {
        if (context == null || query == null || query.trim().isEmpty()) return false;
        Uri search = Uri.parse(SEARCH_URL + Uri.encode(query.trim()));
        for (String target : PACKAGES) {
            Intent view = new Intent(Intent.ACTION_VIEW, search);
            view.setPackage(target);
            view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                context.startActivity(view);
                return true;
            } catch (ActivityNotFoundException notInstalled) {
                // Not this one; the next package may be installed.
            } catch (RuntimeException failure) {
                Logger.printException(() -> "Could not open YouTube Music", failure);
                Utils.showToastLong(L10n.t("YouTube Music didn't open. Open it yourself to search."));
                return false;
            }
        }
        Utils.showToastShort(L10n.t("YouTube Music isn't installed"));
        return false;
    }

    /**
     * The name TikTok's "Add to music app" check should look for. It asks for Google's YouTube
     * Music by name and leaves YouTube Music out when that's missing, so with only Morphe's on the
     * phone this answers Morphe's name (#865). Any other package keeps the name TikTok asked for.
     */
    public static String installedName(PackageManager packages, String asked) {
        if (!PACKAGE.equals(asked) || packages == null || Setting.isPaused()) return asked;
        return !installed(packages, PACKAGE) && installed(packages, MORPHE_PACKAGE) ? MORPHE_PACKAGE : asked;
    }

    private static boolean installed(PackageManager packages, String name) {
        try {
            packages.getApplicationInfo(name, 0);
            return true;
        } catch (PackageManager.NameNotFoundException | RuntimeException missing) {
            return false;
        }
    }

    /**
     * Whether the sound is the video's own audio: the model's own flag, or the title TikTok
     * gives such a sound in English, which is the one shape a reader outside a translation sees.
     */
    static boolean isOriginal(Object music) {
        if (music == null) return false;
        if (Boolean.TRUE.equals(Reflect.property(music, "isOriginal", "isOriginal"))) return true;
        String title = SoundIdentity.nameOf(music);
        return title != null && title.regionMatches(true, 0, "original sound", 0, "original sound".length());
    }

    /** "title artist", or the title alone, or null when the sound has no title to search by. */
    static String query(Object aweme) {
        Object music = aweme == null ? null : Reflect.property(aweme, "getMusic", "music");
        if (music == null) return null;
        String title = SoundIdentity.nameOf(music);
        if (title == null) return null;
        String artist = SoundIdentity.authorOf(music);
        return artist == null ? title : title + " " + artist;
    }
}
