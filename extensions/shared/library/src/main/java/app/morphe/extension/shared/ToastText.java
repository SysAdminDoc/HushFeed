/*
 * Copyright 2026 HushThreads contributors
 * https://github.com/SysAdminDoc/HushThreads
 *
 * Modified for Hushfeed (TikTok), 2026.
 */
package app.morphe.extension.shared;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristics;
import android.text.TextPaint;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.accessibility.AccessibilityManager;
import android.widget.Toast;

import androidx.annotation.RequiresApi;

import java.text.BreakIterator;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Shows a message in toasts Android shows whole. From Android 12 the system draws a text toast
 * and cuts it after two lines, so a longer message goes out as several toasts, one after another.
 */
public final class ToastText {

    private ToastText() {}

    /** The lines Android 12 and newer leave a text toast. */
    private static final int LINES = 2;

    /**
     * The width of one of those lines, in text sizes. An S22 at font scale 1 cut both
     * "Downloads in HushThreads setti" and "This network's proxy asks for a p" there, each 15.1
     * text sizes wide with its ellipsis. The rest is room for a phone with a wider font.
     */
    private static final float LINE_WIDTH = 14.5f;

    /** The size of a toast's text, in sp. */
    private static final float TOAST_SP = 14f;

    /**
     * Samsung's own size, on a line 245dp long, which is a little over the width above too. It stops
     * growing at this font size (One UI 8's SystemUI, and seen on an S22 at 1.5).
     */
    private static final float SAMSUNG_TOAST_SP = 16f, SAMSUNG_LARGEST_FONT = 1.3f;

    /** Any size does, since the width above is counted in it. Large, so rounding doesn't matter. */
    private static final float TEXT_SIZE = 100f;

    /** Unicode's left-to-right and right-to-left marks. Neither shows, and each counts as a letter of its direction. */
    private static final char LEFT_TO_RIGHT = (char) 0x200E, RIGHT_TO_LEFT = (char) 0x200F;

    /**
     * Android keeps five of an app's toasts at a time and drops any after that without a word, so
     * the rest wait here. One place is left for a toast of TikTok's own.
     */
    private static final int MOST_AT_ONCE = 4;

    /** How long a long toast stays up, unless the phone's accessibility settings give more time to read. */
    private static final int LONG_TOAST_MS = 3_500;

    /**
     * Below Android 12 nothing says a toast has gone, so this many are remembered for
     * {@link #cancel()}. Plenty for one save's worth, and older ones have long since gone.
     */
    private static final int REMEMBERED = 8;

    /** The toasts Android has, up or behind the one that is, oldest first. Main thread only. */
    private static final ArrayDeque<Toast> given = new ArrayDeque<>();

    /** The rest of a message Android has the start of, oldest first. Main thread only. */
    private static final ArrayDeque<Toast> waiting = new ArrayDeque<>();

    /**
     * The newest message, while Android has no room for it. Only one waits, so twenty saves in a
     * row don't keep old messages coming up long after the last of them. Main thread only.
     */
    private static final ArrayDeque<Toast> newest = new ArrayDeque<>();

    /**
     * Shows [message], in as many toasts as it takes, once the ones already begun are done. It takes
     * the place of a message that was still waiting to begin. Main thread only.
     *
     * @param duration Either {@link Toast#LENGTH_SHORT} or {@link Toast#LENGTH_LONG}.
     */
    static void show(Context context, String message, int duration) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            Toast toast = Toast.makeText(context, message, duration);
            given.add(toast);
            while (given.size() > REMEMBERED) given.remove();
            toast.show();
            return;
        }
        newest.clear();
        for (String part : parts(context, message)) newest.add(Toast.makeText(context, part, duration));
        handOver(context);
    }

    /** Gives Android the next toasts, up to its share, and again each time one of them is gone. */
    @RequiresApi(Build.VERSION_CODES.S)
    private static void handOver(Context context) {
        while (given.size() < MOST_AT_ONCE) {
            if (waiting.isEmpty()) {
                waiting.addAll(newest);
                newest.clear();
            }
            Toast toast = waiting.poll();
            if (toast == null) return;
            given.add(toast);
            Handler main = new Handler(Looper.getMainLooper());
            Runnable gone = () -> {
                if (given.remove(toast)) handOver(context);
            };
            toast.addCallback(new Toast.Callback() {
                @Override public void onToastHidden() {
                    main.removeCallbacks(gone);
                    main.post(gone);
                }
            });
            // Android can also drop a toast, which is then never hidden. Go on without it well after
            // it and the ones before it would have been.
            long stays = context.getSystemService(AccessibilityManager.class)
                    .getRecommendedTimeoutMillis(LONG_TOAST_MS, AccessibilityManager.FLAG_CONTENT_TEXT);
            main.postDelayed(gone, given.size() * 3 * stays);
            toast.show();
        }
    }

    /**
     * Takes these toasts off the screen, with any behind them and any still to come. Harmless for
     * those already gone. Main thread only.
     */
    static void cancel() {
        waiting.clear();
        newest.clear();
        while (!given.isEmpty()) given.remove().cancel();
    }

    /** [message] as the toasts to show one after another: itself alone where it fits. */
    public static List<String> parts(Context context, String message) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return Collections.singletonList(message);

        Locale locale = Locale.getDefault();
        TextPaint paint = new TextPaint();
        paint.setTextSize(TEXT_SIZE);
        paint.setTextLocale(locale);
        // Android's Bold text setting makes a toast's letters wider too.
        int bolder = context.getResources().getConfiguration().fontWeightAdjustment;
        if (bolder != 0 && bolder != Configuration.FONT_WEIGHT_ADJUSTMENT_UNDEFINED) {
            paint.setTypeface(Typeface.create(Typeface.DEFAULT, Math.max(1, Math.min(1000, 400 + bolder)), false));
        }
        // The toast's text grows with the phone's font size and its width doesn't. From Android 14
        // text this small grows by more than the font size says, so ask for the size it comes out at.
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        // Whether an older One UI has that limit isn't known, so it counts as any other phone.
        boolean samsung = Build.VERSION.SDK_INT >= 36 && "samsung".equalsIgnoreCase(Build.MANUFACTURER);
        float size = samsung ? SAMSUNG_TOAST_SP : TOAST_SP;
        float scale = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size, metrics) / (size * metrics.density);
        float font = context.getResources().getConfiguration().fontScale;
        if (samsung && font > SAMSUNG_LARGEST_FONT) scale *= SAMSUNG_LARGEST_FONT / font;
        int width = Math.round(TEXT_SIZE * LINE_WIDTH / Math.max(1f, scale));
        if (cutAt(message, paint, width) < 0) return Collections.singletonList(message);

        List<String> parts = new ArrayList<>();
        String held = "";
        BreakIterator sentences = BreakIterator.getSentenceInstance(locale);
        sentences.setText(message);
        int from = sentences.first();
        for (int to = sentences.next(); to != BreakIterator.DONE; from = to, to = sentences.next()) {
            String sentence = message.substring(from, to);
            if (cutAt((held + sentence).trim(), paint, width) < 0) {
                held += sentence;
                continue;
            }
            add(parts, held);
            // A sentence too long for a toast of its own goes on in the next one. It keeps the space
            // after it, for a next sentence that shares its last toast.
            held = sentence;
            for (int cut = cutAt(held, paint, width); cut > 0; cut = cutAt(held, paint, width)) {
                add(parts, held.substring(0, cut));
                held = held.substring(cut);
            }
        }
        add(parts, held);
        keepDirection(parts, message);
        return parts;
    }

    /**
     * Android lays a toast out in the direction of its first letter. An Arabic message's second toast
     * can start with "TikTok", which would put its words in the wrong order, so a part that would
     * turn around starts with a mark of the message's own direction.
     */
    private static void keepDirection(List<String> parts, String message) {
        boolean rightToLeft = isRightToLeft(message);
        for (int i = 0; i < parts.size(); i++) {
            String part = parts.get(i);
            if (isRightToLeft(part) != rightToLeft) parts.set(i, (rightToLeft ? RIGHT_TO_LEFT : LEFT_TO_RIGHT) + part);
        }
    }

    private static boolean isRightToLeft(String text) {
        return TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(text, 0, text.length());
    }

    private static void add(List<String> parts, String part) {
        String text = part.trim();
        if (!text.isEmpty()) parts.add(text);
    }

    /** Where Android would cut [text], or -1 when all of it shows. */
    private static int cutAt(String text, TextPaint paint, int width) {
        StaticLayout lines = StaticLayout.Builder.obtain(text, 0, text.length(), paint, width).build();
        return lines.getLineCount() > LINES ? lines.getLineStart(LINES) : -1;
    }
}
