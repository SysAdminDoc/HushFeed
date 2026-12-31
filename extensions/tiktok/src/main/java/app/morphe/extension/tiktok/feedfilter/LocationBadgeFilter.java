/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feedfilter;

import androidx.annotation.Nullable;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.FeedFilterCounters;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;
import com.ss.android.ugc.aweme.feed.model.Aweme;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** A place badge is an explicit content preference, not proof that a post is a paid ad. */
public final class LocationBadgeFilter implements IFilter {
    private static final String FAMILY = "location badges";
    /** The export's route for the strips above a caption, one list per read of a video's strips. */
    static final String STRIP_SOURCE = "CaptionStrip";
    /** The export's route for the tags around the creator's name, one list per row drawn. */
    static final String TAG_SOURCE = "TagRow";
    static final String PLACE_REASON = "placeLabel";
    static final String TOOL_REASON = "creationTag";
    /**
     * Strips that ask the viewer to make something with a tool: an effect, a template, an editing
     * app (CapCut and its siblings) or an AI style (#51). Every key is one TikTok 47.1.4's own code
     * names; anchor_effect, anchor_ucg_template, anchor_pugc_template and anchor_capcut were seen
     * served on 47.0.3 and 47.1.4. Films, dramas and places have their own switches, and other
     * apps' promotions (Lemon8, the photo app) stay.
     */
    static final Set<String> CREATION_TOOL_KEYS = Set.of(
            "anchor_effect", "anchor_edit_effect", "anchor_voice_filter_anchor", "anchor_tts_voice",
            "anchor_template", "anchor_ucg_template", "anchor_pugc_template", "anchor_ugc_photo_template",
            "anchor_sgt_template", "anchor_aigt_template", "anchor_tt_capcut_template",
            "anchor_capcut", "anchor_hypic", "anchor_editor_pro", "anchor_auto_cut",
            "anchor_ai_style", "anchor_ai_group_shot", "anchor_ai_portrait", "anchor_ai_remix",
            "anchor_aigc_avatar", "anchor_text_to_image");
    static final String TITLE_REASON = "titleTag";
    /**
     * Strips that name the film, show, short drama, book, podcast or game a video is about (#774).
     * Every key is one TikTok 48.4.2's own code names. News, encyclopedia, sport, ticket and event
     * strips stay.
     */
    static final Set<String> TITLE_KEYS = Set.of(
            "anchor_movie_tok", "anchor_mini_drama_reservation", "anchor_pine_drama", "anchor_vertical_solution",
            "anchor_book_tok", "anchor_podcast",
            "anchor_game", "anchor_tiktok_game", "anchor_tiktok_game_creator", "anchor_minigame");
    static final String SHOP_REASON = "shopTag";
    /**
     * Strips that sell something: a TikTok Shop link, a product, a "Find ..." shop search with the
     * bag icon (#271) or an ad's buy button. Every key is one TikTok 47.5.3's own code names. The
     * plain Search strip (anchor_search, anchor_keyword) stays, so a search tag still works.
     */
    static final Set<String> SHOP_KEYS = Set.of(
            "anchor_shop", "anchor_auto_shop", "anchor_complex_shop", "anchor_to_shop",
            "anchor_shop_showcase", "anchor_product", "anchor_ba_product_link",
            "anchor_cta_shop", "anchor_cta_shop_now", "anchor_cta_buy_now", "anchor_cta_buy_here",
            "anchor_cta_buy_today");
    // This is TikTok's component key, not a caption, place name, locale or broad POI field.
    private static final String PLACE_KEY = "anchor_poi";
    /** TikTok's number for a strip naming several places, which has no key in its own table. */
    private static final int SEVERAL_PLACES_TYPE = 133;
    /**
     * The tags TikTok 48 names a video's place with (#773): a plain pin line over the creator's name,
     * or under it. They come with the video's standard tags, beside its strips.
     */
    static final Set<String> PLACE_TAG_KEYS = Set.of("high_tag_poi_check_in", "meta_tag_poi_check_in");
    private static final String[] TAG_ROWS = {"highTag", "metaTag"};
    private static final FeedServedKinds STRIP_KINDS = new FeedServedKinds("Caption strip");
    private static final FeedServedKinds TAG_KINDS = new FeedServedKinds("Feed tag");

    @Override public boolean getEnabled() { return Settings.FILTER_LOCATION_VIDEOS.get(); }

    @Override public boolean getFiltered(Aweme item) { return hasBadge(item); }

    public static boolean hasBadge(Aweme item) {
        Object value = Reflect.required(item, "getAnchors", FAMILY);
        try {
            if (value instanceof List<?>) {
                for (Object anchor : (List<?>) value) if (PLACE_KEY.equals(stripKey(anchor))) return true;
            }
            return hasPlaceTag(item);
        } catch (RuntimeException error) {
            HookStatus.threw(FAMILY, "read anchors", error);
        }
        return false;
    }

    /** Whether one of [item]'s tag rows names a place. TikTok Lite's videos have no such rows. */
    private static boolean hasPlaceTag(Aweme item) {
        Object info = item == null ? null : optional(item, "getStandardComponentInfo");
        for (String row : TAG_ROWS) {
            Object tags = value(value(info, row), "tags");
            if (!(tags instanceof List<?>)) continue;
            for (Object tag : (List<?>) tags) if (isPlaceTag(tag)) return true;
        }
        return false;
    }

    private static boolean isPlaceTag(Object tag) {
        Object key = tagKey(tag);
        return key instanceof String && PLACE_TAG_KEYS.contains(key);
    }

    private static Object tagKey(Object tag) {
        return value(value(tag, "key"), "componentKey");
    }

    /**
     * The key TikTok gives a strip the server sent without one, by the strip's type number, for the
     * strips the switches here take out. The table is TikTok 48.4.2's own: its feed fills the key in
     * while a video is bound, so a strip read before that is still known (#773).
     */
    @Nullable
    private static String keyOfType(int type) {
        switch (type) {
            case 45: return PLACE_KEY;
            case 28: return "anchor_effect";
            case 64: return "anchor_edit_effect";
            case 72: return "anchor_voice_filter_anchor";
            case 50: return "anchor_tts_voice";
            case 29: return "anchor_template";
            case 65: return "anchor_ucg_template";
            case 78: return "anchor_pugc_template";
            case 87: return "anchor_ugc_photo_template";
            case 127: return "anchor_sgt_template";
            case 111: return "anchor_aigt_template";
            case 110: return "anchor_tt_capcut_template";
            case 54: return "anchor_capcut";
            case 74: return "anchor_hypic";
            case 67: return "anchor_editor_pro";
            case 66: return "anchor_auto_cut";
            case 82: return "anchor_ai_style";
            case 94: return "anchor_ai_group_shot";
            case 70: return "anchor_aigc_avatar";
            case 102: return "anchor_text_to_image";
            case 61: return "anchor_movie_tok";
            case 126: return "anchor_mini_drama_reservation";
            case 117: return "anchor_pine_drama";
            case 51: return "anchor_vertical_solution";
            case 57: return "anchor_book_tok";
            case 129: return "anchor_podcast";
            case 24:
            case 139: return "anchor_game";
            case 79: return "anchor_tiktok_game";
            case 119: return "anchor_tiktok_game_creator";
            case 48: return "anchor_minigame";
            case 33: return "anchor_shop";
            case 35: return "anchor_complex_shop";
            case 89: return "anchor_shop_showcase";
            case 76: return "anchor_ba_product_link";
            default: return null;
        }
    }

    /** What an anchor is, by the key TikTok sent or the one it fills in from the type number. */
    @Nullable
    private static String stripKey(Object anchor) {
        Object key = Reflect.required(anchor, "getComponentKey", FAMILY);
        Object type = anchor == null ? null : optional(anchor, "getType");
        if (type instanceof Integer && (Integer) type == SEVERAL_PLACES_TYPE) return PLACE_KEY;
        if (key instanceof String && !((String) key).isEmpty()) return (String) key;
        return type instanceof Integer ? keyOfType((Integer) type) : null;
    }

    /** The effects, templates and tools a video was made with, by the words on their strips (#784). */
    public static List<String> toolNames(Aweme item) {
        List<String> names = new ArrayList<>();
        try {
            Object anchors = Reflect.required(item, "getAnchors", FAMILY);
            if (!(anchors instanceof List<?>)) return names;
            for (Object anchor : (List<?>) anchors) {
                String key = stripKey(anchor);
                if (key == null || !CREATION_TOOL_KEYS.contains(key)) continue;
                Object words = optional(anchor, "getKeyword");
                if (words instanceof String && !((String) words).trim().isEmpty()) names.add(((String) words).trim());
            }
        } catch (RuntimeException error) {
            HookStatus.threw(FAMILY, "tool names", error);
        }
        return names;
    }

    /** Called only by the native badge renderer. Never edits Aweme.getAnchors() or its elements. */
    public static List<?> visibleAnchors(List<?> anchors) {
        HookStatus.bound(FAMILY, "native badge list");
        countStrips(anchors);
        boolean places = Settings.HIDE_LOCATION_LABELS.get();
        boolean tools = Settings.HIDE_CREATION_TAGS.get();
        boolean titles = Settings.HIDE_TITLE_TAGS.get();
        boolean shops = Settings.HIDE_SHOP.get();
        if (!places && !tools && !titles && !shops || anchors == null || anchors.isEmpty()) return anchors;
        try {
            ArrayList<Object> kept = null;
            int placesHidden = 0;
            int toolsHidden = 0;
            int titlesHidden = 0;
            int shopsHidden = 0;
            for (int i = 0; i < anchors.size(); i++) {
                Object anchor = anchors.get(i);
                String key = stripKey(anchor);
                boolean place = places && PLACE_KEY.equals(key);
                boolean tool = tools && key != null && CREATION_TOOL_KEYS.contains(key);
                boolean title = titles && key != null && TITLE_KEYS.contains(key);
                boolean shop = shops && key != null && SHOP_KEYS.contains(key);
                if (place || tool || title || shop) {
                    if (kept == null) kept = new ArrayList<>(anchors.subList(0, i));
                    if (place) placesHidden++;
                    else if (tool) toolsHidden++;
                    else if (title) titlesHidden++;
                    else shopsHidden++;
                } else if (kept != null) {
                    kept.add(anchor);
                }
            }
            if (kept == null) return anchors;
            if (placesHidden > 0) {
                HookStatus.bound(FAMILY, "location entries hidden");
                FeedFilterCounters.removed(STRIP_SOURCE, placesHidden, PLACE_REASON);
            }
            if (toolsHidden > 0) {
                HookStatus.bound(FAMILY, "creation tags hidden");
                FeedFilterCounters.removed(STRIP_SOURCE, toolsHidden, TOOL_REASON);
            }
            if (titlesHidden > 0) {
                HookStatus.bound(FAMILY, "title tags hidden");
                FeedFilterCounters.removed(STRIP_SOURCE, titlesHidden, TITLE_REASON);
            }
            if (shopsHidden > 0) {
                HookStatus.bound(FAMILY, "shop tags hidden");
                FeedFilterCounters.removed(STRIP_SOURCE, shopsHidden, SHOP_REASON);
            }
            return kept;
        } catch (RuntimeException error) {
            HookStatus.threw(FAMILY, "badge list", error);
            Logger.printException(() -> "Could not hide caption strips", error);
            return anchors;
        }
    }

    /**
     * The tags one row around the creator's name is built from (#773), without the place's when
     * Hide location labels is on. Never edits the video's own list.
     */
    public static List<?> drawnTags(List<?> tags) {
        HookStatus.bound(FAMILY, "tag row");
        countTags(tags);
        List<?> visible = visibleTags(tags);
        if (visible != tags) {
            HookStatus.bound(FAMILY, "location tags hidden");
            FeedFilterCounters.removed(TAG_SOURCE, tags.size() - visible.size(), PLACE_REASON);
        }
        return visible;
    }

    /** The same list for TikTok's questions about whether a video has tags, which count nothing. */
    public static List<?> visibleTags(List<?> tags) {
        if (tags == null || tags.isEmpty() || !Settings.HIDE_LOCATION_LABELS.get()) return tags;
        try {
            ArrayList<Object> kept = new ArrayList<>(tags.size());
            for (Object tag : tags) if (!isPlaceTag(tag)) kept.add(tag);
            return kept.size() == tags.size() ? tags : kept;
        } catch (RuntimeException error) {
            HookStatus.threw(FAMILY, "tag row", error);
            Logger.printException(() -> "Could not hide location tags", error);
            return tags;
        }
    }

    /** Counts a tag row by kind, like {@link #countStrips} does a video's strips. */
    private static void countTags(List<?> tags) {
        if (tags == null) return;
        try {
            FeedFilterCounters.sawList(TAG_SOURCE, tags.size());
            for (Object tag : tags) {
                String kind = FeedServedKinds.kind(tagKey(tag), null);
                if (kind == null) continue;
                FeedFilterCounters.sawKind(TAG_SOURCE, kind);
                TAG_KINDS.note(kind);
            }
        } catch (RuntimeException error) {
            HookStatus.threw(FAMILY, "count tag kinds", error);
        }
    }

    /**
     * Counts the strips the renderer is handed, by kind, whatever the logging switch and the
     * place switches say, so an export says which strips a phone is served. Strips that promote
     * something else (a Lemon8 link, a "Find ..." search) reach some phones and not others, so
     * their keys have to come from the phones that get them.
     */
    private static void countStrips(List<?> anchors) {
        if (anchors == null) return;
        try {
            FeedFilterCounters.sawList(STRIP_SOURCE, anchors.size());
            for (Object anchor : anchors) {
                if (anchor == null) continue;
                String kind = FeedServedKinds.kind(optional(anchor, "getComponentKey"), optional(anchor, "getType"));
                if (kind == null) continue;
                FeedFilterCounters.sawKind(STRIP_SOURCE, kind);
                STRIP_KINDS.note(kind);
            }
        } catch (RuntimeException error) {
            HookStatus.threw(FAMILY, "count strip kinds", error);
        }
    }

    /** A no-argument read that is only diagnostic, so a build without it is no hook failure. */
    private static Object optional(Object target, String name) {
        Method method = Reflect.method(target.getClass(), name);
        if (method == null) return null;
        try {
            return method.invoke(target);
        } catch (ReflectiveOperationException error) {
            return null;
        }
    }

    /** The field [name] of [target], or null when either isn't there. */
    private static Object value(Object target, String name) {
        Field field = target == null ? null : Reflect.field(target.getClass(), name);
        if (field == null) return null;
        try {
            return field.get(target);
        } catch (IllegalAccessException error) {
            return null;
        }
    }

    /** Forgets the strip and tag kinds already named, between deterministic runtime tests. */
    static void resetStripKindsForTests() {
        STRIP_KINDS.resetForTests();
        TAG_KINDS.resetForTests();
    }
}
