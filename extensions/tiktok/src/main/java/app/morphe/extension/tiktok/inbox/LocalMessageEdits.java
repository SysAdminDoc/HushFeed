/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.download.StickerGallerySaver;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

/**
 * Changes to a chat's messages that only this phone shows (#833): the text of any message, and
 * which side one of your own messages sits on, as if the other person had sent it. Nothing is
 * sent to TikTok and nothing in TikTok's own copy of the chat changes. Each change is kept by
 * chat and message id in a file of Hushfeed's, and drawn as the chat reads the message, through
 * the same content getter Keep unsent messages marks kept messages in.
 *
 * <p>The rows that make a change sit in the message's long-press menu, next to TikTok's own. The
 * switch being off shows every message as TikTok has it again, and the clear row in settings
 * forgets every change.
 */
public final class LocalMessageEdits {
    /** One message's change: its chat, its id, the text to show in place of its own, and whether it shows as theirs. */
    static final class Entry {
        final String chat;
        final long id;
        /** The text to show, or null to show the message's own. */
        @Nullable final String text;
        final boolean theirs;

        Entry(String chat, long id, @Nullable String text, boolean theirs) {
            this.chat = chat;
            this.id = id;
            this.text = text;
            this.theirs = theirs;
        }
    }

    static final String FILE_NAME = "hushfeed_local_message_edits.json";
    static final int LIMIT = 1000;
    /** TikTok's own pencil and two-way arrow. Its icons are raw resources, named the same on every build. */
    static final String EDIT_ICON = "icon_pencil";
    static final String SIDE_ICON = "icon_arrow_left_right";
    /** The names the two rows carry in TikTok's menu, where its own rows are named in English too. */
    static final String EDIT_ROW = "HushfeedEditHere";
    static final String SIDE_ROW = "HushfeedShowSide";
    /** A one to one chat's id: this, then the two uids. Only those have one other person to show a message as. */
    private static final String ONE_TO_ONE = "0:1:";

    private static final Object LOCK = new Object();
    /** So a test can keep the file in a folder of its own. */
    static volatile File fileForTests;
    /** Every change by message id, oldest first. Guarded by LOCK. */
    private static Map<Long, Entry> entries;
    /** A copy the chat reads on every draw, so it never waits for the lock. */
    private static volatile Map<Long, Entry> shown = Collections.emptyMap();
    private static volatile Method getMsgId;
    private static int editIcon;
    private static int sideIcon;

    private LocalMessageEdits() {}

    // ---- what the chat draws ---------------------------------------------------------------

    /**
     * The message's content with the text changed on this phone in place of its own, or the
     * content as it came. Called from the message's content getter, so it is quick for every
     * message without a change.
     */
    public static String shown(Object message, String content) {
        if (content == null || message == null || !Settings.LOCAL_MESSAGE_EDITS.get()) return content;
        Map<Long, Entry> changes = snapshot();
        if (changes.isEmpty()) return content;
        try {
            Entry entry = changes.get(idOf(message));
            if (entry == null || entry.text == null) return content;
            JSONObject json = new JSONObject(content);
            // Only text has a text to change. A video or a sticker is left alone.
            if (!json.has("text")) return content;
            return json.put("text", entry.text).toString();
        } catch (Throwable ignored) {
            return content;
        }
    }

    /**
     * Which side of the chat the message goes on: TikTok's answer, {@code self} not 0 for your own
     * side, except a message of yours set to show as theirs. Called where the chat list picks a
     * message's cell. Only ever moves your own messages, so someone else's never shows as yours.
     */
    public static boolean sideOf(Object message, int self) {
        if (self == 0) return false;
        try {
            if (message == null || !Settings.LOCAL_MESSAGE_EDITS.get()) return true;
            Map<Long, Entry> changes = snapshot();
            if (changes.isEmpty()) return true;
            Entry entry = changes.get(idOf(message));
            return entry == null || !entry.theirs;
        } catch (Throwable ignored) {
            return true;
        }
    }

    // ---- the long-press rows ---------------------------------------------------------------

    /**
     * A message's long-press rows, once TikTok has added its own: Edit on this phone for a text
     * message, and for one of your own in a one to one chat, Show as theirs, or Show as yours when
     * it already does. The menu is the builder TikTok's rows close the menu through.
     */
    public static void addRows(List<Object> rows, Object message, Object menu) {
        if (rows == null || message == null || menu == null || !Settings.LOCAL_MESSAGE_EDITS.get()) return;
        try {
            long id = idOf(message);
            Object read = call(message, "getConversationId");
            if (id == 0 || !(read instanceof String) || ((String) read).isEmpty()) return;
            String chat = (String) read;
            Entry entry = snapshot().get(id);
            String own = textOf(ownContent(message));
            if (own != null) {
                Object row = StickerGallerySaver.dmMenuRow(EDIT_ROW, L10n.t("Edit on this phone"), icon(EDIT_ICON), clicked -> {
                    close(menu);
                    openEditor(clicked, chat, id, own);
                });
                if (row != null) rows.add(row);
            }
            if (isOwn(message) && chat.startsWith(ONE_TO_ONE)) {
                boolean theirs = entry != null && entry.theirs;
                Object row = StickerGallerySaver.dmMenuRow(SIDE_ROW, L10n.t(theirs ? "Show as yours" : "Show as theirs"),
                        icon(SIDE_ICON), clicked -> {
                    close(menu);
                    Entry now = snapshot().get(id);
                    boolean saved = put(chat, id, now == null ? null : now.text, !theirs);
                    Utils.showToastShort(L10n.t(saved ? "Saved. Open the chat again to see it." : "Couldn't save this one. Try again."));
                });
                if (row != null) rows.add(row);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            Logger.printInfo(() -> "Local message edits: chat menu unavailable: " + unavailable);
        }
    }

    private static void close(Object menu) {
        try {
            StickerGallerySaver.dismissDmMenu(menu);
        } catch (RuntimeException closed) {
            Logger.printInfo(() -> "Chat menu already closed");
        }
    }

    private static int icon(String name) {
        int known = name.equals(EDIT_ICON) ? editIcon : sideIcon;
        if (known > 0) return known;
        // Kept only once found: a lookup before TikTok hands over its context answers 0.
        int found = Math.max(0, ResourceUtils.getIdentifier(ResourceType.RAW, name));
        if (name.equals(EDIT_ICON)) editIcon = found;
        else sideIcon = found;
        return found;
    }

    /** The editor for one message's text: Save keeps the new text, Use the real text shows the message's own again. */
    static void openEditor(View from, String chat, long id, String own) {
        Activity activity = activityOf(from.getContext());
        if (activity == null || activity.isFinishing()) return;
        SettingsUi.syncDarkMode(activity);
        Context context = activity;
        Entry entry = snapshot().get(id);
        LinearLayout form = new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        int padding = SettingsUi.dp(context, 22);
        form.setPadding(padding, padding, padding, SettingsUi.dp(context, 8));
        TextView heading = SettingsUi.text(context, L10n.t(context, "Edit on this phone"), SettingsUi.TEXT_HEADLINE,
                SettingsUi.textPrimary(), Typeface.BOLD);
        SettingsUi.markDialogHeading(heading);
        form.addView(heading);
        TextView summary = SettingsUi.text(context, L10n.t(context, "Only this phone shows the new text. Nothing is sent "
                + "to TikTok, and the other person still sees what was sent."), SettingsUi.TEXT_BODY_SMALL,
                SettingsUi.textSecondary(), Typeface.NORMAL);
        summary.setPadding(0, SettingsUi.dp(context, 12), 0, SettingsUi.dp(context, 8));
        form.addView(summary);
        EditText editor = new EditText(context);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        editor.setText(entry != null && entry.text != null ? entry.text : own);
        editor.setSelection(editor.getText().length());
        SettingsUi.styleEditText(editor);
        SettingsUi.labelEditor(editor, L10n.t(context, "Edit on this phone"));
        form.addView(editor, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setView(form)
                .setPositiveButton(L10n.t(context, "Save"), null)
                .setNeutralButton(L10n.t(context, "Use the real text"), null)
                .setNegativeButton(L10n.t(context, "Cancel"), null)
                .create();
        dialog.setOnShowListener(ignored -> {
            SettingsUi.styleStandardAlertDialog(dialog);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                String text = editor.getText().toString();
                Entry now = snapshot().get(id);
                boolean theirs = now != null && now.theirs;
                // The message's own text again is no change at all.
                boolean saved = put(chat, id, text.equals(own) ? null : text, theirs);
                Utils.showToastShort(L10n.t(saved ? "Saved. Open the chat again to see it." : "Couldn't save this one. Try again."));
                if (saved) dialog.dismiss();
            });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view -> {
                Entry now = snapshot().get(id);
                boolean saved = put(chat, id, null, now != null && now.theirs);
                Utils.showToastShort(L10n.t(saved ? "Saved. Open the chat again to see it." : "Couldn't save this one. Try again."));
                if (saved) dialog.dismiss();
            });
        });
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
    }

    @Nullable
    private static Activity activityOf(Context context) {
        for (Context current = context; current instanceof ContextWrapper; current = ((ContextWrapper) current).getBaseContext()) {
            if (current instanceof Activity) return (Activity) current;
        }
        return Utils.getActivity();
    }

    // ---- the settings rows -----------------------------------------------------------------

    /** The line under the switch: how many messages show a change. */
    public static String statusLine() {
        return L10n.f("Changed so far: %1$d", count());
    }

    /** Forgets every change, so each chat shows its messages as TikTok has them. The number forgotten, or -1 when the file couldn't be written. */
    public static int clearAll() {
        ensureLoaded();
        synchronized (LOCK) {
            int removed = entries.size();
            if (removed == 0) return 0;
            Map<Long, Entry> before = new LinkedHashMap<>(entries);
            entries.clear();
            if (!save()) {
                entries.putAll(before);
                return -1;
            }
            publish();
            return removed;
        }
    }

    static int count() {
        ensureLoaded();
        synchronized (LOCK) {
            return entries.size();
        }
    }

    // ---- the store -------------------------------------------------------------------------

    /**
     * Keeps one message's change, or forgets it when there is nothing left to change. False when
     * the file couldn't be written, and then nothing changes.
     */
    static boolean put(String chat, long id, @Nullable String text, boolean theirs) {
        ensureLoaded();
        synchronized (LOCK) {
            Entry old = entries.remove(id);
            if (text != null || theirs) entries.put(id, new Entry(chat, id, text, theirs));
            while (entries.size() > LIMIT) {
                Iterator<Long> oldest = entries.keySet().iterator();
                oldest.next();
                oldest.remove();
            }
            if (!save()) {
                entries.remove(id);
                if (old != null) entries.put(id, old);
                return false;
            }
            publish();
            return true;
        }
    }

    static Map<Long, Entry> snapshot() {
        ensureLoaded();
        return shown;
    }

    /** Forgets what was loaded, so the next call reads the file again. For tests. */
    static void resetForTests() {
        synchronized (LOCK) {
            entries = null;
            shown = Collections.emptyMap();
            getMsgId = null;
        }
    }

    private static void ensureLoaded() {
        synchronized (LOCK) {
            if (entries != null) return;
            entries = new LinkedHashMap<>();
            File file = file();
            if (file != null && file.isFile()) {
                try {
                    JSONObject chats = new JSONObject(read(file));
                    for (Iterator<String> names = chats.keys(); names.hasNext(); ) {
                        String chat = names.next();
                        JSONArray changes = chats.optJSONArray(chat);
                        if (changes == null) continue;
                        for (int i = 0; i < changes.length(); i++) {
                            JSONObject item = changes.optJSONObject(i);
                            long id = item == null ? 0 : item.optLong("id", 0);
                            if (id == 0) continue;
                            String text = item.isNull("text") ? null : item.optString("text", null);
                            boolean theirs = item.optBoolean("theirs", false);
                            if (text != null || theirs) entries.put(id, new Entry(chat, id, text, theirs));
                        }
                    }
                } catch (JSONException | IOException damaged) {
                    // A damaged file is the same as none: every message shows as TikTok has it.
                    entries.clear();
                }
            }
            publish();
        }
    }

    private static void publish() {
        shown = Collections.unmodifiableMap(new LinkedHashMap<>(entries));
    }

    /** Writes the changes grouped by chat. False when it couldn't. */
    private static boolean save() {
        File file = file();
        if (file == null) return false;
        try {
            JSONObject chats = new JSONObject();
            for (Entry entry : entries.values()) {
                JSONArray changes = chats.optJSONArray(entry.chat);
                if (changes == null) {
                    changes = new JSONArray();
                    chats.put(entry.chat, changes);
                }
                JSONObject item = new JSONObject().put("id", entry.id).put("theirs", entry.theirs);
                if (entry.text != null) item.put("text", entry.text);
                changes.put(item);
            }
            File temporary = new File(file.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(temporary)) {
                out.write(chats.toString().getBytes("UTF-8"));
            }
            if (!temporary.renameTo(file)) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
                if (!temporary.renameTo(file)) return false;
            }
            return true;
        } catch (JSONException | IOException error) {
            return false;
        }
    }

    @Nullable
    private static File file() {
        File forTests = fileForTests;
        if (forTests != null) return forTests;
        Context context = Utils.getContext();
        return context == null ? null : new File(context.getFilesDir(), FILE_NAME);
    }

    private static String read(File file) throws IOException {
        try (InputStream in = new FileInputStream(file); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int length;
            while ((length = in.read(buffer)) > 0) out.write(buffer, 0, length);
            return out.toString("UTF-8");
        }
    }

    // ---- the message -----------------------------------------------------------------------

    static long idOf(Object message) throws ReflectiveOperationException {
        Method method = getMsgId;
        if (method == null || method.getDeclaringClass() != message.getClass()) {
            method = message.getClass().getMethod("getMsgId");
            getMsgId = method;
        }
        return ((Number) method.invoke(message)).longValue();
    }

    /** True when the signed-in account sent the message. */
    private static boolean isOwn(Object message) throws ReflectiveOperationException {
        String self = KeepUnsent.self();
        return self != null && self.equals(String.valueOf(call(message, "getSender")));
    }

    /**
     * The content as TikTok stored it, without this class's change or Keep unsent's mark: the
     * message's own field when it has one by that name, else what its getter answers.
     */
    @Nullable
    private static String ownContent(Object message) throws ReflectiveOperationException {
        for (Class<?> type = message.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField("content");
                if (field.getType() != String.class) break;
                field.setAccessible(true);
                return (String) field.get(message);
            } catch (NoSuchFieldException next) {
                // Up a class.
            }
        }
        Object read = call(message, "getContent");
        return read instanceof String ? (String) read : null;
    }

    /** The text of a text message's content, or null when the message isn't text. */
    @Nullable
    static String textOf(@Nullable String content) {
        if (content == null) return null;
        try {
            JSONObject json = new JSONObject(content);
            return json.has("text") ? json.optString("text", "") : null;
        } catch (JSONException notText) {
            return null;
        }
    }

    private static Object call(Object target, String name) throws ReflectiveOperationException {
        return target.getClass().getMethod(name).invoke(target);
    }
}
