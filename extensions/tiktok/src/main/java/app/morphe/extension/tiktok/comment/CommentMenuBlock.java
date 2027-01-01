/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import android.app.Activity;
import android.text.BidiFormatter;
import android.view.ViewGroup;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.BlockAuthorMessages;
import app.morphe.extension.tiktok.blockauthor.BlockAuthorOverlay;
import app.morphe.extension.tiktok.blockauthor.BlockAuthorService;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.blockauthor.VideoAuthor;
import app.morphe.extension.tiktok.interaction.AskBefore;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Block this commenter (#169), Show account country (#417), Block this sticker (#640), Only
 * comments by @name and Highlight @name (#763) and Show all replies in the menu a long press on a
 * comment opens.
 *
 * <p>TikTok builds that menu as a list of action rows and hands the finished list to the panel's
 * adapter in one place, which the patch routes through {@link #items}. The owned rows are built
 * through the same constructor as TikTok's Report row and go right after it, the last of them
 * taking Report's bottom corners when Report closes its group. A Block tap closes the menu,
 * blocks through the same BlockApi as Block this creator, and then posts TikTok's own
 * user-blocked event: the one a block from a profile posts, and the one the open comment list
 * answers by dropping that account's comments. A country tap closes the menu and asks TikTok's
 * profile reply where the account is based ({@link AccountCountry}).
 */
public final class CommentMenuBlock {
    /** TikTok's own key for its profile Block action. The menu's click log carries the row's key. */
    static final String KEY = "block_user";
    /** The country row's key. TikTok has no row of its own for this. */
    static final String COUNTRY_KEY = "hushfeed_account_country";
    static final String STICKER_KEY = "hushfeed_block_sticker";
    static final String ONLY_KEY = "hushfeed_only_commenter";
    static final String HIGHLIGHT_KEY = "hushfeed_highlight_commenter";
    static final String REPLIES_KEY = "hushfeed_all_replies";
    static final String FAMILY = "comment menu block";
    private static final String COMMENT = "com.ss.android.ugc.aweme.comment.model.Comment";
    private static final String DELETE_VM =
            "com.ss.android.ugc.aweme.commentv2.commentlist.viewmodel.CommentDeleteVM";
    private static final String DIALOG = "androidx.fragment.app.DialogFragment";
    /** The style's corner flags: round the top, round the bottom. */
    private static final int BOTTOM = 0x10;

    private static final List<Built> BUILT = new ArrayList<>();
    private static final Map<String, Pending> IN_FLIGHT = new HashMap<>();
    /** Report styles whose bottom corners went to an owned row, put back before every rebuild. */
    private static final List<Moved> MOVED = new ArrayList<>();
    /** TikTok's block glyph, as its profile Block action draws it. The patch fills it in. */
    private static volatile int icon;
    /** TikTok's globe glyph for the country row, looked up by name once; below zero until then. */
    static volatile int globe = -1;

    private CommentMenuBlock() {}

    /** Called by the patch with the icon id it resolved from TikTok's profile Block action. */
    public static void setIcon(int id) {
        icon = id;
    }

    /**
     * TikTok's A/B key for its comment share revamp. At 3 a long press opens a small popover
     * (Translate, Copy, Save, Dislike, Report) in place of the full menu, which is where Send to,
     * Repost and Share with are and where the rows go (#417, #667). 1 and 2 only add a share
     * button to comments, so 2 keeps that and has TikTok fall back to the menu.
     */
    static final String PANEL_GATE = "comment_share_expose_revamp";
    private static final int POPOVER = 3;
    private static final int SHARE_BUTTON_ONLY = 2;

    /**
     * TikTok asks on every long press. The full menu comes back while a row or Share any comment is
     * on (#872: the popover has no share rows), or while Hold a comment to share is, which also
     * offers the menu's Send to on an account TikTok left without it. TikTok's own check of the
     * comment stays, and so does the button beside the heart.
     */
    public static int panelGate(String key, int value) {
        boolean popover = value == POPOVER && PANEL_GATE.equals(key);
        boolean noChatRow = value < ShareAnyComment.SHARE_OFFERED && ShareAnyComment.CHAT_SHARE_GATE.equals(key);
        if (!popover && !noChatRow) return value;
        if (SettingsStatus.commentToolsEnabled && Settings.COMMENT_SHARE_PANEL.get()) {
            HookStatus.bound(FAMILY, "share on hold");
            return popover ? SHARE_BUTTON_ONLY : ShareAnyComment.SHARE_OFFERED;
        }
        if (!popover || !anyEnabled() && !Settings.SHARE_ANY_COMMENT.get()) return value;
        HookStatus.bound(FAMILY, "menu kept");
        return SHARE_BUTTON_ONLY;
    }

    /** The owned rows, in the order they follow Report. */
    enum Kind {
        BLOCK(KEY), STICKER(STICKER_KEY), COUNTRY(COUNTRY_KEY), ONLY(ONLY_KEY), HIGHLIGHT(HIGHLIGHT_KEY),
        REPLIES(REPLIES_KEY);

        final String key;

        Kind(String key) {
            this.key = key;
        }

        /** Whether the row acts on someone else's account from yours, so it needs both. */
        boolean needsAccount() {
            return this != ONLY && this != HIGHLIGHT && this != REPLIES;
        }
    }

    private static boolean anyEnabled() {
        for (Kind kind : Kind.values()) if (enabled(kind)) return true;
        return false;
    }

    private static boolean enabled(Kind kind) {
        if (!SettingsStatus.commentToolsEnabled) return false;
        switch (kind) {
            case BLOCK: return Settings.BLOCK_FROM_COMMENT_MENU.get();
            case STICKER: return Settings.BLOCK_STICKER_FROM_COMMENT.get();
            case COUNTRY: return Settings.COUNTRY_FROM_COMMENT_MENU.get();
            case REPLIES: return Settings.OPEN_ALL_REPLIES.get();
            default: return OneCommenter.offered();
        }
    }

    private static String label(Kind kind, Object comment, String name, String handle, String uid) {
        switch (kind) {
            case REPLIES: return AllReplies.label(comment);
            case BLOCK: return L10n.t("Block this commenter");
            case STICKER: return L10n.t("Block this sticker");
            case COUNTRY: return L10n.t("Show account country");
            case ONLY: return OneCommenter.showing(uid) ? L10n.t("Show all comments")
                    : OneCommenter.label(Utils.getContext(), name);
            default:
                String shown = BidiFormatter.getInstance().unicodeWrap(name);
                return CommentHighlight.listed(handle) ? L10n.f("Stop highlighting %1$s", shown)
                        : L10n.f("Highlight %1$s", shown);
        }
    }

    /** The row's glyph, or none for Report's. */
    private static int glyph(Kind kind, String handle) {
        switch (kind) {
            case COUNTRY: return globe();
            case ONLY: return raw("icon_filter");
            case REPLIES: return raw("icon_bubble_left_right");
            case HIGHLIGHT: return raw(CommentHighlight.listed(handle) ? "icon_star_slash" : "icon_star");
            default: return icon;
        }
    }

    /** TikTok's icons are raw resources. Zero when this build has none by that name. */
    private static int raw(String name) {
        return Math.max(0, ResourceUtils.getIdentifier(ResourceType.RAW, name));
    }

    private static int globe() {
        int id = globe;
        if (id < 0) {
            // icon_globe is the outline globe TikTok's menus draw.
            id = raw("icon_globe");
            globe = id;
        }
        return id;
    }

    // ---- the menu ---------------------------------------------------------------------

    /**
     * The panel's finished rows on their way into its adapter. Owned rows from an earlier pass
     * come out first, so a rebuilt menu never holds two, or one for another comment.
     */
    public static List<?> items(Object panel, List<?> items) {
        if (items == null) return null;
        // Says the menu itself came up, so a report can tell a panel the hook never sees apart
        // from a menu that got no row.
        HookStatus.bound(FAMILY, "menu list");
        List<Object> row = new ArrayList<>(items.size() + 1);
        try {
            restoreMovedCorners();
            for (Object item : items) {
                Built built = find(item);
                if (built == null) row.add(item);
                else built.retired = true;
            }
            if (anyEnabled()) {
                if (build(panel, row) > 0) HookStatus.bound(FAMILY, "menu row");
            }
            return sameRow(items, row) ? items : row;
        } catch (Throwable failure) {
            row.clear();
            for (Object item : items) {
                Built built = find(item);
                if (built == null) row.add(item);
                else built.retired = true;
            }
            HookStatus.threw(FAMILY, "menu row", failure);
            Logger.printException(() -> "Could not add Hushfeed's rows to the comment menu", failure);
            return sameRow(items, row) ? items : row;
        }
    }

    /**
     * Adds the switched-on owned rows after Report and answers how many, none when this comment's
     * account can't be acted on from here.
     */
    private static int build(Object panel, List<Object> row) throws ReflectiveOperationException {
        int report = reportIndex(row);
        if (report < 0 || panel == null) return 0;
        Object comment = commentOf(panel);
        Object user = comment == null ? null : Reflect.property(comment, "getUser", "user");
        if (user == null) return 0;
        String uid = uid(Reflect.string(user, "getUid", "uid"));
        String account = uid(SignedInUser.id());
        if (uid == null) return 0;
        // Signed out, or your own comment: nobody to block or look up.
        boolean someoneElse = account != null && !account.equals(uid);
        String handle = Reflect.firstNonBlank(Reflect.string(user, "getUniqueId", "uniqueId"));
        String name = handle != null ? "@" + handle
                : Reflect.firstNonBlank(Reflect.string(user, "getNickname", "nickname"), uid);
        String sticker = enabled(Kind.STICKER) ? StickerFilter.id(comment) : null;
        List<Kind> kinds = new ArrayList<>(Kind.values().length);
        for (Kind kind : Kind.values()) {
            if (!enabled(kind) || kind.needsAccount() && !someoneElse) continue;
            // The list of highlighted commenters goes by username.
            if (kind == Kind.HIGHLIGHT && handle == null) continue;
            if (kind == Kind.REPLIES && !AllReplies.offered(comment)) continue;
            if (kind == Kind.STICKER && (sticker == null || StickerFilter.blocked(sticker))) continue;
            kinds.add(kind);
        }
        if (kinds.isEmpty()) return 0;

        Object template = row.get(report);
        Shape shape = Shape.of(template.getClass());
        if (shape == null) return 0;
        Object reportStyle = shape.style.get(template);
        if (reportStyle == null) return 0;
        int corners = shape.corners.getInt(reportStyle);
        Integer fallback = (Integer) shape.icon.get(template);

        VideoAuthor author = new VideoAuthor(uid, Reflect.string(user, "getSecUid", "secUid"),
                Reflect.firstNonBlank(Reflect.string(user, "getUniqueId", "uniqueId"),
                        Reflect.string(user, "getNickname", "nickname")),
                Reflect.string(comment, "getCid", "cid"));
        int at = report;
        for (int i = 0; i < kinds.size(); i++) {
            Kind kind = kinds.get(i);
            // Only the last owned row closes the group, and only when Report did.
            Object style = shape.newStyle(reportStyle, i == kinds.size() - 1 ? corners & BOTTOM : 0);
            int own = glyph(kind, handle);
            Integer glyph = own != 0 ? Integer.valueOf(own) : fallback;
            Built built = new Built(kind, panel, comment, user, author, account, sticker, handle, name);
            Object owned = shape.constructor.newInstance(kind.key, glyph,
                    label(kind, comment, name, handle, uid), clickFor(shape, built), style, null);
            built.row = new WeakReference<>(owned);
            remember(built);
            row.add(++at, owned);
        }
        if ((corners & BOTTOM) != 0) {
            shape.corners.setInt(reportStyle, corners & ~BOTTOM);
            synchronized (MOVED) {
                MOVED.add(new Moved(reportStyle, shape.corners));
            }
        }
        return kinds.size();
    }

    /** The row's click callback, a proxy of the menu's one-method click interface. */
    private static Object clickFor(Shape shape, Built built) {
        return Proxy.newProxyInstance(shape.click.getClassLoader(), new Class<?>[]{shape.click},
                (proxy, method, arguments) -> {
                    switch (method.getName()) {
                        case "invoke":
                            if (arguments == null || arguments.length == 0) tapped(built);
                            return null;
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return arguments != null && arguments.length == 1 && proxy == arguments[0];
                        case "toString":
                            return built.kind.key;
                        default:
                            return null;
                    }
                });
    }

    private static void tapped(Built built) {
        switch (built.kind) {
            case BLOCK: click(built); break;
            case STICKER: blockSticker(built); break;
            case COUNTRY: lookUp(built); break;
            case ONLY: narrow(built); break;
            case HIGHLIGHT: highlight(built); break;
            case REPLIES: openReplies(built); break;
        }
    }

    /** The row whose key is TikTok's "report". */
    private static int reportIndex(List<?> row) {
        for (int i = 0; i < row.size(); i++) {
            Object item = row.get(i);
            if (item == null) continue;
            for (Field field : fields(item.getClass())) {
                if (field.getType() != String.class) continue;
                try {
                    if ("report".equals(field.get(item))) return i;
                } catch (IllegalAccessException ignored) {
                    // Not readable, so not the row we're after.
                }
            }
        }
        return -1;
    }

    /** The panel's one Comment field, whatever it is called on this build. */
    private static Object commentOf(Object panel) {
        Object found = null;
        int count = 0;
        for (Field field : fields(panel.getClass())) {
            if (!COMMENT.equals(field.getType().getName())) continue;
            count++;
            try {
                found = field.get(panel);
            } catch (IllegalAccessException ignored) {
                return null;
            }
        }
        if (count != 1) {
            HookStatus.missingMember(FAMILY, "field", panel.getClass().getName(), "one Comment");
            return null;
        }
        return found;
    }

    static String uidOf(Object comment) {
        Object user = Reflect.property(comment, "getUser", "user");
        return uid(Reflect.string(user, "getUid", "uid"));
    }

    private static String uid(String value) {
        return value != null && value.matches("[1-9][0-9]*") ? value : null;
    }

    private static boolean sameRow(List<?> before, List<?> after) {
        if (before.size() != after.size()) return false;
        for (int i = 0; i < before.size(); i++) if (before.get(i) != after.get(i)) return false;
        return true;
    }

    private static void restoreMovedCorners() {
        synchronized (MOVED) {
            for (Moved moved : MOVED) {
                Object style = moved.style.get();
                if (style == null) continue;
                try {
                    moved.corners.setInt(style, moved.corners.getInt(style) | BOTTOM);
                } catch (IllegalAccessException ignored) {
                    // The field was made accessible when it was found.
                }
            }
            MOVED.clear();
        }
    }

    /** Every instance field of [type] and its superclasses, made accessible. */
    private static List<Field> fields(Class<?> type) {
        List<Field> out = new ArrayList<>();
        for (Class<?> at = type; at != null && at != Object.class; at = at.getSuperclass()) {
            for (Field field : at.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                try {
                    field.setAccessible(true);
                    out.add(field);
                } catch (RuntimeException ignored) {
                    // A field the runtime won't open is one we don't need.
                }
            }
        }
        return out;
    }

    /**
     * How this build's menu row is made: its constructor taking key, icon, label, click, style and
     * a second callback, the style type with its one int of corner flags, and the row's fields.
     */
    private static final class Shape {
        final Constructor<?> constructor;
        final Class<?> click;
        final Field style;
        final Field icon;
        final Field corners;
        final Constructor<?> styleConstructor;
        final List<Field> styleFields;

        private Shape(Constructor<?> constructor, Field style, Field icon, Field corners,
                Constructor<?> styleConstructor, List<Field> styleFields) {
            this.constructor = constructor;
            this.click = constructor.getParameterTypes()[3];
            this.style = style;
            this.icon = icon;
            this.corners = corners;
            this.styleConstructor = styleConstructor;
            this.styleFields = styleFields;
        }

        static Shape of(Class<?> row) {
            Constructor<?> constructor = null;
            for (Constructor<?> candidate : row.getDeclaredConstructors()) {
                Class<?>[] types = candidate.getParameterTypes();
                if (types.length == 6 && types[0] == String.class && types[1] == Integer.class
                        && types[2] == String.class && types[3].isInterface() && types[5].isInterface()
                        && !types[4].isPrimitive() && !types[4].isInterface()) {
                    if (constructor != null) return missing(row, "one row constructor");
                    constructor = candidate;
                }
            }
            if (constructor == null) return missing(row, "a row constructor");
            constructor.setAccessible(true);
            Class<?> styleType = constructor.getParameterTypes()[4];
            Field style = single(fields(row), styleType);
            Field icon = single(fields(row), Integer.class);
            List<Field> styleFields = fields(styleType);
            Field corners = single(styleFields, int.class);
            Constructor<?>[] styleConstructors = styleType.getDeclaredConstructors();
            if (style == null || icon == null || corners == null || styleConstructors.length != 1) {
                return missing(row, "the row's style, icon and corner flags");
            }
            styleConstructors[0].setAccessible(true);
            return new Shape(constructor, style, icon, corners, styleConstructors[0], styleFields);
        }

        private static Shape missing(Class<?> row, String what) {
            HookStatus.missingMember(FAMILY, "constructor", row.getName(), what);
            return null;
        }

        private static Field single(List<Field> fields, Class<?> type) {
            Field found = null;
            for (Field field : fields) {
                if (field.getType() != type) continue;
                if (found != null) return null;
                found = field;
            }
            return found;
        }

        /**
         * A style like Report's with [corners]. The style's one constructor takes the corner flags
         * first, then Report's other values by type, and a trailing int of defaults left at zero.
         */
        Object newStyle(Object like, int corners) throws ReflectiveOperationException {
            Class<?>[] types = styleConstructor.getParameterTypes();
            Object[] arguments = new Object[types.length];
            boolean cornersGiven = false;
            for (int i = 0; i < types.length; i++) {
                if (types[i] == int.class) {
                    arguments[i] = cornersGiven ? 0 : corners;
                    cornersGiven = true;
                } else {
                    Field value = single(styleFields, types[i]);
                    arguments[i] = value != null ? value.get(like)
                            : types[i] == boolean.class ? Boolean.FALSE : null;
                }
            }
            Object style = styleConstructor.newInstance(arguments);
            this.corners.setInt(style, corners);
            return style;
        }
    }

    private static final class Moved {
        final WeakReference<Object> style;
        final Field corners;

        Moved(Object style, Field corners) {
            this.style = new WeakReference<>(style);
            this.corners = corners;
        }
    }

    // ---- the tap ----------------------------------------------------------------------

    private static final class Built {
        final Kind kind;
        final WeakReference<Object> panel;
        final WeakReference<Object> comment;
        final Object user;
        final VideoAuthor author;
        final String account;
        final String sticker;
        /** The username, without its @, or null when the comment carries none. */
        final String handle;
        final String name;
        WeakReference<Object> row = new WeakReference<>(null);
        volatile boolean retired;

        Built(Kind kind, Object panel, Object comment, Object user, VideoAuthor author, String account,
                String sticker, String handle, String name) {
            this.kind = kind;
            this.panel = new WeakReference<>(panel);
            this.comment = new WeakReference<>(comment);
            this.user = user;
            this.author = author;
            this.account = account;
            this.sticker = sticker;
            this.handle = handle;
            this.name = name;
        }
    }

    private static final class Pending {
        final Built built;
        final boolean undo;
        final BlockAuthorService.Callback callback;
        final AtomicBoolean completed = new AtomicBoolean();
        Pending nextUndo;

        Pending(Built built, boolean undo, BlockAuthorService.Callback callback) {
            this.built = built;
            this.undo = undo;
            this.callback = callback;
        }

        String key() { return built.account + ":" + built.author.uid; }
    }

    private static synchronized void remember(Built built) {
        find(null);
        BUILT.add(built);
    }

    private static synchronized Built find(Object row) {
        Built found = null;
        for (Iterator<Built> each = BUILT.iterator(); each.hasNext();) {
            Built built = each.next();
            Object held = built.row.get();
            if (held == null) each.remove();
            else if (held == row) found = built;
        }
        return found;
    }

    /** Whether [row] is an owned row. */
    static boolean owns(Object row) {
        return row != null && find(row) != null;
    }

    /**
     * The panel, while the row still belongs to the comment and account it was built for and
     * its switch is on; null otherwise.
     */
    private static Object stillFor(Built built) {
        Object panel = built.panel.get();
        if (built.retired || panel == null || !enabled(built.kind)) return null;
        // A panel reused for another comment is not this row's any more.
        Object comment = commentOf(panel);
        if (comment == null || comment != built.comment.get()
                || !built.author.uid.equals(uidOf(comment))) return null;
        if (built.kind.needsAccount() && !built.account.equals(uid(SignedInUser.id()))) return null;
        return panel;
    }

    /** The Only comments by @name row's tap, or Show all comments while they're the one shown. */
    private static void narrow(Built built) {
        try {
            Object panel = stillFor(built);
            if (panel == null) return;
            built.retired = true;
            dismiss(panel);
            if (OneCommenter.showing(built.author.uid)) OneCommenter.clear();
            else if (!OneCommenter.show(built.comment.get(), built.author.uid, built.name)) {
                notice(L10n.t("Couldn't filter these comments. Open them again."));
            }
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not narrow the comments to one person", failure);
            notice(L10n.t("Couldn't filter these comments. Open them again."));
        }
    }

    /** The Highlight row's tap. The list is a setting, so it holds on every video. */
    private static void highlight(Built built) {
        try {
            Object panel = stillFor(built);
            if (panel == null || built.handle == null) return;
            built.retired = true;
            dismiss(panel);
            CommentHighlight.change(built.handle, !CommentHighlight.listed(built.handle));
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not change who is highlighted", failure);
        }
    }

    /** The Show all replies row's tap, or Stop opening replies while they are being opened. */
    private static void openReplies(Built built) {
        try {
            Object panel = stillFor(built);
            if (panel == null) return;
            built.retired = true;
            dismiss(panel);
            AllReplies.toggle(built.comment.get());
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not open all of a comment's replies", failure);
        }
    }

    /** Changes only the local sticker list. Never post TikTok's user-blocked event for this row. */
    private static void blockSticker(Built built) {
        Object panel = stillFor(built);
        String id = built.sticker;
        if (panel == null || id == null || !id.equals(StickerFilter.id(built.comment.get()))
                || StickerFilter.blocked(id)) return;
        built.retired = true;
        Activity owner = Utils.getVisibleActivity();
        dismiss(panel);
        if (!StickerFilter.change(id, true)) return;
        String account = built.account;
        AtomicBoolean undone = new AtomicBoolean();
        showUndo(owner, L10n.t("Sticker blocked"), () -> {
            if (account.equals(SignedInUser.id()) && undone.compareAndSet(false, true)
                    && StickerFilter.change(id, false)) notice(L10n.t("Sticker unblocked"));
        });
    }

    private static void showUndo(Activity owner, String message, Runnable undo) {
        Feedback stand = feedbackForTests;
        if (stand != null) stand.undo(message, undo);
        else {
            ViewGroup root = owner == null || owner.isFinishing() || owner.isDestroyed()
                    ? null : owner.findViewById(android.R.id.content);
            BlockAuthorOverlay.showUndoBanner(root, message, undo);
        }
    }

    /** The country row's tap: closes the menu and asks TikTok where the account is based. */
    private static void lookUp(Built built) {
        try {
            Object panel = stillFor(built);
            if (panel == null) return;
            built.retired = true;
            dismiss(panel);
            AccountCountry.Callback answered = answer -> notice(AccountCountry.answered(built.author.uid, answer));
            Lookup stand = lookupForTests;
            if (stand != null) stand.lookup(built.author.uid, built.author.secUid, answered);
            else AccountCountry.lookup(built.author.uid, built.author.secUid, answered);
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not look up the commenter's country", failure);
            notice(AccountCountry.answered(built.author.uid, AccountCountry.failed()));
        }
    }

    /** The Block row's tap. Acts only for the comment and account the row was built for. */
    private static void click(Built built) {
        try {
            Object panel = stillFor(built);
            if (panel == null) return;
            built.retired = true;
            Activity activity = Utils.getVisibleActivity();
            WeakReference<Activity> from = new WeakReference<>(activity);
            dismiss(panel);
            BlockAuthorService.Callback blocked = result -> {
                if (!built.account.equals(SignedInUser.id())) return;
                if (result != BlockAuthorService.Result.CONFIRMED) {
                    notice(BlockAuthorMessages.blockFailure(Utils.getContext(), result, built.author.label()));
                    return;
                }
                removeComments(built.user);
                // An older banner's Undo already follows this block. Don't add another.
                synchronized (IN_FLIGHT) {
                    Pending pending = IN_FLIGHT.get(built.account + ":" + built.author.uid);
                    if (pending != null && pending.undo) return;
                }
                AtomicBoolean undone = new AtomicBoolean();
                Runnable undo = () -> {
                    if (!built.account.equals(SignedInUser.id()) || !undone.compareAndSet(false, true)) return;
                    request(built, true, outcome -> {
                        if (built.account.equals(SignedInUser.id())) notice(BlockAuthorMessages.unblockResult(
                                Utils.getContext(), outcome, built.author.label()));
                    });
                };
                showUndo(from.get(), L10n.f("Blocked %1$s", built.author.label()), undo);
            };
            // Ask before (#639) asks first; a Cancel sends nothing.
            AskBefore.askFirst("Block this creator?", () -> request(built, false, blocked));
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not block the commenter from the comment menu", failure);
            notice(BlockAuthorMessages.blockFailure(Utils.getContext(), BlockAuthorService.Result.UNCONFIRMED,
                    built.author.label()));
        }
    }

    private static void request(Built built, boolean undo, BlockAuthorService.Callback callback) {
        Pending operation = new Pending(built, undo, callback);
        synchronized (IN_FLIGHT) {
            Pending active = IN_FLIGHT.get(operation.key());
            if (active != null) {
                // The banner has already gone. Keep its Undo until the block it follows finishes,
                // rather than consuming the tap without sending it.
                if (undo && !active.undo && active.nextUndo == null) active.nextUndo = operation;
                return;
            }
            IN_FLIGHT.put(operation.key(), operation);
        }
        dispatch(operation);
    }

    private static void dispatch(Pending operation) {
        Built built = operation.built;
        BlockAuthorService.Callback complete = result -> {
            if (!operation.completed.compareAndSet(false, true)) return;
            Pending next;
            synchronized (IN_FLIGHT) {
                next = operation.nextUndo;
                if (next == null) IN_FLIGHT.remove(operation.key());
                else IN_FLIGHT.put(operation.key(), next);
            }
            try { operation.callback.onResult(result); }
            finally { if (next != null) dispatch(next); }
        };
        if (!built.account.equals(SignedInUser.id())) {
            complete.onResult(BlockAuthorService.Result.UNCONFIRMED);
            return;
        }
        try {
            Transport stand = transportForTests;
            if (stand != null) stand.request(built.author, built.account, operation.undo, complete);
            else if (operation.undo) BlockAuthorService.unblock(built.author, built.account, complete);
            else BlockAuthorService.block(built.author, built.account, complete);
        } catch (RuntimeException failure) {
            complete.onResult(BlockAuthorService.Result.UNCONFIRMED);
            Logger.printException(() -> "Could not queue the comment menu block request", failure);
        }
    }

    /** Closes the menu's sheet, the way TikTok's own rows do before they act. */
    private static void dismiss(Object panel) {
        try {
            Class<?> dialog = Class.forName(DIALOG, false, panel.getClass().getClassLoader());
            for (Field field : fields(panel.getClass())) {
                if (!dialog.isAssignableFrom(field.getType())) continue;
                Object sheet = field.get(panel);
                if (sheet == null) continue;
                dialog.getMethod("dismissAllowingStateLoss").invoke(sheet);
                return;
            }
        } catch (ClassNotFoundException ignored) {
            // No fragment library, no sheet to close.
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not close the comment menu", failure);
        }
    }

    /**
     * Posts TikTok's user-blocked event with the commenter, as a block from their profile does.
     * The comment list's delete model answers it by taking that account's comments out.
     */
    static void removeComments(Object user) {
        try {
            if (user == null) return;
            Class<?> model = Class.forName(DELETE_VM, false, user.getClass().getClassLoader());
            Class<?> event = null;
            for (Method method : model.getDeclaredMethods()) {
                if (!method.getName().equals("onUserBlockedEvent") || method.getParameterTypes().length != 1) continue;
                if (event != null) {
                    HookStatus.missingMember(FAMILY, "method", DELETE_VM, "one onUserBlockedEvent");
                    return;
                }
                event = method.getParameterTypes()[0];
            }
            if (event == null) {
                HookStatus.missingMember(FAMILY, "method", DELETE_VM, "onUserBlockedEvent");
                return;
            }
            Field holder = null;
            for (Field field : fields(event)) {
                if (!field.getType().isInstance(user) || field.getType() == Object.class) continue;
                if (holder != null) return;
                holder = field;
            }
            if (holder == null) {
                HookStatus.missingMember(FAMILY, "field", event.getName(), "the blocked User");
                return;
            }
            Constructor<?> create = event.getDeclaredConstructor();
            create.setAccessible(true);
            Object posted = create.newInstance();
            holder.set(posted, user);
            event.getMethod("post").invoke(posted);
            HookStatus.bound(FAMILY, "comments removed");
        } catch (Throwable failure) {
            HookStatus.threw(FAMILY, "comments removed", failure);
            Logger.printException(() -> "Could not take the blocked commenter's comments out", failure);
        }
    }

    private static void notice(String message) {
        Feedback stand = feedbackForTests;
        if (stand != null) stand.notice(message);
        else Utils.showToastLong(message);
    }

    interface Transport {
        void request(VideoAuthor author, String account, boolean undo, BlockAuthorService.Callback callback);
    }
    interface Feedback { void undo(String message, Runnable undo); void notice(String message); }
    interface Lookup { void lookup(String uid, String secUid, AccountCountry.Callback callback); }
    static volatile Transport transportForTests;
    static volatile Feedback feedbackForTests;
    static volatile Lookup lookupForTests;
}
