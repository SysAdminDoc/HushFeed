/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.blockauthor;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.StringSetting;
import app.morphe.extension.tiktok.feed.LiteFeedOverlays;
import app.morphe.extension.tiktok.feedfilter.RuleEnds;
import app.morphe.extension.tiktok.feedfilter.SoundIdentity;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Block sound on TikTok Lite (#860). Lite has no sound page and no player sound button, so a long
 * press on the music disc at the foot of a video's right column blocks the video's sound: the
 * same list TikTok's Block sound writes, which the feed filter reads, with the same Undo banner.
 * A plain tap on the disc stays Lite's own, and with Hide videos with blocked sounds off the long
 * press is Lite's too.
 *
 * <p>Two hooks feed it. Each feed cell hands over its root as Lite builds it ({@link #install}),
 * and the disc in it gets the long press. Each time the cell's author row binds a video ({@link
 * #bind}) the row's name view says which cell it is in, so the long press knows the video.
 */
@SuppressWarnings("unused")
public final class LiteBlockSound {
    /** Each feed cell's root, with the video its author row bound last (null before the first). */
    private static final Map<View, Object> CELLS = new WeakHashMap<>();
    private static final View.OnLongClickListener ON_LONG_PRESS = LiteBlockSound::onLongPress;

    private LiteBlockSound() {
    }

    /** Called with each feed cell's root as Lite builds the cell. */
    public static void install(View cell) {
        if (cell == null) return;
        try {
            synchronized (CELLS) {
                if (!CELLS.containsKey(cell)) CELLS.put(cell, null);
            }
            View disc = LiteFeedOverlays.musicDisc(cell);
            if (disc != null) disc.setOnLongClickListener(ON_LONG_PRESS);
        } catch (Throwable ex) {
            Logger.printException(() -> "Block sound: could not reach a TikTok Lite music disc", ex);
        }
    }

    /** The entry of the author row's bind, with the row's name view and the video it binds. */
    public static void bind(View name, Object video) {
        if (name == null) return;
        try {
            View cell = cellOf(name);
            if (cell == null) return;
            synchronized (CELLS) {
                CELLS.put(cell, video);
            }
        } catch (Throwable ex) {
            Logger.printException(() -> "Block sound: could not follow a TikTok Lite video", ex);
        }
    }

    /** The installed cell [view] sits in, or null. */
    static View cellOf(View view) {
        synchronized (CELLS) {
            View at = view;
            while (at != null) {
                if (CELLS.containsKey(at)) return at;
                ViewParent parent = at.getParent();
                at = parent instanceof View ? (View) parent : null;
            }
        }
        return null;
    }

    /** The video the cell around [view] shows, or null. */
    static Object videoAt(View view) {
        View cell = cellOf(view);
        if (cell == null) return null;
        synchronized (CELLS) {
            return CELLS.get(cell);
        }
    }

    /** False leaves the press to Lite, which then treats it as a tap. */
    static boolean onLongPress(View disc) {
        try {
            if (!Settings.HIDE_BLOCKED_SOUNDS.get()) return false;
            Object video = videoAt(disc);
            Object music = video == null ? null : Reflect.property(video, "getMusic", "music");
            CurrentVideoSound sound = music == null ? null : CurrentVideoSound.of(
                    SoundIdentity.idOf(music), SoundIdentity.nameOf(music), SoundIdentity.authorOf(music));
            if (sound == null || !sound.isUsable()) {
                Utils.showToastShort(L10n.t("No sound to block on this video"));
                return true;
            }
            block(sound, bannerRoot(disc));
            return true;
        } catch (Throwable ex) {
            Logger.printException(() -> "Block sound: could not block a TikTok Lite sound", ex);
            return false;
        }
    }

    /** Records [sound] the way TikTok's Block sound does: by id when it has one, else by name. */
    static void block(CurrentVideoSound sound, ViewGroup root) {
        boolean byId = sound.id != null && !sound.id.isEmpty();
        StringSetting setting = byId ? Settings.BLOCKED_SOUND_IDS : Settings.BLOCKED_SOUND_NAMES;
        String identity = byId ? sound.id : sound.name;
        if (!BlockAuthorOverlay.saveAction(setting, SoundIdentity.withEntry(setting.get(), identity))) return;
        RuleEnds.set(setting, identity, 0);
        Logger.printDebug(() -> "Blocked a TikTok Lite sound " + (byId ? "by id" : "by name"));
        BlockAuthorOverlay.showUndoBanner(root, L10n.f("Skipping videos with %1$s", sound.label()), () -> {
            if (BlockAuthorOverlay.saveAction(setting, SoundIdentity.withoutEntry(setting.get(), identity))) {
                Utils.showToastShort(L10n.f("Unblocked %1$s", sound.label()));
            }
        });
    }

    /** The content root of the window the disc is in, where the banner goes. */
    static ViewGroup bannerRoot(View disc) {
        View top = disc.getRootView();
        View content = top == null ? null : top.findViewById(android.R.id.content);
        if (content instanceof ViewGroup) return (ViewGroup) content;
        return top instanceof ViewGroup ? (ViewGroup) top : null;
    }

    /** Forgets every cell; tests start from nothing. */
    static void resetForTests() {
        synchronized (CELLS) {
            CELLS.clear();
        }
    }
}
