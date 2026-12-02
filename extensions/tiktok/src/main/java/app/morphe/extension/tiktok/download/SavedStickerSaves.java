/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.comment.StickerCreator;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The stickers on the Saved page of TikTok's sticker panel, saved to the sticker folder (#597).
 * Save all saved stickers reads the whole list from TikTok's own favorites call and saves each one
 * the way Save media saves a single sticker, as one run with a progress row and a toast at the
 * end. With Save stickers as you save them on, a sticker added to Saved is saved as it's added.
 *
 * <p>Every sticker saved here is remembered by its id with where it landed, so a second run skips
 * the ones still there and saves again any whose file was deleted. The bridges at the bottom are
 * stubs the Downloads patch fills in from TikTok's sticker API; an unpatched build reads nothing.
 */
@SuppressWarnings("unused")
public final class SavedStickerSaves {
    /** Which stickers were saved here, by key, with where each one landed. */
    public static final String PREFS_NAME = "hushfeed_saved_stickers";
    /** The queue label: a sticker save, so a run left unfinished is named as one. */
    static final String LABEL = "sticker";
    /** Stickers asked for per read. The panel's own first read asks for up to 500. */
    static final long PAGE = 200;
    /** Reads before a list that keeps saying it has more is taken as all there is. */
    static final int MAX_PAGES = 50;

    /** The hook status row the two add hooks report under. */
    public static final String HOOK_FAMILY = "saved sticker saves";

    private static final AtomicBoolean RUNNING = new AtomicBoolean();
    /** Added stickers queued or saving now, by key, so one add is one save. */
    private static final Set<String> PENDING = Collections.newSetFromMap(new ConcurrentHashMap<>());

    /** One read of the saved stickers from {@code cursor}: TikTok's answer, or null. */
    interface Reader {
        Object read(long cursor, long count) throws InterruptedException;
    }

    /** Saves one sticker. The tests put a fake in its place. */
    interface Saver {
        StickerGallerySaver.SaveResult save(Context app, StickerGallerySaver.StickerAsset asset);
    }

    static volatile Reader readerForTests;
    static volatile Saver saverForTests;

    /** One saved sticker: the key it's remembered by, and what to download. */
    static final class Item {
        final String key;
        final StickerGallerySaver.StickerAsset asset;

        Item(String key, StickerGallerySaver.StickerAsset asset) {
            this.key = key;
            this.asset = asset;
        }
    }

    private SavedStickerSaves() {
    }

    /** Whether the patch put the read in, so the rows can do what they say. */
    public static boolean available() {
        return SettingsStatus.savedStickerSavesEnabled;
    }

    /** The Downloads row: reads every saved sticker, then saves the ones not saved here yet. */
    public static void saveAll(Context context) {
        if (context == null) return;
        if (!RUNNING.compareAndSet(false, true)) {
            Utils.showToastShort(L10n.t("Already saving your stickers"));
            return;
        }
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        Utils.showToastShort(L10n.t("Reading your saved stickers"));
        boolean accepted = Utils.runOnBackgroundThread(() -> {
            boolean queued = false;
            try {
                List<Object> stickers = readAll(reader());
                if (stickers == null) {
                    Utils.showToastLong(L10n.t("Couldn't read your saved stickers. Try again."));
                } else if (stickers.isEmpty()) {
                    Utils.showToastShort(L10n.t("You have no saved stickers"));
                } else {
                    queued = start(app, items(stickers));
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException failure) {
                Logger.printException(() -> "Could not read the saved stickers", failure);
                Utils.showToastLong(L10n.t("Couldn't read your saved stickers. Try again."));
            } finally {
                if (!queued) RUNNING.set(false);
            }
        });
        if (!accepted) {
            RUNNING.set(false);
            Utils.showToastLong(L10n.t("Couldn't read your saved stickers. Try again."));
        }
    }

    /**
     * Every saved sticker, page by page, or null when the first read got no answer. A later read
     * that fails ends the list where it got to, and so does a cursor that stops moving.
     */
    static List<Object> readAll(Reader reader) throws InterruptedException {
        List<Object> all = new ArrayList<>();
        boolean answered = readPages(reader, stickers -> {
            for (Object sticker : stickers) if (sticker != null) all.add(sticker);
            return true;
        });
        return answered ? all : null;
    }

    /** What a read of the saved stickers does with each page. */
    private interface Pages {
        /** Takes one page's stickers; false when nothing more needs reading. */
        boolean take(List<?> stickers);
    }

    /** Reads the saved stickers page by page as {@link #readAll} does. False when the first read got no answer. */
    private static boolean readPages(Reader reader, Pages pages) throws InterruptedException {
        long cursor = 0;
        for (int page = 0; page < MAX_PAGES; page++) {
            Object answer = reader.read(cursor, PAGE);
            if (answer == null) {
                if (page == 0) return false;
                int read = page;
                Logger.printInfo(() -> "Saved stickers: read " + read + " pages, then got no answer");
                break;
            }
            Object stickers = Reflect.property(answer, "getStickers", "stickers");
            if (stickers instanceof List && !pages.take((List<?>) stickers)) break;
            if (!Boolean.TRUE.equals(Reflect.property(answer, "getHasMore", "hasMore"))) break;
            Object next = Reflect.property(answer, "getCursor", "cursor");
            if (!(next instanceof Long) || (Long) next == cursor) break;
            cursor = (Long) next;
        }
        return true;
    }

    /** The stickers a run saves, in TikTok's order, each once, leaving out any with no address. */
    static List<Item> items(List<Object> stickers) {
        Map<String, Item> items = new LinkedHashMap<>();
        for (Object sticker : stickers) {
            Item item = item(sticker);
            if (item != null && !items.containsKey(item.key)) items.put(item.key, item);
        }
        return new ArrayList<>(items.values());
    }

    static Item item(Object sticker) {
        StickerGallerySaver.StickerAsset asset = StickerGallerySaver.findSourceStickerAsset(sticker);
        if (asset == null || asset.urls.isEmpty()) return null;
        return new Item(keyOf(sticker, asset), asset);
    }

    /** The sticker's id, else its GIPHY or Tenor id, else its address. */
    static String keyOf(Object sticker, StickerGallerySaver.StickerAsset asset) {
        Object base = Reflect.readField(sticker, "stickerBase");
        Object id = base == null ? null : Reflect.readField(base, "id");
        if (id != null && !"0".equals(id.toString())) return "id " + id;
        Object third = base == null ? null : Reflect.readField(base, "thirdPartyStickerId");
        if (third != null && !third.toString().isEmpty()) return "third " + third;
        return "url " + asset.url;
    }

    /** Queues the run. False when it couldn't start, and the reader has been told. */
    static boolean start(Context app, List<Item> items) {
        if (items.isEmpty()) {
            Utils.showToastLong(L10n.t("No sticker could be saved. Try again."));
            return false;
        }
        Saver saver = saver();
        SaveProgress progress = SaveProgress.queuedFiles(items.size());
        MediaJobScheduler.Job job = progress.submit(LABEL, null, items.size(),
                () -> run(app, items, saver, progress), () -> RUNNING.set(false));
        if (job == null) {
            Utils.showToastLong(L10n.t("No sticker could be saved. Try again."));
            return false;
        }
        return true;
    }

    /**
     * The run itself, on a media worker. A sticker saved here before whose file is still there is
     * counted and left alone. One that fails is skipped and the rest still save. Answers what the
     * toast said.
     */
    static String run(Context app, List<Item> items, Saver saver, SaveProgress progress) {
        SharedPreferences record = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        int[] already = {0};
        String message;
        try {
            SaveProgress.Outcome outcome = progress.run(index -> {
                Item item = items.get(index);
                if (stillThere(app, record.getString(item.key, null))) {
                    already[0]++;
                    SaveRecords.countedWithoutFile();
                    return;
                }
                StickerGallerySaver.SaveResult result = saver.save(app, item.asset);
                if (result == null || !result.success) {
                    throw new IOException(result == null ? "No answer" : result.message);
                }
                record.edit().putString(item.key, result.location).apply();
            });
            message = message(app, outcome, already[0]);
        } catch (RuntimeException failure) {
            Logger.printException(() -> "The saved stickers run failed", failure);
            message = L10n.t("No sticker could be saved. Try again.");
        }
        SaveNotice.saved(message, null);
        return message;
    }

    /**
     * How many this run saved, and on a line of its own how many were saved here before. A run
     * cut short says what's in the folder and why the rest aren't.
     */
    static String message(Context context, SaveProgress.Outcome outcome, int already) {
        if (outcome.saved == 0 && outcome.cancelled == 0 && outcome.stop == SaveProgress.Stop.NONE) {
            return L10n.t("No sticker could be saved. Try again.");
        }
        String before = already <= 0 ? null : L10n.quantity(context, already, "One was already saved",
                "%1$s were already saved", String.valueOf(already));
        if (!outcome.complete()) {
            String said = SaveProgress.message(outcome, "");
            return before == null ? said : said + "\n" + before;
        }
        int fresh = outcome.saved - Math.max(0, already);
        if (fresh <= 0) return before;
        String saved = L10n.quantity(context, fresh, "Saved one sticker", "Saved %1$s stickers",
                String.valueOf(fresh));
        return before == null ? saved : saved + "\n" + before;
    }

    /** Whether a file saved here is still where it landed. */
    static boolean stillThere(Context context, String location) {
        if (location == null || location.isEmpty()) return false;
        if (!location.startsWith("content:")) return new File(location).isFile();
        try (Cursor cursor = context.getContentResolver().query(Uri.parse(location),
                new String[]{MediaStore.MediaColumns._ID}, null, null, null)) {
            return cursor != null && cursor.moveToFirst();
        } catch (RuntimeException unreadable) {
            // A file another install of TikTok saved isn't this one's to read, so it saves again.
            return false;
        }
    }

    /** True while Save stickers as you save them is on and the patch put its hook in. */
    static boolean savesAsAdded() {
        return available() && Settings.SAVE_NEW_SAVED_STICKERS.get();
    }

    /**
     * Called as TikTok's sticker repository adds a sticker to the Saved list, with the
     * StickerItem: the end of an add that read its sticker back, or one made with Create or Photo
     * to sticker, which goes straight to the list. With Save stickers as you save them on, the
     * sticker is saved to the sticker folder unless it was saved here already.
     */
    public static void onAdded(Object sticker) {
        try {
            if (sticker == null || !savesAsAdded()) return;
            HookStatus.bound(HOOK_FAMILY, "Saved list add");
            queue(sticker);
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not save the added sticker", failure);
        }
    }

    /**
     * Called as TikTok's add to Saved ends, every way it's made (a comment's or a chat's Save
     * sticker, the sticker panel's own add), with the sticker TikTok read back after the add, its
     * id, and that id as text. A comment's add reads nothing back and ends with only the id, so
     * the sticker is looked up on Saved, where the add just put it at the top (#597).
     */
    public static void onAddFinished(Object sticker, long id, String textId) {
        try {
            if (!savesAsAdded()) return;
            HookStatus.bound(HOOK_FAMILY, "add to Saved finished");
            if (sticker != null) {
                queue(sticker);
                return;
            }
            String named = textId != null && !textId.isEmpty() ? textId : String.valueOf(id);
            boolean accepted = Utils.runOnBackgroundThread(() -> {
                try {
                    Object found = find(reader(), id, textId);
                    if (found == null) {
                        Logger.printInfo(() -> "Saved stickers: sticker " + named + " isn't on Saved, nothing saved");
                    } else {
                        queue(found);
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } catch (RuntimeException failure) {
                    Logger.printException(() -> "Could not find the added sticker " + named, failure);
                }
            });
            if (!accepted) Logger.printInfo(() -> "Saved stickers: couldn't look up sticker " + named);
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not save the added sticker", failure);
        }
    }

    /**
     * The saved sticker with this id or text id, reading Saved from the newest until it turns
     * up, or null when it isn't there.
     */
    static Object find(Reader reader, long id, String textId) throws InterruptedException {
        Object[] found = {null};
        readPages(reader, stickers -> {
            for (Object sticker : stickers) {
                if (sticker != null && isSticker(sticker, id, textId)) {
                    found[0] = sticker;
                    return false;
                }
            }
            return true;
        });
        return found[0];
    }

    /** Whether a saved sticker is the one with this id, or this id as text, or this GIPHY or Tenor id. */
    static boolean isSticker(Object sticker, long id, String textId) {
        Object base = Reflect.readField(sticker, "stickerBase");
        if (base == null) return false;
        Object own = Reflect.readField(base, "id");
        String ownId = own == null ? null : own.toString();
        if (id != 0 && String.valueOf(id).equals(ownId)) return true;
        if (textId == null || textId.isEmpty()) return false;
        Object third = Reflect.readField(base, "thirdPartyStickerId");
        return textId.equals(ownId) || (third != null && textId.equals(third.toString()));
    }

    /**
     * Queues one added sticker's save, unless the same sticker is queued or saving already: the
     * add's end and the repository's add both see a sticker the add read back.
     */
    private static void queue(Object sticker) {
        Item item = item(sticker);
        Context context = Utils.getContext();
        if (item == null || context == null) {
            Logger.printInfo(() -> "Saved stickers: an added sticker had no address to save");
            return;
        }
        if (!PENDING.add(item.key)) return;
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        Saver saver = saver();
        MediaJobScheduler.submit(LABEL, StickerGallerySaver.stickerJobKey(item.asset),
                () -> saveAdded(app, item, saver), () -> PENDING.remove(item.key));
    }

    /** One added sticker's save, on a media worker. Answers what the toast said, or null. */
    static String saveAdded(Context app, Item item, Saver saver) {
        SharedPreferences record = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (stillThere(app, record.getString(item.key, null))) {
            Logger.printInfo(() -> "Saved stickers: " + item.key + " is in the sticker folder already");
            return null;
        }
        StickerGallerySaver.SaveResult result = saver.save(app, item.asset);
        if (result == null) {
            Logger.printInfo(() -> "Saved stickers: " + item.key + " got no answer");
            return null;
        }
        if (result.success) record.edit().putString(item.key, result.location).apply();
        Logger.printInfo(() -> "Saved stickers: " + item.key + (result.success
                ? " saved as it was added to Saved" : " couldn't be saved: " + result.message));
        MediaJobScheduler.said(result.message);
        Utils.showToastShort(result.message);
        return result.message;
    }

    /** Forgets which stickers were saved here, for the tests. */
    static void forgetForTests(Context context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit();
        RUNNING.set(false);
        PENDING.clear();
    }

    private static Saver saver() {
        Saver fake = saverForTests;
        return fake != null ? fake : StickerGallerySaver::saveSticker;
    }

    private static Reader reader() {
        Reader fake = readerForTests;
        if (fake != null) return fake;
        return (cursor, count) -> StickerCreator.unbox(
                StickerCreator.awaitWith(continuationType(), continuation -> readSaved(cursor, count, continuation)),
                value -> Reflect.field(value.getClass(), "stickers") != null);
    }

    // The bridges below are stubs. The Downloads patch writes each body from TikTok's sticker
    // API, and an unpatched build answers with nothing.

    /** StickerApiV2's im/sticker/favorites read, from {@code cursor}, through the app's own getter. */
    static Object readSaved(long cursor, long count, Object continuation) {
        return null;
    }

    /** The Continuation interface that read takes. */
    static Class<?> continuationType() {
        return null;
    }
}
