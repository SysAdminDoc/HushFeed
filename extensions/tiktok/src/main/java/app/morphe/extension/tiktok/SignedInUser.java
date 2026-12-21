/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok;

import java.lang.reflect.Method;

/**
 * The signed-in account's uid, read from TikTok's account service by its real names. The
 * lookups are made once; the id is read on every call, since the account can change.
 */
public final class SignedInUser {
    private static final String SERVICE_MANAGER_CLASS =
            "com.ss.android.ugc.aweme.framework.services.ServiceManager";
    private static final String ACCOUNT_USER_SERVICE_CLASS =
            "com.ss.android.ugc.aweme.IAccountUserService";

    /** So a test can stand in for the account service, which needs the host running. Empty is signed out. */
    public static volatile String idForTests;
    /** The handle a test stands in with, read while {@link #idForTests} is set. */
    public static volatile String handleForTests;
    /** The secure uid a test stands in with, read while {@link #idForTests} is set. */
    public static volatile String secIdForTests;

    private static volatile Lookups lookups;
    private static volatile boolean unavailable;

    private static final class Lookups {
        final Object manager;
        final Class<?> accountClass;
        final Method getService;
        final Method isLogin;
        final Method getCurUserId;

        Lookups(Object manager, Class<?> accountClass, Method getService, Method isLogin, Method getCurUserId) {
            this.manager = manager;
            this.accountClass = accountClass;
            this.getService = getService;
            this.isLogin = isLogin;
            this.getCurUserId = getCurUserId;
        }
    }

    /** A failed account lookup is not evidence that the viewer is signed out. */
    public static boolean confirmedGuest() {
        String forTests = idForTests;
        if (forTests != null) return forTests.isEmpty();
        Lookups found = lookups();
        if (found == null) return false;
        try {
            Object service = found.getService.invoke(found.manager, found.accountClass);
            return service != null && Boolean.FALSE.equals(found.isLogin.invoke(service));
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return false;
        }
    }

    /** The uid, or null when nobody is signed in or the service can't be read on this build. */
    public static String id() {
        String forTests = idForTests;
        if (forTests != null) return forTests.isEmpty() ? null : forTests;
        Lookups found = lookups();
        if (found == null) return null;
        try {
            Object service = found.getService.invoke(found.manager, found.accountClass);
            if (service == null || !Boolean.TRUE.equals(found.isLogin.invoke(service))) return null;
            Object id = found.getCurUserId.invoke(service);
            return id instanceof String && !((String) id).isEmpty() ? (String) id : null;
        } catch (Throwable ignored) {
            // Not signed in yet, or the service is still starting. Whoever asks treats it as unknown.
            return null;
        }
    }

    /**
     * The signed-in account's handle without the @, or null. For text that names the account,
     * so it looks its members up on each call rather than keeping them.
     */
    public static String handle() {
        if (idForTests != null) {
            String forTests = handleForTests;
            return forTests == null || forTests.isEmpty() ? null : forTests;
        }
        return curUserString("getUniqueId");
    }

    /** The TikTok name a test stands in with, read while {@link #idForTests} is set. */
    public static volatile String nicknameForTests;

    /** The signed-in account's TikTok name, the one shown above the handle, or null. */
    public static String nickname() {
        if (idForTests != null) {
            String forTests = nicknameForTests;
            return forTests == null || forTests.isEmpty() ? null : forTests;
        }
        return curUserString("getNickname");
    }

    /**
     * The signed-in account's secure uid, the id TikTok's own list requests carry, or null.
     */
    public static String secId() {
        if (idForTests != null) {
            String forTests = secIdForTests;
            return forTests == null || forTests.isEmpty() ? null : forTests;
        }
        return curUserString("getSecUid");
    }

    /** The following count a test stands in with, read while {@link #idForTests} is set. */
    public static volatile int followingCountForTests;
    public static volatile int followerCountForTests;

    /**
     * How many accounts the signed-in account follows, by the number its own profile shows, or
     * -1 when it can't be read (#663). TikTok keeps it on the account it's signed in to and
     * refreshes it when the profile loads, so it can run behind a list read just now.
     */
    public static int followingCount() {
        if (idForTests != null) return followingCountForTests > 0 ? followingCountForTests : -1;
        Object value = curUserValue("getFollowingCount");
        return value instanceof Number && ((Number) value).intValue() > 0 ? ((Number) value).intValue() : -1;
    }

    /** The matching profile counter for people following you (#663). */
    public static int followerCount() {
        if (idForTests != null) return followerCountForTests > 0 ? followerCountForTests : -1;
        Object value = curUserValue("getFollowerCount");
        return value instanceof Number && ((Number) value).intValue() > 0 ? ((Number) value).intValue() : -1;
    }

    private static String curUserString(String getter) {
        Object value = curUserValue(getter);
        return value instanceof String && !((String) value).isEmpty() ? (String) value : null;
    }

    private static Object curUserValue(String getter) {
        Lookups found = lookups();
        if (found == null) return null;
        try {
            Object service = found.getService.invoke(found.manager, found.accountClass);
            if (service == null || !Boolean.TRUE.equals(found.isLogin.invoke(service))) return null;
            Object user = found.accountClass.getMethod("getCurUser").invoke(service);
            if (user == null) return null;
            return user.getClass().getMethod(getter).invoke(user);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Lookups lookups() {
        Lookups found = lookups;
        if (found != null || unavailable) return found;
        try {
            Class<?> managerClass = Class.forName(SERVICE_MANAGER_CLASS);
            Class<?> accountClass = Class.forName(ACCOUNT_USER_SERVICE_CLASS);
            found = new Lookups(managerClass.getMethod("get").invoke(null), accountClass,
                    managerClass.getMethod("getService", Class.class),
                    accountClass.getMethod("isLogin"), accountClass.getMethod("getCurUserId"));
            lookups = found;
            return found;
        } catch (ClassNotFoundException | NoSuchMethodException missing) {
            // A build where the account service moved. Nothing will find it later either.
            unavailable = true;
            return null;
        } catch (Throwable early) {
            // The manager isn't ready yet; the next call asks again.
            return null;
        }
    }

    private SignedInUser() {}
}
