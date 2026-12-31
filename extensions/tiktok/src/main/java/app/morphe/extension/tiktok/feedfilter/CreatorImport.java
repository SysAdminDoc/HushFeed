/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feedfilter;

import android.util.JsonReader;
import android.util.JsonToken;
import android.util.MalformedJsonException;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.EOFException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;

/**
 * Import creators to hide (#863): the accounts a file names, for Creators hidden on this phone.
 * Nothing here talks to TikTok; the names only join the local list.
 *
 * <p>Three kinds of file are read. A CSV whose header has a {@code username}, {@code profile_url}
 * or {@code user_id} column, as Export your account lists and the follow list export write them
 * (the follow list export's JSON and plain text files read too).
 * Plain text with an @username, a username, a user ID or a tiktok.com/@username link on each line
 * (commas split a line too, and a line starting with # is a note). And TikTok's
 * Download your data in JSON format, or the zip it comes in, whose block list is kept under
 * {@code App Settings > Block > BlockList} (newer files name the middle one {@code Block List}),
 * one {@code {"Date", "UserName"}} object per account (MyTikTokBackup's UserData.cs, RLEAPP's
 * tikTokArchiveJson.py and my-stats' tiktok.ts agree on it).
 */
public final class CreatorImport {
    /** A whole account's data export fits, as it does for Save your likes from a TikTok data export. */
    public static final int MAX_BYTES = 256 * 1024 * 1024;
    /** Names past this many are counted but not kept: the list holds far fewer. */
    static final int MAX_NAMES = 100_000;
    /** A smaller cap for the tests, which can't write 256 MB. */
    static volatile int maxBytesForTests = -1;

    /** A username or a numeric user ID, the forms the creator list matches exactly. */
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9._]{1,32}");
    private static final Pattern PARTS = Pattern.compile("[,;]");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    public enum Reason { TOO_LARGE, DAMAGED, UNREADABLE }

    public static final class Rejected extends IOException {
        public final Reason reason;

        Rejected(Reason reason, Throwable cause) {
            super("Creator list refused: " + reason, cause);
            this.reason = reason;
        }
    }

    /** The names a file holds, each once in the order it gives them. */
    public static final class Names {
        public final List<String> names;
        /** Names past {@link #MAX_NAMES}, which can't fit in the list either way. */
        public final int more;

        Names(List<String> names, int more) {
            this.names = names;
            this.more = more;
        }
    }

    /** What adding the names to a list came to. */
    public static final class Merge {
        /** The list with the new names on the end, or the list as it was when none were added. */
        public final String value;
        public final int added;
        /** Names the list has already, or that Blocked creators already hides. */
        public final int already;
        /** Names that didn't fit under the list's limits. */
        public final int full;

        Merge(String value, int added, int already, int full) {
            this.value = value;
            this.added = added;
            this.already = already;
            this.full = full;
        }
    }

    private CreatorImport() {
    }

    /** Reads the names in a picked file. */
    public static Names read(InputStream input) throws IOException {
        if (input == null) throw new Rejected(Reason.UNREADABLE, null);
        try (InputStream owned = new BufferedInputStream(input, 64 * 1024)) {
            owned.mark(4);
            byte[] head = new byte[4];
            int read = 0;
            while (read < head.length) {
                int count = owned.read(head, read, head.length - read);
                if (count < 0) break;
                read += count;
            }
            owned.reset();
            if (read < 4 || head[0] != 'P' || head[1] != 'K' || head[2] != 3 || head[3] != 4) return parse(owned);
            ZipInputStream zip = new ZipInputStream(owned);
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                String name = entry.getName();
                String base = name.substring(name.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
                if (!entry.isDirectory() && base.startsWith("user_data") && base.endsWith(".json")) return parse(zip);
            }
            return new Names(new ArrayList<>(), 0);
        } catch (Rejected refused) {
            throw refused;
        } catch (ZipException | IllegalArgumentException damaged) {
            throw new Rejected(Reason.DAMAGED, damaged);
        } catch (IOException failure) {
            throw new Rejected(Reason.UNREADABLE, failure);
        }
    }

    private static Names parse(InputStream input) throws IOException {
        Collector names = new Collector();
        try (Capped capped = new Capped(input)) {
            skipByteOrderMark(capped);
            Reader text = new InputStreamReader(capped, StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT));
            BufferedReader lines = new BufferedReader(text, 64 * 1024);
            lines.mark(64 * 1024);
            int first;
            do {
                first = lines.read();
            } while (first >= 0 && Character.isWhitespace(first));
            lines.reset();
            if (first == '{') readJson(lines, names);
            else if (first == '[') readJsonList(lines, names);
            else readText(lines, names);
        } catch (Rejected refused) {
            throw refused;
        } catch (IllegalStateException | NumberFormatException | MalformedJsonException | EOFException
                | CharacterCodingException damaged) {
            // JsonReader's answer to a value of the wrong kind, a cut-off file, or text that isn't UTF-8.
            throw new Rejected(Reason.DAMAGED, damaged);
        } catch (IOException failure) {
            throw new Rejected(Reason.UNREADABLE, failure);
        }
        return new Names(names.names, names.more);
    }

    /** TikTok's data export: only the block list is read, everything else is skipped as it streams by. */
    private static void readJson(Reader text, Collector names) throws IOException {
        JsonReader json = new JsonReader(text);
        json.beginObject();
        while (json.hasNext()) {
            if (!"App Settings".equals(json.nextName()) || json.peek() != JsonToken.BEGIN_OBJECT) {
                json.skipValue();
                continue;
            }
            json.beginObject();
            while (json.hasNext()) {
                String group = json.nextName();
                if ((!"Block".equals(group) && !"Block List".equals(group)) || json.peek() != JsonToken.BEGIN_OBJECT) {
                    json.skipValue();
                    continue;
                }
                json.beginObject();
                while (json.hasNext()) {
                    if (!"BlockList".equals(json.nextName()) || json.peek() != JsonToken.BEGIN_ARRAY) {
                        // An empty list is written as null.
                        json.skipValue();
                        continue;
                    }
                    json.beginArray();
                    while (json.hasNext()) {
                        if (json.peek() != JsonToken.BEGIN_OBJECT) {
                            json.skipValue();
                            continue;
                        }
                        json.beginObject();
                        while (json.hasNext()) {
                            String key = json.nextName();
                            if ("username".equals(key.toLowerCase(Locale.ROOT)) && json.peek() == JsonToken.STRING) {
                                names.add(entry(json.nextString()));
                            } else {
                                json.skipValue();
                            }
                        }
                        json.endObject();
                    }
                    json.endArray();
                }
                json.endObject();
            }
            json.endObject();
        }
        json.endObject();
    }

    /**
     * The follow list export's JSON: one object an account under the CSV's column names. The
     * username is kept, or the user ID when TikTok sent no username.
     */
    private static void readJsonList(Reader text, Collector names) throws IOException {
        JsonReader json = new JsonReader(text);
        json.beginArray();
        while (json.hasNext()) {
            if (json.peek() != JsonToken.BEGIN_OBJECT) {
                json.skipValue();
                continue;
            }
            String username = null;
            String id = null;
            json.beginObject();
            while (json.hasNext()) {
                String key = json.nextName();
                if ("username".equals(key) && json.peek() == JsonToken.STRING) username = json.nextString();
                else if ("user_id".equals(key) && json.peek() == JsonToken.STRING) id = json.nextString();
                else json.skipValue();
            }
            json.endObject();
            String name = entry(username);
            names.add(name != null ? name : entry(id));
        }
        json.endArray();
    }

    /** A CSV with a header naming its columns, or plain text with names and links. */
    private static void readText(BufferedReader lines, Collector names) throws IOException {
        String header;
        do {
            header = lines.readLine();
        } while (header != null && header.trim().isEmpty());
        if (header == null) return;
        Map<String, Integer> columns = new LinkedHashMap<>();
        String[] cells = header.split(",", -1);
        for (int index = 0; index < cells.length; index++) {
            String cell = cells[index].trim().replace("\"", "").toLowerCase(Locale.ROOT);
            if (("username".equals(cell) || "profile_url".equals(cell) || "user_id".equals(cell))
                    && !columns.containsKey(cell)) {
                columns.put(cell, index);
            }
        }
        if (columns.isEmpty()) {
            words(header, names);
            for (String line = lines.readLine(); line != null; line = lines.readLine()) words(line, names);
            return;
        }
        for (List<String> record = record(lines); record != null; record = record(lines)) {
            String name = entry(cell(record, columns.get("username")));
            if (name == null) name = entry(cell(record, columns.get("profile_url")));
            if (name == null) name = entry(cell(record, columns.get("user_id")));
            names.add(name);
        }
    }

    /**
     * A line of plain text. Each comma-separated part that's one word is taken as a name. A part
     * with spaces in it is read only for its @usernames and links, or the name after a
     * "Username:" label, so a sentence or a heading picked by mistake doesn't add its words.
     */
    private static void words(String line, Collector names) {
        String trimmed = line.trim();
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return;
        for (String part : PARTS.split(trimmed)) {
            String[] words = SPACES.split(part.trim());
            if (words.length == 1) {
                names.add(entry(words[0]));
                continue;
            }
            String label = words[0].toLowerCase(Locale.ROOT);
            if (words.length == 2 && ("username:".equals(label) || "user:".equals(label))) {
                names.add(entry(words[1]));
                continue;
            }
            for (String word : words) {
                if (word.startsWith("@") || word.toLowerCase(Locale.ROOT).contains("tiktok.com/@")) names.add(entry(word));
            }
        }
    }

    private static String cell(List<String> record, Integer column) {
        return column == null || column >= record.size() ? null : record.get(column);
    }

    /**
     * One RFC 4180 record: quoted fields can hold commas, quotes written twice and line breaks.
     * Null at the end of the file.
     */
    static List<String> record(Reader in) throws IOException {
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        int c = in.read();
        if (c < 0) return null;
        boolean quoted = false;
        boolean fieldStart = true;
        while (c >= 0) {
            if (quoted) {
                if (c == '"') {
                    in.mark(1);
                    int next = in.read();
                    if (next == '"') {
                        field.append('"');
                    } else {
                        quoted = false;
                        if (next >= 0) in.reset();
                    }
                } else {
                    field.append((char) c);
                }
            } else if (c == '"' && fieldStart) {
                quoted = true;
            } else if (c == ',') {
                fields.add(field.toString());
                field.setLength(0);
                fieldStart = true;
                c = in.read();
                continue;
            } else if (c == '\n' || c == '\r') {
                if (c == '\r') {
                    in.mark(1);
                    if (in.read() != '\n') in.reset();
                }
                break;
            } else {
                field.append((char) c);
            }
            fieldStart = false;
            c = in.read();
        }
        fields.add(field.toString());
        return fields;
    }

    /**
     * The name a cell or word stands for: the username in an @username or a tiktok.com/@username
     * link, or a username or user ID as it is. Null for anything else, a vm.tiktok.com short link
     * included, since it can't be read without opening it.
     */
    static String entry(String raw) {
        if (raw == null) return null;
        String value = raw.trim();
        // A leading apostrophe is the CSV export's guard against a cell read as a formula.
        if (value.startsWith("'")) value = value.substring(1);
        String lower = value.toLowerCase(Locale.ROOT);
        if (lower.startsWith("https://")) value = value.substring(8);
        else if (lower.startsWith("http://")) value = value.substring(7);
        int slash = value.indexOf('/');
        if (slash > 0) {
            String host = value.substring(0, slash).toLowerCase(Locale.ROOT);
            if (!"tiktok.com".equals(host) && !"www.tiktok.com".equals(host) && !"m.tiktok.com".equals(host)) return null;
            String path = value.substring(slash + 1);
            if (!path.startsWith("@")) return null;
            value = path;
            int end = 1;
            while (end < value.length() && "/?#".indexOf(value.charAt(end)) < 0) end++;
            value = value.substring(0, end);
        }
        if (value.startsWith("@")) value = value.substring(1);
        return NAME.matcher(value).matches() ? value : null;
    }

    /** Adds the names to Creators hidden on this phone's text, as far as the list's limits allow. */
    public static Merge merge(String current, Names read) {
        return merge(current, read, AdvancedFeedRules::blockListsName);
    }

    /** Whether another list already hides a name. java.util.function isn't there before Android 7. */
    interface Hidden {
        boolean test(String name);
    }

    static Merge merge(String current, Names read, Hidden hidden) {
        List<String> entries = AdvancedFeedRules.creatorEntries(current);
        Set<String> seen = new HashSet<>();
        for (String entry : entries) seen.add(AdvancedFeedRules.normalizedCreator(entry));
        int count = entries.size();
        long bytes = AdvancedFeedRules.joinCreatorEntries(entries).getBytes(StandardCharsets.UTF_8).length;
        int added = 0;
        int already = 0;
        int full = read.more;
        for (String name : read.names) {
            String key = AdvancedFeedRules.normalizedCreator(name);
            if (key.isEmpty()) continue;
            if (seen.contains(key) || hidden.test(name)) {
                already++;
                continue;
            }
            long more = (count == 0 ? 0 : 2) + name.getBytes(StandardCharsets.UTF_8).length;
            if (count >= FeedRuleLimits.MAX_ENTRIES || bytes + more > FeedRuleLimits.MAX_UTF8_BYTES) {
                full++;
                continue;
            }
            entries.add(name);
            seen.add(key);
            count++;
            bytes += more;
            added++;
        }
        String value = added == 0 ? current : AdvancedFeedRules.joinCreatorEntries(entries);
        return new Merge(value, added, already, full);
    }

    /** Each name once, ignoring case and @, up to {@link #MAX_NAMES}. */
    private static final class Collector {
        final List<String> names = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
        int more;

        void add(String name) {
            if (name == null || !seen.add(AdvancedFeedRules.normalizedCreator(name))) return;
            if (names.size() >= MAX_NAMES) more++;
            else names.add(name);
        }
    }

    /** A byte order mark some editors leave at the start would read as a stray character. */
    private static void skipByteOrderMark(Capped capped) throws IOException {
        capped.mark(3);
        byte[] head = new byte[3];
        int read = 0;
        while (read < 3) {
            int count = capped.read(head, read, 3 - read);
            if (count < 0) break;
            read += count;
        }
        if (read == 3 && (head[0] & 0xff) == 0xef && (head[1] & 0xff) == 0xbb && (head[2] & 0xff) == 0xbf) return;
        capped.reset();
    }

    /** Stops the read past {@link #MAX_BYTES}. */
    private static final class Capped extends FilterInputStream {
        private long count;
        private long marked;

        Capped(InputStream in) {
            super(new BufferedInputStream(in, 64 * 1024));
        }

        @Override
        public int read() throws IOException {
            int value = super.read();
            if (value >= 0) counted(1);
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int read = super.read(buffer, offset, length);
            if (read > 0) counted(read);
            return read;
        }

        @Override
        public synchronized void mark(int limit) {
            super.mark(limit);
            marked = count;
        }

        @Override
        public synchronized void reset() throws IOException {
            super.reset();
            count = marked;
        }

        private void counted(int bytes) throws Rejected {
            count += bytes;
            int limit = maxBytesForTests > 0 ? maxBytesForTests : MAX_BYTES;
            if (count > limit) throw new Rejected(Reason.TOO_LARGE, null);
        }
    }
}
