/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.feed;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import java.lang.reflect.Field;
import java.util.List;

/**
 * Takes down the interstitial TikTok lays over a video it has classified, so the video
 * plays instead of asking to be tapped through on every pass.
 *
 * A video carries its masks on the Aweme itself: {@code videoMaskInfo}, a list of them, and four
 * typed fields TikTok fills from that list the first time their getter is asked. 48.4.2 puts an
 * underscore in front of the list's and the typed fields' names, which older builds don't. Each
 * mask is a {@code VideoMaskInfo} whose {@code showMask} flag decides whether the overlay is
 * drawn, so clearing that flag is enough and leaves the rest of the model alone. The typed fields
 * are additionally dropped: their getter then reads the list again, whose flags are off by now.
 *
 * <p>The flashing-lights warning is there for people a strobing video can hurt, so it stays until
 * it's asked for by name. The list tells the kinds apart by {@code maskType}: TikTok's getters ask
 * it for 1 (reported), 3 (general), 4 (photosensitive) and 5 (content classification).
 *
 * This runs as the item is bound, before anything has read the model to build the overlay.
 */
public final class SensitiveWarnings {
    /** Cleared outright, whatever else is on. */
    private static final String[] DROPPED_MASKS = {
            "generalMaskInfo",
            "reportMaskInfo",
            "contentClassificationMaskInfo",
    };

    /** Dropped with the rest only when the flashing-lights switch is on too. */
    private static final String PHOTOSENSITIVE_MASK = "photosensitiveMaskInfo";
    /** The {@code maskType} getPhotosensitiveMaskInfo asks the list for. */
    private static final int PHOTOSENSITIVE = 4;

    /** Kept, with the overlay flag turned off. */
    private static final String SINGLE_MASK = "videoMaskInfo";
    private static final String MASK_LIST = "videoMaskInfos";
    private static final String MASK_TYPE = "maskType";
    private static final String SHOW_MASK = "showMask";

    /**
     * What Hook status calls this. The switch reads on whatever happens here, so without a
     * line of its own a renamed mask model is indistinguishable from a video TikTok never
     * flagged: the warning is simply still there and nothing says why.
     */
    static final String FAMILY = "sensitive warnings";

    private SensitiveWarnings() {
    }

    /**
     * True while a video's risk model should read as absent. Called from Aweme's
     * getAwemeRiskModel, the one way TikTok's readers reach it: the Check sources banner, the
     * warning label, the bottom notice, the share panel's warning flag and the flag sent with
     * a share all treat the video as unflagged, which is how they treat most videos. Paused,
     * the switch answers off.
     */
    public static boolean hideUnverifiedNotices() {
        return SettingsStatus.unverifiedNoticesEnabled && Settings.HIDE_UNVERIFIED_NOTICES.get();
    }

    /**
     * One label off a video shared into a chat ("Caution · May contain inaccurate information",
     * or a policy title), read by the card as its cover loads. The sender's app writes these into
     * the message, so they never pass through the risk model. A null is what a share without a
     * label has, and the card then draws no strip.
     */
    public static Object chatCardLabel(Object label) {
        return hideUnverifiedNotices() ? null : label;
    }

    /**
     * True while TikTok's Know the facts warnings should stay down. Asked in front of the gate the
     * top caution banner ("Check your sources before sharing") and its trigger both call, where a
     * false is what every video without that warning gets, and in front of the prompt TikTok
     * raises when one is shared, where a false lets the share go ahead. This is its own model
     * (KtfInfo on the upload struct), not the risk model the unverified notices switch empties.
     * Paused, the switch answers off.
     */
    public static boolean hideCheckYourSources() {
        return SettingsStatus.checkYourSourcesEnabled && Settings.HIDE_CHECK_YOUR_SOURCES.get();
    }

    /**
     * Called as TikTok binds a feed item.
     *
     * @param videoItemParams a {@code com.ss.android.ugc.aweme.feed.model.VideoItemParams}
     */
    public static void clear(Object videoItemParams) {
        try {
            if (!Settings.HIDE_SENSITIVE_WARNINGS.get()) {
                return;
            }

            Object aweme = Reflect.property(videoItemParams, "getAweme", "aweme");
            if (aweme == null) {
                return;
            }

            boolean flashing = Settings.SKIP_FLASHING_LIGHTS_WARNINGS.get();

            hideKind(Reflect.readField(aweme, SINGLE_MASK), flashing);

            Field listField = modelField(aweme.getClass(), MASK_LIST);
            if (listField == null) {
                // Every warning but the single one comes through the list, so the switch does
                // next to nothing without it: that was 48.4.2 until the new name was read.
                HookStatus.missingMember(FAMILY, "field", aweme.getClass().getName(), MASK_LIST);
            } else {
                Object list = listField.get(aweme);
                if (list instanceof List) {
                    for (Object mask : (List<?>) list) {
                        hideKind(mask, flashing);
                    }
                }
            }

            for (String name : DROPPED_MASKS) {
                dropMask(aweme, name);
            }
            if (flashing) {
                dropMask(aweme, PHOTOSENSITIVE_MASK);
            }
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not clear the content warning", ex);
        }
    }

    /**
     * Turns off a mask that says what kind it is, leaving the flashing-lights one alone until
     * it's asked for. A mask with no kind is left alone as well: none of TikTok's getters would
     * find it in the list, and it could be the one that matters.
     */
    private static void hideKind(Object mask, boolean flashing) throws IllegalAccessException {
        if (mask == null) {
            return;
        }
        if (!flashing) {
            Field typeField = Reflect.field(mask.getClass(), MASK_TYPE);
            if (typeField == null) {
                HookStatus.missingMember(FAMILY, "field", mask.getClass().getName(), MASK_TYPE);
                return;
            }
            Object type = typeField.get(mask);
            if (!(type instanceof Number) || ((Number) type).intValue() == PHOTOSENSITIVE) {
                return;
            }
        }
        hideMask(mask);
    }

    private static void dropMask(Object aweme, String name) throws IllegalAccessException {
        Field field = modelField(aweme.getClass(), name);
        if (field == null) {
            // Not every build carries all four, and TikTok's own reset skips the ones it has
            // dropped, so an absent one is ordinary rather than a miss worth reporting.
            return;
        }
        hideMask(field.get(aweme));
        clearField(aweme, field);
    }

    /** One of Aweme's mask fields, under 48.4.2's name or the one before it. */
    private static Field modelField(Class<?> type, String name) {
        return Reflect.firstField(type, '_' + name, name);
    }

    /** Turns off a single mask's overlay flag. */
    private static void hideMask(Object mask) {
        if (mask == null) {
            return;
        }
        Field field = Reflect.field(mask.getClass(), SHOW_MASK);
        if (field == null) {
            HookStatus.missingMember(FAMILY, "field", mask.getClass().getName(), SHOW_MASK);
            return;
        }
        try {
            field.set(mask, Boolean.FALSE);
            HookStatus.bound(FAMILY, mask.getClass().getName() + '#' + SHOW_MASK);
        } catch (Exception refused) {
            // Found and would not take the value: the model kept the name and changed the type,
            // or the field is final. Either way the warning stays, and the row now says so.
            HookStatus.missingMember(FAMILY, "writable field", mask.getClass().getName(), SHOW_MASK);
            Logger.printDebug(() -> "Could not turn off " + SHOW_MASK, refused);
        }
    }

    private static void clearField(Object target, Field field) {
        try {
            field.set(target, null);
        } catch (Exception refused) {
            HookStatus.missingMember(FAMILY, "writable field", target.getClass().getName(), field.getName());
            Logger.printDebug(() -> "Could not clear " + field.getName(), refused);
        }
    }
}
