/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.util.Locale;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.misc.WebViewPastHooks;

/**
 * The LIVE's web page in a full-screen page of Hushfeed's own (#823). tiktok.com plays a LIVE
 * signed out on a computer, and its phone page stalls on its loading skeleton, so the page is
 * asked for the way a desktop Chrome asks, laid out at the desktop page's narrowest width and
 * zoomed to fit the screen, which keeps the video and the chat beside it. Nothing of TikTok's is handed to
 * it: no cookies are set, third-party cookies are off, and it leaves for no other site. Back
 * closes it. When the phone has no WebView, or the page doesn't load, the LIVE goes to the
 * browser instead.
 */
final class LiveWebView {
    /** Chrome's major version for the desktop user agent when the WebView's own doesn't say. */
    static final String FALLBACK_CHROME = "140";
    /** How many of the page's console lines a page writes to the log. */
    private static final int CONSOLE_LINES = 40;
    /** The narrowest width tiktok.com's desktop page lays out at, in CSS pixels. */
    static final int PAGE_WIDTH = 960;
    /**
     * Lays the page out {@link #PAGE_WIDTH} wide and zooms it to the screen's width. The desktop
     * page asks for the device's width at a scale of 1, which on a phone shows a slice of its
     * left side. Put back whenever the page rewrites its viewport.
     */
    static final String FIT_PAGE = "(function(){var w=" + PAGE_WIDTH + ";"
            + "function fit(){var m=document.querySelector('meta[name=viewport]');"
            + "if(!m){m=document.createElement('meta');m.name='viewport';(document.head||document.documentElement).appendChild(m);}"
            + "var s=Math.min(1,screen.width/w).toFixed(4);"
            + "var c='width='+w+', initial-scale='+s+', minimum-scale='+s;"
            + "if(m.getAttribute('content')!==c)m.setAttribute('content',c);}"
            + "fit();"
            + "if(!window.hushfeedFit){window.hushfeedFit=1;new MutationObserver(fit).observe(document.head||document.documentElement,"
            + "{subtree:true,childList:true,attributes:true,attributeFilter:['content']});}})();";

    /** Stands in for a phone without a working WebView. */
    static volatile boolean refuseForTests;

    private LiveWebView() {
    }

    /**
     * Opens {@code page} over the screen in front. False when there's no live activity to show
     * it on or no WebView, and the caller opens the browser instead.
     */
    static boolean show(Context context, Uri page) {
        Activity host = hostFor(context);
        if (host == null) return false;
        if (!Utils.isCurrentlyOnMainThread()) {
            Utils.runOnMainThread(() -> {
                if (!showNow(host, page)) LiveWebPage.openInBrowser(host, page);
            });
            return true;
        }
        return showNow(host, page);
    }

    /** The activity the tap came from while it's alive, else the one in front, or null. */
    private static Activity hostFor(Context context) {
        if (context instanceof Activity && alive((Activity) context)) return (Activity) context;
        Activity visible = Utils.getVisibleActivity();
        return alive(visible) ? visible : null;
    }

    private static boolean alive(Activity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed();
    }

    @SuppressLint("SetJavaScriptEnabled")
    private static boolean showNow(Activity host, Uri page) {
        WebView web;
        try {
            if (refuseForTests) throw new IllegalStateException("no WebView for this test");
            web = new WebView(host);
        } catch (RuntimeException | LinkageError missing) {
            // No WebView package, or one that fails to load, throws from the constructor.
            Logger.printInfo(() -> "Watch LIVEs signed out: no WebView to show the LIVE in ("
                    + missing.getClass().getSimpleName() + "), so it opens in the browser");
            return false;
        }
        String url = page.toString();
        Dialog dialog = new Dialog(host, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen);
        Page open = new Page(host, page, dialog, web);

        web.setBackgroundColor(Color.BLACK);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setUserAgentString(desktopUserAgent(settings.getUserAgentString()));
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);

        WebViewClient client = new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !staysHere(request.getUrl(), request.isForMainFrame());
            }

            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String address) {
                return !staysHere(address == null ? null : Uri.parse(address), true);
            }

            @Override
            public void onPageCommitVisible(WebView view, String address) {
                fit(view);
            }

            @Override
            public void onPageFinished(WebView view, String address) {
                fit(view);
            }

            @Override
            @SuppressWarnings("deprecation")
            public void onReceivedError(WebView view, int code, String description, String failingUrl) {
                // Only the page itself lands here, never what it loads.
                Logger.printInfo(() -> "Watch LIVEs signed out: the LIVE's page didn't load (" + code + " "
                        + description + "), so it opens in the browser");
                open.fallBack();
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                Logger.printInfo(() -> "Watch LIVEs signed out: the LIVE's page stopped, so it opens in the browser");
                open.fallBack();
                return true;
            }
        };
        WebChromeClient chrome = new WebChromeClient() {
            private int lines;
            private String last;

            @Override
            public boolean onConsoleMessage(ConsoleMessage message) {
                String text = message.messageLevel() + ": " + message.message() + " (line " + message.lineNumber() + ")";
                // A page repeats one line many times over; each different line is logged once in a row.
                if (!text.equals(last) && lines++ < CONSOLE_LINES) {
                    Logger.printInfo(() -> "LIVE page console " + text);
                }
                last = text;
                return true;
            }
        };
        web.setWebViewClient(client);
        web.setWebChromeClient(chrome);

        dialog.setContentView(web, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        dialog.setOnDismissListener(closed -> open.close());
        try {
            dialog.show();
        } catch (RuntimeException refused) {
            // An activity on its way out refuses the window.
            Logger.printInfo(() -> "Watch LIVEs signed out: couldn't show the LIVE's page, so it opens in the browser", refused);
            open.close();
            return false;
        }
        if (dialog.getWindow() != null) {
            // The chat box's keyboard shrinks the page rather than covering it.
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        open.follow();
        if (!WebViewPastHooks.load(web, client, chrome, url, "Watch LIVEs signed out page")) web.loadUrl(url);
        Logger.printInfo(() -> "Watch LIVEs signed out: showing " + url + " in a page of its own");
        return true;
    }

    /** Fits the page to the screen; see {@link #FIT_PAGE}. */
    private static void fit(WebView view) {
        try {
            view.evaluateJavascript(FIT_PAGE, null);
        } catch (RuntimeException gone) {
            Logger.printDebug(() -> "Watch LIVEs signed out: couldn't fit the LIVE's page to the screen");
        }
    }

    /**
     * True when the page may go to {@code address}: tiktok.com over http or https. A frame inside
     * the page loads what it likes; the page itself never leaves for another site or an app
     * address, which a signed-out page uses to hand off to the TikTok app.
     */
    static boolean staysHere(Uri address, boolean wholePage) {
        if (address == null) return false;
        String scheme = address.getScheme();
        if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) return false;
        if (!wholePage) return true;
        String host = address.getHost();
        if (host == null) return false;
        String lower = host.toLowerCase(Locale.ROOT);
        return lower.equals("tiktok.com") || lower.endsWith(".tiktok.com");
    }

    /** A desktop Chrome on Windows of the same major version as the WebView's own Chrome. */
    static String desktopUserAgent(String mobile) {
        String major = FALLBACK_CHROME;
        if (mobile != null) {
            int at = mobile.indexOf("Chrome/");
            if (at >= 0) {
                int start = at + "Chrome/".length();
                int end = start;
                while (end < mobile.length() && mobile.charAt(end) >= '0' && mobile.charAt(end) <= '9') end++;
                if (end > start) major = mobile.substring(start, end);
            }
        }
        return "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/"
                + major + ".0.0.0 Safari/537.36";
    }

    /** One open page: its window, its WebView, and the activity it sits on, which it follows. */
    private static final class Page implements Application.ActivityLifecycleCallbacks {
        private final Activity host;
        private final Uri page;
        private final Dialog dialog;
        private final WebView web;
        private boolean closed;
        private boolean following;

        Page(Activity host, Uri page, Dialog dialog, WebView web) {
            this.host = host;
            this.page = page;
            this.dialog = dialog;
            this.web = web;
        }

        void follow() {
            Application application = host.getApplication();
            if (application == null || closed) return;
            application.registerActivityLifecycleCallbacks(this);
            following = true;
        }

        /** Closes the page and sends the LIVE to the browser, once. */
        void fallBack() {
            if (closed) return;
            close();
            LiveWebPage.openInBrowser(host, page);
        }

        /** Takes the page down and lets go of the WebView, once, whichever way it ends. */
        void close() {
            if (closed) return;
            closed = true;
            if (following) {
                Application application = host.getApplication();
                if (application != null) application.unregisterActivityLifecycleCallbacks(this);
                following = false;
            }
            try {
                if (dialog.isShowing()) dialog.dismiss();
            } catch (RuntimeException gone) {
                // The activity's window went first.
            }
            try {
                web.stopLoading();
                ViewParent parent = web.getParent();
                if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(web);
                web.destroy();
            } catch (RuntimeException gone) {
                Logger.printDebug(() -> "Watch LIVEs signed out: the LIVE's page was already gone");
            }
        }

        @Override
        public void onActivityPaused(Activity activity) {
            if (activity == host && !closed) web.onPause();
        }

        @Override
        public void onActivityResumed(Activity activity) {
            if (activity == host && !closed) web.onResume();
        }

        @Override
        public void onActivityDestroyed(Activity activity) {
            // A dialog that goes with its activity never hears its own dismiss.
            if (activity == host) close();
        }

        @Override
        public void onActivityCreated(Activity activity, Bundle state) {
        }

        @Override
        public void onActivityStarted(Activity activity) {
        }

        @Override
        public void onActivityStopped(Activity activity) {
        }

        @Override
        public void onActivitySaveInstanceState(Activity activity, Bundle state) {
        }
    }
}
