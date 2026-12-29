/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.misc;

import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;

import app.morphe.extension.shared.Logger;

/**
 * Loads a page in a WebView of Hushfeed's own without TikTok's WebView hooks. TikTok wraps every
 * WebView's provider in a proxy ({@code WebViewHooker} on 48.4.2) whose delegates send a page from
 * another site to a Custom Tab and hand TikTok's own pages to its web kit, so a page Hushfeed
 * opens left its dialog for the browser and the dialog stayed black (#569). The proxy keeps the
 * provider it wraps in a field, and the page and its clients go to that provider straight.
 */
public final class WebViewPastHooks {
    private WebViewPastHooks() {
    }

    /**
     * Gives {@code url} and the clients to the WebView's own provider. {@code chrome} may be null.
     * False when the WebView isn't wrapped that way, and the caller loads the page as usual.
     * {@code what} names the page in the log.
     */
    public static boolean load(WebView web, WebViewClient client, WebChromeClient chrome, String url, String what) {
        try {
            Object provider = providerOf(web);
            if (provider == null || !Proxy.isProxyClass(provider.getClass())) return false;
            Object real = wrappedProvider(Proxy.getInvocationHandler(provider));
            if (real == null) {
                Logger.printInfo(() -> what + ": the WebView's wrapper holds no provider, loading through it");
                return false;
            }
            Method setClient = real.getClass().getMethod("setWebViewClient", WebViewClient.class);
            Method load = real.getClass().getMethod("loadUrl", String.class);
            // The provider class comes from the WebView package and needn't be public.
            setClient.setAccessible(true);
            load.setAccessible(true);
            setClient.invoke(real, client);
            if (chrome != null) {
                Method setChrome = real.getClass().getMethod("setWebChromeClient", WebChromeClient.class);
                setChrome.setAccessible(true);
                setChrome.invoke(real, chrome);
            }
            load.invoke(real, url);
            Logger.printDebug(() -> what + " opened past TikTok's WebView hooks");
            return true;
        } catch (Exception | LinkageError ex) {
            Logger.printException(() -> what + " could not reach the WebView's own provider", ex);
            return false;
        }
    }

    /** The WebView's provider, read the way TikTok's own hook reads WebViewFactory when a plain read is refused. */
    private static Object providerOf(WebView web) throws ReflectiveOperationException {
        Field field;
        try {
            field = WebView.class.getDeclaredField("mProvider");
        } catch (NoSuchFieldException refused) {
            Method declaredField = Class.class.getDeclaredMethod("getDeclaredField", String.class);
            field = (Field) declaredField.invoke(WebView.class, "mProvider");
        }
        if (field == null) return null;
        field.setAccessible(true);
        return field.get(web);
    }

    /** The provider a proxy's handler wraps: its {@code real} field, or failing that any field holding a WebViewProvider. */
    static Object wrappedProvider(InvocationHandler handler) throws IllegalAccessException {
        Object found = null;
        for (Class<?> type = handler.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                field.setAccessible(true);
                Object value = field.get(handler);
                if (value == null || !isWebViewProvider(value.getClass())) continue;
                if ("real".equals(field.getName())) return value;
                if (found == null) found = value;
            }
        }
        return found;
    }

    private static boolean isWebViewProvider(Class<?> type) {
        for (Class<?> at = type; at != null; at = at.getSuperclass()) {
            for (Class<?> face : at.getInterfaces()) {
                if ("android.webkit.WebViewProvider".equals(face.getName())) return true;
            }
        }
        return false;
    }
}
