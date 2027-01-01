/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.feed.LikedByLine;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * Who liked a video you posted or reposted (#879), kept from the notifications that say so.
 *
 * <p>TikTok tells you "A, B and 3 others liked a video you reposted" once, in the Inbox's Activity
 * page, and never on the video. Each page of notifications TikTok loads for that screen comes by
 * here, and with the switch on the people a like names are kept under the video they liked.
 * {@link LikedByLine} shows them on it.
 *
 * <p>Nothing is fetched for this and nothing leaves the phone. The names are a preferences file of
 * their own, one entry per video for each account: when the newest like came, how many people TikTok
 * counted, then the people with their ID, name, handle and time, newest first.
 */
public final class VideoLikes {
    public static final String PREFS_NAME = "hushfeed_video_likes";
    private static final String HOOK_FAMILY = "video likes";
    /** {@code BaseNotice.type} of a like on a video you reposted, as TikTok's own reports tell it. */
    static final int REPOST_LIKE_TYPE = 20119;
    /** The {@code accountType} the same notice can carry instead, which TikTok takes as the same thing. */
    static final String REPOST_LIKE_ACCOUNT = "social_upvote_digg_ui";
    /** The most videos kept; the one liked longest ago goes first. */
    static final int MAX_VIDEOS = 1000;
    /** The most people kept for one video, newest first. */
    static final int MAX_PEOPLE = 50;
    /** A notification's own link to its video. */
    private static final Pattern VIDEO_LINK = Pattern.compile("aweme/detail/(\\d+)");

    /** The last page read. Two other patches hand over the same one before they take rows off it. */
    private static WeakReference<Object> lastPage = new WeakReference<>(null);

    private VideoLikes() {
    }

    /** One person who liked a video. */
    public static final class Person {
        public final String uid;
        public final String name;
        /** Without the @, or null when TikTok didn't send it. */
        @Nullable public final String handle;
        final long at;

        Person(String uid, String name, @Nullable String handle, long at) {
            this.uid = uid;
            this.name = name;
            this.handle = handle;
            this.at = at;
        }
    }

    /** What's kept for one video. */
    public static final class Likes {
        /** Newest first, never empty. */
        public final List<Person> people;
        /** How many people TikTok counted, at least as many as it named. */
        public final int count;

        Likes(List<Person> people, int count) {
            this.people = people;
            this.count = Math.max(count, people.size());
        }
    }

    public static boolean wanted() {
        return SettingsStatus.videoLikesEnabled && Settings.VIDEO_LIKES.get();
    }

    /**
     * Called first in NotificationResultViewModel's page handler with (view model, response, load
     * reason), and by the patches that fold or drop likes there, before they do.
     */
    public static void onPage(Object viewModel, Object response, Object reason) {
        try {
            HookStatus.bound(HOOK_FAMILY, "activity page");
            if (response == null || !wanted()) return;
            synchronized (VideoLikes.class) {
                if (lastPage.get() == response) return;
                lastPage = new WeakReference<>(response);
            }
            Context context = Utils.getContext();
            Object lists = Reflect.readField(response, "notices");
            if (context == null || !(lists instanceof List)) return;
            boolean kept = false;
            for (Object items : new ArrayList<>((List<?>) lists)) {
                Object notices = Reflect.readField(items, "items");
                if (!(notices instanceof List)) continue;
                for (Object notice : new ArrayList<>((List<?>) notices)) kept |= keep(context, notice);
            }
            if (kept) Utils.runOnMainThread(LikedByLine::refresh);
        } catch (Throwable failure) {
            HookStatus.threw(HOOK_FAMILY, "activity page", failure);
            Logger.printException(() -> "Video likes: page skipped", failure);
        }
    }

    /** Keeps the people {@code notice} names, when it says they liked a video, and whether that added any. */
    private static boolean keep(Context context, Object notice) throws JSONException {
        Object type = Reflect.readField(notice, "type");
        boolean like = type instanceof Integer
                && ((Integer) type == ActivityLikeBundler.LIKE_TYPE || (Integer) type == REPOST_LIKE_TYPE);
        if (!like && !REPOST_LIKE_ACCOUNT.equals(Reflect.readField(notice, "accountType"))) return false;
        Object template = Reflect.readField(notice, "templateNotice");
        Object extra = Reflect.readField(template, "extraData");
        // A liked comment names the video it's on too, and that video wasn't what they liked.
        if (Reflect.readField(extra, "comment") != null) return false;
        Object ui = Reflect.readField(template, "uiTemplate");
        String video = video(extra, template, ui);
        Object title = Reflect.readField(ui, "titleTemplate");
        Object users = Reflect.readField(title, "fromUsers");
        if (video == null || !(users instanceof List)) return false;
        Object time = Reflect.readField(notice, "createTime");
        long at = time instanceof Long ? (Long) time : 0;
        List<Person> people = new ArrayList<>();
        for (Object user : new ArrayList<>((List<?>) users)) {
            String uid = Reflect.string(user, "getUid", "uid");
            String handle = Reflect.string(user, "getUniqueId", "uniqueId");
            String name = Reflect.string(user, "getNickname", "nickname");
            if (name == null && handle != null) name = "@" + handle;
            if (uid != null && name != null) people.add(new Person(uid, name, handle, at));
        }
        Object counted = Reflect.readField(title, "mergeCount");
        return add(context, video, people, counted instanceof Integer ? (Integer) counted : 0);
    }

    /** The video a notification is about: the one it carries, or the one its links open. */
    @Nullable
    private static String video(Object extra, Object template, Object ui) {
        String id = Reflect.string(Reflect.readField(extra, "aweme"), "getAid", "aid");
        if (id != null) return id;
        for (Object link : new Object[]{Reflect.readField(template, "schemaUrl"),
                Reflect.readField(ui, "rightSchemaUrl"), Reflect.readField(ui, "middleSchemaUrl")}) {
            Matcher found = link == null ? null : VIDEO_LINK.matcher(link.toString());
            if (found != null && found.find()) return found.group(1);
        }
        return null;
    }

    /** Adds {@code people} to a video's, and says whether anything there changed. */
    static synchronized boolean add(Context context, String video, List<Person> people, int count) throws JSONException {
        String key = key(video);
        if (key == null || people.isEmpty()) return false;
        SharedPreferences preferences = preferences(context);
        String before = preferences.getString(key, null);
        Likes had = parse(before);
        List<Person> all = had == null ? new ArrayList<>() : new ArrayList<>(had.people);
        for (Person person : people) {
            long at = person.at;
            for (int i = all.size() - 1; i >= 0; i--) {
                if (!all.get(i).uid.equals(person.uid)) continue;
                at = Math.max(at, all.remove(i).at);
            }
            all.add(new Person(person.uid, person.name, person.handle, at));
        }
        // A stable sort, so people one notification named keep TikTok's order.
        Collections.sort(all, (a, b) -> Long.compare(b.at, a.at));
        int total = Math.max(all.size(), Math.max(count, had == null ? 0 : had.count));
        while (all.size() > MAX_PEOPLE) all.remove(all.size() - 1);
        String after = write(all, total);
        if (after.equals(before)) return false;
        SharedPreferences.Editor editor = preferences.edit();
        if (before == null) dropOldest(preferences, editor);
        editor.putString(key, after).apply();
        return true;
    }

    /** Who liked {@code video}, as far as this phone knows for the account signed in, or null. */
    @Nullable
    public static Likes of(Context context, @Nullable String video) {
        String key = key(video);
        return key == null ? null : parse(preferences(context).getString(key, null));
    }

    public static boolean isEmpty(Context context) {
        return preferences(context).getAll().isEmpty();
    }

    /** Forgets every name, for every account on this phone. */
    public static void clear(Context context) {
        synchronized (VideoLikes.class) {
            preferences(context).edit().clear().apply();
            lastPage = new WeakReference<>(null);
        }
        Utils.runOnMainThread(LikedByLine::refresh);
    }

    /** Makes room for one more video: past {@link #MAX_VIDEOS}, the one liked longest ago goes. */
    private static void dropOldest(SharedPreferences preferences, SharedPreferences.Editor editor) {
        Map<String, ?> all = preferences.getAll();
        if (all.size() < MAX_VIDEOS) return;
        String oldest = null;
        long oldestAt = Long.MAX_VALUE;
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            long at = newest(String.valueOf(entry.getValue()));
            if (at < oldestAt) {
                oldestAt = at;
                oldest = entry.getKey();
            }
        }
        if (oldest != null) editor.remove(oldest);
    }

    /** When the newest like of an entry came, which it starts with, so no entry is parsed to compare them. */
    private static long newest(String entry) {
        try {
            return Long.parseLong(entry.substring(0, entry.indexOf('[')));
        } catch (RuntimeException damaged) {
            return 0;
        }
    }

    private static String write(List<Person> people, int count) throws JSONException {
        JSONArray list = new JSONArray().put(count);
        for (Person person : people) {
            list.put(new JSONArray().put(person.uid).put(person.name)
                    .put(person.handle == null ? "" : person.handle).put(person.at));
        }
        return people.get(0).at + list.toString();
    }

    @Nullable
    private static Likes parse(@Nullable String entry) {
        int start = entry == null ? -1 : entry.indexOf('[');
        if (start < 0) return null;
        try {
            JSONArray list = new JSONArray(entry.substring(start));
            List<Person> people = new ArrayList<>();
            for (int i = 1; i < list.length(); i++) {
                JSONArray person = list.getJSONArray(i);
                String handle = person.getString(2);
                people.add(new Person(person.getString(0), person.getString(1),
                        handle.isEmpty() ? null : handle, person.getLong(3)));
            }
            return people.isEmpty() ? null : new Likes(people, list.getInt(0));
        } catch (JSONException damaged) {
            Logger.printInfo(() -> "Video likes: skipped a damaged entry");
            return null;
        }
    }

    /** The entry of {@code video} for the account signed in, so two accounts don't share names. */
    @Nullable
    private static String key(@Nullable String video) {
        String self = video == null || video.isEmpty() ? null : SignedInUser.id();
        return self == null || self.isEmpty() ? null : self + "/" + video;
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}
