/*
 * Copyright 2027 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.blockauthor.BlockAuthorOverlay;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Picking episodes to save in TikTok's own episode list, the panel of numbered squares a mini
 * drama's player opens (#463). Holding a square picks it and starts picking: a bar at the bottom
 * counts the picks with Pick all, Save and Cancel, and until it's gone a tap on a square picks or
 * unpicks it instead of playing it. {@link EpisodePicker} shows the same episodes as a checklist
 * from the share sheet, and both go by its switch.
 *
 * <p>A square TikTok draws its lock over can't be picked, by a tap or by Pick all: the whole of
 * that episode is what TikTok sells.
 *
 * <p>The list recycles its squares, so each bind overwrites what a square stands for and the picks
 * are kept by video id. TikTok's own tap on a square is never replaced. The cover that takes taps
 * while picking is a view of ours laid over the square, gone once picking ends.
 *
 * <p>Main thread only, but for the episode list's own request.
 */
public final class EpisodeSquares {
    static final String COVER_TAG = "hushfeed_episode_square";
    static final String BAR_TAG = "hushfeed_episode_bar";
    /** How long every square may be out of sight, between two ranges of a long list, before picking ends. */
    static final long CLOSED_AFTER_MS = 300;

    /** What a square stands for since its latest bind. It's kept by its view, so it holds no view itself. */
    private static final class Square {
        final String id;
        final String number;
        final WeakReference<View> lock;
        final WeakReference<Object> cell;
        final String dramaGetter;

        Square(String id, String number, View lock, Object cell, String dramaGetter) {
            this.id = id;
            this.number = number;
            this.lock = new WeakReference<>(lock);
            this.cell = new WeakReference<>(cell);
            this.dramaGetter = dramaGetter;
        }

        /** Whether TikTok's lock shows over it, which takes purchases and free periods into account. */
        boolean locked() {
            View view = lock.get();
            return view == null || view.getVisibility() == View.VISIBLE;
        }
    }

    private interface Use {
        void with(List<DramaEpisodes.Episode> episodes);
    }

    private static final Map<View, Square> SQUARES = new WeakHashMap<>();
    /** The picked video ids, all of the drama {@link #drama}. */
    private static final Set<String> PICKED = new LinkedHashSet<>();
    private static long drama;
    /** The drama's episodes, asked for once per picking by the first Save or Pick all. */
    private static List<DramaEpisodes.Episode> loaded;
    /** What each drama's episodes are still being loaded for, in the order it was tapped. */
    private static final Map<Long, List<Use>> WAITING = new HashMap<>();
    /** Counts the taps on Cancel, so a Save still loading knows it was called off. */
    private static int cancels;
    /** Counts the pickings that ended, so a Pick all still loading can't reach into the next one. */
    private static int ended;
    /** The picking a Save still loading was tapped in, so a second tap doesn't save it all twice. */
    private static int saving = -1;
    /** The held square's size, which every square of the list shares. */
    private static int width;
    private static int height;
    private static WeakReference<View> bar = new WeakReference<>(null);
    private static WeakReference<TextView> barLabel = new WeakReference<>(null);

    private EpisodeSquares() {
    }

    /**
     * The end of a square's bind: the square, the lock over it, TikTok's record of the episode, and
     * the cell with the name of its getter for the drama. Never throws: this runs inside TikTok's
     * list.
     */
    public static void bound(View square, View lock, Object episode, Object cell, String dramaGetter) {
        try {
            if (!(square instanceof ViewGroup)) return;
            String id = Reflect.string(episode, "getVid", "vid");
            boolean trailer = Boolean.TRUE.equals(Reflect.property(episode, "isIntro", "isIntro"));
            if (!EpisodePicker.enabled() || id == null || trailer || lock == null) {
                release((ViewGroup) square);
                if (!EpisodePicker.enabled()) clear();
                return;
            }
            SQUARES.put(square, new Square(id, Reflect.string(episode, "getNum", "num"), lock, cell, dramaGetter));
            square.setOnLongClickListener(EpisodeSquares::held);
            render((ViewGroup) square);
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not bind an episode square", failure);
        }
    }

    /** Gives a square back to TikTok as it was. It has no long press of its own. */
    private static void release(ViewGroup square) {
        if (SQUARES.remove(square) == null) return;
        square.setOnLongClickListener(null);
        square.setLongClickable(false);
        uncover(square);
    }

    private static boolean held(View view) {
        try {
            Square square = SQUARES.get(view);
            if (square == null) return false;
            if (!EpisodePicker.enabled()) {
                clear();
                release((ViewGroup) view);
                return false;
            }
            long held = square.locked() ? 0L : dramaOf(square);
            // TikTok's own answer to a tap on a locked square, its offer, comes instead.
            if (held <= 0) return false;
            if (held != drama) clear();
            drama = held;
            width = view.getWidth();
            height = view.getHeight();
            toggle(view);
            return true;
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not pick an episode square", failure);
            return false;
        }
    }

    /** The drama's id: the one long in the data the cell keeps about its drama. */
    private static long dramaOf(Square square) {
        Object data = Reflect.invoke(square.cell.get(), square.dramaGetter);
        if (data == null) return 0L;
        for (Field field : data.getClass().getDeclaredFields()) {
            if (field.getType() != long.class || Modifier.isStatic(field.getModifiers())) continue;
            try {
                field.setAccessible(true);
                return field.getLong(data);
            } catch (Exception failure) {
                Logger.printException(() -> "Could not read the drama's id", failure);
            }
        }
        return 0L;
    }

    private static void toggle(View view) {
        Square square = SQUARES.get(view);
        if (square == null) return;
        Context context = view.getContext();
        if (square.locked()) {
            Utils.showToastShort(L10n.t(context, "Locked"));
            return;
        }
        if (!PICKED.remove(square.id)) PICKED.add(square.id);
        if (PICKED.isEmpty()) {
            clear();
            return;
        }
        refresh();
        showBar(view);
    }

    /** Ends picking: nothing picked, no bar, and every square TikTok's again. */
    static void clear() {
        ended++;
        PICKED.clear();
        drama = 0L;
        loaded = null;
        View shown = bar.get();
        bar = new WeakReference<>(null);
        barLabel = new WeakReference<>(null);
        refresh();
        if (shown != null && shown.getParent() instanceof ViewGroup) ((ViewGroup) shown.getParent()).removeView(shown);
    }

    private static void refresh() {
        for (View view : new ArrayList<>(SQUARES.keySet())) render((ViewGroup) view);
    }

    private static void uncover(ViewGroup square) {
        View cover = square.findViewWithTag(COVER_TAG);
        if (cover != null) square.removeView(cover);
    }

    /** While anything is picked, the square's cover with a tick when it's picked; otherwise nothing. */
    private static void render(ViewGroup view) {
        Square square = SQUARES.get(view);
        if (PICKED.isEmpty() || square == null) {
            uncover(view);
            return;
        }
        Context context = view.getContext();
        TextView cover = view.findViewWithTag(COVER_TAG);
        if (cover == null) {
            cover = new TextView(context);
            cover.setTag(COVER_TAG);
            cover.setGravity(Gravity.TOP | Gravity.END);
            cover.setTextColor(SettingsUi.OVERLAY_ACCENT);
            cover.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            cover.setIncludeFontPadding(false);
            int inset = SettingsUi.dp(context, 4);
            cover.setPaddingRelative(inset, inset, inset, inset);
            cover.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setClassName("android.widget.CheckBox");
                    info.setCheckable(true);
                    info.setChecked(host.isSelected());
                }
            });
            cover.setOnClickListener(tapped -> toggle(view));
            // The square sizes itself by its width, so a cover as big as its parent could stretch it.
            view.addView(cover, new ViewGroup.LayoutParams(width > 0 ? width : -1, height > 0 ? height : -1));
        }
        cover.bringToFront();
        boolean picked = PICKED.contains(square.id);
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(SettingsUi.dp(context, 4));
        ring.setColor(picked ? Color.argb(70, 0, 0, 0) : Color.TRANSPARENT);
        if (picked) ring.setStroke(SettingsUi.dp(context, 2), SettingsUi.OVERLAY_ACCENT);
        cover.setBackground(ring);
        cover.setText(picked ? "✓" : "");
        cover.setSelected(picked);
        String name = L10n.f(context, "Episode %1$s", square.number == null ? "" : square.number);
        cover.setContentDescription(square.locked() ? name + " · " + L10n.t(context, "Locked") : name);
    }

    /** Picks every episode of the drama the account can watch, the ones not scrolled to included. */
    static void pickAll(Context context) {
        int asked = ended;
        withEpisodes(context, episodes -> {
            // The list closed or Cancel was tapped while the episodes loaded.
            if (asked != ended) return;
            for (DramaEpisodes.Episode episode : episodes) {
                // A preview is what TikTok sends for an episode it locks.
                if (!episode.locked && !episode.preview) PICKED.add(episode.id);
            }
            refresh();
            count(context);
        });
    }

    /**
     * Saves the picks as one run of at most {@link GridPicker#MAX_PICKED}, in episode order. Those
     * are unpicked, so what's left is what the next Save takes. Closing the list while its episodes
     * still load doesn't stop the save; Cancel does. Until then it takes what's picked when they're
     * in, so a Pick all tapped just before it counts.
     */
    static void save(Context context) {
        if (saving == ended) return;
        saving = ended;
        Set<String> tapped = new LinkedHashSet<>(PICKED);
        int asked = cancels;
        int picking = ended;
        withEpisodes(context, episodes -> {
            if (saving == picking) saving = -1;
            if (asked != cancels) return;
            boolean open = picking == ended;
            Set<String> wanted = open ? new LinkedHashSet<>(PICKED) : tapped;
            List<Object> posts = new ArrayList<>();
            List<String> run = new ArrayList<>();
            int more = 0;
            for (DramaEpisodes.Episode episode : episodes) {
                if (episode.locked || !wanted.contains(episode.id)) continue;
                if (posts.size() >= GridPicker.MAX_PICKED) {
                    more++;
                    continue;
                }
                posts.add(episode.post);
                run.add(episode.id);
            }
            if (posts.isEmpty()) {
                Utils.showToastLong(L10n.t("Couldn't load the episodes. Try again."));
                return;
            }
            if (!EpisodePicker.starter.start(context, posts) || !open) return;
            // With nothing left for another run, a pick TikTok lists no episode for goes too.
            PICKED.removeAll(more > 0 ? run : wanted);
            if (PICKED.isEmpty()) {
                clear();
                return;
            }
            refresh();
            count(context);
            if (more > 0) {
                Utils.showToastLong(L10n.f(context, "Saving %1$s. Tap Save again for the rest.",
                        String.valueOf(run.size())));
            }
        });
    }

    /** The drama's episodes, from this picking's first answer or asked for off the main thread. */
    private static void withEpisodes(Context context, Use use) {
        if (loaded != null) {
            use.with(loaded);
            return;
        }
        long asked = drama;
        if (asked <= 0) return;
        Utils.showToastShort(L10n.t(context, "Loading episodes"));
        List<Use> line = WAITING.get(asked);
        if (line != null) {
            line.add(use);
            return;
        }
        WAITING.put(asked, new ArrayList<>(Collections.singletonList(use)));
        count(context);
        EpisodePicker.Loader load = EpisodePicker.loader;
        boolean started = EpisodePicker.worker.run(() -> {
            List<DramaEpisodes.Episode> answer = null;
            try {
                answer = load.load(asked);
            } catch (Exception | LinkageError failure) {
                Logger.printException(() -> "Could not load the drama's episodes", failure);
            }
            List<DramaEpisodes.Episode> episodes = answer;
            Utils.runOnMainThreadNowOrLater(() -> {
                List<Use> due = WAITING.remove(asked);
                count(context);
                if (episodes == null || episodes.isEmpty()) {
                    saving = -1;
                    Utils.showToastLong(L10n.t("Couldn't load the episodes. Try again."));
                    return;
                }
                if (asked == drama) loaded = episodes;
                if (due == null) return;
                for (Use next : due) next.with(episodes);
            });
        });
        if (started) return;
        WAITING.remove(asked);
        saving = -1;
        count(context);
    }

    private static void showBar(View view) {
        Activity activity = GridPicker.activityOf(view);
        // The list is a sheet in a window of its own, and the bar has to sit in that one.
        ViewGroup content = view.getRootView().findViewById(android.R.id.content);
        if (activity == null || content == null) return;
        View shown = bar.get();
        if (shown == null || shown.getParent() != content) {
            View old = shown;
            shown = newBar(activity);
            bar = new WeakReference<>(shown);
            if (old != null && old.getParent() instanceof ViewGroup) ((ViewGroup) old.getParent()).removeView(old);
            content.addView(shown, BlockAuthorOverlay.bannerParams(activity, content));
        }
        count(activity);
    }

    private static void count(Context context) {
        TextView label = barLabel.get();
        if (label == null) return;
        String text = WAITING.containsKey(drama) ? L10n.t(context, "Loading episodes")
                : L10n.quantity(context, PICKED.size(), "One picked", "%1$s picked", String.valueOf(PICKED.size()));
        label.setText(text);
        label.setContentDescription(text);
    }

    private static View newBar(Activity activity) {
        LinearLayout row = new LinearLayout(activity);
        row.setTag(BAR_TAG);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(SettingsUi.dp(activity, 16), SettingsUi.dp(activity, 4),
                SettingsUi.dp(activity, 8), SettingsUi.dp(activity, 4));
        row.setBackground(SettingsUi.overlayBanner(activity));
        // A tap between the buttons mustn't fall through to the squares under the bar.
        row.setClickable(true);

        TextView label = new TextView(activity);
        label.setTextColor(SettingsUi.OVERLAY_TEXT);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, SettingsUi.TEXT_BODY_SMALL);
        label.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
        barLabel = new WeakReference<>(label);

        TextView all = GridPicker.button(activity, L10n.t(activity, "Pick all"));
        all.setOnClickListener(tapped -> pickAll(activity));
        row.addView(all, new LinearLayout.LayoutParams(-2, -2));
        TextView save = GridPicker.button(activity, L10n.t(activity, "Save"));
        save.setOnClickListener(tapped -> save(activity));
        row.addView(save, new LinearLayout.LayoutParams(-2, -2));
        TextView cancel = GridPicker.button(activity, L10n.t(activity, "Cancel"));
        cancel.setOnClickListener(tapped -> {
            cancels++;
            clear();
        });
        row.addView(cancel, new LinearLayout.LayoutParams(-2, -2));
        row.addOnAttachStateChangeListener(new ClosedList(row));
        return row;
    }

    /**
     * Ends picking when the list goes away: its window closes, or it's put out of sight in a window
     * that stays. Moving between two ranges of a long list hides one set of squares for a moment
     * before the next shows, so an empty look is checked again a little later.
     */
    private static final class ClosedList implements View.OnAttachStateChangeListener,
            ViewTreeObserver.OnGlobalLayoutListener, Runnable {
        private final View row;
        private ViewTreeObserver watched;

        ClosedList(View row) {
            this.row = row;
        }

        @Override public void onViewAttachedToWindow(View view) {
            watched = view.getViewTreeObserver();
            watched.addOnGlobalLayoutListener(this);
        }

        @Override public void onViewDetachedFromWindow(View view) {
            view.removeCallbacks(this);
            if (watched != null && watched.isAlive()) watched.removeOnGlobalLayoutListener(this);
            watched = null;
            if (bar.get() != view) return;
            // A sheet can keep its views for the next time it opens, and a parent mustn't lose a
            // child while it's taking all of them down.
            view.setVisibility(View.GONE);
            bar = new WeakReference<>(null);
            Utils.runOnMainThread(() -> {
                if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
            });
            clear();
        }

        @Override public void onGlobalLayout() {
            row.removeCallbacks(this);
            if (!anyShown()) row.postDelayed(this, CLOSED_AFTER_MS);
        }

        @Override public void run() {
            if (bar.get() == row && !anyShown()) clear();
        }

        private static boolean anyShown() {
            for (View view : SQUARES.keySet()) {
                if (view.isAttachedToWindow() && view.isShown()) return true;
            }
            return false;
        }
    }

    static int pickedCount() {
        return PICKED.size();
    }

    static View barForTests() {
        return bar.get();
    }

    static void resetForTests() {
        clear();
        SQUARES.clear();
        WAITING.clear();
        saving = -1;
        cancels = 0;
        width = 0;
        height = 0;
    }
}
