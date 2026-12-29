/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.translation;

import android.os.SystemClock;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.download.SealedText;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.InputTextPreference;

/**
 * Comment translations from the service the reader picked (#852) instead of TikTok's translator.
 *
 * <p>TikTok still asks its own translator first; what it gets back is swapped for the picked
 * service's translation where TikTok keeps it, so the original stays one tap away exactly as
 * before. On the newer comment path that's the repo's store for one comment's translation
 * ({@link #storedText}), which runs on a background thread and can wait for the answer. On the
 * older batch path it's TikTok's completion on the main thread, which can't, so a batch whose
 * translations aren't here yet is held ({@link #holds}) and run again once they are.
 *
 * <p>Only comments TikTok is translating at that moment are sent, as many in one request as
 * arrive together, and each translation is kept in memory by comment and language. Any failure
 * leaves TikTok's translation in place, and the first one in a session says why in a toast.
 */
public final class ServiceTranslations {
    static final String FAMILY = "comment translation";
    /** How long a translation is waited for, connection included. */
    static final int TIMEOUT_MS = 8_000;
    /** How long comments are collected into one request; rows coming into view ask together. */
    static volatile long gatherMs = 150;
    /** The most comments one request carries. */
    static final int MOST_PER_REQUEST = 40;
    private static final int KEPT_TRANSLATIONS = 600;
    private static final int KEPT_WAITING = 200;
    /** How long a batch TikTok just got back is offered along with the next request. */
    private static final long WAITING_MS = 20_000;
    /** After a failure the same settings aren't tried again for this long. */
    static final long PAUSE_MS = 30_000;
    /** The authenticated data the saved key is sealed with, so it opens as nothing else. */
    static final String KEY_PURPOSE = "comment translation key";

    private static final Object LOCK = new Object();
    /** Translations by comment id and language, the most recently used kept. */
    private static final Map<String, String> translations = new LinkedHashMap<String, String>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > KEPT_TRANSLATIONS;
        }
    };
    /** The request each comment and language is travelling in. */
    private static final Map<String, Flight> inFlight = new HashMap<>();
    /** The request still collecting comments, by language. */
    private static final Map<String, Flight> collecting = new HashMap<>();
    /** Comments of a batch TikTok just translated, by id, waiting to go along with the next request. */
    private static final Map<String, Waiting> waiting = new LinkedHashMap<String, Waiting>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Waiting> eldest) {
            return size() > KEPT_WAITING;
        }
    };
    /** Each held batch runner, and whether it's held now. */
    private static final Map<Object, Boolean> held = new WeakHashMap<>();
    private static final AtomicBoolean told = new AtomicBoolean();
    private static String pausedSettings;
    private static long pausedUntil;
    /** Whether the older path's last translation read on this thread was ours, so its spans go. */
    private static final ThreadLocal<Boolean> lastShownOurs = new ThreadLocal<>();

    static volatile TranslationClient.Transport transport = TranslationClient.HTTP;

    private static final ThreadPoolExecutor WORKERS = new ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS,
            new LinkedBlockingQueue<Runnable>(64), runnable -> {
                Thread thread = new Thread(runnable, "Hushfeed translation");
                thread.setDaemon(true);
                return thread;
            });

    static {
        WORKERS.allowCoreThreadTimeOut(true);
    }

    private ServiceTranslations() {
    }

    // ---------------------------------------------------------------------------------------
    // The newer comment path
    // ---------------------------------------------------------------------------------------

    /**
     * The translation TikTok's comment repo is about to keep for {@code comment}, with
     * {@code tikToks} being its own and {@code target} the language. Called at the top of that
     * store, on the background thread TikTok's translation finished on.
     */
    public static String storedText(Object comment, String tikToks, String target) {
        if (!picked()) return tikToks;
        try {
            HookStatus.bound(FAMILY, "translation service store");
            String[] item = item(comment);
            if (item == null || TranslationService.isBlank(target)) return tikToks;
            String ours = translation(item[0], target);
            if (ours != null) return ours;
            Config config = usableConfig();
            if (config == null) return tikToks;
            Flight flight = join(config, item[0], item[1], target);
            if (Utils.isCurrentlyOnMainThread()) {
                // Never seen on 48.4.2, where the store runs on TikTok's IO threads. The answer
                // still arrives for the next time TikTok asks about this comment.
                Logger.printDebug(() -> "[Morphe ServiceTranslations] store on the main thread, TikTok's text kept");
                return tikToks;
            }
            String answer = flight.await(item[0], TIMEOUT_MS + gatherMs + 1_000);
            return answer != null ? answer : tikToks;
        } catch (Throwable failure) {
            Logger.printException(() -> "Translation service: the stored translation was left as TikTok's", failure);
            return tikToks;
        }
    }

    /**
     * The mention and hashtag spans kept with that translation. TikTok's mark places in its own
     * text, so they go when the text is the picked service's.
     */
    public static List<?> storedExtras(Object comment, String target, List<?> extras) {
        if (!picked()) return extras;
        String[] item = item(comment);
        return item != null && translation(item[0], target) != null ? new ArrayList<>() : extras;
    }

    /**
     * The comments TikTok just got translations for, as the repo starts keeping them. They are
     * stored one after another on one thread, so without this each would be its own request.
     */
    public static void noteBatch(Object pairs) {
        if (!(pairs instanceof List) || !picked()) return;
        try {
            long now = SystemClock.elapsedRealtime();
            synchronized (LOCK) {
                for (Object pair : (List<?>) pairs) {
                    String[] item = item(Reflect.invoke(pair, "getFirst"));
                    if (item != null) waiting.put(item[0], new Waiting(item[1], now));
                }
            }
        } catch (Throwable failure) {
            Logger.printException(() -> "Translation service: a finished batch couldn't be read", failure);
        }
    }

    // ---------------------------------------------------------------------------------------
    // The older batch path
    // ---------------------------------------------------------------------------------------

    /** The comments a batch is about to ask TikTok about, sent to the picked service alongside. */
    public static void prefetch(Object comments) {
        if (!(comments instanceof List) || !picked()) return;
        try {
            String target = olderTarget();
            List<String[]> missing = missing((List<?>) comments, target);
            if (missing.isEmpty()) return;
            Config config = usableConfig();
            if (config == null) return;
            for (String[] item : missing) join(config, item[0], item[1], target);
        } catch (Throwable failure) {
            Logger.printException(() -> "Translation service: a batch couldn't be sent ahead", failure);
        }
    }

    /**
     * Whether TikTok's completion for this batch runner waits. True only when some of its
     * comments have no translation from the picked service yet; the runner then runs again on
     * the main thread once they arrive, fail, or the time allowed is up, whichever is first.
     * The same runner gets the same answer until then, so the comment filter, which reads the
     * batch at the same place, waits with it.
     */
    public static boolean holds(Object runner) {
        if (runner == null || !picked()) return false;
        synchronized (LOCK) {
            Boolean decided = held.get(runner);
            if (decided != null) return decided;
        }
        boolean hold = false;
        try {
            HookStatus.bound(FAMILY, "translation service batch");
            hold = startHolding(runner);
        } catch (Throwable failure) {
            Logger.printException(() -> "Translation service: a finished batch went through as TikTok's", failure);
        }
        synchronized (LOCK) {
            Boolean decided = held.get(runner);
            if (decided != null) return decided;
            held.put(runner, hold);
        }
        return hold;
    }

    private static boolean startHolding(Object runner) {
        Method run = runMethod(runner.getClass());
        Object[] batch = CommentBatchTranslator.completedBatch(runner);
        if (run == null || batch == null) return false;
        String target = olderTarget();
        List<String[]> missing = missing((List<?>) batch[0], target);
        if (missing.isEmpty()) return false;
        Config config = usableConfig();
        if (config == null) return false;
        List<Flight> flights = new ArrayList<>();
        for (String[] item : missing) {
            Flight flight = join(config, item[0], item[1], target);
            if (!flights.contains(flight)) flights.add(flight);
        }
        AtomicBoolean ran = new AtomicBoolean();
        Runnable again = () -> {
            if (!ran.compareAndSet(false, true)) return;
            synchronized (LOCK) {
                held.put(runner, Boolean.FALSE);
            }
            try {
                run.invoke(runner);
            } catch (Throwable failure) {
                Logger.printException(() -> "Translation service: a held batch couldn't finish", failure);
            }
        };
        AtomicInteger left = new AtomicInteger(flights.size());
        for (Flight flight : flights) {
            flight.whenDone(() -> {
                if (left.decrementAndGet() == 0) Utils.runOnMainThread(again);
            });
        }
        // However a request ends, the batch isn't held past the time allowed.
        Utils.runOnMainThreadDelayed(again, TIMEOUT_MS + gatherMs + 1_500);
        return true;
    }

    /** The translation the older path reads for one result, with its spans following it. */
    public static String shownText(Object result, String tikToks) {
        String ours = picked() ? ours(result) : null;
        lastShownOurs.set(ours != null);
        return ours != null ? ours : tikToks;
    }

    /** The spans read right after that translation: gone when it was ours. */
    public static List<?> shownExtras(List<?> extras) {
        Boolean ours = lastShownOurs.get();
        lastShownOurs.remove();
        return Boolean.TRUE.equals(ours) ? new ArrayList<>() : extras;
    }

    /** What the older path shows for one result, for the comment filter to judge. */
    public static String textShownFor(Object result, String tikToks) {
        String ours = picked() ? ours(result) : null;
        return ours != null ? ours : tikToks;
    }

    private static String ours(Object result) {
        Object id = Reflect.readField(result, "contentId");
        return id == null ? null : translation(id.toString(), olderTarget());
    }

    /** The language the older path's batches go out in: the one TikTok was last told. */
    static String olderTarget() {
        String target = TranslateInto.lastTarget();
        if (!TranslationService.isBlank(target)) return target;
        String chosen = TranslateInto.code(Settings.TRANSLATE_INTO.get());
        return chosen != null ? chosen : Locale.getDefault().getLanguage();
    }

    private static Method runMethod(Class<?> type) {
        try {
            Method run = type.getMethod("run");
            return run.getReturnType() == void.class && !Modifier.isStatic(run.getModifiers()) ? run : null;
        } catch (NoSuchMethodException none) {
            return null;
        }
    }

    // ---------------------------------------------------------------------------------------
    // Requests
    // ---------------------------------------------------------------------------------------

    /** One request to the service: the comments it carries and, once it ends, what came back. */
    static final class Flight {
        final Config config;
        final String target;
        final Map<String, String> texts = new LinkedHashMap<>();
        final CountDownLatch done = new CountDownLatch(1);
        final List<Runnable> listeners = new ArrayList<>();
        volatile Map<String, String> answers = Collections.emptyMap();
        boolean sealed;

        Flight(Config config, String target) {
            this.config = config;
            this.target = target;
        }

        String await(String cid, long millis) {
            try {
                if (!done.await(millis, TimeUnit.MILLISECONDS)) return null;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return null;
            }
            return answers.get(cid);
        }

        void whenDone(Runnable listener) {
            synchronized (LOCK) {
                if (done.getCount() > 0) {
                    listeners.add(listener);
                    return;
                }
            }
            listener.run();
        }
    }

    /** A comment of a finished batch and when it was noted. */
    private static final class Waiting {
        final String text;
        final long at;

        Waiting(String text, long at) {
            this.text = text;
            this.at = at;
        }
    }

    /**
     * The request {@code cid} travels in: the one it's already in, or the one collecting for
     * {@code target}, or a new one. Comments of the batch TikTok just finished go along.
     */
    static Flight join(Config config, String cid, String text, String target) {
        Flight started = null;
        Flight flight;
        synchronized (LOCK) {
            flight = inFlight.get(key(cid, target));
            if (flight != null) return flight;
            flight = collecting.get(target);
            if (flight == null || flight.sealed || flight.texts.size() >= MOST_PER_REQUEST
                    || !flight.config.equals(config)) {
                flight = new Flight(config, target);
                collecting.put(target, flight);
                started = flight;
            }
            add(flight, cid, text);
            long now = SystemClock.elapsedRealtime();
            Iterator<Map.Entry<String, Waiting>> next = waiting.entrySet().iterator();
            while (next.hasNext() && flight.texts.size() < MOST_PER_REQUEST) {
                Map.Entry<String, Waiting> entry = next.next();
                if (now - entry.getValue().at > WAITING_MS) {
                    next.remove();
                    continue;
                }
                String other = key(entry.getKey(), target);
                if (translations.containsKey(other) || inFlight.containsKey(other)) continue;
                add(flight, entry.getKey(), entry.getValue().text);
                next.remove();
            }
            waiting.remove(cid);
        }
        if (started != null) send(started);
        return flight;
    }

    private static void add(Flight flight, String cid, String text) {
        flight.texts.put(cid, text);
        inFlight.put(key(cid, flight.target), flight);
    }

    private static void send(Flight flight) {
        try {
            WORKERS.execute(() -> {
                long gather = gatherMs;
                if (gather > 0) SystemClock.sleep(gather);
                synchronized (LOCK) {
                    flight.sealed = true;
                    if (collecting.get(flight.target) == flight) collecting.remove(flight.target);
                }
                ask(flight);
            });
        } catch (RejectedExecutionException full) {
            synchronized (LOCK) {
                flight.sealed = true;
                if (collecting.get(flight.target) == flight) collecting.remove(flight.target);
            }
            finish(flight, null, TranslationService.Reason.NO_ANSWER, 0);
        }
    }

    /** Sends one request and keeps what comes back. */
    static void ask(Flight flight) {
        List<String> cids;
        List<String> texts;
        synchronized (LOCK) {
            cids = new ArrayList<>(flight.texts.keySet());
            texts = new ArrayList<>(flight.texts.values());
        }
        Config config = flight.config;
        long started = SystemClock.elapsedRealtime();
        try {
            TranslationService.Request request = TranslationService.request(config.service, config.key,
                    config.baseUrl, config.model, texts, flight.target);
            TranslationClient.Reply reply = transport.post(request, TIMEOUT_MS);
            List<String> answers = TranslationService.answers(config.service, reply.status, reply.body, texts.size());
            Map<String, String> byId = new HashMap<>();
            for (int i = 0; i < cids.size(); i++) byId.put(cids.get(i), answers.get(i));
            finish(flight, byId, null, 0);
        } catch (TranslationService.Failure failure) {
            finish(flight, null, failure.reason, failure.status);
        } catch (IOException unreachable) {
            finish(flight, null, TranslationService.Reason.NO_ANSWER, 0);
        } catch (RuntimeException failure) {
            Logger.printException(() -> "Translation service: a request failed", failure);
            finish(flight, null, TranslationService.Reason.UNREADABLE, 0);
        }
        if (BaseSettings.DEBUG.get()) {
            long took = SystemClock.elapsedRealtime() - started;
            Map<String, String> answers = flight.answers;
            Logger.printDebug(() -> "[Morphe ServiceTranslations] " + config.service + " comments=" + cids.size()
                    + " translated=" + answers.size() + " ms=" + took);
        }
    }

    private static void finish(Flight flight, Map<String, String> answers,
            TranslationService.Reason failure, int status) {
        // Said before anyone waiting is let go, so the toast is up by the time TikTok's text shows.
        if (failure != null) tell(failure, status);
        List<Runnable> listeners;
        synchronized (LOCK) {
            for (String cid : flight.texts.keySet()) {
                String key = key(cid, flight.target);
                if (inFlight.get(key) == flight) inFlight.remove(key);
                String answer = answers == null ? null : answers.get(cid);
                if (answer != null) translations.put(key, answer);
            }
            if (failure != null) {
                pausedSettings = flight.config.signature();
                pausedUntil = SystemClock.elapsedRealtime() + PAUSE_MS;
            }
            if (answers != null) flight.answers = Collections.unmodifiableMap(answers);
            flight.done.countDown();
            listeners = new ArrayList<>(flight.listeners);
            flight.listeners.clear();
        }
        for (Runnable listener : listeners) listener.run();
    }

    static String translation(String cid, String target) {
        synchronized (LOCK) {
            return translations.get(key(cid, target));
        }
    }

    private static String key(String cid, String target) {
        return cid + '|' + target;
    }

    /** The id and text of each comment in {@code comments} the picked service hasn't translated. */
    private static List<String[]> missing(List<?> comments, String target) {
        List<String[]> missing = new ArrayList<>();
        for (Object comment : comments) {
            String[] item = item(comment);
            if (item != null && translation(item[0], target) == null) missing.add(item);
        }
        return missing;
    }

    /** A comment's id and text, or null for anything without both. */
    private static String[] item(Object comment) {
        if (comment == null) return null;
        String cid = Reflect.string(comment, "getCid", "cid");
        String text = Reflect.string(comment, "getText", "text");
        return cid == null || text == null ? null : new String[] {cid, text};
    }

    // ---------------------------------------------------------------------------------------
    // Settings
    // ---------------------------------------------------------------------------------------

    /** The picked service and what it's asked with. Equal when every part is. */
    static final class Config {
        final String service;
        final String key;
        final String baseUrl;
        final String model;

        Config(String service, String key, String baseUrl, String model) {
            this.service = service;
            this.key = key == null ? "" : key;
            this.baseUrl = baseUrl == null ? "" : baseUrl.trim();
            this.model = model == null ? "" : model.trim();
        }

        /** Tells settings apart without holding the key itself. */
        String signature() {
            return service + '\n' + baseUrl + '\n' + model + '\n' + key.hashCode() + ':' + key.length();
        }

        @Override public boolean equals(Object other) {
            return other instanceof Config && ((Config) other).signature().equals(signature());
        }

        @Override public int hashCode() {
            return signature().hashCode();
        }

        @Override public String toString() {
            return service;
        }
    }

    /**
     * Whether a service other than TikTok's is picked, in a build whose hooks can use it: a
     * restored choice in a build without them leaves every translation to TikTok. Cheap, since
     * every translation asks it.
     */
    static boolean picked() {
        return SettingsStatus.translationServiceEnabled && !TranslationService.TIKTOK.equals(
                TranslationService.named(Settings.COMMENT_TRANSLATION_SERVICE.get()));
    }

    /**
     * The picked service when it can be asked now: set up, and not paused after a failure with
     * these same settings. Says why once when it isn't set up.
     */
    static Config usableConfig() {
        String service = TranslationService.named(Settings.COMMENT_TRANSLATION_SERVICE.get());
        if (TranslationService.TIKTOK.equals(service)) return null;
        Config config = new Config(service, key(), Settings.COMMENT_TRANSLATION_BASE_URL.get(),
                Settings.COMMENT_TRANSLATION_MODEL.get());
        TranslationService.Reason problem = TranslationService.problem(config.service, config.key,
                config.baseUrl, config.model);
        if (problem != null) {
            tell(problem, 0);
            return null;
        }
        synchronized (LOCK) {
            if (config.signature().equals(pausedSettings) && SystemClock.elapsedRealtime() < pausedUntil) return null;
        }
        return config;
    }

    /** The first failure of a session, said once. */
    static void tell(TranslationService.Reason reason, int status) {
        if (!told.compareAndSet(false, true)) return;
        switch (reason) {
            case NO_KEY:
                Utils.showToastShort(L10n.t("No API key set. Using TikTok."));
                break;
            case NOT_SET_UP:
                Utils.showToastShort(L10n.t("Check the base URL and model. Using TikTok."));
                break;
            case REFUSED:
                Utils.showToastShort(L10n.f("Translator error %1$s. Using TikTok.", String.valueOf(status)));
                break;
            case UNREADABLE:
                Utils.showToastShort(L10n.t("Unreadable translation. Using TikTok."));
                break;
            default:
                Utils.showToastShort(L10n.t("Translator didn't answer. Using TikTok."));
                break;
        }
    }

    /** Seals and opens the saved key. The phone's keystore key; tests put a stand-in in. */
    interface Sealer {
        String seal(String plain) throws IOException;

        String unseal(String stored) throws IOException;
    }

    private static final Sealer KEYSTORE = new Sealer() {
        @Override public String seal(String plain) throws IOException {
            return SealedText.seal(KEY_PURPOSE, plain);
        }

        @Override public String unseal(String stored) throws IOException {
            return SealedText.unseal(KEY_PURPOSE, stored);
        }
    };

    static volatile Sealer sealer = KEYSTORE;

    private static final Object KEY_LOCK = new Object();
    /** The stored value last opened and what it held, so each request doesn't open it again. */
    private static String[] opened;

    /**
     * The saved key as it was typed. The row saves it sealed with the phone's keystore key, the
     * way the proxy password is kept, so TikTok's preferences file never holds the text. One
     * saved plain is sealed in place on its first read in the main process; one that can't be
     * opened, after a restore onto another phone say, reads as no key.
     */
    static String key() {
        String stored = Settings.COMMENT_TRANSLATION_KEY.get();
        if (stored == null || stored.isEmpty()) return "";
        synchronized (KEY_LOCK) {
            String[] last = opened;
            if (last != null && last[0].equals(stored)) return last[1];
            String plain;
            String kept = stored;
            if (SealedText.isSealed(stored)) {
                try {
                    plain = sealer.unseal(stored);
                } catch (IOException failure) {
                    Logger.printInfo(() -> "Translation service: the saved key can't be opened on this phone", failure);
                    return "";
                }
            } else {
                plain = stored;
                if (Utils.isMainProcess()) {
                    try {
                        String sealed = sealer.seal(plain);
                        if (Settings.COMMENT_TRANSLATION_KEY.save(sealed)) kept = sealed;
                    } catch (IOException failure) {
                        Logger.printInfo(() -> "Translation service: the saved key stays as it was, the keystore wouldn't seal it", failure);
                    }
                }
            }
            opened = new String[] {kept, plain};
            return plain;
        }
    }

    /** The key row's sealing: what's typed is saved sealed, and the editor shows the text. */
    public static InputTextPreference.Sealing keySealing() {
        return new InputTextPreference.Sealing() {
            @Override public String seal(String typed) throws IOException {
                return sealer.seal(typed == null ? "" : typed.trim());
            }

            @Override public String reveal(String saved) {
                if (!SealedText.isSealed(saved)) return saved;
                try {
                    return sealer.unseal(saved);
                } catch (IOException failure) {
                    Logger.printInfo(() -> "Translation service: the saved key can't be opened for the editor", failure);
                    return "";
                }
            }
        };
    }

    /** Forgets every translation, request and pause, for a test that starts clean. */
    static void forgetForTests() {
        synchronized (LOCK) {
            translations.clear();
            inFlight.clear();
            collecting.clear();
            waiting.clear();
            held.clear();
            pausedSettings = null;
            pausedUntil = 0;
        }
        synchronized (KEY_LOCK) {
            opened = null;
        }
        told.set(false);
        lastShownOurs.remove();
    }
}
