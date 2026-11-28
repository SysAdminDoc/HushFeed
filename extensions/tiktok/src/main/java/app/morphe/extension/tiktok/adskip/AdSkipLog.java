// Forked from: https://github.com/MidTano/metra-tiktok-sponsorblock/blob/0830bb4f05cc2499250241fe105922007910492e/extensions/tiktok/src/main/java/app/morphe/extension/tiktok/adskip/AdSkipLog.java
/*
 * Copyright 2026 Metra contributors
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.adskip;

import app.morphe.extension.shared.Logger;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;

/** Ring buffer of recent scan and skip events shown in the diagnostics section. */
final class AdSkipLog {
    private static final int MAX = 40;
    private static final LinkedList<String> LINES = new LinkedList<>();

    private AdSkipLog() {}

    static void add(CharSequence aid, CharSequence message) {
        String aidStr = aid == null ? null : aid.toString();
        String line = new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date())
                + "  " + (aidStr == null ? "-" : tail(aidStr)) + "  " + message;
        Logger.printDebug(() -> "Ad skip: " + line);
        synchronized (LINES) {
            LINES.addFirst(line);
            while (LINES.size() > MAX) LINES.removeLast();
        }
    }

    static List<String> lines() {
        synchronized (LINES) {
            return new ArrayList<>(LINES);
        }
    }

    private static String tail(String aid) {
        return aid.length() <= 6 ? aid : "…" + aid.substring(aid.length() - 6);
    }
}
