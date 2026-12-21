/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.text.style.ReplacementSpan;
import android.view.View;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import java.io.File;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** TikTok's small emoji. These are the names in the local tt_messaging_mt_emoji_zip pack. */
final class BracketFaces {
    private BracketFaces() {}

    static final Map<String, String> GLYPHS = new LinkedHashMap<>();
    static {
        // File numbers are one-based, in this order. A phone without the pack draws its own emoji.
        String[] names = ("smile happy angry cry embarrassed surprised wronged shout flushed yummy "
                + "complacent drool scream weep speechless funnyface laughwithtears wicked "
                + "facewithrollingeyes sulk thinking lovely greedy wow joyful hehe slap tears stun "
                + "cute blink disdain astonish rage cool excited proud smileface evil angel laugh "
                + "pride nap loveface awkward shock").split(" ");
        String[] glyphs = ("🙂 😄 😠 😭 😳 😮 😢 😫 😊 😋 😏 🤤 😱 😥 😶 😜 😂 😈 🙄 😒 🤔 😚 🤑 "
                + "😲 😁 🤭 😵 🥲 😦 🥺 😉 😑 😯 😡 😎 🤩 😌 ☺️ 👿 😇 😆 😤 😴 😍 😅 🤯").split(" ");
        for (int i = 0; i < names.length; i++) GLYPHS.put("[" + names[i] + "]", glyphs[i]);
    }

    static String file(int number) {
        switch (number) {
            case 3: case 5: case 14: case 15: case 20: case 46:
                return "im_e" + number + ".png";
            default:
                return "im_e" + number + ".webp";
        }
    }

    // The views only need a redraw. The spans keep the same size as the local pack comes in.
    private static final WeakHashMap<View, Boolean> WAITING = new WeakHashMap<>();
    private static final Map<String, Bitmap> pictures = new LinkedHashMap<>();
    private static long retryAt;
    private static boolean loading;

    static void request(View view) {
        if (pictures.size() == GLYPHS.size() || SystemClock.uptimeMillis() < retryAt) return;
        WAITING.put(view, true);
        if (loading) return;
        loading = Utils.runOnBackgroundThread(() -> {
            Map<String, Bitmap> found = new LinkedHashMap<>();
            try {
                Class<?> service = Class.forName("com.ss.android.ugc.aweme.im.service.impl.MessagingGeckoUtilsImpl");
                readPack(service.getConstructor().newInstance(), found);
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                Logger.printDebug(() -> "Comment emoji pack unavailable: " + error.getClass().getSimpleName());
            } finally {
                Utils.runOnMainThread(() -> {
                    pictures.putAll(found);
                    loading = false;
                    retryAt = SystemClock.uptimeMillis() + 30000;
                    if (!found.isEmpty()) for (View target : WAITING.keySet()) target.invalidate();
                    WAITING.clear();
                });
            }
        });
        if (!loading) WAITING.clear();
    }

    static void readPack(Object gecko, Map<String, Bitmap> found) throws ReflectiveOperationException {
        // The service has one readiness check and one path lookup. R8 renames both on retarget.
        Method ready = null;
        Method path = null;
        for (Method method : gecko.getClass().getDeclaredMethods()) {
            if (java.lang.reflect.Modifier.isStatic(method.getModifiers())) continue;
            Class<?>[] parameters = method.getParameterTypes();
            if (parameters.length == 0 && method.getReturnType() == boolean.class) {
                if (ready != null) return;
                ready = method;
            } else if (parameters.length == 1 && parameters[0] == String.class
                    && method.getReturnType() == Object.class) {
                if (path != null) return;
                path = method;
            }
        }
        if (ready == null || path == null || !Boolean.TRUE.equals(ready.invoke(gecko))) return;
        // A missing entry returns a Kotlin failure.
        int number = 0;
        for (String token : GLYPHS.keySet()) {
            Object result = path.invoke(gecko, file(++number));
            if (result instanceof String && new File((String) result).isAbsolute()) {
                Bitmap face = decode((String) result);
                if (face != null) found.put(token, face);
            }
        }
    }

    private static Bitmap decode(String path) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, options);
        int size = Math.max(options.outWidth, options.outHeight);
        if (size <= 0 || size > 1024) return null;
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (size / options.inSampleSize > 96) options.inSampleSize *= 2;
        return BitmapFactory.decodeFile(path, options);
    }

    /** Only the rendered run changes. Copy, edit, length checks and publishing see the bracket code. */
    static final class Face extends ReplacementSpan {
        private final String token;
        private final Rect box = new Rect();

        Face(String token) { this.token = token; }

        @Override public int getSize(Paint paint, CharSequence text, int start, int end,
                                     Paint.FontMetricsInt metrics) {
            if (metrics != null) paint.getFontMetricsInt(metrics);
            return Math.round(paint.getTextSize() * 1.2f);
        }

        @Override public void draw(Canvas canvas, CharSequence text, int start, int end,
                                   float x, int top, int y, int bottom, Paint paint) {
            Bitmap image = pictures.get(token);
            int size = getSize(paint, text, start, end, null);
            if (image == null) {
                String glyph = GLYPHS.get(token);
                if (!paint.hasGlyph(glyph)) {
                    // Newer faces may be missing from an older system emoji font.
                    glyph = switch (token) {
                        case "[tears]", "[cute]" -> "😢";
                        case "[shock]", "[hehe]" -> "😮";
                        case "[thinking]", "[facewithrollingeyes]" -> "😐";
                        default -> "😄";
                    };
                    if (!paint.hasGlyph(glyph)) glyph = ":)";
                }
                canvas.drawText(glyph, x + (size - paint.measureText(glyph)) / 2, y, paint);
            } else {
                int left = Math.round(x);
                int base = Math.round(y + (paint.ascent() + paint.descent() - size) / 2);
                box.set(left, base, left + size, base + size);
                canvas.drawBitmap(image, null, box, null);
            }
        }
    }
}
