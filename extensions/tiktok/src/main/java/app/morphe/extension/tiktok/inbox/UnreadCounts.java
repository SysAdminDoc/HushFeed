/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

import org.json.JSONException;
import org.json.JSONObject;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.Iterator;
import java.util.List;

/** Local presentation only. Never writes the conversation, opens a chat or marks it read. */
public final class UnreadCounts {
    private static final String TITLE = "Edit unread count";
    private static final int LIMIT = 200;
    private static String decoded;
    private static JSONObject values;

    private UnreadCounts() {}

    private static boolean enabled() {
        return SettingsStatus.unreadCountsEnabled && Settings.UNREAD_COUNT_EDITS.get();
    }

    private static JSONObject chats(String source) throws JSONException {
        if (source.isEmpty()) return new JSONObject();
        JSONObject root;
        try {
            root = new JSONObject(source);
        } catch (JSONException malformed) {
            // An unreadable store cannot contribute any counts. Allow the next edit to rebuild it.
            return new JSONObject();
        }
        if (!Integer.valueOf(1).equals(root.opt("schema"))) throw new JSONException("Unknown unread count format");
        JSONObject saved = root.optJSONObject("chats");
        return saved == null ? new JSONObject() : saved;
    }

    private static synchronized Integer count(String account, String id) {
        String source = Settings.UNREAD_COUNT_VALUES.get();
        if (!source.equals(decoded)) {
            try {
                values = chats(source);
            } catch (JSONException invalid) {
                values = new JSONObject();
            }
            decoded = source;
        }
        Object value = values.opt(account + ":" + id);
        return value instanceof Integer && (int) value >= 0 && (int) value <= 999 ? (Integer) value : null;
    }

    /** Null clears one chat. The account might have changed while the editor was open. */
    static synchronized boolean save(String account, String id, Integer value) {
        if (!enabled() || account == null || !account.equals(SignedInUser.id()) || id.isEmpty()
                || (value != null && (value < 0 || value > 999))) return false;
        try {
            JSONObject copy = chats(Settings.UNREAD_COUNT_VALUES.savedValue());
            String key = account + ":" + id;
            if (value == null) copy.remove(key);
            else {
                if (!copy.has(key) && copy.length() >= LIMIT) return false;
                copy.put(key, value);
            }
            return store(copy);
        } catch (JSONException invalid) {
            return false;
        }
    }

    public static synchronized boolean reset() {
        String account = SignedInUser.id();
        if (account == null) return false;
        try {
            JSONObject copy = chats(Settings.UNREAD_COUNT_VALUES.savedValue());
            for (Iterator<String> keys = copy.keys(); keys.hasNext();) {
                if (keys.next().startsWith(account + ":")) keys.remove();
            }
            return store(copy);
        } catch (JSONException invalid) {
            return false;
        }
    }

    private static boolean store(JSONObject copy) throws JSONException {
        decoded = null;
        return Settings.UNREAD_COUNT_VALUES.save(copy.length() == 0 ? ""
                : new JSONObject().put("schema", 1).put("chats", copy).toString());
    }

    private static String id(Object conversation) throws ReflectiveOperationException {
        if (conversation == null) return null;
        Object value = conversation.getClass().getMethod("getConversationId").invoke(conversation);
        return value instanceof String && !((String) value).isEmpty() ? (String) value : null;
    }

    /** The app aggregates the last field of this same answer into the Inbox total. */
    public static Object rowUnread(Object original, Object conversation) {
        if (original == null || !enabled() || Settings.UNREAD_COUNT_VALUES.get().isEmpty()) return original;
        String account = SignedInUser.id();
        if (account == null) return original;
        try {
            String chat = id(conversation);
            Integer number = chat == null ? null : count(account, chat);
            if (number == null || (boolean) conversation.getClass().getMethod("isHide").invoke(conversation)) {
                return original;
            }
            boolean muted = (boolean) conversation.getClass().getMethod("isMute").invoke(conversation);
            String style = number == 0 ? "NONE" : muted ? "GRAY_NUM" : "RED_NUM";
            for (Constructor<?> ctor : original.getClass().getConstructors()) {
                Class<?>[] args = ctor.getParameterTypes();
                if (args.length == 3 && args[0] == int.class && args[1].isEnum() && args[2] == int.class) {
                    for (Object kind : args[1].getEnumConstants()) {
                        if (style.equals(((Enum<?>) kind).name())) {
                            return ctor.newInstance(number, kind, muted ? 0 : number);
                        }
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Logger.printDebug(() -> "Could not apply an Inbox count", failure);
        }
        return original;
    }

    public static void addPopoverRow(List<Object> rows, Object session, Object activity) {
        addRow(rows, session, activity, true);
    }

    public static void addActionRow(List<Object> rows, Object session, Object activity) {
        addRow(rows, session, activity, false);
    }

    @SuppressLint("DiscouragedApi")
    private static void addRow(List<Object> rows, Object session, Object host, boolean popover) {
        if (!enabled() || !(host instanceof Activity) || rows == null || rows.isEmpty() || session == null) return;
        Activity activity = (Activity) host;
        String account = SignedInUser.id();
        if (account == null || activity.isFinishing() || activity.isDestroyed()) return;
        try {
            Object conversation = fieldOfType(session.getClass(), Object.class).get(session);
            String chat = id(conversation);
            if (chat == null) return;
            String title = L10n.t(activity, TITLE);
            int icon = activity.getResources().getIdentifier("icon_pencil", "raw", activity.getPackageName());
            Runnable edit = () -> show(activity, account, chat);
            Class<?> type = rows.get(0).getClass();
            if (popover) {
                for (Constructor<?> ctor : type.getConstructors()) {
                    Class<?>[] args = ctor.getParameterTypes();
                    if (args.length != 11 || args[0] != CharSequence.class || args[10] != int.class) continue;
                    rows.add(ctor.newInstance(title, click(args[1], edit, Boolean.TRUE), icon,
                            null, 0, null, 0, false, false, null, 0x3b8));
                    return;
                }
            } else {
                Object row = type.getConstructor().newInstance();
                Class<?> base = type.getSuperclass();
                fieldOfType(base, String.class).set(row, title);
                for (Method method : type.getDeclaredMethods()) {
                    Class<?>[] args = method.getParameterTypes();
                    if (args.length == 1 && args[0] == int.class && method.getReturnType() == void.class) {
                        method.invoke(row, icon);
                    }
                }
                for (Method method : base.getDeclaredMethods()) {
                    Class<?>[] args = method.getParameterTypes();
                    if (args.length == 1 && args[0].isInterface() && method.getReturnType() == void.class) {
                        method.invoke(row, click(args[0], edit, unit(args[0].getClassLoader())));
                        rows.add(row);
                        return;
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Logger.printDebug(() -> "Could not add the unread count editor", failure);
        }
    }

    private static Field fieldOfType(Class<?> owner, Class<?> type) throws NoSuchFieldException {
        Field found = null;
        for (Field field : owner.getDeclaredFields()) {
            if (field.getType() != type || Modifier.isStatic(field.getModifiers())) continue;
            if (found != null) throw new NoSuchFieldException("Ambiguous Inbox field");
            field.setAccessible(true);
            found = field;
        }
        if (found == null) throw new NoSuchFieldException("Missing Inbox field");
        return found;
    }

    /** The popover casts the answer to Boolean, true closing it. The sheet's rows answer Kotlin's Unit. */
    private static Object click(Class<?> function, Runnable edit, Object answer) {
        return Proxy.newProxyInstance(function.getClassLoader(), new Class<?>[]{function}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "invoke": edit.run(); return answer;
                case "equals": return proxy == args[0];
                case "hashCode": return System.identityHashCode(proxy);
                case "toString": return TITLE;
                default: return null;
            }
        });
    }

    private static Object unit(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> unit = Class.forName("kotlin.Unit", false, loader);
        for (Field field : unit.getFields()) {
            if (field.getType() == unit && Modifier.isStatic(field.getModifiers())) return field.get(null);
        }
        throw new NoSuchFieldException("Missing Kotlin Unit");
    }

    private static void show(Activity activity, String account, String chat) {
        if (activity.isFinishing() || activity.isDestroyed() || !enabled() || !account.equals(SignedInUser.id())) return;
        SettingsUi.syncDarkMode(activity);
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int padding = SettingsUi.dp(activity, 22);
        form.setPadding(padding, padding, padding, padding);
        TextView title = SettingsUi.text(activity, L10n.t(activity, TITLE), SettingsUi.TEXT_HEADLINE,
                SettingsUi.textPrimary(), Typeface.BOLD);
        SettingsUi.markDialogHeading(title);
        form.addView(title);
        EditText input = new EditText(activity);
        input.setTag("unread_count");
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint(L10n.t(activity, "0 to 999"));
        SettingsUi.styleEditText(input);
        SettingsUi.labelEditor(title, input);
        Integer existing = count(account, chat);
        if (existing != null) input.setText(existing.toString());
        input.setSelectAllOnFocus(true);
        form.addView(input);
        AlertDialog dialog = new AlertDialog.Builder(activity).setView(form)
                .setPositiveButton(L10n.t(activity, "Save"), null)
                .setNeutralButton(L10n.t(activity, "Use TikTok's"), null)
                .setNegativeButton(L10n.t(activity, "Cancel"), null).create();
        dialog.setOnShowListener(ignored -> {
            SettingsUi.styleStandardAlertDialog(dialog);
            SettingsUi.submitOnDone(input, dialog);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                String text = input.getText().toString().trim();
                if (!text.matches("[0-9]{1,3}")) {
                    SettingsUi.reportFieldError(input, L10n.t(activity, "Enter a number from 0 to 999."));
                    return;
                }
                finish(dialog, account, chat, Integer.valueOf(text));
            });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view -> finish(dialog, account, chat, null));
        });
        dialog.show();
    }

    private static void finish(AlertDialog dialog, String account, String chat, Integer value) {
        if (save(account, chat, value)) {
            dialog.dismiss();
            Utils.showToastShort(L10n.t("Refresh your Inbox"));
        } else {
            synchronized (UnreadCounts.class) {
                if (value != null && account.equals(SignedInUser.id()) && count(account, chat) == null
                        && values.length() >= LIMIT) {
                    Utils.showToastLong(L10n.t("200 chats saved. Reset one first."));
                    return;
                }
            }
            Utils.showToastShort(L10n.t("Couldn't save the change. Try again."));
        }
    }
}
