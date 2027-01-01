/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.profile;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.profile.LocalProfileCounts.Metric;
import app.morphe.extension.tiktok.profile.LocalProfileCounts.SaveResult;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Local edits on other people's profiles (#549): follower, following and likes counts, a profile
 * picture and a cover picked for someone else's account, and a display name and @username for it
 * (#599). They're kept on this phone by that account's ID and drawn only here. Nothing is sent to
 * TikTok and TikTok's own data for the account isn't touched: the counts go through the same
 * display bridge as Local profile counts, the pictures are drawn over TikTok's own views, which
 * keep loading what TikTok sent, and the names change only the text on screen
 * ({@link LocalOtherProfileNames}).
 */
@SuppressWarnings("unused")
public final class LocalOtherProfiles {
    /** The {@code hookdetails} family every hook of this feature reports to. */
    public static final String FAMILY = "local other profiles";
    static final String DIRECTORY = "hushfeed_local_profiles";
    static final int MAX_BYTES = 65_536, MAX_PROFILES = 256;
    /** Pixels a side the profile picture is kept at, and the cover's longest side. */
    static final int AVATAR_SIDE = 320, COVER_SIDE = 1440;
    private static final int CACHED_PICTURES = 8;
    /** The largest animated GIF or WebP kept to move as your own profile photo (D#816). */
    static final int MOTION_MAX_BYTES = 10 * 1024 * 1024;

    public enum Picture {
        AVATAR("avatar.png"), COVER("cover.jpg");

        final String suffix;

        Picture(String suffix) {
            this.suffix = suffix;
        }
    }

    private static volatile Parsed cached, cachedMine;
    private static volatile String rejectedText;
    /** Views wearing (or asked to wear) a picture, with the account and kind they were bound to. */
    private static final Map<View, Shown> SHOWN = new WeakHashMap<>();
    /** The foreground each view had before a picture went over it. */
    private static final Map<View, Drawable> ORIGINAL = new WeakHashMap<>();
    private static final LinkedHashMap<String, Kept> PICTURES = new LinkedHashMap<>(16, 0.75f, true);

    private LocalOtherProfiles() {}

    public static boolean enabled() {
        return SettingsStatus.followStatusEnabled && Settings.LOCAL_OTHER_PROFILES.get();
    }

    /** Someone else's account: a usable ID that isn't the signed-in one. */
    static boolean otherAccount(@Nullable String uid) {
        return LocalProfileCounts.validUid(uid) && !uid.equals(SignedInUser.id());
    }

    /** Whether this account's profile gets Edit on this phone: the switch is on and it isn't yours. */
    public static boolean editable(@Nullable String uid) {
        return enabled() && otherAccount(uid);
    }

    // ---- counts and names ----

    /**
     * The two names a profile can wear on this phone (#599), kept next to its counts under their
     * own keys. The titles are the editor's labels.
     */
    public enum Name {
        NAME("name", "Display name"), USERNAME("username", "Username");

        public final String key, title;

        Name(String key, String title) {
            this.key = key;
            this.title = title;
        }
    }

    /** The longest name or @username kept, counted the way people count characters. */
    static final int NAME_LENGTH = 64;

    private static final class Profile {
        final Map<Metric, Number> counts;
        final Map<Name, String> names;

        Profile(Map<Metric, Number> counts, Map<Name, String> names) {
            this.counts = Collections.unmodifiableMap(counts);
            this.names = Collections.unmodifiableMap(names);
        }

        boolean isEmpty() {
            return counts.isEmpty() && names.isEmpty();
        }
    }

    private static final class Parsed {
        final String text;
        final Map<String, Profile> profiles;

        Parsed(String text, Map<String, Profile> profiles) {
            this.text = text;
            this.profiles = profiles;
        }
    }

    /** The count kept for this profile, or null for TikTok's own (and while the switch is off). */
    @Nullable public static Number count(@Nullable String uid, @Nullable Metric metric) {
        if (metric == null || !enabled() || !otherAccount(uid)) return null;
        try {
            Profile profile = parsed().profiles.get(uid);
            return profile == null ? null : profile.counts.get(metric);
        } catch (JSONException malformed) {
            return null;
        }
    }

    /** What the editor's field starts with: the kept count, or empty for TikTok's. */
    public static String value(String uid, Metric metric) {
        try {
            Profile profile = parsed().profiles.get(uid);
            Number value = profile == null ? null : profile.counts.get(metric);
            return value == null ? "" : value.toString();
        } catch (JSONException malformed) {
            return "";
        }
    }

    /**
     * The name or @username (without its at sign) kept for this profile, or null for TikTok's own,
     * and while the switch is off or Hushfeed is paused. Your own profile has its own names, which
     * need no switch ({@link #saveMyNames}).
     */
    @Nullable public static String name(@Nullable String uid, @Nullable Name which) {
        if (which == null) return null;
        if (myAccount(uid)) {
            String mine = myNameValue(uid, which);
            return mine.isEmpty() ? null : mine;
        }
        if (!enabled() || !otherAccount(uid)) return null;
        try {
            Profile profile = parsed().profiles.get(uid);
            return profile == null ? null : profile.names.get(which);
        } catch (JSONException malformed) {
            return null;
        }
    }

    /** What the editor's name field starts with: the kept name, or empty for TikTok's. */
    public static String nameValue(String uid, Name which) {
        try {
            Profile profile = parsed().profiles.get(uid);
            String value = profile == null ? null : profile.names.get(which);
            return value == null ? "" : value;
        } catch (JSONException malformed) {
            return "";
        }
    }

    /**
     * A name as it's kept: one line, single spaces, at most {@link #NAME_LENGTH} characters. An
     * @username also loses its at signs and any spaces. Empty means TikTok's own.
     */
    static String cleanName(Name which, @Nullable String text) {
        if (text == null) return "";
        StringBuilder clean = new StringBuilder(text.length());
        boolean space = false;
        for (int at = 0; at < text.length(); ) {
            int point = text.codePointAt(at);
            at += Character.charCount(point);
            if (Character.isWhitespace(point) || Character.isSpaceChar(point) || Character.isISOControl(point)) {
                space = which == Name.NAME && clean.length() > 0;
                continue;
            }
            if (which == Name.USERNAME && point == '@' && clean.length() == 0) continue;
            if (space) clean.append(' ');
            space = false;
            clean.appendCodePoint(point);
        }
        String kept = clean.toString();
        int points = kept.codePointCount(0, kept.length());
        return points <= NAME_LENGTH ? kept : kept.substring(0, kept.offsetByCodePoints(0, NAME_LENGTH));
    }

    /**
     * Keeps one profile's three counts together, and the names it already has. Empty fields mean
     * TikTok's count, so a profile left with nothing is forgotten.
     */
    public static SaveResult save(String uid, Map<Metric, String> fields) {
        return saveProfile(uid, fields, null);
    }

    /**
     * Keeps one profile's counts and names together. Empty fields mean TikTok's own, so a profile
     * with every field empty is forgotten; null names keep the ones it has. The newest edit is
     * kept when there are too many profiles. The names show again at once where they're on
     * screen, and so does TikTok's own when one is cleared.
     */
    public static SaveResult saveProfile(String uid, Map<Metric, String> fields, @Nullable Map<Name, String> names) {
        if (!otherAccount(uid)) return SaveResult.ACCOUNT_CHANGED;
        if (fields == null) return SaveResult.INVALID_VALUE;
        EnumMap<Metric, Number> values = new EnumMap<>(Metric.class);
        try {
            for (Metric metric : Metric.values()) {
                Number value = LocalProfileCounts.parseValue(metric, fields.get(metric));
                if (value != null) values.put(metric, value);
            }
        } catch (IllegalArgumentException invalid) {
            return SaveResult.INVALID_VALUE;
        }
        EnumMap<Name, String> kept = new EnumMap<>(Name.class);
        if (names != null) {
            for (Name which : Name.values()) {
                String clean = cleanName(which, names.get(which));
                if (!clean.isEmpty()) kept.put(which, clean);
            }
        }
        SaveResult result;
        synchronized (Setting.class) {
            try {
                Map<String, Profile> profiles = new LinkedHashMap<>(parsed().profiles);
                Profile before = profiles.remove(uid);
                if (names == null && before != null) kept.putAll(before.names);
                Profile profile = new Profile(values, kept);
                if (!profile.isEmpty()) profiles.put(uid, profile);
                Iterator<String> oldest = profiles.keySet().iterator();
                while (profiles.size() > MAX_PROFILES && oldest.hasNext()) {
                    oldest.next();
                    oldest.remove();
                }
                String text = encode(profiles);
                // Names make an entry longer, so the oldest profiles go until the rest fit.
                while (text.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES && profiles.size() > 1) {
                    oldest = profiles.keySet().iterator();
                    oldest.next();
                    oldest.remove();
                    text = encode(profiles);
                }
                decode(text);
                result = Settings.LOCAL_OTHER_PROFILE_VALUES.save(text) ? SaveResult.SAVED : SaveResult.FAILED;
            } catch (JSONException malformed) {
                Logger.printException(() -> "Local edits on other profiles: could not save counts", malformed);
                return SaveResult.FAILED;
            }
        }
        // On the main thread's own queue, where the views it changes live. The counts on screen go
        // through their bridges again, so they change with the names (#600).
        if (result == SaveResult.SAVED) Utils.runOnMainThread(() -> {
            LocalOtherProfileNames.refresh(uid);
            LocalProfileCounts.rebind();
        });
        return result;
    }

    private static String encode(Map<String, Profile> profiles) throws JSONException {
        if (profiles.isEmpty()) return "";
        JSONObject encoded = new JSONObject();
        for (Map.Entry<String, Profile> entry : profiles.entrySet()) {
            JSONObject fields = new JSONObject();
            for (Map.Entry<Metric, Number> count : entry.getValue().counts.entrySet()) {
                fields.put(count.getKey().key, count.getValue());
            }
            for (Map.Entry<Name, String> name : entry.getValue().names.entrySet()) {
                fields.put(name.getKey().key, name.getValue());
            }
            encoded.put(entry.getKey(), fields);
        }
        return new JSONObject().put("schema", 1).put("profiles", encoded).toString();
    }

    private static Parsed parsed() throws JSONException {
        String text = Settings.LOCAL_OTHER_PROFILE_VALUES.savedValue();
        Parsed found = cached;
        if (found != null && found.text.equals(text)) return found;
        try {
            found = decode(text);
            rejectedText = null;
        } catch (JSONException malformed) {
            if (!text.equals(rejectedText)) {
                rejectedText = text;
                Logger.printException(() -> "Local edits on other profiles: could not read counts", malformed);
            }
            throw malformed;
        }
        cached = found;
        return found;
    }

    private static Parsed decode(String text) throws JSONException {
        if (text.isEmpty()) return new Parsed(text, Collections.emptyMap());
        if (text.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) throw new JSONException("Counts exceed limit");
        JSONObject root = new JSONObject(text);
        if (root.length() != 2 || !(root.get("schema") instanceof Integer) || root.getInt("schema") != 1) {
            throw new JSONException("Unknown counts schema");
        }
        JSONObject source = root.getJSONObject("profiles");
        if (source.length() > MAX_PROFILES) throw new JSONException("Too many profiles");
        Map<String, Profile> profiles = new LinkedHashMap<>();
        for (Iterator<String> ids = source.keys(); ids.hasNext();) {
            String uid = ids.next();
            if (!LocalProfileCounts.validUid(uid)) throw new JSONException("Invalid profile");
            JSONObject entry = source.getJSONObject(uid);
            EnumMap<Metric, Number> values = new EnumMap<>(Metric.class);
            EnumMap<Name, String> names = new EnumMap<>(Name.class);
            for (Iterator<String> keys = entry.keys(); keys.hasNext();) {
                String key = keys.next();
                Name name = null;
                for (Name candidate : Name.values()) if (candidate.key.equals(key)) name = candidate;
                if (name != null) {
                    Object raw = entry.get(key);
                    String clean = raw instanceof String ? cleanName(name, (String) raw) : "";
                    if (clean.isEmpty()) throw new JSONException("Invalid name");
                    names.put(name, clean);
                    continue;
                }
                Metric metric = null;
                for (Metric candidate : Metric.values()) if (candidate.key.equals(key)) metric = candidate;
                Object raw = entry.get(key);
                if (metric == null || !(raw instanceof Integer || raw instanceof Long)) {
                    throw new JSONException("Invalid count value");
                }
                try {
                    values.put(metric, LocalProfileCounts.parseValue(metric, raw.toString()));
                } catch (IllegalArgumentException invalid) {
                    throw new JSONException("Count outside range");
                }
            }
            profiles.put(uid, new Profile(values, names));
        }
        return new Parsed(text, Collections.unmodifiableMap(profiles));
    }

    // ---- pictures ----

    /** Where this profile's picture of this kind is kept, in TikTok's private files. */
    static File file(Context context, String uid, Picture kind) {
        return new File(new File(context.getFilesDir(), DIRECTORY), fileStem(uid) + "_" + kind.suffix);
    }

    /** The ID itself when it's a plain one, a digest of it otherwise, so it's always a safe file name. */
    static String fileStem(String uid) {
        if (uid.length() <= 64 && uid.matches("[0-9A-Za-z_-]+")) return uid;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(uid.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder("h");
            for (byte part : digest) hex.append(Character.forDigit((part >> 4) & 0xf, 16)).append(Character.forDigit(part & 0xf, 16));
            return hex.toString();
        } catch (NoSuchAlgorithmException missing) {
            return "h" + Integer.toHexString(uid.hashCode());
        }
    }

    public static boolean hasPicture(@Nullable Context context, @Nullable String uid, Picture kind) {
        return context != null && LocalProfileCounts.validUid(uid) && file(context, uid, kind).isFile();
    }

    /** A bounded, cropped avatar for a one-time preview. No profile or file is changed. */
    public static Bitmap prepareAvatar(InputStream in) throws IOException {
        return prepare(in, Picture.AVATAR).picture;
    }

    /** A picked picture made ready to keep, not kept yet. */
    public static final class Prepared {
        final Bitmap picture;
        final Picture kind;
        /** The picked file itself when it's an animated GIF or WebP profile picture, else null. */
        @Nullable final byte[] motion;

        Prepared(Bitmap picture, Picture kind, @Nullable byte[] motion) {
            this.picture = picture;
            this.kind = kind;
            this.motion = motion;
        }
    }

    /**
     * Reads the picked file whole and cuts it down: a centred square for a profile picture, the
     * whole picture at no more than {@link #COVER_SIDE} pixels long for a cover. Nothing is
     * written, so a file that isn't a picture changes nothing.
     */
    public static Prepared prepare(InputStream in, Picture kind) throws IOException {
        byte[] bytes;
        try (InputStream source = in) {
            bytes = CustomBadge.readAtMost(source, CustomBadge.MAX_BYTES);
        }
        if (bytes == null) throw new CustomBadge.Rejected(true, "over " + CustomBadge.MAX_BYTES + " bytes");
        Bitmap decoded = CustomBadge.decode(bytes, kind == Picture.AVATAR ? AVATAR_SIDE : COVER_SIDE / 2);
        if (decoded == null || decoded.getWidth() <= 0 || decoded.getHeight() <= 0) {
            throw new CustomBadge.Rejected(false, "not a picture");
        }
        int width = decoded.getWidth(), height = decoded.getHeight();
        Bitmap result;
        if (kind == Picture.AVATAR) {
            result = Bitmap.createBitmap(AVATAR_SIDE, AVATAR_SIDE, Bitmap.Config.ARGB_8888);
            int side = Math.min(width, height);
            Rect from = new Rect((width - side) / 2, (height - side) / 2, (width + side) / 2, (height + side) / 2);
            new Canvas(result).drawBitmap(decoded, from, new RectF(0, 0, AVATAR_SIDE, AVATAR_SIDE),
                    new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
        } else {
            float scale = Math.min(1f, (float) COVER_SIDE / Math.max(width, height));
            result = scale >= 1f ? decoded : Bitmap.createScaledBitmap(decoded,
                    Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale)), true);
        }
        byte[] motion = kind == Picture.AVATAR && bytes.length <= MOTION_MAX_BYTES && moves(bytes) ? bytes : null;
        return new Prepared(result, kind, motion);
    }

    /** Whether these bytes are a GIF with more than one frame or a WebP marked as animated. */
    static boolean moves(byte[] bytes) {
        if (bytes.length >= 21 && ascii(bytes, 0, "RIFF") && ascii(bytes, 8, "WEBP") && ascii(bytes, 12, "VP8X")) {
            return (bytes[20] & 0x02) != 0;
        }
        return (ascii(bytes, 0, "GIF87a") || ascii(bytes, 0, "GIF89a")) && gifFrames(bytes, 2) >= 2;
    }

    private static boolean ascii(byte[] bytes, int at, String text) {
        if (bytes.length < at + text.length()) return false;
        for (int index = 0; index < text.length(); index++) {
            if (bytes[at + index] != (byte) text.charAt(index)) return false;
        }
        return true;
    }

    /** The GIF's frame count, stopping at {@code enough}. A damaged file counts what it got through. */
    static int gifFrames(byte[] bytes, int enough) {
        if (bytes.length < 13) return 0;
        int at = 13;
        if ((bytes[10] & 0x80) != 0) at += 3 << ((bytes[10] & 0x07) + 1);
        int frames = 0;
        while (at < bytes.length && frames < enough) {
            int block = bytes[at] & 0xff;
            if (block == 0x3b) break;
            if (block == 0x21) {
                at = skipSubBlocks(bytes, at + 2);
            } else if (block == 0x2c) {
                if (at + 10 > bytes.length) break;
                int packed = bytes[at + 9] & 0xff;
                at += 10;
                if ((packed & 0x80) != 0) at += 3 << ((packed & 0x07) + 1);
                at = skipSubBlocks(bytes, at + 1);
                if (at > bytes.length) break;
                frames++;
            } else {
                break;
            }
        }
        return frames;
    }

    private static int skipSubBlocks(byte[] bytes, int at) {
        while (at < bytes.length) {
            int size = bytes[at] & 0xff;
            at += 1 + size;
            if (size == 0) return at;
        }
        return bytes.length + 1;
    }

    /** Keeps the prepared picture for this profile in place of an older one, and shows it. */
    public static void keep(Context context, String uid, Prepared prepared) throws IOException {
        if (!LocalProfileCounts.validUid(uid)) throw new IOException("No profile to keep a picture for");
        write(file(context, uid, prepared.kind), prepared, false);
        if (prepared.kind == Picture.COVER) coversKept = Boolean.TRUE;
        refresh(uid);
    }

    // ---- your own names and picture (#814) ----

    /** Whether a name on this account's profile can be one kept here: someone else's, or yours. */
    static boolean nameable(@Nullable String uid) {
        return otherAccount(uid) || myAccount(uid);
    }

    /** True when any of your accounts has a name kept, so a screen can skip the account read. */
    public static boolean hasMyNames() {
        return !Settings.MY_PROFILE_NAMES.savedValue().isEmpty();
    }

    /** The name you picked for your own account, or null for TikTok's or anyone else's. */
    @Nullable public static String myName(@Nullable String uid, Name which) {
        if (!hasMyNames() || !myAccount(uid)) return null;
        String mine = myNameValue(uid, which);
        return mine.isEmpty() ? null : mine;
    }

    /** What your own name field starts with: the name kept for this account, or empty for TikTok's. */
    public static String myNameValue(String uid, Name which) {
        try {
            Profile profile = myNames().get(uid);
            String value = profile == null ? null : profile.names.get(which);
            return value == null ? "" : value;
        } catch (JSONException malformed) {
            return "";
        }
    }

    /**
     * Keeps the names your own profile shows on this phone. They're apart from the ones kept for
     * other profiles, like your picture, so signing in to an account you once edited shows its
     * real name. An empty one is TikTok's again, at once where it's on screen.
     */
    public static SaveResult saveMyNames(String uid, Map<Name, String> names) {
        if (!LocalProfileCounts.validUid(uid) || !uid.equals(SignedInUser.id())) return SaveResult.ACCOUNT_CHANGED;
        EnumMap<Name, String> kept = new EnumMap<>(Name.class);
        for (Name which : Name.values()) {
            String clean = cleanName(which, names.get(which));
            if (!clean.isEmpty()) kept.put(which, clean);
        }
        synchronized (Setting.class) {
            try {
                Map<String, Profile> profiles;
                try {
                    profiles = new LinkedHashMap<>(myNames());
                } catch (JSONException malformed) {
                    profiles = new LinkedHashMap<>();
                }
                profiles.remove(uid);
                if (!kept.isEmpty()) profiles.put(uid, new Profile(new EnumMap<>(Metric.class), kept));
                if (!Settings.MY_PROFILE_NAMES.save(encode(profiles))) return SaveResult.FAILED;
            } catch (JSONException malformed) {
                Logger.printException(() -> "Local edits on other profiles: could not save your names", malformed);
                return SaveResult.FAILED;
            }
        }
        Utils.runOnMainThread(() -> LocalOtherProfileNames.refresh(uid));
        return SaveResult.SAVED;
    }

    private static Map<String, Profile> myNames() throws JSONException {
        String text = Settings.MY_PROFILE_NAMES.savedValue();
        Parsed found = cachedMine;
        if (found == null || !found.text.equals(text)) cachedMine = found = decode(text);
        return found.profiles;
    }

    /**
     * Your own account: the signed-in one, with the profile patch in and Hushfeed not paused. The
     * picture you picked for it shows only then.
     */
    static boolean myAccount(@Nullable String uid) {
        return SettingsStatus.followStatusEnabled && !Setting.isPaused()
                && LocalProfileCounts.validUid(uid) && uid.equals(SignedInUser.id());
    }

    /**
     * Where the picture you picked for your own profile is kept. Apart from the pictures kept for
     * other profiles, so an account you once edited from another one keeps its own photo when you
     * sign in to it.
     */
    static File myFile(Context context, String uid) {
        return new File(new File(context.getFilesDir(), DIRECTORY), "mine_" + fileStem(uid) + "_" + Picture.AVATAR.suffix);
    }

    /** Whether the signed-in account has a picture picked for it on this phone. */
    public static boolean hasMyPicture(@Nullable Context context) {
        String uid = SignedInUser.id();
        return context != null && LocalProfileCounts.validUid(uid) && myFile(context, uid).isFile();
    }

    /** Keeps the prepared picture as this account's own profile photo on this phone, and shows it. Nothing is uploaded. */
    public static void keepMine(Context context, String uid, Prepared prepared) throws IOException {
        if (!LocalProfileCounts.validUid(uid) || prepared.kind != Picture.AVATAR) {
            throw new IOException("No profile to keep a picture for");
        }
        write(myFile(context, uid), prepared, true);
        refresh(uid);
    }

    /** Deletes the picture picked for the signed-in account, so TikTok's shows again. False when there was none. */
    public static boolean removeMine(@Nullable Context context) {
        String uid = SignedInUser.id();
        if (context == null || !LocalProfileCounts.validUid(uid)) return false;
        File kept = myFile(context, uid);
        synchronized (PICTURES) {
            PICTURES.remove(kept.getPath());
        }
        boolean removed = kept.isFile() && kept.delete();
        File motion = motionFile(kept);
        if (motion.isFile() && !motion.delete()) motion.deleteOnExit();
        refresh(uid);
        return removed;
    }

    /** Where the animated file of a kept profile picture sits, next to its still (D#816). */
    static File motionFile(File kept) {
        return new File(kept.getPath() + ".anim");
    }

    private static void write(File target, Prepared prepared, boolean withMotion) throws IOException {
        File folder = target.getParentFile();
        if (folder == null || !folder.mkdirs() && !folder.isDirectory()) throw new IOException("No folder for pictures");
        // The animated file goes first, so a still that changed always has its own beside it.
        byte[] motion = withMotion ? prepared.motion : null;
        File motionTarget = motionFile(target);
        if (motion != null) {
            File motionTemp = new File(motionTarget.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(motionTemp)) {
                out.write(motion);
                out.getFD().sync();
            } catch (IOException failure) {
                if (!motionTemp.delete()) motionTemp.deleteOnExit();
                throw failure;
            }
            if (!motionTemp.renameTo(motionTarget)) {
                if (!motionTemp.delete()) motionTemp.deleteOnExit();
                throw new IOException("Could not keep the picture");
            }
        } else if (motionTarget.exists() && !motionTarget.delete()) {
            throw new IOException("Could not replace the picture");
        }
        File temp = new File(target.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temp)) {
            boolean written = prepared.kind == Picture.AVATAR
                    ? prepared.picture.compress(Bitmap.CompressFormat.PNG, 100, out)
                    : prepared.picture.compress(Bitmap.CompressFormat.JPEG, 90, out);
            if (!written) throw new IOException("Picture encode failed");
            out.getFD().sync();
        } catch (IOException failure) {
            if (!temp.delete()) temp.deleteOnExit();
            throw failure;
        }
        if (!temp.renameTo(target)) {
            if (!temp.delete()) temp.deleteOnExit();
            throw new IOException("Could not keep the picture");
        }
        synchronized (PICTURES) {
            PICTURES.put(target.getPath(), new Kept(prepared.picture, motion, target.lastModified(), target.length()));
            trimPictures();
        }
    }

    /**
     * Puts this profile back to TikTok's values: forgets its counts and deletes its pictures.
     * True when nothing of it is left.
     */
    public static boolean reset(@Nullable Context context, String uid) {
        if (!LocalProfileCounts.validUid(uid)) return false;
        boolean counts = saveProfile(uid, emptyFields(), new EnumMap<>(Name.class)) == SaveResult.SAVED;
        boolean pictures = true;
        if (context != null) {
            for (Picture kind : Picture.values()) {
                File kept = file(context, uid, kind);
                synchronized (PICTURES) {
                    PICTURES.remove(kept.getPath());
                }
                if (kept.exists() && !kept.delete()) pictures = false;
            }
            coversKept = null;
        }
        refresh(uid);
        return counts && pictures;
    }

    private static Map<Metric, String> emptyFields() {
        EnumMap<Metric, String> fields = new EnumMap<>(Metric.class);
        for (Metric metric : Metric.values()) fields.put(metric, "");
        return fields;
    }

    private static final class Kept {
        final Bitmap bitmap;
        /** The animated file beside the still, for your own profile photo only. */
        @Nullable final byte[] motion;
        final long modified, length;

        Kept(Bitmap bitmap, @Nullable byte[] motion, long modified, long length) {
            this.bitmap = bitmap;
            this.motion = motion;
            this.modified = modified;
            this.length = length;
        }
    }

    /** The kept picture already in memory, or null when it has to be read first. */
    @Nullable private static Kept inMemory(File kept) {
        synchronized (PICTURES) {
            Kept found = PICTURES.get(kept.getPath());
            if (found == null) return null;
            if (found.modified == kept.lastModified() && found.length == kept.length()) return found;
            PICTURES.remove(kept.getPath());
            return null;
        }
    }

    @Nullable private static Kept read(File kept) {
        if (!kept.isFile()) return null;
        try {
            Bitmap bitmap = BitmapFactory.decodeFile(kept.getPath());
            if (bitmap == null) return null;
            Kept found = new Kept(bitmap, readMotion(kept), kept.lastModified(), kept.length());
            synchronized (PICTURES) {
                PICTURES.put(kept.getPath(), found);
                trimPictures();
            }
            return found;
        } catch (RuntimeException | OutOfMemoryError failure) {
            Logger.printException(() -> "Local edits on other profiles: could not read a picture", failure);
            return null;
        }
    }

    /** The animated file beside a kept still, or null when there's none or it can't be read. */
    @Nullable private static byte[] readMotion(File kept) {
        File motion = motionFile(kept);
        if (!motion.isFile()) return null;
        try (FileInputStream in = new FileInputStream(motion)) {
            byte[] bytes = CustomBadge.readAtMost(in, MOTION_MAX_BYTES);
            return bytes != null && moves(bytes) ? bytes : null;
        } catch (IOException failure) {
            Logger.printDebug(() -> "Local edits on other profiles: no animated picture: " + failure);
            return null;
        }
    }

    private static void trimPictures() {
        Iterator<String> oldest = PICTURES.keySet().iterator();
        while (PICTURES.size() > CACHED_PICTURES && oldest.hasNext()) {
            oldest.next();
            oldest.remove();
        }
    }

    // ---- hooks ----

    /** TikTok's media type for a picture background, as User's profile background fields carry it. */
    static final int PICTURE_BACKGROUND = 1;

    /**
     * From User's getProfileBackgroundMediaType (#549). A profile with a cover kept here reads as
     * one with a picture background, so TikTok lays its header out with a banner even for an
     * account that never set one, and the picture background bind ({@link #onCover}) draws the
     * cover there. TikTok's own value otherwise. Never throws.
     */
    public static int coverMediaType(Object user, int original) {
        return keptCover(user) != null ? PICTURE_BACKGROUND : original;
    }

    /**
     * From User's getProfileBackgroundImageUrlList: the kept cover's file in place of TikTok's
     * addresses, so the background TikTok loads is the cover too. Its time is in the address, so
     * a newly picked cover isn't taken from TikTok's image cache. TikTok's list otherwise. Never
     * throws.
     */
    public static List<?> coverImages(Object user, List<?> original) {
        try {
            File kept = keptCover(user);
            if (kept == null) return original;
            List<String> local = new ArrayList<>(1);
            local.add(pictureAddress(kept));
            return local;
        } catch (Throwable error) {
            return original;
        }
    }

    /** A kept picture's file with its time in the address, so a newly picked one isn't taken from TikTok's image cache. */
    static String pictureAddress(File kept) {
        return android.net.Uri.fromFile(kept).buildUpon()
                .appendQueryParameter("t", String.valueOf(kept.lastModified())).build().toString();
    }

    /** The slot TikTok's profile root shows a background in, and the name its component goes by. */
    static final String BACKGROUND_SLOT = "profile_background";
    /** Backgrounds made of kept covers, by the cover's path, so each bind of a profile gets the same one. */
    private static final LinkedHashMap<String, Banner> BANNERS = new LinkedHashMap<>(16, 0.75f, true);
    private static volatile java.lang.reflect.Method jsonRead;

    private static final class Banner {
        final long modified, length;
        final Object components;

        Banner(long modified, long length, Object components) {
            this.modified = modified;
            this.length = length;
            this.components = components;
        }
    }

    /**
     * From the profile root's slot reader (ProfileRootBaseComponent) as it answers the
     * profile_background slot (#599): the profile's ProfileUser, the background components TikTok
     * has for it, TikTok's ProfileComponents class and its JSON reader. On 48.4.2 someone else's
     * profile comes from the server with no background at all, so TikTok never built one there and
     * {@link #onCover} never ran. With a cover kept for that account, this hands back a picture
     * background made of the cover's file, read by TikTok's own reader the way the server's would
     * be, so TikTok builds its banner and the cover bind draws the cover in it. TikTok's model isn't
     * changed, and a background the account set itself is kept (the cover is drawn over it). Never
     * throws.
     */
    @Nullable
    public static Object coverComponents(@Nullable Object profile, @Nullable Object current,
                                         @Nullable Class<?> type, @Nullable Class<?> reader) {
        try {
            HookStatus.bound(FAMILY, "cover slot");
            if (current != null) return current;
            Context context = Utils.getContext();
            if (profile == null || type == null || reader == null || context == null || !enabled()) return null;
            Object common = Reflect.property(profile, "getCommon", "common");
            Object info = Reflect.property(common, "getUserProfileInfo", "userProfileInfo");
            String uid = Reflect.string(info, "getUid", "uid");
            if (!otherAccount(uid)) return null;
            File kept = file(context, uid, Picture.COVER);
            if (!kept.isFile()) return null;
            long modified = kept.lastModified(), length = kept.length();
            synchronized (BANNERS) {
                Banner known = BANNERS.get(kept.getPath());
                if (known != null && known.modified == modified && known.length == length
                        && type.isInstance(known.components)) {
                    return known.components;
                }
            }
            java.lang.reflect.Method read = jsonReader(reader);
            if (read == null) {
                Logger.printDebug(() -> "Local edits on other profiles: TikTok's JSON reader has no (String, Class) read, so a kept cover can't make a banner");
                return null;
            }
            Object made = read.invoke(null, bannerJson(pictureAddress(kept)), type);
            if (!type.isInstance(made)) {
                Logger.printDebug(() -> "Local edits on other profiles: TikTok's JSON reader made no background of a kept cover");
                return null;
            }
            synchronized (BANNERS) {
                BANNERS.put(kept.getPath(), new Banner(modified, length, made));
                Iterator<String> oldest = BANNERS.keySet().iterator();
                while (BANNERS.size() > CACHED_PICTURES && oldest.hasNext()) {
                    oldest.next();
                    oldest.remove();
                }
            }
            Logger.printDebug(() -> "Local edits on other profiles: a kept cover stands in for a profile with no background of its own");
            return made;
        } catch (Throwable error) {
            Logger.printException(() -> "Local edits on other profiles: could not make a banner of a kept cover", error);
            return current;
        }
    }

    /** A picture background as TikTok's server sends one in a profile's profile_background, made of this address. */
    static String bannerJson(String address) throws JSONException {
        JSONObject picture = new JSONObject()
                .put("media_type", PICTURE_BACKGROUND)
                .put("image_url_list", new JSONArray().put(address));
        JSONObject data = new JSONObject()
                .put("profile_bg_info", picture)
                .put("auto_play", false)
                .put("need_guide", false);
        return new JSONObject()
                .put("component_id", BACKGROUND_SLOT)
                .put("name", BACKGROUND_SLOT)
                .put("biz_data", data)
                .toString();
    }

    /** The reader's one static {@code (String, Class) -> Object} method, or null when there isn't exactly one. */
    @Nullable
    static java.lang.reflect.Method jsonReader(Class<?> reader) {
        java.lang.reflect.Method known = jsonRead;
        if (known != null && known.getDeclaringClass() == reader) return known;
        java.lang.reflect.Method found = null;
        for (java.lang.reflect.Method method : reader.getDeclaredMethods()) {
            Class<?>[] parameters = method.getParameterTypes();
            if (!java.lang.reflect.Modifier.isStatic(method.getModifiers()) || method.getReturnType() != Object.class
                    || parameters.length != 2 || parameters[0] != String.class || parameters[1] != Class.class) {
                continue;
            }
            if (found != null) return null;
            found = method;
        }
        if (found == null) return null;
        found.setAccessible(true);
        jsonRead = found;
        return found;
    }

    /** The cover kept for this User's account while the switch is on, or null. */
    @Nullable
    static File keptCover(@Nullable Object user) {
        try {
            // Settings can't load before the application context exists.
            Context context = Utils.getContext();
            if (user == null || context == null || !enabled()) return null;
            String uid = Reflect.string(user, "getUid", "uid");
            if (!otherAccount(uid)) return null;
            File kept = file(context, uid, Picture.COVER);
            return kept.isFile() ? kept : null;
        } catch (Throwable error) {
            return null;
        }
    }

    /** Whether any profile has a cover kept here, or null until the folder is read again. */
    private static volatile Boolean coversKept;

    /**
     * True while the switch is on and a cover is kept here for some profile. Profile background
     * opens TikTok's background gate for profiles on this, so a kept cover shows on accounts
     * TikTok hasn't put in its background test. The folder is read once, then again after a
     * cover is kept or a profile is put back. Never throws.
     */
    public static boolean anyCoverKept() {
        try {
            Context context = Utils.getContext();
            if (context == null || !enabled()) return false;
            Boolean known = coversKept;
            if (known == null) {
                String[] names = new File(context.getFilesDir(), DIRECTORY).list();
                boolean found = false;
                String suffix = "_" + Picture.COVER.suffix;
                if (names != null) {
                    for (String name : names) {
                        if (name.endsWith(suffix)) {
                            found = true;
                            break;
                        }
                    }
                }
                known = found;
                coversKept = known;
            }
            return known;
        } catch (Throwable error) {
            return false;
        }
    }

    /**
     * From the bind of the avatar at the top of a profile (ProfileAvatarAssem), with its
     * AvatarComponentView and the profile's User. Never throws.
     *
     * <p>The picture goes on the AvatarComponentView itself and finds the avatar it shows each
     * time it draws ({@link #shownAvatar}). Its getRealAvatarView names the social avatar layer
     * whenever that layer is visible, and on 48.0.2 the layer sits there empty with no size, so
     * a picture worn by it had nowhere to draw.
     */
    public static void onHeaderAvatar(View avatar, Object user) {
        try {
            if (avatar == null) return;
            HookStatus.bound(FAMILY, "avatar bind");
            String uid = Reflect.string(user, "getUid", "uid");
            ProfilePhotoPlus.bound(avatar, uid);
            show(avatar, uid, Picture.AVATAR);
        } catch (Throwable error) {
            Logger.printException(() -> "Local edits on other profiles: could not reach the avatar", error);
        }
    }

    /**
     * From the bind of a profile's picture background (ProfileBackgroundComponent), with the
     * image view the background loads into and the profile's common info. Never throws.
     */
    public static void onCover(View image, Object commonInfo) {
        try {
            if (image == null) return;
            HookStatus.bound(FAMILY, "cover bind");
            Object profile = Reflect.property(commonInfo, "getUserProfileInfo", "userProfileInfo");
            show(image, Reflect.string(profile, "getUid", "uid"), Picture.COVER);
        } catch (Throwable error) {
            Logger.printException(() -> "Local edits on other profiles: could not reach the cover", error);
        }
    }

    /**
     * From the full-size picture a tap on a profile's avatar opens (EnlargeAvatarActivity and its
     * newer EnlargeAvatarOptActivity, #599), once the screen is showing: its AvatarComponentView
     * and the User it shows. Never throws.
     */
    public static void onEnlargedAvatar(View avatar, Object user) {
        try {
            if (avatar == null) return;
            HookStatus.bound(FAMILY, "full-size avatar");
            show(avatar, Reflect.string(user, "getUid", "uid"), Picture.AVATAR);
        } catch (Throwable error) {
            Logger.printException(() -> "Local edits on other profiles: could not reach the full-size picture", error);
        }
    }

    /**
     * From a message avatar's load (#599), the small round picture of an Inbox row, a chat's top
     * bar and each message: the view TikTok's loader draws into and the account it loads, or null
     * for a group's picture, which takes ours off a reused row. Never throws.
     */
    public static void onMessageAvatar(Object view, @Nullable String uid) {
        try {
            if (!(view instanceof View)) return;
            HookStatus.bound(FAMILY, "message avatar");
            show((View) view, uid, Picture.AVATAR);
        } catch (Throwable error) {
            Logger.printException(() -> "Local edits on other profiles: could not reach a message avatar", error);
        }
    }

    /**
     * From a message avatar's load that names no account (a group's picture, or one loaded by its
     * address alone): takes ours off the view, since the loader may have shown someone's before.
     * Never throws.
     */
    public static void onAccountlessAvatar(Object view) {
        onMessageAvatar(view, null);
    }

    /**
     * From the chat's top bar when the other account blocked you (#599): its AvatarComponentView
     * and the chat's IMUser, just before TikTok puts its "Account not found" picture there. No
     * avatar loader runs for that chat, so {@link #onMessageAvatar} never sees it. Never throws.
     */
    public static void onBlockedChatAvatar(Object view, Object user) {
        try {
            if (!(view instanceof View)) return;
            HookStatus.bound(FAMILY, "blocked chat avatar");
            show((View) view, Reflect.string(user, "getUid", "uid"), Picture.AVATAR);
        } catch (Throwable error) {
            Logger.printException(() -> "Local edits on other profiles: could not reach a blocked chat's avatar", error);
        }
    }

    /**
     * From the bar over a video someone sent you in a chat (VideoExposeSharerInformationVM, #599),
     * as TikTok builds its state: the video's sharer, TikTok's nickname for them and their avatar
     * thumb. With a picture kept for that account, hands back a copy of the avatar's model whose
     * only address is the kept file, so the bar loads that. The sharer's own model isn't changed.
     * TikTok's avatar otherwise, and when the nickname shows the sharer isn't the one the bar was
     * handed. Never throws.
     */
    @Nullable
    public static Object sharerAvatar(@Nullable Object sharer, @Nullable String nickname, @Nullable Object avatar) {
        try {
            HookStatus.bound(FAMILY, "sharer avatar");
            Context context = Utils.getContext();
            if (sharer == null || avatar == null || context == null || !enabled()) return avatar;
            if (!java.util.Objects.equals(Reflect.string(sharer, "getNickname", "nickname"), nickname)) return avatar;
            String uid = Reflect.string(sharer, "getUid", "uid");
            if (!otherAccount(uid)) return avatar;
            File kept = file(context, uid, Picture.AVATAR);
            if (!kept.isFile()) return avatar;
            return pointedAt(avatar, pictureAddress(kept));
        } catch (Throwable error) {
            Logger.printException(() -> "Local edits on other profiles: could not show a sharer's picture", error);
            return avatar;
        }
    }

    /** A new picture model of {@code model}'s own class whose one address is {@code address}. */
    static Object pointedAt(Object model, String address) throws ReflectiveOperationException {
        Class<?> type = model.getClass();
        java.lang.reflect.Constructor<?> maker = type.getDeclaredConstructor();
        maker.setAccessible(true);
        Object made = maker.newInstance();
        List<String> addresses = new ArrayList<>(1);
        addresses.add(address);
        type.getMethod("setUrlList", List.class).invoke(made, addresses);
        type.getMethod("setUri", String.class).invoke(made, address);
        type.getMethod("setUrlKey", String.class).invoke(made, address);
        return made;
    }

    private static final class Shown {
        final String uid;
        final Picture kind;

        Shown(String uid, Picture kind) {
            this.uid = uid;
            this.kind = kind;
        }
    }

    /** Drawn once, only when requested. No file, model or upload is involved (#622). */
    private static final class Placeholder {
        static final Bitmap AVATAR = draw();

        private static Bitmap draw() {
            Bitmap bitmap = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(0xff616974);
            Canvas canvas = new Canvas(bitmap);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(0xffe4e8ed);
            canvas.drawCircle(80, 59, 29, paint);
            canvas.drawOval(24, 98, 136, 192, paint);
            return bitmap;
        }
    }

    private static boolean hideMyPhoto(View target, @Nullable String uid, Picture kind) {
        if (kind != Picture.AVATAR || !LocalProfileAppearance.ownProfile(uid, Settings.HIDE_MY_PROFILE_PHOTO)) {
            return false;
        }
        wear(target, Placeholder.AVATAR, null, kind);
        return true;
    }

    /** Changing the switch also updates the profile already open under Settings. */
    public static void refreshMyPhoto() {
        String uid = SignedInUser.id();
        if (LocalProfileCounts.validUid(uid)) refresh(uid);
    }

    /** Draws the kept picture over {@code target}, or takes ours off when there's none to show. */
    static void show(View target, @Nullable String uid, Picture kind) {
        synchronized (SHOWN) {
            if (uid == null) SHOWN.remove(target);
            else SHOWN.put(target, new Shown(uid, kind));
        }
        Context context = target.getContext();
        File kept = context == null ? null : keptFor(context, uid, kind);
        if (kept == null) {
            if (!hideMyPhoto(target, uid, kind)) clear(target);
            return;
        }
        Kept ready = inMemory(kept);
        if (ready != null) {
            wear(target, ready.bitmap, ready.motion, kind);
            return;
        }
        boolean queued = Utils.runOnBackgroundThread(() -> {
            Kept read = read(kept);
            // The main thread's own queue: a view's post waits for an attach that a bind ahead of
            // the screen may never get.
            Utils.runOnMainThread(() -> {
                if (!stillShowing(target, uid, kind)) return;
                if (read != null && kept.equals(keptFor(context, uid, kind))) wear(target, read.bitmap, read.motion, kind);
                else if (!hideMyPhoto(target, uid, kind)) clear(target);
            });
        });
        if (!queued && !hideMyPhoto(target, uid, kind)) clear(target);
    }

    /**
     * The kept picture a view bound to this account shows, or null for TikTok's own (or the
     * placeholder). Your own account shows only the picture you picked for it (#814), and that
     * takes the placeholder's place. Someone else's shows its kept one while Local edits is on.
     */
    @Nullable private static File keptFor(Context context, @Nullable String uid, Picture kind) {
        if (uid == null) return null;
        File kept;
        if (myAccount(uid)) {
            if (kind != Picture.AVATAR) return null;
            kept = myFile(context, uid);
        } else if (enabled() && otherAccount(uid)) {
            kept = file(context, uid, kind);
        } else {
            return null;
        }
        return kept.isFile() ? kept : null;
    }

    private static boolean stillShowing(View target, String uid, Picture kind) {
        synchronized (SHOWN) {
            Shown shown = SHOWN.get(target);
            return shown != null && shown.kind == kind && shown.uid.equals(uid);
        }
    }

    private static void wear(View target, Bitmap bitmap, @Nullable byte[] motion, Picture kind) {
        Drawable current = target.getForeground();
        if (current instanceof Overlay && ((Overlay) current).owner != null) {
            // Put there for the avatar view around it. This one is bound on its own now.
            ((Overlay) current).owner.takeOff();
            current = target.getForeground();
        }
        if (current instanceof Overlay) {
            if (((Overlay) current).bitmap == bitmap) return;
            ((Overlay) current).takeOff();
        } else {
            synchronized (ORIGINAL) {
                ORIGINAL.put(target, current);
            }
        }
        target.setForeground(new Overlay(bitmap, kind == Picture.AVATAR ? motion : null, kind == Picture.AVATAR));
        HookStatus.bound(FAMILY, kind == Picture.AVATAR ? "avatar shown" : "cover shown");
    }

    private static void clear(View target) {
        Drawable current = target.getForeground();
        if (!(current instanceof Overlay) || ((Overlay) current).owner != null) return;
        ((Overlay) current).takeOff();
        Drawable original;
        synchronized (ORIGINAL) {
            original = ORIGINAL.remove(target);
        }
        target.setForeground(original);
    }

    /** Shows a saved or reset picture on the views bound to that profile right away. */
    static void refresh(String uid) {
        List<View> bound = new ArrayList<>();
        List<Picture> kinds = new ArrayList<>();
        synchronized (SHOWN) {
            for (Map.Entry<View, Shown> entry : SHOWN.entrySet()) {
                if (entry.getValue().uid.equals(uid)) {
                    bound.add(entry.getKey());
                    kinds.add(entry.getValue().kind);
                }
            }
        }
        for (int index = 0; index < bound.size(); index++) {
            View view = bound.get(index);
            Picture kind = kinds.get(index);
            Utils.runOnMainThread(() -> {
                if (stillShowing(view, uid, kind)) show(view, uid, kind);
            });
        }
    }

    /**
     * Whether a cover kept for this profile still waits for the profile to open again (#600): one
     * is kept, and no picture background of that profile is on screen to show it. TikTok lays the
     * header out with a banner only for a profile that had one when it opened.
     */
    static boolean coverWaits(@Nullable Context context, String uid) {
        if (context == null || !hasPicture(context, uid, Picture.COVER)) return false;
        synchronized (SHOWN) {
            for (Map.Entry<View, Shown> entry : SHOWN.entrySet()) {
                Shown shown = entry.getValue();
                View view = entry.getKey();
                if (view != null && shown.kind == Picture.COVER && shown.uid.equals(uid) && view.isAttachedToWindow()) {
                    return false;
                }
            }
        }
        return true;
    }

    /** What an AvatarComponentView names its avatars by, the one TikTok shows first. */
    private static final String[] AVATAR_GETTERS = {"getRealAvatarView", "getAvatar"};

    /**
     * The avatar {@code host} shows now: the one its getRealAvatarView names, then its plain
     * avatar, each only while it's showing with a size, then the largest picture showing in it.
     * Null when nothing in it shows.
     */
    @Nullable static View shownAvatar(ViewGroup host) {
        for (String getter : AVATAR_GETTERS) {
            Object view = Reflect.invoke(host, getter);
            if (view instanceof View && placeIn(host, (View) view, null)) return (View) view;
        }
        return largestPicture(host, host, null);
    }

    @Nullable private static View largestPicture(ViewGroup host, ViewGroup group, @Nullable View best) {
        for (int index = 0; index < group.getChildCount(); index++) {
            View child = group.getChildAt(index);
            if (child instanceof ViewGroup) {
                best = largestPicture(host, (ViewGroup) child, best);
            } else if (child instanceof ImageView && placeIn(host, child, null) && (best == null
                    || (long) child.getWidth() * child.getHeight() > (long) best.getWidth() * best.getHeight())) {
                best = child;
            }
        }
        return best;
    }

    /**
     * Whether {@code view} shows inside {@code host} with a size, everything between them
     * visible, and if so its place in {@code host}'s drawing into {@code out}.
     */
    static boolean placeIn(ViewGroup host, View view, @Nullable Rect out) {
        if (view.getWidth() <= 0 || view.getHeight() <= 0) return false;
        int left = 0, top = 0;
        View walk = view;
        while (walk != host) {
            if (walk.getVisibility() != View.VISIBLE || walk.getAlpha() <= 0f) return false;
            left += walk.getLeft() + Math.round(walk.getTranslationX());
            top += walk.getTop() + Math.round(walk.getTranslationY());
            ViewParent parent = walk.getParent();
            if (!(parent instanceof View)) return false;
            walk = (View) parent;
            // The host's own scroll moves its foreground with its children, so only the views between count.
            if (walk != host) {
                left -= walk.getScrollX();
                top -= walk.getScrollY();
            }
        }
        if (out != null) out.set(left, top, left + view.getWidth(), top + view.getHeight());
        return true;
    }

    /**
     * The picture filling its bounds, cropped from the centre, round for a profile picture. Worn
     * by a whole avatar view, a profile picture goes on the avatar showing in it instead, so what
     * TikTok draws above that avatar (your own profile's "+") stays on top (#783). Until it's
     * there, and wherever it can't go, it's drawn from here over the avatar's place. An animated
     * GIF or WebP picked as your own photo moves on Android 9 and up while animations are on
     * (D#816); the still shows until it's decoded, and wherever it can't move.
     */
    static final class Overlay extends Drawable {
        final Bitmap bitmap;
        @Nullable final byte[] motion;
        final boolean round;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final BitmapShader shader;
        private final Matrix matrix = new Matrix();
        private final Rect area = new Rect();
        private boolean placed;
        /** The avatar view's picture this one was put on the avatar for, null for a view bound itself. */
        @Nullable final Overlay owner;
        /** The avatar wearing {@link #onAvatar} for this one, and the foreground it had before. */
        @Nullable private View avatar;
        @Nullable private Overlay onAvatar;
        @Nullable private Drawable before;
        private boolean moving;
        /** The decoded animation, once it's ready, and whether it was asked for. */
        @Nullable private Drawable animation;
        private boolean animationAsked;
        private final Path circle = new Path();
        private final RectF oval = new RectF();
        /** Held here, since a drawable keeps its callback only weakly. */
        private final Callback relay = new Callback() {
            @Override public void invalidateDrawable(@NonNull Drawable who) {
                invalidateSelf();
            }

            @Override public void scheduleDrawable(@NonNull Drawable who, @NonNull Runnable what, long when) {
                scheduleSelf(what, when);
            }

            @Override public void unscheduleDrawable(@NonNull Drawable who, @NonNull Runnable what) {
                unscheduleSelf(what);
            }
        };

        Overlay(Bitmap bitmap, @Nullable byte[] motion, boolean round) {
            this(bitmap, motion, round, null);
        }

        private Overlay(Bitmap bitmap, @Nullable byte[] motion, boolean round, @Nullable Overlay owner) {
            this.bitmap = bitmap;
            this.motion = motion;
            this.round = round;
            this.owner = owner;
            shader = new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            paint.setShader(shader);
        }

        /** Whether {@code shown} already wears the picture, put there from here or bound on its own. */
        private boolean wornBy(View shown) {
            Drawable current = shown.getForeground();
            return current != null && (current == onAvatar
                    || current instanceof Overlay && ((Overlay) current).bitmap == bitmap);
        }

        /** Moves the picture onto the avatar {@code host} shows now, off the one it showed before. */
        private void moveOnto(ViewGroup host) {
            moving = false;
            if (host.getForeground() != this) return;
            View shown = shownAvatar(host);
            if (shown != null && shown == avatar && wornBy(shown)) return;
            takeOff();
            // An avatar bound on its own keeps what it was given.
            if (shown == null || shown.getForeground() instanceof Overlay) return;
            avatar = shown;
            before = shown.getForeground();
            onAvatar = new Overlay(bitmap, motion, round, this);
            shown.setForeground(onAvatar);
            invalidateSelf();
        }

        /** Gives the avatar its own foreground back, unless TikTok already set another. */
        void takeOff() {
            if (avatar != null && avatar.getForeground() == onAvatar) avatar.setForeground(before);
            avatar = null;
            onAvatar = null;
            before = null;
        }

        /**
         * Where to draw: the avatar showing in the view this covers, or this drawable's bounds.
         * Null when there's nothing to draw here, the avatar wearing the picture itself included.
         */
        @Nullable private Rect area() {
            Callback callback = getCallback();
            if (!round || owner != null || !(callback instanceof ViewGroup)) return getBounds();
            ViewGroup host = (ViewGroup) callback;
            View shown = shownAvatar(host);
            boolean worn = shown != null && wornBy(shown);
            if (!moving && (avatar != null && avatar != shown || shown != null && !worn)) {
                // After this frame: a view's foreground can't change while it's being drawn. The
                // main thread's own queue, since a view's post waits for an attach.
                moving = true;
                Utils.runOnMainThread(() -> moveOnto(host));
            }
            if (shown == null || worn || !placeIn(host, shown, area)) return null;
            if (!placed) {
                placed = true;
                Logger.printDebug(() -> "Local edits on other profiles: the picture covers "
                        + shown.getClass().getName() + " " + area.toShortString() + " in "
                        + host.getClass().getName() + " " + host.getWidth() + "x" + host.getHeight());
            }
            return area;
        }

        @Override public void draw(@NonNull Canvas canvas) {
            Rect bounds = area();
            if (bounds == null || bounds.isEmpty() || bitmap.getWidth() <= 0 || bitmap.getHeight() <= 0) return;
            Drawable moving = animation;
            if (moving != null && drawMoving(canvas, bounds, moving)) return;
            if (motion != null && !animationAsked) askForAnimation();
            float scale = Math.max((float) bounds.width() / bitmap.getWidth(), (float) bounds.height() / bitmap.getHeight());
            matrix.setScale(scale, scale);
            matrix.postTranslate(bounds.left + (bounds.width() - bitmap.getWidth() * scale) / 2f,
                    bounds.top + (bounds.height() - bitmap.getHeight() * scale) / 2f);
            shader.setLocalMatrix(matrix);
            if (round) {
                canvas.drawCircle(bounds.exactCenterX(), bounds.exactCenterY(),
                        Math.min(bounds.width(), bounds.height()) / 2f, paint);
            } else {
                canvas.drawRect(bounds, paint);
            }
        }

        /** Draws the animation cropped from the centre, round for a profile picture. False when it has no size. */
        private boolean drawMoving(Canvas canvas, Rect bounds, Drawable moving) {
            int width = moving.getIntrinsicWidth(), height = moving.getIntrinsicHeight();
            if (width <= 0 || height <= 0) return false;
            float scale = Math.max((float) bounds.width() / width, (float) bounds.height() / height);
            int drawnWidth = Math.round(width * scale), drawnHeight = Math.round(height * scale);
            int left = bounds.left + (bounds.width() - drawnWidth) / 2, top = bounds.top + (bounds.height() - drawnHeight) / 2;
            moving.setBounds(left, top, left + drawnWidth, top + drawnHeight);
            int saved = canvas.save();
            if (round) {
                float radius = Math.min(bounds.width(), bounds.height()) / 2f;
                oval.set(bounds.exactCenterX() - radius, bounds.exactCenterY() - radius,
                        bounds.exactCenterX() + radius, bounds.exactCenterY() + radius);
                circle.reset();
                circle.addOval(oval, Path.Direction.CW);
                canvas.clipPath(circle);
            } else {
                canvas.clipRect(bounds);
            }
            moving.draw(canvas);
            canvas.restoreToCount(saved);
            return true;
        }

        /** Decodes the animation on a worker; the still stays until it's ready. */
        private void askForAnimation() {
            // With the phone's animations off the still stays, and a later draw asks again, so
            // turning them back on starts it without the profile being built again.
            if (Build.VERSION.SDK_INT >= 28 && !ValueAnimator.areAnimatorsEnabled()) return;
            animationAsked = true;
            if (Build.VERSION.SDK_INT < 28) return;
            byte[] bytes = motion;
            if (bytes == null) return;
            Utils.runOnBackgroundThread(() -> {
                Drawable decoded = Build.VERSION.SDK_INT >= 28 ? Motion.decode(bytes) : null;
                if (decoded == null) return;
                Utils.runOnMainThread(() -> animateWith(decoded));
            });
        }

        /** Shows {@code decoded} in place of the still from now on, moving while this is visible. */
        void animateWith(Drawable decoded) {
            animation = decoded;
            decoded.setAlpha(paint.getAlpha());
            decoded.setColorFilter(paint.getColorFilter());
            decoded.setCallback(relay);
            if (isVisible() && decoded instanceof Animatable) ((Animatable) decoded).start();
            invalidateSelf();
        }

        /** The decoded animation, for tests. */
        @Nullable Drawable animation() {
            return animation;
        }

        @Override public boolean setVisible(boolean visible, boolean restart) {
            boolean changed = super.setVisible(visible, restart);
            Drawable moving = animation;
            if (moving instanceof Animatable) {
                if (visible) ((Animatable) moving).start();
                else ((Animatable) moving).stop();
            }
            return changed;
        }

        @Override public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            Drawable moving = animation;
            if (moving != null) moving.setAlpha(alpha);
            invalidateSelf();
        }

        @Override public void setColorFilter(@Nullable ColorFilter filter) {
            paint.setColorFilter(filter);
            Drawable moving = animation;
            if (moving != null) moving.setColorFilter(filter);
            invalidateSelf();
        }

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** Decodes an animated profile picture (D#816), Android 9 and up. */
    @RequiresApi(28)
    static final class Motion {
        private Motion() {}

        /** The animation, shrunk to about the kept picture's size and looping, or null when it doesn't decode as one. */
        @Nullable static Drawable decode(byte[] bytes) {
            try {
                Drawable decoded = ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes)),
                        (decoder, info, source) -> {
                            int width = info.getSize().getWidth(), height = info.getSize().getHeight();
                            int side = Math.min(width, height);
                            if (side > AVATAR_SIDE) {
                                float scale = (float) AVATAR_SIDE / side;
                                decoder.setTargetSize(Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale)));
                            }
                        });
                if (!(decoded instanceof AnimatedImageDrawable)) return null;
                ((AnimatedImageDrawable) decoded).setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
                return decoded;
            } catch (IOException | RuntimeException | OutOfMemoryError failure) {
                Logger.printDebug(() -> "Local edits on other profiles: the animated picture didn't decode: " + failure);
                return null;
            }
        }
    }
}
