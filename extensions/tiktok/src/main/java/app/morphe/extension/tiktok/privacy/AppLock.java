/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.privacy;

import android.app.Activity;
import android.app.Application;
import android.app.Fragment;
import android.app.FragmentManager;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.RequiresApi;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.Executor;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.settings.HushfeedSettingsActivity;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;
import app.morphe.extension.tiktok.settings.preference.ShimmerTitle;
import app.morphe.extension.tiktok.wellbeing.SessionLockOverlay;
import app.morphe.extension.tiktok.wellbeing.SessionPlaybackHold;

import com.bytedance.ies.ugc.aweme.commercialize.compliance.personalization.AdPersonalizationActivity;

/**
 * Keeps TikTok behind the phone's own unlock.
 *
 * <p>It covers rather than redirects. Each of TikTok's screens that starts while the lock is up
 * gets an opaque panel on its decor view before its first frame, so the screen a shared link
 * opened is still the one underneath, intent and all, and is simply uncovered once the reader
 * unlocks. The lock comes up when the process starts and when TikTok comes back after longer
 * in the background than the chosen delay. The ask is BiometricPrompt from Android 9, with the
 * screen lock offered in the same prompt from Android 10, and the system's confirm-credential
 * screen before that. A phone with no screen lock is let in and told why.
 *
 * <p>The callbacks are registered from the host application's attachBaseContext, before any
 * activity exists, so the trampoline a link opens through is covered as well as the feed.
 *
 * <p>With Only lock the Inbox on, the feed opens freely and the same cover goes over the Inbox tab, a
 * chat, a notification page and Hushfeed's own settings, where the lock could be turned off. Those
 * can sit inside TikTok's main screen, so each screen in front is looked at before every frame it
 * draws, and one that turned to the Inbox is covered before that frame shows. The delay then counts
 * from leaving the Inbox rather than TikTok.
 */
@SuppressWarnings("deprecation")
public final class AppLock {
    static final String COVER_TAG = "hushfeed_app_lock";
    static final String CREDENTIAL_TAG = "hushfeed_app_lock_credential";
    /** Long enough for a link's trampoline to hand over and finish before anything is asked. */
    static final long ASK_DELAY_MS = 250;
    private static final long NEVER = Long.MIN_VALUE;
    private static final String USE_BIOMETRIC = "android.permission.USE_BIOMETRIC";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private enum Asking { NONE, PROMPT, CREDENTIAL }

    private static boolean installed;
    private static Boolean mainProcess;
    private static final Set<Activity> STARTED = weakSet();
    private static final Set<Activity> COVERED = weakSet();
    /** Windows given FLAG_SECURE on the way out, below Android 13, to take off on return. */
    private static final Set<Activity> SECURED = weakSet();
    /** Screens told to leave no recents screenshot, Android 13 and up. */
    private static final Set<Activity> UNSNAPPED = weakSet();
    /**
     * Windows of a covered screen's own taken off the screen while the lock is up, with the
     * visibility each had. A dialog, a popup or a bottom sheet is a window above the decor, out of
     * the cover's reach.
     */
    private static final WeakHashMap<View, Integer> TUCKED = new WeakHashMap<>();
    /** The window manager whose list of windows tells the lock about each one as it opens. */
    private static WeakReference<Object> watchedWindows = new WeakReference<>(null);
    private static Field windowViews;
    /** WindowManagerGlobal once found: there's one for the life of the process. */
    private static Object windowManagerGlobal;
    /** The lock WindowManagerGlobal changes its list of windows under, once read. */
    private static Object windowManagerLock;
    private static boolean windowLockUnreadable;
    private static boolean windowsUnreadable;
    private static boolean windowsUnwatchable;
    /** Leaves the window list alone, as on an Android where it can't be swapped. */
    static boolean unwatchedForTests;
    private static WeakReference<Activity> resumed = new WeakReference<>(null);
    /** A new process has been away, which is how a cold start counts. */
    private static boolean away = true;
    private static long leftAt = NEVER;
    /**
     * When TikTok went into a picture-in-picture window. That pauses its screen but never stops
     * it, so a return from it is seen at the resume rather than the start.
     */
    private static long pipAt = NEVER;
    private static boolean locked;
    private static Asking asking = Asking.NONE;
    /** The reader closed the prompt. The panel's button asks again; nothing else does. */
    private static boolean declined;
    private static int systemCancels;
    private static boolean toldNoScreenLock;

    /** Stands in for the system prompt in tests, which Robolectric can't show. */
    interface Asker {
        void ask(Activity activity);
    }

    static Asker askerForTests;

    private static final Runnable ASK = () -> guard(() -> {
        Activity activity = resumed.get();
        if (activity != null && !declined && (!inboxOnly() || COVERED.contains(activity))) ask(activity);
    });

    /** TikTok's chat, message request and call screens. A call has to be answerable, so those stay open. */
    private static final String CHAT_SCREENS = "com.ss.android.ugc.aweme.im.";
    private static final String CALL_SCREENS = "com.ss.android.ugc.aweme.im.callroom.";
    /** The pages notifications open in. */
    private static final String NOTICE_SCREENS = "com.ss.android.ugc.aweme.notification.";
    /** The views of the chats open now. TikTok opens one in a screen of its own or inside the one in front. */
    private static final Set<View> CHAT_PAGES = Collections.newSetFromMap(new WeakHashMap<>());
    /** Screens looked at before each frame, for Only lock the Inbox. */
    private static final Set<Activity> WATCHED = weakSet();
    private static WeakReference<View> inboxTab = new WeakReference<>(null);
    /** The screen was laid out since the Inbox tab was last looked for. */
    private static boolean lookForInboxTab = true;
    /** The screen in front is the Inbox, a chat or another one Only lock the Inbox covers. */
    private static boolean inboxInFront;
    private static long inboxLeftAt = NEVER;

    private AppLock() {
    }

    private static Set<Activity> weakSet() {
        return Collections.newSetFromMap(new WeakHashMap<>());
    }

    /**
     * From the host application's attachBaseContext, right after its call to the framework's.
     * Nothing here reads a setting: the extension's context is set just after this.
     */
    public static void install(Context context) {
        try {
            if (installed || !(context instanceof Application)) return;
            installed = true;
            ((Application) context).registerActivityLifecycleCallbacks(CALLBACKS);
        } catch (Throwable error) {
            Logger.printInfo(() -> "App lock could not follow TikTok's screens: " + error);
        }
    }

    private static final Application.ActivityLifecycleCallbacks CALLBACKS =
            new Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityStarted(Activity activity) {
                    guard(() -> onStarted(activity));
                }

                @Override public void onActivityResumed(Activity activity) {
                    guard(() -> onResumed(activity));
                }

                // Before TikTok's own pause, so the flag is in as early as an app can put it.
                @Override public void onActivityPrePaused(Activity activity) {
                    guard(() -> hideFromRecents(activity));
                }

                @Override public void onActivityPaused(Activity activity) {
                    guard(() -> onPaused(activity));
                }

                @Override public void onActivityStopped(Activity activity) {
                    guard(() -> onStopped(activity));
                }

                @Override public void onActivityCreated(Activity activity, Bundle state) {
                }

                @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {
                }

                @Override public void onActivityDestroyed(Activity activity) {
                }
            };

    /** Every callback runs inside TikTok's own lifecycle, where nothing may escape. */
    private static void guard(Runnable step) {
        try {
            step.run();
        } catch (Throwable error) {
            Logger.printException(() -> "App lock failed", error);
        }
    }

    /** The safe mode screens run in a process of their own and stay out of this. */
    private static boolean inMainProcess() {
        Boolean known = mainProcess;
        if (known == null) {
            known = Utils.isMainProcess();
            mainProcess = known;
        }
        return known;
    }

    /** Kept while Hushfeed is paused, so pausing is no way past the lock. */
    private static boolean enabled() {
        return Settings.APP_LOCK.get();
    }

    /** The feed opens freely, and only the Inbox and what belongs to it ask. */
    private static boolean inboxOnly() {
        return SettingsStatus.appLockInboxEnabled && Settings.APP_LOCK_INBOX_ONLY.get() && enabled();
    }

    static long timeoutMillis() {
        try {
            return Math.max(0L, Long.parseLong(Settings.APP_LOCK_TIMEOUT.get().trim())) * 60_000L;
        } catch (NumberFormatException unreadable) {
            return 0L;
        }
    }

    private static void onStarted(Activity activity) {
        if (!inMainProcess()) return;
        STARTED.add(activity);
        boolean enabled = enabled();
        boolean inboxOnly = inboxOnly();
        if (away) {
            away = false;
            if (enabled && !inboxOnly && !locked && (leftAt == NEVER
                    || SystemClock.elapsedRealtime() - leftAt >= timeoutMillis())) {
                lock(activity);
            }
        }
        if (locked && !enabled) unlock(false);
        // Before the screen's first frame, which comes after its resume. A dialog left open on the
        // way out comes back with its screen, so it goes as well.
        if (inboxOnly) {
            lookForInboxTab = true;
            followInbox(activity, true);
        } else if (locked) {
            cover(activity);
            tuckAll();
        }
        syncRecentsScreenshot(activity, inboxOnly ? inboxIn(activity) : enabled);
    }

    private static void onResumed(Activity activity) {
        if (!inMainProcess()) return;
        resumed = new WeakReference<>(activity);
        boolean inboxOnly = inboxOnly();
        // Back from the small window to the whole app: the same check as a start after leaving.
        // Split screen isn't leaving, since TikTok stays on the screen the whole time.
        if (pipAt != NEVER && !inPictureInPicture(activity)) {
            long since = pipAt;
            pipAt = NEVER;
            if (enabled() && !inboxOnly && !locked && SystemClock.elapsedRealtime() - since >= timeoutMillis()) {
                lock(activity);
            }
        }
        if (inboxOnly) {
            lookForInboxTab = true;
            followInbox(activity, true);
            watchForInbox(activity);
        }
        if (locked && (!inboxOnly || inboxIn(activity))) keepCovered(activity);
        showInRecentsAgain(activity);
        syncRecentsScreenshot(activity, inboxOnly ? inboxIn(activity) : enabled());
    }

    private static void keepCovered(Activity activity) {
        if (!cover(activity)) {
            // A screen with no content of its own gets its decor only after this resume.
            MAIN.post(() -> guard(() -> {
                if (locked && !activity.isFinishing()) cover(activity);
            }));
        }
        tuckAll();
        // A screen of TikTok's in front means the confirm screen isn't. Its answer comes before
        // the resume of the screen that asked, so one still outstanding was left behind, as when
        // a link's trampoline asked and then finished.
        if (asking == Asking.CREDENTIAL) asking = Asking.NONE;
        if (!declined && asking == Asking.NONE) {
            MAIN.removeCallbacks(ASK);
            MAIN.postDelayed(ASK, ASK_DELAY_MS);
        }
    }

    private static void onPaused(Activity activity) {
        if (!inMainProcess()) return;
        if (resumed.get() == activity) resumed = new WeakReference<>(null);
        // Home from a video or a LIVE that goes on in a small window. The screen stays started,
        // so the stop that marks TikTok as left never comes while the window is up.
        if (inPictureInPicture(activity)) onPictureInPictureEntered();
        hideFromRecents(activity);
    }

    /** Android can report the window only after onPause, without ever stopping the activity. */
    public static void onPictureInPictureEntered() {
        if (pipAt == NEVER && inMainProcess() && enabled() && !locked) {
            pipAt = SystemClock.elapsedRealtime();
        }
    }

    private static boolean inPictureInPicture(Activity activity) {
        return Build.VERSION.SDK_INT >= 24 && activity.isInPictureInPictureMode();
    }

    private static void onStopped(Activity activity) {
        if (!inMainProcess()) return;
        STARTED.remove(activity);
        // A rotation stops the screen and starts its replacement, and the confirm screen stops
        // TikTok while it asks. Neither is TikTok being left. Asking only happens while locked,
        // and the cover stays up through a return, so a Home press then needs nothing here.
        if (!STARTED.isEmpty() || activity.isChangingConfigurations() || asking != Asking.NONE) return;
        away = true;
        // Closing the small window ends a time away that began when it opened.
        leftAt = pipAt != NEVER ? pipAt : SystemClock.elapsedRealtime();
        pipAt = NEVER;
        declined = false;
        systemCancels = 0;
        if (inboxInFront) {
            inboxInFront = false;
            inboxLeftAt = leftAt;
        }
    }

    // ------------------------------------------------------------------ only the Inbox

    /** A chat's page was made, in whichever screen TikTok opened it. Hooked at its onViewCreated. */
    public static void onChatPage(View page) {
        if (page != null) guard(() -> CHAT_PAGES.add(page));
    }

    /**
     * Whether {@code activity} shows something Only lock the Inbox covers. Hushfeed's own settings
     * count, since the lock is turned off there and the notification log is read there.
     */
    private static boolean inboxIn(Activity activity) {
        if (activity instanceof HushfeedSettingsActivity || activity instanceof AdPersonalizationActivity) return true;
        String name = activity.getClass().getName();
        if (name.startsWith(CHAT_SCREENS) && !name.startsWith(CALL_SCREENS) || name.startsWith(NOTICE_SCREENS)) return true;
        ViewGroup decor = decorOf(activity);
        if (decor == null) return false;
        View tab = inboxTabIn(activity, decor);
        if (tab != null && tab.isSelected()) return true;
        for (View page : CHAT_PAGES) {
            if (page != null && page.isShown() && page.getRootView() == decor) return true;
        }
        return false;
    }

    /** The bottom bar's Inbox tab, looked for again only once the screen has been laid out since. */
    private static View inboxTabIn(Activity activity, View decor) {
        if (!FeedVisibility.isMainFeed(activity)) return null;
        View tab = inboxTab.get();
        if (tab != null && tab.getRootView() == decor) return tab;
        if (!lookForInboxTab) return null;
        lookForInboxTab = false;
        tab = FeedVisibility.inboxTabView(activity);
        inboxTab = new WeakReference<>(tab);
        return tab;
    }

    /**
     * Locks as the Inbox comes to the front, covers it while the lock is up, and takes the cover off
     * once the reader has gone back to the feed. {@code arriving} is a screen starting, which isn't
     * the one in front yet. Answers whether the cover went up just now.
     */
    private static boolean followInbox(Activity activity, boolean arriving) {
        boolean front = resumed.get() == activity;
        if (!inboxIn(activity)) {
            if (COVERED.remove(activity)) {
                uncover(activity);
                untuckAll();
                SessionPlaybackHold.releaseForLock(true);
            }
            if (front && inboxInFront) {
                inboxInFront = false;
                inboxLeftAt = SystemClock.elapsedRealtime();
                // The next visit asks again, however this one ended.
                declined = false;
                systemCancels = 0;
                MAIN.removeCallbacks(ASK);
            }
            return false;
        }
        if ((front || arriving) && !inboxInFront) {
            inboxInFront = true;
            if (!locked && (inboxLeftAt == NEVER
                    || SystemClock.elapsedRealtime() - inboxLeftAt >= timeoutMillis())) {
                lock(activity);
            }
        }
        if (!locked || !front && !arriving) return false;
        ViewGroup decor = decorOf(activity);
        if (decor == null || coverIn(decor) != null || !cover(activity)) return false;
        tuckAll();
        SessionPlaybackHold.pauseForLock();
        if (front && !declined && asking == Asking.NONE) {
            MAIN.removeCallbacks(ASK);
            MAIN.postDelayed(ASK, ASK_DELAY_MS);
        }
        return true;
    }

    private static void watchForInbox(Activity activity) {
        ViewGroup decor = decorOf(activity);
        if (decor == null || !WATCHED.add(activity)) return;
        InboxWatch watch = new InboxWatch(activity);
        decor.getViewTreeObserver().addOnGlobalLayoutListener(watch);
        decor.getViewTreeObserver().addOnPreDrawListener(watch);
    }

    /** Looks at the screen in front before each frame, since its tabs and chats change without a new screen. */
    private static final class InboxWatch
            implements ViewTreeObserver.OnGlobalLayoutListener, ViewTreeObserver.OnPreDrawListener {
        private final WeakReference<Activity> owner;

        InboxWatch(Activity activity) {
            owner = new WeakReference<>(activity);
        }

        @Override public void onGlobalLayout() {
            lookForInboxTab = true;
        }

        @Override public boolean onPreDraw() {
            boolean[] covered = {false};
            guard(() -> {
                Activity activity = owner.get();
                if (activity == null || resumed.get() != activity || !inboxOnly()) return;
                boolean was = inboxInFront;
                covered[0] = followInbox(activity, false);
                if (was != inboxInFront) syncRecentsScreenshot(activity, inboxInFront);
            });
            // The cover isn't laid out yet, so this frame would still show what's under it.
            return !covered[0];
        }
    }

    /** Leaves a covered Inbox locked: its tab goes back to the feed, a chat or a page closes. */
    private static void leaveInbox(Activity activity) {
        View tab = inboxTab.get();
        boolean onTab = tab != null && tab.getRootView() == decorOf(activity) && tab.isSelected();
        View home = onTab ? FeedVisibility.homeTabView(activity) : null;
        if (home != null) home.performClick();
        else activity.onBackPressed();
    }

    private static void lock(Activity activity) {
        if (noScreenLock(activity)) {
            tellNoScreenLock();
            return;
        }
        locked = true;
        declined = false;
        systemCancels = 0;
        watchWindows();
        // The cover hides the feed but not its sound, and TikTok plays on under a prompt.
        SessionPlaybackHold.pauseForLock();
        Logger.printDebug(() -> "App lock is up");
    }

    private static void unlock(boolean resume) {
        locked = false;
        asking = Asking.NONE;
        declined = false;
        systemCancels = 0;
        MAIN.removeCallbacks(ASK);
        for (Activity activity : new ArrayList<>(COVERED)) uncover(activity);
        COVERED.clear();
        untuckAll();
        SessionPlaybackHold.releaseForLock(resume);
    }

    static boolean isLocked() {
        return locked;
    }

    // ------------------------------------------------------------------ asking

    static void ask(Activity activity) {
        MAIN.removeCallbacks(ASK);
        if (!locked || asking != Asking.NONE || activity == null || activity.isFinishing()) return;
        if (noScreenLock(activity)) {
            letInWithoutScreenLock();
            return;
        }
        Asker asker = askerForTests;
        if (asker != null) {
            asking = Asking.PROMPT;
            asker.ask(activity);
            return;
        }
        // TikTok declares the permission itself. Without it the confirm screen still works.
        if (Build.VERSION.SDK_INT >= 28
                && activity.checkSelfPermission(USE_BIOMETRIC) == PackageManager.PERMISSION_GRANTED) {
            asking = Asking.PROMPT;
            try {
                Prompt.show(activity);
                return;
            } catch (RuntimeException refused) {
                asking = Asking.NONE;
                Logger.printInfo(() -> "App lock's prompt was refused, so it asks with the confirm screen: " + refused);
            }
        }
        askForCredential(activity);
    }

    private static void askForCredential(Activity activity) {
        Intent intent;
        try {
            KeyguardManager keyguard = (KeyguardManager) activity.getSystemService(Context.KEYGUARD_SERVICE);
            intent = keyguard == null ? null
                    : keyguard.createConfirmDeviceCredentialIntent(L10n.t(activity, "Unlock TikTok"), null);
        } catch (RuntimeException unavailable) {
            Logger.printInfo(() -> "App lock couldn't request confirmation: " + unavailable);
            couldNotAsk(activity);
            return;
        }
        FragmentManager fragments = activity.getFragmentManager();
        if (intent == null || fragments == null || fragments.isDestroyed()) {
            couldNotAsk(activity);
            return;
        }
        asking = Asking.CREDENTIAL;
        CredentialRequest request = new CredentialRequest();
        Bundle arguments = new Bundle();
        arguments.putParcelable(CredentialRequest.INTENT, intent);
        request.setArguments(arguments);
        // The answer comes back to this headless fragment, not to TikTok's own activity.
        fragments.beginTransaction().add(request, CREDENTIAL_TAG).commitAllowingStateLoss();
    }

    static void succeeded() {
        asking = Asking.NONE;
        unlock(true);
    }

    static void credentialAnswered(boolean confirmed) {
        asking = Asking.NONE;
        if (confirmed) {
            unlock(true);
        } else {
            declined = true;
        }
    }

    /** The prompt ended without an unlock. {@code activity} is the screen it was shown on. */
    static void onPromptError(int code, Activity activity) {
        asking = Asking.NONE;
        switch (code) {
            case BiometricPrompt.BIOMETRIC_ERROR_CANCELED:
                // The system took it down: TikTok left the screen, or the screen it was asked
                // on went away. Ask again on the screen in front, but not in a loop.
                if (++systemCancels > 2) {
                    declined = true;
                } else if (resumed.get() != null) {
                    MAIN.removeCallbacks(ASK);
                    MAIN.postDelayed(ASK, ASK_DELAY_MS);
                }
                return;
            case BiometricPrompt.BIOMETRIC_ERROR_NO_DEVICE_CREDENTIAL:
                couldNotAsk(activity);
                return;
            case BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE:
            case BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT:
            case BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT_PERMANENT:
            case BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS:
            case BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT:
                // Android 9's prompt can't offer the screen lock, so the confirm screen does.
                // From Android 10 the prompt offers it itself.
                if (Build.VERSION.SDK_INT < 29 && activity != null && !activity.isFinishing()) {
                    askForCredential(activity);
                    return;
                }
                declined = true;
                return;
            default:
                // Closed by the reader, or timed out. The panel's button asks again.
                declined = true;
        }
    }

    private static void letInWithoutScreenLock() {
        unlock(true);
        tellNoScreenLock();
    }

    /**
     * Neither the prompt nor the confirm screen could ask. Only a phone with no screen lock is
     * let in for that; any other failure keeps the cover up, and its Unlock button asks again.
     */
    static void couldNotAsk(Context context) {
        asking = Asking.NONE;
        Context asker = context != null ? context : Utils.getContext();
        if (asker != null && noScreenLock(asker)) {
            letInWithoutScreenLock();
            return;
        }
        declined = true;
        Utils.showToastLong(L10n.t("Screen lock didn't open. Tap Unlock to try again."));
    }

    private static void tellNoScreenLock() {
        if (toldNoScreenLock) return;
        toldNoScreenLock = true;
        Utils.showToastLong(L10n.t("TikTok can't lock without a phone screen lock"));
    }

    private static boolean noScreenLock(Context context) {
        try {
            KeyguardManager keyguard = (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
            return keyguard != null && !keyguard.isDeviceSecure();
        } catch (RuntimeException unavailable) {
            Logger.printInfo(() -> "App lock couldn't check the phone's screen lock: " + unavailable);
            return false;
        }
    }

    /** Kept apart so no API 28 type is loaded on an older phone. */
    @RequiresApi(28)
    private static final class Prompt {
        static void show(Activity activity) {
            Executor main = activity.getMainExecutor();
            WeakReference<Activity> owner = new WeakReference<>(activity);
            BiometricPrompt.Builder builder = new BiometricPrompt.Builder(activity)
                    .setTitle(L10n.t(activity, "Unlock TikTok"));
            if (Build.VERSION.SDK_INT >= 30) {
                builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK
                        | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
            } else if (Build.VERSION.SDK_INT == 29) {
                builder.setDeviceCredentialAllowed(true);
            } else {
                builder.setNegativeButton(L10n.t(activity, "Use screen lock"), main,
                        (dialog, which) -> guard(() -> {
                            asking = Asking.NONE;
                            Activity shown = owner.get();
                            if (shown != null && !shown.isFinishing()) askForCredential(shown);
                        }));
            }
            builder.build().authenticate(new CancellationSignal(), main,
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override
                        public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                            guard(AppLock::succeeded);
                        }

                        @Override
                        public void onAuthenticationError(int code, CharSequence message) {
                            guard(() -> onPromptError(code, owner.get()));
                        }
                    });
        }
    }

    /**
     * Starts the system's confirm-credential screen and takes its answer. A framework fragment,
     * because the answer to startActivityForResult goes to whoever asked, and TikTok's
     * activities aren't ours to hook for it.
     */
    public static final class CredentialRequest extends Fragment {
        static final String INTENT = "hushfeed_confirm_intent";
        static final int REQUEST = 0x4C4B;

        public CredentialRequest() {
        }

        @Override
        public void onCreate(Bundle state) {
            super.onCreate(state);
            // Restored with its screen already up, or already answered: nothing to start.
            if (state != null) return;
            Bundle arguments = getArguments();
            Intent intent = arguments == null ? null : arguments.getParcelable(INTENT);
            try {
                if (intent == null) throw new IllegalStateException("no confirm intent");
                startActivityForResult(intent, REQUEST);
            } catch (RuntimeException unavailable) {
                Activity owner = getActivity();
                leave();
                Logger.printInfo(() -> "App lock has no confirm screen to ask with: " + unavailable);
                // Lets in only a phone with no screen lock. Anything else keeps TikTok covered.
                guard(() -> couldNotAsk(owner));
            }
        }

        @Override
        public void onActivityResult(int request, int result, Intent data) {
            if (request != REQUEST) return;
            leave();
            guard(() -> credentialAnswered(result == Activity.RESULT_OK));
        }

        private void leave() {
            FragmentManager fragments = getFragmentManager();
            if (fragments != null) fragments.beginTransaction().remove(this).commitAllowingStateLoss();
        }
    }

    // ------------------------------------------------------------------ the cover

    /** Covers the screen, or answers false when it has no decor to cover yet. */
    private static boolean cover(Activity activity) {
        ViewGroup decor = decorOf(activity);
        if (decor == null) return false;
        COVERED.add(activity);
        if (coverIn(decor) != null) return true;

        Cover cover = new Cover(activity);
        cover.setTag(COVER_TAG);
        // Opaque: the scrim the daily hold uses lets a little of the feed through.
        cover.setBackgroundColor(Color.BLACK);
        // Swallows every touch, so nothing under it can be pressed, and every wheel.
        cover.setClickable(true);
        SessionLockOverlay.keepTheWheel(cover);
        // Not a stop of its own for Tab or a screen reader, since pressing it does nothing. Unlock
        // is the stop. Set outright, since a clickable view counts as focusable from API 26.
        cover.setFocusable(false);
        cover.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClickable(false);
                info.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
            }
        });
        // Above anything TikTok raised on the decor, with no shadow to draw for it.
        cover.setOutlineProvider(null);
        cover.setTranslationZ(SettingsUi.dp(activity, 1000));
        cover.staysAbove(decor);

        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER);
        int side = SettingsUi.dp(activity, 24);
        column.setPadding(side, side, side, side);

        boolean inboxOnly = inboxOnly();
        String titleText = L10n.t(activity, !inboxOnly ? "TikTok is locked"
                : activity instanceof HushfeedSettingsActivity || activity instanceof AdPersonalizationActivity
                ? "Hushfeed settings are locked" : "Your Inbox is locked");
        if (Build.VERSION.SDK_INT >= 28) cover.setAccessibilityPaneTitle(titleText);
        TextView title = new TextView(activity);
        title.setText(titleText);
        title.setTextColor(SettingsUi.OVERLAY_TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, SettingsUi.TEXT_HEADLINE);
        title.setGravity(Gravity.CENTER);
        ShimmerTitle.wear(title);
        // Read with Unlock instead, so a reader's first stop is the one that does something.
        title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        column.addView(title);

        // The way back to the prompt once it was closed.
        TextView unlock = new TextView(activity);
        String unlockText = L10n.t(activity, "Unlock");
        unlock.setText(unlockText);
        unlock.setContentDescription(L10n.f(activity, "%1$s. %2$s", titleText, unlockText));
        SettingsUi.markAsButton(unlock);
        unlock.setTextColor(SettingsUi.OVERLAY_TEXT);
        unlock.setTextSize(TypedValue.COMPLEX_UNIT_SP, SettingsUi.TEXT_BODY);
        unlock.setGravity(Gravity.CENTER);
        unlock.setBackground(SettingsUi.overlayControl(activity, SettingsUi.RADIUS_OVERLAY));
        unlock.setFocusable(true);
        int padding = SettingsUi.dp(activity, 20);
        unlock.setPadding(padding, SettingsUi.dp(activity, 14), padding, SettingsUi.dp(activity, 14));
        unlock.setMinimumHeight(SettingsUi.dp(activity, 48));
        LinearLayout.LayoutParams unlockParams = new LinearLayout.LayoutParams(-2, -2);
        unlockParams.topMargin = SettingsUi.dp(activity, 28);
        unlock.setLayoutParams(unlockParams);
        unlock.setOnClickListener(view -> guard(() -> {
            declined = false;
            systemCancels = 0;
            ask(activity);
        }));
        column.addView(unlock);

        if (inboxOnly) {
            TextView leave = new TextView(activity);
            leave.setText(L10n.t(activity, "Not now"));
            SettingsUi.markAsButton(leave);
            leave.setTextColor(SettingsUi.OVERLAY_TEXT);
            leave.setTextSize(TypedValue.COMPLEX_UNIT_SP, SettingsUi.TEXT_BODY);
            leave.setGravity(Gravity.CENTER);
            leave.setFocusable(true);
            leave.setPadding(padding, SettingsUi.dp(activity, 14), padding, SettingsUi.dp(activity, 14));
            leave.setMinimumHeight(SettingsUi.dp(activity, 48));
            LinearLayout.LayoutParams leaveParams = new LinearLayout.LayoutParams(-2, -2);
            leaveParams.topMargin = SettingsUi.dp(activity, 8);
            leave.setOnClickListener(view -> guard(() -> leaveInbox(activity)));
            column.addView(leave, leaveParams);
        }

        cover.addView(column, new FrameLayout.LayoutParams(-1, -1));
        decor.addView(cover, new FrameLayout.LayoutParams(-1, -1));
        // A screen reader can't reach what is under it either.
        SessionLockOverlay.hideBehind(decor, cover, true);
        return true;
    }

    /**
     * The cover, checking on every layout pass while it's on the screen that it is still over
     * everything there. A view TikTok puts straight on the decor after the cover went up lands
     * above it, where Tab and a screen reader would find it.
     */
    private static final class Cover extends FrameLayout implements ViewTreeObserver.OnGlobalLayoutListener {
        private final Activity activity;

        Cover(Activity activity) {
            super(activity);
            this.activity = activity;
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            getViewTreeObserver().addOnGlobalLayoutListener(this);
        }

        @Override protected void onDetachedFromWindow() {
            getViewTreeObserver().removeOnGlobalLayoutListener(this);
            // Its curtain goes with it, whoever took it off: uncover can only find it on the decor.
            SessionLockOverlay.hideBehind(null, this, false);
            // TikTok took it off a screen that's still locked and staying, so it goes back on.
            if (locked && COVERED.contains(activity) && staying(activity)) {
                MAIN.post(() -> guard(() -> {
                    if (locked && staying(activity)) cover(activity);
                }));
            }
            super.onDetachedFromWindow();
        }

        @Override public void onGlobalLayout() {
            guard(() -> {
                if (!(getParent() instanceof ViewGroup)) return;
                ViewGroup decor = (ViewGroup) getParent();
                // Reordered without a detach, so Unlock keeps its focus.
                if (decor.indexOfChild(this) != decor.getChildCount() - 1) decor.bringChildToFront(this);
                staysAbove(decor);
                SessionLockOverlay.hideBehind(decor, this, true);
                if (locked) tuckAll();
            });
        }

        /** A window of TikTok's that took the focus off the locked screen, found if it slipped by. */
        @Override public void onWindowFocusChanged(boolean hasWindowFocus) {
            super.onWindowFocusChanged(hasWindowFocus);
            if (!hasWindowFocus && locked) guard(AppLock::tuckAll);
        }

        /**
         * Drawn and touched above every other view on the decor. Both go by Z before the order of
         * the children, so a view TikTok raised higher than the cover would show through it.
         */
        void staysAbove(ViewGroup decor) {
            float highest = 0;
            for (int index = 0; index < decor.getChildCount(); index++) {
                View child = decor.getChildAt(index);
                if (child != this) highest = Math.max(highest, child.getZ());
            }
            if (getZ() <= highest) setTranslationZ(highest + 1 - getElevation());
        }
    }

    /** Its window goes away on a finish, a destroy and a rotation, and the cover with it. */
    private static boolean staying(Activity activity) {
        return !activity.isFinishing() && !activity.isDestroyed() && !activity.isChangingConfigurations();
    }

    private static void uncover(Activity activity) {
        ViewGroup decor = decorOf(activity);
        View cover = decor == null ? null : coverIn(decor);
        if (cover == null) return;
        SessionLockOverlay.hideBehind(decor, cover, false);
        decor.removeView(cover);
    }

    /** The decor if the screen has one already. Making it early would refuse a later window feature. */
    private static ViewGroup decorOf(Activity activity) {
        Window window = activity.getWindow();
        View decor = window == null ? null : window.peekDecorView();
        return decor instanceof ViewGroup ? (ViewGroup) decor : null;
    }

    /** App lock's cover on {@code decor}, or null when it isn't up there. */
    public static View coverIn(ViewGroup decor) {
        for (int index = 0; index < decor.getChildCount(); index++) {
            View child = decor.getChildAt(index);
            if (COVER_TAG.equals(child.getTag())) return child;
        }
        return null;
    }

    // ------------------------------------------------------------------ windows of their own

    /**
     * Has the window manager's list of windows tell the lock about each one as it's added, which
     * is before that window's first frame. Put in once the lock first comes up, so a reader
     * without App lock never has it. Without it the lock finds them on its own passes instead.
     */
    private static void watchWindows() {
        if (windowsUnwatchable || unwatchedForTests) return;
        try {
            Object global = windowGlobal();
            if (global == null || watchedWindows.get() == global) return;
            Object lock = windowLock(global);
            if (lock == null) return;
            // A window added or removed between the copy and the swap would be lost.
            synchronized (lock) {
                swapWindows(global);
            }
            watchedWindows = new WeakReference<>(global);
        } catch (Throwable unwatchable) {
            windowsUnwatchable = true;
            Logger.printInfo(() -> "App lock finds TikTok's dialogs as it goes instead: " + unwatchable);
        }
    }

    @SuppressWarnings("unchecked")
    private static void swapWindows(Object global) throws IllegalAccessException {
        Object views = windowViews.get(global);
        if (views instanceof WatchedWindows) return;
        if (!(views instanceof ArrayList)) throw new IllegalStateException("not a list: " + views);
        windowViews.set(global, new WatchedWindows((ArrayList<View>) views));
    }

    /**
     * Without WindowManagerGlobal's own lock, leave its list alone and check it on layout.
     */
    private static Object windowLock(Object global) {
        Object known = windowManagerLock;
        if (known != null || windowLockUnreadable) return known;
        try {
            Field lock = global.getClass().getDeclaredField("mLock");
            lock.setAccessible(true);
            known = lock.get(global);
            windowManagerLock = known;
            return known;
        } catch (Throwable unreadable) {
            windowLockUnreadable = true;
            Logger.printDebug(() -> "App lock checks windows on layout because the window lock is unreadable: "
                    + unreadable);
            return null;
        }
    }

    /** The window manager's list of windows, tucking away each one a covered screen opens. */
    private static final class WatchedWindows extends ArrayList<View> {
        WatchedWindows(Collection<View> views) {
            super(views);
        }

        @Override public boolean add(View view) {
            boolean added = super.add(view);
            // Its layout parameters are set by now and its first traversal is still to come.
            if (locked && Looper.myLooper() == Looper.getMainLooper()) guard(() -> tuck(view));
            return added;
        }
    }

    /** Every window open now, for the windows that opened before the list was watched. */
    private static void tuckAll() {
        if (!locked) return;
        // In the order they opened, so a popup is reached after the dialog it opened on.
        for (View root : windowRoots()) {
            // A snapshot taken during a removal on a device without a readable lock can have gaps.
            if (root != null) tuck(root);
        }
    }

    /** Takes {@code root} off the screen if a covered screen opened it. */
    private static void tuck(View root) {
        // Hidden already, by TikTok or by the lock.
        if (root.getVisibility() == View.GONE || !openedByCovered(root)) return;
        TUCKED.put(root, root.getVisibility());
        // As Dialog.hide does it: a window with its root gone has no surface and takes no touch.
        root.setVisibility(View.GONE);
    }

    private static void untuckAll() {
        for (Map.Entry<View, Integer> entry : new ArrayList<>(TUCKED.entrySet())) {
            View root = entry.getKey();
            if (root != null && root.getVisibility() == View.GONE) root.setVisibility(entry.getValue());
        }
        TUCKED.clear();
    }

    /**
     * A dialog or a sheet carries its screen's token and is made from its screen, and a popup
     * carries the token of the window it opened on. Toasts and other system-range windows aren't
     * a screen's, and the screen's own window is the one under the cover.
     */
    private static boolean openedByCovered(View root) {
        ViewGroup.LayoutParams layout = root.getLayoutParams();
        if (!(layout instanceof WindowManager.LayoutParams)) return false;
        WindowManager.LayoutParams params = (WindowManager.LayoutParams) layout;
        if (params.type >= WindowManager.LayoutParams.FIRST_SYSTEM_WINDOW) return false;
        Activity opener = activityOf(root.getContext());
        List<Activity> screens = new ArrayList<>(COVERED);
        if (!inboxOnly()) screens.addAll(STARTED);
        for (Activity screen : screens) {
            Window window = screen.getWindow();
            if (window == null) continue;
            View decor = window.peekDecorView();
            if (decor == root) return false;
            if (opener == screen) return true;
            if (params.token != null && (params.token == window.getAttributes().token
                    || decor != null && params.token == decor.getWindowToken())) {
                return true;
            }
        }
        for (View tucked : TUCKED.keySet()) {
            if (tucked != root && params.token != null && params.token == tucked.getWindowToken()) return true;
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private static List<View> windowRoots() {
        try {
            Object global = windowGlobal();
            if (global == null) return Collections.emptyList();
            Object lock = windowLock(global);
            if (lock != null) {
                synchronized (lock) {
                    return new ArrayList<>((List<View>) windowViews.get(global));
                }
            }
            return new ArrayList<>((List<View>) windowViews.get(global));
        } catch (Throwable unreadable) {
            Logger.printDebug(() -> "App lock can't read TikTok's windows: " + unreadable);
        }
        return Collections.emptyList();
    }

    /** WindowManagerGlobal, with its list of windows made readable, or null on an Android without them. */
    private static Object windowGlobal() throws ReflectiveOperationException {
        if (windowsUnreadable) return null;
        Object known = windowManagerGlobal;
        if (known != null) return known;
        try {
            Class<?> globalClass = Class.forName("android.view.WindowManagerGlobal");
            if (windowViews == null) {
                Field views = globalClass.getDeclaredField("mViews");
                views.setAccessible(true);
                windowViews = views;
            }
            // Looked up once rather than on every pass over the windows.
            Object global = globalClass.getMethod("getInstance").invoke(null);
            windowManagerGlobal = global;
            return global;
        } catch (ReflectiveOperationException | RuntimeException missing) {
            windowsUnreadable = true;
            throw missing;
        }
    }

    private static Activity activityOf(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return (Activity) context;
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }

    // ------------------------------------------------------------------ recent apps

    /**
     * Android 13 and up: the screen leaves no screenshot in recent apps while the switch is on,
     * and gets it back once the switch is off. A screen the switch never touched is left alone.
     */
    private static void syncRecentsScreenshot(Activity activity, boolean enabled) {
        if (Build.VERSION.SDK_INT < 33) return;
        if (enabled) {
            if (UNSNAPPED.add(activity)) activity.setRecentsScreenshotEnabled(false);
        } else if (UNSNAPPED.remove(activity)) {
            activity.setRecentsScreenshotEnabled(true);
        }
    }

    /**
     * Below Android 13 there is no such switch, so a screen on its way out carries FLAG_SECURE,
     * which the recents screenshot leaves blank, and loses it again on return. Screenshots inside
     * TikTok keep working. A window TikTok made secure itself is left as it is.
     */
    private static void hideFromRecents(Activity activity) {
        if (Build.VERSION.SDK_INT >= 33 || !inMainProcess() || SECURED.contains(activity) || !enabled()) return;
        if (inboxOnly() && !inboxIn(activity)) return;
        Window window = activity.getWindow();
        if (window == null) return;
        if ((window.getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0) return;
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        SECURED.add(activity);
    }

    private static void showInRecentsAgain(Activity activity) {
        if (!SECURED.remove(activity)) return;
        Window window = activity.getWindow();
        if (window != null) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }

    // ------------------------------------------------------------------ tests

    static void resetForTests(Application application) {
        if (installed && application != null) application.unregisterActivityLifecycleCallbacks(CALLBACKS);
        installed = false;
        mainProcess = null;
        STARTED.clear();
        COVERED.clear();
        SECURED.clear();
        UNSNAPPED.clear();
        TUCKED.clear();
        CHAT_PAGES.clear();
        WATCHED.clear();
        inboxTab = new WeakReference<>(null);
        lookForInboxTab = true;
        inboxInFront = false;
        inboxLeftAt = NEVER;
        watchedWindows = new WeakReference<>(null);
        windowManagerGlobal = null;
        windowManagerLock = null;
        windowLockUnreadable = false;
        windowsUnwatchable = false;
        unwatchedForTests = false;
        resumed = new WeakReference<>(null);
        away = true;
        leftAt = NEVER;
        pipAt = NEVER;
        locked = false;
        asking = Asking.NONE;
        declined = false;
        systemCancels = 0;
        toldNoScreenLock = false;
        askerForTests = null;
        MAIN.removeCallbacks(ASK);
        SessionPlaybackHold.releaseForLock(false);
    }
}
