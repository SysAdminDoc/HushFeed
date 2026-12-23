/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Rect;
import android.os.SystemClock;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.ghostmode.LiveUnseen;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.GateReportExport;
import app.morphe.extension.tiktok.settings.preference.SettingsActionBanner;

/** One explicitly started log of displayed comments. No account, room or sender IDs in the file. */
final class LiveChatLog {
    private static final int LIMIT = 2000;
    private static volatile LiveChatLog active;
    private final String room;
    private final String owner;
    private final Set<Long> pending = new LinkedHashSet<>();
    private final Map<Long, String> shown = new LinkedHashMap<>();
    private long nextCheck;
    private boolean saving;

    private LiveChatLog(String room, String owner) {
        this.room = room;
        this.owner = owner;
    }

    private static boolean allowed() {
        return SettingsStatus.liveControlsEnabled && !Setting.isPaused() && !LiveChat.hidden();
    }

    static synchronized boolean start(String room) {
        String owner = SignedInUser.id();
        if (owner == null || !allowed() || room == null || room.isEmpty() || "0".equals(room)
                || LiveUnseen.unbuilt(room) || current(room) != null) return false;
        active = new LiveChatLog(room, owner);
        return true;
    }

    static synchronized void clear() {
        active = null;
    }

    static synchronized void roomChanged(String room) {
        current(room);
    }

    private static LiveChatLog current(String room) {
        LiveChatLog log = active;
        if (log != null && (!log.room.equals(room) || !allowed() || !log.owner.equals(SignedInUser.id())
                || LiveUnseen.unbuilt(room))) {
            clear();
            return null;
        }
        return log;
    }

    static synchronized void menu(java.util.List<LiveWindowMenu.Row> rows, String room) {
        if (rows.isEmpty() || room == null || room.isEmpty() || "0".equals(room) || !allowed()
                || LiveUnseen.unbuilt(room)) return;
        LiveChatLog log = current(room);
        if (log == null) {
            rows.add(new LiveWindowMenu.Row(LiveWindowMenu.START_LOG, L10n.t("Start chat log"),
                    L10n.t("Save the log before leaving this LIVE"), room, false, true));
        } else {
            rows.add(new LiveWindowMenu.Row(LiveWindowMenu.SAVE_LOG, L10n.t("Save chat log"),
                    L10n.t("Up to 2,000 visible messages without sender names."), room, false, !log.saving));
            rows.add(new LiveWindowMenu.Row(LiveWindowMenu.DISCARD_LOG, L10n.t("Discard chat log"),
                    null, room, false, !log.saving));
        }
    }

    static synchronized void act(Context context, Object room, LiveWindowMenu.Row row) {
        Activity host = LiveRecordChip.hostActivity();
        Object front = host == null ? null : LiveRecordChip.pageInFront(host);
        if (row.value == null || !row.value.equals(LiveRecordChip.roomKey(room))
                || !row.value.equals(LiveRecordChip.roomKey(LiveRecordChip.roomOf(front))) || !allowed()) {
            clear();
            Utils.showToastShort(L10n.t("No LIVE found. Reopen the LIVE."));
            return;
        }
        if (row.kind == LiveWindowMenu.START_LOG) {
            if (start(row.value)) SettingsActionBanner.showNotice(host, L10n.t("Save the log before leaving this LIVE"));
            else if (SignedInUser.id() == null) Utils.showToastShort(L10n.t("Sign in to TikTok first"));
            return;
        }
        LiveChatLog log = current(row.value);
        if (log == null || log.saving) return;
        if (row.kind == LiveWindowMenu.DISCARD_LOG) {
            clear();
            return;
        }
        if (log.shown.isEmpty()) {
            SettingsActionBanner.showNotice(host, L10n.t("No comments to show"));
            return;
        }
        log.saving = true;
        String contents = text(row.value);
        if (contents == null || !Utils.runOnOwnThread("Hushfeed-LIVE-chat", () -> log.save(context, contents))) {
            log.saving = false;
            Utils.showToastShort(L10n.t("Couldn't save this one. Try again."));
        }
    }

    private void save(Context context, String contents) {
        try {
            String path = GateReportExport.writeLiveChat(context, contents, owner);
            synchronized (LiveChatLog.class) {
                if (active == this) clear();
            }
            Utils.showToastLong(L10n.f("Saved %1$s", path));
        } catch (IOException | RuntimeException failure) {
            synchronized (LiveChatLog.class) {
                saving = false;
            }
            Utils.showToastShort(L10n.t("Couldn't save this one. Try again."));
        }
    }

    /** Keep only message IDs until their own public-screen rows draw. */
    static synchronized void offered(Object message) {
        LiveChatLog log = active;
        if (log == null || current(log.room) == null || log.saving) return;
        long key = log.publicId(message);
        if (key <= 0 || log.shown.containsKey(key)) return;
        log.pending.add(key);
        if (log.pending.size() > 100) log.pending.remove(log.pending.iterator().next());
    }

    private long publicId(Object message) {
        if (message == null || !LiveMentions.CHAT_MESSAGE.equals(message.getClass().getName())
                || !room.equals(LiveMentions.roomOf(message))
                || !Boolean.FALSE.equals(Reflect.readField(message, "visibleToSender"))
                || !Integer.valueOf(0).equals(Reflect.readField(message, "communityflaggedStatus"))) return 0;
        Object id = Reflect.invoke(message, "getMessageId");
        return id instanceof Number ? ((Number) id).longValue() : 0;
    }

    static synchronized String text(String room) {
        LiveChatLog log = current(room);
        if (log == null) return null;
        StringBuilder lines = new StringBuilder();
        for (String body : log.shown.values()) lines.append(body).append('\n');
        return lines.toString();
    }

    static void onDraw(View chat) {
        LiveChatLog log = active;
        if (log == null) return;
        try {
            if (!allowed()) {
                clear();
                return;
            }
            if (!chat.isShown() || SystemClock.elapsedRealtime() < log.nextCheck) return;
            Activity host = LiveRecordChip.hostActivity();
            Object front = host == null ? null : LiveRecordChip.pageInFront(host);
            if (front == null) return;
            Object root = Reflect.invoke(front, "getView");
            View view = chat;
            while (view != root && view.getParent() instanceof View) view = (View) view.getParent();
            if (root == null || view != root) return;
            log.nextCheck = SystemClock.elapsedRealtime() + 200;
            synchronized (LiveChatLog.class) {
                if (current(LiveRecordChip.roomKey(LiveRecordChip.roomOf(front))) != log || log.pending.isEmpty()) return;
            }
            log.collect(chat, new Rect(), 0);
        } catch (RuntimeException unavailable) {
            clear();
        }
    }

    private void collect(View view, Rect bounds, int depth) {
        if (depth > 12 || view.getVisibility() != View.VISIBLE || view.getAlpha() <= 0
                || !view.getGlobalVisibleRect(bounds)) return;
        Object holder = holderOf(view);
        TextView line = lineOf(holder);
        if (line != null && fullyVisible(line, view, bounds)) capture(messageOf(holder), line);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), bounds, depth + 1);
        }
    }

    /** What the chat's list keeps for a row, when {@code view} is one whole row of it, or null. */
    static Object holderOf(View view) {
        Object holder = Reflect.readField(view.getLayoutParams(), "mViewHolder");
        return holder != null && Reflect.readField(holder, "itemView") == view ? holder : null;
    }

    /** 48.3.3: the public-screen row's comment view, or null for another kind of row. */
    static TextView lineOf(Object holder) {
        Object line = Reflect.readField(holder, "LLL");
        return line instanceof TextView ? (TextView) line : null;
    }

    /** 48.3.3: the message that row shows now, from its current model. */
    static Object messageOf(Object holder) {
        return Reflect.readField(Reflect.readField(holder, "LLJJJIL"), "LJIL");
    }

    private static boolean fullyVisible(TextView line, View row, Rect bounds) {
        if (!line.isShown() || !row.getLocalVisibleRect(bounds)
                || !bounds.contains(0, 0, row.getWidth(), row.getHeight())
                || !line.getLocalVisibleRect(bounds)
                || !bounds.contains(0, 0, line.getWidth(), line.getHeight())
                || line.getScrollX() != 0 || line.getScrollY() != 0) return false;
        View child = line;
        boolean inRow = false;
        while (true) {
            if (child.getAlpha() <= 0) return false;
            if (child == row) inRow = true;
            // The visible rect doesn't account for an explicit animation clip.
            Rect clip = child.getClipBounds();
            if (clip != null) {
                View target = inRow ? row : line;
                bounds.set(0, 0, target.getWidth(), target.getHeight());
                if (child != target) {
                    if (!(child instanceof ViewGroup)) return false;
                    ((ViewGroup) child).offsetDescendantRectToMyCoords(target, bounds);
                }
                if (!clip.contains(bounds)) return false;
            }
            if (!(child.getParent() instanceof View)) break;
            child = (View) child.getParent();
        }
        Layout layout = line.getLayout();
        if (!inRow || layout == null || layout.getLineCount() == 0
                || layout.getLineEnd(layout.getLineCount() - 1) != layout.getText().length()
                || layout.getHeight() > line.getHeight() - line.getCompoundPaddingTop() - line.getCompoundPaddingBottom()) {
            return false;
        }
        int width = line.getWidth() - line.getCompoundPaddingLeft() - line.getCompoundPaddingRight();
        for (int i = 0; i < layout.getLineCount(); i++) {
            if (layout.getEllipsisCount(i) != 0 || layout.getLineWidth(i) > width) return false;
        }
        return true;
    }

    private static boolean showsBody(Object message, String text, String body) {
        if (text.equals(body)) return true;
        // Require the complete native sender label. A recycled row might still show
        // another message ending in a colon followed by the new body.
        String name = LiveMentions.userName(Reflect.readField(message, "userInfo"));
        if (name == null || !text.startsWith(name) || !text.endsWith(body)) return false;
        for (int i = 0; i < name.length(); i++) {
            if (separator(name.charAt(i))) return false;
        }
        boolean separated = false;
        for (int i = name.length(); i < text.length() - body.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) continue;
            if (separated || !separator(c)) return false;
            separated = true;
        }
        return separated;
    }

    private static boolean separator(char c) {
        return c == ':' || c == '：' || c == '・';
    }

    private void capture(Object message, TextView line) {
        long key = publicId(message);
        if (key <= 0) return;
        synchronized (LiveChatLog.class) {
            if (active != this || saving || !pending.contains(key)) return;
            Object raw = Reflect.readField(message, "content");
            if (!(raw instanceof String)) return;
            String body = ((String) raw).trim();
            CharSequence rendered = line.getLayout().getText();
            // The ID establishes identity. A translated or unfinished row can't confirm the body.
            if (body.isEmpty() || body.length() > 1024 || rendered.length() > 2048
                    || !showsBody(message, rendered.toString().trim(), body)) return;
            pending.remove(key);
            shown.put(key, body.replace('\n', ' ').replace('\r', ' '));
            if (shown.size() > LIMIT) shown.remove(shown.keySet().iterator().next());
        }
    }
}
