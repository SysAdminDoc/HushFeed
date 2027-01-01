/*
 * Forked from MorpheApp/morphe-patches (GPL-3.0), by way of
 * icysymmetra/tiktok-patches-for-morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * Imported carrying no notice of its own. Morphe hard forked ReVanced, so parts of
 * this file may originate there.
 */
package app.morphe.extension.shared.settings.preference;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.app.ApplicationStartInfo;
import android.content.ContentValues;
import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.AtomicFile;
import android.database.Cursor;

import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.DiagnosticEvent;
import app.morphe.extension.shared.diagnostics.DiagnosticRedactor;
import app.morphe.extension.shared.diagnostics.ExitTraces;
import app.morphe.extension.shared.diagnostics.BuildDetails;
import app.morphe.extension.shared.diagnostics.OtherBundles;
import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.shared.settings.HushfeedPause;

/** Bounded structured event storage and latest sanitized crash storage. */
public final class LogBufferManager {
    /**
     * What clearing says, so a bundle with a translation table can set its own. Null means the
     * English below, which is what a bundle carrying no table gets.
     */
    public static CharSequence clearedMessage;
    public static CharSequence nothingToClearMessage;
    public static CharSequence restoredMessage;
    public static CharSequence nothingToRestoreMessage;
    public static CharSequence restoreFailedMessage;

    /**
     * The other sentences the export path says. Each is null until a bundle with a translation
     * table sets it, and then the English below is what a bundle with no table gets. The
     * saved-file sentence carries the path as %1$s.
     */
    public static CharSequence nothingToExportMessage;
    public static CharSequence copiedMessage;
    public static CharSequence exportFailedMessage;
    public static CharSequence noContextMessage;
    public static CharSequence alreadySavingMessage;
    public static CharSequence savedToMessage;
    public static CharSequence couldNotStartMessage;

    private static String say(CharSequence set, String fallback) {
        return set == null ? fallback : set.toString();
    }

    private static final int BUFFER_MAX_CHARS = 250_000;
    private static final int BUFFER_MAX_SIZE = 10_000;
    private static final int CLIPBOARD_MAX_CHARS = 60_000;
    private static final int CRASH_MAX_BYTES = 64_000;
    /** Characters of exit traces in one report: one full trace and most of a second. */
    static final int EXIT_TRACE_MAX_CHARS = 12_000;
    /** The line that ends the traces when they reach {@link #EXIT_TRACE_MAX_CHARS}. */
    private static final String TRACE_CUT = "\n  trace: cut here, the section is at its size cap";
    private static final String CRASH_FILE = "morphe_java_crash_report_v1.txt";
    private static final String NPTH_CRASH_FILE = "morphe_npth_crash_report_v1.txt";

    private static final Deque<DiagnosticEvent> logBuffer = new ConcurrentLinkedDeque<>();
    private static final AtomicInteger logBufferCharSize = new AtomicInteger();
    private static final Object CRASH_FILE_LOCK = new Object();
    private static final Object CLEAR_UNDO_LOCK = new Object();
    /**
     * How many events {@link #logBuffer} holds, kept under {@link #CLEAR_UNDO_LOCK} beside every
     * add and remove. The deque's own size() walks all of it, up to ten thousand nodes on every
     * logged line once the buffer is full.
     */
    private static int logBufferCount;
    private static final AtomicBoolean FILE_EXPORT_RUNNING = new AtomicBoolean();
    /** One quick copy at a time: a second tap while one builds would race it to the clipboard. */
    private static final AtomicBoolean COPY_RUNNING = new AtomicBoolean();
    private static ClearSnapshot lastClear;

    /** Everything the clear row removes, kept in memory until its next tap. */
    private static final class ClearSnapshot {
        final List<DiagnosticEvent> events;
        final app.morphe.extension.shared.diagnostics.HookStatus.Snapshot hooks;
        final app.morphe.extension.shared.diagnostics.FeedFilterCounters.Snapshot feedFilter;
        final String javaCrash;
        final String nativeCrash;
        final List<String> layout;

        ClearSnapshot(
                List<DiagnosticEvent> events,
                app.morphe.extension.shared.diagnostics.HookStatus.Snapshot hooks,
                app.morphe.extension.shared.diagnostics.FeedFilterCounters.Snapshot feedFilter,
                String javaCrash,
                String nativeCrash,
                List<String> layout
        ) {
            this.events = events;
            this.hooks = hooks;
            this.feedFilter = feedFilter;
            this.javaCrash = javaCrash;
            this.nativeCrash = nativeCrash;
            this.layout = layout;
        }

        boolean isEmpty() {
            return events.isEmpty() && hooks.isEmpty() && feedFilter.isEmpty()
                    && javaCrash.isEmpty() && nativeCrash.isEmpty() && layout.isEmpty();
        }
    }

    public enum UndoResult {
        RESTORED,
        NOTHING_TO_RESTORE,
        FAILED
    }

    private LogBufferManager() {
    }

    public static void appendToLogBuffer(String message) {
        appendEvent(app.morphe.extension.shared.diagnostics.DiagnosticCategory.OTHER,
                "Legacy", "INFO", message);
    }

    public static void appendEvent(
            app.morphe.extension.shared.diagnostics.DiagnosticCategory category,
            String source,
            String level,
            String message
    ) {
        appendRedactedEvent(category, DiagnosticRedactor.redactName(source),
                DiagnosticRedactor.redactName(level), DiagnosticRedactor.redact(message));
    }

    /** {@link #appendEvent} for a caller that has already redacted {@code source} and {@code message}. */
    public static void appendRedactedEvent(
            app.morphe.extension.shared.diagnostics.DiagnosticCategory category,
            String source,
            String level,
            String message
    ) {
        DiagnosticEvent event = new DiagnosticEvent(
                category,
                System.currentTimeMillis(),
                DiagnosticRedactor.redactName(Thread.currentThread().getName()),
                source,
                level,
                message
        );
        int eventSize = event.format().length();
        synchronized (CLEAR_UNDO_LOCK) {
            logBuffer.addLast(event);
            logBufferCount++;
            int newSize = logBufferCharSize.addAndGet(eventSize);

            while (newSize > BUFFER_MAX_CHARS || logBufferCount > BUFFER_MAX_SIZE) {
                DiagnosticEvent removed = logBuffer.pollFirst();
                if (removed == null) return;
                logBufferCount--;
                newSize = logBufferCharSize.addAndGet(-removed.format().length());
            }
        }
    }

    public static void exportToClipboard() {
        // Built on a thread of its own: the report reads the saved crashes and the traces
        // Android kept with the last exits, a few MB each, and the tap shouldn't wait for that.
        // The copy itself goes back to the main thread. A tap while a copy is still being built
        // is dropped; the first one's toast follows.
        if (!COPY_RUNNING.compareAndSet(false, true)) return;
        boolean started = Utils.runOnOwnThread("morphe-diagnostic-copy", () -> {
            try {
                String built = buildExportText(CLIPBOARD_MAX_CHARS);
                if (built.isEmpty()) {
                    Utils.showToastShort(say(nothingToExportMessage, "No matching diagnostics found."));
                    return;
                }
                // Only when the sections around the events are over the limit on their own.
                if (built.length() > CLIPBOARD_MAX_CHARS) {
                    String head = "MORPHE DIAGNOSTIC REPORT\n"
                            + "clipboard_note: older content omitted; use Save full report for everything\n\n";
                    // The head counts toward the limit too.
                    built = head + built.substring(built.length() - (CLIPBOARD_MAX_CHARS - head.length()));
                }
                String exportText = built;
                Utils.runOnMainThread(() -> {
                    try {
                        Utils.setClipboard(exportText);
                        Utils.showToastShort(say(copiedMessage, "Diagnostic report copied to the clipboard."));
                    } catch (Throwable ex) {
                        copyFailed(ex);
                    }
                });
            } catch (Throwable ex) {
                // An OutOfMemoryError while the report is built ends here too, with a toast
                // instead of a silent thread death.
                copyFailed(ex);
            } finally {
                // Built copies land on the main thread in the order they were built.
                COPY_RUNNING.set(false);
            }
        });
        if (!started) {
            COPY_RUNNING.set(false);
            Utils.showToastLong(say(couldNotStartMessage, "Couldn't start the report export. Try again shortly."));
        }
    }

    private static void copyFailed(Throwable ex) {
        // The exception's own text stays in the log. It can carry a path or a signed URL,
        // and a reader on a phone cannot act on it from a toast.
        Utils.showToastLong(say(exportFailedMessage, "The diagnostic report couldn't be saved. Try again."));
        Logger.printException(() -> "Failed to export diagnostics", ex);
    }

    public static void exportToFile() {
        exportToFile(false);
    }

    public static void exportBuildDetailsToFile() {
        exportToFile(true);
    }

    private static void exportToFile(boolean buildDetailsOnly) {
        Context context = Utils.getContext();
        if (context == null) {
            Utils.showToastLong(say(noContextMessage, "The diagnostic report couldn't be saved yet. Try again in a moment."));
            return;
        }
        Context application = context.getApplicationContext();
        final Context app = application == null ? context : application;
        if (!FILE_EXPORT_RUNNING.compareAndSet(false, true)) {
            Utils.showToastShort(say(alreadySavingMessage, "A diagnostic report is already being saved."));
            return;
        }
        // A thread of its own: a MediaStore write that stalls would otherwise hold one of the few
        // shared background threads for as long as it stalls.
        boolean started = Utils.runOnOwnThread("morphe-diagnostic-export", () -> {
            try {
                String exportText = buildDetailsOnly ? BuildDetails.report() : buildExportText();
                if (exportText.isEmpty()) {
                    Utils.showToastShort(say(nothingToExportMessage, "No matching diagnostics found."));
                } else {
                    String saved = writeToFile(app, exportText);
                    Utils.showToastLong(String.format(say(savedToMessage, "Full report saved to %1$s"), saved));
                }
            } catch (Exception ex) {
                Utils.showToastLong(say(exportFailedMessage, "The diagnostic report couldn't be saved. Try again."));
                Logger.printException(() -> "Failed to save diagnostics", ex);
            } finally {
                FILE_EXPORT_RUNNING.set(false);
            }
        });
        if (!started) {
            FILE_EXPORT_RUNNING.set(false);
            Utils.showToastLong(say(couldNotStartMessage, "Couldn't start the report export. Try again shortly."));
        }
    }

    /** Where {@link #saveThen} hands the file it wrote, on the main thread. */
    public interface ReportSaved {
        /** @param savedTo the folder and name {@link #writeToFile} gave, or null when there's no file. */
        void done(String savedTo);
    }

    /** The longest {@link #saveThen} keeps its caller waiting for a slow save. */
    private static final long SAVE_WAIT_MS = 4_000;

    /**
     * Saves the full report for a caller with something to do afterwards, and always answers it:
     * with null when nothing was worth saving, when the save failed, when another one is running
     * or when this one takes longer than {@link #SAVE_WAIT_MS}. It says nothing itself unless the
     * file lands after that answer, which the caller can no longer pass on.
     */
    public static void saveThen(ReportSaved caller) {
        Context context = Utils.getContext();
        if (context == null || !FILE_EXPORT_RUNNING.compareAndSet(false, true)) {
            caller.done(null);
            return;
        }
        Context application = context.getApplicationContext();
        final Context app = application == null ? context : application;
        AtomicBoolean answered = new AtomicBoolean();
        boolean started = Utils.runOnOwnThread("morphe-diagnostic-export", () -> {
            String saved = null;
            try {
                String exportText = buildExportText();
                if (!exportText.isEmpty()) saved = writeToFile(app, exportText);
            } catch (Exception ex) {
                Logger.printException(() -> "Failed to save diagnostics", ex);
            } finally {
                FILE_EXPORT_RUNNING.set(false);
                String savedTo = saved;
                Utils.runOnMainThread(() -> {
                    if (answered.compareAndSet(false, true)) {
                        caller.done(savedTo);
                    } else if (savedTo != null) {
                        Utils.showToastLong(String.format(say(savedToMessage, "Full report saved to %1$s"), savedTo));
                    }
                });
            }
        });
        if (!started) {
            FILE_EXPORT_RUNNING.set(false);
            caller.done(null);
            return;
        }
        Utils.runOnMainThreadDelayed(() -> {
            if (answered.compareAndSet(false, true)) caller.done(null);
        }, SAVE_WAIT_MS);
    }

    static String writeToFile(Context context, String exportText) throws Exception {
        if (context == null) throw new IOException("Application context unavailable");
        String fileName = "morphe-diagnostics-" + fileTimestamp() + "-"
                + Long.toHexString(System.nanoTime()) + ".txt";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentResolver resolver = context.getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/Morphe");
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri pendingUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (pendingUri == null) throw new IOException("Could not create report file");
            try {
                try (OutputStream output = resolver.openOutputStream(pendingUri, "w")) {
                    writeText(output, exportText);
                }
                String savedName = providerDisplayName(resolver, pendingUri);
                values.clear();
                values.put(MediaStore.MediaColumns.IS_PENDING, 0);
                if (resolver.update(pendingUri, values, null, null) != 1) {
                    throw new IOException("Could not publish report file");
                }
                return Environment.DIRECTORY_DOWNLOADS + "/Morphe/" + savedName;
            } catch (Exception error) {
                deleteIncomplete(resolver, pendingUri, error);
                throw error;
            }
        }

        File directory = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS);
        if (directory == null) throw new IOException("Documents directory unavailable");
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("Could not create Documents directory");
        }
        File file = File.createTempFile("morphe-diagnostics-", ".txt", directory);
        try {
            try (FileOutputStream output = new FileOutputStream(file)) {
                writeText(output, exportText);
            }
            return file.getAbsolutePath();
        } catch (Exception error) {
            if (file.exists() && !file.delete()) {
                error.addSuppressed(new IOException("Could not remove incomplete report"));
            }
            throw error;
        }
    }

    private static String providerDisplayName(ContentResolver resolver, Uri uri) throws IOException {
        try (Cursor cursor = resolver.query(uri,
                new String[]{MediaStore.MediaColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor == null || !cursor.moveToFirst()) throw new IOException("Could not read saved report name");
            int column = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME);
            if (column < 0) throw new IOException("Saved report name is unavailable");
            String name = cursor.getString(column);
            if (name == null || name.isEmpty()) throw new IOException("Saved report name is empty");
            return name;
        }
    }

    private static void deleteIncomplete(ContentResolver resolver, Uri uri, Exception failure) {
        try {
            if (resolver.delete(uri, null, null) != 1) {
                failure.addSuppressed(new IOException("Could not remove incomplete report"));
            }
        } catch (RuntimeException cleanup) {
            failure.addSuppressed(cleanup);
        }
    }

    private static void writeText(OutputStream output, String report) throws IOException {
        if (output == null) throw new IOException("Could not open report file");
        try (OutputStreamWriter writer = new OutputStreamWriter(output, StandardCharsets.UTF_8)) {
            writer.write(report);
        }
    }

    /**
     * A section of the exported report supplied from outside this library.
     *
     * <p>The Feature Gate Lab lives in the TikTok extension, and this library cannot name it,
     * so the extension registers what it wants said. A section with no lines is left out.
     */
    public interface ReportSection {
        /** The bracketed heading, without the brackets. */
        String title();

        /** One line per fact, or an empty list to say nothing. */
        List<String> lines();
    }

    /**
     * A section that counts TikTok's servers by name. Its lines keep a server's bare name through
     * {@link app.morphe.extension.shared.diagnostics.DiagnosticRedactor#redactKeepingServerNames},
     * which is the fact it is there to give, and lose everything else the redactor takes out.
     */
    public interface ServerNamingSection extends ReportSection {
    }

    private static final List<ReportSection> REPORT_SECTIONS = new CopyOnWriteArrayList<>();

    /** Adds a section after Hook status; a section registered twice is kept once. */
    public static void registerReportSection(ReportSection section) {
        if (section == null || REPORT_SECTIONS.contains(section)) return;
        REPORT_SECTIONS.add(section);
    }

    static void clearReportSectionsForTests() {
        REPORT_SECTIONS.clear();
    }

    /** Whether the reader's choice in "Included diagnostics" puts this category in a report. */
    static boolean includes(app.morphe.extension.shared.diagnostics.DiagnosticCategory category) {
        Set<String> selected = LogExportFilterPreference.parse(BaseSettings.DEBUG_LOG_FILTERS.get());
        return selected.isEmpty() || selected.contains("all") || selected.contains(category.value);
    }

    public static String buildExportText() {
        return buildExportText(Integer.MAX_VALUE);
    }

    /**
     * The report, with the oldest selected events dropped when it would run past {@code limit}.
     * The events are the one section that grows without bound, so every other section stays whole.
     */
    static String buildExportText(int limit) {
        Set<String> selected = LogExportFilterPreference.parse(BaseSettings.DEBUG_LOG_FILTERS.get());
        boolean includeAll = selected.isEmpty() || selected.contains("all");
        String crash = DiagnosticRedactor.redact(readCrashReport(Utils.getContext()));
        String npthCrash = DiagnosticRedactor.redact(readNpthCrashReport(Utils.getContext()));

        List<DiagnosticEvent> snapshot = new ArrayList<>(logBuffer);
        StringBuilder events = new StringBuilder();
        // Where each event begins. An exception event carries its stack trace on the lines
        // below it, so a line break is not always the start of the next event.
        List<Integer> eventStarts = new ArrayList<>();
        for (DiagnosticEvent event : snapshot) {
            if (!includeAll && !selected.contains(event.category.value)) continue;
            if (events.length() > 0) events.append('\n');
            eventStarts.add(events.length());
            events.append(DiagnosticRedactor.redact(event.format()));
        }

        // Hook misses are buffered under PATCH_ERRORS, so the table follows the same choice
        // the reader made in "Included diagnostics" rather than printing regardless. It goes
        // through the redactor for the same reason every other section does: the next name put
        // in it may not be a literal.
        // Paused, every family below that reads a setting is bound but takes TikTok's own path,
        // and a reader of the table has to be told so or it reads as a healthy build that does
        // nothing. A family that reads no setting keeps working and is left unmarked.
        boolean paused = HushfeedPause.isPaused();
        StringBuilder hooks = new StringBuilder();
        if (includeAll || selected.contains(
                app.morphe.extension.shared.diagnostics.DiagnosticCategory.PATCH_ERRORS.value)) {
            for (String line : app.morphe.extension.shared.diagnostics.HookStatus.report(
                    paused ? " (paused)" : null)) {
                if (hooks.length() > 0) hooks.append('\n');
                hooks.append(DiagnosticRedactor.redact(line));
            }
        }

        // A family exists from the first layout pass, so an all-bound table must not make a
        // report non-empty: "No matching Morphe diagnostics found" would never be said again.
        // A table with a miss in it is different. Those events are the oldest in the buffer and
        // are the first evicted, so on a badly broken build the table is exactly what would be
        // dropped, and it is the thing the report exists to carry.
        // A recorded screen layout is something the reader asked for by name, so it makes a
        // report worth sending on its own and ignores "Included diagnostics".
        List<String> layout = app.morphe.extension.shared.diagnostics.ScreenLayout.lines();
        boolean worthReporting = paused || !crash.isEmpty() || !npthCrash.isEmpty() || events.length() > 0
                || !layout.isEmpty()
                || (hooks.length() > 0
                        && app.morphe.extension.shared.diagnostics.HookStatus.anyMissing());
        if (!worthReporting) return "";

        StringBuilder report = new StringBuilder();
        report.append("MORPHE DIAGNOSTIC REPORT\n")
                .append("schema: 1\n")
                .append("generated_utc: ").append(utcNow()).append('\n')
                .append("tiktok: ").append(Utils.getContext().getPackageName())
                .append(' ').append(Utils.getAppVersionName()).append('\n')
                .append("morphe: ").append(Utils.getPatchesReleaseVersion()).append('\n');
        if (paused) {
            report.append("hushfeed: paused (")
                    .append(HushfeedPause.reason().name().toLowerCase(java.util.Locale.ROOT))
                    .append("), every hook a setting controls takes TikTok's own path\n");
        }

        if (!crash.isEmpty()) {
            report.append("\n[LATEST JAVA CRASH]\n").append(crash);
        }
        if (!npthCrash.isEmpty()) {
            report.append("\n[LATEST TIKTOK CRASH SIGNAL]\n").append(npthCrash);
        }
        if (hooks.length() > 0) {
            report.append("\n[HOOK STATUS]\n").append(hooks).append('\n');
        }
        // The same choice as Hook status: what the bundle has been told to do is a fact about
        // the patches, and it is what a report from a phone with an override that changed
        // nothing has been missing. Not part of worthReporting, for the reason above.
        if (includeAll || selected.contains(
                app.morphe.extension.shared.diagnostics.DiagnosticCategory.PATCH_ERRORS.value)) {
            for (ReportSection section : REPORT_SECTIONS) {
                List<String> lines;
                try {
                    lines = section.lines();
                } catch (Throwable failure) {
                    lines = Collections.singletonList("could not be read: " + failure);
                }
                if (lines == null || lines.isEmpty()) continue;
                report.append("\n[").append(section.title()).append("]\n");
                boolean namesServers = section instanceof ServerNamingSection;
                for (String line : lines) {
                    report.append(namesServers ? DiagnosticRedactor.redactKeepingServerNames(line)
                            : DiagnosticRedactor.redact(line)).append('\n');
                }
            }
        }
        // Outside worthReporting for the same reason as the last exit below: a counter that has
        // only ever counted is not a finding, and a report made non-empty by one would mean
        // nobody is ever told there is nothing to send.
        String feedFilter = feedFilterLines(includeAll, selected);
        if (!feedFilter.isEmpty()) {
            report.append("\n[FEED FILTER]\n").append(feedFilter).append('\n');
        }
        // Deliberately not part of worthReporting above. Every process has a last exit, most of
        // them ordinary, so counting it would mean no report was ever empty and "No matching
        // Morphe diagnostics found" would never be said again.
        String lastExits = lastExitLines(includeAll, selected);
        if (!lastExits.isEmpty()) {
            report.append("\n[LAST EXITS]\n").append(lastExits).append('\n');
        }
        String lastStarts = lastStartLines(includeAll, selected);
        if (!lastStarts.isEmpty()) {
            report.append("\n[LAST STARTS]\n").append(lastStarts).append('\n');
        }
        int sectionStart = -1;
        int eventsStart = -1;
        if (events.length() > 0) {
            sectionStart = report.length();
            report.append("\n\n[SELECTED EVENTS]\n")
                    .append("category | timestamp | thread | source | level | message\n");
            eventsStart = report.length();
            report.append(events);
        }
        // The same filter as the hook table, and out of worthReporting for the same reason as the
        // last exits: "none" is the answer on almost every phone, and it is still the answer a
        // reader needs. After the events, so that when the sections around them are too long for
        // the quick copy on their own, its tail cut still keeps this one.
        if (includeAll || selected.contains(
                app.morphe.extension.shared.diagnostics.DiagnosticCategory.PATCH_ERRORS.value)) {
            report.append("\n[").append(OtherBundles.TITLE).append("]\n");
            for (String line : OtherBundles.lines(crash)) {
                report.append(DiagnosticRedactor.redact(line)).append('\n');
            }
        }
        // Immutable facts ride along only after the existing no-matching decision.
        report.append("\n[BUILD DETAILS]\n").append(BuildDetails.section(Utils.getBuildMetadata()));
        // Last, because the quick copy keeps the end of a long report: the layout is bounded
        // below the clipboard limit, so a copied report always carries all of it.
        if (!layout.isEmpty()) {
            report.append("\n\n[SCREEN LAYOUT]\n");
            for (String line : layout) {
                report.append(DiagnosticRedactor.redact(line)).append('\n');
            }
        }
        if (report.length() > limit && eventsStart >= 0) {
            String note = "clipboard_note: older events omitted; use Save full report for everything\n";
            int over = report.length() - limit + note.length();
            // Whole events only, so the oldest event kept is never cut in half.
            int from = -1;
            for (int start : eventStarts) {
                if (start >= over) {
                    from = start;
                    break;
                }
            }
            if (from >= 0) {
                report.replace(eventsStart, eventsStart + events.length(), note + events.substring(from));
            } else {
                // Not one event fits. Kept, the section's header and the note put the report over
                // a limit the sections around it fit, and the quick copy then cut off its first
                // lines. A shorter line takes the section's place when it fits, and nothing does
                // when even that would push the report over.
                String gone = "\nclipboard_note: events omitted; use Save full report for everything\n";
                int sectionEnd = eventsStart + events.length();
                boolean noteFits = report.length() - (sectionEnd - sectionStart) + gone.length() <= limit;
                report.replace(sectionStart, sectionEnd, noteFits ? gone : "");
            }
        }
        return report.toString();
    }

    /**
     * One line per feed filter route the app has reached, whatever the logging switch says.
     *
     * <p>It follows the reader's own choice in "Included diagnostics" like every other section,
     * under the feed category, and goes through the redactor because the next source name put in
     * it may not be a literal.
     */
    private static String feedFilterLines(boolean includeAll, Set<String> selected) {
        if (!includeAll && !selected.contains(
                app.morphe.extension.shared.diagnostics.DiagnosticCategory
                        .FEED_AND_NAVIGATION.value)) {
            return "";
        }
        StringBuilder lines = new StringBuilder();
        for (String line : app.morphe.extension.shared.diagnostics.FeedFilterCounters.report()) {
            if (lines.length() > 0) lines.append('\n');
            lines.append(DiagnosticRedactor.redact(line));
        }
        return lines.toString();
    }

    /**
     * Why the process went away last time. A Java crash handler sees none of the ways the system
     * ends an app: Android 17 kills one that goes over a RAM-proportional limit and records it as
     * a description like "MemoryLimiter:AnonSwap", and an ANR or a low-memory kill leaves nothing
     * behind either. One line turns an unexplained restart into something a maintainer can act on.
     *
     * <p>The last five, newest first, one line each: a single exit can't show a pattern, such as
     * a memory kill every time a LIVE opens. An ANR, or a native crash from Android 12 on, also
     * gets the stack Android kept with it ({@link ExitTraces}), within
     * {@link #EXIT_TRACE_MAX_CHARS} for the whole section.
     *
     * <p>Read only from API 30, where the history exists at all. It follows the same filter as
     * the hook table, because it is the same kind of evidence.
     */
    private static String lastExitLines(boolean includeAll, Set<String> selected) {
        if (Build.VERSION.SDK_INT < 30) return "";
        if (!includeAll && !selected.contains(
                app.morphe.extension.shared.diagnostics.DiagnosticCategory.PATCH_ERRORS.value)) {
            return "";
        }
        try {
            Context context = Utils.getContext();
            if (context == null) return "";
            ActivityManager manager =
                    (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (manager == null) return "";
            // Pid 0 means any process, and TikTok runs several. The most recent record is
            // routinely a background helper the system reaped, which says nothing about why the
            // app went away, so the main process is picked out by name.
            String packageName = context.getPackageName();
            // 0 asks for every record: helpers can fill a short list before five of the main
            // process's own exits are in it.
            List<ApplicationExitInfo> history =
                    manager.getHistoricalProcessExitReasons(packageName, 0, 0);
            if (history == null || history.isEmpty()) return "";
            List<ApplicationExitInfo> exits = new ArrayList<>();
            for (ApplicationExitInfo candidate : history) {
                if (packageName.equals(candidate.getProcessName())) exits.add(candidate);
            }
            Collections.sort(exits, (a, b) -> Long.compare(b.getTimestamp(), a.getTimestamp()));
            StringBuilder lines = new StringBuilder();
            int traceChars = 0;
            boolean traceCapped = false;
            for (ApplicationExitInfo exit : exits.subList(0, Math.min(5, exits.size()))) {
                if (lines.length() > 0) lines.append('\n');
                StringBuilder header = new StringBuilder("at: ").append(utcOf(exit.getTimestamp()))
                        .append(", reason: ").append(exitReasonName(exit.getReason()))
                        .append(", status: ").append(exit.getStatus())
                        .append(", importance: ").append(exit.getImportance());
                String description = exit.getDescription();
                if (description != null && !description.isEmpty()) {
                    header.append(", description: ").append(description.replace('\n', ' '));
                }
                // Each line is redacted as it goes in, so the trace budget counts what's shown:
                // redaction can lengthen a line ("ab::cd" becomes "[address omitted]").
                lines.append(DiagnosticRedactor.redact(header.toString()));
                // A freeze or a native crash leaves no Java exception, so the stack Android kept
                // with the record is the only one there is. Indented under its exit, within one
                // budget for the whole section.
                boolean anr = exit.getReason() == ApplicationExitInfo.REASON_ANR;
                boolean nativeCrash = exit.getReason() == ApplicationExitInfo.REASON_CRASH_NATIVE
                        && Build.VERSION.SDK_INT >= 31;
                if (traceCapped || !(anr || nativeCrash)) continue;
                List<String> trace;
                try (InputStream stream = exit.getTraceInputStream()) {
                    if (stream == null) {
                        trace = Collections.singletonList("trace: none kept");
                    } else {
                        trace = anr ? ExitTraces.anr(stream, exit.getPid()) : ExitTraces.nativeCrash(stream);
                    }
                } catch (Throwable unreadable) {
                    trace = Collections.singletonList(
                            "trace: unreadable (" + unreadable.getClass().getSimpleName() + ")");
                }
                for (String traceLine : trace) {
                    String shown = "\n  " + DiagnosticRedactor.redact(traceLine);
                    // Room is kept for the cut line, so the section never passes the cap.
                    if (traceChars + shown.length() + TRACE_CUT.length() > EXIT_TRACE_MAX_CHARS) {
                        lines.append(TRACE_CUT);
                        traceChars += TRACE_CUT.length();
                        traceCapped = true;
                        break;
                    }
                    lines.append(shown);
                    traceChars += shown.length();
                }
            }
            return lines.toString();
        } catch (Throwable unavailable) {
            // A build that cannot answer this is not a build that should fail to export.
            return "";
        }
    }

    /**
     * How long the app's last starts took to show something, from Android's own records, which
     * it keeps from Android 15 on. The last five that reached the screen, newest first: a start
     * for a notification draws nothing and has no time to give. Read only for an export, under
     * the same filter as the exits.
     */
    private static String lastStartLines(boolean includeAll, Set<String> selected) {
        if (Build.VERSION.SDK_INT < 35) return "";
        if (!includeAll && !selected.contains(
                app.morphe.extension.shared.diagnostics.DiagnosticCategory.PATCH_ERRORS.value)) {
            return "";
        }
        try {
            Context context = Utils.getContext();
            if (context == null) return "";
            ActivityManager manager =
                    (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (manager == null) return "";
            StringBuilder lines = new StringBuilder();
            int shown = 0;
            // Newest first already, and 0 asks for every record.
            for (ApplicationStartInfo start : manager.getHistoricalProcessStartReasons(0)) {
                if (!context.getPackageName().equals(start.getProcessName())) continue;
                String line = startLine(start.getStartType(), start.getReason(), start.getStartupTimestamps());
                if (line == null) continue;
                if (shown > 0) lines.append('\n');
                lines.append(DiagnosticRedactor.redact(line));
                if (++shown == 5) break;
            }
            return lines.toString();
        } catch (Throwable unavailable) {
            // Like the exits: a phone that can't answer still gets its report.
            return "";
        }
    }

    /**
     * One start, from the nanosecond stamps Android kept with it: 0 is the launch, 2 the app's
     * own code starting and 4 its first frame. Null for a start that never drew one.
     */
    @Nullable
    static String startLine(int type, int reason, Map<Integer, Long> stamps) {
        Long launch = stamps.get(0), code = stamps.get(2), frame = stamps.get(4);
        if (launch == null || frame == null || frame < launch) return null;
        String kind = type == 1 ? "cold" : type == 2 ? "warm" : type == 3 ? "hot" : "type " + type;
        // A warm or hot start keeps the stamp of the cold one that came before it.
        boolean timed = code != null && code >= launch && code <= frame;
        return kind + ", reason: " + startReasonName(reason)
                + ", first frame after " + (frame - launch) / 1_000_000L + " ms"
                + (timed ? ", TikTok's code after " + (code - launch) / 1_000_000L + " ms" : "");
    }

    private static String startReasonName(int reason) {
        String[] names = {"ALARM", "BACKUP", "BOOT_COMPLETE", "BROADCAST", "CONTENT_PROVIDER", "JOB",
                "LAUNCHER", "LAUNCHER_RECENTS", "OTHER", "PUSH", "SERVICE", "START_ACTIVITY"};
        return reason >= 0 && reason < names.length ? names[reason] : "REASON " + reason;
    }

    private static String exitReasonName(int reason) {
        switch (reason) {
            case 1: return "EXIT_SELF";
            case 2: return "SIGNALED";
            case 3: return "LOW_MEMORY";
            case 4: return "CRASH";
            case 5: return "CRASH_NATIVE";
            case 6: return "ANR";
            case 7: return "INITIALIZATION_FAILURE";
            case 8: return "PERMISSION_CHANGE";
            case 9: return "EXCESSIVE_RESOURCE_USAGE";
            case 10: return "USER_REQUESTED";
            case 11: return "USER_STOPPED";
            case 12: return "DEPENDENCY_DIED";
            case 13: return "OTHER";
            case 14: return "FREEZER";
            case 15: return "PACKAGE_STATE_CHANGE";
            case 16: return "PACKAGE_UPDATED";
            // Android 17: the memory limiter's kill, and an exit the system flagged as abnormal.
            case 17: return "MEMORY_LIMITER";
            case 18: return "ANOMALY";
            case 0: return "UNKNOWN";
            default: return "REASON " + reason;
        }
    }

    /** The same stamp the report header carries, so one report does not hold two formats. */
    private static String utcOf(long epochMillis) {
        return DiagnosticEvent.utc(epochMillis);
    }

    public static String snapshotForCrash(int maxChars) {
        List<DiagnosticEvent> snapshot = new ArrayList<>(logBuffer);
        StringBuilder result = new StringBuilder();
        for (int index = snapshot.size() - 1; index >= 0; index--) {
            String line = snapshot.get(index).format();
            if (result.length() + line.length() + 1 > maxChars) break;
            if (result.length() > 0) result.insert(0, '\n');
            result.insert(0, line);
        }
        return result.toString();
    }

    public static void persistCrashReport(Context context, String report) throws Exception {
        persistCrashReport(context, CRASH_FILE, report);
    }

    public static void persistNpthCrashReport(Context context, String report) throws Exception {
        persistCrashReport(context, NPTH_CRASH_FILE, report);
    }

    /** What a report that had to be cut ends with, so a reader knows the end is missing. */
    static final String CRASH_TRUNCATED_MARKER = "\n[report truncated]\n";

    private static void persistCrashReport(Context context, String fileName, String report) throws Exception {
        synchronized (CLEAR_UNDO_LOCK) {
            persistCrashReportLocked(context, fileName, report);
        }
    }

    /** Writes while the diagnostic generation lock is already held. */
    private static void persistCrashReportLocked(Context context, String fileName, String report)
            throws Exception {
        String sanitized = DiagnosticRedactor.redact(report);
        if (sanitized.contains("[diagnostic text truncated]")) {
            sanitized = sanitized.replaceFirst("(?m)^complete: true$", "complete: false");
        }
        byte[] bytes = sanitized.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > CRASH_MAX_BYTES) {
            // The header's own claim goes with the cut. The marker at the end said the report
            // was cut while its first lines still said it was complete.
            bytes = sanitized.replaceFirst("(?m)^complete: true$", "complete: false")
                    .getBytes(StandardCharsets.UTF_8);
        }
        int length = Math.min(bytes.length, CRASH_MAX_BYTES);
        if (length < bytes.length) {
            // Cut on a character boundary, with room for a marker at the end: the report opens
            // with "complete: true" and a stack trace can outrun the ceiling on its own, so a
            // file cut in the middle of a byte sequence and claiming to be whole misled the
            // reader twice. The block appended last is the one that goes, and the marker says
            // so; a cut inside a multi-byte character read back as a replacement character.
            byte[] marker = CRASH_TRUNCATED_MARKER.getBytes(StandardCharsets.UTF_8);
            length = Math.max(0, CRASH_MAX_BYTES - marker.length);
            while (length > 0 && (bytes[length] & 0xC0) == 0x80) length--;
            byte[] cut = new byte[length + marker.length];
            System.arraycopy(bytes, 0, cut, 0, length);
            System.arraycopy(marker, 0, cut, length, marker.length);
            bytes = cut;
            length = cut.length;
        }
        AtomicFile atomicFile = new AtomicFile(new File(context.getFilesDir(), fileName));

        synchronized (CRASH_FILE_LOCK) {
            FileOutputStream output = null;
            try {
                output = atomicFile.startWrite();
                output.write(bytes, 0, length);
                output.flush();
                output.getFD().sync();
                atomicFile.finishWrite(output);
            } catch (Exception exception) {
                if (output != null) atomicFile.failWrite(output);
                throw exception;
            }
        }
    }

    public static String readCrashReport(Context context) {
        return readCrashReport(context, CRASH_FILE);
    }

    public static String readNpthCrashReport(Context context) {
        return readCrashReport(context, NPTH_CRASH_FILE);
    }

    private static String readCrashReport(Context context, String fileName) {
        if (context == null) return "";
        AtomicFile atomicFile = new AtomicFile(new File(context.getFilesDir(), fileName));

        synchronized (CRASH_FILE_LOCK) {
            // Read through the AtomicFile the report was written with. A process that died in
            // the middle of a write left the last whole report in the .bak file, which openRead()
            // puts back before it opens anything; reading the base file directly read the half
            // written one, or nothing at all, as though no crash had been saved.
            try (FileInputStream input = atomicFile.openRead()) {
                long length = atomicFile.getBaseFile().length();
                if (length <= 0 || length > CRASH_MAX_BYTES) return "";
                byte[] data = new byte[(int) length];
                int offset = 0;
                while (offset < data.length) {
                    int read = input.read(data, offset, data.length - offset);
                    if (read < 0) break;
                    offset += read;
                }
                return new String(data, 0, offset, StandardCharsets.UTF_8);
            } catch (Exception ignored) {
                return "";
            }
        }
    }

    public static void clearLogBuffer() {
        boolean restorable;
        synchronized (CLEAR_UNDO_LOCK) {
            Context context = Utils.getContext();
            ClearSnapshot removed = new ClearSnapshot(
                    new ArrayList<>(logBuffer),
                    app.morphe.extension.shared.diagnostics.HookStatus.snapshotAndClear(),
                    app.morphe.extension.shared.diagnostics.FeedFilterCounters.snapshotAndClear(),
                    readCrashReport(context),
                    readNpthCrashReport(context),
                    app.morphe.extension.shared.diagnostics.ScreenLayout.snapshotAndClear()
            );
            clearLogBufferData();
            clearCrashReports(context);
            lastClear = removed.isEmpty() ? null : removed;
            restorable = lastClear != null;
        }
        Utils.showToastShort(restorable
                ? say(clearedMessage, "Diagnostic data cleared. Tap again to put it back.")
                : say(nothingToClearMessage, "There is no diagnostic data to clear."));
    }

    /** True while the clear row's next tap can restore what its previous tap removed. */
    public static boolean canUndoClear() {
        synchronized (CLEAR_UNDO_LOCK) {
            return lastClear != null;
        }
    }

    /** Restores the most recent clear while retaining events and hook findings recorded since. */
    public static UndoResult undoClear() {
        UndoResult result;
        synchronized (CLEAR_UNDO_LOCK) {
            ClearSnapshot saved = lastClear;
            if (saved == null) {
                result = UndoResult.NOTHING_TO_RESTORE;
            } else {
                try {
                    Context context = Utils.getContext();
                    restoreCrashReportIfMissing(context, CRASH_FILE, saved.javaCrash);
                    restoreCrashReportIfMissing(context, NPTH_CRASH_FILE, saved.nativeCrash);
                    restoreLogBufferData(saved.events);
                    app.morphe.extension.shared.diagnostics.HookStatus.restore(saved.hooks);
                    app.morphe.extension.shared.diagnostics.FeedFilterCounters.restore(saved.feedFilter);
                    app.morphe.extension.shared.diagnostics.ScreenLayout.restore(saved.layout);
                    lastClear = null;
                    result = UndoResult.RESTORED;
                } catch (Exception error) {
                    Logger.printException(() -> "Failed to restore cleared diagnostics", error);
                    result = UndoResult.FAILED;
                }
            }
        }

        if (result == UndoResult.RESTORED) {
            Utils.showToastShort(say(restoredMessage, "Diagnostic data put back."));
        } else if (result == UndoResult.NOTHING_TO_RESTORE) {
            Utils.showToastShort(say(nothingToRestoreMessage,
                    "There is no diagnostic data to put back."));
        } else {
            Utils.showToastLong(say(restoreFailedMessage,
                    "Couldn't put back the diagnostic data. Try again."));
        }
        return result;
    }

    private static void clearLogBufferData() {
        while (!logBuffer.isEmpty()) {
            DiagnosticEvent removed = logBuffer.pollFirst();
            if (removed == null) continue;
            logBufferCount--;
            logBufferCharSize.addAndGet(-removed.format().length());
        }
    }

    private static void restoreLogBufferData(List<DiagnosticEvent> saved) {
        // Older saved events go in front of anything recorded after the clear. If the combined
        // buffer is too large, the usual oldest-first bound applies.
        for (int index = saved.size() - 1; index >= 0; index--) {
            DiagnosticEvent event = saved.get(index);
            logBuffer.addFirst(event);
            logBufferCount++;
            logBufferCharSize.addAndGet(event.format().length());
        }
        while (logBufferCharSize.get() > BUFFER_MAX_CHARS || logBufferCount > BUFFER_MAX_SIZE) {
            DiagnosticEvent removed = logBuffer.pollFirst();
            if (removed == null) break;
            logBufferCount--;
            logBufferCharSize.addAndGet(-removed.format().length());
        }
    }

    private static void restoreCrashReportIfMissing(
            Context context,
            String fileName,
            String report
    ) throws Exception {
        if (report.isEmpty()) return;
        if (context == null) throw new IOException("Application context unavailable");
        // A newer crash is better evidence than the one that was cleared. Undo fills only the
        // empty slot so it cannot erase a crash recorded after the first tap.
        synchronized (CRASH_FILE_LOCK) {
            if (!readCrashReport(context, fileName).isEmpty()) return;
            persistCrashReportLocked(context, fileName, report);
        }
    }

    private static void clearCrashReports(Context context) {
        if (context == null) return;
        synchronized (CRASH_FILE_LOCK) {
            new AtomicFile(new File(context.getFilesDir(), CRASH_FILE)).delete();
            new AtomicFile(new File(context.getFilesDir(), NPTH_CRASH_FILE)).delete();
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static String utcNow() {
        return DiagnosticEvent.utc(System.currentTimeMillis());
    }

    /** The stamp every Hushfeed export is named with. UTC, so two exports sort together. */
    public static String fileTimestamp() {
        SimpleDateFormat format = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(new Date());
    }
}
