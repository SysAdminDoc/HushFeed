/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings;

import app.morphe.extension.shared.settings.AccountProfiles;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.featuregatelab.FeatureGateLabStore;
import app.morphe.extension.tiktok.privacy.DeviceIdentity;
import app.morphe.extension.tiktok.settings.preference.ReleaseNotes;

import java.util.Arrays;

/**
 * TikTok's own recovery from crashes at launch. On the third launch crash in a row it deletes
 * every preferences file whose name isn't on its keep-list, and Hushfeed's weren't on it: a crash
 * loop erased every setting and the Lab's rules one start before Hushfeed's safe mode could
 * pause anything.
 *
 * <p>This runs where TikTok builds that list, which can be inside its crash handler and before
 * Hushfeed has a context, so it touches no setting: the names are compile-time constants, and
 * reading them loads none of the classes they come from. The one folder listing it makes, for the
 * accounts' own settings, can't throw out of it.
 */
public final class LaunchCrashCleanup {
    /** Every preferences file Hushfeed writes. A new one belongs here as well. */
    static final String[] HUSHFEED_FILES = {
            Setting.PREFERENCES_NAME,
            FeatureGateLabStore.PREFS_NAME,
            ReleaseNotes.PREFS_NAME,
            DeviceIdentity.PREFERENCES,
            app.morphe.extension.tiktok.inbox.GroupChats.PREFS_NAME,
            app.morphe.extension.tiktok.comment.StickerRecents.PREFS_NAME,
            app.morphe.extension.tiktok.settings.preference.NewSettingDots.FILE,
            app.morphe.extension.tiktok.ghostmode.StoryReads.PREFS_NAME,
            app.morphe.extension.tiktok.playback.PictureInPicture.STATE,
            app.morphe.extension.tiktok.ghostmode.LocalLikes.PREFS_NAME,
            app.morphe.extension.tiktok.profile.ProfileChanges.PREFS_NAME,
            app.morphe.extension.tiktok.feed.LiteVideoRegion.PREFS_NAME,
            app.morphe.extension.tiktok.inbox.PushDeliveryReport.PREFS_NAME,
            app.morphe.extension.tiktok.offline.OfflineVideoQuality.PREFS_NAME,
            app.morphe.extension.tiktok.offline.OfflineVideoQuality.SIZES_NAME,
            app.morphe.extension.tiktok.inbox.ActivityLog.PREFS_NAME,
            app.morphe.extension.tiktok.inbox.VideoLikes.PREFS_NAME,
            app.morphe.extension.tiktok.inbox.SeenTimes.PREFS_NAME,
            app.morphe.extension.tiktok.inbox.BlockNotices.PREFS_NAME,
            app.morphe.extension.tiktok.download.SavedStickerSaves.PREFS_NAME,
            app.morphe.extension.tiktok.interaction.LikeFollowCount.PREFS_NAME,
            FeedPresets.PREFS_NAME,
            app.morphe.extension.tiktok.download.CreatorArchive.WATCHES_NAME,
            app.morphe.extension.tiktok.download.CreatorArchive.FOLDERS_NAME,
            app.morphe.extension.tiktok.download.VideoStore.PREFS_NAME,
            app.morphe.extension.tiktok.interaction.GestureActions.FAVORITES_PREFS_NAME,
            app.morphe.extension.tiktok.live.TimedLiveService.CHANNEL,
            app.morphe.extension.tiktok.privacy.ProfileViewHistory.PREFS_NAME,
            app.morphe.extension.tiktok.profile.ProfileHistoryShortcuts.PREFS_NAME,
            AccountProfiles.INDEX_NAME,
            AccountProfiles.GLOBAL_COPY_NAME,
    };

    private LaunchCrashCleanup() {
    }

    /**
     * TikTok's keep-list with Hushfeed's files after it, then each account's own settings (#864),
     * whose names carry the account's uid, so they're read from the folder.
     */
    public static String[] keepHushfeedFiles(String[] kept) {
        String[] accounts = AccountProfiles.copyNamesOnDisk();
        String[] before = kept == null ? new String[0] : kept;
        String[] joined = Arrays.copyOf(before, before.length + HUSHFEED_FILES.length + accounts.length);
        System.arraycopy(HUSHFEED_FILES, 0, joined, before.length, HUSHFEED_FILES.length);
        System.arraycopy(accounts, 0, joined, before.length + HUSHFEED_FILES.length, accounts.length);
        return joined;
    }
}
