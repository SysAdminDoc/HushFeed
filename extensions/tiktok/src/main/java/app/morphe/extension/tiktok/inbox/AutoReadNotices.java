/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.graphics.Rect;
import android.view.View;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;

/** As on the two notice pages, the read flag goes on the first page request. Chats are separate. */
public final class AutoReadNotices {
    private static final AtomicBoolean RUNNING = new AtomicBoolean();
    private static final int ACTIVITY = 1, FOLLOWERS = 2;
    private static final int[] ACTIVITY_GROUPS = {13, 1000, 602, 3, 44, 84, 26};
    private static final int[] FOLLOWER_GROUPS = {534};
    private static final String HOST = "com.ss.android.ugc.aweme.";
    private static final String BEAN = HOST + "notice.repo.list.bean.";

    private AutoReadNotices() {}

    public static void opened(Object fragment) {
        if (!Settings.INBOX_AUTO_READ.get()) return;
        Object root = Reflect.invoke(fragment, "getView");
        String account = SignedInUser.id();
        if (!(root instanceof View) || account == null) return;
        View view = (View) root;
        // The host can resume a preloaded tab before selecting it.
        view.post(() -> {
            if (!view.isAttachedToWindow() || !view.isShown() || !view.hasWindowFocus()
                    || !view.getGlobalVisibleRect(new Rect()) || Reflect.invoke(fragment, "getView") != view
                    || !Boolean.TRUE.equals(Reflect.invoke(fragment, "isVisible"))
                    || !Boolean.TRUE.equals(Reflect.invoke(fragment, "isResumed"))
                    || !current(account) || !RUNNING.compareAndSet(false, true)) return;
            if (!Utils.runOnBackgroundThread(() -> {
                try {
                    read(account, new Notices(account));
                } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                    Logger.printInfo(() -> "Inbox notice service unavailable");
                } finally {
                    RUNNING.set(false);
                }
            })) RUNNING.set(false);
        });
    }

    private static boolean current(String account) {
        return account != null && Settings.INBOX_AUTO_READ.get() && account.equals(SignedInUser.id());
    }

    interface Host {
        int count(int entrance) throws ReflectiveOperationException;
        boolean mark(int entrance) throws ReflectiveOperationException;
        void clear(int entrance) throws ReflectiveOperationException;
    }

    static void read(String account, Host host) {
        for (int entrance : new int[]{ACTIVITY, FOLLOWERS}) {
            if (!current(account)) return;
            try {
                int unread = host.count(entrance);
                if (unread > 0 && current(account) && host.mark(entrance)
                        && current(account) && unread == host.count(entrance)) host.clear(entrance);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                // Don't log a network exception with an account's request URL.
                Logger.printInfo(() -> "Inbox notice row kept its unread badge");
            }
        }
    }

    /** Look up the obfuscated methods by the native types on each side. */
    private static Method method(Class<?> type, Class<?> result, Class<?>... args) throws NoSuchMethodException {
        for (Method candidate : type.getDeclaredMethods()) {
            if (candidate.getReturnType() == result && Arrays.equals(args, candidate.getParameterTypes())) {
                return candidate;
            }
        }
        throw new NoSuchMethodException(type.getName());
    }

    private static final class Notices implements Host {
        private final String account;
        private final Object service, dependency;
        private final Method count, clear;
        private final Object[] keys;
        private final int[] observed = new int[3];

        Notices(String account) throws ReflectiveOperationException {
            this.account = account;
            Class<?> manager = Class.forName(HOST + "framework.services.ServiceManager");
            Class<?> type = Class.forName(HOST + "notice.api.services.INoticeCountService");
            Class<?> key = Class.forName(HOST + "notice.api.bean.EntranceKey");
            service = manager.getMethod("getService", Class.class).invoke(manager.getMethod("get").invoke(null), type);
            count = method(type, int.class, key);
            clear = method(type, void.class, key);
            keys = new Object[]{null, key.getConstructor(int.class, String.class).newInstance(ACTIVITY, null),
                    key.getConstructor(int.class, String.class).newInstance(FOLLOWERS, null)};
            dependency = Class.forName(HOST + "ecommerce.dependency.notice.NoticeDependencyService")
                    .getConstructor().newInstance();
        }

        private int[] groups(int row) {
            return row == ACTIVITY ? ACTIVITY_GROUPS : FOLLOWER_GROUPS;
        }

        @Override public int count(int row) throws ReflectiveOperationException {
            int visible = (int) count.invoke(service, keys[row]);
            int underlying = (int) dependency.getClass().getMethod("getUnreadSingleGroupSum", int[].class)
                    .invoke(dependency, groups(row));
            return observed[row] = Math.max(visible, 0) + Math.max(underlying, 0);
        }

        @Override public boolean mark(int row) throws ReflectiveOperationException {
            Object response = row == ACTIVITY ? activity() : followers();
            if (!Integer.valueOf(0).equals(Reflect.readField(response, "status_code"))) return false;
            if (row == FOLLOWERS) return Reflect.readField(response, "data") instanceof List;
            Object notices = Reflect.readField(response, "notices");
            if (notices instanceof List) {
                for (Object notice : (List<?>) notices) {
                    if (Integer.valueOf(602).equals(Reflect.readField(notice, "group"))) return true;
                }
            }
            return false;
        }

        private Object activity() throws ReflectiveOperationException {
            Object notice = Class.forName(BEAN + "MultiNotice")
                    .getConstructor(int.class, long.class, long.class, int.class, int.class)
                    .newInstance(602, 0L, 0L, 20, 1);
            Class<?> api = Class.forName(HOST + "notification.api.MusNotificationApiManager");
            // Both (int, List) overloads call the same notice list API. The third-argument
            // overload also loads unrelated Shop notices and needs a live page observer.
            Method fetch = method(api, Class.forName(BEAN + "NoticeListsResponse"), int.class, List.class);
            return current(account) ? fetch.invoke(null, 0, Collections.singletonList(notice)) : null;
        }

        private Object followers() throws ReflectiveOperationException {
            Class<?> manager = Class.forName(HOST + "inbox.api.MultiApiManager");
            Class<?> api = Class.forName(manager.getName() + "$API");
            Object receiver = method(manager, api).invoke(null);
            Class<?>[] signature = {boolean.class, int.class, int.class, long.class, long.class, long.class,
                    int.class, String.class, long.class, String.class};
            for (Method fetch : api.getDeclaredMethods()) {
                if (!Arrays.equals(fetch.getParameterTypes(), signature)) continue;
                // need_follow_request=false, is_mark_read=1. No action on pending requests.
                Object stream = fetch.invoke(receiver, false, 1, 20, 0L, 0L, 0L, 0, "{}", 0L, "");
                Method first = method(fetch.getReturnType(), Object.class);
                if (Modifier.isStatic(first.getModifiers()) || !current(account)) return null;
                return first.invoke(stream);
            }
            return null;
        }

        @Override public void clear(int row) {
            int expected = observed[row];
            Utils.runOnMainThread(() -> {
                try {
                    if (!current(account) || expected != count(row)) return;
                    dependency.getClass().getMethod("clearUnreadCount", int[].class).invoke(dependency, groups(row));
                    clear.invoke(service, keys[row]);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                    Logger.printInfo(() -> "Inbox notice counts will refresh with the next update");
                }
            });
        }
    }
}
