package app.morphe.extension.tiktok.translation;

import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.comment.CommentFold;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/** Tap-only translations, independent of the comment sheet's automatic translator. */
public final class CommentLanguages extends LinearLayout {
    interface Translator { Object request(Object comment, String language, String group); }

    static Translator translator = (comment, language, group) -> request(comment, language, group, null, null);

    /** The patch copies the text comment request here, with room for the API and its arguments. */
    private static Object request(Object comment, String language, String group, Object body, Object api) {
        return null;
    }

    public static String problem(String value) {
        if (value == null) return null;
        for (String item : value.split("[,\\s]+")) {
            String reason = TranslateInto.languageProblem(item);
            if (reason != null) return reason;
        }
        return null;
    }

    private static Set<String> languages(String setting) {
        Set<String> result = new LinkedHashSet<>();
        for (String entry : setting.split("[,\\s]+")) {
            String code = TranslateInto.code(entry);
            if (code != null) result.add(code);
        }
        return result;
    }

    /** A reply can occupy a cell that displayed a top-level comment a moment ago. */
    public static void bind(View cell, Object comment) {
        if (!(cell instanceof ViewGroup)) return;
        try {
            ViewGroup row = (ViewGroup) cell;
            CommentLanguages previous = null;
            for (int i = row.getChildCount() - 1; i >= 0; i--) {
                if (row.getChildAt(i) instanceof CommentLanguages) {
                    previous = (CommentLanguages) row.getChildAt(i);
                    break;
                }
            }
            String setting = Settings.COMMENT_TRANSLATION_LANGUAGES.get();
            if (comment == null || setting.trim().isEmpty()) {
                if (previous != null) previous.removeFrom(row);
                return;
            }
            String id = Reflect.string(comment, "getCid", "cid");
            String group = Reflect.string(comment, "getAwemeId", "awemeId");
            String words = Reflect.string(comment, "getText", "text");
            if (previous != null) {
                if (previous.id.equals(id) && Objects.equals(previous.group, group)
                        && previous.words.equals(words) && previous.setting.equals(setting)) {
                    previous.comment = comment;
                    return;
                }
                previous.removeFrom(row);
            }
            if (id == null || words == null) return;
            Set<String> languages = languages(setting);
            if (languages.isEmpty()) return;
            CommentLanguages panel = new CommentLanguages(row, comment, id, group, words, setting, languages);
            row.addView(panel, LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            if (!panel.stacked) {
                row.setClipToPadding(false);
                row.addOnLayoutChangeListener(panel.align);
            }
            // The hook runs before TikTok binds the text. Its theme may differ from Android's.
            TextView bound = CommentFold.commentText(row, words);
            if (bound != null) panel.useTextColor(bound.getCurrentTextColor());
            else row.post(() -> {
                if (panel.getParent() != row) return;
                TextView original = CommentFold.commentText(row, words);
                if (original != null) panel.useTextColor(original.getCurrentTextColor());
            });
        } catch (RuntimeException | LinkageError error) {
            Logger.printException(() -> "Comment translations: no row", error);
        }
    }

    private Object comment;
    private final String id;
    private final String group;
    private final String words;
    private final String setting;
    private final TextView action;
    private final boolean stacked;
    private final boolean clip;
    private final int bottom;
    private volatile int generation;

    private CommentLanguages(ViewGroup row, Object comment, String id, String group, String words,
                             String setting, Set<String> targets) {
        super(row.getContext());
        this.comment = comment;
        this.id = id;
        this.group = group;
        this.words = words;
        this.setting = setting;
        setOrientation(VERTICAL);
        stacked = row instanceof FrameLayout
                || row instanceof LinearLayout && ((LinearLayout) row).getOrientation() == VERTICAL;
        clip = row.getClipToPadding();
        bottom = row.getPaddingBottom();
        action = languageLabel(L10n.t(getContext(), "Translate"), true);
        addView(action);
        action.setOnClickListener(button -> {
            int requestId = ++generation;
            if (getChildCount() > 1) {
                removeViews(1, getChildCount() - 1);
                action.setText(L10n.t(getContext(), "Translate"));
                return;
            }
            action.setText(L10n.t(getContext(), "Show original"));
            for (String code : targets) {
                Locale locale = Locale.forLanguageTag(code);
                TextView heading = languageLabel(locale.getDisplayName(), true);
                TextView translation = languageLabel(L10n.t(getContext(), "Translating…"), false);
                heading.setOnClickListener(view ->
                        translation.setVisibility(translation.getVisibility() == VISIBLE ? GONE : VISIBLE));
                addView(heading);
                addView(translation);
            }
            Object current = this.comment;
            if (!Utils.runOnBackgroundThread(() -> translate(current, targets, group, id, requestId))) {
                for (int index = 2; index < getChildCount(); index += 2) showLanguageResult(index, null, requestId);
            }
        });
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        super.onMeasure(widthSpec, heightSpec);
        if (!(getParent() instanceof ViewGroup)) return;
        ViewGroup row = (ViewGroup) getParent();
        if (row instanceof FrameLayout) {
            // FrameLayout measures in child order and includes our margins in its height.
            // This panel is last, after the original comment and any of its controls.
            int above = 0;
            for (int i = 0; i < row.getChildCount(); i++) {
                View view = row.getChildAt(i);
                if (view == this || view.getVisibility() == GONE) continue;
                ViewGroup.LayoutParams params = view.getLayoutParams();
                int space = view.getMeasuredHeight();
                if (params instanceof MarginLayoutParams) {
                    MarginLayoutParams margins = (MarginLayoutParams) params;
                    space += margins.topMargin + margins.bottomMargin;
                }
                above = Math.max(above, space);
            }
            ((MarginLayoutParams) getLayoutParams()).topMargin = above;
        } else if (!stacked) {
            // Reserving space from onLayout is too late. Android can drop that request.
            int reserved = bottom + getMeasuredHeight();
            if (row.getPaddingBottom() != reserved) {
                row.setPaddingRelative(row.getPaddingStart(), row.getPaddingTop(), row.getPaddingEnd(), reserved);
            }
        }
    }

    private final OnLayoutChangeListener align = (parent, l, t, r, b, oldL, oldT, oldR, oldB) -> align();

    private void align() {
        if (stacked || !(getParent() instanceof ViewGroup)) return;
        ViewGroup row = (ViewGroup) getParent();
        int reserved = bottom + getMeasuredHeight();
        setTranslationY(row.getHeight() - reserved - getTop());
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        align();
    }

    private void removeFrom(ViewGroup row) {
        generation++;
        if (!stacked) {
            row.removeOnLayoutChangeListener(align);
            row.setClipToPadding(clip);
            row.setPaddingRelative(row.getPaddingStart(), row.getPaddingTop(), row.getPaddingEnd(), bottom);
        }
        row.removeView(this);
    }

    private void useTextColor(int color) {
        for (int i = 0; i < getChildCount(); i++) ((TextView) getChildAt(i)).setTextColor(color);
    }

    private TextView languageLabel(String text, boolean button) {
        TextView label = new TextView(getContext());
        int unit = Math.round(4 * getResources().getDisplayMetrics().density);
        if (action != null) label.setTextColor(action.getCurrentTextColor());
        label.setText(text);
        label.setTextSize(button ? 14 : 16);
        label.setPaddingRelative(unit * 2, unit, unit * 2, unit);
        if (button) {
            label.setTypeface(Typeface.DEFAULT_BOLD);
            label.setMinHeight(10 * unit);
            label.setGravity(android.view.Gravity.CENTER_VERTICAL);
            label.setFocusable(true);
        } else {
            label.setTextDirection(TEXT_DIRECTION_FIRST_STRONG);
        }
        return label;
    }

    private void translate(Object comment, Set<String> targets, String group, String id, int requestId) {
        int child = 2;
        for (String code : targets) {
            if (requestId != generation || !id.equals(Reflect.string(comment, "getCid", "cid"))) return;
            String translated = null;
            try {
                translated = result(translator.request(comment, code, group), id);
            } catch (RuntimeException | LinkageError unavailable) {
                // An exception from TikTok's service can contain the comment itself.
                Logger.printInfo(() -> "Comment translation unavailable");
            }
            int index = child;
            String answer = translated;
            Utils.runOnMainThread(() -> showLanguageResult(index, answer, requestId));
            child += 2;
        }
    }

    private void showLanguageResult(int index, String translated, int requestId) {
        if (requestId != generation || getParent() == null) return;
        ((TextView) getChildAt(index)).setText(translated == null
                ? L10n.t(getContext(), "Couldn't translate this message. Try again.") : translated);
    }

    static String result(Object response, String id) {
        if (!Integer.valueOf(0).equals(Reflect.readField(response, "status_code"))) return null;
        Object values = Reflect.readField(response, "results");
        if (!(values instanceof List) || ((List<?>) values).size() != 1) return null;
        Object value = ((List<?>) values).get(0);
        if (!Integer.valueOf(0).equals(Reflect.readField(value, "translationStatusCode"))) return null;
        String received = Reflect.string(value, "getContentId", "contentId");
        if (received != null && !received.equals(id)) return null;
        return Reflect.string(value, "getTranslatedContent", "translatedContent");
    }
}
