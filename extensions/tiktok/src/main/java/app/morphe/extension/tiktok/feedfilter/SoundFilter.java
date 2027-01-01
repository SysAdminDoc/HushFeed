/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.feedfilter;

import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;

import com.ss.android.ugc.aweme.feed.model.Aweme;

/**
 * Drops videos that use a blocked sound.
 *
 * {@code Aweme.getMusic()} is unobfuscated on TikTok 46.2.3 and returns the
 * {@code com.ss.android.ugc.aweme.music.model.Music} model. A sound is matched by its id,
 * which the player's block-sound button records, or by a phrase in its name, since the
 * same audio is re-uploaded under many ids and "original sound" variants.
 */
public class SoundFilter implements IFilter {
    @Override
    public boolean getEnabled() {
        if (!Settings.HIDE_BLOCKED_SOUNDS.get()) {
            return false;
        }
        return !isBlank(RuleEnds.active(Settings.BLOCKED_SOUND_IDS)) || !isBlank(RuleEnds.active(Settings.BLOCKED_SOUND_NAMES));
    }

    @Override
    public boolean getFiltered(Aweme item) {
        String blockedIds = RuleEnds.active(Settings.BLOCKED_SOUND_IDS);
        if (!isBlank(blockedIds)) {
            // The Not interested sheet identifies the added song, even when the post
            // has its own original soundtrack under getMusic().
            Object added = Reflect.readField(item, "addedSoundMusicInfo");
            if (added != null && SoundIdentity.containsEntry(blockedIds, SoundIdentity.idOf(added))) return true;
        }
        Object music = Reflect.property(item, "getMusic", "music");
        if (music == null) {
            return false;
        }

        String id = SoundIdentity.idOf(music);
        if (id != null && SoundIdentity.containsEntry(blockedIds, id)) {
            return true;
        }

        String name = SoundIdentity.nameOf(music);
        if (name == null) {
            return false;
        }
        // Folded like the word lists, so a Turkish or Greek name typed in capitals still matches.
        String lower = KeywordRules.fold(name);
        for (String phrase : SoundIdentity.entries(RuleEnds.active(Settings.BLOCKED_SOUND_NAMES))) {
            if (lower.contains(KeywordRules.fold(phrase))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
