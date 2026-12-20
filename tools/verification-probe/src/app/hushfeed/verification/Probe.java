package app.hushfeed.verification;

import android.app.Application;
import android.app.Instrumentation;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reaches Hushfeed's own settings on a phone, for the device checks in Roadmap_Blocked.md.
 *
 * <p>Hushfeed hangs its settings screen off TikTok's ad personalisation activity, which is not
 * exported, so adb cannot start it and the row that leads to it sits inside TikTok's Settings and
 * privacy. On an account TikTok has asked to answer a content-reuse migration, that page cannot be
 * opened without answering, and that answer is the account owner's to give. This runs inside
 * TikTok's own process instead, where starting the activity and reading or writing a setting are
 * ordinary calls.
 *
 * <h2>Why the work does not happen in onCreate</h2>
 *
 * <p>The obvious shape, do the work in {@link #onCreate} and answer through {@code am instrument
 * -w}, does not run at all on this target. TikTok replaces the thread's Instrumentation with its
 * own: the clean 46.2.3 build reflects on {@code mInstrumentation} in eight places, among them
 * {@code SharedPreferencesManager.hookInstrumentation} and {@code BTMInstrumentationProxy.hook},
 * and its replacement does not pass onCreate on. So nothing after the swap is a reliable entry
 * point, and there is no result bundle to answer with either.
 *
 * <p>{@link #newApplication} is before the swap. The framework calls it while it is building the
 * Application, which is what runs the app's own attachBaseContext, so it is the last callback that
 * is certainly still this class. That starts a thread, the thread waits for Hushfeed to have a
 * context, and then it registers a receiver. Everything after that arrives as a broadcast and is
 * answered in the log, because the instrumentation has no way back to the shell by then.
 *
 * <p>Nothing here is part of the bundle. It is a test tool, it is signed with the same key as the
 * sideloaded build so the platform lets it in, and it should be uninstalled when the checks are
 * done.
 *
 * <pre>
 *   adb -s S shell am instrument app.hushfeed.verification/.Probe
 *   adb -s S shell am broadcast -a app.hushfeed.verification.PROBE -p com.zhiliaoapp.musically \
 *       -e action dump
 *       -e action secure-popup
 *       -e action secure-popup-close
 *       -e action labrule -e manager abmock -e key favorite_reverse -e type INT -e value 1
 *       -e action labclear
 *       -e action labexport      (before labrule; labrestore puts the phone's own Lab back)
 *       -e action labrestore
 *       -e action mediacache -e op plant
 *   adb -s S logcat -d | grep HushfeedProbe
 * </pre>
 */
public final class Probe extends Instrumentation {

    static final String TAG = "HushfeedProbe";
    private static final String ACTION = "app.hushfeed.verification.PROBE";
    private static final String SETTING = "app.morphe.extension.shared.settings.Setting";
    private static final String SETTINGS = "app.morphe.extension.tiktok.settings.Settings";
    private static final String UTILS = "app.morphe.extension.shared.Utils";
    /** labexport's copy of the phone's own Feature Gate Lab, in TikTok's files, until labrestore. */
    private static final String LAB_COPY = "hushfeed-probe-lab-copy.json";
    private static final java.util.Set<String> OVERLAY_KEYS = new java.util.HashSet<>(java.util.Arrays.asList(
            "block_author_button", "local_hide_button", "block_sound_button",
            "not_interested_button", "feed_mute_button"));
    private static final String SETTINGS_ACTIVITY =
            "com.bytedance.ies.ugc.aweme.commercialize.compliance.personalization."
                    + "AdPersonalizationActivity";
    /** How long to let TikTok finish starting before giving up on it. */
    private static final long READY_TIMEOUT_MS = 120_000L;

    private static volatile boolean started;

    /** The msgtap action's interceptor on TikTok's message service, and what it counted. */
    private static volatile Object messageTap;
    private static final java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>
            MESSAGE_COUNTS = new java.util.concurrent.ConcurrentHashMap<>();
    /** msgtap -e self: an account id whose appearance in a message counts as self:<method>. */
    private static volatile long tapSelf;

    /**
     * Whether the value, or a field up to depth levels down, holds the id as a long or its
     * digits (msgtap -e self, #513: does a held room's message name your own account).
     */
    private static boolean mentions(Object value, long id, int depth,
            java.util.IdentityHashMap<Object, Boolean> seen) {
        if (value == null) return false;
        if (value instanceof Long) return (Long) value == id;
        if (value instanceof String) return value.equals(Long.toString(id));
        if (depth == 0 || value instanceof Number || value instanceof Boolean
                || value instanceof Character || value instanceof Enum
                || seen.put(value, Boolean.TRUE) != null) return false;
        if (value instanceof Iterable) {
            int items = 0;
            for (Object item : (Iterable<?>) value) {
                if (items++ > 200) break;
                if (mentions(item, id, depth - 1, seen)) return true;
            }
            return false;
        }
        Class<?> type = value.getClass();
        if (type.isArray() || type.getName().startsWith("java.") || type.getName().startsWith("android.")) return false;
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                try {
                    field.setAccessible(true);
                    if (field.getType() == long.class) {
                        if (field.getLong(value) == id) return true;
                    } else if (!field.getType().isPrimitive() && mentions(field.get(value), id, depth - 1, seen)) {
                        return true;
                    }
                } catch (ReflectiveOperationException | RuntimeException unreadable) {
                    // A field the runtime won't open says nothing either way; the next one might.
                }
            }
        }
        return false;
    }

    /** The msgstate action's event listener on one message channel, what it counted and the last failure. */
    private static volatile Object channelEvents;
    private static volatile String channelFailure;
    private static final java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>
            EVENT_COUNTS = new java.util.concurrent.ConcurrentHashMap<>();

    @Override
    public Application newApplication(ClassLoader loader, String className, Context context)
            throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        Log.i(TAG, "newApplication " + className);
        Application application = super.newApplication(loader, className, context);
        AutoAdvanceWatch.bootstrap(application, loader);
        listen(application);
        return application;
    }

    @Override
    public void onCreate(Bundle arguments) {
        // Reached only if the app leaves the thread's instrumentation alone, which this one does
        // not. Kept because it costs nothing and says in the log which path a build took.
        Log.i(TAG, "onCreate");
        super.onCreate(arguments);
        start();
    }

    @Override
    public void onStart() {
        Log.i(TAG, "onStart");
    }

    /** Waits for Hushfeed, then takes instructions by broadcast for as long as the app lives. */
    private static synchronized void listen(final Context context) {
        if (started) return;
        started = true;
        Thread worker = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    ClassLoader loader = waitForHushfeed(context);
                    BudgetFocusProbe.recoverOnStart(context, loader);
                    IntentFilter filter = new IntentFilter(ACTION);
                    BroadcastReceiver receiver = new Commands(context, loader);
                    // The sender is adb, which is another uid, so the receiver has to be
                    // exported. Exported to everything, any app on the phone could drive
                    // Hushfeed's settings for as long as the probe is loaded, so the sender is
                    // held to a permission only the shell and the platform can carry: DUMP is
                    // signature-or-privileged, the shell requests it for dumpsys, and no app
                    // from a store can be granted it. Root passes every permission check.
                    // Asking the broadcast who sent it does not work here: the public
                    // getSentFromUid answers -1 for the shell, whose package TikTok cannot see.
                    if (Build.VERSION.SDK_INT >= 33) {
                        context.registerReceiver(
                                receiver, filter, SENDER_PERMISSION, null, Context.RECEIVER_EXPORTED);
                    } else {
                        context.registerReceiver(receiver, filter, SENDER_PERMISSION, null);
                    }
                    Log.i(TAG, "ready");
                    // A broadcast sent after ready lands after TikTok has already set up its top
                    // tabs, so the toppager watch can be asked for ahead of the launch instead:
                    // adb shell setprop debug.hushfeed.toppager <seconds>, and 0 to stop.
                    String watch = (String) Class.forName("android.os.SystemProperties")
                            .getMethod("get", String.class, String.class)
                            .invoke(null, "debug.hushfeed.toppager", "0");
                    long seconds = watch.matches("\\d{1,3}") ? Long.parseLong(watch) : 0L;
                    if (seconds > 0) {
                        ((Commands) receiver).watchTopPager(seconds * 1000L);
                        Log.i(TAG, "ok toppager watching " + seconds + " s from ready");
                    }
                } catch (Throwable error) {
                    Log.e(TAG, "probe could not start", error);
                }
            }
        }, "hushfeed-probe");
        worker.setDaemon(true);
        worker.start();
    }

    /**
     * Blocks until Hushfeed has a context, and answers with the class loader that has it.
     *
     * <p>This runs while the application is still being built, so the extension's classes are
     * loadable well before any of them has been initialised. Waiting on the context is waiting on
     * the thing every setting read needs.
     */
    private static ClassLoader waitForHushfeed(Context context) throws Exception {
        ClassLoader loader = context.getClassLoader();
        Method getContext;
        try {
            getContext = loader.loadClass(UTILS).getMethod("getContext");
        } catch (ClassNotFoundException absent) {
            // The one message this method exists to produce, and it was unreachable: loadClass
            // throws before the wait ever starts, so an unpatched build got a raw stack trace.
            throw new IllegalStateException("no Hushfeed in this build; is it patched?", absent);
        }
        long deadline = System.currentTimeMillis() + READY_TIMEOUT_MS;
        while (System.currentTimeMillis() < deadline) {
            if (getContext.invoke(null) != null) return loader;
            Thread.sleep(250L);
        }
        throw new IllegalStateException("Hushfeed never took a context; is this build patched?");
    }

    /** The permission a sender has to hold: the shell has it, an app from a store cannot. */
    private static final String SENDER_PERMISSION = "android.permission.DUMP";

    /** One broadcast, one action, one line in the log. */
    private static final class Commands extends BroadcastReceiver {
        private final Context app;
        private final ClassLoader loader;

        Commands(Context app, ClassLoader loader) {
            this.app = app;
            this.loader = loader;
        }

        @Override
        public void onReceive(Context context, Intent intent) {
            // Who may send is settled where the receiver is registered, by the permission the
            // sender has to hold. Nothing here needs to ask again.
            String action = intent.getStringExtra("action");
            if (action == null) action = "dump";
            try {
                switch (action) {
                    case "settings":
                        openSettings();
                        Log.i(TAG, "ok settings opened");
                        break;
                    case "settings-notice": {
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getVisibleActivity").invoke(null);
                        if (activity == null || !SETTINGS_ACTIVITY.equals(activity.getClass().getName())) {
                            throw new IllegalStateException("Hushfeed settings must be in front");
                        }
                        loader.loadClass("app.morphe.extension.tiktok.settings.preference.SettingsActionBanner")
                                .getMethod("showNotice", Context.class, String.class)
                                .invoke(null, activity, "Settings notice.");
                        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                            android.view.View banner = activity.findViewById(android.R.id.content)
                                    .findViewWithTag("hushfeed_settings_action_banner");
                            boolean focused = banner != null && banner.performAccessibilityAction(
                                    android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                            Log.i(TAG, "ok settings-notice focused=" + focused);
                        }, 250);
                        break;
                    }
                    case "dump":
                        Log.i(TAG, "ok dump\n" + dump());
                        break;
                    case "refresh-shortcuts":
                        refreshShortcuts();
                        Log.i(TAG, "ok refresh-shortcuts asked for");
                        break;
                    case "guest-replies":
                        Log.i(TAG, "ok guest-replies " + guestReplies());
                        break;
                    case "comments":
                        Log.i(TAG, "ok comments\n" + openCommentsReport());
                        break;
                    case "feed":
                        Log.i(TAG, "ok feed\n" + feedReport());
                        break;
                    case "inbox-query":
                        Log.i(TAG, "ok inbox-query\n" + InboxQuerySnapshot.read(loader));
                        break;
                    case "ad-evidence":
                        // Technical booleans only. Never emit the video id, creator, visible
                        // disclosure text or the raw anchors JSON into device evidence.
                        Log.i(TAG, "ok ad-evidence\n" + adEvidence());
                        break;
                    case "search-lynx-evidence":
                        for (String line : SearchLynxSnapshot.read(loader)) Log.i(TAG, "search-lynx " + line);
                        Log.i(TAG, "ok search-lynx-evidence");
                        break;
                    case "ad-boundary":
                        Log.i(TAG, "ok ad-boundary\n" + adBoundary());
                        break;
                    case "location-evidence":
                        Log.i(TAG, "ok location-evidence\n" + locationEvidence(intent.getStringExtra("aid")));
                        break;
                    case "banner-evidence":
                        Log.i(TAG, "ok banner-evidence\n" + bannerEvidence(intent.getStringExtra("aid")));
                        break;
                    case "stripkeys":
                        Log.i(TAG, "ok stripkeys " + stripKeys());
                        break;
                    case "mediacache":
                        Log.i(TAG, "ok mediacache " + mediaCache(intent.getStringExtra("op")));
                        break;
                    case "storage":
                        StorageProbe.request(app, intent, this);
                        break;
                    case "webviews": {
                        // Which page a WebView is showing and what it was built with. Hosts and
                        // paths only: a query can carry tokens, so it is never printed.
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        StringBuilder out = new StringBuilder();
                        if (activity != null) {
                            out.append("activity=").append(activity.getClass().getName());
                            android.net.Uri data = activity.getIntent() == null ? null : activity.getIntent().getData();
                            out.append("\nintentData=").append(hostAndPath(data));
                            if (data != null && data.isHierarchical()) {
                                String inner = data.getQueryParameter("url");
                                out.append("\nintentUrlParam=").append(inner == null ? "none"
                                        : hostAndPath(android.net.Uri.parse(inner)));
                            }
                            android.os.Bundle extras = activity.getIntent() == null ? null : activity.getIntent().getExtras();
                            out.append("\nextraKeys=").append(extras == null ? "none" : String.valueOf(extras.keySet()));
                        }
                        for (android.view.View root : windowRoots()) {
                            java.util.ArrayDeque<android.view.View> queue = new java.util.ArrayDeque<>();
                            queue.add(root);
                            while (!queue.isEmpty()) {
                                android.view.View view = queue.poll();
                                if (view instanceof android.webkit.WebView) {
                                    android.webkit.WebView web = (android.webkit.WebView) view;
                                    out.append("\nwebview=").append(web.getClass().getName())
                                            .append(" url=").append(hostAndPath(web.getUrl() == null
                                                    ? null : android.net.Uri.parse(web.getUrl())))
                                            .append(" context=");
                                    Context holder = web.getContext();
                                    for (int depth = 0; holder != null && depth < 6; depth++) {
                                        out.append(holder.getClass().getName()).append(" > ");
                                        if (holder instanceof android.app.Activity) {
                                            Intent hosting = ((android.app.Activity) holder).getIntent();
                                            android.net.Uri hostData = hosting == null ? null : hosting.getData();
                                            out.append("[data=").append(hostAndPath(hostData));
                                            if (hostData != null && hostData.isHierarchical()
                                                    && hostData.getQueryParameter("url") != null) {
                                                out.append(" urlParam=").append(hostAndPath(
                                                        android.net.Uri.parse(hostData.getQueryParameter("url"))));
                                            }
                                            android.os.Bundle held = hosting == null ? null : hosting.getExtras();
                                            if (held != null) {
                                                for (String key : held.keySet()) {
                                                    Object value = held.get(key);
                                                    out.append(' ').append(key).append('=');
                                                    String text = value instanceof String ? (String) value : null;
                                                    out.append(text != null && text.contains("://")
                                                            ? hostAndPath(android.net.Uri.parse(text))
                                                            : value == null ? "null" : value.getClass().getName());
                                                }
                                            }
                                            out.append("] ");
                                        }
                                        holder = holder instanceof android.content.ContextWrapper
                                                ? ((android.content.ContextWrapper) holder).getBaseContext() : null;
                                    }
                                }
                                if (view instanceof android.view.ViewGroup) {
                                    android.view.ViewGroup group = (android.view.ViewGroup) view;
                                    for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
                                }
                            }
                        }
                        Log.i(TAG, "ok webviews\n" + out);
                        break;
                    }
                    case "webview-bridges": {
                        // BrowserPrivacyGuard keeps the objects so it can restore them on the
                        // next trusted page. Read only their registered names, then ask the live
                        // page which names resolve. The probe never calls a bridge or reads page
                        // content. Interface names are technical APK anchors, not account data.
                        Class<?> guard = loader.loadClass(
                                "app.morphe.extension.tiktok.privacy.BrowserPrivacyGuard");
                        Field statesField = guard.getDeclaredField("STATES");
                        statesField.setAccessible(true);
                        Map<?, ?> states = (Map<?, ?>) statesField.get(null);
                        int scheduled = 0;
                        for (android.view.View root : windowRoots()) {
                            java.util.ArrayDeque<android.view.View> queue = new java.util.ArrayDeque<>();
                            queue.add(root);
                            while (!queue.isEmpty()) {
                                android.view.View view = queue.poll();
                                if (view instanceof android.webkit.WebView) {
                                    android.webkit.WebView web = (android.webkit.WebView) view;
                                    // Each tracked name with its object's @JavascriptInterface
                                    // methods. A page script may define a same-named object of
                                    // its own (TikTok's JS SDK does, ToutiaoJSBridge), so only a
                                    // name whose Java methods resolve counts as the bridge itself.
                                    JSONArray tracked = new JSONArray();
                                    Object state = null;
                                    synchronized (states) {
                                        Object reference = states.get(web);
                                        if (reference instanceof java.lang.ref.WeakReference) {
                                            state = ((java.lang.ref.WeakReference<?>) reference).get();
                                        }
                                    }
                                    if (state != null) {
                                        Field interfacesField = state.getClass().getDeclaredField("interfaces");
                                        interfacesField.setAccessible(true);
                                        synchronized (state) {
                                            Map<?, ?> interfaces = (Map<?, ?>) interfacesField.get(state);
                                            for (Map.Entry<?, ?> binding : interfaces.entrySet()) {
                                                if (!(binding.getKey() instanceof String)) continue;
                                                JSONArray methods = new JSONArray();
                                                if (binding.getValue() != null) {
                                                    for (Method method : binding.getValue().getClass().getMethods()) {
                                                        if (method.isAnnotationPresent(
                                                                android.webkit.JavascriptInterface.class)) {
                                                            methods.put(method.getName());
                                                        }
                                                    }
                                                }
                                                tracked.put(new JSONArray().put(binding.getKey()).put(methods));
                                            }
                                        }
                                    }

                                    String script = "(function(){var n=" + tracked
                                            + ";var exposed=[];for(var i=0;i<n.length;i++){var name=n[i][0];"
                                            + "if(typeof window[name]!=='undefined'){var v=window[name],k=[],j=[];"
                                            + "try{k=Object.getOwnPropertyNames(v).sort();}catch(e){}"
                                            + "for(var m=0;m<n[i][1].length;m++){try{if(typeof v[n[i][1][m]]==='function')"
                                            + "j.push(n[i][1][m]);}catch(e){}}"
                                            + "exposed.push([name,typeof v,Object.prototype.toString.call(v),k,j]);}}"
                                            + "return JSON.stringify(exposed);})()";
                                    final int index = ++scheduled;
                                    final int trackedCount = tracked.length();
                                    final String origin = hostAndPath(web.getUrl() == null
                                            ? null : android.net.Uri.parse(web.getUrl()));
                                    web.post(() -> web.evaluateJavascript(script, value ->
                                            Log.i(TAG, "bridge-exposure webview=" + index
                                                    + " origin=" + origin + " tracked=" + trackedCount
                                                    + " java=" + javaBridgesExposed(value)
                                                    + " exposed=" + value)));
                                }
                                if (view instanceof android.view.ViewGroup) {
                                    android.view.ViewGroup group = (android.view.ViewGroup) view;
                                    for (int i = 0; i < group.getChildCount(); i++) {
                                        queue.add(group.getChildAt(i));
                                    }
                                }
                            }
                        }
                        Log.i(TAG, "ok webview-bridges scheduled=" + scheduled);
                        break;
                    }
                    case "series-evidence":
                        Log.i(TAG, "ok series-evidence\n" + seriesEvidence());
                        break;
                    case "marker-corpus": {
                        // One log line per loaded video, so no line nears logcat's size limit.
                        String route = intent.getStringExtra("route");
                        if (route == null || !route.matches("[a-z-]{1,24}")) {
                            throw new IllegalArgumentException("marker-corpus needs a short route name");
                        }
                        List<String> lines = markerCorpus(route);
                        for (String line : lines) Log.i(TAG, "corpus\t" + route + "\t" + line);
                        Log.i(TAG, "ok marker-corpus " + route + " items=" + lines.size());
                        break;
                    }
                    case "marker-token-selftest": {
                        JSONObject tokens = new JSONObject();
                        tokens.put("longNumeral", token("1234567"));
                        tokens.put("leadingPlus", token("+1"));
                        tokens.put("intOverflow", token(4_294_967_296L));
                        tokens.put("doubleEpisode", token(1.0d));
                        tokens.put("blankObject", token(new Object() {
                            @Override public String toString() {
                                return "  ";
                            }
                        }));
                        Log.i(TAG, "ok marker-token-selftest " + tokens);
                        break;
                    }
                    case "commerce-evidence":
                        // Each line is deliberately structural. Strings are represented only by
                        // length, hash and fixed marker booleans so a diagnostic cannot collect
                        // captions, creator names, product names or other visible content.
                        for (String line : commerceEvidence()) {
                            Log.i(TAG, "commerce " + line);
                        }
                        Log.i(TAG, "ok commerce-evidence");
                        break;
                    case "commission-view":
                        for (String line : commissionViewEvidence()) {
                            Log.i(TAG, "commission-view " + line);
                        }
                        Log.i(TAG, "ok commission-view");
                        break;
                    case "video-link": {
                        String link = copiedTikTokVideoLink();
                        // What else is there, without the link itself: a short link and a
                        // missing one need different fixes.
                        if ("not-a-tiktok-video-url".equals(link)) link += " " + copiedLinkShape();
                        Log.i(TAG, "ok video-link " + link);
                        break;
                    }
                    case "repost-request": {
                        // TikTok hides Repost on your own posts. Whether its server takes one is
                        // what the button hik0w's module adds depends on, so this sends TikTok's
                        // own request (UpvoteApi, tiktok/v1/upvote/publish) for one video id, or
                        // value=delete takes it back (tiktok/v1/upvote/delete). The answer comes
                        // as a second line, since the call can't run on the main thread.
                        final String item = intent.getStringExtra("key");
                        final boolean delete = "delete".equals(intent.getStringExtra("value"));
                        if (item == null || !item.matches("\\d{6,25}")) {
                            Log.i(TAG, "error repost-request needs key=<video id>");
                            break;
                        }
                        new Thread(() -> Log.i(TAG, repostRequest(loader, item, delete)), "probe-repost").start();
                        Log.i(TAG, "ok repost-request sending " + (delete ? "delete " : "publish ") + item);
                        break;
                    }
                    case "clear-test-clipboard": {
                        String aid = required(intent, "aid");
                        if (!aid.matches("[0-9]+")) throw new IllegalArgumentException("invalid video id");
                        String copied = copiedTikTokVideoLink();
                        String copiedPath = android.net.Uri.parse(copied).getPath();
                        if (copiedPath != null && copiedPath.endsWith("/video/" + aid)) {
                            android.content.ClipboardManager clipboard = (android.content.ClipboardManager)
                                    app.getSystemService(Context.CLIPBOARD_SERVICE);
                            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("", ""));
                            Log.i(TAG, "ok test clipboard cleared");
                        } else {
                            Log.i(TAG, "test clipboard no longer matches; left unchanged");
                        }
                        break;
                    }
                    case "open-copied-video": {
                        String link = copiedTikTokVideoLink();
                        if (!link.startsWith("https://www.tiktok.com/")) {
                            throw new IllegalStateException("no copied TikTok video URL");
                        }
                        Intent video = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(link));
                        video.setPackage(app.getPackageName());
                        video.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        app.startActivity(video);
                        Log.i(TAG, "ok open-copied-video");
                        break;
                    }
                    case "open-copied-photo": {
                        // The copied link of a photo post, opened in TikTok's own page for it,
                        // so one post can be looked at again after a setting changes (#188).
                        android.content.ClipboardManager clipboard = (android.content.ClipboardManager)
                                app.getSystemService(Context.CLIPBOARD_SERVICE);
                        android.content.ClipData clip = clipboard == null ? null : clipboard.getPrimaryClip();
                        CharSequence value = clip == null || clip.getItemCount() == 0 ? null
                                : clip.getItemAt(0).coerceToText(app);
                        String link = value == null ? "" : value.toString().trim();
                        android.net.Uri uri = android.net.Uri.parse(link);
                        if (!link.startsWith("https://www.tiktok.com/") || !"photo".equals(linkPathShape(uri.getPath()))) {
                            throw new IllegalStateException("no copied TikTok photo URL");
                        }
                        Intent photo = new Intent(Intent.ACTION_VIEW, uri);
                        photo.setPackage(app.getPackageName());
                        photo.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        app.startActivity(photo);
                        Log.i(TAG, "ok open-copied-photo");
                        break;
                    }
                    case "open-public-video": {
                        String aid = required(intent, "aid");
                        if (!aid.matches("[0-9]+")) throw new IllegalArgumentException("invalid public video id");
                        Intent video = new Intent(Intent.ACTION_VIEW,
                                android.net.Uri.parse("snssdk1233://aweme/detail/" + aid));
                        video.setPackage(app.getPackageName());
                        video.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        app.startActivity(video);
                        Log.i(TAG, "ok open-public-video");
                        break;
                    }
                    case "open-video": {
                        String user = required(intent, "user");
                        String aid = required(intent, "aid");
                        if (!user.matches("[A-Za-z0-9._]+") || !aid.matches("[0-9]+")) {
                            throw new IllegalArgumentException("invalid public video route");
                        }
                        String link = "https://www.tiktok.com/@" + user + "/video/" + aid;
                        Intent video = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(link));
                        video.setPackage(app.getPackageName());
                        video.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        app.startActivity(video);
                        Log.i(TAG, "ok open-video");
                        break;
                    }
                    case "hooks": {
                        // HookStatus contains only the names and counts of Hushfeed's own
                        // technical anchors. Keep this separate from the full diagnostic
                        // export so a compatibility pass never has to collect account or
                        // content-linked events just to find a renamed view or member.
                        List<?> lines = (List<?>) loader.loadClass(
                                "app.morphe.extension.shared.diagnostics.HookStatus")
                                .getMethod("report").invoke(null);
                        for (Object line : lines) Log.i(TAG, "hook " + line);
                        Log.i(TAG, "ok hooks " + lines.size());
                        break;
                    }
                    case "hookdetails": {
                        // The names behind each family's counts: which anchors bound and which
                        // were missed. "tako AI: 2 found" cannot say whether the comments bar
                        // guard ran; "comment bar hidden" can. Technical names only, the same
                        // as the counts above. With -e family <name> only that family prints.
                        Class<?> status = loader.loadClass(
                                "app.morphe.extension.shared.diagnostics.HookStatus");
                        Field familiesField = status.getDeclaredField("FAMILIES");
                        familiesField.setAccessible(true);
                        Map<?, ?> families = (Map<?, ?>) familiesField.get(null);
                        String only = intent.getStringExtra("family");
                        List<String> names = new ArrayList<>();
                        for (Object key : families.keySet()) names.add(String.valueOf(key));
                        Collections.sort(names);
                        int printed = 0;
                        for (String name : names) {
                            if (only != null && !only.equals(name)) continue;
                            Object family = families.get(name);
                            Field boundField = family.getClass().getDeclaredField("bound");
                            boundField.setAccessible(true);
                            Field orderField = family.getClass().getDeclaredField("order");
                            orderField.setAccessible(true);
                            StringBuilder line = new StringBuilder("hookdetail ").append(name)
                                    .append(" bound=").append(boundField.get(family));
                            List<?> misses = (List<?>) orderField.get(family);
                            if (!misses.isEmpty()) {
                                line.append(" missed=[");
                                for (int i = 0; i < misses.size(); i++) {
                                    Object miss = misses.get(i);
                                    Field keyField = miss.getClass().getDeclaredField("key");
                                    keyField.setAccessible(true);
                                    if (i > 0) line.append(", ");
                                    line.append(keyField.get(miss));
                                }
                                line.append(']');
                            }
                            Log.i(TAG, line.toString());
                            printed++;
                        }
                        Log.i(TAG, "ok hookdetails " + printed);
                        break;
                    }
                    case "topbar": {
                        // The comment sheet's server-driven top bar components on the current
                        // video, by biz type and component name only: which of them TikTok
                        // offered says whether a guard on one of them could have run at all.
                        // No text, id or url leaves the phone.
                        Object aweme = currentAweme();
                        if (aweme == null) throw new IllegalStateException("no current video");
                        // The resolver reads AwemeCommentConfig.commentTopBarComponent; the
                        // model's own getCommentTopBarStructList is a different, older list.
                        // Each member is looked up on its own, so a build that renames one
                        // still reports the others rather than nothing at all.
                        Object config = null, components = null, legacy = null;
                        String configState;
                        try {
                            config = aweme.getClass().getMethod("getCommentConfig").invoke(aweme);
                            configState = config == null ? "null" : "present";
                        } catch (NoSuchMethodException missing) {
                            configState = "no getter";
                        }
                        if (config != null) {
                            try {
                                components = config.getClass().getField("commentTopBarComponent").get(config);
                            } catch (NoSuchFieldException missing) {
                                configState += ", no commentTopBarComponent field";
                            }
                        }
                        String legacyState;
                        try {
                            legacy = aweme.getClass().getMethod("getCommentTopBarStructList").invoke(aweme);
                            legacyState = legacy == null ? "null" : String.valueOf(((List<?>) legacy).size());
                        } catch (NoSuchMethodException missing) {
                            legacyState = "no getter";
                        }
                        StringBuilder out = new StringBuilder("config=").append(configState)
                                .append(" legacyList=").append(legacyState)
                                .append(" components=");
                        if (components == null) {
                            out.append("null");
                        } else {
                            List<?> list = (List<?>) components;
                            out.append(list.size());
                            for (Object component : list) {
                                Object bizType = null, name = null;
                                try {
                                    Field field = component.getClass().getField("bizType");
                                    bizType = field.get(component);
                                } catch (NoSuchFieldException ignored) { }
                                try {
                                    Field field = component.getClass().getField("name");
                                    name = field.get(component);
                                } catch (NoSuchFieldException ignored) { }
                                out.append("\n  bizType=").append(bizType).append(" name=").append(name);
                            }
                        }
                        Log.i(TAG, "ok topbar\n" + out);
                        break;
                    }
                    case "feedpager": {
                        // Where the on-screen video lives when no patch tracks it: the activity,
                        // every shown pager or recycler, its children and the Aweme found in each.
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        StringBuilder out = new StringBuilder("activity=")
                                .append(activity == null ? "null" : activity.getClass().getName());
                        Class<?> hold = loader.loadClass("app.morphe.extension.tiktok.wellbeing.SessionPlaybackHold");
                        Object playingAweme = hold.getMethod("currentPlayingAweme").invoke(null);
                        out.append("\n bridge id=").append(hold.getMethod("currentAwemeId").invoke(null) != null)
                                .append(" aweme=").append(playingAweme != null);
                        Class<?> awemeClass = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme");
                        java.util.ArrayDeque<android.view.View> views = new java.util.ArrayDeque<>();
                        java.util.List<android.view.View> roots = feedWindowRoots();
                        views.addAll(roots);
                        for (android.view.View root : roots) {
                            out.append("\n root ").append(root.getClass().getName())
                                    .append(" shown=").append(root.isShown())
                                    .append(" ctx=").append(root.getContext().getClass().getName());
                        }
                        while (!views.isEmpty()) {
                            android.view.View view = views.poll();
                            if (!view.isShown() || !(view instanceof android.view.ViewGroup)) continue;
                            android.view.ViewGroup group = (android.view.ViewGroup) view;
                            String name = view.getClass().getName();
                            if (name.contains("Pager") || name.contains("Recycler")) {
                                out.append("\n  ").append(name).append(" children=").append(group.getChildCount());
                                for (Class<?> up = view.getClass().getSuperclass(); up != null
                                        && !up.getName().startsWith("android."); up = up.getSuperclass()) {
                                    out.append(" < ").append(up.getName());
                                }
                                for (int i = 0; i < group.getChildCount(); i++) {
                                    android.view.View child = group.getChildAt(i);
                                    android.graphics.Rect rect = new android.graphics.Rect();
                                    boolean visible = child.isShown() && child.getGlobalVisibleRect(rect);
                                    out.append("\n    ").append(child.getClass().getName())
                                            .append(" visible=").append(visible ? rect.toShortString() : "no")
                                            .append(" aweme=").append(heldAweme(child, awemeClass) != null);
                                }
                            }
                            for (int i = 0; i < group.getChildCount(); i++) views.add(group.getChildAt(i));
                        }
                        // Field paths from the activity and the shown views to any Aweme, collections
                        // and arrays included. Paths only: no id, caption or creator.
                        java.util.ArrayDeque<Object[]> queue = new java.util.ArrayDeque<>();
                        java.util.Set<Object> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
                        if (activity != null) queue.add(new Object[] { activity, "activity", 0 });
                        java.util.ArrayDeque<android.view.View> shown = new java.util.ArrayDeque<>(roots);
                        while (!shown.isEmpty()) {
                            android.view.View view = shown.poll();
                            if (!view.isShown()) continue;
                            queue.add(new Object[] { view, view.getClass().getName(), 0 });
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                for (int i = 0; i < group.getChildCount(); i++) shown.add(group.getChildAt(i));
                            }
                        }
                        int found = 0, visited = 0;
                        while (!queue.isEmpty() && found < 8 && visited < 200000) {
                            Object[] next = queue.poll();
                            Object value = next[0];
                            String path = (String) next[1];
                            int depth = (Integer) next[2];
                            if (value == null || !seen.add(value)) continue;
                            visited++;
                            if (awemeClass.isInstance(value)) {
                                out.append("\n path ").append(path);
                                found++;
                                continue;
                            }
                            if (depth >= 6) continue;
                            if (value instanceof java.util.Collection) {
                                int i = 0;
                                for (Object item : new java.util.ArrayList<>((java.util.Collection<?>) value)) {
                                    if (i++ >= 64) break;
                                    queue.add(new Object[] { item, path + "[" + (i - 1) + "]", depth + 1 });
                                }
                                continue;
                            }
                            if (value instanceof java.util.Map) {
                                for (Object item : new java.util.ArrayList<>(((java.util.Map<?, ?>) value).values())) {
                                    queue.add(new Object[] { item, path + "{}", depth + 1 });
                                }
                                continue;
                            }
                            if (value.getClass().isArray() && !value.getClass().getComponentType().isPrimitive()) {
                                Object[] items = (Object[]) value;
                                for (int i = 0; i < Math.min(items.length, 64); i++) {
                                    queue.add(new Object[] { items[i], path + "[" + i + "]", depth + 1 });
                                }
                                continue;
                            }
                            for (Class<?> type = value.getClass(); type != null; type = type.getSuperclass()) {
                                String typeName = type.getName();
                                if (typeName.startsWith("java.") || typeName.startsWith("kotlin.")
                                        || typeName.equals("android.view.View")) break;
                                for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                                    Class<?> fieldType = field.getType();
                                    if (fieldType.isPrimitive() || fieldType == String.class
                                            || java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                                    try {
                                        field.setAccessible(true);
                                        Object held = field.get(value);
                                        if (held != null && !(held instanceof android.view.View)) {
                                            queue.add(new Object[] { held,
                                                    path + "." + type.getSimpleName() + "#" + field.getName()
                                                            + ":" + held.getClass().getName(), depth + 1 });
                                        }
                                    } catch (ReflectiveOperationException | RuntimeException unreadable) {
                                        // Not a route.
                                    }
                                }
                            }
                        }
                        out.append("\n visited=").append(visited).append(" found=").append(found);
                        Log.i(TAG, "ok feedpager\n" + out);
                        break;
                    }
                    case "videoinfo": {
                        // Technical facts about the current video that decide which surfaces
                        // TikTok offers on it: the caption's language code and whether TikTok
                        // marks the caption as translatable. No caption text, id or creator.
                        Object aweme = currentAweme();
                        if (aweme == null) throw new IllegalStateException("no current video");
                        Object language = aweme.getClass().getMethod("getDescLanguage").invoke(aweme);
                        Object translatable = aweme.getClass().getMethod("isDescTranslatable").invoke(aweme);
                        Object desc = aweme.getClass().getMethod("getDesc").invoke(aweme);
                        // A photo post the way Hushfeed's photo filter tells one, and the video's
                        // length (TikTok draws a seek bar on long ones).
                        Object images = aweme.getClass().getMethod("getImageInfos").invoke(aweme);
                        boolean photo = (images instanceof java.util.Collection && !((java.util.Collection<?>) images).isEmpty())
                                || aweme.getClass().getMethod("getPhotoModeImageInfo").invoke(aweme) != null
                                || aweme.getClass().getMethod("getPhotoModeTextInfo").invoke(aweme) != null;
                        Object video = aweme.getClass().getMethod("getVideo").invoke(aweme);
                        Object duration = video == null ? null : video.getClass().getMethod("getDuration").invoke(video);
                        // The facts the feed filters decide by, read the way TikTok's model
                        // offers them, as yes or no: a verified author, an AI label, a LIVE
                        // item, a sound named "original sound". No names and no ids.
                        Object creator = optional(aweme, "getAuthor");
                        Object verificationType = optional(creator, "getVerificationType");
                        boolean verified = (verificationType instanceof Number && ((Number) verificationType).intValue() != 0)
                                || !blank(optional(creator, "getCustomVerify"))
                                || !blank(optional(creator, "getEnterpriseVerifyReason"));
                        Object aigc = optional(aweme, "getAigcInfo");
                        Object aigcLabel = optional(aigc, "getAIGCLabelType");
                        Object moderation = optional(aweme, "getModerationAigcInfo");
                        Object moderationLabel = optional(moderation, "getModerationAigcLabelType");
                        Object moderationStatus = optional(moderation, "getModerationUserLabelStatus");
                        boolean aiLabel = (aigcLabel instanceof Number && ((Number) aigcLabel).intValue() != 0)
                                || (moderationLabel instanceof Number && ((Number) moderationLabel).longValue() != 0)
                                || (moderationStatus instanceof Number && ((Number) moderationStatus).longValue() != 0);
                        // TikTok 47.0.3 reports a profile view only for an account of 5,000
                        // followers or fewer: a bucket, not the count.
                        Object followerCount = optional(creator, "getFollowerCount");
                        String followers = !(followerCount instanceof Number) ? "unknown"
                                : ((Number) followerCount).intValue() <= 0 ? "zero"
                                : ((Number) followerCount).intValue() <= 5000 ? "5000orFewer" : "over5000";
                        // The feed leaves the author's follower count at zero (only the profile
                        // fills it), so the video's likes stand in for a small creator: a bucket.
                        Object statistics = optional(aweme, "getStatistics");
                        String likes = countBucket(optional(statistics, "getDiggCount"));
                        // The comment sheet's title shows this one, so its check needs a big one.
                        String comments = countBucket(optional(statistics, "getCommentCount"));
                        Object awemeType = optional(aweme, "getAwemeType");
                        Object liveId = optional(aweme, "getLiveId");
                        Object music = optional(aweme, "getMusic");
                        Object soundName = optional(music, "getMusicName");
                        if (blank(soundName)) soundName = optional(music, "getTitle");
                        boolean originalSound = !blank(soundName)
                                && String.valueOf(soundName).toLowerCase(java.util.Locale.ROOT).contains("original sound");
                        Log.i(TAG, "ok videoinfo descLanguage=" + language
                                + " descTranslatable=" + translatable
                                + " hasDesc=" + (desc != null && String.valueOf(desc).trim().length() > 0)
                                + " photo=" + photo + " durationMs=" + duration
                                + " verified=" + verified + " aiLabel=" + aiLabel + " authorFollowers=" + followers
                                + " likes=" + likes + " comments=" + comments
                                // The author's story status as stored, then as the getter the
                                // story ring switch filters answers it: a ring check needs a
                                // creator with a story and can't see the drawable.
                                + " storyStatus=" + (creator == null ? null : fieldValue(creator, "storyStatus"))
                                + "/" + optional(creator, "getStoryStatus")
                                // Whether the author is LIVE right now (a room id), yes or no:
                                // with a story status it finds a creator for Story over LIVE.
                                + " authorLive=" + authorLive(creator)
                                // Whether TikTok serves it as separate video and audio (DASH),
                                // the case a chosen-quality download muxes itself.
                                + " dash=" + optional(video, "hasDashBitrate")
                                + " gears=" + gearList(loader, video)
                                // The frame TikTok's own download addresses say they are (clean,
                                // then watermarked), which a chosen size can defer to.
                                + " own=" + frame(optional(video, "getDownloadNoWatermarkAddr"))
                                + "/" + frame(optional(video, "getDownloadAddr"))
                                + " captions=" + captionList(loader, video)
                                // The test account's own state on this video: liked, following.
                                + " liked=" + optional(aweme, "isLike")
                                + " following=" + (optional(creator, "getFollowStatus") instanceof Number
                                        ? ((Number) optional(creator, "getFollowStatus")).intValue() != 0 : "unknown")
                                + " awemeType=" + awemeType
                                // Whether it's a story, and the server's share-to-story number
                                // (2 lets Add to Story show): finds a story for that switch.
                                + " story=" + optional(aweme, "getIsTikTokStory")
                                + " shareStory=" + optional(aweme, "getShareStoryStatus")
                                + " ad=" + optional(aweme, "isAd")
                                + " live=" + (liveId instanceof Number && ((Number) liveId).longValue() > 0)
                                + " originalSound=" + originalSound
                                // What the video says about duets and stitches, as its getters
                                // hand it back: 0 anyone, 1 the creator's friends only, 2 closed
                                // for music or a partnership. Allow Duet and Stitch answers 1 as 0
                                // while it is on, so read these with the switch off to find a
                                // video its creator closed.
                                + " duetSetting=" + optional(aweme, "getDuetSetting")
                                + " stitchSetting=" + optional(aweme, "getStitchSetting")
                                // The other two places TikTok decides a duet or a stitch: the
                                // creator's account-wide choice, and the permission block the
                                // server sends with the video.
                                + " authorDuet=" + optional(creator, "getDuetSetting")
                                + " authorStitch=" + optional(creator, "getStitchSetting")
                                + " permDuet=" + optional(optional(aweme, "getInteractPermission"), "getDuet")
                                + " permStitch=" + optional(optional(aweme, "getInteractPermission"), "getStitch")
                                // The creator's content reuse choice for Add to Story in the share
                                // sheet: 0 anyone. Allow Add to Story anyway answers everything as 0
                                // while it is on, so read it with the switch off.
                                + " permStory=" + optional(optional(aweme, "getInteractPermission"), "getAllowAddingToStory")
                                // How long ago it was posted, in seconds, for checking an order
                                // by date (Latest first on Following).
                                + " postedAgo=" + postedAgo(optional(aweme, "getCreateTime"))
                                // The country TikTok says the video was posted from, two letters,
                                // for comparing For You's mix under a SIM override.
                                + " region=" + optional(aweme, "getRegion")
                                // TikTok Subs' paywalled posts, the ones Hide subscriber-only
                                // videos drops (47.4.3).
                                + " subOnly=" + optional(aweme, "isSubOnlyVideo"));
                        break;
                    }
                    case "labreport": {
                        // The Feature Gate Lab's learn mode from the shell: op=begin starts a
                        // recording, op=stop ends it and logs the report in numbered parts, since
                        // one log line holds about 4 KB and a report runs longer.
                        Class<?> learn = loader.loadClass(
                                "app.morphe.extension.tiktok.featuregatelab.FeatureGateLearnMode");
                        if ("begin".equals(intent.getStringExtra("op"))) {
                            learn.getMethod("begin").invoke(null);
                            Log.i(TAG, "ok labreport recording=" + learn.getMethod("isRecording").invoke(null));
                            break;
                        }
                        String report = String.valueOf(learn.getMethod("stopAndBuildReport").invoke(null));
                        // -e key <name>: only that gate's entry, or read=false when the recording
                        // never saw it. A whole report runs to 30 parts and more.
                        String key = intent.getStringExtra("key");
                        if (key != null) {
                            int at = report.indexOf("\"key\": \"" + key + "\"");
                            if (at < 0) {
                                Log.i(TAG, "ok labreport key " + key + " read=false");
                            } else {
                                int open = report.lastIndexOf('{', at);
                                int close = report.indexOf('}', at);
                                Log.i(TAG, "ok labreport key " + key + " read=true "
                                        + report.substring(open, close + 1).replaceAll("\\s+", " "));
                            }
                            break;
                        }
                        int size = 3000;
                        int parts = Math.max(1, (report.length() + size - 1) / size);
                        for (int part = 0; part < parts; part++) {
                            Log.i(TAG, "ok labreport part " + (part + 1) + "/" + parts + " "
                                    + report.substring(part * size, Math.min(report.length(), (part + 1) * size)));
                        }
                        break;
                    }
                    case "lablatest": {
                        // What the Lab's recorder last saw one gate read as, at any time since
                        // TikTok started rather than inside a recording, so a gate read once at
                        // startup (the tab layout's tab_fcp_config_v2) can be captured: -e key
                        // <name>. Needs the Feature Gate Recorder patch. Logged in parts like
                        // labreport, since a structured gate runs past one log line.
                        Class<?> learn = loader.loadClass(
                                "app.morphe.extension.tiktok.featuregatelab.FeatureGateLearnMode");
                        Field latestField = learn.getDeclaredField("latest");
                        latestField.setAccessible(true);
                        String key = required(intent, "key");
                        Map<String, String> seen = new java.util.LinkedHashMap<>();
                        synchronized (learn) {
                            for (Map.Entry<?, ?> entry : ((Map<?, ?>) latestField.get(null)).entrySet()) {
                                String[] identity = String.valueOf(entry.getKey()).split("\n", 3);
                                if (identity.length == 3 && key.equals(identity[1])) {
                                    seen.put(identity[0] + " " + identity[2], String.valueOf(entry.getValue()));
                                }
                            }
                        }
                        if (seen.isEmpty()) Log.i(TAG, "ok lablatest " + key + " seen=false");
                        for (Map.Entry<String, String> entry : seen.entrySet()) {
                            String text = entry.getValue();
                            int size = 3000;
                            int parts = Math.max(1, (text.length() + size - 1) / size);
                            for (int part = 0; part < parts; part++) {
                                Log.i(TAG, "ok lablatest " + key + " " + entry.getKey() + " part "
                                        + (part + 1) + "/" + parts + " "
                                        + text.substring(part * size, Math.min(text.length(), (part + 1) * size)));
                            }
                        }
                        break;
                    }
                    case "feedmute": {
                        // What Mute feed videos matches on: each engine it has seen with the
                        // source id TikTok's player reports for it, whether it counts as a feed
                        // engine and whether the engine is muted right now, the videos the
                        // controller asked for, and the one on screen. Ids by their last six
                        // digits only.
                        Class<?> mute = loader.loadClass("app.morphe.extension.tiktok.playback.FeedMute");
                        Field enginesField = mute.getDeclaredField("ENGINES");
                        enginesField.setAccessible(true);
                        Field feedEnginesField = mute.getDeclaredField("FEED_ENGINES");
                        feedEnginesField.setAccessible(true);
                        Field playsField = mute.getDeclaredField("PLAYS");
                        playsField.setAccessible(true);
                        Method sourceId = mute.getDeclaredMethod("engineSourceId", Object.class);
                        sourceId.setAccessible(true);
                        Method isMute = mute.getDeclaredMethod("engineIsMute", Object.class);
                        isMute.setAccessible(true);
                        StringBuilder out = new StringBuilder("engines=");
                        Map<?, ?> engines = (Map<?, ?>) enginesField.get(null);
                        Map<?, ?> feedEngines = (Map<?, ?>) feedEnginesField.get(null);
                        List<Object> seen;
                        synchronized (engines) {
                            seen = new ArrayList<>(engines.keySet());
                        }
                        for (Object engine : seen) {
                            boolean feed;
                            synchronized (feedEngines) {
                                feed = feedEngines.containsKey(engine);
                            }
                            out.append(Integer.toHexString(System.identityHashCode(engine))).append(':')
                                    .append(tail(sourceId.invoke(null, engine)))
                                    .append(feed ? ":feed" : "")
                                    .append(Boolean.TRUE.equals(isMute.invoke(null, engine)) ? ":muted" : ":sound")
                                    .append(' ');
                        }
                        out.append("| plays=");
                        Map<?, ?> plays = (Map<?, ?>) playsField.get(null);
                        synchronized (plays) {
                            for (Map.Entry<?, ?> play : plays.entrySet()) {
                                out.append(tail(play.getKey())).append('=').append(play.getValue()).append(' ');
                            }
                        }
                        Object aweme = currentAweme();
                        out.append("| current=").append(tail(optional(aweme, "getAid")));
                        Log.i(TAG, "ok feedmute " + out);
                        break;
                    }
                    case "pitaya": {
                        // Whether Pitaya came up: the Pitaya libraries loaded into TikTok, the
                        // real core provider its plugin hands over (null while every core is
                        // TikTok's "host not ready" stand-in), the cores asked for so far and
                        // what answers each, and the boot loader's state. PitayaLite is left
                        // out on purpose: reading its fields runs its class initializer, which
                        // loads libAndroidPitayaProxy, so the library list answers for it.
                        StringBuilder out = new StringBuilder("libs=");
                        java.util.Set<String> libs = new java.util.TreeSet<>();
                        try (java.io.BufferedReader maps = new java.io.BufferedReader(
                                new java.io.FileReader("/proc/self/maps"))) {
                            for (String line; (line = maps.readLine()) != null; ) {
                                int slash = line.lastIndexOf('/');
                                if (slash >= 0 && line.toLowerCase(java.util.Locale.ROOT).contains("pitaya")) {
                                    libs.add(line.substring(slash + 1));
                                }
                            }
                        }
                        out.append(libs).append(' ');
                        for (String name : new String[] {
                                "com.bytedance.pitaya.api.mutilinstance.DelegateCoreProvider",
                                "com.bytedance.pitaya.api.PitayaBootLoader"}) {
                            Class<?> type = loader.loadClass(name);
                            out.append(type.getSimpleName()).append('{');
                            for (Field field : type.getDeclaredFields()) {
                                if (!java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                                field.setAccessible(true);
                                Object value = field.get(null);
                                String shown;
                                if (value == null || value instanceof Boolean || value instanceof Number) {
                                    shown = String.valueOf(value);
                                } else if (value instanceof Map) {
                                    StringBuilder entries = new StringBuilder("[");
                                    synchronized (value) {
                                        for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                                            entries.append(entry.getKey()).append('=')
                                                    .append(entry.getValue() == null ? "null" : entry.getValue().getClass().getSimpleName())
                                                    .append(' ');
                                        }
                                    }
                                    shown = entries.append(']').toString();
                                } else {
                                    shown = value.getClass().getName();
                                }
                                out.append(field.getName()).append('=').append(shown).append(' ');
                            }
                            out.append("} ");
                        }
                        Log.i(TAG, "ok pitaya " + out);
                        break;
                    }
                    case "addrs": {
                        // Which addresses the current post's video carries and where they point,
                        // to tell a photo post's server-side render from an empty shell. Host and
                        // path only, since a query can carry tokens.
                        Object aweme = currentAweme();
                        if (aweme == null) throw new IllegalStateException("no current video");
                        Object video = optional(aweme, "getVideo");
                        Object images = optional(aweme, "getImageInfos");
                        StringBuilder out = new StringBuilder("awemeType=").append(optional(aweme, "getAwemeType"))
                                .append(" images=").append(images instanceof java.util.Collection
                                        ? String.valueOf(((java.util.Collection<?>) images).size()) : "none");
                        for (String getter : new String[]{"getPlayAddr", "getPlayAddrH264", "getPlayAddrBytevc1",
                                "getDownloadAddr", "getDownloadNoWatermarkAddr"}) {
                            out.append(' ').append(getter.substring(3)).append('=')
                                    .append(addressReport(optional(video, getter)));
                        }
                        Log.i(TAG, "ok addrs " + out);
                        break;
                    }
                    case "covers": {
                        // Every cover the current video's model holds, read from its fields so a
                        // getter that swaps in another cover can't hide one: url count and frame
                        // size only, which says whether Save cover could fetch a bigger image.
                        Object aweme = currentAweme();
                        if (aweme == null) throw new IllegalStateException("no current video");
                        Object video = optional(aweme, "getVideo");
                        if (video == null) throw new IllegalStateException("no video model");
                        StringBuilder out = new StringBuilder("video=")
                                .append(optional(video, "getWidth")).append('x').append(optional(video, "getHeight"));
                        for (String name : new String[]{"originCoverValue", "cover", "lowResCover", "dynamicCover",
                                "animatedCover", "aiCover", "aiDynamicCover", "aiDynamicCoverBak", "cachedOuterCoverUrl"}) {
                            Object model;
                            try {
                                Field field = video.getClass().getDeclaredField(name);
                                field.setAccessible(true);
                                model = field.get(video);
                            } catch (NoSuchFieldException missing) {
                                out.append(' ').append(name).append("=nofield");
                                continue;
                            }
                            Object urls = optional(model, "getUrlList");
                            out.append(' ').append(name).append('=').append(model == null ? "null"
                                    : (urls instanceof List ? ((List<?>) urls).size() : -1) + "urls," + frame(model));
                            // The image template the CDN renders, the part of the last path
                            // segment after its '~': it names the size actually served.
                            if (urls instanceof List && !((List<?>) urls).isEmpty()) {
                                String segment = android.net.Uri.parse(String.valueOf(((List<?>) urls).get(0)))
                                        .getLastPathSegment();
                                int tilde = segment == null ? -1 : segment.indexOf('~');
                                out.append(',').append(tilde < 0 ? "notemplate" : segment.substring(tilde + 1));
                            }
                        }
                        Log.i(TAG, "ok covers " + out);
                        break;
                    }
                    case "coversizes": {
                        // Fetches each cover the current video's model holds and reads the size
                        // the image server actually sent, off the main thread. Sizes only.
                        Object aweme = currentAweme();
                        if (aweme == null) throw new IllegalStateException("no current video");
                        final Object video = optional(aweme, "getVideo");
                        if (video == null) throw new IllegalStateException("no video model");
                        new Thread(() -> {
                            StringBuilder out = new StringBuilder();
                            for (String name : new String[]{"originCoverValue", "cover", "dynamicCover"}) {
                                try {
                                    Field field = video.getClass().getDeclaredField(name);
                                    field.setAccessible(true);
                                    Object urls = optional(field.get(video), "getUrlList");
                                    if (!(urls instanceof List) || ((List<?>) urls).isEmpty()) {
                                        out.append(' ').append(name).append("=nourls");
                                        continue;
                                    }
                                    java.net.HttpURLConnection connection = (java.net.HttpURLConnection)
                                            new java.net.URL(String.valueOf(((List<?>) urls).get(0))).openConnection();
                                    connection.setConnectTimeout(10000);
                                    connection.setReadTimeout(15000);
                                    byte[] body;
                                    try (java.io.InputStream in = connection.getInputStream()) {
                                        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                                        byte[] chunk = new byte[16384];
                                        for (int read; (read = in.read(chunk)) > 0; ) bytes.write(chunk, 0, read);
                                        body = bytes.toByteArray();
                                    }
                                    android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
                                    bounds.inJustDecodeBounds = true;
                                    android.graphics.BitmapFactory.decodeByteArray(body, 0, body.length, bounds);
                                    out.append(' ').append(name).append('=').append(connection.getResponseCode())
                                            .append(',').append(bounds.outWidth).append('x').append(bounds.outHeight)
                                            .append(',').append(bounds.outMimeType).append(',').append(body.length).append('B');
                                } catch (Throwable failure) {
                                    out.append(' ').append(name).append("=failed:").append(failure.getClass().getSimpleName());
                                }
                            }
                            Log.i(TAG, "ok coversizes" + out);
                        }).start();
                        break;
                    }
                    case "collect": {
                        // Adds or removes one favourite through TikTok's own AwemeCollectionAgent,
                        // found by its parameter shape since the method's name changes by build,
                        // and logs what TikTok answers. Extras: aid, on (true or false).
                        String aid = intent.getStringExtra("aid");
                        boolean on = Boolean.parseBoolean(intent.getStringExtra("on"));
                        if ("current".equals(aid)) {
                            Object aweme = currentAweme();
                            aid = aweme == null ? null : String.valueOf(optional(aweme, "getAid"));
                        }
                        if (aid == null || aid.isEmpty()) throw new IllegalArgumentException("no aid");
                        Class<?> agentClass = loader.loadClass(
                                "com.ss.android.ugc.aweme.favorites.business.aweme.AwemeCollectionAgent");
                        Class<?> function2 = loader.loadClass("kotlin.jvm.functions.Function2");
                        java.lang.reflect.Method call = null;
                        for (java.lang.reflect.Method m : agentClass.getMethods()) {
                            Class<?>[] p = m.getParameterTypes();
                            if (p.length == 5 && p[0] == String.class && p[1] == boolean.class
                                    && p[2] == java.util.Map.class && p[3] == function2 && p[4] == function2) {
                                call = m;
                            }
                        }
                        if (call == null) throw new IllegalStateException("no collect method on the agent");
                        // R8 renames kotlin.Unit's INSTANCE, so take its one static Unit field.
                        Class<?> unitClass = loader.loadClass("kotlin.Unit");
                        Object unit = null;
                        for (java.lang.reflect.Field field : unitClass.getDeclaredFields()) {
                            if (java.lang.reflect.Modifier.isStatic(field.getModifiers())
                                    && field.getType() == unitClass) {
                                field.setAccessible(true);
                                unit = field.get(null);
                            }
                        }
                        final Object done = unit;
                        Object success = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{function2},
                                (proxy, method, a) -> answer(method, a, done, "success"));
                        Object failure = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{function2},
                                (proxy, method, a) -> answer(method, a, done, "failure"));
                        Object agent = agentClass.getConstructor().newInstance();
                        call.invoke(agent, aid, on, new java.util.HashMap<String, Object>(), success, failure);
                        Log.i(TAG, "ok collect sent aid=" + aid + " on=" + on + " via " + call.getName());
                        break;
                    }
                    case "favgrid": {
                        // Every list the grid hook last handed a grid (#516): per video its id,
                        // what its status marks (deleted, private, in review), and which details
                        // it still carries as counts and yes or no, never the text. Says whether a
                        // saved video that's gone still comes with a cover, a creator or a caption.
                        Class<?> sort = loader.loadClass("app.morphe.extension.tiktok.feed.GridSort");
                        Field handedField = sort.getDeclaredField("HANDED");
                        handedField.setAccessible(true);
                        Field tabsField = sort.getDeclaredField("TABS");
                        tabsField.setAccessible(true);
                        // Copies, read on the main thread the hook writes them on.
                        java.util.Map<?, ?> handed =
                                new java.util.IdentityHashMap<>((java.util.Map<?, ?>) handedField.get(null));
                        java.util.Map<?, ?> tabs =
                                new java.util.IdentityHashMap<>((java.util.Map<?, ?>) tabsField.get(null));
                        // -e gone <id> stands in for TikTok answering that one saved video can't
                        // be played any more, and -e back <id> for one that plays again: the
                        // video's own mark is set and its list goes through the memory's hook as
                        // a freshly loaded one, the way a reload hands it over. A test account
                        // can't make someone else's video go away, and its own deleted post
                        // leaves Favorites instead of turning grey.
                        String gone = intent.getStringExtra("gone");
                        String back = intent.getStringExtra("back");
                        if (gone != null || back != null) {
                            String wanted = gone != null ? gone : back;
                            Method listIn = loader.loadClass("app.morphe.extension.tiktok.feed.SavedVideoMemory")
                                    .getDeclaredMethod("listIn", Object.class, List.class, boolean.class);
                            listIn.setAccessible(true);
                            int marked = 0;
                            for (java.util.Map.Entry<?, ?> entry : handed.entrySet()) {
                                if (!(entry.getValue() instanceof List)) continue;
                                List<?> list = (List<?>) entry.getValue();
                                for (Object aweme : list) {
                                    if (!wanted.equals(String.valueOf(optional(aweme, "getAid")))) continue;
                                    Field canPlay = null;
                                    for (Class<?> type = aweme.getClass(); type != null && canPlay == null;
                                            type = type.getSuperclass()) {
                                        try {
                                            canPlay = type.getDeclaredField("canPlay");
                                        } catch (NoSuchFieldException absent) {
                                            canPlay = null;
                                        }
                                    }
                                    if (canPlay == null) throw new IllegalStateException("no canPlay field");
                                    canPlay.setAccessible(true);
                                    if (canPlay.getType() == boolean.class) canPlay.setBoolean(aweme, gone == null);
                                    else canPlay.set(aweme, gone == null);
                                    listIn.invoke(null, entry.getKey(), list, true);
                                    marked++;
                                }
                            }
                            Log.i(TAG, "favgrid marked canPlay=" + (gone == null) + " lists=" + marked);
                        }
                        int most = 60;
                        String only = intent.getStringExtra("tab");
                        for (java.util.Map.Entry<?, ?> entry : handed.entrySet()) {
                            Object tab = tabs.get(entry.getKey());
                            if (only != null && !only.equals(String.valueOf(tab))) continue;
                            List<?> list = entry.getValue() instanceof List ? (List<?>) entry.getValue() : null;
                            Log.i(TAG, "favgrid list tab=" + tab + " adapter=" + entry.getKey().getClass().getName()
                                    + " size=" + (list == null ? -1 : list.size()));
                            if (list == null) continue;
                            for (Object aweme : list) {
                                if (most-- <= 0) break;
                                Object status = optional(aweme, "getStatus");
                                StringBuilder marks = new StringBuilder();
                                if (status != null) {
                                    for (Field field : status.getClass().getDeclaredFields()) {
                                        if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                                        field.setAccessible(true);
                                        Object value = field.get(status);
                                        if (Boolean.TRUE.equals(value)
                                                || value instanceof Integer && (Integer) value != 0) {
                                            marks.append(' ').append(field.getName()).append('=').append(value);
                                        }
                                    }
                                }
                                Object author = optional(aweme, "getAuthor");
                                Object video = optional(aweme, "getVideo");
                                Object cover = optional(video, "getCover");
                                Object urls = optional(cover, "getUrlList");
                                Object desc = optional(aweme, "getDesc");
                                Log.i(TAG, "favgrid aid=" + optional(aweme, "getAid")
                                        + " type=" + optional(aweme, "getAwemeType")
                                        + " status=" + (status == null ? "null" : "[" + marks.toString().trim() + "]")
                                        + " canPlay=" + optional(aweme, "isCanPlay")
                                        + " author=" + (author == null ? "null" : blank(optional(author, "getUniqueId")) ? "nohandle" : "handle")
                                        + " desc=" + (desc == null ? "null" : String.valueOf(desc).length())
                                        + " created=" + optional(aweme, "getCreateTime")
                                        + " video=" + (video == null ? "null" : "yes")
                                        + " cover=" + (urls instanceof List ? ((List<?>) urls).size() + "urls" : String.valueOf(cover == null ? "null" : "nourls")));
                            }
                        }
                        Log.i(TAG, "ok favgrid lists=" + handed.size());
                        break;
                    }
                    case "msgtap": {
                        // Every LIVE message TikTok's message channels parse, counted by its method
                        // name (#513). Every channel passes each message to the message service's
                        // interceptors (47.9.3: X.0J3q -> MessageService.notifyOnMessage), so one
                        // interceptor there sees them all. -e mode start adds it and clears the
                        // counts, -e mode report logs them (-e stop true also removes it). The
                        // service comes from TikTok's service lookup, -e lookup (48.0.2: X.04v9)
                        // and -e method (LIZJ). Names only, no message content.
                        Class<?> serviceType = loader.loadClass("com.bytedance.android.message.IMessageService");
                        Class<?> interceptorType = loader.loadClass("com.ss.ugc.live.sdk.message.interfaces.IInterceptor");
                        java.lang.reflect.Method methodName = loader.loadClass("com.ss.ugc.live.sdk.message.data.IMessage")
                                .getMethod("getMethodName");
                        String lookup = intent.getStringExtra("lookup");
                        String lookupMethod = intent.getStringExtra("method");
                        Object service = loader.loadClass(lookup == null ? "X.04NC" : lookup)
                                .getMethod(lookupMethod == null ? "LIZJ" : lookupMethod, Class.class)
                                .invoke(null, serviceType);
                        if (service == null) throw new IllegalStateException("no message service");
                        String mode = required(intent, "mode");
                        if ("start".equals(mode)) {
                            if (messageTap != null) {
                                serviceType.getMethod("removeMessageInterceptor", interceptorType).invoke(service, messageTap);
                            }
                            MESSAGE_COUNTS.clear();
                            String self = intent.getStringExtra("self");
                            tapSelf = self == null ? 0 : Long.parseLong(self);
                            messageTap =java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{interceptorType},
                                    (proxy, method, a) -> {
                                        switch (method.getName()) {
                                            case "onMessage":
                                                Object name = a == null || a[0] == null ? null : methodName.invoke(a[0]);
                                                MESSAGE_COUNTS.computeIfAbsent(String.valueOf(name),
                                                        k -> new java.util.concurrent.atomic.AtomicInteger()).incrementAndGet();
                                                if (tapSelf != 0 && a[0] != null
                                                        && mentions(a[0], tapSelf, 5, new java.util.IdentityHashMap<>())) {
                                                    MESSAGE_COUNTS.computeIfAbsent("self:" + name,
                                                            k -> new java.util.concurrent.atomic.AtomicInteger()).incrementAndGet();
                                                }
                                                return false;
                                            case "hashCode": return System.identityHashCode(proxy);
                                            case "equals": return a != null && proxy == a[0];
                                            default: return "hushfeed message tap";
                                        }
                                    });
                            serviceType.getMethod("addMessageInterceptor", interceptorType).invoke(service, messageTap);
                            Log.i(TAG, "ok msgtap started");
                        } else {
                            java.util.List<java.util.Map.Entry<String, java.util.concurrent.atomic.AtomicInteger>> counts =
                                    new java.util.ArrayList<>(MESSAGE_COUNTS.entrySet());
                            counts.sort((x, y) -> y.getValue().get() - x.getValue().get());
                            int total = 0;
                            StringBuilder out = new StringBuilder();
                            for (java.util.Map.Entry<String, java.util.concurrent.atomic.AtomicInteger> entry : counts) {
                                total += entry.getValue().get();
                                out.append(' ').append(entry.getKey()).append('=').append(entry.getValue().get());
                            }
                            if (Boolean.parseBoolean(intent.getStringExtra("stop")) && messageTap != null) {
                                serviceType.getMethod("removeMessageInterceptor", interceptorType).invoke(service, messageTap);
                                messageTap = null;
                            }
                            Log.i(TAG, "ok msgtap total=" + total + (messageTap == null ? " (stopped)" : "") + out);
                        }
                        break;
                    }
                    case "roompost": {
                        // Posts the room page in front's own room to the page's RoomChannel, the
                        // way a room enter's success does (48.0.2: X.0LHV.LJ, DataChannel.D10), to
                        // see what binds from it in a room whose enter Ghost mode held (#513).
                        // -e field names the page's DataChannel field (47.9.3: S), -e post its
                        // posting method (D10).
                        Class<?> owner = loader.loadClass("app.morphe.extension.tiktok.live.LiveRecordChip");
                        Field held = owner.getDeclaredField("page");
                        held.setAccessible(true);
                        Object fragment = ((java.lang.ref.Reference<?>) held.get(null)).get();
                        if (fragment == null) throw new IllegalStateException("no room page held");
                        Method roomOf = owner.getDeclaredMethod("roomOf", Object.class);
                        roomOf.setAccessible(true);
                        Object room = roomOf.invoke(null, fragment);
                        if (room == null) throw new IllegalStateException("no room on the page");
                        String fieldName = intent.getStringExtra("field");
                        String postName = intent.getStringExtra("post");
                        Object channel = fieldValue(fragment, fieldName == null ? "S" : fieldName);
                        if (channel == null) throw new IllegalStateException("no data channel on the page");
                        Class<?> roomChannel = loader.loadClass("com.bytedance.android.livesdk.dataChannel.RoomChannel");
                        channel.getClass().getMethod(postName == null ? "D10" : postName, Class.class, Object.class)
                                .invoke(channel, roomChannel, room);
                        Object ownerUser = room.getClass().getMethod("getOwner").invoke(room);
                        Object nickname = ownerUser == null ? null : optional(ownerUser, "getNickName");
                        Log.i(TAG, "ok roompost owner=" + (ownerUser != null)
                                + " nickname=" + (nickname == null ? "none" : "set/" + String.valueOf(nickname).length()));
                        break;
                    }
                    case "msgstate": {
                        // The message channel in the room page in front (#513): its fields one
                        // level down (need-message flag, state machine, kind) and whether it is the
                        // SDK's current channel. It sits in the page's DataChannel (47.9.3: field
                        // S) under the channel key (X.1NpP), read with -e get (Cm0). -e call
                        // needMessage or startMessage calls that on it first.
                        // -e source current reads the SDK's current channel instead, with no room
                        // page needed (a feed LIVE preview's, say).
                        Class<?> owner = loader.loadClass("app.morphe.extension.tiktok.live.LiveRecordChip");
                        boolean fromCurrent = "current".equals(intent.getStringExtra("source"));
                        Object fragment = null;
                        Object manager;
                        if (fromCurrent) {
                            Field slot = loader.loadClass("X.0Iz9").getDeclaredField("LIZIZ");
                            slot.setAccessible(true);
                            manager = slot.get(null);
                        } else {
                            Field held = owner.getDeclaredField("page");
                            held.setAccessible(true);
                            fragment = ((java.lang.ref.Reference<?>) held.get(null)).get();
                            if (fragment == null) throw new IllegalStateException("no room page held");
                            Object channel = fieldValue(fragment, "S");
                            if (channel == null) throw new IllegalStateException("no data channel on the page");
                            String key = intent.getStringExtra("key");
                            String getter = intent.getStringExtra("get");
                            manager = channel.getClass().getMethod(getter == null ? "Cm0" : getter, Class.class)
                                    .invoke(channel, loader.loadClass(key == null ? "X.0aW4" : key));
                        }
                        if (manager == null) {
                            Log.i(TAG, "ok msgstate no channel on the page");
                            break;
                        }
                        // -e events start adds a listener for the channel's events (fetch started,
                        // succeeded or failed, socket connected, messages queued) and clears the
                        // counts; -e events report logs them with the last failure's class and
                        // message, cut short.
                        String events = intent.getStringExtra("events");
                        if ("start".equals(events)) {
                            Class<?> listenerType = loader.loadClass("com.ss.ugc.live.sdk.message.interfaces.EventListener");
                            if (channelEvents != null) {
                                try {
                                    manager.getClass().getMethod("removeEventListener", listenerType).invoke(manager, channelEvents);
                                } catch (ReflectiveOperationException gone) {
                                    // another channel's listener; nothing to take off this one
                                }
                            }
                            EVENT_COUNTS.clear();
                            channelFailure = null;
                            channelEvents = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{listenerType},
                                    (proxy, method, a) -> {
                                        switch (method.getName()) {
                                            case "hashCode": return System.identityHashCode(proxy);
                                            case "equals": return a != null && proxy == a[0];
                                            case "toString": return "hushfeed channel events";
                                            default:
                                                EVENT_COUNTS.computeIfAbsent(method.getName(),
                                                        k -> new java.util.concurrent.atomic.AtomicInteger()).incrementAndGet();
                                                if (a != null && a.length == 1 && a[0] instanceof Throwable) {
                                                    Throwable failure = (Throwable) a[0];
                                                    String text = String.valueOf(failure.getMessage());
                                                    channelFailure = method.getName() + " " + failure.getClass().getName() + ": "
                                                            + (text.length() > 160 ? text.substring(0, 160) : text);
                                                }
                                                return null;
                                        }
                                    });
                            manager.getClass().getMethod("addEventListener", listenerType).invoke(manager, channelEvents);
                        } else if ("report".equals(events)) {
                            StringBuilder counted = new StringBuilder();
                            for (java.util.Map.Entry<String, java.util.concurrent.atomic.AtomicInteger> entry : EVENT_COUNTS.entrySet()) {
                                counted.append(' ').append(entry.getKey()).append('=').append(entry.getValue().get());
                            }
                            Log.i(TAG, "ok msgstate events" + counted + " wsConnected="
                                    + manager.getClass().getMethod("isWsConnected").invoke(manager)
                                    + (channelFailure == null ? "" : " failure=" + channelFailure));
                        }
                        String call = intent.getStringExtra("call");
                        if (call != null) manager.getClass().getMethod(call).invoke(manager);
                        // The SDK's current channel and its room (48.0.2: X.0K6c.LIZIZ and LIZ), what
                        // the chat's own start asks for by room id (MessageService.get(J)).
                        Class<?> builder = loader.loadClass("X.0Iz9");
                        Field current = builder.getDeclaredField("LIZIZ");
                        current.setAccessible(true);
                        Field currentRoom = builder.getDeclaredField("LIZ");
                        currentRoom.setAccessible(true);
                        Method roomOf = owner.getDeclaredMethod("roomOf", Object.class);
                        roomOf.setAccessible(true);
                        Object room = fragment == null ? null : roomOf.invoke(null, fragment);
                        Object roomId = room == null ? null : room.getClass().getMethod("getId").invoke(room);
                        Object configuration = manager.getClass().getMethod("getMessageConfiguration").invoke(manager);
                        Object scene = configuration == null ? null : fieldValue(configuration, "LIZ");
                        Log.i(TAG, "ok msgstate " + manager.getClass().getName()
                                + (call == null ? "" : " called=" + call)
                                + " current=" + (current.get(null) == manager)
                                + " currentRoomIsThis=" + (roomId != null && roomId.equals(currentRoom.get(null)))
                                + " kind=" + (scene == null ? null : fieldValue(scene, "LJIILIIL"))
                                + describe(manager, 2));
                        // The channel's core (48.0.2: X.0KDe in field LIZ) and its state machine
                        // (LJIIJ, X.0AKG), one line each.
                        Object core = fieldValue(manager, "LIZ");
                        if (core != null) {
                            Log.i(TAG, "ok msgstate core " + core.getClass().getName() + describe(core, 0));
                            Object machine = fieldValue(core, "LJIIJ");
                            if (machine != null) {
                                Log.i(TAG, "ok msgstate machine " + machine.getClass().getName() + describe(machine, 1));
                            }
                        }
                        break;
                    }
                    case "textviews": {
                        // Every shown TextView on screen, id or not, with its class chain, place,
                        // size and text length. The caption renderer's text view may carry no id
                        // on a given build, which the views action (ids only) cannot show. The
                        // text itself never leaves the phone.
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        if (activity == null) throw new IllegalStateException("no current activity");
                        StringBuilder out = new StringBuilder();
                        for (android.view.View root : windowRoots()) {
                            walkTextViews(root, 0, out, activity.getResources());
                        }
                        String text = out.toString();
                        int pieces = 0;
                        for (int at = 0; at < text.length(); at += 3000, pieces++) {
                            Log.i(TAG, "textviews[" + pieces + "] " + text.substring(at, Math.min(text.length(), at + 3000)));
                        }
                        Log.i(TAG, "ok textviews " + text.length() + " chars in " + pieces + " pieces");
                        break;
                    }
                    case "layouts": {
                        // Every shown, on-screen view that draws a Layout of its own rather than
                        // being a TextView (TikTok's X.0A95 draws captions and descriptions this
                        // way), with its class, place, size, text size in px and the layout's
                        // lines and width. How the caption size was shown to stay off the other
                        // text; the text itself never leaves the phone.
                        StringBuilder out = new StringBuilder();
                        java.util.ArrayDeque<android.view.View> queue = new java.util.ArrayDeque<>(windowRoots());
                        while (!queue.isEmpty()) {
                            android.view.View view = queue.removeFirst();
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
                            }
                            if (view instanceof android.widget.TextView || !view.isShown()
                                    || !view.getGlobalVisibleRect(new android.graphics.Rect())) continue;
                            android.text.Layout layout = layoutOf(view);
                            if (layout == null) continue;
                            int[] at = new int[2];
                            view.getLocationOnScreen(at);
                            out.append('\n').append(view.getClass().getName()).append(" at=").append(at[0]).append(',').append(at[1])
                                    .append(" size=").append(view.getWidth()).append('x').append(view.getHeight())
                                    .append(" textPx=").append(Math.round(layout.getPaint().getTextSize()))
                                    .append(" textSp=").append(textSp(view, layout.getPaint().getTextSize()))
                                    .append(' ').append(layoutReport(layout));
                        }
                        // In pieces like the other reports: one line truncates near 4 KB and a
                        // busy screen's report is longer, which silently lost its tail.
                        String report = out.toString();
                        int pieces = 0;
                        for (int at = 0; at < report.length(); at += 3000, pieces++) {
                            Log.i(TAG, "layouts[" + pieces + "] "
                                    + report.substring(at, Math.min(report.length(), at + 3000)));
                        }
                        Log.i(TAG, "ok layouts " + report.length() + " chars in " + pieces + " pieces");
                        break;
                    }
                    case "opendetail": {
                        // Asks TikTok's detail route (snssdk1233://aweme/detail/<id>) for the video on
                        // screen, to check the detail page's pager away from the profile it would
                        // come from. On 47.0.3 the route, like a www.tiktok.com video link, played
                        // the video in the home feed rather than opening the detail page. The id
                        // stays in the phone.
                        Object aweme = currentAweme();
                        Object aid = optional(aweme, "getAid");
                        if (blank(aid)) throw new IllegalStateException("no current video");
                        android.content.Intent open = new android.content.Intent(android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse("snssdk1233://aweme/detail/" + aid));
                        open.setPackage(context.getPackageName());
                        open.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                        context.startActivity(open);
                        Log.i(TAG, "ok opendetail");
                        break;
                    }
                    case "profileviewgates": {
                        // What TikTok 47.0.3 checks before it reports a profile view
                        // (ProfilePlatformViewModel.a73 before ProfileViewerApiService.reportView),
                        // read in this process: the feature gate X.0yda.LIZ(), the under-16 flag,
                        // the viewer's "profile_view_history" privacy value (1 reports), the
                        // cooldown flag X.1IRi and the follower cap it replaces. Names are this
                        // build's; each read says what it found or why it could not.
                        StringBuilder out = new StringBuilder();
                        String[][] reads = {
                                {"featureGate", "X.169j", "LIZ"},
                        };
                        for (String[] read : reads) {
                            try {
                                out.append(' ').append(read[0]).append('=')
                                        .append(loader.loadClass(read[1]).getMethod(read[2]).invoke(null));
                            } catch (Throwable failure) {
                                out.append(' ').append(read[0]).append("=?(").append(failure.getClass().getSimpleName()).append(')');
                            }
                        }
                        try {
                            Object feature = loader.loadClass("X.05IR").getMethod("LIZIZ").invoke(null);
                            out.append(" under16=").append(feature.getClass().getMethod("LIZIZ").invoke(feature));
                        } catch (Throwable failure) {
                            out.append(" under16=?(").append(failure.getClass().getSimpleName()).append(')');
                        }
                        try {
                            Class<?> managerType = loader.loadClass("com.ss.android.ugc.aweme.framework.services.ServiceManager");
                            Object manager = managerType.getMethod("get").invoke(null);
                            Class<?> privacyType = loader.loadClass("com.ss.android.ugc.aweme.compliance.api.services.privacy.IPrivacyService");
                            Object privacy = managerType.getMethod("getService", Class.class).invoke(manager, privacyType);
                            Object settings = privacyType.getMethod("LJIIJ").invoke(privacy);
                            out.append(" privacySettings=").append(settings == null ? "null" : "present");
                            if (settings != null) {
                                for (String key : new String[]{"profile_view_history", "viewer_history", "post_view_history"}) {
                                    out.append(' ').append(key).append('=')
                                            .append(settings.getClass().getMethod("LIZ", String.class).invoke(settings, key));
                                }
                            }
                        } catch (Throwable failure) {
                            out.append(" privacy=?(").append(failure.getClass().getSimpleName()).append(": ").append(failure.getMessage()).append(')');
                        }
                        try {
                            Object lazy = loader.loadClass("X.0URB").getField("LIZ").get(null);
                            out.append(" cooldownFlag=").append(lazy.getClass().getMethod("getValue").invoke(lazy));
                        } catch (Throwable failure) {
                            out.append(" cooldownFlag=?(").append(failure.getClass().getSimpleName()).append(')');
                        }
                        try {
                            Object lazy = loader.loadClass("X.0sJ2").getField("LIZIZ").get(null);
                            Object config = lazy.getClass().getMethod("getValue").invoke(lazy);
                            Object cap = config == null ? null : config.getClass().getField("enabledMaxFollowers").get(config);
                            Object me = loader.loadClass("X.0ITD").getMethod("LIZ").invoke(null);
                            Object followers = me == null ? null : me.getClass().getField("historyMaxFollowerCount").get(me);
                            out.append(" followerCap=").append(cap == null ? "5000 (default)" : cap).append(" myHistoryMaxFollowers=").append(followers);
                        } catch (Throwable failure) {
                            out.append(" followerCap=?(").append(failure.getClass().getSimpleName()).append(')');
                        }
                        Log.i(TAG, "ok profileviewgates" + out);
                        break;
                    }
                    case "thoughtgates": {
                        // What TikTok 47.9.3 answers for the redesigned Thoughts (#186), read in
                        // this process: whether the SocialThought plugin is in (X.0D6C.LIZ), the
                        // redesign gate (X.0z1r.LIZ), its raw enable_thought_redesign_consumption
                        // value (the lazy X.0z1r.LIZIZ), and need_story_notes (X.0JJi.LIZIZ). That
                        // value comes from an AB store the Feature Gate recorder does not hook.
                        StringBuilder out = new StringBuilder();
                        String[][] reads = {
                                {"plugin", "X.0D6C", "LIZ"},
                                {"redesignGate", "X.0z1r", "LIZ"},
                                {"needStoryNotes", "X.0JJi", "LIZIZ"},
                        };
                        for (String[] read : reads) {
                            try {
                                out.append(' ').append(read[0]).append('=')
                                        .append(loader.loadClass(read[1]).getMethod(read[2]).invoke(null));
                            } catch (Throwable failure) {
                                out.append(' ').append(read[0]).append("=?(").append(failure.getClass().getSimpleName()).append(')');
                            }
                        }
                        try {
                            Field field = loader.loadClass("X.0z1r").getDeclaredField("LIZIZ");
                            field.setAccessible(true);
                            Object lazy = field.get(null);
                            out.append(" redesignValue=").append(lazy.getClass().getMethod("getValue").invoke(lazy));
                        } catch (Throwable failure) {
                            out.append(" redesignValue=?(").append(failure.getClass().getSimpleName()).append(')');
                        }
                        Log.i(TAG, "ok thoughtgates" + out);
                        break;
                    }
                    case "commenttranslategates": {
                        // Which comment translation manager TikTok 47.9.3 gives a comment row (#383).
                        // BaseCommentCell swaps the observer-based X.0Bes for X.0aio when
                        // X.1AFG.LIZ() holds: X.096C.LIZ() (its lazy flag, unless X.092r.LIZ()), or
                        // comment_auto_translation_consumer_style (the lazy X.0KGp.LIZ) equal to 3
                        // with X.07Cg.LIZIZ().
                        StringBuilder out = new StringBuilder();
                        String[][] reads = {
                                {"swapsManager", "X.0KGp", "LIZ"},
                                {"autoTranslateGate", "X.06xd", "LIZ"},
                                {"autoTranslateVeto", "X.06yD", "LIZ"},
                                {"consumerStyleGate", "X.07Cg", "LIZIZ"},
                        };
                        for (String[] read : reads) {
                            try {
                                out.append(' ').append(read[0]).append('=')
                                        .append(loader.loadClass(read[1]).getMethod(read[2]).invoke(null));
                            } catch (Throwable failure) {
                                out.append(' ').append(read[0]).append("=?(").append(failure.getClass().getSimpleName()).append(')');
                            }
                        }
                        String[][] lazies = {{"consumerStyle", "X.0KGp"}, {"autoTranslateFlag", "X.06xd"}};
                        for (String[] lazy : lazies) {
                            try {
                                Field field = loader.loadClass(lazy[1]).getDeclaredField("LIZ");
                                field.setAccessible(true);
                                Object value = field.get(null);
                                out.append(' ').append(lazy[0]).append('=').append(value.getClass().getMethod("getValue").invoke(value));
                            } catch (Throwable failure) {
                                out.append(' ').append(lazy[0]).append("=?(").append(failure.getClass().getSimpleName()).append(')');
                            }
                        }
                        Log.i(TAG, "ok commenttranslategates" + out);
                        break;
                    }
                    case "commentrows": {
                        // Every comment row laid out in TikTok 47.9.3's comment lists (#383): the
                        // class of the row's translation manager (BaseCommentCell.LLLFZ, an X.0PB9,
                        // then its X.0FAo LJI), whether the row's comment is a picture with no text,
                        // and for the observer manager X.0GuT whether the comment it listens for
                        // (LLJJIJIL) is the one the row shows (O6). Ids are shown as short hashes.
                        // The probe answers on the main thread, so the rows are read as laid out.
                        StringBuilder out = new StringBuilder();
                        int rows = 0;
                        java.util.ArrayDeque<android.view.View> queue = new java.util.ArrayDeque<>(windowRoots());
                        while (!queue.isEmpty()) {
                            android.view.View view = queue.removeFirst();
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                Method holderOf = null;
                                for (Class<?> type = view.getClass(); type != null && holderOf == null; type = type.getSuperclass()) {
                                    if (type.getName().equals("androidx.recyclerview.widget.RecyclerView")) {
                                        holderOf = type.getMethod("getChildViewHolder", android.view.View.class);
                                    }
                                }
                                for (int i = 0; i < group.getChildCount(); i++) {
                                    android.view.View child = group.getChildAt(i);
                                    queue.add(child);
                                    // A closed sheet's list can stay attached behind the feed, so only
                                    // rows on the screen are read.
                                    if (holderOf == null || !child.isShown()
                                            || !child.getGlobalVisibleRect(new android.graphics.Rect())) continue;
                                    Object cell = holderOf.invoke(view, child);
                                    Class<?> base = cell == null ? null : cell.getClass();
                                    while (base != null && !base.getName().endsWith(".BaseCommentCell")) base = base.getSuperclass();
                                    if (base == null) continue;
                                    rows++;
                                    out.append("\n  ").append(cell.getClass().getSimpleName());
                                    try {
                                        Object shown = base.getMethod("O6").invoke(cell);
                                        Object text = shown == null ? null : shown.getClass().getMethod("getText").invoke(shown);
                                        Object images = shown == null ? null : shown.getClass().getMethod("getImageList").invoke(shown);
                                        out.append(" shows=").append(shown == null ? "none" : "<id " + (String.valueOf(shown.getClass().getMethod("getCid").invoke(shown)).hashCode() & 0xffff) + ">")
                                                .append(" picture=").append((text == null || text.toString().isEmpty()) && images instanceof java.util.List && !((java.util.List<?>) images).isEmpty());
                                        Field stateField = base.getDeclaredField("LLLFZ");
                                        stateField.setAccessible(true);
                                        Object state = stateField.get(cell);
                                        if (state == null) {
                                            out.append(" state=null");
                                            continue;
                                        }
                                        // onItemViewCreated only builds the X.0GuT when X.0vFQ.LJII() is false;
                                        // otherwise it wires X.0EcN (LJIIIIZZ) and the X.0vEu translator.
                                        for (String gate : new String[] {"LJII", "LJI"}) {
                                            Method read = state.getClass().getDeclaredMethod(gate);
                                            read.setAccessible(true);
                                            out.append(' ').append(gate).append("()=").append(read.invoke(state));
                                        }
                                        for (String name : new String[] {"LJIIL", "LJIIIIZZ", "LJIIIZ"}) {
                                            Field field = state.getClass().getDeclaredField(name);
                                            field.setAccessible(true);
                                            Object value = field.get(state);
                                            out.append(' ').append(name).append('=').append(value == null ? "null" : value instanceof Boolean ? value : value.getClass().getName());
                                        }
                                        Field managerField = state.getClass().getDeclaredField("LJI");
                                        managerField.setAccessible(true);
                                        Object manager = managerField.get(state);
                                        out.append(" manager=").append(manager == null ? "null" : manager.getClass().getName());
                                        if (manager != null && manager.getClass().getName().equals("X.0GuT")) {
                                            Field heard = manager.getClass().getDeclaredField("LLJJIJIL");
                                            heard.setAccessible(true);
                                            Object comment = heard.get(manager);
                                            String heardCid = comment == null ? null : String.valueOf(comment.getClass().getMethod("getCid").invoke(comment));
                                            out.append(" hears=").append(heardCid == null ? "none" : "<id " + (heardCid.hashCode() & 0xffff) + ">");
                                            if (heardCid != null) {
                                                // Whether the manager is still among the observers of that
                                                // comment's updates (X.0vQU.LIZIZ(cid), a NextLiveData that
                                                // keys nextObserverMap by the observer it was given).
                                                Object updates = loader.loadClass("X.0vQU").getMethod("LIZIZ", String.class).invoke(null, heardCid);
                                                Field observers = null;
                                                for (Class<?> type = updates.getClass(); type != null && observers == null; type = type.getSuperclass()) {
                                                    try {
                                                        observers = type.getDeclaredField("nextObserverMap");
                                                    } catch (NoSuchFieldException ignored) {
                                                    }
                                                }
                                                observers.setAccessible(true);
                                                out.append(" listening=").append(((java.util.Map<?, ?>) observers.get(updates)).containsKey(manager));
                                            }
                                            // The writer and fade CommentBatchTranslator would stop when
                                            // this row is reused, as manager field / writer class.fade field.
                                            Method writerOf = loader.loadClass("app.morphe.extension.tiktok.translation.CommentBatchTranslator")
                                                    .getDeclaredMethod("rowWriter", Object.class);
                                            writerOf.setAccessible(true);
                                            Field[] writer = (Field[]) writerOf.invoke(null, manager);
                                            out.append(" writer=").append(writer.length == 2
                                                    ? writer[0].getName() + "/" + writer[1].getDeclaringClass().getName() + "." + writer[1].getName()
                                                    : "none");
                                        }
                                    } catch (Throwable failure) {
                                        out.append(" ?(").append(failure.getClass().getSimpleName()).append(' ').append(failure.getMessage()).append(')');
                                    }
                                }
                            }
                        }
                        Log.i(TAG, "ok commentrows " + rows + out);
                        break;
                    }
                    case "finddesc": {
                        // Shown views whose content description is exactly -e desc, with class and
                        // bounds; -e click true also performs a click on the first, the listener a
                        // tap would run. For pressing one of Hushfeed's own overlay buttons (they
                        // carry no ids) and never the one beside it.
                        String desc = required(intent, "desc");
                        boolean click = "true".equals(intent.getStringExtra("click"));
                        // -e match prefix: descriptions that start with the text, for a control
                        // whose description carries a count after its name; -e match contains: a
                        // description with the text anywhere, for one whose count comes first.
                        boolean prefix = "prefix".equals(intent.getStringExtra("match"));
                        boolean contains = "contains".equals(intent.getStringExtra("match"));
                        StringBuilder out = new StringBuilder();
                        android.view.View first = null;
                        java.util.ArrayDeque<android.view.View> queue = new java.util.ArrayDeque<>(windowRoots());
                        while (!queue.isEmpty()) {
                            android.view.View view = queue.removeFirst();
                            // A view with no description is never a match (it read as "null", which
                            // a contains match found), and neither is one entirely off the screen:
                            // the feed keeps the cells either side of the current one laid out, and
                            // the first match was the previous post's button.
                            CharSequence raw = view.getContentDescription();
                            String described = raw == null ? null : withoutFormatMarks(raw.toString());
                            if (described != null && view.isShown()
                                    && view.getGlobalVisibleRect(new android.graphics.Rect())
                                    && (contains ? described.contains(desc)
                                    : prefix ? described.startsWith(desc) : desc.equals(described))) {
                                int[] at = new int[2];
                                view.getLocationOnScreen(at);
                                out.append("\n  ").append(view.getClass().getName()).append(" at=").append(at[0]).append(',').append(at[1])
                                        .append(" size=").append(view.getWidth()).append('x').append(view.getHeight());
                                if (first == null) first = view;
                            }
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
                            }
                        }
                        String clicked = "";
                        if (click && first != null) clicked = " clicked=" + first.performClick();
                        Log.i(TAG, "ok finddesc " + (first == null ? "none" : "found") + clicked + out);
                        break;
                    }
                    case "findtext": {
                        // A shown TextView whose text is exactly -e text (a UI label such as a share
                        // sheet action's), with its bounds; -e click true performs a click on its
                        // nearest clickable ancestor, the cell a tap would hit. Only bounds are
                        // printed.
                        String wanted = required(intent, "text");
                        boolean click = "true".equals(intent.getStringExtra("click"));
                        // -e match regex: -e text is a pattern found anywhere in the text, for a
                        // label that varies (a comment's time, "3d" or "10-07").
                        java.util.regex.Pattern pattern = "regex".equals(intent.getStringExtra("match"))
                                ? java.util.regex.Pattern.compile(wanted) : null;
                        // -e hold N: a finger held N ms on the match, through its own window, for
                        // a long-press menu. The comment sheet is a dialog with a window of its
                        // own, and uiautomator can't dump it while the video plays behind it.
                        String holdExtra = intent.getStringExtra("hold");
                        long holdMs = holdExtra == null ? 0L : Long.parseLong(holdExtra);
                        // -e index N: the Nth match in tree order, for a label that repeats (a tab
                        // and the badges below it); every match's place is printed either way.
                        String indexExtra = intent.getStringExtra("index");
                        int index = indexExtra == null ? 1 : Integer.parseInt(indexExtra);
                        // A click or a hold only goes to a match on the screen: the comment list
                        // keeps rows laid out above and below what shows. Counting still takes
                        // every match, so a "none" check can't pass on a row scrolled out of view.
                        boolean pressing = click || holdMs > 0;
                        int matches = 0;
                        int pressable = 0;
                        StringBuilder places = new StringBuilder();
                        android.view.View found = null;
                        java.util.ArrayDeque<android.view.View> queue = new java.util.ArrayDeque<>(windowRoots());
                        while (!queue.isEmpty()) {
                            android.view.View view = queue.removeFirst();
                            // An empty field shows its hint ("Add comment..."), which is the label a
                            // person sees there.
                            String shownText = null;
                            if (view instanceof android.widget.TextView) {
                                android.widget.TextView textView = (android.widget.TextView) view;
                                CharSequence shown = textView.getText();
                                if ((shown == null || shown.length() == 0) && textView.getHint() != null) shown = textView.getHint();
                                shownText = withoutFormatMarks(String.valueOf(shown));
                            }
                            if (shownText != null && view.isShown()
                                    && (pattern == null ? wanted.contentEquals(shownText) : pattern.matcher(shownText).find())) {
                                matches++;
                                int[] place = new int[2];
                                view.getLocationOnScreen(place);
                                places.append(" #").append(matches).append('=').append(place[0]).append(',').append(place[1]);
                                boolean onScreen = view.getGlobalVisibleRect(new android.graphics.Rect());
                                if (!onScreen) places.append("(off screen)");
                                if (found == null && (!pressing || onScreen) && ++pressable == index) found = view;
                            }
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
                            }
                        }
                        if (found == null) {
                            Log.i(TAG, "ok findtext none (" + matches + " matches" + places + ")");
                            break;
                        }
                        // -e sibling next: the view right after the match in its parent, for an
                        // icon with no text or description beside a label (the comment sort glyph
                        // after "189 comments"). Its id is renamed every build; its place isn't.
                        String sibling = "";
                        if ("next".equals(intent.getStringExtra("sibling"))) {
                            android.view.View next = null;
                            if (found.getParent() instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) found.getParent();
                                int position = group.indexOfChild(found);
                                if (position >= 0 && position + 1 < group.getChildCount()) next = group.getChildAt(position + 1);
                            }
                            if (next == null || !next.isShown()) {
                                Log.i(TAG, "ok findtext none (no shown view after the match; " + matches + " matches" + places + ")");
                                break;
                            }
                            found = next;
                            sibling = " sibling=" + next.getClass().getSimpleName();
                        }
                        int[] at = new int[2];
                        found.getLocationOnScreen(at);
                        String clicked = "";
                        if (click) {
                            android.view.View target = found;
                            android.view.View row = null;
                            while (target != null && !target.isClickable()) {
                                row = target;
                                target = target.getParent() instanceof android.view.View ? (android.view.View) target.getParent() : null;
                            }
                            if (target instanceof android.widget.AbsListView && row != null) {
                                // A row of a ListView (the Hushfeed settings list) isn't clickable
                                // itself: the list takes the tap and calls its item listener, and
                                // performClick on the list answers false without picking a row.
                                // A Spinner is clickable too but opens its own dropdown, so it
                                // keeps performClick below. The answer leads with the result so
                                // the audit's clicked=true patterns read list rows too.
                                android.widget.AbsListView list = (android.widget.AbsListView) target;
                                int position = list.getPositionForView(row);
                                android.widget.Adapter adapter = list.getAdapter();
                                if (position == android.widget.AdapterView.INVALID_POSITION) {
                                    clicked = " clicked=false row not in its list";
                                } else if (adapter instanceof android.widget.ListAdapter
                                        && !((android.widget.ListAdapter) adapter).isEnabled(position)) {
                                    // A greyed-out row: a finger on it does nothing, while
                                    // performItemClick would still run the listener.
                                    clicked = " clicked=false item=" + position + " disabled";
                                } else {
                                    clicked = " clicked=" + list.performItemClick(row, position, list.getItemIdAtPosition(position))
                                            + " item=" + position;
                                }
                            } else {
                                clicked = target == null ? " clicked=no clickable ancestor" : " clicked=" + target.performClick();
                            }
                        }
                        if (holdMs > 0) {
                            android.view.View root = found.getRootView();
                            int[] inWindow = new int[2];
                            found.getLocationInWindow(inWindow);
                            float x = inWindow[0] + found.getWidth() / 2f;
                            float y = inWindow[1] + found.getHeight() / 2f;
                            long down = android.os.SystemClock.uptimeMillis();
                            touch(root, down, down, android.view.MotionEvent.ACTION_DOWN, x, y);
                            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> touch(root, down,
                                    android.os.SystemClock.uptimeMillis(), android.view.MotionEvent.ACTION_UP, x, y), holdMs);
                            clicked += " held=" + holdMs + "ms";
                        }
                        // -e a11yfocus true: TalkBack's focus on the match's list row (the match
                        // itself outside a list), so a walk can start one row above a setting deep
                        // in a page and step onto it with TalkBack's own next-item key. Only works
                        // while TalkBack is on; answers whether the row took it.
                        if ("true".equals(intent.getStringExtra("a11yfocus"))) {
                            android.view.View row = found;
                            while (row.getParent() instanceof android.view.View
                                    && !(row.getParent() instanceof android.widget.AbsListView)) {
                                row = (android.view.View) row.getParent();
                            }
                            if (!(row.getParent() instanceof android.widget.AbsListView)) row = found;
                            clicked += " a11yfocus=" + row.performAccessibilityAction(
                                    android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                        }
                        Log.i(TAG, "ok findtext found at=" + at[0] + "," + at[1] + " size=" + found.getWidth() + "x" + found.getHeight() + sibling + clicked
                                + " (" + matches + " matches" + places + ")");
                        break;
                    }
                    case "textwords": {
                        // How many shown TextViews carrying one id contain a phrase, compared the
                        // way the keyword lists compare (lower-cased, anywhere in the text):
                        // -e id f4t -e word the counts 47.0.3's comment bodies holding "the".
                        // Counts only; the text never leaves the phone.
                        String idName = required(intent, "id");
                        String word = required(intent, "word").toLowerCase(java.util.Locale.ROOT);
                        // -e onscreen true: only views on the screen. The feed keeps the cells
                        // above and below laid out, so a rail count matched the next video's too.
                        boolean onScreenOnly = "true".equals(intent.getStringExtra("onscreen"));
                        int[] counts = new int[2];
                        java.util.ArrayDeque<android.view.View> queue = new java.util.ArrayDeque<>(windowRoots());
                        while (!queue.isEmpty()) {
                            android.view.View view = queue.removeFirst();
                            if (view instanceof android.widget.TextView && view.isShown()
                                    && (!onScreenOnly || view.getGlobalVisibleRect(new android.graphics.Rect()))
                                    && safeResourceName(view).endsWith("/" + idName)) {
                                counts[0]++;
                                CharSequence text = ((android.widget.TextView) view).getText();
                                if (text != null && text.toString().toLowerCase(java.util.Locale.ROOT).contains(word)) counts[1]++;
                            }
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
                            }
                        }
                        Log.i(TAG, "ok textwords id=" + idName + " shown=" + counts[0] + " containing=" + counts[1]);
                        break;
                    }
                    case "doubletap": {
                        // Two taps on TikTok's own window, timed inside the double-tap window.
                        // "input tap" twice from adb spawns a process per tap and lands inside or
                        // outside TikTok's window depending on how busy the phone is, which made
                        // the same check pass and fail on different runs. Dispatching the events
                        // on the main thread pins the timing.
                        float x = Float.parseFloat(required(intent, "x"));
                        float y = Float.parseFloat(required(intent, "y"));
                        String gapText = intent.getStringExtra("gap");
                        long gap = gapText == null ? 90L : Long.parseLong(gapText);
                        // How long the second touch stays down, for #63: a finger that rests on
                        // the second tap also reaches the long press timers.
                        String holdText = intent.getStringExtra("hold");
                        long hold = holdText == null ? 30L : Long.parseLong(holdText);
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        if (activity == null) throw new IllegalStateException("no current activity");
                        android.view.View decor = activity.getWindow().getDecorView();
                        tap(decor, x, y);
                        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
                        main.postDelayed(() -> {
                            long down = android.os.SystemClock.uptimeMillis();
                            touch(decor, down, down, android.view.MotionEvent.ACTION_DOWN, x, y);
                            main.postDelayed(() -> {
                                touch(decor, down, android.os.SystemClock.uptimeMillis(),
                                        android.view.MotionEvent.ACTION_UP, x, y);
                                Log.i(TAG, "ok doubletap at " + x + "," + y + " gap=" + gap + "ms hold="
                                        + hold + "ms on " + activity.getClass().getSimpleName());
                            }, hold);
                        }, gap);
                        break;
                    }
                    case "tapwatch": {
                        // Taps on TikTok's window and when, counted from the first lift, the video
                        // went between playing and paused, for #239: TikTok holds a tap for its
                        // double-tap window before pausing, unless a double tap does nothing.
                        // -e taps 2 -e gap 150 sends two taps 150 ms apart (lift to next touch).
                        // Polls the player every 5 ms on the main thread until 1.5 s after the
                        // last lift and logs every change, e.g. flips=[paused@11ms, playing@190ms].
                        float x = Float.parseFloat(required(intent, "x"));
                        float y = Float.parseFloat(required(intent, "y"));
                        String holdText = intent.getStringExtra("hold");
                        long hold = holdText == null ? 30L : Long.parseLong(holdText);
                        String tapsText = intent.getStringExtra("taps");
                        int taps = tapsText == null ? 1 : Integer.parseInt(tapsText);
                        String gapText = intent.getStringExtra("gap");
                        long gap = gapText == null ? 150L : Long.parseLong(gapText);
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        if (activity == null) throw new IllegalStateException("no current activity");
                        android.view.View decor = activity.getWindow().getDecorView();
                        Method playing = loader.loadClass("app.morphe.extension.tiktok.wellbeing.SessionPlaybackHold")
                                .getMethod("currentPlaying");
                        Object before = playing.invoke(null);
                        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
                        long start = android.os.SystemClock.uptimeMillis();
                        long firstUp = start + hold;
                        long lastUp = start + (taps - 1) * (hold + gap) + hold;
                        for (int i = 0; i < taps; i++) {
                            long down = start + i * (hold + gap);
                            main.postAtTime(() -> touch(decor, down, android.os.SystemClock.uptimeMillis(),
                                    android.view.MotionEvent.ACTION_DOWN, x, y), down);
                            main.postAtTime(() -> touch(decor, down, android.os.SystemClock.uptimeMillis(),
                                    android.view.MotionEvent.ACTION_UP, x, y), down + hold);
                        }
                        StringBuilder flips = new StringBuilder();
                        Object[] last = {before};
                        Runnable[] poll = new Runnable[1];
                        poll[0] = () -> {
                            long now = android.os.SystemClock.uptimeMillis();
                            Object state;
                            try {
                                state = playing.invoke(null);
                            } catch (Exception e) {
                                Log.i(TAG, "failed tapwatch " + e);
                                return;
                            }
                            if (state != null && !state.equals(last[0])) {
                                if (flips.length() > 0) flips.append(", ");
                                flips.append(Boolean.TRUE.equals(state) ? "playing@" : "paused@")
                                        .append(now - firstUp).append("ms");
                                last[0] = state;
                            }
                            if (now - lastUp >= 1500L) {
                                Log.i(TAG, "ok tapwatch taps=" + taps + " gap=" + gap + "ms hold=" + hold
                                        + "ms before=" + before + " flips=[" + flips + "] after=" + state);
                            } else {
                                main.postDelayed(poll[0], 5L);
                            }
                        };
                        main.post(poll[0]);
                        break;
                    }
                    case "report": {
                        // The diagnostic export, which is the extension's own record of what it
                        // did. Logcat is not: the release extension is minified and its Log calls
                        // do not reach the buffer, so this is how a device check reads it. The
                        // log takes about 4 KB a line, so a long export goes out in pieces.
                        // Its list of registered switches is filled in when Hushfeed's settings
                        // open, where a person exports the log. A check asks from any screen, so
                        // the list is filled in here the same way first.
                        Method registered = loader.loadClass(
                                "app.morphe.extension.tiktok.settings.SettingsStatus")
                                .getDeclaredMethod("registered");
                        registered.setAccessible(true);
                        loader.loadClass("app.morphe.extension.shared.diagnostics.BuildDetails")
                                .getMethod("setRegisteredSwitches", java.util.Collection.class)
                                .invoke(null, registered.invoke(null));
                        String text = String.valueOf(loader.loadClass(
                                "app.morphe.extension.shared.settings.preference.LogBufferManager")
                                .getMethod("buildExportText").invoke(null));
                        // ASCII frames preserve trailing newlines and cannot split a UTF-8 log entry.
                        if (text.length() > 1_048_576) throw new IllegalStateException("report character bound");
                        byte[] bytes = text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                        if (bytes.length > 4_194_304) throw new IllegalStateException("report byte bound");
                        String encoded = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP);
                        StringBuilder hash = new StringBuilder();
                        for (byte value : java.security.MessageDigest.getInstance("SHA-256").digest(bytes)) {
                            hash.append(Character.forDigit((value >>> 4) & 15, 16)).append(Character.forDigit(value & 15, 16));
                        }
                        int pieces = 0;
                        for (int at = 0; at < encoded.length(); at += 3000, pieces++) {
                            Log.i(TAG, "report64[" + pieces + "] " + encoded.substring(at, Math.min(encoded.length(), at + 3000)));
                        }
                        Log.i(TAG, "ok report " + text.length() + " chars in " + pieces
                                + " pieces encoding=base64-utf8 bytes=" + bytes.length + " sha256=" + hash);
                        break;
                    }
                    case "rootsignals": {
                        // Calls TikTok's own root checks and prints what each one answers. Each
                        // extra (status, packages, paths, whichsu, sucommand) names one static
                        // method as Class.method taking nothing or a Context. Off the main thread,
                        // since the su checks start a shell and wait on it.
                        final String[] names = {"status", "packages", "paths", "whichsu", "sucommand"};
                        final String[] targets = new String[names.length];
                        for (int i = 0; i < names.length; i++) targets[i] = intent.getStringExtra(names[i]);
                        new Thread(() -> {
                            StringBuilder out = new StringBuilder();
                            for (int i = 0; i < names.length; i++) {
                                if (targets[i] == null) continue;
                                out.append(' ').append(names[i]).append('=');
                                try {
                                    int dot = targets[i].lastIndexOf('.');
                                    Class<?> owner = loader.loadClass(targets[i].substring(0, dot));
                                    String method = targets[i].substring(dot + 1);
                                    Object result = null;
                                    boolean called = false;
                                    for (Method candidate : owner.getDeclaredMethods()) {
                                        Class<?> returns = candidate.getReturnType();
                                        if (!candidate.getName().equals(method)
                                                || !Modifier.isStatic(candidate.getModifiers())
                                                || (returns != boolean.class && !Map.class.isAssignableFrom(returns))) {
                                            continue;
                                        }
                                        Class<?>[] types = candidate.getParameterTypes();
                                        candidate.setAccessible(true);
                                        if (types.length == 0) {
                                            result = candidate.invoke(null);
                                        } else if (types.length == 1 && types[0] == Context.class) {
                                            result = candidate.invoke(null, app);
                                        } else {
                                            continue;
                                        }
                                        called = true;
                                        break;
                                    }
                                    out.append(called ? String.valueOf(result) : "nomethod");
                                } catch (Throwable failure) {
                                    Throwable cause = failure instanceof java.lang.reflect.InvocationTargetException
                                            && failure.getCause() != null ? failure.getCause() : failure;
                                    out.append("failed:").append(cause.getClass().getSimpleName());
                                }
                            }
                            Log.i(TAG, "ok rootsignals" + out);
                        }).start();
                        break;
                    }
                    case "get": {
                        String key = required(intent, "key");
                        Log.i(TAG, "ok get " + key + "=" + valueOf(find(key)));
                        break;
                    }
                    case "set": {
                        String key = required(intent, "key");
                        String value = required(intent, "value");
                        String before = valueOf(find(key));
                        write(key, value);
                        // The same five the settings page refreshes the feed controls for. A set
                        // step writes several keys in turn, so refreshing on only the first one
                        // left the others' buttons up until the next creator.
                        if (OVERLAY_KEYS.contains(key)) {
                            loader.loadClass("app.morphe.extension.tiktok.blockauthor.BlockAuthorOverlay")
                                    .getMethod("refresh").invoke(null);
                        }
                        Log.i(TAG, "ok set " + key + " " + before + " -> " + valueOf(find(key)));
                        break;
                    }
                    case "secure-popup": {
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        Log.i(TAG, "ok secure-popup "
                                + SecurePopupProbe.show(loader, activity));
                        break;
                    }
                    case "secure-popup-close":
                        Log.i(TAG, "ok secure-popup-close " + SecurePopupProbe.close());
                        break;
                    case "seam": {
                        // A public static int or boolean test seam on one of Hushfeed's own
                        // classes, for a device check that needs a state the phone will not
                        // produce on demand. Nothing outside the extension is reachable.
                        String className = required(intent, "class");
                        if (!className.startsWith("app.morphe.extension.")) {
                            throw new IllegalArgumentException("seam reaches app.morphe.extension classes only");
                        }
                        String fieldName = required(intent, "field");
                        String value = required(intent, "value");
                        Field field = loader.loadClass(className).getField(fieldName);
                        if (!Modifier.isStatic(field.getModifiers())) {
                            throw new IllegalArgumentException(fieldName + " is not static");
                        }
                        Object before = field.get(null);
                        if (field.getType() == int.class) {
                            field.setInt(null, Integer.parseInt(value));
                        } else if (field.getType() == boolean.class) {
                            field.setBoolean(null, Boolean.parseBoolean(value));
                        } else {
                            throw new IllegalArgumentException(fieldName + " is a " + field.getType().getName());
                        }
                        Log.i(TAG, "ok seam " + className + "." + fieldName + " " + before + " -> " + field.get(null));
                        break;
                    }
                    case "labrule": {
                        // A Feature Gate Lab override, written the way the Lab's own detail page
                        // writes it, with the Lab switched on. Lets a device check force a gate
                        // without driving the Lab's screens: issue #4 was traced to two favourites
                        // gates, and this is how the S22 reproduces them.
                        Class<?> store = loader.loadClass(
                                "app.morphe.extension.tiktok.featuregatelab.FeatureGateLabStore");
                        String manager = required(intent, "manager");
                        String key = required(intent, "key");
                        String type = required(intent, "type");
                        String value = required(intent, "value");
                        boolean enabled = !"false".equals(intent.getStringExtra("enabled"));
                        Object saved = store.getMethod("saveRule", String.class, String.class,
                                String.class, String.class, boolean.class)
                                .invoke(null, manager, key, type, value, enabled);
                        store.getMethod("setMasterEnabled", boolean.class).invoke(null, true);
                        Log.i(TAG, "ok labrule " + manager + " " + key + " " + type + "=" + value
                                + " enabled=" + enabled + " saved=" + saved + " master=on");
                        break;
                    }
                    case "labclear": {
                        Class<?> store = loader.loadClass(
                                "app.morphe.extension.tiktok.featuregatelab.FeatureGateLabStore");
                        store.getMethod("resetAllLabData").invoke(null);
                        Log.i(TAG, "ok labclear");
                        break;
                    }
                    case "labexport": {
                        // The Lab's rules, master switch and warning answer, kept in TikTok's
                        // files before a check writes labrule overrides, so labrestore can put
                        // the phone's own Lab back exactly. An older copy is never overwritten:
                        // a second export would keep the check's rules as the "original".
                        java.io.File copy = new java.io.File(context.getFilesDir(), LAB_COPY);
                        if (copy.exists()) {
                            Log.i(TAG, "ok labexport kept the copy already there (" + copy.length() + " bytes)");
                            break;
                        }
                        Class<?> store = loader.loadClass(
                                "app.morphe.extension.tiktok.featuregatelab.FeatureGateLabStore");
                        org.json.JSONObject settings = (org.json.JSONObject) store.getMethod("exportSettings").invoke(null);
                        try (java.io.FileOutputStream out = new java.io.FileOutputStream(copy)) {
                            out.write(settings.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        }
                        Log.i(TAG, "ok labexport rules=" + settings.getJSONArray("rules").length()
                                + " master=" + settings.getBoolean("master"));
                        break;
                    }
                    case "labrestore": {
                        java.io.File copy = new java.io.File(context.getFilesDir(), LAB_COPY);
                        if (!copy.exists()) throw new IllegalStateException("no labexport copy to put back");
                        Class<?> store = loader.loadClass(
                                "app.morphe.extension.tiktok.featuregatelab.FeatureGateLabStore");
                        byte[] bytes = java.nio.file.Files.readAllBytes(copy.toPath());
                        org.json.JSONObject settings = new org.json.JSONObject(
                                new String(bytes, java.nio.charset.StandardCharsets.UTF_8));
                        Object rules = store.getMethod("parseSettings", org.json.JSONObject.class).invoke(null, settings);
                        store.getMethod("replaceSettings", List.class, boolean.class, boolean.class, boolean.class)
                                .invoke(null, rules, settings.getBoolean("master"), settings.getBoolean("acknowledged"), true);
                        boolean same = (Boolean) store.getMethod("settingsMatch", org.json.JSONObject.class)
                                .invoke(null, settings);
                        if (!same) throw new IllegalStateException("the Lab doesn't match the copy after putting it back");
                        if (!copy.delete()) throw new IllegalStateException("couldn't remove the labexport copy");
                        Log.i(TAG, "ok labrestore rules=" + ((List<?>) rules).size() + " master="
                                + settings.getBoolean("master") + " same=true");
                        break;
                    }
                    case "views": {
                        // The current activity's view tree, one line per view that carries an
                        // id, with its resource name, visibility, place, size and scale. With
                        // -e find <name> only the views carrying that id name are printed, each
                        // with the chain of id names above it. uiautomator cannot dump TikTok's
                        // feed, and this is how a hider's target ids are checked against what is
                        // really on screen. The log takes about 4 KB a line, so it goes out in
                        // pieces the way the report does.
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        if (activity == null) throw new IllegalStateException("no current activity");
                        String find = intent.getStringExtra("find");
                        StringBuilder out = new StringBuilder();
                        walkViews(activity.getWindow().getDecorView(), 0, find, out, activity.getResources());
                        String text = out.toString();
                        int pieces = 0;
                        for (int at = 0; at < text.length(); at += 3000, pieces++) {
                            Log.i(TAG, "views[" + pieces + "] " + text.substring(at, Math.min(text.length(), at + 3000)));
                        }
                        Log.i(TAG, "ok views " + text.length() + " chars in " + pieces + " pieces");
                        break;
                    }
                    case "fillframes": {
                        // Every frame for a while (-e ms, 6000 by default), each feed cell's
                        // player on screen, the video surfaces in it and the cover still beside
                        // it: where each one's picture spans in the window, its height, scale,
                        // pivot and translation, and whether it shows. A line goes out only for a
                        // frame where one of them changed, so a swipe made while this runs shows
                        // the frame a picture jumps in (#390).
                        final android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        if (activity == null) throw new IllegalStateException("no current activity");
                        String asked = intent.getStringExtra("ms");
                        final long started = android.os.SystemClock.uptimeMillis();
                        final long until = started + (asked == null ? 6000L : Long.parseLong(asked));
                        final int playerId = activity.getResources().getIdentifier("player_view", "id", activity.getPackageName());
                        final int coverId = activity.getResources().getIdentifier("cover", "id", activity.getPackageName());
                        if (playerId == 0) throw new IllegalStateException("no player_view id");
                        final android.view.View decor = activity.getWindow().getDecorView();
                        final String[] last = {""};
                        final int[] lines = {0};
                        decor.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                            @Override
                            public boolean onPreDraw() {
                                long now = android.os.SystemClock.uptimeMillis();
                                if (now > until || lines[0] >= 800) {
                                    if (decor.getViewTreeObserver().isAlive()) {
                                        decor.getViewTreeObserver().removeOnPreDrawListener(this);
                                    }
                                    Log.i(TAG, "ok fillframes done, " + lines[0] + " lines");
                                    return true;
                                }
                                StringBuilder frame = new StringBuilder();
                                describePlayers(decor, decor.getHeight(), playerId, coverId, frame);
                                String text = frame.toString();
                                if (!text.equals(last[0])) {
                                    last[0] = text;
                                    lines[0]++;
                                    Log.i(TAG, "fill +" + (now - started) + "ms" + text);
                                }
                                return true;
                            }
                        });
                        decor.invalidate();
                        Log.i(TAG, "ok fillframes watching");
                        break;
                    }
                    case "strings": {
                        // TikTok's own UI strings by resource id, resolved the way TikTok resolves
                        // them. Most of 47.0.3's strings are not in the APK's resource table (its
                        // string type holds 964 entries); TikTok serves them at run time, so the
                        // phone is the only place to read what a given id says. UI text only.
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        if (activity == null) throw new IllegalStateException("no current activity");
                        StringBuilder out = new StringBuilder();
                        for (String id : required(intent, "ids").split(",")) {
                            int value = Integer.decode(id.trim());
                            String text;
                            try {
                                text = activity.getString(value);
                            } catch (RuntimeException missing) {
                                text = "<" + missing.getClass().getSimpleName() + ">";
                            }
                            out.append('\n').append(id.trim()).append('=').append(text);
                        }
                        Log.i(TAG, "ok strings" + out);
                        break;
                    }
                    case "backgrounds": {
                        // Every shown view under a screen point, outermost first, with its id name
                        // and what its background paints: -e x 540 -e y 1600. A theme patch that
                        // changes nothing on a surface needs to know which view draws that surface
                        // and from what, and a screenshot only gives the colour.
                        int x = Integer.parseInt(required(intent, "x"));
                        int y = Integer.parseInt(required(intent, "y"));
                        StringBuilder out = new StringBuilder();
                        for (android.view.View root : windowRoots()) {
                            describeBackgroundsAt(root, x, y, 0, out, root.getResources());
                        }
                        String text = out.toString();
                        int pieces = 0;
                        for (int at = 0; at < text.length(); at += 3000, pieces++) {
                            Log.i(TAG, "backgrounds[" + pieces + "] " + text.substring(at, Math.min(text.length(), at + 3000)));
                        }
                        Log.i(TAG, "ok backgrounds " + text.length() + " chars in " + pieces + " pieces");
                        break;
                    }
                    case "hasids": {
                        // Whether views with the named ids are in the current windows and shown:
                        // -e names f7u,fo,d4. Each name is looked up in TikTok's own package and
                        // in the search module's (visual search lives there), and each id found
                        // is reported as views/shown. One walk for all of them, so a scan over
                        // hundreds of videos costs one round trip a video.
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        if (activity == null) throw new IllegalStateException("no current activity");
                        android.content.res.Resources resources = activity.getResources();
                        String app = activity.getPackageName();
                        java.util.LinkedHashMap<Integer, String> wanted = new java.util.LinkedHashMap<>();
                        List<String> unknown = new ArrayList<>();
                        for (String name : required(intent, "names").split(",")) {
                            boolean known = false;
                            for (String pkg : new String[]{app, app + ".df_search_biz"}) {
                                int id = resources.getIdentifier(name.trim(), "id", pkg);
                                if (id != 0) wanted.put(id, name.trim() + (pkg.equals(app) ? "" : "@search"));
                                known |= id != 0;
                            }
                            // A name this build lacks must not read the same as one that is not on screen.
                            if (!known) unknown.add(name.trim());
                        }
                        java.util.Map<Integer, int[]> counts = new java.util.HashMap<>();
                        java.util.ArrayDeque<android.view.View> pending = new java.util.ArrayDeque<>(windowRoots());
                        while (!pending.isEmpty()) {
                            android.view.View view = pending.removeFirst();
                            if (wanted.containsKey(view.getId())) {
                                int[] count = counts.computeIfAbsent(view.getId(), key -> new int[2]);
                                count[0]++;
                                if (view.isShown() && view.getWidth() > 0 && view.getHeight() > 0) count[1]++;
                            }
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                for (int i = 0; i < group.getChildCount(); i++) pending.add(group.getChildAt(i));
                            }
                        }
                        StringBuilder out = new StringBuilder();
                        for (java.util.Map.Entry<Integer, String> entry : wanted.entrySet()) {
                            int[] count = counts.getOrDefault(entry.getKey(), new int[2]);
                            out.append(' ').append(entry.getValue()).append('=').append(count[0]).append('/').append(count[1]);
                        }
                        for (String name : unknown) out.append(' ').append(name).append("=missing");
                        Log.i(TAG, "ok hasids" + out);
                        break;
                    }
                    case "surprisestruct": {
                        // Builds TikTok's CommentSurpriseStruct around a CommentSurprise, the way
                        // TikTok wraps a surprise its server sent with a comment, and says what the
                        // struct kept. Every popup ad path reads the surprise from here. The surprise
                        // carries -e keyword (default "probe") and -e type (default 3): with Hide
                        // comment popup ads on, one a keyword set off is dropped, and type 1, TikTok's
                        // own first-comment celebration, is kept. Building one marks the popup ads
                        // hook as reached in Hook status, so read a diagnostic export before this.
                        Class<?> surpriseType = loader.loadClass("com.ss.android.ugc.aweme.comment.model.CommentSurprise");
                        Class<?> commentType = loader.loadClass("com.ss.android.ugc.aweme.comment.model.Comment");
                        Class<?> structType = loader.loadClass("com.ss.android.ugc.aweme.comment.model.CommentSurpriseStruct");
                        Object surprise = surpriseType.getConstructor().newInstance();
                        String keyword = intent.getStringExtra("keyword");
                        String kind = intent.getStringExtra("type");
                        Field keywordField = surpriseType.getDeclaredField("keyword");
                        keywordField.setAccessible(true);
                        keywordField.set(surprise, keyword == null ? "probe" : keyword);
                        Field typeField = surpriseType.getDeclaredField("surpriseType");
                        typeField.setAccessible(true);
                        typeField.set(surprise, Integer.valueOf(kind == null ? "3" : kind));
                        Object struct = structType.getConstructor(commentType, surpriseType, boolean.class)
                                .newInstance(null, surprise, false);
                        Object kept = structType.getField("commentSurprise").get(struct);
                        Log.i(TAG, "ok surprisestruct kept=" + (kept == surprise) + " dropped=" + (kept == null));
                        break;
                    }
                    case "pagerwatch": {
                        // Watches TikTok's main pager (the one a left swipe slides to the creator's
                        // profile: its class chain alone declares setPagingMainValve). Adds a page
                        // change listener through the pager's own add method, never the setter that
                        // would replace TikTok's, and logs each scroll state change and page
                        // selection with the stack that caused it, so the path that moves the pager
                        // can be read off a real swipe.
                        android.view.View pager = null;
                        java.util.ArrayDeque<android.view.View> queue = new java.util.ArrayDeque<>(windowRoots());
                        while (!queue.isEmpty() && pager == null) {
                            android.view.View view = queue.removeFirst();
                            for (Class<?> c = view.getClass(); c != null && pager == null; c = c.getSuperclass()) {
                                for (Method m : c.getDeclaredMethods()) {
                                    if (m.getName().equals("setPagingMainValve")) { pager = view; break; }
                                }
                            }
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
                            }
                        }
                        if (pager == null) throw new IllegalStateException("no main pager on screen");
                        // The listener type is setOnPageChangeListener's parameter; the list the pager
                        // tells every added listener from is its one CopyOnWriteArrayList field. Adding
                        // to that list leaves TikTok's own listeners where they are.
                        Class<?> listenerType = null;
                        Field listeners = null;
                        for (Class<?> c = pager.getClass(); c != null; c = c.getSuperclass()) {
                            for (Method m : c.getDeclaredMethods()) {
                                if (listenerType == null && m.getName().equals("setOnPageChangeListener")
                                        && m.getParameterTypes().length == 1) {
                                    listenerType = m.getParameterTypes()[0];
                                }
                            }
                            for (Field f : c.getDeclaredFields()) {
                                if (listeners == null && f.getType() == java.util.concurrent.CopyOnWriteArrayList.class) {
                                    listeners = f;
                                }
                            }
                        }
                        if (listenerType == null || listeners == null) {
                            throw new IllegalStateException("no listener type or list: " + listenerType + ", " + listeners);
                        }
                        final android.view.View watched = pager;
                        Object proxy = java.lang.reflect.Proxy.newProxyInstance(listenerType.getClassLoader(),
                                new Class<?>[]{listenerType}, (self, method, args) -> {
                                    if (method.getDeclaringClass() == Object.class) {
                                        return method.getName().equals("equals") ? self == args[0]
                                                : method.getName().equals("hashCode") ? System.identityHashCode(self)
                                                : "pagerwatch";
                                    }
                                    if (args != null && args.length == 1 && args[0] instanceof Integer) {
                                        StringBuilder stack = new StringBuilder();
                                        StackTraceElement[] frames = Thread.currentThread().getStackTrace();
                                        for (int i = 3; i < Math.min(frames.length, 40); i++) {
                                            stack.append("\n    ").append(frames[i].getClassName()).append('.')
                                                    .append(frames[i].getMethodName());
                                        }
                                        Log.i(TAG, "pagerwatch " + method.getName() + "(" + args[0] + ") on "
                                                + watched.getClass().getName() + stack);
                                    }
                                    return null;
                                });
                        listeners.setAccessible(true);
                        @SuppressWarnings("unchecked")
                        java.util.concurrent.CopyOnWriteArrayList<Object> list =
                                (java.util.concurrent.CopyOnWriteArrayList<Object>) listeners.get(pager);
                        if (list == null) {
                            list = new java.util.concurrent.CopyOnWriteArrayList<>();
                            listeners.set(pager, list);
                        }
                        list.add(proxy);
                        Log.i(TAG, "ok pagerwatch on " + pager.getClass().getName() + " via " + listeners.getName()
                                + " (" + list.size() + " listeners) for " + listenerType.getName());
                        break;
                    }
                    case "pagertouch": {
                        // Every touch TikTok's main pager dispatches, and every intercept check it
                        // makes past touch slop, as its own listeners see them: adds a logging
                        // listener to the list its getOnInterceptTouchEventListeners returns (the
                        // pager calls that list's dispatchTouchEvent on each event and G2 on each
                        // intercept check). One line an event: method, action, x, y.
                        android.view.View pager = null;
                        java.util.ArrayDeque<android.view.View> queue = new java.util.ArrayDeque<>(windowRoots());
                        while (!queue.isEmpty() && pager == null) {
                            android.view.View view = queue.removeFirst();
                            for (Class<?> c = view.getClass(); c != null && pager == null; c = c.getSuperclass()) {
                                for (Method m : c.getDeclaredMethods()) {
                                    if (m.getName().equals("getOnInterceptTouchEventListeners")) { pager = view; break; }
                                }
                            }
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
                            }
                        }
                        if (pager == null) throw new IllegalStateException("no main pager on screen");
                        Method getter = null;
                        for (Class<?> c = pager.getClass(); c != null && getter == null; c = c.getSuperclass()) {
                            for (Method m : c.getDeclaredMethods()) {
                                if (m.getName().equals("getOnInterceptTouchEventListeners")) getter = m;
                            }
                        }
                        getter.setAccessible(true);
                        @SuppressWarnings("unchecked")
                        java.util.List<Object> touchListeners = (java.util.List<Object>) getter.invoke(pager);
                        Class<?> touchType = null;
                        for (Object existing : touchListeners) {
                            for (Class<?> i : existing.getClass().getInterfaces()) {
                                for (Method m : i.getDeclaredMethods()) {
                                    if (m.getName().equals("dispatchTouchEvent")) touchType = i;
                                }
                            }
                        }
                        if (touchType == null) throw new IllegalStateException("no listener interface among " + touchListeners.size());
                        Object touchProxy = java.lang.reflect.Proxy.newProxyInstance(touchType.getClassLoader(),
                                new Class<?>[]{touchType}, (self, method, args) -> {
                                    if (method.getDeclaringClass() == Object.class) {
                                        return method.getName().equals("equals") ? self == args[0]
                                                : method.getName().equals("hashCode") ? System.identityHashCode(self)
                                                : "pagertouch";
                                    }
                                    if (args != null && args.length > 0 && args[0] instanceof android.view.MotionEvent) {
                                        android.view.MotionEvent e = (android.view.MotionEvent) args[0];
                                        Log.i(TAG, "pagertouch " + method.getName() + " action=" + e.getActionMasked()
                                                + " x=" + (int) e.getX() + " y=" + (int) e.getY());
                                    }
                                    return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
                                });
                        touchListeners.add(touchProxy);
                        Log.i(TAG, "ok pagertouch on " + pager.getClass().getName() + " for " + touchType.getName()
                                + " (" + touchListeners.size() + " listeners)");
                        break;
                    }
                    case "pagerstate": {
                        // TikTok's main pager: its current item, its adapter's page count, and each
                        // page laid out in it (left edge, width, class) with whether it holds the
                        // vertical feed pager, so which index is the feed can be read, not assumed.
                        // The shown one: a video opened from a profile, search or a link sits in a
                        // second pager of the same base on the detail page, over the home one.
                        android.view.View pager = null;
                        java.util.ArrayDeque<android.view.View> queue = new java.util.ArrayDeque<>(windowRoots());
                        while (!queue.isEmpty() && pager == null) {
                            android.view.View view = queue.removeFirst();
                            for (Class<?> c = view.getClass(); c != null && pager == null && view.isShown(); c = c.getSuperclass()) {
                                for (Method m : c.getDeclaredMethods()) {
                                    if (m.getName().equals("setPagingMainValve")) { pager = view; break; }
                                }
                            }
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
                            }
                        }
                        if (pager == null) throw new IllegalStateException("no main pager on screen");
                        Object current = pager.getClass().getMethod("getCurrentItem").invoke(pager);
                        Object adapter = pager.getClass().getMethod("getAdapter").invoke(pager);
                        Object count = adapter == null ? null : adapter.getClass().getMethod("getCount").invoke(adapter);
                        StringBuilder out = new StringBuilder(" current=").append(current)
                                .append(" count=").append(count)
                                .append(" adapter=").append(adapter == null ? null : adapter.getClass().getName())
                                .append(" width=").append(pager.getWidth()).append(" scrollX=").append(pager.getScrollX());
                        // Every boolean the pager's own classes declare (its paging valve and the
                        // flags its page-enabled check reads among them), class by class.
                        for (Class<?> c = pager.getClass(); c != null && c != android.view.ViewGroup.class; c = c.getSuperclass()) {
                            StringBuilder flags = new StringBuilder();
                            for (Field field : c.getDeclaredFields()) {
                                if (field.getType() != boolean.class || java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                                field.setAccessible(true);
                                flags.append(' ').append(field.getName()).append('=').append(field.getBoolean(pager));
                            }
                            if (flags.length() > 0) out.append("\n  flags ").append(c.getName()).append(':').append(flags);
                        }
                        android.view.ViewGroup group = (android.view.ViewGroup) pager;
                        for (int i = 0; i < group.getChildCount(); i++) {
                            android.view.View child = group.getChildAt(i);
                            boolean feed = false;
                            java.util.ArrayDeque<android.view.View> inside = new java.util.ArrayDeque<>();
                            inside.add(child);
                            while (!inside.isEmpty() && !feed) {
                                android.view.View v = inside.removeFirst();
                                feed = v.getClass().getName().endsWith("VerticalViewPager");
                                if (v instanceof android.view.ViewGroup) {
                                    android.view.ViewGroup g = (android.view.ViewGroup) v;
                                    for (int j = 0; j < g.getChildCount(); j++) inside.add(g.getChildAt(j));
                                }
                            }
                            out.append("\n  child ").append(i).append(' ').append(child.getClass().getName())
                                    .append(" left=").append(child.getLeft()).append(" width=").append(child.getWidth())
                                    .append(feed ? " holds the vertical feed" : "");
                        }
                        Log.i(TAG, "ok pagerstate" + out);
                        break;
                    }
                    case "toppager-show": {
                        // Tells each For You page with a list panel that it's shown, the way Hox
                        // does when a page registers under its shown container's current node:
                        // onNodeShow with the container's tag set. Logs the list panel's hint
                        // before and after, to see whether a page Hox never showed starts its
                        // players once shown (issue #322).
                        listPanelFragments.clear();
                        topPagerReport(false);
                        Class<?> hox = loader.loadClass("com.bytedance.hox.Hox");
                        Method hoxOf = null;
                        for (Method method : hox.getDeclaredMethods()) {
                            if (method.getName().equals("e53") && method.getParameterTypes().length == 1
                                    && java.lang.reflect.Modifier.isStatic(method.getModifiers())) hoxOf = method;
                        }
                        Method parentOf = hox.getDeclaredMethod("l53", String.class);
                        parentOf.setAccessible(true);
                        hoxOf.setAccessible(true);
                        int shownCount = 0;
                        for (Object fragment : listPanelFragments) {
                            if (!fragment.getClass().getName().equals("com.ss.android.ugc.aweme.feed.ui.FeedRecommendFragment")) continue;
                            String before = listPanelHints(fragment);
                            Object tree = hoxOf.invoke(null, callNoArg(fragment, "getActivity"));
                            Object parent = parentOf.invoke(tree, "For You");
                            android.os.Bundle bundle = new android.os.Bundle();
                            bundle.putBoolean(String.valueOf(parent), true);
                            fragment.getClass().getMethod("onNodeShow", android.os.Bundle.class).invoke(fragment, bundle);
                            Log.i(TAG, "toppager-show " + ref(fragment) + " under " + parent + " before" + before
                                    + " after" + listPanelHints(fragment));
                            shownCount++;
                        }
                        Log.i(TAG, "ok toppager-show " + shownCount);
                        break;
                    }
                    case "toppager-switch": {
                        // Asks Hox to switch to For You the way the home pager does on a page
                        // change (HomeViewPagerAssem.l30): toPage and fromStart MainFragment. Hox
                        // returns early when its current leaf already has that tag (issue #322).
                        listPanelFragments.clear();
                        topPagerReport(false);
                        Class<?> hox = loader.loadClass("com.bytedance.hox.Hox");
                        Method hoxOf = null;
                        for (Method method : hox.getDeclaredMethods()) {
                            if (method.getName().equals("e53") && method.getParameterTypes().length == 1
                                    && java.lang.reflect.Modifier.isStatic(method.getModifiers())) hoxOf = method;
                        }
                        hoxOf.setAccessible(true);
                        Method switchTo = hox.getDeclaredMethod("y53", android.os.Bundle.class, String.class, boolean.class);
                        switchTo.setAccessible(true);
                        int switched = 0;
                        for (Object fragment : listPanelFragments) {
                            if (!fragment.getClass().getName().equals("com.ss.android.ugc.aweme.feed.ui.FeedRecommendFragment")) continue;
                            String before = listPanelHints(fragment);
                            Object tree = hoxOf.invoke(null, callNoArg(fragment, "getActivity"));
                            String leafBefore = hoxLeaf(tree);
                            android.os.Bundle bundle = new android.os.Bundle();
                            bundle.putString("toPage", "For You");
                            bundle.putString("fromStart", "MainFragment");
                            switchTo.invoke(tree, bundle, "For You", false);
                            Log.i(TAG, "toppager-switch " + ref(fragment) + " leaf " + leafBefore + " -> " + hoxLeaf(tree)
                                    + " before" + before + " after" + listPanelHints(fragment));
                            switched++;
                        }
                        Log.i(TAG, "ok toppager-switch " + switched);
                        break;
                    }
                    case "toppager": {
                        // TikTok's top tab pager, for the feed that starts no video after the top
                        // tab refill (issue #322): the pager's current item, laid-out items and
                        // pages, its adapter's page models by tag, the fragment classes it counts
                        // as its own, and each fragment its manager holds with that fragment's
                        // view and own fields. -e watch <seconds>, sent right after am instrument
                        // and before TikTok's activity starts, logs that state each time it
                        // changes, so a page torn down and built again at a cold start shows.
                        // Without it, one report that also asks the adapter's position answers
                        // and Hox's page class for each tag. Tags, types and class names only.
                        String watch = intent.getStringExtra("watch");
                        if (watch == null) {
                            java.util.List<String> lines = topPagerReport(true);
                            for (String line : lines) logLong("toppager ", line);
                            Log.i(TAG, "ok toppager " + lines.size());
                        } else {
                            watchTopPager(Long.parseLong(watch) * 1000L);
                            Log.i(TAG, "ok toppager watching " + watch + " s");
                        }
                        break;
                    }
                    case "captionstate": {
                        // The caption strip (dln) and its text (dlu) in one read. A caption line is
                        // on screen only while it is spoken, and separate reads kept landing after
                        // it had gone. For each shown view with either id: place, size and
                        // background, and for the text its size in pixels and its line count.
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        if (activity == null) throw new IllegalStateException("no current activity");
                        android.content.res.Resources resources = activity.getResources();
                        // 47.9.3 names them dt6 and dtc (47.7.2 dng and dnn, 47.6.3 dn7 and dnd, 47.5.3 dln and dlu): -e strip dng -e text dnn.
                        String stripName = intent.getStringExtra("strip");
                        String textName = intent.getStringExtra("text");
                        if (stripName == null) stripName = "dt6";
                        if (textName == null) textName = "dtc";
                        int strip = resources.getIdentifier(stripName, "id", activity.getPackageName());
                        int text = resources.getIdentifier(textName, "id", activity.getPackageName());
                        StringBuilder out = new StringBuilder();
                        java.util.ArrayDeque<android.view.View> pending = new java.util.ArrayDeque<>(windowRoots());
                        while (!pending.isEmpty()) {
                            android.view.View view = pending.removeFirst();
                            int id = view.getId();
                            if (id != 0 && (id == strip || id == text) && view.isShown()) {
                                int[] where = new int[2];
                                view.getLocationOnScreen(where);
                                out.append(' ').append(id == strip ? "strip" : "text")
                                        .append("[at=").append(where[0]).append(',').append(where[1])
                                        .append(" size=").append(view.getWidth()).append('x').append(view.getHeight())
                                        .append(" bg=").append(describeDrawable(view.getBackground(), 0));
                                if (view instanceof android.widget.TextView) {
                                    android.widget.TextView label = (android.widget.TextView) view;
                                    out.append(" textPx=").append(label.getTextSize())
                                            .append(" textSp=").append(textSp(label, label.getTextSize()))
                                            .append(" lines=").append(label.getLineCount());
                                    if (label.getLayout() != null) out.append(" layout:").append(layoutReport(label.getLayout()));
                                }
                                if (id == strip) {
                                    // Caption height's lift and un-clip (#206): each group above the
                                    // strip with its top, translation and whether it clips.
                                    android.view.ViewParent up = view.getParent();
                                    for (int depth = 0; depth < 5 && up instanceof android.view.ViewGroup; depth++) {
                                        android.view.ViewGroup group = (android.view.ViewGroup) up;
                                        out.append(" up").append(depth).append('=').append(group.getClass().getSimpleName())
                                                .append(':').append(idName(group, resources))
                                                .append("/top").append(group.getTop())
                                                .append("/h").append(group.getHeight())
                                                .append("/ty").append(group.getTranslationY())
                                                .append("/tz").append(group.getTranslationZ())
                                                .append("/clip").append(group.getClipChildren() ? 1 : 0)
                                                .append("/pad").append(group.getClipToPadding() ? group.getPaddingTop() : -1);
                                        up = group.getParent();
                                    }
                                }
                                if (id == strip && view instanceof android.view.ViewGroup) {
                                    // On 47.0.3 the text view stays gone and a sibling draws the
                                    // caption's layout, so the children say what is really shown.
                                    android.view.ViewGroup group = (android.view.ViewGroup) view;
                                    for (int i = 0; i < group.getChildCount(); i++) {
                                        android.view.View child = group.getChildAt(i);
                                        out.append(" child=").append(child.getClass().getName())
                                                .append('/').append(idName(child, resources))
                                                .append("/vis").append(child.getVisibility())
                                                .append('/').append(child.getWidth()).append('x').append(child.getHeight());
                                        android.text.Layout drawn = layoutOf(child);
                                        if (drawn != null) out.append("/layout:").append(layoutReport(drawn));
                                    }
                                }
                                out.append(']');
                            }
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                for (int i = 0; i < group.getChildCount(); i++) pending.add(group.getChildAt(i));
                            }
                        }
                        // Hushfeed's own caption line for clear display, which TikTok's strip gives
                        // way to: shown or not, its size and how long its text is, never the text.
                        // Then what the line waits on: cleared, a cue (its length), the cue's video
                        // being the current one, and TikTok's caption view still in the window.
                        try {
                            Class<?> tools = loader.loadClass("app.morphe.extension.tiktok.captions.CaptionTools");
                            Object line = staticField(tools, "overlay") instanceof java.lang.ref.Reference
                                    ? ((java.lang.ref.Reference<?>) staticField(tools, "overlay")).get() : null;
                            if (line instanceof android.widget.TextView) {
                                android.widget.TextView label = (android.widget.TextView) line;
                                int[] where = new int[2];
                                label.getLocationOnScreen(where);
                                out.append(" overlay[shown=").append(label.isShown())
                                        .append(" vis=").append(label.getVisibility())
                                        .append(" at=").append(where[0]).append(',').append(where[1])
                                        .append(" size=").append(label.getWidth()).append('x').append(label.getHeight())
                                        .append(" chars=").append(label.getText().length())
                                        .append(" stripGap=").append(staticField(tools, "stripGap")).append(']');
                            } else {
                                out.append(" overlay=none");
                            }
                            Object source = ((java.lang.ref.Reference<?>) staticField(tools, "captionSource")).get();
                            out.append(" waits[clear=").append(staticField(tools, "clear"))
                                    .append(" cue=").append(String.valueOf(staticField(tools, "cue")).length())
                                    .append(" sameVideo=").append(java.util.Objects.equals(staticField(tools, "cueId"), staticField(tools, "currentId")))
                                    .append(" source=").append(source == null ? "none"
                                            : ((android.view.View) source).isAttachedToWindow() ? "attached" : "detached")
                                    .append(" focus=").append(activity.hasWindowFocus()).append(']');
                        } catch (ReflectiveOperationException missing) {
                            out.append(" overlay=unreadable");
                        }
                        // An id this build lacks must not read the same as no caption on screen.
                        if (strip == 0) out.append(' ').append(stripName).append("=missing");
                        if (text == 0) out.append(' ').append(textName).append("=missing");
                        Log.i(TAG, "ok captionstate" + (out.length() == 0 ? " none" : out.toString()));
                        break;
                    }
                    case "overlap": {
                        // Whether two kinds of view cross on screen: -e a <id name> -e b <id name>.
                        // Only views shown in a visible window and inside the screen count, so the
                        // cells above and below the current video and a stopped activity behind
                        // an opened one stay out. Places come from getLocationOnScreen, offsets
                        // included, which is where a hider's lift actually draws them. Rects that
                        // only touch don't cross (#145: the like count on the time).
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        if (activity == null) throw new IllegalStateException("no current activity");
                        android.content.res.Resources resources = activity.getResources();
                        String aName = intent.getStringExtra("a");
                        String bName = intent.getStringExtra("b");
                        if (aName == null || bName == null) throw new IllegalArgumentException("overlap needs -e a and -e b");
                        int aId = resources.getIdentifier(aName, "id", activity.getPackageName());
                        int bId = resources.getIdentifier(bName, "id", activity.getPackageName());
                        android.util.DisplayMetrics metrics = resources.getDisplayMetrics();
                        android.graphics.Rect screen = new android.graphics.Rect(0, 0, metrics.widthPixels, metrics.heightPixels);
                        java.util.List<android.graphics.Rect> aRects = new java.util.ArrayList<>();
                        java.util.List<android.graphics.Rect> bRects = new java.util.ArrayList<>();
                        java.util.ArrayDeque<android.view.View> pending = new java.util.ArrayDeque<>(windowRoots());
                        while (!pending.isEmpty()) {
                            android.view.View view = pending.removeFirst();
                            int id = view.getId();
                            if (id != 0 && (id == aId || id == bId) && view.isShown()
                                    && view.getWindowVisibility() == android.view.View.VISIBLE
                                    && view.getWidth() > 0 && view.getHeight() > 0) {
                                int[] where = new int[2];
                                view.getLocationOnScreen(where);
                                android.graphics.Rect rect = new android.graphics.Rect(where[0], where[1],
                                        where[0] + view.getWidth(), where[1] + view.getHeight());
                                if (android.graphics.Rect.intersects(rect, screen)) {
                                    if (id == aId) aRects.add(rect);
                                    if (id == bId) bRects.add(rect);
                                }
                            }
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                for (int i = 0; i < group.getChildCount(); i++) pending.add(group.getChildAt(i));
                            }
                        }
                        StringBuilder out = new StringBuilder();
                        int crossing = 0;
                        for (android.graphics.Rect a : aRects) {
                            for (android.graphics.Rect b : bRects) {
                                if (!android.graphics.Rect.intersects(a, b)) continue;
                                crossing++;
                                out.append(" cross[").append(aName).append(' ').append(a.toShortString())
                                        .append(" over ").append(bName).append(' ').append(b.toShortString())
                                        .append(" by ").append(Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top)).append("px]");
                            }
                        }
                        for (android.graphics.Rect a : aRects) out.append(" a").append(a.toShortString());
                        for (android.graphics.Rect b : bRects) out.append(" b").append(b.toShortString());
                        // An id this build lacks must not read the same as nothing crossing.
                        if (aId == 0) out.append(' ').append(aName).append("=missing");
                        if (bId == 0) out.append(' ').append(bName).append("=missing");
                        Log.i(TAG, "ok overlap a=" + aName + " b=" + bName + " shownA=" + aRects.size()
                                + " shownB=" + bRects.size() + " crossing=" + crossing + out);
                        break;
                    }
                    case "fill": {
                        // Where each shown feed player's picture is drawn inside it (#218): every
                        // SurfaceView or TextureView child mapped through its own matrix (scale,
                        // pivot and translation), which is the frame SurfaceFlinger gives the layer.
                        // A player with no surface is its own picture and is mapped in its parent.
                        // covers=true when every picture reaches both edges of its space.
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        if (activity == null) throw new IllegalStateException("no current activity");
                        android.content.res.Resources resources = activity.getResources();
                        int playerId = resources.getIdentifier("player_view", "id", activity.getPackageName());
                        if (playerId == 0) throw new IllegalStateException("player_view=missing");
                        android.util.DisplayMetrics metrics = resources.getDisplayMetrics();
                        android.graphics.Rect screen = new android.graphics.Rect(0, 0, metrics.widthPixels, metrics.heightPixels);
                        StringBuilder out = new StringBuilder();
                        int players = 0;
                        int pictures = 0;
                        boolean covers = true;
                        java.util.ArrayDeque<android.view.View> pending = new java.util.ArrayDeque<>(windowRoots());
                        while (!pending.isEmpty()) {
                            android.view.View view = pending.removeFirst();
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                for (int i = 0; i < group.getChildCount(); i++) pending.add(group.getChildAt(i));
                            }
                            if (view.getId() != playerId || !view.isShown() || !(view instanceof android.view.ViewGroup)
                                    || view.getWindowVisibility() != android.view.View.VISIBLE || view.getHeight() <= 0) continue;
                            int[] where = new int[2];
                            view.getLocationOnScreen(where);
                            if (!android.graphics.Rect.intersects(screen, new android.graphics.Rect(where[0], where[1],
                                    where[0] + view.getWidth(), where[1] + view.getHeight()))) continue;
                            players++;
                            android.view.ViewGroup player = (android.view.ViewGroup) view;
                            java.util.List<android.view.View> inside = new java.util.ArrayList<>();
                            for (int i = 0; i < player.getChildCount(); i++) {
                                android.view.View child = player.getChildAt(i);
                                if (child.getVisibility() == android.view.View.VISIBLE && child.getHeight() > 0
                                        && (child instanceof android.view.SurfaceView || child instanceof android.view.TextureView)) {
                                    inside.add(child);
                                }
                            }
                            boolean own = inside.isEmpty();
                            if (own) inside.add(player);
                            int space = own ? (player.getParent() instanceof android.view.View
                                    ? ((android.view.View) player.getParent()).getHeight() : player.getHeight()) : player.getHeight();
                            for (android.view.View picture : inside) {
                                android.graphics.RectF drawn = new android.graphics.RectF(0, 0, picture.getWidth(), picture.getHeight());
                                picture.getMatrix().mapRect(drawn);
                                drawn.offset(picture.getLeft(), picture.getTop());
                                boolean whole = drawn.top <= 0.5f && drawn.bottom >= space - 0.5f;
                                covers &= whole;
                                pictures++;
                                out.append(" [").append(own ? "player" : picture.getClass().getSimpleName())
                                        .append(" in=").append(space)
                                        .append(" top=").append(Math.round(drawn.top)).append(" bottom=").append(Math.round(drawn.bottom))
                                        .append(" scale=").append(picture.getScaleY())
                                        .append(" pivotY=").append(picture.getPivotY())
                                        .append(" ty=").append(picture.getTranslationY())
                                        .append(" covers=").append(whole).append(']');
                            }
                        }
                        Log.i(TAG, "ok fill players=" + players + " pictures=" + pictures
                                + " covers=" + (pictures > 0 && covers) + out);
                        break;
                    }
                    case "fitdiag": {
                        // Keep the video below the top tabs (#647): the top tab Hushfeed holds for
                        // each shown player, the tab's views up to the window with where each ends,
                        // where Hushfeed reads the strip as ending, and the room it holds back.
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        if (activity == null) throw new IllegalStateException("no current activity");
                        int playerId = activity.getResources().getIdentifier("player_view", "id", activity.getPackageName());
                        Class<?> shortcut = loader.loadClass("app.morphe.extension.tiktok.navigation.ForYouTabSettingsShortcut");
                        Class<?> fit = loader.loadClass("app.morphe.extension.tiktok.interaction.VideoFit");
                        java.lang.reflect.Method shown = shortcut.getMethod("shownTopTab", android.view.View.class);
                        java.lang.reflect.Method bottom = fit.getDeclaredMethod("tabsBottom", android.view.View.class, int.class);
                        bottom.setAccessible(true);
                        Class<?> modes = loader.loadClass("app.morphe.extension.tiktok.interaction.VideoFit$Mode");
                        Object fitMode = modes.getField("FIT").get(null);
                        java.lang.reflect.Method reserve = fit.getDeclaredMethod("topReserve", android.view.View.class, modes, int.class);
                        reserve.setAccessible(true);
                        java.lang.reflect.Field held = shortcut.getDeclaredField("lastTopTab");
                        held.setAccessible(true);
                        Object reference = held.get(null);
                        android.view.View last = reference == null ? null
                                : (android.view.View) ((java.lang.ref.WeakReference<?>) reference).get();
                        StringBuilder out = new StringBuilder(" held=").append(describeView(last));
                        if (last != null) {
                            out.append(" shown=").append(last.isShown()).append(" root=").append(last.getRootView().getHeight())
                                    .append(" chain:");
                            android.view.View step = last;
                            for (int level = 0; step != null && level < 12; level++) {
                                out.append(" <").append(describeView(step)).append('>');
                                android.view.ViewParent up = step.getParent();
                                step = up instanceof android.view.View ? (android.view.View) up : null;
                            }
                        }
                        java.util.ArrayDeque<android.view.View> pending = new java.util.ArrayDeque<>(windowRoots());
                        while (!pending.isEmpty()) {
                            android.view.View view = pending.removeFirst();
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                for (int i = 0; i < group.getChildCount(); i++) pending.add(group.getChildAt(i));
                            }
                            if (view.getId() != playerId || !view.isShown() || !(view instanceof android.view.ViewGroup)) continue;
                            android.view.ViewGroup player = (android.view.ViewGroup) view;
                            for (int i = 0; i < player.getChildCount(); i++) {
                                android.view.View picture = player.getChildAt(i);
                                if (!(picture instanceof android.view.SurfaceView || picture instanceof android.view.TextureView)) continue;
                                android.view.View tab = (android.view.View) shown.invoke(null, picture);
                                out.append(" | player ").append(describeView(player)).append(" tab=").append(describeView(tab))
                                        .append(" tabsBottom=").append(bottom.invoke(null, tab, -1))
                                        .append(" reserve=").append(reserve.invoke(null, picture, fitMode, player.getHeight()));
                            }
                        }
                        // The last decisions Fit made, the lines its diagnostic report carries.
                        java.lang.reflect.Field kept = fit.getDeclaredField("DECISIONS");
                        kept.setAccessible(true);
                        java.util.Collection<?> decisions = (java.util.Collection<?>) kept.get(null);
                        synchronized (decisions) {
                            int skip = Math.max(0, decisions.size() - 6);
                            for (Object decision : decisions) {
                                if (skip-- > 0) continue;
                                java.lang.reflect.Field line = decision.getClass().getDeclaredField("line");
                                java.lang.reflect.Field times = decision.getClass().getDeclaredField("times");
                                line.setAccessible(true);
                                times.setAccessible(true);
                                String text = String.valueOf(line.get(decision));
                                int cut = text.indexOf(". Above the video");
                                // The chain above the video only where Fit left it, which is the puzzle.
                                boolean left = text.contains("left as it was");
                                out.append(" || ").append(times.get(decision)).append("x ")
                                        .append(cut > 0 && !left ? text.substring(0, cut) : text.substring(0, Math.min(text.length(), 900)));
                            }
                        }
                        Log.i(TAG, "ok fitdiag" + out);
                        break;
                    }
                    case "playercache": {
                        // Saving with no connection (#647): the current video's file keys, the url
                        // key of each rendition, and what TikTok's media loader holds under each.
                        Object aweme = currentAweme();
                        if (aweme == null) throw new IllegalStateException("no current video");
                        Object video = aweme.getClass().getMethod("getVideo").invoke(aweme);
                        Class<?> type = loader.loadClass("com.ss.mediakit.medialoader.AVMDLDataLoader");
                        Object mdl = type.getMethod("getInstance").invoke(null);
                        java.lang.reflect.Method info = type.getMethod("getCacheInfo", String.class);
                        StringBuilder out = new StringBuilder();
                        java.util.List<Object[]> addresses = new java.util.ArrayList<>();
                        addresses.add(new Object[]{"playAddr", optional(video, "getPlayAddr")});
                        addresses.add(new Object[]{"downloadAddr", optional(video, "getDownloadAddr")});
                        addresses.add(new Object[]{"noWatermark", optional(video, "getDownloadNoWatermarkAddr")});
                        Object rates = optional(video, "getBitRate");
                        if (rates instanceof java.util.List) {
                            for (Object gear : (java.util.List<?>) rates) {
                                addresses.add(new Object[]{"gear " + optional(gear, "getGearName"), optional(gear, "getPlayAddr")});
                            }
                        }
                        for (Object[] named : addresses) {
                            Object address = named[1];
                            out.append(" | ").append(named[0]);
                            if (address == null) { out.append(" none"); continue; }
                            Object key = optional(address, "getUrlKey");
                            Object fileHash = optional(address, "getFileHash");
                            Object uri = optional(address, "getUri");
                            out.append(" key=").append(key).append(" fileHash=").append(fileHash).append(" uri=").append(uri);
                            for (Object candidate : new Object[]{key, fileHash, uri}) {
                                if (!(candidate instanceof String) || ((String) candidate).isEmpty()) continue;
                                Object answer = info.invoke(mdl, candidate);
                                if (answer == null) continue;
                                out.append(" [").append(candidate.equals(key) ? "key" : candidate.equals(fileHash) ? "fileHash" : "uri")
                                        .append(" cached=").append(answer.getClass().getField("mCacheSize").get(answer))
                                        .append(" of ").append(answer.getClass().getField("mContentLenght").get(answer))
                                        .append(" at ").append(answer.getClass().getField("mFilePath").get(answer)).append(']');
                            }
                        }
                        out.append(" | hasDashBitrate=").append(optional(video, "hasDashBitrate"));
                        Class<?> cache = loader.loadClass("app.morphe.extension.tiktok.download.PlayerCache");
                        java.lang.reflect.Method keys = cache.getDeclaredMethod("keys", Object.class);
                        keys.setAccessible(true);
                        java.lang.reflect.Method largest = cache.getDeclaredMethod("largest", java.util.List.class);
                        largest.setAccessible(true);
                        Object hushfeedKeys = keys.invoke(null, video);
                        out.append(" | hushfeed keys=").append(hushfeedKeys)
                                .append(" largest=").append(largest.invoke(null, hushfeedKeys));
                        Log.i(TAG, "ok playercache" + out);
                        break;
                    }
                    case "playercopy": {
                        // Copies one key's cached file out with the loader's own copyFile, into
                        // TikTok's external files folder where adb can pull it (#647).
                        String key = intent.getStringExtra("key");
                        if (key == null || key.isEmpty()) throw new IllegalArgumentException("key extra missing");
                        java.io.File folder = app.getExternalFilesDir(null);
                        if (folder == null) throw new IllegalStateException("no external files folder");
                        java.io.File target = new java.io.File(folder, "hf647-copy.mp4");
                        target.delete();
                        Class<?> type = loader.loadClass("com.ss.mediakit.medialoader.AVMDLDataLoader");
                        Object mdl = type.getMethod("getInstance").invoke(null);
                        Object answer = type.getMethod("copyFile", String.class, String.class).invoke(mdl, key, target.getPath());
                        Log.i(TAG, "ok playercopy answer=" + answer + " length=" + target.length() + " at " + target.getPath());
                        break;
                    }
                    case "fadestate": {
                        // The feed controls Fade the video controls and Clear display both write
                        // opacity to (#84): for each shown rail column, caption, anchor frame, search
                        // bar, music disc and like button, its own alpha and visibility, every
                        // ancestor's up to the content view, and its children's. Clear display hides
                        // the controls by opacity, so this is what says which view it took to 0.
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        if (activity == null) throw new IllegalStateException("no current activity");
                        android.content.res.Resources resources = activity.getResources();
                        java.util.Map<Integer, String> wanted = new java.util.HashMap<>();
                        // The 47.9.3 names: lkj rail column, bs2 anchor, lk8 search bar, g_2 like button.
                        for (String name : new String[]{"lkj", "desc", "bs2", "lk8", "videomusiccoverblock", "g_2"}) {
                            int id = resources.getIdentifier(name, "id", activity.getPackageName());
                            if (id != 0) wanted.put(id, name);
                        }
                        StringBuilder out = new StringBuilder();
                        try {
                            Class<?> clear = loader.loadClass("app.morphe.extension.tiktok.cleardisplay.RememberClearDisplayPatch");
                            out.append(" clearNow=").append(clear.getMethod("isClearDisplayNow").invoke(null));
                        } catch (ReflectiveOperationException missing) {
                            out.append(" clearNow=unreadable");
                        }
                        android.util.DisplayMetrics screen = resources.getDisplayMetrics();
                        java.util.ArrayDeque<android.view.View> pending = new java.util.ArrayDeque<>(windowRoots());
                        while (!pending.isEmpty()) {
                            android.view.View view = pending.removeFirst();
                            String name = wanted.get(view.getId());
                            int[] where = new int[2];
                            view.getLocationOnScreen(where);
                            if (name != null && view.isAttachedToWindow() && view.getWidth() > 0
                                    && where[0] >= 0 && where[0] < screen.widthPixels
                                    && where[1] >= 0 && where[1] < screen.heightPixels) {
                                out.append("\n").append(name).append(" at=").append(where[0]).append(',').append(where[1])
                                        .append(' ').append(opacity(view));
                                android.view.ViewParent parent = view.getParent();
                                for (int depth = 1; parent instanceof android.view.View; depth++) {
                                    android.view.View up = (android.view.View) parent;
                                    out.append("\n  up").append(depth).append(' ').append(up.getClass().getSimpleName())
                                            .append('/').append(idName(up, resources)).append(' ').append(opacity(up));
                                    if (up.getId() == android.R.id.content) break;
                                    parent = up.getParent();
                                }
                                if (view instanceof android.view.ViewGroup) {
                                    android.view.ViewGroup group = (android.view.ViewGroup) view;
                                    for (int i = 0; i < group.getChildCount(); i++) {
                                        android.view.View child = group.getChildAt(i);
                                        out.append("\n  child ").append(child.getClass().getSimpleName())
                                                .append('/').append(idName(child, resources)).append(' ').append(opacity(child));
                                    }
                                }
                            }
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                for (int i = 0; i < group.getChildCount(); i++) pending.add(group.getChildAt(i));
                            }
                        }
                        Log.i(TAG, "ok fadestate" + out);
                        break;
                    }
                    case "fadewatch": {
                        // The rail column's children, the caption frame and the music disc sampled on
                        // every frame for -e for ms (8000 by default), one line each time any of them
                        // changes, so the order TikTok's Clear display writes them in, on the way in
                        // and out, is on record (#84). Each entry is alpha/visibility.
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        if (activity == null) throw new IllegalStateException("no current activity");
                        String forText = intent.getStringExtra("for");
                        long span = forText == null ? 8000L : Long.parseLong(forText);
                        Method clearNow = loader.loadClass("app.morphe.extension.tiktok.cleardisplay.RememberClearDisplayPatch")
                                .getMethod("isClearDisplayNow");
                        android.content.res.Resources resources = activity.getResources();
                        int[] ids = new int[3];
                        String[] names = {"lkj", "bs2", "videomusiccoverblock"};
                        for (int i = 0; i < names.length; i++) {
                            ids[i] = resources.getIdentifier(names[i], "id", activity.getPackageName());
                        }
                        long start = android.os.SystemClock.uptimeMillis();
                        String[] last = {null};
                        int[] lines = {0};
                        android.view.Choreographer.FrameCallback sample = new android.view.Choreographer.FrameCallback() {
                            @Override public void doFrame(long frameNanos) {
                                long at = android.os.SystemClock.uptimeMillis() - start;
                                try {
                                    StringBuilder now = new StringBuilder("clear=").append(clearNow.invoke(null));
                                    for (int i = 0; i < ids.length; i++) {
                                        android.view.View view = onScreen(activity.getWindow().getDecorView(), ids[i], resources);
                                        now.append(' ').append(names[i]).append('=');
                                        if (view == null) {
                                            now.append("none");
                                            continue;
                                        }
                                        now.append(shortOpacity(view));
                                        if (i == 0 && view instanceof android.view.ViewGroup) {
                                            android.view.ViewGroup group = (android.view.ViewGroup) view;
                                            now.append(" [");
                                            for (int c = 0; c < group.getChildCount(); c++) {
                                                now.append(c == 0 ? "" : " ").append(shortOpacity(group.getChildAt(c)));
                                            }
                                            now.append(']');
                                        }
                                    }
                                    String state = now.toString();
                                    if (!state.equals(last[0]) && lines[0] < 300) {
                                        last[0] = state;
                                        lines[0]++;
                                        Log.i(TAG, "fadewatch +" + at + "ms " + state);
                                    }
                                } catch (Exception error) {
                                    Log.e(TAG, "failed fadewatch", error);
                                    return;
                                }
                                if (at < span) android.view.Choreographer.getInstance().postFrameCallback(this);
                                else Log.i(TAG, "ok fadewatch lines=" + lines[0]);
                            }
                        };
                        new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
                            @Override public void run() {
                                android.view.Choreographer.getInstance().postFrameCallback(sample);
                            }
                        });
                        break;
                    }
                    case "captionwatch": {
                        // The caption views sampled every 100 ms on the phone for -e for ms (15000
                        // by default) and reported once, so a short cue isn't lost between two adb
                        // round trips. Counts: cleared (the controls hidden), strip (TikTok's own
                        // caption drawn), line (Hushfeed's kept caption shown with text) and cue
                        // (Hushfeed holds a cue for the video on screen). clearedCue is the control:
                        // a line never seen while cleared means nothing without a cue to show.
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        if (activity == null) throw new IllegalStateException("no current activity");
                        String forText = intent.getStringExtra("for");
                        long span = forText == null ? 15000L : Long.parseLong(forText);
                        Class<?> tools = loader.loadClass("app.morphe.extension.tiktok.captions.CaptionTools");
                        Method clearNow = loader.loadClass("app.morphe.extension.tiktok.cleardisplay.RememberClearDisplayPatch")
                                .getMethod("isClearDisplayNow");
                        android.content.res.Resources resources = activity.getResources();
                        // 47.9.3's strip dt6 holds the laid-out text dtc (GONE) and dtd, the view that
                        // draws it, which is the one that shows a cue: -e strip and -e drawn override.
                        String stripId = intent.getStringExtra("strip");
                        String drawnId = intent.getStringExtra("drawn");
                        int strip = resources.getIdentifier(stripId == null ? "dt6" : stripId, "id", activity.getPackageName());
                        int drawn = resources.getIdentifier(drawnId == null ? "dtd" : drawnId, "id", activity.getPackageName());
                        int[] counts = new int[9];
                        // When each first showed, in ms from the start: cleared, strip, line, cue.
                        // A swipe sent right after the broadcast times the next video's first caption.
                        long[] first = {-1, -1, -1, -1};
                        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
                        long start = android.os.SystemClock.uptimeMillis();
                        main.post(new Runnable() {
                            @Override public void run() {
                                try {
                                    boolean cleared = Boolean.TRUE.equals(clearNow.invoke(null));
                                    boolean stripDrawn = captionDrawn(strip, drawn);
                                    Object held = staticField(tools, "overlay");
                                    Object line = held instanceof java.lang.ref.Reference
                                            ? ((java.lang.ref.Reference<?>) held).get() : null;
                                    boolean lineShown = line instanceof android.widget.TextView
                                            && ((android.view.View) line).isShown() && ((android.view.View) line).getHeight() > 0
                                            && ((android.widget.TextView) line).getText().length() > 0;
                                    boolean cue = String.valueOf(staticField(tools, "cue")).length() > 0
                                            && java.util.Objects.equals(staticField(tools, "cueId"), staticField(tools, "currentId"));
                                    counts[0]++;
                                    if (cleared) counts[1]++;
                                    if (stripDrawn) counts[2]++;
                                    if (lineShown) counts[3]++;
                                    if (cue) counts[4]++;
                                    if (cleared && stripDrawn) counts[5]++;
                                    if (cleared && lineShown) counts[6]++;
                                    if (cleared && cue) counts[7]++;
                                    if (!cleared && lineShown) counts[8]++;
                                    long at = android.os.SystemClock.uptimeMillis() - start;
                                    boolean[] seen = {cleared, stripDrawn, lineShown, cue};
                                    for (int i = 0; i < seen.length; i++) {
                                        if (seen[i] && first[i] < 0) first[i] = at;
                                    }
                                } catch (Exception error) {
                                    Log.e(TAG, "failed captionwatch", error);
                                    return;
                                }
                                if (android.os.SystemClock.uptimeMillis() - start < span) {
                                    main.postDelayed(this, 100);
                                    return;
                                }
                                Log.i(TAG, "ok captionwatch samples=" + counts[0] + " cleared=" + counts[1]
                                        + " strip=" + counts[2] + " line=" + counts[3] + " cue=" + counts[4]
                                        + " clearedStrip=" + counts[5] + " clearedLine=" + counts[6]
                                        + " clearedCue=" + counts[7] + " lineWithControls=" + counts[8]
                                        + " firstCleared=" + first[0] + " firstStrip=" + first[1]
                                        + " firstLine=" + first[2] + " firstCue=" + first[3]
                                        + (strip == 0 || drawn == 0 ? " dln/dlu=missing" : ""));
                            }
                        });
                        break;
                    }
                    case "fields": {
                        // Static fields of one of Hushfeed's own classes, by name, for checking
                        // what a hook recorded: -e class app.morphe.extension.tiktok.speed.
                        // PlaybackSpeedPatch -e names manualSpeed,currentVideoId. Hushfeed's
                        // classes only, and a field named like an id is shown as a short hash, so
                        // two reads can be compared without a video id reaching the log.
                        String className = required(intent, "class");
                        if (!className.startsWith("app.morphe.extension.")) {
                            throw new IllegalArgumentException("Hushfeed classes only: " + className);
                        }
                        Class<?> owner = loader.loadClass(className);
                        StringBuilder out = new StringBuilder();
                        for (String name : required(intent, "names").split(",")) {
                            Field field = owner.getDeclaredField(name.trim());
                            field.setAccessible(true);
                            String shown = describeValue(field.get(null));
                            if (name.trim().endsWith("Id") && !shown.isEmpty()) shown = "<id " + (shown.hashCode() & 0xffff) + ">";
                            out.append(' ').append(name.trim()).append('=').append(shown);
                        }
                        Log.i(TAG, "ok fields" + out);
                        break;
                    }
                    case "orbuurls": {
                        // The base URL each Orbu server type posts to, read through the getter
                        // `Stop analytics and tracking` hooks (#379): LOGGING, SAMPLING and
                        // CHALLENGE name proxy.telemetry with the switch off and localhost with it
                        // on, while CONFIGURATION keeps its own host either way.
                        Class<?> type = loader.loadClass("ttp.orbu.sdk.configuration.model.ServerAPIType");
                        Method baseUrl = type.getMethod("getBaseUrl");
                        StringBuilder out = new StringBuilder();
                        for (Object constant : type.getEnumConstants()) {
                            out.append(' ').append(((Enum<?>) constant).name()).append('=').append(baseUrl.invoke(constant));
                        }
                        Log.i(TAG, "ok orbuurls" + out);
                        break;
                    }
                    case "dubinfo": {
                        // The current video's AI dub tracks (#443): how many the post carries
                        // and their language codes, read from the field, against what the getter
                        // `Play original audio` hooks hands the player (none while it is on).
                        Object aweme = currentAweme();
                        if (aweme == null) throw new IllegalStateException("no current video");
                        Object audio = optional(aweme, "getAudio");
                        Object stored = audio == null ? null : fieldValue(audio, "TtsInfos");
                        Object served = audio == null ? null : audio.getClass().getMethod("getTtsInfos").invoke(audio);
                        StringBuilder langs = new StringBuilder();
                        if (stored instanceof java.util.Collection) {
                            for (Object track : (java.util.Collection<?>) stored) {
                                langs.append(langs.length() == 0 ? "" : ",").append(fieldValue(track, "languageCode"));
                            }
                        }
                        Object originals = audio == null ? null : fieldValue(audio, "originalSoundInfos");
                        Log.i(TAG, "ok dubinfo audio=" + (audio != null)
                                + " stored=" + (stored instanceof java.util.Collection ? ((java.util.Collection<?>) stored).size() : String.valueOf(stored))
                                + " langs=" + (langs.length() == 0 ? "none" : langs)
                                + " served=" + (served instanceof java.util.Collection ? ((java.util.Collection<?>) served).size() : String.valueOf(served))
                                + " originals=" + (originals instanceof java.util.Collection ? ((java.util.Collection<?>) originals).size() : String.valueOf(originals)));
                        break;
                    }
                    case "antirecord": {
                        // TikTok's own LIVE anti-recording controller on the foreground window, for
                        // Allow screenshots without a LIVE room whose server asks for a secure screen.
                        // -e class names it (48.0.2: X.0Jo1, the class logging "AntiScreenRecordController"),
                        // -e method its one-boolean switch (LIZ), -e on true or false. On, TikTok's own
                        // Window.setFlags(FLAG_SECURE) runs, the call the patch rewrites; off clears it.
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        if (activity == null) throw new IllegalStateException("TikTok has no foreground activity");
                        android.view.Window window = activity.getWindow();
                        Class<?> controller = loader.loadClass(required(intent, "class"));
                        Class<?> function0 = loader.loadClass("kotlin.jvm.functions.Function0");
                        Object supplier = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{function0},
                                (proxy, method, arguments) -> {
                                    switch (method.getName()) {
                                        case "invoke": return window;
                                        case "hashCode": return System.identityHashCode(proxy);
                                        case "equals": return arguments != null && proxy == arguments[0];
                                        default: return "hushfeed window supplier";
                                    }
                                });
                        Object instance = controller.getConstructor(function0).newInstance(supplier);
                        boolean on = Boolean.parseBoolean(required(intent, "on"));
                        controller.getMethod(required(intent, "method"), boolean.class).invoke(instance, on);
                        boolean secure = (window.getAttributes().flags
                                & android.view.WindowManager.LayoutParams.FLAG_SECURE) != 0;
                        Log.i(TAG, "ok antirecord " + controller.getName() + " on=" + on + " windowSecure=" + secure);
                        break;
                    }
                    case "splitstate": {
                        // TikTok's split comment containers after a fold or a rebuild (#398): its
                        // static registry, keyed HOME_ or FRIENDS_FEED_ plus an activity's hash,
                        // with each container alive or gone and whether it says split (LJIIL),
                        // then the tag each feed list panel asks comments for and the activity it
                        // is attached to, against the current activity's hash.
                        Object current = loader.loadClass("app.morphe.extension.shared.Utils").getMethod("getActivity").invoke(null);
                        StringBuilder out = new StringBuilder(" activity=").append(current == null ? "none" : current.hashCode());
                        // Each width the split checks could read, in dp: the activity's resources,
                        // the application's, the system's, and the window's own bounds.
                        if (current instanceof android.app.Activity) {
                            android.app.Activity shown = (android.app.Activity) current;
                            out.append(" widths res=").append(shown.getResources().getConfiguration().screenWidthDp)
                                    .append(" app=").append(shown.getApplicationContext().getResources().getConfiguration().screenWidthDp)
                                    .append(" sys=").append(android.content.res.Resources.getSystem().getConfiguration().screenWidthDp);
                            if (Build.VERSION.SDK_INT >= 30) {
                                float density = android.content.res.Resources.getSystem().getDisplayMetrics().density;
                                out.append(" window=").append(Math.round(shown.getWindowManager().getCurrentWindowMetrics().getBounds().width() / density));
                            }
                        }
                        Class<?> registry = loader.loadClass("com.ss.android.ugc.aweme.tablet.impl.business.split.split.SplitContainerManager");
                        for (Field field : registry.getDeclaredFields()) {
                            if (!java.lang.reflect.Modifier.isStatic(field.getModifiers())
                                    || !java.util.Map.class.isAssignableFrom(field.getType())) continue;
                            field.setAccessible(true);
                            Object map = field.get(null);
                            out.append(' ').append(field.getName()).append("={");
                            if (map != null) {
                                for (java.util.Map.Entry<?, ?> entry : new java.util.ArrayList<>(((java.util.Map<?, ?>) map).entrySet())) {
                                    Object value = entry.getValue();
                                    out.append(entry.getKey()).append("->");
                                    if (value instanceof java.lang.ref.Reference) {
                                        Object container = ((java.lang.ref.Reference<?>) value).get();
                                        out.append(container == null ? "gone" : container.getClass().getName() + " split=" + callNoArg(container, "LJIIL"));
                                    } else {
                                        out.append(value instanceof CharSequence || value instanceof Number ? value : ref(value));
                                    }
                                    out.append(';');
                                }
                            }
                            out.append('}');
                        }
                        Class<?> panelType = loader.loadClass("com.ss.android.ugc.aweme.feed.panel.BaseListFragmentPanel");
                        Field tag = panelType.getDeclaredField("c");
                        tag.setAccessible(true);
                        Field owner = null;
                        for (Class<?> c = panelType; c != null && owner == null; c = c.getSuperclass()) {
                            try {
                                owner = c.getDeclaredField("activity");
                            } catch (NoSuchFieldException notHere) {
                                // Declared further up.
                            }
                        }
                        if (owner != null) owner.setAccessible(true);
                        for (Object panel : reachableOfType(current, panelType)) {
                            Object attached = owner == null ? null : owner.get(panel);
                            out.append(" panel ").append(ref(panel)).append(" tag=").append(tag.get(panel))
                                    .append(" attached=").append(attached == null ? "none" : attached.hashCode());
                        }
                        // The container each MainFragment's view builder kept (MainFragment.Pb() on
                        // 47.9.3), registered or not: when the container check says no, the builder
                        // gets back a plain view holder that never reaches the registry.
                        java.util.ArrayDeque<Object> managers = new java.util.ArrayDeque<>();
                        Object top = callNoArg(current, "getSupportFragmentManager");
                        if (top != null && !"?".equals(top)) managers.add(top);
                        while (!managers.isEmpty()) {
                            Object manager = managers.poll();
                            // getFragments() is renamed on 47.9.3.
                            Object fragments = callNoArg(manager, "getFragments");
                            if (!(fragments instanceof java.util.List)) fragments = callNoArg(manager, "LJJLIIIJLJLI");
                            if (!(fragments instanceof java.util.List)) continue;
                            for (Object fragment : (java.util.List<?>) fragments) {
                                if (fragment == null) continue;
                                if (fragment.getClass().getName().endsWith(".MainFragment")) {
                                    Object held = callNoArg(fragment, "Pb");
                                    out.append(" main ").append(ref(fragment)).append(" view=").append(callNoArg(fragment, "getView") != null)
                                            .append(" holder=").append(held == null ? "none" : held.getClass().getName())
                                            .append(" split=").append(callNoArg(held, "LJIIL"));
                                }
                                Object child = callNoArg(fragment, "getChildFragmentManager");
                                if (child != null && !"?".equals(child)) managers.add(child);
                            }
                        }
                        Log.i(TAG, "ok splitstate" + out);
                        break;
                    }
                    case "showdialog": {
                        // One of TikTok's dialog fragments shown over the current activity, made
                        // from its class name with no arguments: -e class com.bytedance.android.
                        // livesdk.widgets.giftwidget.presenter.FastGiftConfirmDialog. For a theme
                        // check of a card an account's rooms never offer (the Rose's quick gift
                        // card only shows where the room has a quick gift button). It's only
                        // shown, nothing on it is pressed, and back closes it.
                        String name = required(intent, "class");
                        Object current = resumedActivity("showdialog", loader);
                        Object manager = callNoArg(current, "getSupportFragmentManager");
                        if (manager == null || "?".equals(manager)) {
                            Log.i(TAG, "fail showdialog no fragment manager on " + ref(current));
                            break;
                        }
                        Object dialog = loader.loadClass(name).getDeclaredConstructor().newInstance();
                        // show(FragmentManager, String), found by its shape where the name is gone.
                        Method show = null;
                        for (Class<?> c = dialog.getClass(); c != null && show == null; c = c.getSuperclass()) {
                            for (Method m : c.getDeclaredMethods()) {
                                Class<?>[] types = m.getParameterTypes();
                                if (types.length == 2 && types[1] == String.class && types[0].isInstance(manager)
                                        && m.getReturnType() == void.class && !m.getName().equals("showNow")) {
                                    show = m;
                                    if (m.getName().equals("show")) break;
                                }
                            }
                        }
                        if (show == null) {
                            Log.i(TAG, "fail showdialog no show method on " + name);
                            break;
                        }
                        show.setAccessible(true);
                        show.invoke(dialog, manager, "hushfeed_probe");
                        Log.i(TAG, "ok showdialog " + name + " via " + show.getDeclaringClass().getName() + "." + show.getName());
                        break;
                    }
                    case "filterbanner": {
                        // The feed filter's notice over the current screen, from three wiped
                        // lists of ten handed to FeedFilterFeedback.onBatchResult the way
                        // FeedItemsFilter hands them over: -e filter VerifiedFilter gives the
                        // named banner (Show the switch), -e filter none the generic one
                        // (Filter settings). A real run needs one marker switch to wipe three
                        // lists of five or more on one route, which no test account's feed
                        // does. The feedback state is reset first, so a cooldown left by an
                        // earlier notice doesn't swallow this one.
                        String filter = required(intent, "filter");
                        Class<?> feedback = loader.loadClass("app.morphe.extension.tiktok.feedfilter.FeedFilterFeedback");
                        Method reset = feedback.getDeclaredMethod("resetForTests");
                        reset.setAccessible(true);
                        reset.invoke(null);
                        Method batch = feedback.getDeclaredMethod("onBatchResult", String.class, int.class,
                                int.class, java.util.Map.class, long.class);
                        batch.setAccessible(true);
                        java.util.Map<String, Integer> reasons = new java.util.HashMap<>();
                        reasons.put("none".equals(filter) ? "ViewCountFilter" : filter, 10);
                        long now = System.currentTimeMillis();
                        for (int i = 0; i < 3; i++) {
                            batch.invoke(null, "FeedItemList:probe", 10, 0, reasons, now + i);
                        }
                        Log.i(TAG, "ok filterbanner " + filter + " three wiped lists of 10");
                        break;
                    }
                    case "call": {
                        // A public static method of one of Hushfeed's own classes that takes no
                        // arguments, and what it returned when that is a number or a yes/no:
                        // -e class app.morphe.extension.tiktok.seen.SeenVideoHistory -e method
                        // size. For reading a count a check needs and for undoing what a check
                        // left behind (that class's clear).
                        String className = required(intent, "class");
                        if (!className.startsWith("app.morphe.extension.")) {
                            throw new IllegalArgumentException("Hushfeed classes only: " + className);
                        }
                        Method target = loader.loadClass(className).getMethod(required(intent, "method"));
                        if (!java.lang.reflect.Modifier.isStatic(target.getModifiers())) {
                            throw new IllegalArgumentException("static methods only: " + target);
                        }
                        Object result = target.invoke(null);
                        // A number or a yes/no is shown; anything else only by its type, since an
                        // object's own text can carry ids, names or a caption (an Aweme's does).
                        String shown = target.getReturnType() == void.class ? "void"
                                : result == null ? "null"
                                : result instanceof Number || result instanceof Boolean ? String.valueOf(result)
                                : "<" + result.getClass().getName() + ", value not shown>";
                        Log.i(TAG, "ok call " + target.getName() + " -> " + shown);
                        break;
                    }
                    case "font": {
                        // Use an imported font (#346). -e path P imports the font file at P
                        // through the same receive and install the file picker's import runs
                        // (the app's own external files folder is one adb can write and TikTok
                        // can read). Then, with or without a path: both switches, the stored
                        // file's name, whether this process loaded a face from it, which family
                        // the hook decides on, and how many shown text views measure
                        // monospaced, since a monospaced import that took shows up that way.
                        Class<?> importedFont = loader.loadClass("app.morphe.extension.tiktok.font.ImportedFont");
                        String path = intent.getStringExtra("path");
                        if (path != null) {
                            java.io.File source = new java.io.File(path);
                            Object incoming = importedFont.getMethod("receive", Context.class,
                                    java.io.InputStream.class, String.class)
                                    .invoke(null, app, new java.io.FileInputStream(source), source.getName());
                            Object kept = incoming.getClass().getMethod("install").invoke(incoming);
                            Log.i(TAG, "font imported as " + kept);
                        }
                        if ("true".equals(intent.getStringExtra("remove"))) {
                            // -e remove true takes the stored font off again, the way the
                            // settings row's Remove does, so a check leaves no file behind.
                            Object removed = importedFont.getMethod("remove", Context.class).invoke(null, app);
                            Log.i(TAG, "font removed " + removed);
                        }
                        Class<?> settings = loader.loadClass("app.morphe.extension.tiktok.settings.Settings");
                        Object importedSwitch = settings.getField("IMPORTED_FONT").get(null);
                        Object systemSwitch = settings.getField("SYSTEM_FONT").get(null);
                        Object fileName = importedFont.getMethod("name", Context.class).invoke(null, app);
                        Field knownField = importedFont.getDeclaredField("known");
                        knownField.setAccessible(true);
                        // known is each font's own field since the emoji font got its own
                        // ImportedFont; the text one is the font this action reports.
                        boolean knownBefore = knownField.getBoolean(importedFont.getField("TEXT").get(null));
                        android.graphics.Typeface face = (android.graphics.Typeface)
                                importedFont.getMethod("typeface").invoke(null);
                        Method decide = loader.loadClass("app.morphe.extension.tiktok.font.SystemFont")
                                .getDeclaredMethod("replacementFamily");
                        decide.setAccessible(true);
                        Object family = decide.invoke(null);
                        int mono = 0;
                        int proportional = 0;
                        List<android.view.View> pending = new ArrayList<>(windowRoots());
                        while (!pending.isEmpty()) {
                            android.view.View view = pending.remove(pending.size() - 1);
                            if (!view.isShown()) continue;
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                for (int i = 0; i < group.getChildCount(); i++) pending.add(group.getChildAt(i));
                            }
                            if (!(view instanceof android.widget.TextView)) continue;
                            android.widget.TextView textView = (android.widget.TextView) view;
                            if (textView.getText() == null || textView.getText().length() == 0) continue;
                            // The view's own paint, read and never changed: a fresh Paint given
                            // the view's typeface measures in Samsung's font style instead while
                            // one is set, though the view draws in the face it was given.
                            android.text.TextPaint paint = textView.getPaint();
                            float narrow = paint.measureText("iiiiiiiiii");
                            float wide = paint.measureText("MMMMMMMMMM");
                            if (Math.abs(narrow - wide) < Math.max(1f, wide / 100f)) mono++;
                            else proportional++;
                        }
                        Log.i(TAG, "ok font imported_font=" + importedSwitch.getClass().getMethod("get").invoke(importedSwitch)
                                + " system_font=" + systemSwitch.getClass().getMethod("get").invoke(systemSwitch)
                                + " file=" + fileName + " known_before=" + knownBefore
                                + " face=" + (face == null ? "null" : face == android.graphics.Typeface.DEFAULT ? "default" : "loaded")
                                + " decided=" + (family == null ? "tiktok" : family == android.graphics.Typeface.DEFAULT ? "system"
                                        : family == face ? "imported" : "other")
                                + " text_views mono=" + mono + " proportional=" + proportional);
                        // The FONT section the diagnostic export carries, line by line.
                        Class<?> fontReport = loader.loadClass("app.morphe.extension.tiktok.font.SystemFont$Report");
                        Field reportInstance = fontReport.getDeclaredField("INSTANCE");
                        reportInstance.setAccessible(true);
                        Method reportLines = fontReport.getDeclaredMethod("lines");
                        reportLines.setAccessible(true);
                        for (Object line : (List<?>) reportLines.invoke(reportInstance.get(null))) {
                            Log.i(TAG, "font section " + line);
                        }
                        break;
                    }
                    case "privacy-call": {
                        // The blockers TikTok's rewired contact and app-list calls go through,
                        // called with what those call sites pass. TikTok reads contacts and the
                        // app list only when its own schedule says so, so waiting for it proved
                        // nothing either way. -e which contacts queries the contacts provider,
                        // -e which media the media store, -e which apps asks for the package list, the launcher enumeration and
                        // the share targets. Only counts and the cursor's type are shown.
                        String which = required(intent, "which");
                        if ("contacts".equals(which)) {
                            Method query = loader.loadClass("app.morphe.extension.tiktok.privacy.ContactListBlocker")
                                    .getMethod("interceptQuery", android.content.ContentResolver.class, android.net.Uri.class,
                                            String[].class, String.class, String[].class, String.class);
                            android.database.Cursor cursor = (android.database.Cursor) query.invoke(null,
                                    app.getContentResolver(), android.provider.ContactsContract.Contacts.CONTENT_URI,
                                    new String[] {android.provider.ContactsContract.Contacts._ID}, null, null, null);
                            int rows = cursor == null ? -1 : cursor.getCount();
                            String kind = cursor == null ? "null" : cursor.getClass().getSimpleName();
                            if (cursor != null) cursor.close();
                            Log.i(TAG, "ok privacy-call contacts rows=" + rows + " cursor=" + kind);
                        } else if ("media".equals(which)) {
                            // The same entry point with a media store address, which the blocker
                            // must hand to the provider. Its log line can't show the authority
                            // (the logger omits every URL), so the cursor's type does: the blocker
                            // answers with a MatrixCursor, the provider with its own cursor or a
                            // SecurityException when the app holds no media permission.
                            Method query = loader.loadClass("app.morphe.extension.tiktok.privacy.ContactListBlocker")
                                    .getMethod("interceptQuery", android.content.ContentResolver.class, android.net.Uri.class,
                                            String[].class, String.class, String[].class, String.class);
                            String kind;
                            int rows = -1;
                            try {
                                android.database.Cursor cursor = (android.database.Cursor) query.invoke(null,
                                        app.getContentResolver(), android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                                        new String[] {android.provider.MediaStore.Images.Media._ID}, null, null, null);
                                kind = cursor == null ? "null" : cursor.getClass().getSimpleName();
                                if (cursor != null) {
                                    rows = cursor.getCount();
                                    cursor.close();
                                }
                            } catch (java.lang.reflect.InvocationTargetException error) {
                                if (!(error.getCause() instanceof SecurityException)) throw error;
                                kind = "SecurityException";
                            }
                            Log.i(TAG, "ok privacy-call media rows=" + rows + " cursor=" + kind);
                        } else if ("apps".equals(which)) {
                            Class<?> blocker = loader.loadClass("app.morphe.extension.tiktok.privacy.InstalledAppsBlocker");
                            android.content.pm.PackageManager pm = app.getPackageManager();
                            List<?> packages = (List<?>) blocker.getMethod("interceptGetInstalledPackages",
                                    android.content.pm.PackageManager.class, int.class).invoke(null, pm, 0);
                            List<?> applications = (List<?>) blocker.getMethod("interceptGetInstalledApplications",
                                    android.content.pm.PackageManager.class, int.class).invoke(null, pm, 0);
                            Method activities = blocker.getMethod("interceptQueryIntentActivities",
                                    android.content.pm.PackageManager.class, Intent.class, int.class);
                            List<?> launcher = (List<?>) activities.invoke(null, pm,
                                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
                            List<?> share = (List<?>) activities.invoke(null, pm,
                                    new Intent(Intent.ACTION_SEND).setType("text/plain"), 0);
                            Log.i(TAG, "ok privacy-call apps packages=" + packages.size() + " applications=" + applications.size()
                                    + " launcher=" + launcher.size() + " share=" + share.size());
                        } else {
                            throw new IllegalArgumentException("-e which is contacts, media or apps, not " + which);
                        }
                        break;
                    }
                    case "seed-commenter-region": {
                        // TikTok 47.5.3 sends comment accounts with no country, so a commenter's
                        // country can only come from the feed's cache of creators it has shown.
                        // This files -e region XX under every commenter Hushfeed has bound, as if
                        // each one's own video had played in the feed, then has the open sheet
                        // bind its rows again so they take that path. Reopening the sheet would
                        // not do it: TikTok shows a video's cached rows without binding them.
                        // -e region clear forgets the cache again. The handles stay in TikTok's
                        // process, only their count is logged.
                        String region = required(intent, "region");
                        Class<?> regions = loader.loadClass("app.morphe.extension.tiktok.feed.AuthorRegion");
                        if ("clear".equals(region)) {
                            regions.getMethod("forgetSeenRegions").invoke(null);
                            Log.i(TAG, "ok seed-commenter-region cleared");
                            break;
                        }
                        Field bound = loader.loadClass("app.morphe.extension.tiktok.comment.CommenterDetails")
                                .getDeclaredField("HANDLE_BY_UID");
                        bound.setAccessible(true);
                        Map<?, ?> byUid = (Map<?, ?>) bound.get(null);
                        List<String> handles = new ArrayList<>();
                        synchronized (byUid) {
                            for (Object handle : byUid.values()) handles.add((String) handle);
                        }
                        if (handles.isEmpty()) {
                            throw new IllegalStateException("no commenter bound yet, open a comment sheet first");
                        }
                        Method remember = regions.getMethod("rememberSeen", String.class, String.class);
                        for (String handle : handles) remember.invoke(null, handle, region);
                        java.util.Set<String> shown = new java.util.HashSet<>();
                        for (String handle : handles) shown.add("@" + handle);
                        int rebound = 0;
                        for (android.view.View root : windowRoots()) rebound += rebindCommentList(root, shown);
                        if (rebound == 0) {
                            // A failed step skips the check's clear, so don't leave the seed behind.
                            regions.getMethod("forgetSeenRegions").invoke(null);
                            throw new IllegalStateException("no comment list on screen shows a bound commenter");
                        }
                        Log.i(TAG, "ok seed-commenter-region " + region + " for " + handles.size()
                                + " commenters, rebound " + rebound + " list");
                        break;
                    }
                    case "idreset": {
                        // The device-ID reset experiment (ROADMAP "Reset the device identifiers
                        // TikTok registers"), for a throwaway emulator install. Reads the ids TikTok
                        // registered, asks AppLog.resetAndReInstall for a fresh register with
                        // -e timeout <ms> (30000 by default), and reads them again once its callback
                        // answers. -e read 1 only reads. -e where 1 only names the files in TikTok's
                        // data that hold the device or install id. Ids are logged as short hashes,
                        // enough to tell whether one changed. Its own thread: the callback comes on
                        // the main looper, where this receiver runs.
                        final long timeout = Long.parseLong(intent.getStringExtra("timeout") == null
                                ? "30000" : intent.getStringExtra("timeout"));
                        final boolean readOnly = "1".equals(intent.getStringExtra("read"));
                        final boolean where = "1".equals(intent.getStringExtra("where"));
                        final Context appContext = app;
                        final ClassLoader appLoader = loader;
                        new Thread(() -> {
                            if (where) idFiles(appContext, appLoader);
                            else idReset(appContext, appLoader, timeout, readOnly);
                        }, "hushfeed-probe-idreset").start();
                        Log.i(TAG, "ok idreset started");
                        break;
                    }
                    case "countformat": {
                        // One of TikTok's static count formatters run with a count the check
                        // picks, and the text it wrote: -e class X.0Eko -e method LIZIZ -e count
                        // 123456. One that takes (long) gets just the count, one that takes
                        // (Aweme, long) the video on screen as well. A check can read what Show
                        // exact counts makes of a big count whatever the feed serves. The class
                        // is TikTok's obfuscated name, new with every build.
                        Class<?> owner = loader.loadClass(required(intent, "class"));
                        String name = required(intent, "method");
                        Class<?> awemeClass = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme");
                        Method target;
                        Object[] arguments;
                        long count = Long.parseLong(required(intent, "count"));
                        try {
                            target = owner.getDeclaredMethod(name, long.class);
                            arguments = new Object[]{count};
                        } catch (NoSuchMethodException notCountOnly) {
                            target = owner.getDeclaredMethod(name, awemeClass, long.class);
                            Object aweme = currentAweme();
                            if (aweme == null) throw new IllegalStateException("no current video");
                            arguments = new Object[]{aweme, count};
                        }
                        if (!java.lang.reflect.Modifier.isStatic(target.getModifiers()) || target.getReturnType() != String.class) {
                            throw new IllegalArgumentException("a static String count formatter only: " + target);
                        }
                        target.setAccessible(true);
                        Log.i(TAG, "ok countformat " + owner.getSimpleName() + "." + target.getName() + " count=" + count
                                + " -> " + target.invoke(null, arguments));
                        break;
                    }
                    case "timezone": {
                        // The zone TikTok's process formats times in right now, as each of the
                        // three time APIs sees it, and the current time each one prints. Region
                        // spoof's Match locale and timezone (#184) moves the process default.
                        long now = System.currentTimeMillis();
                        java.text.DateFormat framework = android.text.format.DateFormat.getTimeFormat(app);
                        android.icu.text.DateFormat icu = android.icu.text.DateFormat.getTimeInstance(android.icu.text.DateFormat.SHORT);
                        Log.i(TAG, "ok timezone java=" + java.util.TimeZone.getDefault().getID()
                                + " icu=" + android.icu.util.TimeZone.getDefault().getID()
                                + " zoneId=" + java.time.ZoneId.systemDefault()
                                + " framework=" + framework.format(new java.util.Date(now))
                                + " icuTime=" + icu.format(new java.util.Date(now)));
                        break;
                    }
                    case "tiktoktheme": {
                        // TikTok's own Display choice, which it reads once at start-up and hands
                        // to the night mode: dark_mode in its sp_dark_mode store, 1 when unset.
                        // Without it set to dark, TikTok stays light whatever the phone's night
                        // mode is (seen on the S22, 2026-10-16). Read through TikTok's own store
                        // factory, the static (int, Context, String) -> SharedPreferences method
                        // TikTok reads it with (-e store X.0BGa -e method LIZJ on 48.0.2), since
                        // that one may route the store to Keva rather than a plain file; its
                        // sibling LIZIZ skips that. -e set N writes N, which the next start applies;
                        // -e set unset removes it.
                        String storeClass = intent.getStringExtra("store");
                        if (storeClass == null) storeClass = "X.02pj";
                        String storeMethod = intent.getStringExtra("method");
                        if (storeMethod == null) storeMethod = "LIZJ";
                        Method factory = loader.loadClass(storeClass)
                                .getDeclaredMethod(storeMethod, int.class, Context.class, String.class);
                        if (!Modifier.isStatic(factory.getModifiers())
                                || factory.getReturnType() != android.content.SharedPreferences.class) {
                            throw new IllegalStateException("not a store factory: " + factory);
                        }
                        factory.setAccessible(true);
                        android.content.SharedPreferences store = (android.content.SharedPreferences)
                                factory.invoke(null, 0, app, "sp_dark_mode");
                        boolean stored = store.contains("dark_mode");
                        int was = store.getInt("dark_mode", 1);
                        String set = intent.getStringExtra("set");
                        String wrote = "";
                        if ("unset".equals(set)) {
                            // Back to never chosen, for undoing a check on a phone that had no choice.
                            boolean committed = store.edit().remove("dark_mode").commit();
                            wrote = " set=unset committed=" + committed + " now=" + store.getInt("dark_mode", 1);
                        } else if (set != null) {
                            int value = Integer.parseInt(set);
                            boolean committed = store.edit().putInt("dark_mode", value).commit();
                            wrote = " set=" + value + " committed=" + committed
                                    + " now=" + store.getInt("dark_mode", 1);
                        }
                        Log.i(TAG, "ok tiktoktheme dark_mode=" + was + " stored=" + stored + wrote
                                + " via=" + storeClass + "." + factory.getName()
                                + " night=" + (app.getResources().getConfiguration().uiMode
                                        & android.content.res.Configuration.UI_MODE_NIGHT_MASK));
                        break;
                    }
                    case "fieldswatch": {
                        // The same static fields sampled every 40 ms for a few seconds, logging
                        // each change with its time, so a value a hook writes and another wipes
                        // within a second shows up. Hushfeed classes only, like "fields".
                        String className = required(intent, "class");
                        if (!className.startsWith("app.morphe.extension.")) {
                            throw new IllegalArgumentException("Hushfeed classes only: " + className);
                        }
                        Class<?> owner = loader.loadClass(className);
                        String[] names = required(intent, "names").split(",");
                        String forText = intent.getStringExtra("for");
                        long span = forText == null ? 4000L : Long.parseLong(forText);
                        new Thread(() -> {
                            try {
                                long start = android.os.SystemClock.uptimeMillis();
                                String last = null;
                                StringBuilder out = new StringBuilder();
                                while (android.os.SystemClock.uptimeMillis() - start < span) {
                                    StringBuilder now = new StringBuilder();
                                    for (String name : names) {
                                        Field field = owner.getDeclaredField(name.trim());
                                        field.setAccessible(true);
                                        Object value = field.get(null);
                                        String shown = String.valueOf(value);
                                        if (name.trim().endsWith("Id") && !shown.isEmpty()) shown = "<id " + (shown.hashCode() & 0xffff) + ">";
                                        now.append(' ').append(name.trim()).append('=').append(shown);
                                    }
                                    try {
                                        Object onScreen = currentAweme();
                                        Object aid = onScreen == null ? null : onScreen.getClass().getMethod("getAid").invoke(onScreen);
                                        now.append(" onScreen=").append(aid == null ? "none" : "<id " + (String.valueOf(aid).hashCode() & 0xffff) + ">");
                                    } catch (ReflectiveOperationException unreadable) {
                                        now.append(" onScreen=?");
                                    }
                                    String state = now.toString();
                                    if (!state.equals(last)) {
                                        out.append("\n+").append(android.os.SystemClock.uptimeMillis() - start).append("ms").append(state);
                                        last = state;
                                    }
                                    android.os.SystemClock.sleep(40);
                                }
                                Log.i(TAG, "ok fieldswatch" + out);
                            } catch (ReflectiveOperationException error) {
                                Log.e(TAG, "failed fieldswatch", error);
                            }
                        }, "hushfeed-probe-fieldswatch").start();
                        break;
                    }
                    case "likedpages": {
                        // The signed-in account's Liked list read the way Account cleanup reads it
                        // (#350), once from each cursor in -e cursors (comma separated; 0 is the
                        // newest) and then -e follow more pages on from the last answer, -e count a
                        // page (20 when left out): how many
                        // videos came back, the cursors the answer names, has_more, and the oldest
                        // and newest upload time on the page in seconds. No video ids. For telling
                        // whether max_cursor is a time a jump to a date could hand the list.
                        String cursorText = intent.getStringExtra("cursors");
                        String[] cursors = (cursorText == null ? "0" : cursorText).split(",");
                        String followText = intent.getStringExtra("follow");
                        int follow = followText == null ? 0 : Integer.parseInt(followText);
                        String countText = intent.getStringExtra("count");
                        int count = countText == null ? 20 : Integer.parseInt(countText);
                        new Thread(() -> {
                            try {
                                Class<?> sources = loader.loadClass("app.morphe.extension.tiktok.privacy.AccountCleanupSources");
                                Class<?> calls = loader.loadClass("app.morphe.extension.tiktok.privacy.TikTokCalls");
                                Field tiktokField = sources.getDeclaredField("TIKTOK");
                                tiktokField.setAccessible(true);
                                Object services = tiktokField.get(null);
                                Method likedList = services.getClass().getMethod("likedList");
                                likedList.setAccessible(true);
                                Object service = likedList.invoke(services);
                                Object secUid = loader.loadClass("app.morphe.extension.tiktok.SignedInUser").getMethod("secId").invoke(null);
                                Method call = calls.getDeclaredMethod("call", Object.class, String.class, String.class, Map.class);
                                Method await = calls.getDeclaredMethod("await", Object.class);
                                Method listIn = calls.getDeclaredMethod("listIn", Object.class, String.class);
                                Method longIn = calls.getDeclaredMethod("longIn", Object.class, String.class, long.class);
                                Method flagIn = calls.getDeclaredMethod("flagIn", Object.class, String.class);
                                for (Method method : new Method[] {call, await, listIn, longIn, flagIn}) method.setAccessible(true);
                                StringBuilder out = new StringBuilder();
                                java.util.ArrayDeque<Long> queue = new java.util.ArrayDeque<>();
                                for (String cursor : cursors) queue.add(Long.parseLong(cursor.trim()));
                                int extra = follow;
                                while (!queue.isEmpty()) {
                                    long cursor = queue.poll();
                                    Map<String, Object> query = new java.util.HashMap<>();
                                    query.put("max_cursor", cursor);
                                    query.put("sec_user_id", secUid);
                                    query.put("count", count);
                                    query.put("invalid_item_count", 0);
                                    query.put("is_hiding_invalid_item", 1);
                                    Object body = await.invoke(null, call.invoke(null, service, "/aweme/v1/aweme/favorite/", null, query));
                                    List<?> items = (List<?>) listIn.invoke(null, body, "items");
                                    long next = (Long) longIn.invoke(null, body, "maxCursor", -1L);
                                    long min = (Long) longIn.invoke(null, body, "minCursor", -1L);
                                    boolean more = (Boolean) flagIn.invoke(null, body, "hasMore");
                                    long oldest = Long.MAX_VALUE;
                                    long newest = 0;
                                    for (Object item : items) {
                                        if (item == null) continue;
                                        long created = ((Number) item.getClass().getMethod("getCreateTime").invoke(item)).longValue();
                                        oldest = Math.min(oldest, created);
                                        newest = Math.max(newest, created);
                                    }
                                    out.append("\ncursor ").append(cursor).append(": ").append(items.size())
                                            .append(" videos, maxCursor ").append(next).append(", minCursor ").append(min)
                                            .append(", hasMore ").append(more).append(", uploaded ")
                                            .append(items.isEmpty() ? "-" : oldest + ".." + newest);
                                    if (queue.isEmpty() && extra > 0 && more && next > 0) {
                                        extra--;
                                        queue.add(next);
                                    }
                                }
                                Log.i(TAG, "ok likedpages" + out);
                            } catch (Throwable error) {
                                Log.e(TAG, "failed likedpages", error);
                            }
                        }, "hushfeed-probe-likedpages").start();
                        break;
                    }
                    case "session-hold": {
                        SessionHoldProbe.run(loader, intent.getStringExtra("op"), intent.getIntExtra("seconds", 15));
                        break;
                    }
                    case "budget-focus": {
                        BudgetFocusProbe.run(app, loader, intent.getStringExtra("op"), intent.getStringExtra("mode"));
                        break;
                    }
                    case "edge-drag": {
                        EdgeDragProbe.run(app, loader, intent);
                        break;
                    }
                    case "native-media": {
                        NativeMediaProbe.run(app, loader, intent);
                        break;
                    }
                    case "playerspeed": {
                        // The feed player's own speed and how far its position moves over a gap,
                        // read through the player TikTok's static getter hands out. The holder
                        // class and getter are renamed on every build, so they come in as extras
                        // (47.0.3: -e holder X.037m -e getter LJLJJLL); getSpeed and
                        // getCurrentPosition keep their names. Nothing about the video leaves.
                        Method getter = loader.loadClass(required(intent, "holder"))
                                .getDeclaredMethod(required(intent, "getter"));
                        getter.setAccessible(true);
                        Object player = getter.invoke(null);
                        if (player == null) throw new IllegalStateException("no player");
                        Method speed = player.getClass().getMethod("getSpeed");
                        Method position = player.getClass().getMethod("getCurrentPosition");
                        String gapText = intent.getStringExtra("gap");
                        long gap = gapText == null ? 1000L : Long.parseLong(gapText);
                        long startedAt = android.os.SystemClock.uptimeMillis();
                        long startPosition = (Long) position.invoke(player);
                        float startSpeed = (Float) speed.invoke(player);
                        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                            try {
                                long elapsed = android.os.SystemClock.uptimeMillis() - startedAt;
                                long moved = (Long) position.invoke(player) - startPosition;
                                Log.i(TAG, "ok playerspeed speed=" + startSpeed + " then " + speed.invoke(player)
                                        + " moved=" + moved + "ms in " + elapsed + "ms rate="
                                        + String.format(Locale.ROOT, "%.2f", moved / (double) elapsed)
                                        + " from=" + startPosition + "ms");
                            } catch (ReflectiveOperationException error) {
                                Log.e(TAG, "failed playerspeed", error);
                            }
                        }, gap);
                        break;
                    }
                    case "playerlog": {
                        PlayerLog.toggle(loader, intent);
                        break;
                    }
                    case "startwatch": {
                        AutoAdvanceWatch.start(loader, intent);
                        break;
                    }
                    case "mainsample": {
                        MainThreadSampler.start(intent);
                        break;
                    }
                    case "holdslide": {
                        // A press held still long enough for TikTok's hold gesture, then a slide
                        // and a release. Injected through the input system like a finger (an app
                        // may inject into its own windows), from a thread of its own because
                        // each injection waits for the main thread to take it. Separate "input
                        // motionevent" calls from adb arrive a process launch apart, and the
                        // feed took that slow drag as a scroll.
                        float x = Float.parseFloat(required(intent, "x"));
                        float y = Float.parseFloat(required(intent, "y"));
                        float dy = Float.parseFloat(required(intent, "dy"));
                        String holdText = intent.getStringExtra("hold");
                        long hold = holdText == null ? 1500L : Long.parseLong(holdText);
                        String slideText = intent.getStringExtra("slide");
                        long slide = slideText == null ? 600L : Long.parseLong(slideText);
                        new Thread(() -> {
                            try {
                                Instrumentation input = new Instrumentation();
                                long down = android.os.SystemClock.uptimeMillis();
                                input.sendPointerSync(android.view.MotionEvent.obtain(
                                        down, down, android.view.MotionEvent.ACTION_DOWN, x, y, 0));
                                android.os.SystemClock.sleep(hold);
                                int steps = 24;
                                for (int step = 1; step <= steps; step++) {
                                    input.sendPointerSync(android.view.MotionEvent.obtain(down,
                                            android.os.SystemClock.uptimeMillis(),
                                            android.view.MotionEvent.ACTION_MOVE, x, y + dy * step / steps, 0));
                                    android.os.SystemClock.sleep(slide / steps);
                                }
                                android.os.SystemClock.sleep(300);
                                input.sendPointerSync(android.view.MotionEvent.obtain(down,
                                        android.os.SystemClock.uptimeMillis(),
                                        android.view.MotionEvent.ACTION_UP, x, y + dy, 0));
                                Log.i(TAG, "ok holdslide at " + x + "," + y + " by " + dy + " after "
                                        + hold + "ms, sliding " + slide + "ms");
                            } catch (RuntimeException error) {
                                Log.e(TAG, "failed holdslide", error);
                            }
                        }, "hushfeed-probe-holdslide").start();
                        break;
                    }
                    case "holdpath": {
                        // A held press that follows waypoints, "x,y,ms;x,y,ms;...": down at the
                        // first point and held there for its ms, then a move to each next point
                        // over its ms. After each point it logs what the hold speed bubble holds,
                        // so a sideways slide's steps are read from Hushfeed rather than a shot.
                        // adb's input can't slide sideways from the edge without the system's Back
                        // gesture taking it.
                        String[] points = required(intent, "path").split(";");
                        Class<?> hud = loader.loadClass("app.morphe.extension.tiktok.speed.HoldSpeedHud");
                        new Thread(() -> {
                            try {
                                Instrumentation input = new Instrumentation();
                                float[] at = holdPoint(points[0]);
                                long down = android.os.SystemClock.uptimeMillis();
                                input.sendPointerSync(android.view.MotionEvent.obtain(
                                        down, down, android.view.MotionEvent.ACTION_DOWN, at[0], at[1], 0));
                                android.os.SystemClock.sleep((long) at[2]);
                                Log.i(TAG, "ok holdpath 0 at " + at[0] + "," + at[1] + " " + holdState(hud));
                                for (int point = 1; point < points.length; point++) {
                                    float[] to = holdPoint(points[point]);
                                    int steps = Math.max(1, (int) (to[2] / 16));
                                    for (int step = 1; step <= steps; step++) {
                                        input.sendPointerSync(android.view.MotionEvent.obtain(down,
                                                android.os.SystemClock.uptimeMillis(),
                                                android.view.MotionEvent.ACTION_MOVE,
                                                at[0] + (to[0] - at[0]) * step / steps,
                                                at[1] + (to[1] - at[1]) * step / steps, 0));
                                        android.os.SystemClock.sleep((long) (to[2] / steps));
                                    }
                                    android.os.SystemClock.sleep(250);
                                    at = to;
                                    Log.i(TAG, "ok holdpath " + point + " at " + at[0] + "," + at[1] + " "
                                            + holdState(hud));
                                }
                                input.sendPointerSync(android.view.MotionEvent.obtain(down,
                                        android.os.SystemClock.uptimeMillis(),
                                        android.view.MotionEvent.ACTION_UP, at[0], at[1], 0));
                                android.os.SystemClock.sleep(400);
                                Log.i(TAG, "ok holdpath released " + holdState(hud));
                            } catch (RuntimeException | ReflectiveOperationException error) {
                                Log.e(TAG, "failed holdpath", error);
                            }
                        }, "hushfeed-probe-holdpath").start();
                        break;
                    }
                    case "tabbadges": {
                        // TikTok's bottom tab icons draw their unread badges through their own
                        // setters (setCountDotText, setCountDotVisibility, setTabDotVisibility),
                        // and the hide switch answers inside those setters. Nothing makes the
                        // server send the test account an unread item on demand, so this calls
                        // the setters the way TikTok does, on every tab icon on screen, and reads
                        // the badge views back half a second later: with the switch off the count
                        // and the dot are visible (0), with it on they stay GONE (8).
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        if (activity == null) throw new IllegalStateException("no current activity");
                        List<android.view.View> icons = new ArrayList<>();
                        collectTabIcons(activity.getWindow().getDecorView(), icons, new java.util.HashMap<>());
                        if (icons.isEmpty()) throw new IllegalStateException("no tab icon with the badge setters on screen");
                        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
                        main.post(() -> {
                            try {
                                for (android.view.View icon : icons) {
                                    Class<?> type = icon.getClass();
                                    type.getMethod("setCountDotText", String.class).invoke(icon, "7");
                                    type.getMethod("setCountDotVisibility", int.class).invoke(icon, android.view.View.VISIBLE);
                                    type.getMethod("setTabDotVisibility", int.class).invoke(icon, android.view.View.VISIBLE);
                                }
                            } catch (Throwable error) {
                                Log.e(TAG, "failed tabbadges", error);
                                return;
                            }
                            main.postDelayed(() -> {
                                StringBuilder out = new StringBuilder();
                                for (android.view.View icon : icons) {
                                    out.append(" [").append(badgeState(icon, "getCountDotView"))
                                            .append(' ').append(badgeState(icon, "getRedDotVIew")).append(']');
                                }
                                Log.i(TAG, "ok tabbadges " + icons.size() + " icons:" + out);
                            }, 500);
                        });
                        break;
                    }
                    case "block-flow-test": {
                        BlockFlowProbe.run(loader, intent.getStringExtra("value"));
                        break;
                    }
                    case "like-targets": {
                        for (android.view.View root : windowRoots()) readLikeTargets(root);
                        Log.i(TAG, "ok like-targets");
                        break;
                    }
                    case "padtop": {
                        // Gives the first shown view with -e id <name> a top padding of -e value
                        // pixels, to stand in for the strip TikTok keeps over a LIVE room on phones
                        // that get it (#137). Prints the padding it had.
                        String idName = required(intent, "id");
                        int value = Integer.parseInt(required(intent, "value"));
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        if (activity == null) throw new IllegalStateException("no current activity");
                        int id = activity.getResources().getIdentifier(idName, "id", activity.getPackageName());
                        android.view.View found = null;
                        java.util.ArrayDeque<android.view.View> queue = new java.util.ArrayDeque<>(windowRoots());
                        while (!queue.isEmpty() && found == null) {
                            android.view.View view = queue.removeFirst();
                            if (id != 0 && view.getId() == id && view.isShown()) found = view;
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
                            }
                        }
                        if (found == null) {
                            Log.i(TAG, "ok padtop none for " + idName);
                            break;
                        }
                        int before = found.getPaddingTop();
                        found.setPadding(found.getPaddingLeft(), value, found.getPaddingRight(), found.getPaddingBottom());
                        Log.i(TAG, "ok padtop " + idName + " " + before + " -> " + value);
                        break;
                    }
                    case "topviews": {
                        // Wide views across the top of the window, for the LIVE room's shade under
                        // a see-through bar (#137): each view at least 80% of the window wide that
                        // starts above -e below (default 400 px), with its place, padding, offset,
                        // alpha and background. Technical fields only, no text.
                        String belowText = intent.getStringExtra("below");
                        int below = belowText == null ? 400 : Integer.parseInt(belowText);
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        if (activity == null) throw new IllegalStateException("no current activity");
                        StringBuilder out = new StringBuilder();
                        for (android.view.View root : windowRoots()) {
                            out.append("root ").append(root.getClass().getSimpleName()).append('\n');
                            topViews(root, 0, below, root.getWidth(), out, activity.getResources());
                        }
                        String text = out.toString();
                        int pieces = 0;
                        for (int at = 0; at < text.length(); at += 3000, pieces++) {
                            Log.i(TAG, "topviews[" + pieces + "] "
                                    + text.substring(at, Math.min(text.length(), at + 3000)));
                        }
                        Log.i(TAG, "ok topviews " + text.length() + " chars in " + pieces + " pieces");
                        break;
                    }
                    case "liveroom": {
                        // What the LIVE status bar code holds for each room in front (#137): the
                        // view it lifted and how, its searches and relifts, the pages and layers it
                        // changed. Technical fields only, read by reflection.
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        android.content.res.Resources resources = activity == null ? null : activity.getResources();
                        Class<?> owner = loader.loadClass("app.morphe.extension.tiktok.feed.LiveStatusBar");
                        Field hiddenField = owner.getDeclaredField("HIDDEN");
                        hiddenField.setAccessible(true);
                        Map<?, ?> hidden = (Map<?, ?>) hiddenField.get(null);
                        StringBuilder out = new StringBuilder();
                        for (Map.Entry<?, ?> entry : new java.util.HashMap<>(hidden).entrySet()) {
                            Object room = entry.getValue();
                            out.append("room of ").append(entry.getKey().getClass().getSimpleName());
                            for (Field field : room.getClass().getDeclaredFields()) {
                                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                                field.setAccessible(true);
                                Object value = field.get(room);
                                out.append("\n  ").append(field.getName()).append('=');
                                if (value instanceof java.lang.ref.Reference) value = ((java.lang.ref.Reference<?>) value).get();
                                if (value instanceof android.view.View) {
                                    out.append(liveRoomView((android.view.View) value, resources));
                                } else if (value instanceof Map) {
                                    out.append(((Map<?, ?>) value).size()).append(" [");
                                    for (Map.Entry<?, ?> item : ((Map<?, ?>) value).entrySet()) {
                                        Object key = item.getKey();
                                        out.append(key instanceof android.view.View ? liveRoomView((android.view.View) key, resources) : String.valueOf(key))
                                                .append("->").append(item.getValue()).append("; ");
                                    }
                                    out.append(']');
                                } else if (value != null && value.getClass().getName().endsWith("$Offset")) {
                                    Field viewField = value.getClass().getDeclaredField("view");
                                    Field paddingField = value.getClass().getDeclaredField("padding");
                                    Field valueField = value.getClass().getDeclaredField("value");
                                    viewField.setAccessible(true);
                                    paddingField.setAccessible(true);
                                    valueField.setAccessible(true);
                                    Object view = ((java.lang.ref.Reference<?>) viewField.get(value)).get();
                                    out.append("Offset(").append(paddingField.get(value) == Boolean.TRUE ? "padding " : "margin ")
                                            .append(valueField.get(value)).append(" on ")
                                            .append(view instanceof android.view.View ? liveRoomView((android.view.View) view, resources) : "gone")
                                            .append(')');
                                } else if (value instanceof Number || value instanceof Boolean || value == null) {
                                    out.append(value);
                                } else {
                                    out.append('<').append(value.getClass().getSimpleName()).append('>');
                                }
                            }
                            // What findShade makes of each layer in front now, and every gradient
                            // under it with the values the search goes by.
                            Field loweredField = room.getClass().getDeclaredField("lowered");
                            loweredField.setAccessible(true);
                            java.lang.reflect.Method findShade = owner.getDeclaredMethod("findShade", android.view.ViewGroup.class);
                            findShade.setAccessible(true);
                            for (Object key : new java.util.ArrayList<>(((Map<?, ?>) loweredField.get(room)).keySet())) {
                                if (!(key instanceof android.view.ViewGroup) || !((android.view.View) key).isAttachedToWindow()) continue;
                                android.view.ViewGroup layer = (android.view.ViewGroup) key;
                                Object found = findShade.invoke(null, layer);
                                out.append("\n  findShade(").append(liveRoomView(layer, resources)).append(")=")
                                        .append(found instanceof android.view.View ? liveRoomView((android.view.View) found, resources) : "null");
                                java.util.ArrayDeque<android.view.View> walk = new java.util.ArrayDeque<>();
                                walk.add(layer);
                                while (!walk.isEmpty()) {
                                    android.view.View at = walk.poll();
                                    if (at != layer && at.getBackground() instanceof android.graphics.drawable.GradientDrawable) {
                                        int top = 0, depth = 0;
                                        for (android.view.View up = at; up != layer && up.getParent() instanceof android.view.View; up = (android.view.View) up.getParent()) {
                                            top += up.getTop();
                                            depth++;
                                        }
                                        out.append("\n    gradient ").append(liveRoomView(at, resources)).append(" depth=").append(depth)
                                                .append(" vis=").append(at.getVisibility()).append(" topIn=").append(top)
                                                .append(" w=").append(at.getWidth()).append(" h=").append(at.getHeight())
                                                .append(" layerPad=").append(layer.getPaddingTop()).append(" layerH=").append(layer.getHeight());
                                    }
                                    if (at instanceof android.view.ViewGroup) {
                                        android.view.ViewGroup group = (android.view.ViewGroup) at;
                                        for (int i = 0; i < group.getChildCount(); i++) walk.add(group.getChildAt(i));
                                    }
                                }
                            }
                            out.append('\n');
                        }
                        String text = out.toString();
                        int pieces = 0;
                        for (int at = 0; at < text.length(); at += 3000, pieces++) {
                            Log.i(TAG, "liveroom[" + pieces + "] " + text.substring(at, Math.min(text.length(), at + 3000)));
                        }
                        Log.i(TAG, "ok liveroom " + hidden.size() + " rooms");
                        break;
                    }
                    case "storylist": {
                        // Each story the story viewer bound (#393), and the list of its author's
                        // stories it carries: Aweme.getUserStory().getStories(), its size, and
                        // where the bound story sits in it.
                        Field stories = loader.loadClass("app.morphe.extension.tiktok.download.StoryDownloads")
                                .getDeclaredField("STORIES");
                        stories.setAccessible(true);
                        java.util.Map<?, ?> bound = (java.util.Map<?, ?>) stories.get(null);
                        StringBuilder out = new StringBuilder();
                        java.util.List<Object> awemes;
                        synchronized (bound) {
                            awemes = new java.util.ArrayList<>(bound.values());
                        }
                        for (Object aweme : awemes) {
                            Object userStory = aweme.getClass().getMethod("getUserStory").invoke(aweme);
                            Object boundId = aweme.getClass().getMethod("getAid").invoke(aweme);
                            out.append("\n  story ").append(boundId).append(" userStory=")
                                    .append(userStory == null ? "null" : userStory.getClass().getSimpleName());
                            if (userStory == null) continue;
                            java.util.List<?> list = (java.util.List<?>) userStory.getClass().getMethod("getStories").invoke(userStory);
                            out.append(" stories=").append(list == null ? "null" : list.size())
                                    .append(" total=").append(userStory.getClass().getMethod("getTotalCount").invoke(userStory))
                                    .append(" more=").append(userStory.getClass().getMethod("getHasMoreBefore").invoke(userStory))
                                    .append('/').append(userStory.getClass().getMethod("getHasMoreAfter").invoke(userStory));
                            if (list == null) continue;
                            for (Object item : list) {
                                if (item == null) {
                                    out.append("\n    null");
                                    continue;
                                }
                                Object id = item.getClass().getMethod("getAid").invoke(item);
                                Object video = item.getClass().getMethod("getVideo").invoke(item);
                                Object play = video == null ? null : video.getClass().getMethod("getPlayAddr").invoke(video);
                                java.util.List<?> urls = play == null ? null
                                        : (java.util.List<?>) play.getClass().getMethod("getUrlList").invoke(play);
                                out.append("\n    ").append(id).append(String.valueOf(id).equals(String.valueOf(boundId)) ? " this" : "")
                                        .append(" type=").append(item.getClass().getMethod("getAwemeType").invoke(item))
                                        .append(" urls=").append(urls == null ? "null" : urls.size())
                                        .append(" photos=").append(item.getClass().getMethod("getPhotoModeImageInfo").invoke(item) != null)
                                        .append(" created=").append(item.getClass().getMethod("getCreateTime").invoke(item));
                            }
                        }
                        Log.i(TAG, "ok storylist bound=" + awemes.size() + out);
                        break;
                    }
                    case "taptargets": {
                        // What LIVE auto tap keeps its taps off in the room in front (#335): every
                        // view it counts as a button, by class, id and place, how many guest seats
                        // it found, and the spot it would pick now with no spot skipped.
                        // The LIVE activity auto tap holds, not the feed behind it.
                        Field held = loader.loadClass("app.morphe.extension.tiktok.live.LiveAutoTap").getDeclaredField("host");
                        held.setAccessible(true);
                        android.app.Activity activity = (android.app.Activity)
                                ((java.lang.ref.WeakReference<?>) held.get(null)).get();
                        if (activity == null) {
                            Log.i(TAG, "ok taptargets no LIVE room held");
                            break;
                        }
                        android.view.ViewGroup content = activity.findViewById(android.R.id.content);
                        android.graphics.Rect area = new android.graphics.Rect();
                        content.getGlobalVisibleRect(area);
                        long largest = (long) area.width() * area.height() / 4;
                        StringBuilder out = new StringBuilder(" area=").append(area.toShortString());
                        java.util.List<android.graphics.Rect> taken = new java.util.ArrayList<>();
                        java.util.ArrayDeque<android.view.View> queue = new java.util.ArrayDeque<>();
                        queue.add(content);
                        while (!queue.isEmpty()) {
                            android.view.View view = queue.poll();
                            if (view.getVisibility() != android.view.View.VISIBLE || view.getAlpha() == 0f) continue;
                            android.graphics.Rect rect = new android.graphics.Rect();
                            if ((view.isClickable() || view.isLongClickable()) && view.getGlobalVisibleRect(rect)
                                    && (long) rect.width() * rect.height() < largest) {
                                rect.offset(-area.left, -area.top);
                                taken.add(rect);
                                String id = idName(view, activity.getResources());
                                out.append("\n  ").append(view.getClass().getName()).append(' ').append(id)
                                        .append(' ').append(rect.toShortString());
                            } else if (!(view instanceof android.view.TextureView || view instanceof android.view.SurfaceView)
                                    && view.getGlobalVisibleRect(rect) && rect.width() * 50L >= area.width()
                                    && rect.height() * 50L >= area.height()
                                    && (long) rect.width() * rect.height() * 50 >= (long) area.width() * area.height()
                                    && (long) rect.width() * rect.height() * 10 < (long) area.width() * area.height() * 6) {
                                // A box between a fiftieth and six tenths of the room: guest seats show up here.
                                rect.offset(-area.left, -area.top);
                                out.append("\n  box ").append(view.getClass().getName()).append(' ')
                                        .append(idName(view, activity.getResources())).append(' ').append(rect.toShortString());
                            } else if ((view instanceof android.view.TextureView || view instanceof android.view.SurfaceView)
                                    && view.getGlobalVisibleRect(rect)) {
                                // Each picture in the room and the three views above it, so a
                                // guest grid shows whether its seats are drawn apart.
                                out.append("\n  video ").append(view.getClass().getName()).append(' ')
                                        .append(idName(view, activity.getResources())).append(' ').append(rect.toShortString());
                                android.view.ViewParent parent = view.getParent();
                                for (int up = 0; up < 3 && parent instanceof android.view.View; up++) {
                                    android.view.View above = (android.view.View) parent;
                                    android.graphics.Rect box = new android.graphics.Rect();
                                    above.getGlobalVisibleRect(box);
                                    out.append(" < ").append(above.getClass().getName()).append(' ')
                                            .append(idName(above, activity.getResources())).append(' ').append(box.toShortString());
                                    parent = above.getParent();
                                }
                            }
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
                            }
                        }
                        Class<?> autoTap = loader.loadClass("app.morphe.extension.tiktok.live.LiveAutoTap");
                        Method seatId = autoTap.getDeclaredMethod("seatId", android.content.Context.class);
                        seatId.setAccessible(true);
                        Method seatsOf = autoTap.getDeclaredMethod("seats", android.view.View.class, int.class,
                                android.graphics.Rect.class, java.util.List.class);
                        seatsOf.setAccessible(true);
                        java.util.List<android.graphics.Rect> seats = new java.util.ArrayList<>();
                        seatsOf.invoke(null, content, seatId.invoke(null, activity), area, seats);
                        out.append("\n  seats=").append(seats.size());
                        for (android.graphics.Rect seat : seats) out.append("\n  seat ").append(seat.toShortString());
                        Method pick = autoTap.getDeclaredMethod("tapPoint", int.class, int.class, java.util.List.class,
                                java.util.List.class, int.class, int.class, java.util.Random.class);
                        pick.setAccessible(true);
                        int clear = Math.round(16 * activity.getResources().getDisplayMetrics().density);
                        float[] point = (float[]) pick.invoke(null, area.width(), area.height(), taken, seats, clear, 0,
                                new java.util.Random(1));
                        out.append("\n  pick=").append(point == null ? "none" : Math.round(point[0]) + "," + Math.round(point[1]) + " spot " + (int) point[2]);
                        // One line per entry: a LIVE room has more views than one log entry holds.
                        for (String line : ("ok taptargets" + out).split("\n")) Log.i(TAG, line);
                        break;
                    }
                    case "touchpath": {
                        // Which views a touch at -e x -e y (window pixels) goes through in the LIVE
                        // room auto tap holds (#335), and which one takes it: a touch down goes in
                        // through the window, each ViewGroup's touch target is followed down from
                        // the decor view, and a cancel ends the touch so nothing is clicked. Each
                        // step shows the view's class, id, place and its touch listener's class.
                        Field held = loader.loadClass("app.morphe.extension.tiktok.live.LiveAutoTap").getDeclaredField("host");
                        held.setAccessible(true);
                        android.app.Activity activity = (android.app.Activity)
                                ((java.lang.ref.WeakReference<?>) held.get(null)).get();
                        if (activity == null) {
                            Log.i(TAG, "ok touchpath no LIVE room held");
                            break;
                        }
                        float x = Float.parseFloat(intent.getStringExtra("x"));
                        float y = Float.parseFloat(intent.getStringExtra("y"));
                        android.view.View decor = activity.getWindow().getDecorView();
                        long now = android.os.SystemClock.uptimeMillis();
                        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
                                android.view.MotionEvent.ACTION_DOWN, x, y, 0);
                        down.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
                        boolean taken = decor.dispatchTouchEvent(down);
                        down.recycle();
                        StringBuilder out = new StringBuilder(" at ").append(Math.round(x)).append(',')
                                .append(Math.round(y)).append(" taken=").append(taken);
                        Field first = android.view.ViewGroup.class.getDeclaredField("mFirstTouchTarget");
                        first.setAccessible(true);
                        Field info = android.view.View.class.getDeclaredField("mListenerInfo");
                        info.setAccessible(true);
                        android.view.View view = decor;
                        for (int depth = 0; view != null && depth < 80; depth++) {
                            android.graphics.Rect rect = new android.graphics.Rect();
                            view.getGlobalVisibleRect(rect);
                            String listener = null;
                            Object listeners = info.get(view);
                            if (listeners != null) {
                                Field touch = listeners.getClass().getDeclaredField("mOnTouchListener");
                                touch.setAccessible(true);
                                Object onTouch = touch.get(listeners);
                                if (onTouch != null) listener = onTouch.getClass().getName();
                            }
                            out.append("\n  ").append(view.getClass().getName()).append(' ')
                                    .append(idName(view, activity.getResources())).append(' ').append(rect.toShortString())
                                    .append(view.isClickable() ? " clickable" : "").append(listener == null ? "" : " touch=" + listener);
                            android.view.View next = null;
                            if (view instanceof android.view.ViewGroup) {
                                Object target = first.get(view);
                                if (target != null) {
                                    Field child = target.getClass().getDeclaredField("child");
                                    child.setAccessible(true);
                                    next = (android.view.View) child.get(target);
                                }
                            }
                            view = next;
                        }
                        long later = android.os.SystemClock.uptimeMillis();
                        android.view.MotionEvent cancel = android.view.MotionEvent.obtain(now, later,
                                android.view.MotionEvent.ACTION_CANCEL, x, y, 0);
                        cancel.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
                        decor.dispatchTouchEvent(cancel);
                        cancel.recycle();
                        for (String line : ("ok touchpath" + out).split("\n")) Log.i(TAG, line);
                        break;
                    }
                    case "layertap": {
                        // Taps sent straight to one view's own touch handling, past every child
                        // in front of it (#335): the view with id -e id in the LIVE room auto tap
                        // holds, or the view -e up levels above it, at -e x -e y in window pixels,
                        // -e taps times (5 by default) 250 ms apart. Logs what each call returned.
                        Field held = loader.loadClass("app.morphe.extension.tiktok.live.LiveAutoTap").getDeclaredField("host");
                        held.setAccessible(true);
                        final android.app.Activity activity = (android.app.Activity)
                                ((java.lang.ref.WeakReference<?>) held.get(null)).get();
                        if (activity == null) {
                            Log.i(TAG, "ok layertap no LIVE room held");
                            break;
                        }
                        int id = activity.getResources().getIdentifier(intent.getStringExtra("id"), "id", activity.getPackageName());
                        android.view.View found = id == 0 ? null : activity.findViewById(id);
                        String upText = intent.getStringExtra("up");
                        for (int up = upText == null ? 0 : Integer.parseInt(upText); found != null && up > 0; up--) {
                            found = found.getParent() instanceof android.view.View ? (android.view.View) found.getParent() : null;
                        }
                        if (found == null) {
                            Log.i(TAG, "ok layertap no such view");
                            break;
                        }
                        final android.view.View layer = found;
                        int[] at = new int[2];
                        layer.getLocationInWindow(at);
                        final float x = Float.parseFloat(intent.getStringExtra("x")) - at[0];
                        final float y = Float.parseFloat(intent.getStringExtra("y")) - at[1];
                        String tapsText = intent.getStringExtra("taps");
                        final int taps = tapsText == null ? 5 : Integer.parseInt(tapsText);
                        Log.i(TAG, "layertap on " + layer.getClass().getName() + " " + idName(layer, activity.getResources())
                                + " at local " + Math.round(x) + "," + Math.round(y));
                        final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
                        for (int i = 0; i < taps; i++) {
                            final int index = i;
                            main.postDelayed(() -> {
                                long downAt = android.os.SystemClock.uptimeMillis();
                                android.view.MotionEvent down = android.view.MotionEvent.obtain(downAt, downAt,
                                        android.view.MotionEvent.ACTION_DOWN, x, y, 0);
                                down.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
                                boolean tookDown = layer.onTouchEvent(down);
                                down.recycle();
                                main.postDelayed(() -> {
                                    android.view.MotionEvent lift = android.view.MotionEvent.obtain(downAt,
                                            android.os.SystemClock.uptimeMillis(), android.view.MotionEvent.ACTION_UP, x, y, 0);
                                    lift.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
                                    boolean tookUp = layer.onTouchEvent(lift);
                                    lift.recycle();
                                    Log.i(TAG, "layertap " + index + " down=" + tookDown + " up=" + tookUp);
                                    if (index == taps - 1) Log.i(TAG, "ok layertap done");
                                }, 50);
                            }, 250L * i);
                        }
                        break;
                    }
                    case "danmaku": {
                        // Scrolling comments (#98): the current video's own danmaku flags, its
                        // frame size, and every yes/no TikTok's danmaku service answers for it or
                        // for the app, so a landscape player with no overlay shows which check
                        // says no. -e force true sets the video's support flag the way a server
                        // answer would, on this one video object only, then answers again.
                        Object aweme = currentAweme();
                        if (aweme == null) throw new IllegalStateException("no current video");
                        StringBuilder out = new StringBuilder();
                        Object video = optional(aweme, "getVideo");
                        out.append(" frame=").append(optional(video, "getWidth")).append('x').append(optional(video, "getHeight"));
                        if ("true".equals(intent.getStringExtra("force"))) {
                            aweme.getClass().getMethod("setSupportDanmaku", boolean.class).invoke(aweme, true);
                            out.append(" forced");
                        }
                        out.append(" support=").append(optional(aweme, "isSupportDanmaku"))
                                .append(" has=").append(optional(aweme, "isHasDanmaku"));
                        Class<?> awemeType = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme");
                        Object service = loader.loadClass("com.ss.android.ugc.aweme.service.DanmakuServiceImpl")
                                .getDeclaredConstructor().newInstance();
                        java.util.List<Method> answers = new java.util.ArrayList<>();
                        for (Method method : service.getClass().getDeclaredMethods()) {
                            if (method.getReturnType() != boolean.class || java.lang.reflect.Modifier.isStatic(method.getModifiers())) continue;
                            Class<?>[] params = method.getParameterTypes();
                            if (params.length == 0 || (params.length == 1 && params[0] == awemeType)) answers.add(method);
                        }
                        java.util.Collections.sort(answers, (a, b) -> a.getName().compareTo(b.getName()));
                        for (Method method : answers) {
                            Object answer;
                            try {
                                method.setAccessible(true);
                                answer = method.getParameterTypes().length == 0 ? method.invoke(service) : method.invoke(service, aweme);
                            } catch (java.lang.reflect.InvocationTargetException failed) {
                                answer = "threw " + failed.getCause().getClass().getSimpleName();
                            }
                            out.append(' ').append(method.getName()).append(method.getParameterTypes().length == 0 ? "()" : "(v)")
                                    .append('=').append(answer);
                        }
                        Log.i(TAG, "ok danmaku" + out);
                        break;
                    }
                    case "livechip": {
                        // Each check the Record button's watcher makes on the LIVE room page it
                        // holds (#37), so a button that never stays up shows which one says no.
                        Class<?> owner = loader.loadClass("app.morphe.extension.tiktok.live.LiveRecordChip");
                        StringBuilder out = new StringBuilder();
                        Object fragment = null;
                        android.app.Activity activity = null;
                        for (String name : new String[]{"page", "host"}) {
                            Field field = owner.getDeclaredField(name);
                            field.setAccessible(true);
                            Object held = ((java.lang.ref.Reference<?>) field.get(null)).get();
                            if ("page".equals(name)) fragment = held; else activity = (android.app.Activity) held;
                            out.append(' ').append(name).append('=').append(held == null ? "null" : held.getClass().getName());
                        }
                        if (fragment != null) {
                            for (String name : new String[]{"isResumed", "getUserVisibleHint", "isRemoving", "isDetached",
                                    "isHidden", "isVisible", "isAdded", "getLifecycle"}) {
                                Object value;
                                try {
                                    value = fragment.getClass().getMethod(name).invoke(fragment);
                                    if (name.equals("getLifecycle") && value != null) {
                                        value = value.getClass().getMethod("getCurrentState").invoke(value);
                                    }
                                } catch (NoSuchMethodException missing) {
                                    value = "no such method";
                                }
                                out.append(' ').append(name).append('=').append(value);
                            }
                        }
                        if (activity != null) {
                            android.view.View decor = activity.getWindow() == null ? null : activity.getWindow().getDecorView();
                            out.append(" finishing=").append(activity.isFinishing())
                                    .append(" destroyed=").append(activity.isDestroyed())
                                    .append(" decorShown=").append(decor != null && decor.isShown());
                            // Every room page the activity's fragment managers hold, with its
                            // lifecycle and how much of its view is on screen: whether the pager
                            // resumes the rooms beside the one in front.
                            // TikTok renames FragmentManager.getFragments, so the list is found by
                            // shape: a no-argument method of the manager that returns fragments.
                            Class<?> fragmentType = loader.loadClass("androidx.fragment.app.Fragment");
                            Class<?> managerType = loader.loadClass("androidx.fragment.app.FragmentManager");
                            java.util.ArrayDeque<Object> managers = new java.util.ArrayDeque<>();
                            managers.add(activity.getClass().getMethod("getSupportFragmentManager").invoke(activity));
                            int seen = 0;
                            while (!managers.isEmpty() && seen < 200) {
                                Object manager = managers.poll();
                                java.util.List<?> children = java.util.Collections.emptyList();
                                for (Method method : managerType.getDeclaredMethods()) {
                                    if (method.getParameterCount() != 0 || !java.util.List.class.isAssignableFrom(method.getReturnType())
                                            || java.lang.reflect.Modifier.isStatic(method.getModifiers())) continue;
                                    method.setAccessible(true);
                                    Object list = method.invoke(manager);
                                    if (!(list instanceof java.util.List) || ((java.util.List<?>) list).isEmpty()) continue;
                                    boolean fragments = true;
                                    for (Object item : (java.util.List<?>) list) fragments &= fragmentType.isInstance(item);
                                    if (fragments) {
                                        children = (java.util.List<?>) list;
                                        break;
                                    }
                                }
                                for (Object child : children) {
                                    seen++;
                                    if (child == null) continue;
                                    if (Boolean.TRUE.equals(child.getClass().getMethod("isAdded").invoke(child))) {
                                        // The child manager is the one that isn't the manager
                                        // holding this fragment, whatever the method is called.
                                        for (Method method : fragmentType.getDeclaredMethods()) {
                                            if (method.getParameterCount() != 0 || !managerType.isAssignableFrom(method.getReturnType())
                                                    || java.lang.reflect.Modifier.isStatic(method.getModifiers())) continue;
                                            method.setAccessible(true);
                                            Object other;
                                            try {
                                                other = method.invoke(child);
                                            } catch (java.lang.reflect.InvocationTargetException refused) {
                                                continue;
                                            }
                                            if (other != null && other != manager && !managers.contains(other)) {
                                                managers.add(other);
                                                break;
                                            }
                                        }
                                    }
                                    if (!child.getClass().getName().endsWith("LivePlayFragment")) continue;
                                    Object lifecycle = child.getClass().getMethod("getLifecycle").invoke(child);
                                    android.view.View view = (android.view.View) child.getClass().getMethod("getView").invoke(child);
                                    android.graphics.Rect rect = new android.graphics.Rect();
                                    boolean onScreen = view != null && view.getGlobalVisibleRect(rect);
                                    out.append("\n  room page ").append(Integer.toHexString(System.identityHashCode(child)))
                                            .append(child == fragment ? " (held)" : "")
                                            .append(" state=").append(lifecycle.getClass().getMethod("getCurrentState").invoke(lifecycle))
                                            .append(" hint=").append(child.getClass().getMethod("getUserVisibleHint").invoke(child))
                                            .append(" shown=").append(view != null && view.isShown())
                                            .append(" visibleRect=").append(onScreen ? rect.toShortString() : "none");
                                }
                            }
                        }
                        Log.i(TAG, "ok livechip" + out);
                        break;
                    }
                    case "livestream": {
                        // What the Record button would record in the room it holds (#37): each
                        // quality TikTok offers with the video codec it names, the pick, and the
                        // first video tag of the picked FLV stream, which is what the recorder
                        // checks. Addresses carry tokens, so only the host is printed.
                        Class<?> owner = loader.loadClass("app.morphe.extension.tiktok.live.LiveRecordChip");
                        Field held = owner.getDeclaredField("page");
                        held.setAccessible(true);
                        Object fragment = ((java.lang.ref.Reference<?>) held.get(null)).get();
                        if (fragment == null) throw new IllegalStateException("no room page held");
                        Method roomOf = owner.getDeclaredMethod("roomOf", Object.class);
                        roomOf.setAccessible(true);
                        Object room = roomOf.invoke(null, fragment);
                        if (room == null) throw new IllegalStateException("no room on the page");
                        StringBuilder out = new StringBuilder();
                        Object streamUrl = fieldValue(room, "streamUrl");
                        Object core = streamUrl == null ? null : fieldValue(streamUrl, "liveCoreSDKData");
                        Object pull = core == null ? null : fieldValue(core, "pullData");
                        Object streamData = pull == null ? null : fieldValue(pull, "streamData");
                        if (streamData instanceof String) {
                            org.json.JSONObject data = new org.json.JSONObject((String) streamData).optJSONObject("data");
                            java.util.Iterator<String> keys = data == null ? java.util.Collections.<String>emptyIterator() : data.keys();
                            while (keys.hasNext()) {
                                String quality = keys.next();
                                org.json.JSONObject entry = data.optJSONObject(quality);
                                org.json.JSONObject main = entry == null ? null : entry.optJSONObject("main");
                                if (main == null) continue;
                                String params = main.optString("sdk_params", "");
                                org.json.JSONObject sdk = params.startsWith("{") ? new org.json.JSONObject(params) : null;
                                out.append("\n  ").append(quality)
                                        .append(" vcodec=").append(sdk == null ? "?" : sdk.optString("VCodec", "?"))
                                        .append(" res=").append(sdk == null ? "?" : sdk.optString("resolution", "?"))
                                        .append(" flv=").append(main.optString("flv", "").isEmpty() ? "none"
                                                : android.net.Uri.parse(main.optString("flv")).getLastPathSegment())
                                        .append(" hls=").append(!main.optString("hls", "").isEmpty())
                                        .append(" keys=").append(main.names());
                            }
                        } else {
                            out.append(" streamData=").append(streamData == null ? "null" : streamData.getClass().getName());
                        }
                        Object flvMap = streamUrl == null ? null : fieldValue(streamUrl, "flvPullUrl");
                        if (flvMap instanceof java.util.Map) {
                            for (java.util.Map.Entry<?, ?> entry : ((java.util.Map<?, ?>) flvMap).entrySet()) {
                                if (!(entry.getValue() instanceof String)) continue;
                                String address = (String) entry.getValue();
                                String label = "flvPullUrl " + entry.getKey() + " file=" + android.net.Uri.parse(address).getLastPathSegment();
                                out.append("\n  ").append(label);
                                new Thread(() -> Log.i(TAG, "livestream map " + label + " " + streamHead(address)), "probe-livestream").start();
                            }
                        }
                        Object preferred = null;
                        try {
                            Method last = loader.loadClass("app.morphe.extension.tiktok.live.LiveControls").getDeclaredMethod("lastQualityPick");
                            last.setAccessible(true);
                            preferred = last.invoke(null);
                        } catch (NoSuchMethodException missing) {
                            preferred = "no such method";
                        }
                        Object pick = loader.loadClass("app.morphe.extension.tiktok.live.LiveRoomStream")
                                .getMethod("fromRoom", Object.class, String.class)
                                .invoke(null, room, preferred instanceof String && !"no such method".equals(preferred) ? preferred : null);
                        Object target = pick.getClass().getField("target").get(pick);
                        out.append("\n  preferred=").append(preferred).append(" problem=").append(pick.getClass().getField("problem").get(pick));
                        if (target != null) {
                            String address = (String) target.getClass().getField("url").get(target);
                            out.append(" transport=").append(target.getClass().getField("transport").get(target))
                                    .append(" quality=").append(target.getClass().getField("quality").get(target))
                                    .append(" host=").append(android.net.Uri.parse(address).getHost())
                                    .append(" file=").append(android.net.Uri.parse(address).getLastPathSegment());
                            new Thread(() -> Log.i(TAG, "livestream head " + streamHead(address)), "probe-livestream").start();
                        }
                        Log.i(TAG, "ok livestream" + out);
                        break;
                    }
                    case "addview": {
                        // Builds one TikTok view class through its (Context) constructor on the
                        // current activity, so a hook at the top of that constructor runs as it does
                        // in the app, and lays it over the middle of the screen for a screenshot. For
                        // a view TikTok only shows on a trigger the test account doesn't get (#362's
                        // gift guide bubble: -e class X.0i9I on 47.9.3). -e text fills its empty
                        // TextViews; the context the view ended up with and each TextView's color go
                        // to the log. -e remove true takes it off again.
                        android.app.Activity activity = resumedActivity("addview", loader);
                        android.view.View content = activity.findViewById(android.R.id.content);
                        if (!(content instanceof android.widget.FrameLayout)) throw new IllegalStateException("no content frame");
                        android.widget.FrameLayout frame = (android.widget.FrameLayout) content;
                        String tag = "hushfeed-probe-addview";
                        android.view.View old = frame.findViewWithTag(tag);
                        if (old != null) frame.removeView(old);
                        if ("true".equals(intent.getStringExtra("remove"))) {
                            Log.i(TAG, "ok addview removed=" + (old != null));
                            break;
                        }
                        Class<?> type = loader.loadClass(required(intent, "class"));
                        android.view.View view = (android.view.View) type
                                .getConstructor(android.content.Context.class).newInstance(activity);
                        // -e layout 0x7f0d2eb8 then inflates that layout from the view's own
                        // context into it, the way TikTok fills the view later (#362's DM-creator
                        // tip: the tip's text layout goes into X.113g from X.113g's context).
                        String layout = intent.getStringExtra("layout");
                        if (layout != null && view instanceof android.view.ViewGroup) {
                            android.view.LayoutInflater.from(view.getContext())
                                    .inflate(Integer.decode(layout), (android.view.ViewGroup) view, true);
                        }
                        String text = intent.getStringExtra("text");
                        StringBuilder out = new StringBuilder("ok addview ").append(type.getName())
                                .append(" in ").append(activity.getClass().getSimpleName()).append(" context=")
                                .append(view.getContext() == activity ? "the activity" : view.getContext().getClass().getName());
                        // -e attr 0x7f061023 resolves that color attribute on the view's context
                        // and on the activity's, the colors a view draws by hand (the tip's bubble).
                        String attr = intent.getStringExtra("attr");
                        if (attr != null) {
                            for (Context themed : new Context[] {view.getContext(), activity}) {
                                android.util.TypedValue value = new android.util.TypedValue();
                                boolean found = themed.getTheme().resolveAttribute(Integer.decode(attr), value, true);
                                out.append("\n  attr ").append(attr).append(themed == activity ? " on the activity=" : " on the view=")
                                        .append(!found ? "unset" : value.type >= android.util.TypedValue.TYPE_FIRST_COLOR_INT
                                                && value.type <= android.util.TypedValue.TYPE_LAST_COLOR_INT
                                                ? Integer.toHexString(value.data)
                                                : value.resourceId != 0 ? Integer.toHexString(themed.getColor(value.resourceId))
                                                : "type " + value.type);
                            }
                        }
                        java.util.ArrayDeque<android.view.View> queue = new java.util.ArrayDeque<>();
                        queue.add(view);
                        while (!queue.isEmpty()) {
                            android.view.View child = queue.removeFirst();
                            if (child instanceof android.widget.TextView) {
                                android.widget.TextView label = (android.widget.TextView) child;
                                if (text != null && label.getText().length() == 0) label.setText(text);
                                out.append("\n  text '").append(label.getText()).append("' color=")
                                        .append(Integer.toHexString(label.getCurrentTextColor()));
                            }
                            if (child instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) child;
                                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
                            }
                        }
                        view.setTag(tag);
                        frame.addView(view, new android.widget.FrameLayout.LayoutParams(
                                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                                android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.CENTER));
                        Log.i(TAG, out.toString());
                        break;
                    }
                    case "click": {
                        // Clicks one shown view by its id name (-e find bottom_tab_home), or by a
                        // content description regex (-e desc "^Profile$"), through performClick on
                        // its nearest clickable ancestor, so a scripted check moves between TikTok's
                        // tabs and sheets without a coordinate guess. More than one match is
                        // refused unless -e index picks one, and so is a match off screen.
                        String find = intent.getStringExtra("find");
                        String desc = intent.getStringExtra("desc");
                        if (find == null && desc == null) throw new IllegalArgumentException("-e find or -e desc is required");
                        java.util.regex.Pattern descPattern = desc == null ? null : java.util.regex.Pattern.compile(desc);
                        android.content.res.Resources resources = app.getResources();
                        List<android.view.View> matches = new ArrayList<>();
                        java.util.ArrayDeque<android.view.View> queue = new java.util.ArrayDeque<>(windowRoots());
                        while (!queue.isEmpty()) {
                            android.view.View view = queue.removeFirst();
                            if (!view.isShown()) continue;
                            boolean match = find != null ? find.equals(idName(view, resources))
                                    : view.getContentDescription() != null
                                            && descPattern.matcher(view.getContentDescription()).find();
                            android.graphics.Rect onScreen = new android.graphics.Rect();
                            if (match && view.getGlobalVisibleRect(onScreen) && !onScreen.isEmpty()) matches.add(view);
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
                            }
                        }
                        String indexText = intent.getStringExtra("index");
                        if (matches.isEmpty()) throw new IllegalStateException("no shown view matches");
                        if (indexText == null && matches.size() > 1) {
                            throw new IllegalStateException(matches.size() + " shown views match; pass -e index");
                        }
                        android.view.View target = matches.get(indexText == null ? 0 : Integer.parseInt(indexText));
                        android.view.View clickable = target;
                        while (clickable != null && !clickable.isClickable()) {
                            clickable = clickable.getParent() instanceof android.view.View
                                    ? (android.view.View) clickable.getParent() : null;
                        }
                        if (clickable == null) throw new IllegalStateException("nothing clickable holds the match");
                        int[] where = new int[2];
                        clickable.getLocationOnScreen(where);
                        // -e touch true: a press and release at the match's center through its own
                        // window instead of performClick. Some rows answer performClick with true
                        // and open nothing; a touch opens them.
                        if ("true".equals(intent.getStringExtra("touch"))) {
                            int[] inWindow = new int[2];
                            target.getLocationInWindow(inWindow);
                            tap(target.getRootView(), inWindow[0] + target.getWidth() / 2f, inWindow[1] + target.getHeight() / 2f);
                            Log.i(TAG, "ok click " + idName(clickable, resources) + " at " + where[0] + ',' + where[1]
                                    + " size " + clickable.getWidth() + 'x' + clickable.getHeight() + " touched="
                                    + idName(target, resources));
                            break;
                        }
                        boolean handled = clickable.performClick();
                        Log.i(TAG, "ok click " + idName(clickable, resources) + " at " + where[0] + ',' + where[1]
                                + " size " + clickable.getWidth() + 'x' + clickable.getHeight() + " handled=" + handled);
                        break;
                    }
                    case "a11y": {
                        // What a screen reader is handed for one shown view (-e find <id name>): the
                        // node TikTok's and Hushfeed's accessibility delegates build for the view, its
                        // nearest clickable ancestor and every clickable view inside it, with each
                        // action's label. TalkBack reads a click action's label as "Double-tap to
                        // <label>", so this checks a renamed click without turning TalkBack on.
                        String find = intent.getStringExtra("find");
                        if (find == null) throw new IllegalArgumentException("-e find is required");
                        android.content.res.Resources resources = app.getResources();
                        List<android.view.View> matches = new ArrayList<>();
                        java.util.ArrayDeque<android.view.View> queue = new java.util.ArrayDeque<>(windowRoots());
                        while (!queue.isEmpty()) {
                            android.view.View view = queue.removeFirst();
                            if (!view.isShown()) continue;
                            android.graphics.Rect onScreen = new android.graphics.Rect();
                            if (find.equals(idName(view, resources)) && view.getGlobalVisibleRect(onScreen)
                                    && !onScreen.isEmpty()) {
                                matches.add(view);
                            }
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
                            }
                        }
                        if (matches.isEmpty()) throw new IllegalStateException("no shown view matches");
                        StringBuilder out = new StringBuilder();
                        for (android.view.View match : matches) {
                            int[] where = new int[2];
                            match.getLocationOnScreen(where);
                            out.append("\nmatch at=").append(where[0]).append(',').append(where[1]);
                            List<android.view.View> nodes = new ArrayList<>();
                            android.view.View up = match;
                            while (up != null && !up.isClickable()) {
                                up = up.getParent() instanceof android.view.View ? (android.view.View) up.getParent() : null;
                            }
                            if (up != null && up != match) nodes.add(up);
                            java.util.ArrayDeque<android.view.View> inside = new java.util.ArrayDeque<>();
                            inside.add(match);
                            while (!inside.isEmpty()) {
                                android.view.View view = inside.removeFirst();
                                if (view == match || view.isClickable()) nodes.add(view);
                                if (view instanceof android.view.ViewGroup) {
                                    android.view.ViewGroup group = (android.view.ViewGroup) view;
                                    for (int i = 0; i < group.getChildCount(); i++) inside.add(group.getChildAt(i));
                                }
                            }
                            for (android.view.View view : nodes) {
                                android.view.accessibility.AccessibilityNodeInfo info = view.createAccessibilityNodeInfo();
                                android.view.View.AccessibilityDelegate delegate = view.getAccessibilityDelegate();
                                out.append("\n  ").append(idName(view, resources))
                                        .append(" is=").append(view.getClass().getSimpleName())
                                        .append(" clickable=").append(view.isClickable())
                                        .append(" desc=\"").append(info.getContentDescription())
                                        .append("\" text=\"").append(info.getText())
                                        .append("\" delegate=").append(delegate == null ? "none" : delegate.getClass().getName())
                                        .append(" actions=[");
                                for (android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction labelled : info.getActionList()) {
                                    out.append(labelled.getId());
                                    if (labelled.getLabel() != null) out.append(":\"").append(labelled.getLabel()).append('"');
                                    out.append(' ');
                                }
                                out.append(']');
                                info.recycle();
                            }
                        }
                        Log.i(TAG, "ok a11y" + out);
                        break;
                    }
                    case "edittext": {
                        // Reads the focused text field (or the only shown one) with every character
                        // outside printable ASCII written as U+XXXX, so a check can see what a field
                        // holds without an IME (#320's bio round trip). -e append 200b,200c adds
                        // those code points (hex, comma separated) at the end; -e strip true removes
                        // every zero-width character. Both go through setText, so the screen's own
                        // TextWatchers see the change the way they see typing.
                        android.widget.EditText focused = null;
                        List<android.widget.EditText> shown = new ArrayList<>();
                        java.util.ArrayDeque<android.view.View> queue = new java.util.ArrayDeque<>(windowRoots());
                        while (!queue.isEmpty()) {
                            android.view.View view = queue.removeFirst();
                            if (!view.isShown()) continue;
                            if (view instanceof android.widget.EditText) {
                                shown.add((android.widget.EditText) view);
                                if (view.isFocused()) focused = (android.widget.EditText) view;
                            }
                            if (view instanceof android.view.ViewGroup) {
                                android.view.ViewGroup group = (android.view.ViewGroup) view;
                                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
                            }
                        }
                        if (focused == null && shown.size() == 1) focused = shown.get(0);
                        if (focused == null) throw new IllegalStateException(shown.size() + " shown text fields, none focused");
                        String before = String.valueOf(focused.getText());
                        String after = before;
                        String append = intent.getStringExtra("append");
                        if (append != null) {
                            StringBuilder added = new StringBuilder(before);
                            for (String part : append.split(",")) {
                                if (!part.trim().isEmpty()) added.appendCodePoint(Integer.parseInt(part.trim(), 16));
                            }
                            after = added.toString();
                        }
                        if ("true".equals(intent.getStringExtra("strip"))) {
                            StringBuilder kept = new StringBuilder();
                            for (int i = 0; i < after.length(); ) {
                                int cp = after.codePointAt(i);
                                if (cp != 0x200B && cp != 0x200C && cp != 0x200D && cp != 0x2060 && cp != 0xFEFF) {
                                    kept.appendCodePoint(cp);
                                }
                                i += Character.charCount(cp);
                            }
                            after = kept.toString();
                        }
                        if (!after.equals(before)) {
                            focused.setText(after);
                            focused.setSelection(focused.length());
                        }
                        StringBuilder shownText = new StringBuilder();
                        String now = String.valueOf(focused.getText());
                        int zeroWidth = 0;
                        for (int i = 0; i < now.length(); ) {
                            int cp = now.codePointAt(i);
                            if (cp == 0x200B || cp == 0x200C || cp == 0x200D || cp == 0x2060 || cp == 0xFEFF) zeroWidth++;
                            if (cp >= 32 && cp < 127) shownText.append((char) cp);
                            else shownText.append(String.format(java.util.Locale.ROOT, "U+%04X ", cp));
                            i += Character.charCount(cp);
                        }
                        Log.i(TAG, "ok edittext " + idName(focused, app.getResources()) + " len=" + now.length()
                                + " zeroWidth=" + zeroWidth + " changed=" + !after.equals(before) + " [" + shownText + "]");
                        break;
                    }
                    case "themeattrs": {
                        // Which of TikTok's color attributes a window's theme still answers light
                        // where TikTok's dark app style, applied last with force, answers dark, and
                        // the styles that set each one (#159: Share over a LIVE room opened white).
                        // The activity in front and every window root, colors and style names only.
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        if (activity == null) throw new IllegalStateException("no current activity");
                        Method darkStyle = loader.loadClass("app.morphe.extension.tiktok.live.LivePanelTheme")
                                .getDeclaredMethod("darkAppTheme");
                        darkStyle.setAccessible(true);
                        int dark = (Integer) darkStyle.invoke(null);
                        android.content.res.Resources res = activity.getResources();
                        StringBuilder out = new StringBuilder("dark style ").append(styleName(res, dark))
                                .append(" night=").append(res.getConfiguration().uiMode
                                        & android.content.res.Configuration.UI_MODE_NIGHT_MASK).append('\n');
                        java.util.List<Context> contexts = new java.util.ArrayList<>();
                        contexts.add(activity);
                        for (android.view.View root : windowRoots()) {
                            contexts.add(root.getContext());
                            // The activity under a dialog, a LIVE room under its Share sheet.
                            for (Context under = root.getContext(); under instanceof android.content.ContextWrapper;
                                 under = ((android.content.ContextWrapper) under).getBaseContext()) {
                                if (under instanceof android.app.Activity && !contexts.contains(under)) contexts.add(under);
                            }
                        }
                        int limit = Integer.parseInt(intent.getStringExtra("limit") == null ? "25" : intent.getStringExtra("limit"));
                        for (Context themed : contexts) {
                            out.append("theme of ").append(contextChain(themed)).append(" night=")
                                    .append(themed.getResources().getConfiguration().uiMode
                                            & android.content.res.Configuration.UI_MODE_NIGHT_MASK).append('\n');
                            if (dark == 0) continue;
                            android.content.res.Resources.Theme theme = themed.getTheme();
                            android.content.res.Resources.Theme darkened = res.newTheme();
                            darkened.setTo(theme);
                            darkened.applyStyle(dark, true);
                            int base = attrBase(res);
                            int light = 0, shown = 0, misses = 0;
                            for (int entry = 0; misses < 64 && entry < 0x10000; entry++) {
                                int attr = base | entry;
                                String name;
                                try {
                                    name = res.getResourceEntryName(attr);
                                    misses = 0;
                                } catch (android.content.res.Resources.NotFoundException gap) {
                                    misses++;
                                    continue;
                                }
                                Integer now = themeColor(theme, res, attr);
                                Integer wanted = themeColor(darkened, res, attr);
                                if (now == null || wanted == null || now.equals(wanted)) continue;
                                if (luminance(now) < 0.6 || luminance(wanted) > 0.4 || (now >>> 24) < 0x80) continue;
                                light++;
                                if (shown++ >= limit) continue;
                                android.util.TypedValue source = new android.util.TypedValue();
                                theme.resolveAttribute(attr, source, false);
                                out.append("  ").append(name).append(' ').append(Integer.toHexString(now))
                                        .append(" dark=").append(Integer.toHexString(wanted)).append(" from ")
                                        .append(Build.VERSION.SDK_INT >= 29 ? styleName(res, source.sourceResourceId) : "?")
                                        .append('\n');
                            }
                            out.append("  ").append(light).append(" attributes light where the dark style is dark\n");
                        }
                        String text = out.toString();
                        int pieces = 0;
                        for (int at = 0; at < text.length(); at += 3000, pieces++) {
                            Log.i(TAG, "themeattrs[" + pieces + "] " + text.substring(at, Math.min(text.length(), at + 3000)));
                        }
                        Log.i(TAG, "ok themeattrs " + contexts.size() + " themes in " + pieces + " pieces");
                        break;
                    }
                    case "windowviews": {
                        // Dialogs and bottom sheets can live in a separate WindowManager root.
                        // TikTok 47.0.3's comment sheet leaves MainActivity's own content view
                        // empty while its dialog window is visible, so the ordinary views action
                        // cannot observe or verify its resource anchors. This emits the same
                        // technical-only fields for every root, without text or descriptions.
                        android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                                .getMethod("getActivity").invoke(null);
                        if (activity == null) throw new IllegalStateException("no current activity");
                        String find = intent.getStringExtra("find");
                        java.util.List<android.view.View> roots = windowRoots();
                        StringBuilder out = new StringBuilder();
                        for (int i = 0; i < roots.size(); i++) {
                            android.view.View root = roots.get(i);
                            out.append("root ").append(i).append(' ')
                                    .append(root.getClass().getSimpleName()).append('\n');
                            walkViews(root, 0, find, out, activity.getResources());
                        }
                        String text = out.toString();
                        int pieces = 0;
                        for (int at = 0; at < text.length(); at += 3000, pieces++) {
                            Log.i(TAG, "windowviews[" + pieces + "] "
                                    + text.substring(at, Math.min(text.length(), at + 3000)));
                        }
                        Log.i(TAG, "ok windowviews " + roots.size() + " roots "
                                + text.length() + " chars in " + pieces + " pieces");
                        break;
                    }
                    default:
                        throw new IllegalArgumentException("unknown action: " + action);
                }
            } catch (Throwable error) {
                Log.e(TAG, "failed " + action, error);
            }
        }

        /** Read-only 47.0.3 acceptance data. No comment text, ids or account data is emitted. */
        private void readLikeTargets(android.view.View view) throws Exception {
            if (view.isShown() && "ncu".equals(idName(view, view.getResources()))) {
                int[] position = new int[2];
                view.getLocationOnScreen(position);
                StringBuilder out = new StringBuilder("like-target at=").append(position[0])
                        .append(',').append(position[1]).append(" size=").append(view.getWidth())
                        .append('x').append(view.getHeight());
                android.view.ViewParent parent = view.getParent();
                boolean modelFound = false;
                while (parent instanceof android.view.View) {
                    android.view.View ancestor = (android.view.View) parent;
                    if (!modelFound) {
                        for (Field field : ancestor.getClass().getDeclaredFields()) {
                            if (!field.getType().getName().equals(
                                    "com.ss.android.ugc.aweme.comment.model.Comment")) continue;
                            field.setAccessible(true);
                            Object comment = field.get(ancestor);
                            if (comment != null) {
                                out.append(" liked=").append(comment.getClass()
                                        .getMethod("isUserDigged").invoke(comment));
                                modelFound = true;
                            }
                        }
                    }
                    android.view.TouchDelegate delegate = ancestor.getTouchDelegate();
                    if (delegate != null) {
                        ancestor.getLocationOnScreen(position);
                        out.append(" delegate=").append(delegate.getClass().getName())
                                .append(" hostAt=").append(position[0]).append(',').append(position[1]);
                        if (Build.VERSION.SDK_INT >= 29) {
                            android.view.accessibility.AccessibilityNodeInfo.TouchDelegateInfo info =
                                    delegate.getTouchDelegateInfo();
                            for (int i = 0; i < info.getRegionCount(); i++) {
                                out.append(" localArea=").append(info.getRegionAt(i));
                            }
                        }
                    }
                    parent = parent.getParent();
                }
                Log.i(TAG, out.toString());
            }
            if (view instanceof android.view.ViewGroup) {
                android.view.ViewGroup group = (android.view.ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) readLikeTargets(group.getChildAt(i));
            }
        }

        /** One press and release at a point, delivered the way the window would get it. */
        private static void dispatch(android.view.View decor, long down, long when, int action, float x, float y) {
            android.view.MotionEvent event = android.view.MotionEvent.obtain(down, when, action, x, y, 0);
            try {
                decor.dispatchTouchEvent(event);
            } finally {
                event.recycle();
            }
        }

        private static void tap(android.view.View decor, float x, float y) {
            long down = android.os.SystemClock.uptimeMillis();
            android.view.MotionEvent press = android.view.MotionEvent.obtain(
                    down, down, android.view.MotionEvent.ACTION_DOWN, x, y, 0);
            android.view.MotionEvent release = android.view.MotionEvent.obtain(
                    down, down + 30, android.view.MotionEvent.ACTION_UP, x, y, 0);
            try {
                decor.dispatchTouchEvent(press);
                decor.dispatchTouchEvent(release);
            } finally {
                press.recycle();
                release.recycle();
            }
        }

        private static void touch(android.view.View decor, long down, long at, int action, float x, float y) {
            android.view.MotionEvent event = android.view.MotionEvent.obtain(down, at, action, x, y, 0);
            try {
                decor.dispatchTouchEvent(event);
            } finally {
                event.recycle();
            }
        }

        private String required(Intent intent, String name) {
            String value = intent.getStringExtra(name);
            if (value == null) throw new IllegalArgumentException("-e " + name + " is required");
            return value;
        }

        /** A field's value as text, with arrays and maps of arrays spelled out rather than shown by identity. */
        private static String describeValue(Object value) {
            if (value instanceof Object[]) return java.util.Arrays.deepToString((Object[]) value);
            if (!(value instanceof java.util.Map)) return String.valueOf(value);
            StringBuilder out = new StringBuilder("{");
            for (java.util.Map.Entry<?, ?> entry : ((java.util.Map<?, ?>) value).entrySet()) {
                if (out.length() > 1) out.append(", ");
                out.append(describeValue(entry.getKey())).append('=').append(describeValue(entry.getValue()));
            }
            return out.append('}').toString();
        }

        /** One line for each shown view under x,y, from this view down: its class, id, bounds and background. */
        private static void describeBackgroundsAt(android.view.View view, int x, int y, int depth,
                StringBuilder out, android.content.res.Resources resources) {
            if (!view.isShown()) return;
            int[] where = new int[2];
            view.getLocationOnScreen(where);
            if (x < where[0] || y < where[1] || x >= where[0] + view.getWidth() || y >= where[1] + view.getHeight()) return;
            android.graphics.drawable.Drawable background = view.getBackground();
            out.append(depth).append(' ').append(view.getClass().getName())
                    .append(" id=").append(idName(view, resources))
                    .append(" at=").append(where[0]).append(',').append(where[1])
                    .append(" size=").append(view.getWidth()).append('x').append(view.getHeight())
                    .append(" bg=").append(describeDrawable(background, 0));
            if (view.getBackgroundTintList() != null) {
                out.append(" tint=").append(Integer.toHexString(view.getBackgroundTintList().getDefaultColor()));
            }
            if (view instanceof android.widget.ImageView) {
                android.widget.ImageView image = (android.widget.ImageView) view;
                android.graphics.drawable.Drawable source = image.getDrawable();
                out.append(" src=").append(describeDrawable(source, 0));
                if (source != null) {
                    out.append(' ').append(source.getIntrinsicWidth()).append('x').append(source.getIntrinsicHeight())
                            .append(' ').append(image.getScaleType());
                }
                // An icon class that paints a box of its own from a field (LIVE's LiveIconView)
                // shows no background: each Drawable field it holds, with its tint and filter.
                for (Class<?> type = view.getClass(); type != null && type != android.widget.ImageView.class; type = type.getSuperclass()) {
                    for (Field field : type.getDeclaredFields()) {
                        if (java.lang.reflect.Modifier.isStatic(field.getModifiers())
                                || !android.graphics.drawable.Drawable.class.isAssignableFrom(field.getType())) continue;
                        try {
                            field.setAccessible(true);
                            android.graphics.drawable.Drawable held = (android.graphics.drawable.Drawable) field.get(view);
                            out.append(" field ").append(type.getSimpleName()).append('.').append(field.getName())
                                    .append('=').append(describeDrawable(held, 0));
                            if (held != null) {
                                out.append(" class=").append(held.getClass().getName());
                                if (held.getColorFilter() != null) out.append(" filter=").append(held.getColorFilter().getClass().getSimpleName());
                                if (android.os.Build.VERSION.SDK_INT >= 29 && held instanceof android.graphics.drawable.ColorStateListDrawable) {
                                    out.append(" csl=#").append(Integer.toHexString(((android.graphics.drawable.ColorStateListDrawable) held)
                                            .getColorStateList().getDefaultColor()));
                                }
                            }
                        } catch (ReflectiveOperationException | RuntimeException failure) {
                            out.append(" field ").append(field.getName()).append("=?");
                        }
                    }
                }
            }
            if (view.getAlpha() < 1f) out.append(" alpha=").append(view.getAlpha());
            // What this view and everything under it paints at the point, drawn again into a
            // single pixel: the deepest view that gives the colour while its children don't is
            // the one painting it, background or onDraw. A hardware bitmap can't be drawn this
            // way and says so.
            // Both draws below render in the view's scrolled content space, so the point moves
            // with its scroll (0 for TikTok's frames, not for a ScrollView).
            int contentX = x - where[0] + view.getScrollX();
            int contentY = y - where[1] + view.getScrollY();
            out.append(" draws=").append(drawnAt(view, contentX, contentY));
            out.append('\n');
            if (view instanceof android.view.ViewGroup) {
                android.view.ViewGroup group = (android.view.ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    android.view.View child = group.getChildAt(i);
                    describeBackgroundsAt(child, x, y, depth + 1, out, resources);
                    // A child whose bounds miss the point can still paint it: a scale or a
                    // translation moves its drawing, and an unclipped parent lets it draw past its
                    // edge. Drawn the way its parent draws it, transform and clip included.
                    int[] at = new int[2];
                    child.getLocationOnScreen(at);
                    boolean inside = x >= at[0] && y >= at[1] && x < at[0] + child.getWidth() && y < at[1] + child.getHeight();
                    if (inside || !child.isShown()) continue;
                    String paints = drawnThrough(group, child, contentX, contentY);
                    if ("0".equals(paints)) continue;
                    out.append(depth + 1).append(' ').append(child.getClass().getName())
                            .append(" id=").append(idName(child, resources))
                            .append(" at=").append(at[0]).append(',').append(at[1])
                            .append(" size=").append(child.getWidth()).append('x').append(child.getHeight())
                            .append(" bg=").append(describeDrawable(child.getBackground(), 0))
                            .append(" outside draws=").append(paints).append('\n');
                }
            }
        }

        /** The colour {@code child} paints at a point in {@code group}'s coordinates when the group draws it. */
        private static String drawnThrough(android.view.ViewGroup group, android.view.View child, int x, int y) {
            try {
                java.lang.reflect.Method drawChild = android.view.ViewGroup.class.getDeclaredMethod("drawChild",
                        android.graphics.Canvas.class, android.view.View.class, long.class);
                drawChild.setAccessible(true);
                android.graphics.Bitmap pixel = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888);
                android.graphics.Canvas canvas = new android.graphics.Canvas(pixel);
                canvas.translate(-x, -y);
                drawChild.invoke(group, canvas, child, group.getDrawingTime());
                int color = pixel.getPixel(0, 0);
                pixel.recycle();
                return Integer.toHexString(color);
            } catch (Throwable error) {
                return error.getClass().getSimpleName();
            }
        }

        /** The colour a view draws at a point in its own coordinates, or why it couldn't be drawn. */
        private static String drawnAt(android.view.View view, int x, int y) {
            try {
                android.graphics.Bitmap pixel = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888);
                android.graphics.Canvas canvas = new android.graphics.Canvas(pixel);
                canvas.translate(-x, -y);
                view.draw(canvas);
                int color = pixel.getPixel(0, 0);
                pixel.recycle();
                return Integer.toHexString(color);
            } catch (Throwable error) {
                return error.getClass().getSimpleName();
            }
        }

        /** A drawable's class and whatever colour it will say, layers and states included. */
        private static String describeDrawable(android.graphics.drawable.Drawable drawable, int depth) {
            if (drawable == null) return "none";
            StringBuilder out = new StringBuilder(drawable.getClass().getSimpleName());
            if (drawable instanceof android.graphics.drawable.ColorDrawable) {
                out.append('#').append(Integer.toHexString(((android.graphics.drawable.ColorDrawable) drawable).getColor()));
            } else if (drawable instanceof android.graphics.drawable.GradientDrawable) {
                android.graphics.drawable.GradientDrawable gradient = (android.graphics.drawable.GradientDrawable) drawable;
                android.content.res.ColorStateList colors = gradient.getColor();
                out.append('#').append(colors == null ? "none" : Integer.toHexString(colors.getDefaultColor()));
                int[] stops = android.os.Build.VERSION.SDK_INT >= 24 ? gradient.getColors() : null;
                if (stops != null) {
                    out.append(" stops=");
                    for (int i = 0; i < stops.length; i++) out.append(i == 0 ? "" : "/").append(Integer.toHexString(stops[i]));
                    out.append(' ').append(gradient.getOrientation()).append(" alpha=").append(gradient.getAlpha());
                }
            } else if (drawable.getClass().getSimpleName().equals("BarShade")) {
                try {
                    java.lang.reflect.Method color = drawable.getClass().getDeclaredMethod("color");
                    color.setAccessible(true);
                    out.append(" paints=").append(Integer.toHexString((Integer) color.invoke(drawable)));
                } catch (ReflectiveOperationException e) {
                    out.append(" paints=?");
                }
            } else if (drawable instanceof android.graphics.drawable.LayerDrawable && depth < 3) {
                android.graphics.drawable.LayerDrawable layers = (android.graphics.drawable.LayerDrawable) drawable;
                out.append('[');
                for (int i = 0; i < layers.getNumberOfLayers(); i++) {
                    out.append(i == 0 ? "" : ", ").append(describeDrawable(layers.getDrawable(i), depth + 1));
                }
                out.append(']');
            } else if (drawable instanceof android.graphics.drawable.DrawableContainer && depth < 3) {
                out.append('{').append(describeDrawable(drawable.getCurrent(), depth + 1)).append('}');
            } else {
                // Material and TikTok's own shape drawables keep the fill behind a getter.
                for (String getter : new String[]{"getFillColor", "getColor", "getBackgroundColor"}) {
                    try {
                        Object value = drawable.getClass().getMethod(getter).invoke(drawable);
                        if (value instanceof android.content.res.ColorStateList) {
                            value = ((android.content.res.ColorStateList) value).getDefaultColor();
                        }
                        if (value instanceof Integer) {
                            out.append(' ').append(getter).append("=#").append(Integer.toHexString((Integer) value));
                            break;
                        }
                    } catch (ReflectiveOperationException | RuntimeException ignored) {
                        // Not this getter.
                    }
                }
            }
            return out.toString();
        }

        /** A view's own opacity and visibility, and whether a running animation is about to change them. */
        private static String opacity(android.view.View view) {
            return "alpha=" + view.getAlpha() + " vis=" + view.getVisibility()
                    + (view.getAnimation() != null ? " animating" : "")
                    + (view.hasTransientState() ? " transient" : "");
        }

        /** Alpha to two places and visibility as V, I or G, for lines that list many views. */
        private static String shortOpacity(android.view.View view) {
            int visibility = view.getVisibility();
            return String.format(java.util.Locale.US, "%.2f%s", view.getAlpha(),
                    visibility == android.view.View.VISIBLE ? "V" : visibility == android.view.View.INVISIBLE ? "I" : "G");
        }

        /** The first view with {@code id} under {@code root} whose top left corner is on the screen. */
        private static android.view.View onScreen(android.view.View root, int id, android.content.res.Resources resources) {
            if (id == 0) return null;
            android.util.DisplayMetrics screen = resources.getDisplayMetrics();
            java.util.ArrayDeque<android.view.View> pending = new java.util.ArrayDeque<>();
            pending.add(root);
            int[] where = new int[2];
            while (!pending.isEmpty()) {
                android.view.View view = pending.removeFirst();
                if (view.getId() == id) {
                    view.getLocationOnScreen(where);
                    if (where[0] >= 0 && where[0] < screen.widthPixels && where[1] >= 0 && where[1] < screen.heightPixels) {
                        return view;
                    }
                }
                if (view instanceof android.view.ViewGroup) {
                    android.view.ViewGroup group = (android.view.ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) pending.add(group.getChildAt(i));
                }
            }
            return null;
        }

        /** A view for the liveroom action: class, id, place on screen and top padding. */
        private static String liveRoomView(android.view.View view, android.content.res.Resources resources) {
            int[] at = new int[2];
            view.getLocationInWindow(at);
            return view.getClass().getSimpleName() + " id=" + (resources == null ? view.getId() : idName(view, resources))
                    + " at=" + at[0] + "," + at[1] + " h=" + view.getHeight() + " padTop=" + view.getPaddingTop()
                    + " attached=" + view.isAttachedToWindow();
        }

        /** A style's id and entry name for the themeattrs action. */
        private static String styleName(android.content.res.Resources resources, int style) {
            if (style == 0) return "0";
            try {
                return "0x" + Integer.toHexString(style) + "/" + resources.getResourceEntryName(style);
            } catch (android.content.res.Resources.NotFoundException missing) {
                return "0x" + Integer.toHexString(style);
            }
        }

        /** The context classes from a view's context down to the base. */
        private static String contextChain(Context context) {
            StringBuilder out = new StringBuilder();
            for (int depth = 0; context != null && depth < 6; depth++) {
                if (depth > 0) out.append(" > ");
                out.append(context.getClass().getName());
                context = context instanceof android.content.ContextWrapper ? ((android.content.ContextWrapper) context).getBaseContext() : null;
            }
            return out.toString();
        }

        /** The package part and type of TikTok's attribute ids, found from a type named attr. */
        private static int attrBase(android.content.res.Resources resources) {
            for (int type = 1; type < 0x40; type++) {
                int base = 0x7f000000 | (type << 16);
                try {
                    if ("attr".equals(resources.getResourceTypeName(base))) return base;
                } catch (android.content.res.Resources.NotFoundException missing) {
                    // Not this type, or its first entry is gone.
                }
            }
            throw new IllegalStateException("no attr type");
        }

        /** The color a theme gives an attribute, through a color state list's default, or null. */
        private static Integer themeColor(android.content.res.Resources.Theme theme,
                                          android.content.res.Resources resources, int attr) {
            android.util.TypedValue value = new android.util.TypedValue();
            if (!theme.resolveAttribute(attr, value, true)) return null;
            if (value.type >= android.util.TypedValue.TYPE_FIRST_COLOR_INT
                    && value.type <= android.util.TypedValue.TYPE_LAST_COLOR_INT) {
                return value.data;
            }
            if (value.resourceId == 0) return null;
            try {
                if (!"color".equals(resources.getResourceTypeName(value.resourceId))) return null;
                return resources.getColorStateList(value.resourceId, theme).getDefaultColor();
            } catch (RuntimeException notColor) {
                return null;
            }
        }

        /** Relative luminance of a color, 0 for black to 1 for white, ignoring alpha. */
        private static double luminance(int color) {
            return (0.2126 * ((color >> 16) & 0xff) + 0.7152 * ((color >> 8) & 0xff) + 0.0722 * (color & 0xff)) / 255.0;
        }

        /** The resource entry name of a view's id, the raw number for an id without one. */
        private static String idName(android.view.View view, android.content.res.Resources resources) {
            int id = view.getId();
            if (id == android.view.View.NO_ID) return null;
            try {
                return resources.getResourceEntryName(id);
            } catch (android.content.res.Resources.NotFoundException missing) {
                return "0x" + Integer.toHexString(id);
            }
        }

        private static void walkTextViews(android.view.View view, int depth, StringBuilder out,
                android.content.res.Resources resources) {
            if (view instanceof android.widget.TextView && view.isShown()
                    && ((android.widget.TextView) view).getText() != null
                    && ((android.widget.TextView) view).getText().length() > 0) {
                int[] where = new int[2];
                view.getLocationOnScreen(where);
                StringBuilder chain = new StringBuilder();
                for (Class<?> c = view.getClass(); c != null && !c.getName().startsWith("android."); c = c.getSuperclass()) {
                    if (chain.length() > 0) chain.append('>');
                    chain.append(c.getSimpleName());
                }
                String id = idName(view, resources);
                android.view.ViewParent parent = view.getParent();
                String parentName = parent instanceof android.view.View
                        ? String.valueOf(idName((android.view.View) parent, resources)) + '/' + parent.getClass().getSimpleName()
                        : "none";
                out.append(depth).append(' ').append(chain)
                        .append(" id=").append(id)
                        .append(" at=").append(where[0]).append(',').append(where[1])
                        .append(" size=").append(view.getWidth()).append('x').append(view.getHeight())
                        .append(" textLength=").append(((android.widget.TextView) view).getText().length())
                        .append(" textSizePx=").append((int) ((android.widget.TextView) view).getTextSize())
                        .append(" textSizeSp=").append(textSp(view, ((android.widget.TextView) view).getTextSize()))
                        .append(" parent=").append(parentName)
                        .append('\n');
            }
            if (view instanceof android.view.ViewGroup) {
                android.view.ViewGroup group = (android.view.ViewGroup) view;
                for (int i = 0, count = group.getChildCount(); i < count; i++) {
                    walkTextViews(group.getChildAt(i), depth + 1, out, resources);
                }
            }
        }

        /**
         * Every view in the tree whose class carries both badge setters, which on 46.2.3 and
         * 47.0.3 is the bottom tab icon and nothing else. The answer is cached per class: the
         * tree holds thousands of views and a failed getMethod is an exception each.
         */
        private static void collectTabIcons(android.view.View view, List<android.view.View> icons,
                Map<Class<?>, Boolean> known) {
            Class<?> type = view.getClass();
            Boolean icon = known.get(type);
            if (icon == null) {
                try {
                    type.getMethod("setCountDotVisibility", int.class);
                    type.getMethod("setTabDotVisibility", int.class);
                    icon = true;
                } catch (NoSuchMethodException missing) {
                    icon = false;
                }
                known.put(type, icon);
            }
            if (icon) icons.add(view);
            if (view instanceof android.view.ViewGroup) {
                android.view.ViewGroup group = (android.view.ViewGroup) view;
                for (int i = 0, count = group.getChildCount(); i < count; i++) {
                    collectTabIcons(group.getChildAt(i), icons, known);
                }
            }
        }

        /** "getter=visibility" for one badge view, with its text when it is a TextView. */
        private static String badgeState(android.view.View icon, String getter) {
            try {
                Object badge = icon.getClass().getMethod(getter).invoke(icon);
                if (!(badge instanceof android.view.View)) return getter + "=none";
                android.view.View view = (android.view.View) badge;
                String state = getter + "=" + view.getVisibility();
                if (view instanceof android.widget.TextView) {
                    state += "(" + ((android.widget.TextView) view).getText() + ")";
                }
                return state;
            } catch (Exception error) {
                return getter + "=" + error.getClass().getSimpleName();
            }
        }

        private static void topViews(android.view.View view, int depth, int below, int width, StringBuilder out,
                android.content.res.Resources resources) {
            if (view.getVisibility() == android.view.View.GONE) return;
            int[] where = new int[2];
            view.getLocationOnScreen(where);
            if (where[1] < below && view.getWidth() * 10 >= width * 8) {
                out.append(depth).append(' ').append(view.getClass().getName())
                        .append(" id=").append(idName(view, resources))
                        .append(" vis=").append(view.getVisibility())
                        .append(" at=").append(where[0]).append(',').append(where[1])
                        .append(" size=").append(view.getWidth()).append('x').append(view.getHeight())
                        .append(" padTop=").append(view.getPaddingTop())
                        .append(" ty=").append(view.getTranslationY())
                        .append(" alpha=").append(view.getAlpha())
                        .append(" bg=").append(describeDrawable(view.getBackground(), 0));
                if (view instanceof android.widget.ImageView) {
                    out.append(" img=").append(describeDrawable(((android.widget.ImageView) view).getDrawable(), 0));
                }
                out.append('\n');
            }
            if (view instanceof android.view.ViewGroup && depth < 30) {
                android.view.ViewGroup group = (android.view.ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    topViews(group.getChildAt(i), depth + 1, below, width, out, resources);
                }
            }
        }

        /** Each player on screen with its surfaces and its cover still, for fillframes. */
        private static void describePlayers(android.view.View view, int windowHeight, int playerId, int coverId,
                StringBuilder out) {
            if (view.getId() == playerId && view.getVisibility() == android.view.View.VISIBLE) {
                float[] span = windowSpan(view);
                if (span[1] <= 0f || span[0] >= windowHeight) return;
                out.append("\n P").append(Integer.toHexString(System.identityHashCode(view)));
                describeFrame(view, span, out);
                if (view instanceof android.view.ViewGroup) {
                    android.view.ViewGroup group = (android.view.ViewGroup) view;
                    for (int i = 0, count = group.getChildCount(); i < count; i++) {
                        android.view.View surface = group.getChildAt(i);
                        if (!(surface instanceof android.view.SurfaceView) && !(surface instanceof android.view.TextureView)) {
                            continue;
                        }
                        out.append(" | ").append(surface instanceof android.view.SurfaceView ? "S" : "T")
                                .append(Integer.toHexString(System.identityHashCode(surface)));
                        describeFrame(surface, windowSpan(surface), out);
                        if (surface instanceof android.view.TextureView) {
                            android.graphics.Matrix content = ((android.view.TextureView) surface).getTransform(null);
                            if (!content.isIdentity()) {
                                float[] values = new float[9];
                                content.getValues(values);
                                out.append(" tx=").append(values[android.graphics.Matrix.MSCALE_Y])
                                        .append('@').append(values[android.graphics.Matrix.MTRANS_Y]);
                            }
                        }
                    }
                }
                android.view.ViewParent space = view.getParent();
                if (coverId != 0 && space instanceof android.view.ViewGroup) {
                    android.view.View cover = ((android.view.ViewGroup) space).findViewById(coverId);
                    if (cover != null) {
                        out.append(" | C");
                        describeFrame(cover, windowSpan(cover), out);
                    }
                }
                return;
            }
            if (view instanceof android.view.ViewGroup) {
                android.view.ViewGroup group = (android.view.ViewGroup) view;
                for (int i = 0, count = group.getChildCount(); i < count; i++) {
                    describePlayers(group.getChildAt(i), windowHeight, playerId, coverId, out);
                }
            }
        }

        private static void describeFrame(android.view.View view, float[] span, StringBuilder out) {
            out.append(" y=").append(Math.round(span[0])).append("..").append(Math.round(span[1]))
                    .append(" h=").append(view.getHeight())
                    .append(" s=").append(view.getScaleY())
                    .append(" pv=").append(view.getPivotY())
                    .append(" ty=").append(view.getTranslationY());
            if (view.getVisibility() != android.view.View.VISIBLE) out.append(" vis=").append(view.getVisibility());
            if (view.getAlpha() != 1f) out.append(" a=").append(view.getAlpha());
        }

        /** Where the top and bottom edges of {@code view} land in its window, every transform applied. */
        private static float[] windowSpan(android.view.View view) {
            float[] points = {0f, 0f, 0f, view.getHeight()};
            android.view.View at = view;
            while (true) {
                android.graphics.Matrix matrix = at.getMatrix();
                if (!matrix.isIdentity()) matrix.mapPoints(points);
                points[1] += at.getTop();
                points[3] += at.getTop();
                android.view.ViewParent parent = at.getParent();
                if (!(parent instanceof android.view.View)) break;
                at = (android.view.View) parent;
                points[1] -= at.getScrollY();
                points[3] -= at.getScrollY();
            }
            return new float[]{points[1], points[3]};
        }

        private static void walkViews(android.view.View view, int depth, String find, StringBuilder out,
                android.content.res.Resources resources) {
            String name = idName(view, resources);
            boolean print = find == null ? name != null : find.equals(name);
            if (print) {
                int[] where = new int[2];
                view.getLocationOnScreen(where);
                // The obfuscated class says nothing; the first framework class above it says
                // whether this is an ImageView, a TextView or a plain ViewGroup.
                Class<?> framework = view.getClass();
                while (framework != null && !framework.getName().startsWith("android.")) {
                    framework = framework.getSuperclass();
                }
                out.append(depth).append(' ').append(view.getClass().getSimpleName())
                        .append(" is=").append(framework == null ? "?" : framework.getSimpleName())
                        .append(" id=").append(name)
                        .append(" vis=").append(view.getVisibility())
                        .append(" at=").append(where[0]).append(',').append(where[1])
                        .append(" size=").append(view.getWidth()).append('x').append(view.getHeight())
                        .append(" scale=").append(view.getScaleX());
                appendLayoutInfo(view, out);
                if (find != null) {
                    out.append(" shown=").append(view.isShown())
                            .append(" clickable=").append(view.isClickable())
                            .append(" a11y=").append(view.getImportantForAccessibility());
                    out.append(" under=");
                    android.view.ViewParent parent = view.getParent();
                    while (parent instanceof android.view.View) {
                        android.view.View ancestor = (android.view.View) parent;
                        String above = idName(ancestor, resources);
                        out.append(above == null ? ancestor.getClass().getSimpleName() : above)
                                .append("(vis=").append(ancestor.getVisibility())
                                .append(",a11y=").append(ancestor.getImportantForAccessibility())
                                .append(") < ");
                        parent = parent.getParent();
                    }
                }
                out.append('\n');
                if (find != null && view instanceof android.view.ViewGroup) {
                    appendLayoutChildren((android.view.ViewGroup) view, 0, out, resources);
                }
            }
            if (view instanceof android.view.ViewGroup) {
                android.view.ViewGroup group = (android.view.ViewGroup) view;
                for (int i = 0, count = group.getChildCount(); i < count; i++) {
                    walkViews(group.getChildAt(i), depth + 1, find, out, resources);
                }
            }
        }

        private static void appendLayoutInfo(android.view.View view, StringBuilder out) {
            android.view.ViewGroup.LayoutParams params = view.getLayoutParams();
            if (params != null) {
                out.append(" lp=").append(params.width).append('x').append(params.height);
                if (params instanceof android.widget.LinearLayout.LayoutParams) {
                    out.append(" weight=").append(((android.widget.LinearLayout.LayoutParams) params).weight);
                }
                if (params instanceof android.view.ViewGroup.MarginLayoutParams) {
                    android.view.ViewGroup.MarginLayoutParams margins =
                            (android.view.ViewGroup.MarginLayoutParams) params;
                    out.append(" margins=").append(margins.leftMargin).append(',')
                            .append(margins.topMargin).append(',').append(margins.rightMargin)
                            .append(',').append(margins.bottomMargin);
                }
            }
            if (view instanceof android.widget.LinearLayout) {
                out.append(" orientation=").append(((android.widget.LinearLayout) view).getOrientation());
            }
        }

        private static void appendLayoutChildren(android.view.ViewGroup parent, int depth,
                StringBuilder out, android.content.res.Resources resources) {
            for (int i = 0; i < parent.getChildCount(); i++) {
                android.view.View child = parent.getChildAt(i);
                out.append(" child ").append(depth).append('.').append(i).append(' ')
                        .append(child.getClass().getSimpleName()).append(" id=")
                        .append(idName(child, resources)).append(" vis=").append(child.getVisibility()).append(" size=")
                        .append(child.getWidth()).append('x').append(child.getHeight())
                        // A video surface carries no id, and See-through status bar grows it.
                        .append(" top=").append(child.getTop()).append(" scale=").append(child.getScaleY())
                        // A scaled surface grows about its pivot; a moved one shows where it went.
                        .append(" pivot=").append(child.getPivotX()).append(',').append(child.getPivotY())
                        .append(" shift=").append(child.getTranslationX()).append(',').append(child.getTranslationY());
                appendLayoutInfo(child, out);
                out.append('\n');
                if (depth < 2 && child instanceof android.view.ViewGroup) {
                    appendLayoutChildren((android.view.ViewGroup) child, depth + 1, out, resources);
                }
            }
        }

        /** A field by name anywhere up the class chain, or null. */
        private static Object fieldValue(Object target, String name) {
            for (Class<?> type = target.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
                try {
                    Field field = type.getDeclaredField(name);
                    field.setAccessible(true);
                    return field.get(target);
                } catch (NoSuchFieldException next) {
                    // keep climbing
                } catch (IllegalAccessException refused) {
                    return null;
                }
            }
            return null;
        }

        /**
         * The status, content type and start of a LIVE address: the FLV header, then the first
         * video and audio tags' leading bytes (codec 7 is H.264, 12 and the 0x80 bit are HEVC).
         */
        private static String streamHead(String address) {
            java.net.HttpURLConnection connection = null;
            try {
                connection = (java.net.HttpURLConnection) new java.net.URL(address).openConnection();
                connection.setConnectTimeout(10_000);
                connection.setReadTimeout(15_000);
                connection.setRequestProperty("Accept-Encoding", "identity");
                StringBuilder out = new StringBuilder();
                out.append("status=").append(connection.getResponseCode())
                        .append(" type=").append(connection.getContentType());
                java.io.DataInputStream in = new java.io.DataInputStream(connection.getInputStream());
                byte[] header = new byte[9];
                in.readFully(header);
                if (header[0] != 'F' || header[1] != 'L' || header[2] != 'V') {
                    out.append(" notFlv=");
                    for (byte b : header) out.append(String.format("%02x", b));
                    return out.toString();
                }
                out.append(" flvFlags=").append(header[4]);
                in.skipBytes(Math.max(0, (((header[5] & 0xFF) << 24) | ((header[6] & 0xFF) << 16)
                        | ((header[7] & 0xFF) << 8) | (header[8] & 0xFF)) - 9));
                boolean video = false, audio = false;
                for (int tags = 0; tags < 40 && !(video && audio); tags++) {
                    byte[] tag = new byte[15];
                    in.readFully(tag);
                    int type = tag[4] & 0x1F;
                    int size = ((tag[5] & 0xFF) << 16) | ((tag[6] & 0xFF) << 8) | (tag[7] & 0xFF);
                    byte[] body = new byte[size];
                    in.readFully(body);
                    if (type == 9 && !video && size > 1) {
                        video = true;
                        int first = body[0] & 0xFF;
                        out.append(" video0=0x").append(Integer.toHexString(first))
                                .append(" codec=").append(first & 0x0F)
                                .append(" enhanced=").append((first & 0x80) != 0);
                        if ((first & 0x80) != 0 && size >= 5) {
                            out.append(" fourcc=").append(new String(body, 1, 4, java.nio.charset.StandardCharsets.US_ASCII));
                        }
                    } else if (type == 8 && !audio && size > 0) {
                        audio = true;
                        out.append(" audioFormat=").append((body[0] & 0xFF) >> 4);
                    } else if (type == 18) {
                        out.append(" meta=").append(size);
                    }
                }
                return out.toString();
            } catch (Throwable failure) {
                return "failed " + failure;
            } finally {
                if (connection != null) connection.disconnect();
            }
        }

        @SuppressWarnings("unchecked")
        /**
         * Text without invisible format characters. TikTok 47.1.4 wraps numbers in direction
         * marks, so "189 comments" and a comment's "3d" each start with one and a pattern
         * anchored at a digit never matched.
         */
        private static String withoutFormatMarks(String text) {
            return text.replaceAll("\\p{Cf}", "");
        }

        /**
         * A text size back in sp, the unit the size patches are set in. Pixels depend on the
         * phone's density (24 sp is 72 px at 3.0 and 67 px on a 450 dpi S22), so a check
         * written against pixels only passed on the screen it was written on.
         */
        private static long textSp(android.view.View view, float px) {
            android.util.DisplayMetrics metrics = view.getResources().getDisplayMetrics();
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                return Math.round(android.util.TypedValue.deriveDimension(android.util.TypedValue.COMPLEX_UNIT_SP, px, metrics));
            }
            return Math.round(px / metrics.scaledDensity);
        }

        /**
         * The resumed activity, from ActivityThread's records: Hushfeed's tracked activity stays
         * MainActivity while a LIVE room is in front, so a LIVE view or dialog built on it fails or
         * never shows. The tracked one when the records can't be read.
         */
        private static android.app.Activity resumedActivity(String action, ClassLoader loader) throws Exception {
            android.app.Activity activity = null;
            try {
                Class<?> threadClass = Class.forName("android.app.ActivityThread");
                Object thread = threadClass.getMethod("currentActivityThread").invoke(null);
                java.lang.reflect.Field records = threadClass.getDeclaredField("mActivities");
                records.setAccessible(true);
                for (Object record : ((java.util.Map<?, ?>) records.get(thread)).values()) {
                    java.lang.reflect.Field paused = record.getClass().getDeclaredField("paused");
                    paused.setAccessible(true);
                    if (paused.getBoolean(record)) continue;
                    java.lang.reflect.Field held = record.getClass().getDeclaredField("activity");
                    held.setAccessible(true);
                    activity = (android.app.Activity) held.get(record);
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                Log.w(TAG, action + ": no resumed activity from ActivityThread, using the tracked one: " + e);
            }
            if (activity == null) {
                activity = (android.app.Activity) loader.loadClass(UTILS).getMethod("getActivity").invoke(null);
            }
            if (activity == null) throw new IllegalStateException("no current activity");
            return activity;
        }

        private static java.util.List<android.view.View> windowRoots() throws Exception {
            Class<?> globalClass = Class.forName("android.view.WindowManagerGlobal");
            java.lang.reflect.Method getInstance = globalClass.getDeclaredMethod("getInstance");
            getInstance.setAccessible(true);
            Object global = getInstance.invoke(null);
            Object value;
            try {
                java.lang.reflect.Method getWindowViews =
                        globalClass.getDeclaredMethod("getWindowViews");
                getWindowViews.setAccessible(true);
                value = getWindowViews.invoke(global);
            } catch (NoSuchMethodException missingMethod) {
                java.lang.reflect.Field views = globalClass.getDeclaredField("mViews");
                views.setAccessible(true);
                value = views.get(global);
            }
            if (value instanceof java.util.List) {
                return (java.util.List<android.view.View>) value;
            }
            throw new IllegalStateException("WindowManagerGlobal returned no root list");
        }

        /** Per view class, its field holding a PagerAdapter, or none. Looked up once a class. */
        private final java.util.Map<Class<?>, Field[]> adapterFields = new java.util.HashMap<>();

        /**
         * The toppager watch: the report read on the main thread every 20 ms. The first read is
         * logged whole; after that only the lines that came (+) and went (-), with the uptime.
         */
        private void watchTopPager(long millis) {
            android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
            long end = android.os.SystemClock.uptimeMillis() + millis;
            java.util.List<String>[] last = new java.util.List[1];
            Runnable[] tick = new Runnable[1];
            tick[0] = () -> {
                java.util.List<String> now;
                try {
                    now = topPagerReport(false);
                } catch (Throwable throwable) {
                    now = java.util.Collections.singletonList("unreadable " + throwable);
                }
                long at = android.os.SystemClock.uptimeMillis();
                if (last[0] == null) {
                    for (String line : now) logLong("toppager@" + at + "   ", line);
                } else if (!now.equals(last[0])) {
                    for (String line : now) if (!last[0].contains(line)) logLong("toppager@" + at + " + ", line);
                    for (String line : last[0]) if (!now.contains(line)) logLong("toppager@" + at + " - ", line);
                }
                last[0] = now;
                if (android.os.SystemClock.uptimeMillis() < end) main.postDelayed(tick[0], 20L);
                else Log.i(TAG, "toppager watch done");
            };
            main.post(tick[0]);
        }

        /**
         * The toppager lines: every pager whose adapter keeps a fragment manager, which on TikTok's
         * home is the top tab pager. Deep adds the answers that call into TikTok (the adapter's
         * position method, its class gate, Hox), which the watch leaves out so it only reads fields.
         */
        private java.util.List<String> topPagerReport(boolean deep) throws Exception {
            Class<?> fragmentType = loader.loadClass("androidx.fragment.app.Fragment");
            Class<?> managerType = loader.loadClass("androidx.fragment.app.FragmentManager");
            Class<?> adapterType = loader.loadClass("androidx.viewpager.widget.PagerAdapter");
            java.util.List<String> lines = new java.util.ArrayList<>();
            java.util.List<android.view.View> feeds = new java.util.ArrayList<>();
            java.util.List<android.view.View> named = new java.util.ArrayList<>();
            java.util.Map<android.view.View, Object> pagers = new java.util.LinkedHashMap<>();
            java.util.ArrayDeque<android.view.View> queue =
                    new java.util.ArrayDeque<>(new java.util.ArrayList<>(windowRoots()));
            while (!queue.isEmpty()) {
                android.view.View view = queue.removeFirst();
                if (view.getClass().getName().endsWith("VerticalViewPager")) {
                    feeds.add(view);
                } else {
                    Object adapter = pagerAdapter(view, adapterType);
                    if (adapter != null) pagers.put(view, adapter);
                    else if ("viewpager".equals(idName(view, view.getResources()))) named.add(view);
                }
                if (view instanceof android.view.ViewGroup) {
                    android.view.ViewGroup group = (android.view.ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
                }
            }
            if (pagers.isEmpty()) lines.add("no pager with a fragment adapter");
            // A view named viewpager the lookup passed over: its classes and what its object
            // fields hold, so the next build can look in the right place.
            for (android.view.View view : named) {
                StringBuilder line = new StringBuilder("unmatched viewpager ").append(ref(view));
                for (Class<?> c = view.getClass(); c != null && c != android.view.ViewGroup.class
                        && c != android.view.View.class; c = c.getSuperclass()) {
                    line.append(" | ").append(c.getName()).append(" < ").append(c.getSuperclass().getName());
                    for (Field field : c.getDeclaredFields()) {
                        if (java.lang.reflect.Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                        try {
                            field.setAccessible(true);
                            Object value = field.get(view);
                            if (value == null) continue;
                            line.append(' ').append(field.getName()).append(':').append(field.getType().getName())
                                    .append('=').append(value.getClass().getName());
                            for (Class<?> up = value.getClass().getSuperclass(); up != null && up != Object.class; up = up.getSuperclass()) {
                                line.append('<').append(up.getName());
                            }
                        } catch (IllegalAccessException | RuntimeException unreadable) {
                            line.append(' ').append(field.getName()).append("=?");
                        }
                    }
                }
                lines.add(line.toString());
            }
            for (android.view.View feed : feeds) {
                lines.add("feed " + ref(feed) + " shown=" + feed.isShown() + " attached=" + feed.isAttachedToWindow());
            }
            java.util.List<Object> roots = new java.util.ArrayList<>(feeds);
            for (java.util.Map.Entry<android.view.View, Object> entry : pagers.entrySet()) {
                android.view.View pager = entry.getKey();
                Object adapter = entry.getValue();
                lines.add("pager " + ref(pager) + " shown=" + pager.isShown() + " current="
                        + callNoArg(pager, "getCurrentItem") + " width=" + pager.getWidth()
                        + " adapter=" + ref(adapter) + " count=" + callNoArg(adapter, "getCount"));
                // The pager's counters sit in the class whose field holds the adapter.
                Class<?> base = pager.getClass();
                for (Field field : adapterFields.get(pager.getClass())) {
                    if (field.get(pager) == adapter) base = field.getDeclaringClass();
                }
                lines.add(" pager ints" + ownFields(pager, base, true));
                for (Object item : itemRecords(pager)) lines.add(" item" + ownFields(item, item.getClass(), false));
                android.view.ViewGroup group = (android.view.ViewGroup) pager;
                for (int i = 0; i < group.getChildCount(); i++) {
                    android.view.View child = group.getChildAt(i);
                    lines.add(" child " + i + " " + where(child, pager, feeds));
                }
                // The adapter's own fields: its page models by tag and type, the fragment classes
                // it counts as its own, its manager and the rest by class and handle.
                java.util.List<?> models = java.util.Collections.emptyList();
                Object manager = null;
                for (Class<?> c = adapter.getClass(); c != null && c != adapterType; c = c.getSuperclass()) {
                    for (Field field : c.getDeclaredFields()) {
                        if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                        field.setAccessible(true);
                        Object value = field.get(adapter);
                        StringBuilder line = new StringBuilder(" adapter ").append(c.getSimpleName()).append('#')
                                .append(field.getName());
                        if (value instanceof java.util.Collection) {
                            java.util.List<?> items = new java.util.ArrayList<>((java.util.Collection<?>) value);
                            line.append(' ').append(ref(value)).append(" size=").append(items.size()).append(':');
                            boolean tagged = !items.isEmpty();
                            for (Object item : items) {
                                Object tag = item instanceof Class ? null : callNoArg(item, "tag");
                                if (item instanceof Class) {
                                    line.append(' ').append(((Class<?>) item).getName());
                                    tagged = false;
                                } else if (tag != null && !"?".equals(tag)) {
                                    line.append(' ').append(tag).append('/').append(callNoArg(item, "type"))
                                            .append('@').append(Integer.toHexString(System.identityHashCode(item)));
                                } else {
                                    line.append(' ').append(ref(item));
                                    tagged = false;
                                }
                            }
                            if (tagged && models.isEmpty()) models = items;
                        } else if (field.getType().isPrimitive()) {
                            line.append(' ').append(value);
                        } else {
                            line.append(' ').append(ref(value));
                            boolean managed = managerType.isInstance(value);
                            for (Class<?> up = value == null ? null : value.getClass().getSuperclass();
                                    up != null && up != Object.class; up = up.getSuperclass()) {
                                line.append('<').append(up.getName());
                                managed |= up.getName().endsWith("FragmentManager");
                            }
                            if (managed && manager == null) manager = value;
                        }
                        lines.add(line.toString());
                    }
                }
                java.util.Map<Object, String> fragments = manager == null
                        ? java.util.Collections.emptyMap() : reachableFragments(manager, fragmentType);
                roots.addAll(fragments.keySet());
                for (java.util.Map.Entry<Object, String> found : fragments.entrySet()) {
                    Object fragment = found.getKey();
                    StringBuilder line = new StringBuilder(" fragment ").append(ref(fragment))
                            .append(" via ").append(found.getValue());
                    for (Field field : fragmentType.getDeclaredFields()) {
                        if (field.getType() != android.view.View.class
                                || java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                        field.setAccessible(true);
                        line.append(" view ").append(field.getName()).append('=')
                                .append(where((android.view.View) field.get(fragment), pager, feeds));
                    }
                    lines.add(line.toString());
                    lines.add("  fields" + ownFields(fragment, fragmentType, false));
                    String shown = listPanelHints(fragment);
                    if (!shown.isEmpty()) {
                        lines.add("  list panel" + shown);
                        if (!listPanelFragments.contains(fragment)) listPanelFragments.add(fragment);
                    }
                }
                if (!deep) continue;
                for (Object fragment : fragments.keySet()) {
                    StringBuilder answers = new StringBuilder(" position ").append(ref(fragment));
                    for (Method method : adapter.getClass().getDeclaredMethods()) {
                        Class<?>[] params = method.getParameterTypes();
                        if (method.getReturnType() != int.class || params.length != 1 || params[0] != Object.class) continue;
                        method.setAccessible(true);
                        try {
                            answers.append(' ').append(method.getName()).append('=').append(method.invoke(adapter, fragment));
                        } catch (ReflectiveOperationException | RuntimeException failed) {
                            answers.append(' ').append(method.getName()).append("=failed ").append(failed.getClass().getSimpleName());
                        }
                    }
                    lines.add(answers.toString());
                }
                try {
                    lines.add(" class gate 06Rv.LIZ=" + loader.loadClass("X.0570").getMethod("LIZ").invoke(null));
                } catch (ReflectiveOperationException | RuntimeException unreadable) {
                    lines.add(" class gate unreadable " + unreadable);
                }
                try {
                    Class<?> hox = loader.loadClass("com.bytedance.hox.Hox");
                    Field companionField = hox.getDeclaredField("LLJL");
                    companionField.setAccessible(true);
                    Object companion = companionField.get(null);
                    Object owner = null;
                    for (Class<?> c = adapter.getClass(); c != null && owner == null; c = c.getSuperclass()) {
                        try {
                            Field field = c.getDeclaredField("LLJJJJ");
                            field.setAccessible(true);
                            owner = field.get(adapter);
                        } catch (NoSuchFieldException absent) {
                            // Not declared at this level.
                        }
                    }
                    Method forOwner = null;
                    for (Method method : companion.getClass().getDeclaredMethods()) {
                        if (method.getName().equals("LIZ") && method.getParameterTypes().length == 1
                                && owner != null && method.getParameterTypes()[0].isInstance(owner)) forOwner = method;
                    }
                    if (forOwner == null) {
                        StringBuilder offered = new StringBuilder();
                        for (Method method : companion.getClass().getDeclaredMethods()) {
                            offered.append(' ').append(method.getName())
                                    .append(java.util.Arrays.toString(method.getParameterTypes()));
                        }
                        throw new IllegalStateException("no Hox lookup for " + ref(owner) + "; offered" + offered);
                    }
                    forOwner.setAccessible(true);
                    Object tree = forOwner.invoke(companion, owner);
                    lines.add(" hox tree " + ref(tree) + describe(tree, 2));
                    Method pageClass = hox.getDeclaredMethod("L23", String.class);
                    pageClass.setAccessible(true);
                    for (Object model : models) {
                        Object tag = callNoArg(model, "tag");
                        Object type = pageClass.invoke(tree, String.valueOf(tag));
                        StringBuilder line = new StringBuilder(" hox ").append(tag).append(" -> ")
                                .append(type == null ? "null" : ((Class<?>) type).getName());
                        for (Object fragment : fragments.keySet()) {
                            if (type != null && ((Class<?>) type).isInstance(fragment)) line.append(" fits ").append(ref(fragment));
                        }
                        lines.add(line.toString());
                    }
                    Method nodeOf = hox.getDeclaredMethod("N23", String.class);
                    nodeOf.setAccessible(true);
                    for (Object model : models) {
                        Object tag = callNoArg(model, "tag");
                        lines.add(" hox node " + tag + hoxNode(nodeOf.invoke(tree, String.valueOf(tag))));
                    }
                    lines.add(" hox leaf " + hoxLeaf(tree));
                } catch (ReflectiveOperationException | RuntimeException unreadable) {
                    lines.add(" hox unreadable " + unreadable);
                }
            }
            // Each feed page's visibility component, with its started and visible flags, which
            // decide whether that feed starts players. A page fragment's root panel comes from
            // TikTok's own lookup (06ev.LIZJ, the one its page resume and pause use), and the walk
            // starts there; without a panel it starts from the fragments, feeds and activity. The
            // Assem parts it passes are counted, so a walk that misses shows where the trail ends.
            // Deep looks them up again; the watch reads the components the last deep report found.
            if (deep) {
                long started = android.os.SystemClock.uptimeMillis();
                // The page panel builds its visibility component only while this experiment is on.
                try {
                    Method sequenceOn = loader.loadClass("X.06xG").getDeclaredMethod("LIZ");
                    sequenceOn.setAccessible(true);
                    lines.add("generic feed sequence " + sequenceOn.invoke(null));
                } catch (ReflectiveOperationException | RuntimeException unreadable) {
                    lines.add("generic feed sequence unreadable " + unreadable);
                }
                java.util.List<Object> panels = new java.util.ArrayList<>();
                try {
                    Method panelOf = loader.loadClass("X.06q7").getDeclaredMethod("LIZJ", fragmentType);
                    panelOf.setAccessible(true);
                    for (Object root : roots) {
                        if (!fragmentType.isInstance(root)) continue;
                        Object panel = panelOf.invoke(null, root);
                        lines.add("panel of " + ref(root) + " -> " + ref(panel));
                        if (panel == null) continue;
                        panels.add(panel);
                        for (Class<?> c = panel.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                            lines.add("  panel fields " + c.getName() + partFields(panel, c));
                        }
                    }
                } catch (ReflectiveOperationException | RuntimeException unreadable) {
                    lines.add("panel lookup unreadable " + unreadable);
                }
                java.util.List<Object> walkRoots = new java.util.ArrayList<>(panels.isEmpty() ? roots : panels);
                if (panels.isEmpty()) {
                    for (Object fragment : roots) {
                        Object activity = callNoArg(fragment, "getActivity");
                        if (activity instanceof android.app.Activity && !walkRoots.contains(activity)) walkRoots.add(activity);
                    }
                }
                String[] names = {
                        "com.ss.android.ugc.feed.platform.panel.visibility.FeedPageVisibilityComponent",
                        "com.ss.android.ugc.feed.platform.panel.RootPanelComponent",
                        "com.bytedance.assem.arch.core.AssemSupervisor",
                        "com.bytedance.assem.arch.core.UIAssem" };
                Class<?>[] wanted = new Class<?>[names.length];
                for (int i = 0; i < names.length; i++) wanted[i] = loader.loadClass(names[i]);
                java.util.List<java.util.List<Object[]>> found = new java.util.ArrayList<>();
                int visited = findInstances(walkRoots, wanted, 28, 500000, found);
                visibilityComponents.clear();
                visibilityComponents.addAll(found.get(0));
                lines.add("visibility search " + visited + " objects from " + walkRoots.size() + " roots in "
                        + (android.os.SystemClock.uptimeMillis() - started) + " ms, keyed tags "
                        + (keyedTags == null ? "closed" : "open"));
                for (int i = 1; i < names.length; i++) {
                    lines.add("visibility found " + found.get(i).size() + " " + names[i]);
                    for (int j = 0; j < Math.min(3, found.get(i).size()); j++) lines.add("  via " + found.get(i).get(j)[1]);
                }
            }
            for (Object[] found : visibilityComponents) {
                Object component = found[0];
                StringBuilder line = new StringBuilder("visibility ").append(ref(component));
                try {
                    Field stateField = component.getClass().getDeclaredField("LLJJIJIIJIL");
                    stateField.setAccessible(true);
                    Object state = stateField.get(component);
                    line.append(" state=").append(ref(state)).append(ownFields(state, state.getClass(), false));
                    Field listenersField = state.getClass().getDeclaredField("LIZ");
                    listenersField.setAccessible(true);
                    java.util.List<?> listeners = new java.util.ArrayList<>((java.util.Collection<?>) listenersField.get(state));
                    line.append(" listeners ").append(listeners.size()).append(':');
                    for (Object listener : listeners) line.append(' ').append(listener == null ? "null" : listener.getClass().getName());
                } catch (ReflectiveOperationException | RuntimeException unreadable) {
                    line.append(" unreadable ").append(unreadable).append(ownFields(component, component.getClass(), false));
                }
                lines.add(line.toString());
                lines.add(" via " + found[1]);
            }
            return lines;
        }

        /** The visibility components the last deep report found, each with the field path it was found by. */
        private final java.util.List<Object[]> visibilityComponents = new java.util.ArrayList<>();

        /** Per class, its own and inherited instance fields that hold objects, made readable once. */
        private static final java.util.Map<Class<?>, Field[]> walkFields = new java.util.HashMap<>();

        /** A view's tags set by key, where libraries hang their own parts on a view; null when Android keeps the field closed. */
        private static final Field keyedTags = keyedTagsField();

        private static Field keyedTagsField() {
            try {
                Field field = android.view.View.class.getDeclaredField("mKeyedTags");
                field.setAccessible(true);
                return field;
            } catch (ReflectiveOperationException | RuntimeException closed) {
                return null;
            }
        }

        /**
         * Every object of these classes within so many steps of the roots, by fields, list and map
         * entries, arrays, references and androidx's iterable maps, each with the field path it
         * was found by, into one list per class. The walk goes on through what it finds, except
         * through the first class. A view is opened by its tags, layout params, children and the
         * fields of its classes outside android, since a feed's pages keep their parts on their
         * views. Contexts other than an activity, threads and classes are not opened, nor are
         * java's, android's or coroutine machinery's own fields, and the walk stops after this
         * many objects. Each step keeps its parent and label, not its path, so a wide walk stays
         * small. Answers how many objects it read.
         */
        private static int findInstances(java.util.List<Object> roots, Class<?>[] wanted, int maxDepth, int maxObjects,
                java.util.List<java.util.List<Object[]>> found) {
            for (int i = 0; i < wanted.length; i++) found.add(new java.util.ArrayList<>());
            java.util.Set<Object> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            java.util.ArrayDeque<Object[]> queue = new java.util.ArrayDeque<>();
            for (Object root : roots) queue.add(new Object[] { root, null, root.getClass().getSimpleName(), 0 });
            while (!queue.isEmpty() && seen.size() < maxObjects) {
                Object[] node = queue.poll();
                Object value = node[0];
                if (!seen.add(value)) continue;
                boolean target = false;
                for (int i = 0; i < wanted.length; i++) {
                    if (!wanted[i].isInstance(value)) continue;
                    found.get(i).add(new Object[] { value, pathOf(node) });
                    target |= i == 0;
                }
                if (target || (Integer) node[3] >= maxDepth
                        || (value instanceof Context && !(value instanceof android.app.Activity))
                        || value instanceof Class || value instanceof CharSequence || value instanceof Number
                        || value instanceof Boolean || value instanceof Enum || value instanceof Thread
                        || value instanceof ClassLoader) continue;
                try {
                    walkInto(value, node, queue);
                } catch (RuntimeException unreadable) {
                    // A collection changing under the walk, or one that can't be read: not a route.
                }
            }
            return seen.size();
        }

        private static String pathOf(Object[] node) {
            java.util.ArrayDeque<Object> labels = new java.util.ArrayDeque<>();
            for (Object[] at = node; at != null; at = (Object[]) at[1]) labels.addFirst(at[2]);
            StringBuilder out = new StringBuilder();
            for (Object label : labels) {
                if (label instanceof Field) out.append('.').append(((Field) label).getName());
                else if (label instanceof Integer) out.append('[').append(label).append(']');
                else out.append(label);
            }
            return out.toString();
        }

        private static void push(java.util.ArrayDeque<Object[]> queue, Object value, Object[] parent, Object label) {
            if (value != null) queue.add(new Object[] { value, parent, label, (Integer) parent[3] + 1 });
        }

        /** Queues what one object holds, for findInstances. Lists and maps are iterated, never copied, since Android's ArrayMap can't copy its entries. */
        private static void walkInto(Object value, Object[] node, java.util.ArrayDeque<Object[]> queue) {
            String name = value.getClass().getName();
            if (value instanceof android.view.View) {
                android.view.View view = (android.view.View) value;
                push(queue, view.getTag(), node, ".tag");
                push(queue, view.getLayoutParams(), node, ".params");
                if (keyedTags != null) {
                    try {
                        push(queue, keyedTags.get(view), node, ".keyedTags");
                    } catch (IllegalAccessException closed) {
                        // Not a route.
                    }
                }
                if (view instanceof android.view.ViewGroup) {
                    android.view.ViewGroup group = (android.view.ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) push(queue, group.getChildAt(i), node, "/" + i);
                }
            }
            if (value instanceof java.util.Collection) {
                int i = 0;
                for (Object item : (java.util.Collection<?>) value) {
                    if (i >= 4096) break;
                    push(queue, item, node, i++);
                }
            } else if (value instanceof java.util.Map) {
                int i = 0;
                for (java.util.Map.Entry<?, ?> entry : ((java.util.Map<?, ?>) value).entrySet()) {
                    if (i++ >= 4096) break;
                    push(queue, entry.getKey(), node, "{key}");
                    push(queue, entry.getValue(), node, "{}");
                }
            } else if (value instanceof android.util.SparseArray) {
                android.util.SparseArray<?> array = (android.util.SparseArray<?>) value;
                for (int i = 0; i < array.size(); i++) push(queue, array.valueAt(i), node, i);
            } else if (value instanceof java.lang.ref.Reference) {
                push(queue, ((java.lang.ref.Reference<?>) value).get(), node, ".get()");
            } else if (value instanceof java.util.concurrent.atomic.AtomicReference) {
                push(queue, ((java.util.concurrent.atomic.AtomicReference<?>) value).get(), node, ".get()");
            } else if (value.getClass().isArray()) {
                if (!value.getClass().getComponentType().isPrimitive()) {
                    Object[] items = (Object[]) value;
                    for (int i = 0; i < items.length; i++) push(queue, items[i], node, i);
                }
            } else if (value instanceof Iterable && name.startsWith("androidx.")) {
                int i = 0;
                for (Object item : (Iterable<?>) value) {
                    if (i >= 512) break;
                    push(queue, item, node, i++);
                }
            } else if (!name.startsWith("java.") && !name.startsWith("javax.") && !name.startsWith("android.")
                    && !name.startsWith("dalvik.") && !name.startsWith("libcore.") && !name.startsWith("kotlinx.coroutines.")) {
                for (Field field : walkFields(value.getClass())) {
                    try {
                        push(queue, field.get(value), node, field);
                    } catch (IllegalAccessException | RuntimeException unreadable) {
                        // Not a route.
                    }
                }
            }
        }

        private static Field[] walkFields(Class<?> type) {
            Field[] known = walkFields.get(type);
            if (known != null) return known;
            java.util.List<Field> fields = new java.util.ArrayList<>();
            for (Class<?> c = type; c != null && !c.getName().startsWith("java.")
                    && !c.getName().startsWith("android."); c = c.getSuperclass()) {
                for (Field field : c.getDeclaredFields()) {
                    if (java.lang.reflect.Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                    try {
                        field.setAccessible(true);
                        fields.add(field);
                    } catch (RuntimeException closed) {
                        // Not a route.
                    }
                }
            }
            known = fields.toArray(new Field[0]);
            walkFields.put(type, known);
            return known;
        }

        private Object pagerAdapter(android.view.View view, Class<?> adapterType) {
            // Every adapter-typed field, since a subclass can declare one of its own that stays
            // empty (TikTok's top tab pager does) while the base class's holds the adapter.
            Field[] known = adapterFields.get(view.getClass());
            if (known == null) {
                java.util.List<Field> found = new java.util.ArrayList<>();
                for (Class<?> c = view.getClass(); c != null && c != android.view.ViewGroup.class
                        && c != android.view.View.class; c = c.getSuperclass()) {
                    for (Field field : c.getDeclaredFields()) {
                        if (!java.lang.reflect.Modifier.isStatic(field.getModifiers())
                                && adapterType.isAssignableFrom(field.getType())) {
                            field.setAccessible(true);
                            found.add(field);
                        }
                    }
                }
                known = found.toArray(new Field[0]);
                adapterFields.put(view.getClass(), known);
            }
            for (Field field : known) {
                try {
                    Object adapter = field.get(view);
                    if (adapter != null) return adapter;
                } catch (IllegalAccessException unreadable) {
                    // The next one.
                }
            }
            return null;
        }

        /**
         * An object's own fields, for Hox's node tree: numbers and flags as they are, short text
         * as it is and longer text by length, maps by key, lists by size and entry, and other
         * objects by handle, opened this many levels down. Classes from java and android, and
         * fragments, views and contexts, whose fields hold what the user sees, are not opened.
         */
        /**
         * TikTok's repost request through its own UpvoteApi, blocking on the answer. Its
         * Observable's {@code LJ()} is blockingFirst on 48.3.2 (subscribe, then wait).
         */
        private static String repostRequest(ClassLoader loader, String item, boolean delete) {
            String kind = delete ? "delete" : "publish";
            try {
                Class<?> api = Class.forName("com.ss.android.ugc.aweme.upvote.api.UpvoteApi", true, loader);
                Object instance = api.getField("LIZIZ").get(null);
                Object observable;
                if (delete) {
                    observable = api.getMethod("deleteUpvote", String.class, Integer.class, String.class, String.class)
                            .invoke(instance, item, null, null, null);
                } else {
                    observable = api.getMethod("publishUpvote", String.class, String.class, Boolean.class,
                                    String.class, String.class, String.class, Long.class, Integer.class,
                                    String.class, String.class, Boolean.class)
                            .invoke(instance, item, null, Boolean.FALSE, null, null, null, null, null, null, null,
                                    Boolean.FALSE);
                }
                Object answer = observable.getClass().getMethod("LJ").invoke(observable);
                return "ok repost-request " + kind + " " + item + " answered "
                        + (answer == null ? "null" : answer.getClass().getName() + describe(answer, 0));
            } catch (java.lang.reflect.InvocationTargetException failure) {
                return "ok repost-request " + kind + " " + item + " threw " + failure.getCause();
            } catch (ReflectiveOperationException | RuntimeException failure) {
                return "error repost-request " + kind + " " + failure;
            }
        }

        private static String describe(Object target, int depth) {
            StringBuilder out = new StringBuilder();
            for (Class<?> c = target.getClass(); c != null && !c.getName().startsWith("java.")
                    && !c.getName().startsWith("android."); c = c.getSuperclass()) {
                for (Field field : c.getDeclaredFields()) {
                    if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                    Object value;
                    try {
                        field.setAccessible(true);
                        value = field.get(target);
                    } catch (IllegalAccessException | RuntimeException unreadable) {
                        out.append(' ').append(field.getName()).append("=?");
                        continue;
                    }
                    out.append(' ').append(field.getName()).append('=');
                    if (value instanceof CharSequence) {
                        out.append(capped(value));
                    } else if (value == null || field.getType().isPrimitive()
                            || value instanceof Number || value instanceof Boolean || value instanceof Enum) {
                        out.append(value);
                    } else if (value instanceof java.util.Map) {
                        out.append('{');
                        for (java.util.Map.Entry<?, ?> entry : new java.util.ArrayList<>(((java.util.Map<?, ?>) value).entrySet())) {
                            out.append(' ').append(entry.getKey() instanceof CharSequence ? capped(entry.getKey()) : ref(entry.getKey()))
                                    .append("->").append(ref(entry.getValue()));
                            if (depth > 0 && opens(entry.getValue())) {
                                out.append(" (").append(describe(entry.getValue(), depth - 1)).append(" )");
                            }
                        }
                        out.append(" }");
                    } else if (value instanceof java.util.Collection) {
                        java.util.List<?> items = new java.util.ArrayList<>((java.util.Collection<?>) value);
                        out.append('[').append(items.size()).append(':');
                        for (Object item : items) {
                            out.append(' ').append(item instanceof CharSequence ? capped(item) : ref(item));
                            if (depth > 0 && opens(item)) {
                                out.append(" (").append(describe(item, depth - 1)).append(" )");
                            }
                        }
                        out.append(" ]");
                    } else {
                        out.append(ref(value));
                    }
                }
            }
            return out.toString();
        }

        private static boolean opens(Object value) {
            if (value == null || value instanceof android.view.View || value instanceof Context) return false;
            for (Class<?> c = value.getClass(); c != null; c = c.getSuperclass()) {
                if (c.getName().equals("androidx.fragment.app.Fragment")) return false;
            }
            String name = value.getClass().getName();
            return !name.startsWith("java.") && !name.startsWith("android.");
        }

        /** Text of up to 40 characters as it is, longer text by its length alone. */
        private static String capped(Object text) {
            String value = String.valueOf(text);
            return value.length() <= 40 ? value : "<text " + value.length() + ">";
        }

        /** Logs a line in pieces of at most 3000 characters, since logcat cuts an entry at about 4 KB. */
        private static void logLong(String prefix, String line) {
            int start = 0;
            do {
                Log.i(TAG, prefix + (start == 0 ? "" : "... ") + line.substring(start, Math.min(line.length(), start + 3000)));
                start += 3000;
            } while (start < line.length());
        }

        /** The pager's records of the pages it laid out: its one list whose entries hold an object and a position. */
        private static java.util.List<?> itemRecords(android.view.View pager) throws IllegalAccessException {
            for (Class<?> c = pager.getClass(); c != null && c != android.view.ViewGroup.class; c = c.getSuperclass()) {
                for (Field field : c.getDeclaredFields()) {
                    if (field.getType() != java.util.ArrayList.class
                            || java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                    field.setAccessible(true);
                    java.util.List<?> list = (java.util.List<?>) field.get(pager);
                    if (list == null || list.isEmpty()) continue;
                    Object first = list.get(0);
                    if (first == null || first instanceof android.view.View) continue;
                    boolean object = false, position = false;
                    for (Field part : first.getClass().getDeclaredFields()) {
                        if (part.getType() == Object.class) object = true;
                        if (part.getType() == int.class) position = true;
                    }
                    if (object && position) return new java.util.ArrayList<>(list);
                }
            }
            return java.util.Collections.emptyList();
        }

        /**
         * Every fragment within four fields, lists or maps of a fragment manager, with the field
         * path it was found by. Detached pages leave the manager's added list but stay in its map
         * of active ones, one level further down, so the walk goes that deep.
         */
        /**
         * Every instance of a type reachable from a root through object fields, collections, maps
         * and arrays, breadth first and bounded, without entering views, classes or text.
         */
        private static java.util.List<Object> reachableOfType(Object root, Class<?> type) {
            java.util.List<Object> found = new java.util.ArrayList<>();
            java.util.Set<Object> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            java.util.ArrayDeque<Object[]> queue = new java.util.ArrayDeque<>();
            queue.add(new Object[] { root, 0 });
            while (!queue.isEmpty() && seen.size() < 60000 && found.size() < 16) {
                Object[] next = queue.poll();
                Object value = next[0];
                int depth = (Integer) next[1];
                if (value == null || !seen.add(value)) continue;
                if (type.isInstance(value)) {
                    found.add(value);
                    continue;
                }
                if (depth >= 14 || value instanceof android.view.View || value instanceof Class
                        || value instanceof CharSequence || (value instanceof Context && value != root)) continue;
                try {
                    if (value instanceof java.util.Collection) {
                        for (Object item : new java.util.ArrayList<>((java.util.Collection<?>) value)) queue.add(new Object[] { item, depth + 1 });
                        continue;
                    }
                    if (value instanceof java.util.Map) {
                        for (Object item : new java.util.ArrayList<>(((java.util.Map<?, ?>) value).values())) queue.add(new Object[] { item, depth + 1 });
                        continue;
                    }
                } catch (RuntimeException unreadable) {
                    continue;
                }
                if (value.getClass().isArray()) {
                    if (!value.getClass().getComponentType().isPrimitive()) {
                        for (Object item : (Object[]) value) queue.add(new Object[] { item, depth + 1 });
                    }
                    continue;
                }
                for (Class<?> c = value.getClass(); c != null && !c.getName().startsWith("java."); c = c.getSuperclass()) {
                    for (Field field : c.getDeclaredFields()) {
                        if (java.lang.reflect.Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                        try {
                            field.setAccessible(true);
                            queue.add(new Object[] { field.get(value), depth + 1 });
                        } catch (ReflectiveOperationException | RuntimeException unreadable) {
                            // Skipped.
                        }
                    }
                }
            }
            return found;
        }

        private static java.util.Map<Object, String> reachableFragments(Object manager, Class<?> fragmentType) {
            java.util.Map<Object, String> found = new java.util.IdentityHashMap<>();
            java.util.Set<Object> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            java.util.ArrayDeque<Object[]> queue = new java.util.ArrayDeque<>();
            queue.add(new Object[] { manager, "manager", 0 });
            while (!queue.isEmpty() && found.size() < 32) {
                Object[] next = queue.poll();
                Object value = next[0];
                String path = (String) next[1];
                int depth = (Integer) next[2];
                if (value == null || !seen.add(value)) continue;
                if (fragmentType.isInstance(value)) {
                    found.put(value, path);
                    continue;
                }
                if (depth >= 4 || value instanceof android.view.View || value instanceof Context
                        || value instanceof Class || value instanceof CharSequence) continue;
                if (value instanceof java.util.Collection) {
                    int i = 0;
                    for (Object item : new java.util.ArrayList<>((java.util.Collection<?>) value)) {
                        queue.add(new Object[] { item, path + "[" + i++ + "]", depth + 1 });
                    }
                    continue;
                }
                if (value instanceof java.util.Map) {
                    for (Object item : new java.util.ArrayList<>(((java.util.Map<?, ?>) value).values())) {
                        queue.add(new Object[] { item, path + "{}", depth + 1 });
                    }
                    continue;
                }
                if (value.getClass().isArray()) {
                    if (!value.getClass().getComponentType().isPrimitive()) {
                        Object[] items = (Object[]) value;
                        for (int i = 0; i < items.length; i++) queue.add(new Object[] { items[i], path + "[" + i + "]", depth + 1 });
                    }
                    continue;
                }
                for (Class<?> c = value.getClass(); c != null && !c.getName().startsWith("java.")
                        && !c.getName().startsWith("android."); c = c.getSuperclass()) {
                    for (Field field : c.getDeclaredFields()) {
                        if (java.lang.reflect.Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                        try {
                            field.setAccessible(true);
                            queue.add(new Object[] { field.get(value), path + "." + field.getName(), depth + 1 });
                        } catch (IllegalAccessException | RuntimeException unreadable) {
                            // Not a route.
                        }
                    }
                }
            }
            return found;
        }

        /**
         * The fields one class declares on an object: numbers, flags, enums and text as they are,
         * other objects by class and handle. Ints alone when asked, for a pager's counters.
         */
        private static String ownFields(Object target, Class<?> declaring, boolean intsOnly) {
            StringBuilder out = new StringBuilder();
            for (Field field : declaring.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                if (intsOnly && field.getType() != int.class) continue;
                try {
                    field.setAccessible(true);
                    Object value = field.get(target);
                    boolean plain = field.getType().isPrimitive() || value instanceof CharSequence
                            || value instanceof Number || value instanceof Boolean || value instanceof Enum;
                    out.append(' ').append(field.getName()).append('=').append(plain ? String.valueOf(value) : ref(value));
                } catch (IllegalAccessException | RuntimeException unreadable) {
                    out.append(' ').append(field.getName()).append("=?");
                }
            }
            return out.toString();
        }

        /** The feed fragments the last report found holding a list panel, for toppager-show. */
        private final java.util.List<Object> listPanelFragments = new java.util.ArrayList<>();

        /**
         * A Hox node's show state: its show listeners, and its container's tag, shown flag, index
         * and current child. Hox tells a page it's shown when the page registers under a node that
         * is its shown container's current child, or when the container switches to that node.
         */
        private static String hoxNode(Object node) throws ReflectiveOperationException {
            if (node == null) return " none";
            Class<?> nodeType = node.getClass();
            while (nodeType != null && !nodeType.getName().equals("X.056j")) nodeType = nodeType.getSuperclass();
            if (nodeType == null) return " " + ref(node) + " not a node";
            Field listenersField = nodeType.getDeclaredField("LLJJIJIIJIL");
            Field containerField = nodeType.getDeclaredField("LL");
            listenersField.setAccessible(true);
            containerField.setAccessible(true);
            StringBuilder out = new StringBuilder(" ").append(ref(node)).append(" listeners");
            for (Object listener : (Iterable<?>) listenersField.get(node)) out.append(' ').append(ref(listener));
            Object container = containerField.get(node);
            out.append(" container ").append(ref(container));
            Class<?> containerType = container == null ? null : container.getClass();
            while (containerType != null && !containerType.getName().equals("X.057f")) containerType = containerType.getSuperclass();
            if (containerType == null) return out.toString();
            Field shown = containerType.getDeclaredField("LLJJJJJIL");
            Field index = containerType.getDeclaredField("LLJJJ");
            Field current = containerType.getDeclaredField("LLJJJJ");
            shown.setAccessible(true);
            index.setAccessible(true);
            current.setAccessible(true);
            Object currentNode = current.get(container);
            out.append(" tag=").append(callNoArg(container, "tag")).append(" shown=").append(shown.getBoolean(container))
                    .append(" index=").append(index.getInt(container)).append(" current=").append(ref(currentNode))
                    .append(currentNode == node ? " (this node)" : " (another node)");
            return out.toString();
        }

        /** The tag and identity of Hox's current leaf, the node y53 compares a switch's target with. */
        private static String hoxLeaf(Object tree) {
            try {
                Field rootField = tree.getClass().getDeclaredField("LLJJIJIL");
                rootField.setAccessible(true);
                Object root = rootField.get(tree);
                if (root == null) return "no root";
                for (Method leafOf : tree.getClass().getDeclaredMethods()) {
                    if (!leafOf.getName().equals("J23") || leafOf.getParameterTypes().length != 1) continue;
                    leafOf.setAccessible(true);
                    Object leaf = leafOf.invoke(null, root);
                    return leaf == null ? "none" : callNoArg(leaf, "tag") + "=" + ref(leaf);
                }
                return "no J23";
            } catch (ReflectiveOperationException | RuntimeException unreadable) {
                return "unreadable " + unreadable;
            }
        }

        /**
         * Each of a feed fragment's fields holding TikTok's older list panel (X.04sb), with that
         * panel's visible hint. The page's node show sets it and its node hide clears it, and the
         * list's players follow it, so a page left hidden shows here as false.
         */
        private String listPanelHints(Object fragment) {
            StringBuilder out = new StringBuilder();
            try {
                Class<?> panelType = loader.loadClass("X.04sb");
                Field hint = panelType.getDeclaredField("mUserVisibleHint");
                hint.setAccessible(true);
                for (Class<?> c = fragment.getClass(); c != null && !c.getName().startsWith("androidx."); c = c.getSuperclass()) {
                    for (Field field : c.getDeclaredFields()) {
                        if (java.lang.reflect.Modifier.isStatic(field.getModifiers())
                                || !panelType.isAssignableFrom(field.getType())) continue;
                        field.setAccessible(true);
                        Object panel = field.get(fragment);
                        out.append(' ').append(field.getName()).append('=').append(ref(panel));
                        if (panel != null) out.append(" hint=").append(hint.getBoolean(panel));
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException unreadable) {
                out.append(" unreadable ").append(unreadable);
            }
            return out.toString();
        }

        /** A feed part's own fields like ownFields, but text by length only, since a part can hold a video's id or caption. */
        private static String partFields(Object target, Class<?> declaring) {
            StringBuilder out = new StringBuilder();
            for (Field field : declaring.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                try {
                    field.setAccessible(true);
                    Object value = field.get(target);
                    String shown = value instanceof CharSequence ? "<text " + ((CharSequence) value).length() + ">"
                            : field.getType().isPrimitive() || value instanceof Boolean || value instanceof Enum
                            ? String.valueOf(value) : ref(value);
                    out.append(' ').append(field.getName()).append('=').append(shown);
                } catch (IllegalAccessException | RuntimeException unreadable) {
                    out.append(' ').append(field.getName()).append("=?");
                }
            }
            return out.toString();
        }

        /** A view by handle and where it sits: a page of the pager, attached elsewhere or not at all, and the feed it holds. */
        private static String where(android.view.View view, android.view.View pager, java.util.List<android.view.View> feeds) {
            if (view == null) return "none";
            StringBuilder out = new StringBuilder(ref(view));
            if (view.getParent() == pager) {
                out.append(" page left=").append(view.getLeft()).append(" width=").append(view.getWidth());
            } else {
                out.append(view.isAttachedToWindow() ? " attached elsewhere" : " detached");
            }
            out.append(" shown=").append(view.isShown());
            for (android.view.View feed : feeds) {
                for (android.view.ViewParent up = feed.getParent(); up != null; up = up.getParent()) {
                    if (up == view) {
                        out.append(" holds feed ").append(ref(feed));
                        break;
                    }
                }
            }
            return out.toString();
        }

        private static Object callNoArg(Object target, String name) {
            if (target == null) return null;
            try {
                Method method = target.getClass().getMethod(name);
                method.setAccessible(true);
                return method.invoke(target);
            } catch (ReflectiveOperationException | RuntimeException missing) {
                return "?";
            }
        }

        private static String ref(Object value) {
            return value == null ? "null" : value.getClass().getName() + "@" + Integer.toHexString(System.identityHashCode(value));
        }

        /**
         * Has the innermost shown list holding one of these '@handle' names bind its rows again,
         * and answers how many lists it asked. Innermost, because the feed's pager is a list too
         * and must not be the one picked.
         */
        private static int rebindCommentList(android.view.View view, java.util.Set<String> shown) throws Exception {
            if (!view.isShown()) return 0;
            int rebound = 0;
            if (view instanceof android.view.ViewGroup) {
                android.view.ViewGroup group = (android.view.ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    rebound += rebindCommentList(group.getChildAt(i), shown);
                }
            }
            if (rebound > 0 || !isRecyclerView(view.getClass()) || !showsAny(view, shown)) return rebound;
            Object adapter = view.getClass().getMethod("getAdapter").invoke(view);
            if (adapter == null) return 0;
            adapter.getClass().getMethod("notifyDataSetChanged").invoke(adapter);
            return 1;
        }

        /** Run before and after View replies. The last request and the rows on screen are separate facts. */
        private String guestReplies() throws Exception {
            if (!Boolean.TRUE.equals(loader.loadClass("app.morphe.extension.tiktok.SignedInUser")
                    .getMethod("confirmedGuest").invoke(null))) return "guest=unconfirmed";
            Class<?> base = loader.loadClass(
                    "com.ss.android.ugc.aweme.commentv2.commentlist.powercell.BaseCommentCell");
            Class<?> comment = loader.loadClass("com.ss.android.ugc.aweme.comment.model.Comment");
            Method bound = null;
            for (Method method : base.getDeclaredMethods()) {
                if (method.getReturnType() != comment || method.getParameterTypes().length != 0
                        || java.lang.reflect.Modifier.isStatic(method.getModifiers())) continue;
                if (bound != null) throw new IllegalStateException("ambiguous comment getter");
                bound = method;
            }
            if (bound == null) throw new IllegalStateException("comment getter missing");
            bound.setAccessible(true);
            Method parent = comment.getMethod("getRootCommentId");
            Method id = comment.getMethod("getCid");
            int rows = 0;
            int replies = 0;
            java.util.ArrayDeque<android.view.View> pending = new java.util.ArrayDeque<>(windowRoots());
            while (!pending.isEmpty()) {
                android.view.View view = pending.removeFirst();
                if (!(view instanceof android.view.ViewGroup) || !view.isShown()) continue;
                android.view.ViewGroup group = (android.view.ViewGroup) view;
                Method holder = isRecyclerView(view.getClass())
                        ? view.getClass().getMethod("getChildViewHolder", android.view.View.class) : null;
                for (int i = 0; i < group.getChildCount(); i++) {
                    android.view.View child = group.getChildAt(i);
                    pending.add(child);
                    if (holder == null || !child.isShown()
                            || !child.getGlobalVisibleRect(new android.graphics.Rect())) continue;
                    Object cell = holder.invoke(group, child);
                    if (!base.isInstance(cell)) continue;
                    Object row = bound.invoke(cell);
                    if (row == null) continue;
                    rows++;
                    String root = (String) parent.invoke(row);
                    if (root != null && !root.isEmpty() && !"0".equals(root) && !root.equals(id.invoke(row))) replies++;
                }
            }
            Object outcome = loader.loadClass("app.morphe.extension.tiktok.comment.GuestReplies")
                    .getMethod("outcome").invoke(null);
            return "guest=true last=" + outcome + " visibleRows=" + rows + " visibleReplies=" + replies;
        }

        private static boolean isRecyclerView(Class<?> type) {
            for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                if ("androidx.recyclerview.widget.RecyclerView".equals(c.getName())) return true;
            }
            return false;
        }

        private static boolean showsAny(android.view.View view, java.util.Set<String> texts) {
            if (view instanceof android.widget.TextView) {
                CharSequence text = ((android.widget.TextView) view).getText();
                return text != null && texts.contains(withoutFormatMarks(text.toString()).trim());
            }
            if (!(view instanceof android.view.ViewGroup)) return false;
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (showsAny(group.getChildAt(i), texts)) return true;
            }
            return false;
        }

        /** Opens the settings screen the same way the row inside TikTok's own settings does. */
        private void openSettings() throws Exception {
            Intent intent = new Intent(app, loader.loadClass(SETTINGS_ACTIVITY));
            intent.setAction("morphe_settings");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            app.startActivity(intent);
        }

        /**
         * Asks TikTok to publish its launcher shortcuts again.
         *
         * <p>Needed because the app publishes them about once, on the first start after an
         * install, and keeps a flag saying it has. The platform carries the published list across
         * a package replace and only rewrites its timestamps, so reinstalling does not exercise
         * the publish path either. Without this there is nothing to watch.
         *
         * <p>The service interface keeps its name; its methods do not. The one wanted is the only
         * one on it taking a scene and a flag, so it is picked by that shape rather than by a
         * name that means nothing and would change with the next build.
         */
        private void refreshShortcuts() throws Exception {
            Class<?> services = loader.loadClass(
                    "com.ss.android.ugc.aweme.framework.services.ServiceManager");
            Object manager = services.getMethod("get").invoke(null);
            Class<?> shortcuts = loader.loadClass(
                    "com.ss.android.ugc.aweme.launcher.service.shortcut.IShortcutService");
            Object service = services.getMethod("getService", Class.class)
                    .invoke(manager, shortcuts);
            if (service == null) throw new IllegalStateException("no IShortcutService");
            Method refresh = null;
            for (Method candidate : shortcuts.getMethods()) {
                Class<?>[] takes = candidate.getParameterTypes();
                if (candidate.getReturnType() == void.class && takes.length == 2
                        && takes[0] == String.class && takes[1] == boolean.class) {
                    if (refresh != null) {
                        throw new IllegalStateException(
                                "IShortcutService has more than one (String, boolean) method, so "
                                        + "the refresh cannot be told apart by its shape any more");
                    }
                    refresh = candidate;
                }
            }
            if (refresh == null) throw new IllegalStateException("no refresh on IShortcutService");
            Log.i(TAG, "refresh is " + refresh.getName());
            refresh.invoke(service, "hushfeed-check", true);
        }

        /**
         * What the double-tap comments action would do right now, and what it sees.
         *
         * <p>The gesture's own path has nothing to say on a phone: a click that lands on a view
         * whose listener does not open the sheet returns true and logs nothing. This lists every
         * comment control the extension has registered, whether the one for the current video is
         * attached, shown and clickable, and then calls the same {@code openComments} the gesture
         * calls, on the main thread, which is the thread a broadcast receiver runs on.
         */
        private String openCommentsReport() throws Exception {
            Class<?> gestures = loader.loadClass(
                    "app.morphe.extension.tiktok.interaction.GestureActions");
            Class<?> reflect = loader.loadClass("app.morphe.extension.tiktok.blockauthor.Reflect");
            Object aweme = currentAweme();
            Object aid = reflect.getMethod("string", Object.class, String.class, String.class)
                    .invoke(null, aweme, "getAid", "aid");

            java.lang.reflect.Field registry = gestures.getDeclaredField("COMMENTS");
            registry.setAccessible(true);
            java.util.Map<?, ?> controls = (java.util.Map<?, ?>) registry.get(null);
            StringBuilder out = new StringBuilder("aweme=" + (aweme == null ? "null" : aweme.getClass().getName())
                    + " aid=" + aid + " registered=" + controls.size());
            for (java.util.Map.Entry<?, ?> entry : controls.entrySet()) {
                Object control = entry.getValue();
                java.lang.reflect.Field viewField = control.getClass().getDeclaredField("view");
                java.lang.reflect.Field idField = control.getClass().getDeclaredField("videoId");
                viewField.setAccessible(true);
                idField.setAccessible(true);
                android.view.View view = ((java.lang.ref.WeakReference<android.view.View>)
                        viewField.get(control)).get();
                out.append("\n  owner=").append(entry.getKey().getClass().getSimpleName())
                        .append(" videoId=").append(idField.get(control));
                if (view == null) {
                    out.append(" view=collected");
                    continue;
                }
                String resource = "none";
                try {
                    if (view.getId() != android.view.View.NO_ID) {
                        resource = view.getResources().getResourceEntryName(view.getId());
                    }
                } catch (Exception ignored) {
                    resource = String.valueOf(view.getId());
                }
                out.append(" view=").append(view.getClass().getSimpleName())
                        .append(" id=").append(resource)
                        .append(" attached=").append(view.isAttachedToWindow())
                        .append(" shown=").append(view.isShown())
                        .append(" clickable=").append(view.isClickable())
                        .append(" hasClickListener=").append(view.hasOnClickListeners())
                        .append(" desc=").append(view.getContentDescription())
                        .append(" children=").append(view instanceof android.view.ViewGroup
                                ? ((android.view.ViewGroup) view).getChildCount() : 0);
            }

            Method open = gestures.getDeclaredMethod("openComments", String.class);
            open.setAccessible(true);
            Object result = open.invoke(null, aid);
            out.append("\n  openComments(").append(aid).append(")=").append(result);
            return out.toString();
        }

        /** Privacy-safe classifier state for the video currently bound to TikTok's player. */
        private String adEvidence() throws Exception {
            Object aweme = currentAweme();
            if (aweme == null) return "aweme=null";

            Class<?> awemeClass = aweme.getClass();
            Object anchorsValue = awemeClass.getMethod("getAnchorsExtras").invoke(aweme);
            String anchors = anchorsValue instanceof String ? (String) anchorsValue : null;
            Object rawAd = awemeClass.getMethod("getAwemeRawAd").invoke(aweme);
            boolean nativeAd = (Boolean) awemeClass.getMethod("isAd").invoke(aweme);
            boolean softAd = (Boolean) awemeClass.getMethod("isSoftAd").invoke(aweme);

            Class<?> ads = loader.loadClass(
                    "app.morphe.extension.tiktok.feedfilter.AdsFilter");
            Class<?> awemeModel = loader.loadClass(
                    "com.ss.android.ugc.aweme.feed.model.Aweme");
            Method commission = ads.getDeclaredMethod(
                    "hasCreatorCommissionDisclosure", awemeModel);
            commission.setAccessible(true);
            boolean commissionMatched = (Boolean) commission.invoke(null, aweme);
            Class<?> reflect = loader.loadClass(
                    "app.morphe.extension.tiktok.blockauthor.Reflect");
            Method invoke = reflect.getMethod("invoke", Object.class, String.class);
            Method field = reflect.getMethod("readField", Object.class, String.class);
            Object content = invoke.invoke(null, aweme, "getContentModel");
            Object business = field.invoke(null, content, "standardBusinessModel");
            Object alliance = invoke.invoke(null, business, "getLocalAllianceInfo");
            Object show = invoke.invoke(null, alliance, "showBottomLabel");
            Object type = field.invoke(null, alliance, "allianceItemLabelType");
            Object label = field.invoke(null, alliance, "allianceItemLabelText");

            StringBuilder out = new StringBuilder();
            out.append("awemeClass=").append(awemeClass.getName())
                    .append("\nnativeAd=").append(nativeAd)
                    .append("\nsoftAd=").append(softAd)
                    .append("\nrawAdPresent=").append(rawAd != null)
                    .append("\nanchorsPresent=").append(anchors != null && !anchors.isEmpty())
                    .append("\nanchorsLength=").append(anchors == null ? 0 : anchors.length())
                    .append("\nanchorsHash=")
                    .append(anchors == null ? "none" : Integer.toHexString(anchors.hashCode()))
                    .append("\npanelDisclosureKey=")
                    .append(anchors != null && anchors.contains("panel_top_disclosure_label"))
                    .append("\ncommissionMatched=").append(commissionMatched)
                    .append("\ncontentPresent=").append(content != null)
                    .append("\nbusinessPresent=").append(business != null)
                    .append("\nlocalAlliancePresent=").append(alliance != null)
                    .append("\nlocalAllianceShowLabel=").append(show)
                    .append("\nlocalAllianceLabelType=").append(type)
                    .append("\nlocalAllianceLabelLength=")
                    .append(label instanceof String ? ((String) label).length() : 0)
                    .append("\nremoveAds=").append(valueOf(find("remove_ads")))
                    .append("\nhidePaidPartnership=")
                    .append(valueOf(find("hide_paid_partnership")));
            return out.toString();
        }

        /** Runs the real ad-only list boundary on a detached list, never the visible pager. */
        private String adBoundary() throws Exception {
            Object aweme = currentAweme();
            if (aweme == null) return "aweme=null";
            Class<?> ads = loader.loadClass("app.morphe.extension.tiktok.feedfilter.AdsFilter");
            Class<?> model = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme");
            boolean classified = (Boolean) ads.getMethod("getFiltered", model)
                    .invoke(ads.getConstructor().newInstance(), aweme);
            List<Object> detached = new ArrayList<>();
            detached.add(aweme);
            List<?> remaining = (List<?>) loader.loadClass(
                    "app.morphe.extension.tiktok.feedfilter.FeedItemsFilter")
                    .getMethod("filterProfileAds", List.class).invoke(null, detached);
            Class<?> feed = loader.loadClass("com.ss.android.ugc.aweme.feed.model.FeedItemList");
            Object response = feed.getConstructor().newInstance();
            Field items = feed.getDeclaredField("items");
            items.setAccessible(true);
            items.set(response, new ArrayList<>(Collections.singletonList(aweme)));
            List<?> read = (List<?>) feed.getMethod("getItems").invoke(response);
            return "classified=" + classified + "\nremoveAds=" + valueOf(find("remove_ads"))
                    + "\ninput=1\nremaining=" + remaining.size()
                    + "\nnativeGetterRemaining=" + read.size();
        }

        /**
         * Privacy-safe shape of commerce data attached to the video currently bound to TikTok.
         *
         * <p>47.0.3 renders the creator-commission label while the Aweme exposed by
         * CurrentVideoAuthor has no anchorsExtras. This probe finds which other stable model
         * property carries that decision without ever logging a user or server supplied string.
         */
        private List<String> commerceEvidence() throws Exception {
            Object aweme = currentAweme();
            if (aweme == null) return Collections.singletonList("aweme=null");

            List<String> out = new ArrayList<>();
            out.add("awemeClass=" + aweme.getClass().getName());
            addRelevantMembers("aweme", aweme, out, true);
            return out;
        }

        /**
         * The video on screen. Hushfeed's own tracker answers when a patch feeds it (Block author
         * button binds it, and that patch is TikTok only), else the post the playback bridge's
         * player has on screen (a feed with no tracker hook), else the Aweme held by the
         * feed pager's on-screen cell.
         */
        private Object currentAweme() throws ReflectiveOperationException {
            Object tracked = loader.loadClass("app.morphe.extension.tiktok.blockauthor.CurrentVideoAuthor")
                    .getMethod("getAweme").invoke(null);
            if (tracked != null) return tracked;
            Object playing = loader.loadClass("app.morphe.extension.tiktok.wellbeing.SessionPlaybackHold")
                    .getMethod("currentPlayingAweme").invoke(null);
            return playing != null ? playing : pagerAweme();
        }

        private Object pagerAweme() throws ReflectiveOperationException {
            Class<?> pagerClass = loader.loadClass("com.ss.android.ugc.aweme.common.widget.VerticalViewPager");
            Class<?> awemeClass = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme");
            // The cell that fills most of the screen in a shown pager: the For You and Following
            // pagers both stay attached, but only one of them is shown.
            android.view.View cell = null;
            long cellArea = 0;
            java.util.ArrayDeque<android.view.View> views = new java.util.ArrayDeque<>(feedWindowRoots());
            while (!views.isEmpty()) {
                android.view.View view = views.poll();
                if (!view.isShown()) continue;
                if (pagerClass.isInstance(view)) {
                    android.view.ViewGroup pager = (android.view.ViewGroup) view;
                    for (int i = 0; i < pager.getChildCount(); i++) {
                        android.view.View child = pager.getChildAt(i);
                        android.graphics.Rect rect = new android.graphics.Rect();
                        if (!child.isShown() || !child.getGlobalVisibleRect(rect)) continue;
                        long area = (long) rect.width() * rect.height();
                        if (area > cellArea) {
                            cellArea = area;
                            cell = child;
                        }
                    }
                } else if (view instanceof android.view.ViewGroup) {
                    android.view.ViewGroup group = (android.view.ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) views.add(group.getChildAt(i));
                }
            }
            return cell == null ? null : heldAweme(cell, awemeClass);
        }

        /**
         * Every window's root view. A feed can play in another activity's window while
         * Utils.getActivity() answers the one underneath it, whose pager stays empty.
         */
        private java.util.List<android.view.View> feedWindowRoots() throws ReflectiveOperationException {
            try {
                return windowRoots();
            } catch (Exception noRoots) {
                // Hidden-API refusal: the current activity's window is the next best place.
                android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                        .getMethod("getActivity").invoke(null);
                if (activity == null || activity.getWindow() == null) return java.util.Collections.emptyList();
                return java.util.Collections.singletonList(activity.getWindow().getDecorView());
            }
        }

        /**
         * The first Aweme reachable from a feed cell: its views, their tags (the pager's view
         * holder) and the app's own fields up to three objects deep, breadth first so the cell's
         * own video comes before anything a neighbour reference leads to.
         */
        private static Object heldAweme(android.view.View cell, Class<?> awemeClass) {
            java.util.Set<Object> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            java.util.ArrayDeque<Object[]> queue = new java.util.ArrayDeque<>();
            java.util.ArrayDeque<android.view.View> views = new java.util.ArrayDeque<>();
            views.add(cell);
            while (!views.isEmpty()) {
                android.view.View view = views.poll();
                queue.add(new Object[] { view, 0 });
                if (view.getTag() != null) queue.add(new Object[] { view.getTag(), 1 });
                if (view instanceof android.view.ViewGroup) {
                    android.view.ViewGroup group = (android.view.ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) views.add(group.getChildAt(i));
                }
            }
            int visited = 0;
            while (!queue.isEmpty() && visited < 4000) {
                Object[] next = queue.poll();
                Object value = next[0];
                int depth = (Integer) next[1];
                if (value == null || !seen.add(value)) continue;
                visited++;
                if (awemeClass.isInstance(value)) return value;
                if (depth >= 3) continue;
                for (Class<?> type = value.getClass(); type != null; type = type.getSuperclass()) {
                    String name = type.getName();
                    if (name.startsWith("java.") || name.startsWith("android.") || name.startsWith("androidx.")
                            || name.startsWith("kotlin.")) break;
                    for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                        Class<?> fieldType = field.getType();
                        if (fieldType.isPrimitive() || fieldType == String.class
                                || java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                        try {
                            field.setAccessible(true);
                            Object held = field.get(value);
                            if (held != null && !(held instanceof android.view.View)) {
                                queue.add(new Object[] { held, depth + 1 });
                            }
                        } catch (ReflectiveOperationException | RuntimeException unreadable) {
                            // A field the runtime won't open is just not a route to the video.
                        }
                    }
                }
            }
            return null;
        }

        /** Exact technical banner counts only. Never collect the search suggestion or other text. */
        private String bannerEvidence(String expectedId) throws Exception {
            Object aweme = currentAweme();
            if (aweme == null) return "aweme=null";
            Class<?> model = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme");
            Object raw = model.getMethod("getBanners").invoke(aweme);
            List<?> banners = raw instanceof List ? (List<?>) raw : Collections.emptyList();
            int search = 0, tako = 0, unknown = 0;
            for (Object banner : banners) {
                if (banner == null) { unknown++; continue; }
                Object key = banner.getClass().getField("bannerKey").get(banner);
                Object component = key == null ? null : key.getClass().getField("componentKey").get(key);
                if ("bottom_banner_search_rs".equals(component)) search++;
                else if ("bottom_banner_tako".equals(component)) tako++;
                else unknown++;
            }
            return "banners=" + banners.size() + "\nsearchBanners=" + search + "\ntakoBanners=" + tako
                    + "\notherBanners=" + unknown + "\nexpectedPublicVideo=" + (expectedId == null ? "not checked" :
                    String.valueOf(expectedId.equals(model.getMethod("getAid").invoke(aweme))));
        }

        /**
         * Plants, lists or clears two files in Hushfeed's media cache, one two days old and one
         * an hour old, for the start's sweep of files older than a day. Nothing but TikTok's own
         * uid can age a file there on a release build, so the probe does it from inside.
         * op=plant writes both, op=clear removes whichever is left, anything else lists them.
         */
        private String mediaCache(String op) {
            java.io.File directory = new java.io.File(app.getCacheDir(), "hushfeed-media");
            java.io.File dayOld = new java.io.File(directory, "probe-day-old.bin");
            java.io.File hourOld = new java.io.File(directory, "probe-hour-old.bin");
            long now = System.currentTimeMillis();
            if ("plant".equals(op)) {
                if (!directory.isDirectory() && !directory.mkdirs()) return "no cache directory";
                for (java.io.File file : new java.io.File[]{dayOld, hourOld}) {
                    try (java.io.FileOutputStream out = new java.io.FileOutputStream(file)) {
                        out.write(new byte[]{1});
                    } catch (java.io.IOException error) {
                        return "could not write " + file.getName() + ": " + error;
                    }
                }
                // Both, whatever the first answers, so a failure leaves neither at "now".
                boolean agedDay = dayOld.setLastModified(now - 48L * 3_600_000L);
                boolean agedHour = hourOld.setLastModified(now - 3_600_000L);
                if (!agedDay || !agedHour) return "could not age the files";
            } else if ("clear".equals(op)) {
                dayOld.delete();
                hourOld.delete();
            }
            return describe(dayOld, now) + " " + describe(hourOld, now);
        }

        private static String describe(java.io.File file, long now) {
            if (!file.exists()) return file.getName() + "=absent";
            return file.getName() + "=" + ((now - file.lastModified()) / 60_000L) + "min";
        }

        /**
         * The component keys of the current video's anchors (the strips above the caption) and
         * bottom banners, as TikTok names them: anchor_poi, anchor_3rdparty, bottom_banner_search_rs.
         * Identifiers only, never a strip's text.
         */
        private String stripKeys() throws Exception {
            Object aweme = currentAweme();
            if (aweme == null) return "aweme=null";
            Class<?> model = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme");
            List<String> anchorKeys = new ArrayList<>();
            Object anchors = model.getMethod("getAnchors").invoke(aweme);
            if (anchors instanceof List) {
                for (Object anchor : (List<?>) anchors) {
                    Object key = anchor == null ? null : anchor.getClass().getMethod("getComponentKey").invoke(anchor);
                    Object type = anchor == null ? null : optionalCall(anchor, "getType");
                    anchorKeys.add(safeKey(key) + "/" + (type instanceof Number ? type : "?"));
                }
            }
            List<String> bannerKeys = new ArrayList<>();
            Object banners = model.getMethod("getBanners").invoke(aweme);
            if (banners instanceof List) {
                for (Object banner : (List<?>) banners) {
                    Object key = banner == null ? null : banner.getClass().getField("bannerKey").get(banner);
                    Object component = key == null ? null : key.getClass().getField("componentKey").get(key);
                    bannerKeys.add(safeKey(component));
                }
            }
            return "anchors=" + anchorKeys + " banners=" + bannerKeys;
        }

        /** A component key as TikTok spells them, or a placeholder for anything that is not one. */
        private static String safeKey(Object key) {
            if (!(key instanceof String)) return "none";
            String text = (String) key;
            return text.matches("[a-z0-9_]{1,80}") ? text : "not-a-key";
        }

        private static Object optionalCall(Object target, String method) {
            try {
                return target.getClass().getMethod(method).invoke(target);
            } catch (Throwable ignored) {
                return null;
            }
        }

        /** Real current model and patched native getter, on a detached list. No place or creator text. */
        private String locationEvidence(String expectedId) throws Exception {
            Object aweme = currentAweme();
            if (aweme == null) return "aweme=null";
            Class<?> model = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme");
            Object raw = model.getMethod("getAnchors").invoke(aweme);
            List<?> anchors = raw instanceof List ? (List<?>) raw : Collections.emptyList();
            int locations = 0;
            for (Object anchor : anchors) {
                if (anchor != null && "anchor_poi".equals(anchor.getClass().getMethod("getComponentKey").invoke(anchor))) locations++;
            }
            Class<?> rule = loader.loadClass("app.morphe.extension.tiktok.feedfilter.LocationBadgeFilter");
            boolean classified = (Boolean) rule.getMethod("hasBadge", model).invoke(null, aweme);
            List<?> display = (List<?>) rule.getMethod("visibleAnchors", List.class).invoke(null, anchors);
            Class<?> feed = loader.loadClass("com.ss.android.ugc.aweme.feed.model.FeedItemList");
            Object response = feed.getConstructor().newInstance();
            Field items = feed.getDeclaredField("items");
            items.setAccessible(true);
            items.set(response, new ArrayList<>(Collections.singletonList(aweme)));
            List<?> remaining = (List<?>) feed.getMethod("getItems").invoke(response);
            Object originalAfter = model.getMethod("getAnchors").invoke(aweme);
            return "anchors=" + anchors.size() + "\nlocationAnchors=" + locations
                    + "\nclassified=" + classified + "\ndisplayAnchors=" + display.size()
                    + "\noriginalAnchorsAfter=" + (originalAfter instanceof List ? ((List<?>) originalAfter).size() : 0)
                    + "\nfilterEnabled=" + valueOf(find("filter_location_videos"))
                    + "\nhideEnabled=" + valueOf(find("hide_location_labels"))
                    + "\nnativeGetterInput=1\nnativeGetterRemaining=" + remaining.size()
                    + "\nexpectedPublicVideo=" + (expectedId == null ? "not checked" :
                    String.valueOf(expectedId.equals(model.getMethod("getAid").invoke(aweme))));
        }

        private static String hostAndPath(android.net.Uri uri) {
            if (uri == null) return "null";
            return uri.getScheme() + "://" + uri.getHost() + uri.getPath();
        }

        /**
         * How many webview-bridges entries reach their Java object, read from the page's answer:
         * a JSON string holding the array, whose fifth element per entry lists the Java methods
         * that resolve. -1 when the answer can't be read.
         */
        private static int javaBridgesExposed(String value) {
            try {
                Object decoded = new org.json.JSONTokener(value).nextValue();
                if (!(decoded instanceof String)) return -1;
                JSONArray entries = new JSONArray((String) decoded);
                int count = 0;
                for (int i = 0; i < entries.length(); i++) {
                    JSONArray methods = entries.getJSONArray(i).optJSONArray(4);
                    if (methods != null && methods.length() > 0) count++;
                }
                return count;
            } catch (Exception unreadable) {
                return -1;
            }
        }

        /**
         * Which paid-series markers the current video carries. Strings are reported by length and
         * by whether they are a bare number, never by content, so no collection name is recorded.
         */
        private String seriesEvidence() throws Exception {
            Object aweme = currentAweme();
            if (aweme == null) return "aweme=null";
            Class<?> model = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme");
            Object info = model.getMethod("getMPaidContentInfo").invoke(aweme);
            StringBuilder out = new StringBuilder("isPaidContent=" + model.getMethod("isPaidContent").invoke(aweme));
            out.append("\ninfoPresent=").append(info != null);
            if (info != null) {
                for (String getter : new String[] {"getPaidCollectionId", "getCategory", "getDisplayPrompt",
                        "isPaidCollectionIntro", "isLimitedFreeShortDrama", "getShowSeriesPurchaseLabel",
                        "getShouldShowPreview", "getHasPurchased"}) {
                    out.append('\n').append(getter).append('=').append(info.getClass().getMethod(getter).invoke(info));
                }
                for (String getter : new String[] {"getCollectionName", "getEpisodeNumber", "getMiniDramaInfo",
                        "getBottomButtonText", "getVoucherId"}) {
                    Object value = info.getClass().getMethod(getter).invoke(info);
                    String text = value == null ? null : value.toString();
                    out.append('\n').append(getter).append('=').append(text == null ? "null"
                            : "length " + text.length() + (text.matches("-?[0-9]+") ? " number " + text : ""));
                }
                for (String getter : new String[] {"getPrice", "getCoverUrl", "getMiniDramaCardInfo"}) {
                    out.append('\n').append(getter).append("Present=")
                            .append(info.getClass().getMethod(getter).invoke(info) != null);
                }
            }
            try {
                Object filter = loader.loadClass(
                        "app.morphe.extension.tiktok.feedfilter.ContentMarkerFilters$SeriesFilter")
                        .getConstructor().newInstance();
                Method filtered = filter.getClass().getMethod("getFiltered", model);
                out.append("\nclassifiedSeries=").append(filtered.invoke(filter, aweme));
            } catch (Throwable unavailable) {
                out.append("\nclassifiedSeries=unavailable ").append(unavailable.getClass().getSimpleName());
            }
            out.append("\nhideSeries=").append(valueOf(find("hide_series")));
            // The playlist filter reads strings the same way, so its defaults are recorded too.
            Object mix = model.getMethod("getMixInfo").invoke(aweme);
            out.append("\nmixPresent=").append(mix != null);
            if (mix != null) {
                for (String name : new String[] {"mixId", "mixName"}) {
                    Object value = null;
                    for (Class<?> type = mix.getClass(); type != null && value == null; type = type.getSuperclass()) {
                        try {
                            Field field = type.getDeclaredField(name);
                            field.setAccessible(true);
                            value = field.get(mix);
                        } catch (NoSuchFieldException absent) {
                            // keep climbing
                        }
                    }
                    String text = value == null ? null : value.toString();
                    out.append('\n').append(name).append('=').append(text == null ? "null"
                            : "length " + text.length() + (text.matches("-?[0-9]+") && text.length() < 3 ? " number " + text : ""));
                }
            }
            try {
                Object filter = loader.loadClass(
                        "app.morphe.extension.tiktok.feedfilter.ContentMarkerFilters$PlaylistFilter")
                        .getConstructor().newInstance();
                out.append("\nclassifiedPlaylist=")
                        .append(filter.getClass().getMethod("getFiltered", model).invoke(filter, aweme));
            } catch (Throwable unavailable) {
                out.append("\nclassifiedPlaylist=unavailable ").append(unavailable.getClass().getSimpleName());
            }
            return out.toString();
        }

        /**
         * The marker fields the content filters read, for every video TikTok has loaded on the
         * current screen, one line each: a key for dropping repeats, the verdicts of the live
         * filters, and the shape of every field they read.
         *
         * <p>Only shapes leave the phone. Booleans stay. Numbers record whether their int and
         * long views are zero plus one of four text classes. Text and unknown objects record only
         * blank, positive integer, non-positive integer or other. Collection and map sizes are
         * capped. The key is the first 12 hex digits of a SHA-256 of the video id, which the host
         * drops before anything is committed. Every field is read through Hushfeed's own Reflect,
         * getter first and field second, which is exactly the read the filters make.
         */
        private List<String> markerCorpus(String route) throws Exception {
            android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                    .getMethod("getActivity").invoke(null);
            if (activity == null) return Collections.singletonList("{\"error\":\"no activity\"}");
            Class<?> model = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme");
            java.util.IdentityHashMap<Object, Boolean> seen = new java.util.IdentityHashMap<>();
            List<Object> videos = new ArrayList<>();
            List<android.view.View> views = new ArrayList<>();
            views.add(activity.getWindow().getDecorView());
            for (int index = 0; index < views.size(); index++) {
                android.view.View view = views.get(index);
                if (view instanceof android.view.ViewGroup) {
                    android.view.ViewGroup group = (android.view.ViewGroup) view;
                    for (int child = 0; child < group.getChildCount(); child++) views.add(group.getChildAt(child));
                }
                Object adapter = null;
                try {
                    adapter = view.getClass().getMethod("getAdapter").invoke(view);
                } catch (NoSuchMethodException none) {
                    // not an adapter view
                }
                if (adapter != null) collectVideos(adapter, model, seen, videos);
            }
            // The feed pager's adapter does not hold its list where a walk can reach it, so the
            // videos Hushfeed saw bound (up to 16, CurrentVideoAuthor.RECENT) are added as well.
            try {
                Field recent = loader.loadClass("app.morphe.extension.tiktok.blockauthor.CurrentVideoAuthor")
                        .getDeclaredField("RECENT");
                recent.setAccessible(true);
                Map<?, ?> map = (Map<?, ?>) recent.get(null);
                List<Object> items;
                synchronized (map) {
                    items = new ArrayList<>(map.values());
                }
                for (Object item : items) {
                    Field aweme = item.getClass().getDeclaredField("aweme");
                    aweme.setAccessible(true);
                    Object video = aweme.get(item);
                    if (model.isInstance(video) && seen.put(video, Boolean.TRUE) == null) videos.add(video);
                }
            } catch (Throwable unavailable) {
                Log.w(TAG, "marker-corpus: recent binds unavailable, adapters only", unavailable);
            }
            String[] filterNames = {"AiGeneratedFilter", "PaidPartnershipFilter", "SeriesFilter", "PlaylistFilter",
                    "DramaFilter"};
            String[] markerNames = {"ai", "paid", "series", "playlist", "drama"};
            Object[] filters = new Object[filterNames.length];
            for (int i = 0; i < filterNames.length; i++) {
                try {
                    filters[i] = loader.loadClass("app.morphe.extension.tiktok.feedfilter.ContentMarkerFilters$"
                            + filterNames[i]).getConstructor().newInstance();
                } catch (ClassNotFoundException olderBuild) {
                    // A Hushfeed build from before this filter: its verdict is left out, not guessed.
                    Log.w(TAG, "marker-corpus: this build has no " + filterNames[i]);
                }
            }
            Method property = loader.loadClass("app.morphe.extension.tiktok.blockauthor.Reflect")
                    .getMethod("property", Object.class, String.class, String.class);
            java.security.MessageDigest sha = java.security.MessageDigest.getInstance("SHA-256");
            List<String> lines = new ArrayList<>();
            for (Object video : videos) {
                JSONArray markers = new JSONArray();
                for (int i = 0; i < filters.length; i++) {
                    if (filters[i] == null) continue;
                    Object matched = filters[i].getClass().getMethod("getFiltered", model).invoke(filters[i], video);
                    if (Boolean.TRUE.equals(matched)) markers.put(markerNames[i]);
                }
                JSONObject line = new JSONObject();
                Object aid = model.getMethod("getAid").invoke(video);
                byte[] digest = sha.digest(String.valueOf(aid).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                StringBuilder key = new StringBuilder();
                for (int i = 0; i < 6; i++) key.append(String.format(Locale.ROOT, "%02x", digest[i] & 0xff));
                line.put("key", key.toString());
                line.put("markers", markers);
                line.put("shape", markerShape(video, property));
                lines.add(line.toString());
            }
            return lines;
        }

        /** Breadth-first through an adapter's own objects, at most four levels, for loaded videos. */
        private static void collectVideos(Object root, Class<?> model,
                java.util.IdentityHashMap<Object, Boolean> seen, List<Object> videos) {
            List<Object> level = new ArrayList<>();
            level.add(root);
            for (int depth = 0; depth < 5 && !level.isEmpty(); depth++) {
                List<Object> next = new ArrayList<>();
                for (Object node : level) {
                    if (node == null || seen.put(node, Boolean.TRUE) != null || seen.size() > 50_000) continue;
                    if (model.isInstance(node)) {
                        videos.add(node);
                        continue;
                    }
                    if (node instanceof Collection) {
                        next.addAll((Collection<?>) node);
                    } else if (node instanceof Map) {
                        next.addAll(((Map<?, ?>) node).values());
                    } else if (node.getClass().isArray() && !node.getClass().getComponentType().isPrimitive()) {
                        for (int i = 0; i < Array.getLength(node); i++) next.add(Array.get(node, i));
                    } else if (depth < 4 && worthOpening(node)) {
                        for (Class<?> type = node.getClass(); type != null && worthOpening(type.getName()); type = type.getSuperclass()) {
                            for (Field field : type.getDeclaredFields()) {
                                if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                                try {
                                    field.setAccessible(true);
                                    next.add(field.get(node));
                                } catch (Throwable unreadable) {
                                    // skip it
                                }
                            }
                        }
                    }
                }
                level = next;
            }
        }

        /** TikTok's own model and adapter classes, never views, contexts or the platform. */
        private static boolean worthOpening(Object node) {
            if (node instanceof android.view.View || node instanceof Context) return false;
            return worthOpening(node.getClass().getName());
        }

        private static boolean worthOpening(String name) {
            return name.startsWith("com.ss.") || name.startsWith("com.bytedance.") || name.startsWith("X.")
                    || name.startsWith("androidx.recyclerview.") || name.startsWith("androidx.viewpager");
        }

        /** The fields ContentMarkerFilters reads, as privacy-safe typed tokens. */
        private static JSONObject markerShape(Object video, Method property) throws Exception {
            JSONObject shape = new JSONObject();
            shape.put("aigcInfo", struct(read(property, video, "getAigcInfo", "aigcInfo"), property,
                    "getAIGCLabelType", "aigcLabelType"));
            shape.put("moderationAigcInfo", struct(read(property, video, "getModerationAigcInfo", "moderationAigcInfo"),
                    property, "getModerationAigcLabelType", "moderationAigcLabelType",
                    "getModerationUserLabelStatus", "moderationUserLabelStatus"));
            shape.put("brandContentAccounts", token(read(property, video, "getBrandContentAccounts", "brandContentAccounts")));
            shape.put("commerceVideoAuthInfo", struct(read(property, video, "getCommerceVideoAuthInfo", "commerceVideoAuthInfo"),
                    property, "isBrandedContent", "isBrandedContent", "isBrandOrganicContent", "isBrandOrganicContent",
                    "getBrandedContentType", "brandedContentType", "getBrandOrganicType", "brandOrganicType",
                    "getEcSearchBoBcLabelText", "ecSearchBoBcLabelText", "isCommerce", "isCommerce"));
            shape.put("commercialVideoInfo", token(read(property, video, "getCommercialVideoInfo", "commercialVideoInfo")));
            shape.put("isPaidContent", token(read(property, video, "isPaidContent", "isPaidContent")));
            Object paidInfo = read(property, video, "getMPaidContentInfo", "mPaidContentInfo");
            Object paidShape = struct(paidInfo,
                    property, "getPaidCollectionId", "paidCollectionId", "getCollectionName", "collectionName",
                    "getEpisodeNumber", "episodeNumber", "isPaidCollectionIntro", "isPaidCollectionIntro",
                    "isLimitedFreeShortDrama", "isLimitedFreeShortDrama", "getMiniDramaInfo", "miniDramaInfo");
            // The Series category is compared with one value (MINI_DRAMA, 1), so it is kept exactly.
            if (paidShape instanceof JSONObject) {
                ((JSONObject) paidShape).put("category", exact(read(property, paidInfo, "getCategory", "category")));
            }
            shape.put("mPaidContentInfo", paidShape);
            // The inserted card's type is compared with one value too (92 is a drama card).
            Object insert = read(property, video, "getCardInsertInfo", "cardInsertInfo");
            shape.put("cardInsertInfo", insert == null ? JSONObject.NULL
                    : new JSONObject().put("cardType", exact(read(property, insert, "getCardType", "cardType"))));
            // The drama card hangs off PaidContentInfo. It is recorded as a field of its own so a
            // shape stays one struct deep.
            shape.put("miniDramaCardInfo", struct(paidInfo == null ? null
                    : read(property, paidInfo, "getMiniDramaCardInfo", "miniDramaCardInfo"),
                    property, "getCardType", "cardType", "getDramas", "dramas"));
            shape.put("playlist_info", struct(read(property, video, "getPlaylist_info", "playlist_info"),
                    property, "getMixId", "mixId"));
            shape.put("mixInfo", struct(read(property, video, "getMixInfo", "mixInfo"), property,
                    "getMixId", "mixId", "getMixName", "mixName"));
            return shape;
        }

        private static Object read(Method property, Object target, String getter, String field) throws Exception {
            return property.invoke(null, target, getter, field);
        }

        /** A struct as {field: token}, from getter and field name pairs, or JSON null when absent. */
        private static Object struct(Object value, Method property, String... pairs) throws Exception {
            if (value == null) return JSONObject.NULL;
            JSONObject out = new JSONObject();
            for (int i = 0; i < pairs.length; i += 2) out.put(pairs[i + 1], token(read(property, value, pairs[i], pairs[i + 1])));
            return out;
        }

        /**
         * A small whole number kept as it is, for the enum-like values a filter compares with one
         * value. Anything else falls back to the ordinary token.
         */
        private static Object exact(Object value) throws Exception {
            if (value instanceof Number) {
                Number number = (Number) value;
                if (Math.abs(number.longValue()) <= 10_000L && number.doubleValue() == number.longValue()) {
                    return new JSONObject().put("n", number.longValue());
                }
            }
            return token(value);
        }

        /** One value as a typed token that keeps what the filters test and drops what identifies. */
        private static Object token(Object value) throws Exception {
            if (value == null) return JSONObject.NULL;
            JSONObject out = new JSONObject();
            if (value instanceof Boolean) {
                out.put("b", value);
            } else if (value instanceof Number) {
                Number number = (Number) value;
                out.put("num", "i" + (number.intValue() == 0 ? "0" : "1")
                        + "l" + (number.longValue() == 0L ? "0" : "1") + textShape(value));
            } else if (value instanceof CharSequence) {
                out.put("txt", textShape(value));
            } else if (value instanceof Collection) {
                out.put("c", Math.min(((Collection<?>) value).size(), 10_000));
            } else if (value instanceof Map) {
                out.put("m", Math.min(((Map<?, ?>) value).size(), 10_000));
            } else {
                out.put("obj", textShape(value));
            }
            return out;
        }

        /** What Reflect.string and SeriesFilter.isEpisode can learn without retaining the text. */
        private static String textShape(Object value) {
            String text = value.toString().trim();
            if (text.isEmpty()) return "b";
            try {
                return Long.parseLong(text) > 0L ? "p" : "z";
            } catch (NumberFormatException notALong) {
                return "x";
            }
        }

        /** Finds the fixed disclosure label and reports only its native view structure. */
        private List<String> commissionViewEvidence() throws Exception {
            android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                    .getMethod("getActivity").invoke(null);
            if (activity == null) return Collections.singletonList("activity=null");
            android.view.View root = activity.getWindow().getDecorView();
            List<android.view.View> queue = new ArrayList<>();
            queue.add(root);
            List<android.view.View> found = new ArrayList<>();
            for (int index = 0; index < queue.size(); index++) {
                android.view.View view = queue.get(index);
                if (view instanceof android.widget.TextView) {
                    CharSequence value = ((android.widget.TextView) view).getText();
                    if (value != null && "Creator earns commission".contentEquals(value)) {
                        found.add(view);
                    }
                }
                if (view instanceof android.view.ViewGroup) {
                    android.view.ViewGroup group = (android.view.ViewGroup) view;
                    for (int child = 0; child < group.getChildCount(); child++) {
                        queue.add(group.getChildAt(child));
                    }
                }
            }

            List<String> out = new ArrayList<>();
            out.add("activity=" + activity.getClass().getName()
                    + ",visited=" + queue.size() + ",matches=" + found.size());
            for (int match = 0; match < found.size(); match++) {
                android.view.View current = found.get(match);
                for (int depth = 0; current != null && depth < 10; depth++) {
                    android.graphics.Rect bounds = new android.graphics.Rect();
                    current.getGlobalVisibleRect(bounds);
                    Object tag = current.getTag();
                    out.add("match=" + match + ",depth=" + depth
                            + ",class=" + current.getClass().getName()
                            + ",id=" + safeResourceName(current)
                            + ",shown=" + current.isShown()
                            + ",attached=" + current.isAttachedToWindow()
                            + ",visibility=" + current.getVisibility()
                            + ",bounds=" + bounds.flattenToString()
                            + ",tag=" + (tag == null ? "null" : tag.getClass().getName()));
                    addViewObjectFields("match=" + match + ",depth=" + depth, current, out);
                    android.view.ViewParent parent = current.getParent();
                    current = parent instanceof android.view.View
                            ? (android.view.View) parent : null;
                }
            }
            return out;
        }

        /**
         * The video's renditions as a chosen-quality download sees them: each entry of the backing
         * bitRate field through Hushfeed's own QualitySelector.describe (gear name and height).
         */
        private static String gearList(ClassLoader loader, Object video) {
            if (video == null) return "none";
            try {
                // The way a download reads them: getRawBitRate, else the field under either name.
                Object rates = optional(video, "getRawBitRate");
                for (String name : new String[]{"bitRateList", "bitRate"}) {
                    if (rates != null) break;
                    for (Class<?> c = video.getClass(); c != null && rates == null; c = c.getSuperclass()) {
                        try {
                            java.lang.reflect.Field field = c.getDeclaredField(name);
                            field.setAccessible(true);
                            rates = field.get(video);
                        } catch (NoSuchFieldException next) { }
                    }
                }
                if (!(rates instanceof java.util.List)) return "none";
                Method describe = loader.loadClass("app.morphe.extension.tiktok.download.QualitySelector")
                        .getMethod("describe", Object.class);
                StringBuilder out = new StringBuilder("[");
                for (Object gear : (java.util.List<?>) rates) {
                    if (out.length() > 1) out.append(", ");
                    // With TikTok's codec code (is_bytevc1) and its format string.
                    out.append(describe.invoke(null, gear)).append(" codec ").append(optional(gear, "isBytevc1"))
                            .append(' ').append(optional(gear, "getFormat"));
                }
                return out.append(']').toString().replace(' ', '_');
            } catch (ReflectiveOperationException | RuntimeException failure) {
                return "?(" + failure.getClass().getSimpleName() + ")";
            }
        }

        /**
         * The video's caption entries (language/format, from captionModel.captionList) and how many
         * subtitle tracks Hushfeed's own SubtitleDownloads.tracks makes of them for "all".
         */
        private static String captionList(ClassLoader loader, Object video) {
            try {
                Object model = optional(video, "getCaptionModel");
                if (model == null) return "none";
                java.lang.reflect.Field field = model.getClass().getDeclaredField("captionList");
                field.setAccessible(true);
                Object list = field.get(model);
                if (!(list instanceof java.util.List)) return "empty";
                StringBuilder out = new StringBuilder("[");
                for (Object caption : (java.util.List<?>) list) {
                    if (out.length() > 1) out.append(',');
                    out.append(optional(caption, "getLanguageCode")).append('/').append(optional(caption, "getFormat"));
                }
                Method tracks = loader.loadClass("app.morphe.extension.tiktok.download.SubtitleDownloads")
                        .getDeclaredMethod("tracks", Object.class, String.class, java.util.Locale.class);
                tracks.setAccessible(true);
                Object found = tracks.invoke(null, video, "all", java.util.Locale.getDefault());
                return out.append("]tracks").append(found instanceof java.util.List ? ((java.util.List<?>) found).size() : -1).toString();
            } catch (ReflectiveOperationException | RuntimeException failure) {
                return "?(" + failure.getClass().getSimpleName() + ")";
            }
        }

        /** A view's class, id name, top in its window, height and visibility. */
        private static String describeView(android.view.View view) {
            if (view == null) return "null";
            int[] at = new int[2];
            view.getLocationInWindow(at);
            String id = "";
            try {
                if (view.getId() != android.view.View.NO_ID) id = "/" + view.getResources().getResourceEntryName(view.getId());
            } catch (RuntimeException unnamed) {
                id = "/#" + Integer.toHexString(view.getId());
            }
            return view.getClass().getSimpleName() + id + " y=" + at[1] + " h=" + view.getHeight() + " vis=" + view.getVisibility();
        }

        /** A no-argument getter's value, or null when the target or the getter is missing. */
        private static Object optional(Object target, String getter) {
            if (target == null) return null;
            try {
                return target.getClass().getMethod(getter).invoke(target);
            } catch (ReflectiveOperationException | RuntimeException missing) {
                return null;
            }
        }

        private static boolean blank(Object value) {
            return value == null || String.valueOf(value).trim().isEmpty();
        }

        /** Whether the author has a LIVE room open, from the room id their model carries. */
        private static Object authorLive(Object creator) {
            if (creator == null) return "unknown";
            Object room = optional(creator, "getRoomId");
            if (!(room instanceof Number)) room = fieldValue(creator, "roomId");
            return room instanceof Number ? ((Number) room).longValue() > 0 : "unknown";
        }

        /**
         * A video count as a bucket. Below 10,000 TikTok writes a count out whole (2,447), so a
         * check on abbreviated counts needs the top bucket. It still reads as over1000 to a
         * pattern looking for that.
         */
        private static String countBucket(Object count) {
            if (!(count instanceof Number)) return "unknown";
            long value = ((Number) count).longValue();
            return value <= 100 ? "100orFewer" : value <= 1000 ? "1000orFewer" : value < 10000 ? "over1000" : "over10000";
        }

        /** Seconds since {@code createTime} (TikTok's post time in seconds), or "unknown". */
        private static String postedAgo(Object createTime) {
            if (!(createTime instanceof Number) || ((Number) createTime).longValue() <= 0) return "unknown";
            return String.valueOf(System.currentTimeMillis() / 1000 - ((Number) createTime).longValue());
        }

        /** TikTok's caption strip shown, with the view that draws its cue visible at a height. */
        private static boolean captionDrawn(int strip, int drawn) throws Exception {
            if (strip == 0 || drawn == 0) return false;
            java.util.ArrayDeque<android.view.View> pending = new java.util.ArrayDeque<>(windowRoots());
            while (!pending.isEmpty()) {
                android.view.View view = pending.removeFirst();
                if (!(view instanceof android.view.ViewGroup)) continue;
                android.view.ViewGroup group = (android.view.ViewGroup) view;
                boolean isStrip = view.getId() == strip && view.isShown();
                for (int i = 0; i < group.getChildCount(); i++) {
                    android.view.View child = group.getChildAt(i);
                    if (isStrip && child.getId() == drawn && child.getVisibility() == android.view.View.VISIBLE
                            && child.getHeight() > 0) return true;
                    pending.add(child);
                }
            }
            return false;
        }

        /** A view's own text Layout, when it keeps one in a field (TikTok's caption view does). */
        private static android.text.Layout layoutOf(android.view.View view) {
            for (Class<?> type = view.getClass(); type != null && type != android.view.View.class; type = type.getSuperclass()) {
                for (Field field : type.getDeclaredFields()) {
                    if (!android.text.Layout.class.isAssignableFrom(field.getType())) continue;
                    try {
                        field.setAccessible(true);
                        Object value = field.get(view);
                        if (value instanceof android.text.Layout) return (android.text.Layout) value;
                    } catch (ReflectiveOperationException | RuntimeException unreadable) {
                        // The next field, or none.
                    }
                }
            }
            return null;
        }

        /** An address's frame as WxH from its getWidth and getHeight, or none. */
        /** An id by its last six characters, enough to match two reads without logging it whole. */
        private static String tail(Object id) {
            if (id == null) return "null";
            String text = String.valueOf(id);
            return text.isEmpty() ? "empty" : text.length() <= 6 ? text : text.substring(text.length() - 6);
        }

        /** The idreset action: ids before, the reset and how it answered, ids after. */
        private static void idReset(Context context, ClassLoader loader, long timeout, boolean readOnly) {
            try {
                Class<?> appLog = loader.loadClass("com.bytedance.applog.AppLog");
                Class<?> register = loader.loadClass("com.ss.android.deviceregister.DeviceRegisterManager");
                Log.i(TAG, "ok idreset before" + registeredIds(context, appLog, register));
                if (readOnly) return;
                // 47.9.3's reset callback: LIZ() when the timeout runs out, LIZIZ(installInfo)
                // when new install info arrives.
                Class<?> callbackType = loader.loadClass("X.1Kga");
                final java.util.concurrent.CountDownLatch answered = new java.util.concurrent.CountDownLatch(1);
                final String[] outcome = {"no answer"};
                Object callback = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{callbackType},
                        (self, method, args) -> {
                            switch (method.getName()) {
                                case "LIZ":
                                    outcome[0] = "timeout";
                                    answered.countDown();
                                    return null;
                                case "LIZIZ":
                                    outcome[0] = "new install info";
                                    answered.countDown();
                                    return null;
                                case "hashCode":
                                    return System.identityHashCode(self);
                                case "equals":
                                    return self == args[0];
                                case "toString":
                                    return "HushfeedProbeIdReset";
                                default:
                                    return null;
                            }
                        });
                long start = android.os.SystemClock.elapsedRealtime();
                appLog.getMethod("resetAndReInstall", long.class, callbackType).invoke(null, timeout, callback);
                long returned = android.os.SystemClock.elapsedRealtime() - start;
                boolean came = answered.await(timeout + 10_000L, java.util.concurrent.TimeUnit.MILLISECONDS);
                Log.i(TAG, "ok idreset returned after " + returned + " ms, "
                        + (came ? outcome[0] : "callback never came") + " after "
                        + (android.os.SystemClock.elapsedRealtime() - start) + " ms");
                Log.i(TAG, "ok idreset after" + registeredIds(context, appLog, register));
            } catch (Throwable error) {
                Log.e(TAG, "idreset failed", error);
            }
        }

        /** The idreset where step: each file under TikTok's data folder holding either id. */
        private static void idFiles(Context context, ClassLoader loader) {
            try {
                Class<?> appLog = loader.loadClass("com.bytedance.applog.AppLog");
                String did = String.valueOf(appLog.getMethod("getDid").invoke(null));
                String iid = String.valueOf(appLog.getMethod("getIid").invoke(null));
                if (did.length() < 8 || iid.length() < 8) {
                    Log.i(TAG, "ok idreset where: no ids registered yet");
                    return;
                }
                java.io.File root = context.getDataDir();
                java.util.ArrayDeque<java.io.File> todo = new java.util.ArrayDeque<>();
                todo.add(root);
                int scanned = 0;
                while (!todo.isEmpty()) {
                    java.io.File file = todo.poll();
                    java.io.File[] children = file.listFiles();
                    if (children != null) {
                        Collections.addAll(todo, children);
                        continue;
                    }
                    if (!file.isFile() || file.length() > 8L * 1024 * 1024) continue;
                    scanned++;
                    byte[] bytes;
                    try (java.io.FileInputStream in = new java.io.FileInputStream(file)) {
                        bytes = new byte[(int) file.length()];
                        int read = 0;
                        while (read < bytes.length) {
                            int n = in.read(bytes, read, bytes.length - read);
                            if (n < 0) break;
                            read += n;
                        }
                    } catch (java.io.IOException unreadable) {
                        continue;
                    }
                    String text = new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1);
                    boolean hasDid = text.contains(did), hasIid = text.contains(iid);
                    if (hasDid || hasIid) {
                        Log.i(TAG, "ok idreset holds" + (hasDid ? " did" : "") + (hasIid ? " iid" : "") + ": "
                                + root.toURI().relativize(file.toURI()).getPath());
                    }
                }
                Log.i(TAG, "ok idreset where done, " + scanned + " files read");
            } catch (Throwable error) {
                Log.e(TAG, "idreset where failed", error);
            }
        }

        /** Each id TikTok registers, as a short hash ("-" when empty). */
        private static String registeredIds(Context context, Class<?> appLog, Class<?> register) {
            StringBuilder out = new StringBuilder();
            String[][] getters = {
                    {"did", "getDid"}, {"iid", "getIid"}, {"openudid", "getOpenUdid"},
                    {"clientudid", "getClientUdid"},
            };
            for (String[] getter : getters) out.append(' ').append(getter[0]).append('=').append(idHash(appLog, getter[1]));
            String[][] backups = {{"didBackup", "getDeviceIdWithBackup"}, {"iidBackup", "getInstallIdWithBackup"}};
            for (String[] getter : backups) out.append(' ').append(getter[0]).append('=').append(idHash(register, getter[1]));
            String cdid;
            try {
                cdid = idText(register.getMethod("getCdid", Context.class).invoke(null, context));
            } catch (Throwable error) {
                cdid = "<" + error.getClass().getSimpleName() + ">";
            }
            return out.append(" cdid=").append(cdid).toString();
        }

        private static String idHash(Class<?> owner, String getter) {
            try {
                return idText(owner.getMethod(getter).invoke(null));
            } catch (Throwable error) {
                return "<" + error.getClass().getSimpleName() + ">";
            }
        }

        private static String idText(Object id) {
            String text = id == null ? "" : String.valueOf(id);
            return text.isEmpty() ? "-" : Integer.toHexString(text.hashCode() & 0xffff) + "/" + text.length();
        }

        /** A Kotlin two-argument callback's call, logged with what TikTok passed it. */
        private static Object answer(java.lang.reflect.Method method, Object[] args, Object unit, String which) {
            switch (method.getName()) {
                case "invoke":
                    StringBuilder out = new StringBuilder("collect ").append(which);
                    if (args != null) {
                        for (Object arg : args) {
                            out.append(" | ").append(arg == null ? "null" : arg.getClass().getName())
                                    .append(' ').append(arg == null ? "" : String.valueOf(arg));
                        }
                    }
                    Log.i(TAG, out.toString());
                    return unit;
                case "hashCode":
                    return System.identityHashCode(method);
                case "equals":
                    return args != null && args.length == 1 && args[0] == null;
                default:
                    return "collect " + which + " callback";
            }
        }

        /** How many URLs an address holds, the frame it claims, and the first one's host and path. */
        private static String addressReport(Object address) {
            if (address == null) return "none";
            Object urls = optional(address, "getUrlList");
            int count = urls instanceof java.util.List ? ((java.util.List<?>) urls).size() : -1;
            String first = count > 0
                    ? hostAndPath(android.net.Uri.parse(String.valueOf(((java.util.List<?>) urls).get(0)))) : "-";
            return count + "urls," + frame(address) + "," + first;
        }

        private static String frame(Object address) {
            if (address == null) return "none";
            return optional(address, "getWidth") + "x" + optional(address, "getHeight");
        }

        /**
         * Its lines, width and how many lines end inside a word, never the text itself, then the
         * weight it draws at: the typeface's and the paint's variation settings (Caption boldness).
         */
        private static String layoutReport(android.text.Layout layout) {
            CharSequence text = layout.getText();
            int inWords = 0;
            for (int i = 0; i < layout.getLineCount() - 1; i++) {
                int end = layout.getLineEnd(i);
                if (end > 0 && end < text.length() && Character.isLetterOrDigit(text.charAt(end - 1))
                        && Character.isLetterOrDigit(text.charAt(end))) inWords++;
            }
            android.text.TextPaint paint = layout.getPaint();
            android.graphics.Typeface face = paint.getTypeface();
            String weight = face == null ? "none" : android.os.Build.VERSION.SDK_INT >= 28
                    ? String.valueOf(face.getWeight()) : face.isBold() ? "bold" : "normal";
            String variation = android.os.Build.VERSION.SDK_INT >= 26 ? paint.getFontVariationSettings() : null;
            return "lines" + layout.getLineCount() + "/w" + layout.getWidth() + "/inWords" + inWords
                    + "/weight" + weight + "/fakeBold" + paint.isFakeBoldText()
                    + "/var" + (variation == null ? "none" : variation.replace(' ', '_'));
        }

        private static Object staticField(Class<?> owner, String name) throws ReflectiveOperationException {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(null);
        }

        /** One holdpath waypoint, "x,y,ms". */
        private static float[] holdPoint(String point) {
            String[] parts = point.trim().split(",");
            if (parts.length != 3) throw new IllegalArgumentException("waypoint is not x,y,ms: " + point);
            return new float[]{Float.parseFloat(parts[0]), Float.parseFloat(parts[1]), Float.parseFloat(parts[2])};
        }

        /** What the hold speed bubble holds: the step speed it's on, and the hold's flags. */
        private static String holdState(Class<?> hud) throws ReflectiveOperationException {
            float[] steps = (float[]) staticField(hud, "steps");
            int index = (Integer) staticField(hud, "index");
            Object shown = ((java.lang.ref.Reference<?>) staticField(hud, "bubble")).get();
            return "speed=" + (index >= 0 && index < steps.length ? String.valueOf(steps[index]) : "none")
                    + " holding=" + staticField(hud, "holding") + " sliding=" + staticField(hud, "sliding")
                    + " vertical=" + staticField(hud, "vertical") + " pulled=" + staticField(hud, "pulled")
                    + " slid=" + staticField(hud, "slidSpeed") + " bubble=" + (shown != null);
        }

        private static String safeResourceName(android.view.View view) {
            if (view.getId() == android.view.View.NO_ID) return "none";
            try {
                return view.getResources().getResourceName(view.getId());
            } catch (Throwable ignored) {
                return "numeric";
            }
        }

        private static void addViewObjectFields(
                String prefix,
                android.view.View view,
                List<String> out
        ) {
            int emitted = 0;
            for (Class<?> current = view.getClass(); current != null
                    && current != android.view.View.class && current != Object.class;
                 current = current.getSuperclass()) {
                String owner = current.getName();
                if (owner.startsWith("android.") || owner.startsWith("java.")) continue;
                for (Field field : current.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers()) || ++emitted > 64) continue;
                    try {
                        field.setAccessible(true);
                        Object value = field.get(view);
                        if (value == null || value instanceof CharSequence
                                || value instanceof Number || value instanceof Boolean) {
                            continue;
                        }
                        out.add(prefix + ",owner=" + owner + ",field=" + field.getName()
                                + ",declared=" + field.getType().getName()
                                + ",value=" + value.getClass().getName());
                    } catch (Throwable ignored) {
                        // A hidden framework field is irrelevant to the custom renderer shape.
                    }
                }
            }
        }

        private static void addRelevantMembers(
                String prefix,
                Object target,
                List<String> out,
                boolean includeMethods
        ) {
            if (target == null) return;
            int before = out.size();
            Class<?> type = target.getClass();
            for (Class<?> current = type; current != null && current != Object.class;
                 current = current.getSuperclass()) {
                for (Field field : current.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers()) || !isCommerceMember(field.getName())) {
                        continue;
                    }
                    try {
                        field.setAccessible(true);
                        addSafeValue(prefix + ".field." + field.getName(), field.get(target), out);
                    } catch (Throwable error) {
                        out.add(prefix + ".field." + field.getName() + "=unreadable");
                    }
                }
            }

            if (includeMethods) {
                for (Method method : type.getMethods()) {
                    String name = method.getName();
                    if (method.getParameterTypes().length != 0
                            || method.getReturnType() == void.class
                            || !(name.startsWith("get") || name.startsWith("is"))
                            || !isCommerceMember(name)) {
                        continue;
                    }
                    try {
                        method.setAccessible(true);
                        addSafeValue(prefix + ".method." + name, method.invoke(target), out);
                    } catch (Throwable error) {
                        out.add(prefix + ".method." + name + "=unreadable");
                    }
                }
            }

            if (out.size() == before) out.add(prefix + "=no-relevant-members");
        }

        private static boolean isCommerceMember(String name) {
            String lower = name.toLowerCase(Locale.ROOT);
            return lower.contains("anchor")
                    || lower.contains("commerce")
                    || lower.contains("paid")
                    || lower.contains("product")
                    || lower.contains("affiliate")
                    || lower.contains("commission")
                    || lower.contains("disclosure")
                    || lower.contains("promotion")
                    || lower.contains("sponsor")
                    || lower.contains("shop")
                    || lower.contains("ecom");
        }

        private static void addSafeValue(String name, Object value, List<String> out) {
            addSafeValue(name, value, out, true);
        }

        private static void addSafeValue(
                String name,
                Object value,
                List<String> out,
                boolean descend
        ) {
            if (value == null) {
                out.add(name + "=null");
                return;
            }
            if (value instanceof CharSequence) {
                String text = value.toString();
                String lower = text.toLowerCase(Locale.ROOT);
                out.add(name + "=string"
                        + ",len=" + text.length()
                        + ",hash=" + Integer.toHexString(text.hashCode())
                        + ",commission=" + lower.contains("commission")
                        + ",affiliate=" + lower.contains("affiliate")
                        + ",disclosure=" + lower.contains("disclosure")
                        + ",paid=" + lower.contains("paid")
                        + ",sponsored=" + lower.contains("sponsor")
                        + ",product=" + lower.contains("product"));
                if (name.endsWith(".field.extra")) addJsonShape(name, text, out);
                return;
            }
            if (value instanceof Boolean) {
                out.add(name + "=boolean," + value);
                return;
            }
            if (value instanceof Number) {
                out.add(name + "=number," + (((Number) value).doubleValue() == 0d
                        ? "zero" : "nonzero"));
                return;
            }
            if (value.getClass().isEnum()) {
                out.add(name + "=enum," + value.getClass().getName());
                return;
            }

            int size = -1;
            Object first = null;
            if (value instanceof Collection) {
                Collection<?> collection = (Collection<?>) value;
                size = collection.size();
                if (!collection.isEmpty()) first = collection.iterator().next();
            } else if (value instanceof Map) {
                Map<?, ?> map = (Map<?, ?>) value;
                size = map.size();
                if (!map.isEmpty()) first = map.values().iterator().next();
            } else if (value.getClass().isArray()) {
                size = Array.getLength(value);
                if (size > 0) first = Array.get(value, 0);
            }
            if (size >= 0) {
                out.add(name + "=container," + value.getClass().getName() + ",size=" + size
                        + (first == null ? "" : ",first=" + first.getClass().getName()));
                if (descend && first != null) addAllFields(name + "[0]", first, out);
                return;
            }

            out.add(name + "=object," + value.getClass().getName());
            if (descend) addAllFields(name, value, out);
        }

        /** JSON keys and value shapes only. String contents never leave the process. */
        private static void addJsonShape(String name, String text, List<String> out) {
            String trimmed = text.trim();
            if (!(trimmed.startsWith("{") || trimmed.startsWith("["))) return;
            try {
                Object root = trimmed.startsWith("{")
                        ? new JSONObject(trimmed) : new JSONArray(trimmed);
                int[] remaining = {96};
                addJsonShape(name + ".json", root, out, 0, remaining);
            } catch (Throwable error) {
                out.add(name + ".json=invalid");
            }
        }

        private static void addJsonShape(
                String path,
                Object value,
                List<String> out,
                int depth,
                int[] remaining
        ) {
            if (remaining[0]-- <= 0) {
                out.add(path + "=node-limit");
                return;
            }
            if (depth > 5) {
                out.add(path + "=depth-limit");
                return;
            }
            if (value == null || value == JSONObject.NULL) {
                out.add(path + "=null");
                return;
            }
            if (value instanceof JSONObject) {
                JSONObject object = (JSONObject) value;
                List<String> keys = new ArrayList<>();
                java.util.Iterator<String> iterator = object.keys();
                while (iterator.hasNext()) keys.add(iterator.next());
                Collections.sort(keys);
                out.add(path + "=object,size=" + keys.size());
                for (String key : keys) {
                    addJsonShape(path + "." + key, object.opt(key), out, depth + 1, remaining);
                }
                return;
            }
            if (value instanceof JSONArray) {
                JSONArray array = (JSONArray) value;
                out.add(path + "=array,size=" + array.length());
                if (array.length() > 0) {
                    addJsonShape(path + "[0]", array.opt(0), out, depth + 1, remaining);
                }
                return;
            }
            addSafeValue(path, value, out, false);
        }

        /** One non-recursive field pass over a nested commerce model. */
        private static void addAllFields(String prefix, Object target, List<String> out) {
            int emitted = 0;
            for (Class<?> current = target.getClass(); current != null && current != Object.class;
                 current = current.getSuperclass()) {
                for (Field field : current.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers())) continue;
                    if (++emitted > 96) {
                        out.add(prefix + "=field-limit");
                        return;
                    }
                    try {
                        field.setAccessible(true);
                        addSafeValue(prefix + ".field." + field.getName(), field.get(target), out, false);
                    } catch (Throwable error) {
                        out.add(prefix + ".field." + field.getName() + "=unreadable");
                    }
                }
            }
        }

        /** Reads only a copied public TikTok video URL, never arbitrary clipboard content. */
        private String copiedTikTokVideoLink() {
            android.content.ClipboardManager clipboard =
                    (android.content.ClipboardManager) app.getSystemService(Context.CLIPBOARD_SERVICE);
            android.content.ClipData clip = clipboard == null ? null : clipboard.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return "missing";
            CharSequence value = clip.getItemAt(0).coerceToText(app);
            String text = value == null ? "" : value.toString().trim();
            if (text.startsWith("https://www.tiktok.com/") && text.contains("/video/")) return text;
            return "not-a-tiktok-video-url";
        }

        /**
         * The copied text's host, whether it has a query and the kind of page its path names, or
         * what it is when it isn't a link.
         */
        private String copiedLinkShape() {
            android.content.ClipboardManager clipboard =
                    (android.content.ClipboardManager) app.getSystemService(Context.CLIPBOARD_SERVICE);
            android.content.ClipData clip = clipboard == null ? null : clipboard.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return "clip=empty";
            CharSequence value = clip.getItemAt(0).coerceToText(app);
            String text = value == null ? "" : value.toString().trim();
            if (!text.startsWith("https://") && !text.startsWith("http://")) return "clip=not-a-link";
            android.net.Uri uri = android.net.Uri.parse(text);
            return "host=" + uri.getHost() + " query=" + (uri.getQuery() != null)
                    + " path=" + linkPathShape(uri.getPath());
        }

        /** The kind of page a path names, by its shape alone: never the name or the code in it. */
        private String linkPathShape(String path) {
            if (path == null || path.isEmpty() || path.equals("/")) return "root";
            if (path.matches("/@[^/]+/video/\\d+/?")) return "video";
            if (path.matches("/@[^/]+/photo/\\d+/?")) return "photo";
            if (path.matches("/t/[A-Za-z0-9]+/?")) return "t-short";
            if (path.matches("/[A-Za-z0-9]{4,20}/?")) return "short";
            return "other-" + (path.split("/", -1).length - 1) + "-segments";
        }

        /**
         * What FeedVisibility sees right now: the current activity, its answers, the Home tab's
         * flags and whether any of it has pixels on screen, and the detail-page registry. The
         * registry and its entries are read by field type rather than name, since the release
         * extension is minified and only the hooked entry points keep their names.
         */
        private String feedReport() throws Exception {
            Class<?> visibility = loader.loadClass("app.morphe.extension.tiktok.blockauthor.FeedVisibility");
            android.app.Activity activity = (android.app.Activity) loader.loadClass(UTILS)
                    .getMethod("getActivity").invoke(null);
            StringBuilder out = new StringBuilder();
            out.append("activity=").append(activity == null ? "null" : activity.getClass().getName());
            if (activity != null) {
                out.append("\nisOnFeed=").append(visibility.getMethod("isOnFeed", android.app.Activity.class)
                        .invoke(null, activity));
                out.append("\nonRecommendationFeed=").append(visibility
                        .getMethod("onRecommendationFeed", android.app.Activity.class).invoke(null, activity));
                out.append("\ncommentSheet=").append(visibility
                        .getMethod("isCommentSheetVisible", android.app.Activity.class).invoke(null, activity));
                android.view.View tab = (android.view.View) visibility
                        .getMethod("homeTabView", android.app.Activity.class).invoke(null, activity);
                if (tab == null) {
                    out.append("\nhomeTab=null");
                } else {
                    android.graphics.Rect rect = new android.graphics.Rect();
                    boolean onScreen = tab.getGlobalVisibleRect(rect);
                    int[] where = new int[2];
                    tab.getLocationOnScreen(where);
                    out.append("\nhomeTab shown=").append(tab.isShown())
                            .append(" selected=").append(tab.isSelected())
                            .append(" attached=").append(tab.isAttachedToWindow())
                            .append(" globalVisibleRect=").append(onScreen).append(' ').append(rect.toShortString())
                            .append(" locationOnScreen=").append(where[0]).append(',').append(where[1]);
                    android.view.ViewParent parent = tab.getParent();
                    int depth = 0;
                    while (parent instanceof android.view.View) {
                        android.view.View view = (android.view.View) parent;
                        depth++;
                        if (view.getScrollX() != 0 || view.getTranslationX() != 0f) {
                            out.append("\n  ancestor ").append(view.getClass().getName())
                                    .append(" scrollX=").append(view.getScrollX())
                                    .append(" translationX=").append(view.getTranslationX())
                                    .append(" left=").append(view.getLeft());
                        }
                        // What hides the tab when isShown says no: an ancestor that is not
                        // VISIBLE, or one faded out, with its depth above the tab and its id.
                        if (view.getVisibility() != android.view.View.VISIBLE || view.getAlpha() < 1f) {
                            out.append("\n  hidden ancestor ").append(depth).append(' ')
                                    .append(view.getClass().getName()).append('/')
                                    .append(idName(view, activity.getResources()))
                                    .append(" vis=").append(view.getVisibility())
                                    .append(" alpha=").append(view.getAlpha())
                                    .append(" translationY=").append(view.getTranslationY())
                                    .append(" size=").append(view.getWidth()).append('x').append(view.getHeight())
                                    .append(view.getId() == android.R.id.content ? " (content)" : "");
                        }
                        if (view.getId() == android.R.id.content) {
                            out.append("\n  content at depth ").append(depth);
                        }
                        parent = view.getParent();
                    }
                }
            }
            for (java.lang.reflect.Method method : visibility.getDeclaredMethods()) {
                if (method.getParameterTypes().length == 0 && method.getReturnType() == boolean.class
                        && java.lang.reflect.Modifier.isStatic(method.getModifiers())) {
                    method.setAccessible(true);
                    out.append('\n').append(method.getName()).append("()=").append(method.invoke(null));
                }
            }
            for (java.lang.reflect.Field field : visibility.getDeclaredFields()) {
                if (!java.util.Map.class.isAssignableFrom(field.getType())) continue;
                field.setAccessible(true);
                java.util.Map<?, ?> pages = (java.util.Map<?, ?>) field.get(null);
                out.append("\nregistry ").append(field.getName()).append(" size=").append(pages.size());
                for (java.util.Map.Entry<?, ?> entry : pages.entrySet()) {
                    out.append("\n  page ").append(entry.getKey().getClass().getName());
                    Object state = entry.getValue();
                    for (java.lang.reflect.Field part : state.getClass().getDeclaredFields()) {
                        part.setAccessible(true);
                        Object value = part.get(state);
                        if (value instanceof java.lang.ref.Reference) {
                            Object view = ((java.lang.ref.Reference<?>) value).get();
                            value = view == null ? "null" : view.getClass().getName() + " shown="
                                    + ((android.view.View) view).isShown();
                        }
                        out.append(' ').append(part.getName()).append('=').append(value);
                    }
                }
            }
            return out.toString();
        }

        /**
         * Every setting Hushfeed has created, with its value.
         *
         * <p>Loading the tiktok Settings class is what creates them: each is a static field on it,
         * so until the class is initialised the registry is empty and a lookup finds nothing.
         */
        private String dump() throws Exception {
            List<?> all = (List<?>) registry().getMethod("allLoadedSettings").invoke(null);
            List<String> lines = new ArrayList<>();
            for (Object each : all) lines.add(keyOf(each) + "=" + valueOf(each));
            Collections.sort(lines);
            // String.join arrived in API 26, and this runs on the same floor as the bundle.
            StringBuilder out = new StringBuilder();
            for (String line : lines) {
                if (out.length() != 0) out.append('\n');
                out.append(line);
            }
            return out.toString();
        }

        private void write(String key, String value) throws Exception {
            Object setting = find(key);
            Object current = setting.getClass().getMethod("get").invoke(setting);
            // save is declared final on Setting and generic, so it erases to save(Object).
            loader.loadClass(SETTING).getMethod("save", Object.class)
                    .invoke(setting, coerce(current, value));
        }

        /**
         * The string turned into whatever the setting already holds.
         *
         * <p>Booleans are parsed strictly. {@code Boolean.parseBoolean} answers false for "1",
         * for "yes" and for every typo, so a mistyped value would be written as false and logged
         * as a successful write. This exists to check what settings do on a device; a silent
         * wrong value is the one failure it must not have.
         */
        @SuppressWarnings({"unchecked", "rawtypes"})
        private Object coerce(Object current, String value) {
            if (current instanceof Boolean) {
                if ("true".equalsIgnoreCase(value)) return Boolean.TRUE;
                if ("false".equalsIgnoreCase(value)) return Boolean.FALSE;
                throw new IllegalArgumentException("a boolean setting takes true or false, not " + value);
            }
            if (current instanceof Integer) return Integer.parseInt(value);
            if (current instanceof Long) return Long.parseLong(value);
            if (current instanceof Float) return Float.parseFloat(value);
            // getDeclaringClass, not getClass: an enum constant with a body of its own is an
            // anonymous subclass, and valueOf on that finds nothing.
            if (current instanceof Enum) {
                return Enum.valueOf((Class<Enum>) ((Enum<?>) current).getDeclaringClass(), value);
            }
            return value;
        }

        private Object find(String key) throws Exception {
            Object found = registry().getMethod("getSettingFromPath", String.class)
                    .invoke(null, key);
            if (found == null) throw new IllegalArgumentException("no setting called " + key);
            return found;
        }

        private Class<?> registry() throws Exception {
            Class.forName(SETTINGS, true, loader);
            return loader.loadClass(SETTING);
        }

        private String keyOf(Object setting) throws Exception {
            return String.valueOf(setting.getClass().getField("key").get(setting));
        }

        private String valueOf(Object setting) throws Exception {
            return String.valueOf(setting.getClass().getMethod("get").invoke(setting));
        }
    }
}
