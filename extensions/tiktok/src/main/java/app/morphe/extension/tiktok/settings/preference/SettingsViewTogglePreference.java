/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * The two view switches follow HushGram's view and grid toggles (SysAdminDoc/HushGram,
 * HushgramPreferenceFragment), the shared settings look of the Hush packages.
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.preference.Preference;

import app.morphe.extension.shared.settings.preference.ImmediateAction;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * The home page's two view switches, in a small card of their own after Report a problem: one
 * between categories and every row in one list, one between the categories as rows and as a grid
 * of tiles. Each names the view a tap gives, not the one showing, and a tap switches in place, so
 * neither gets a chevron. In the list view the first sits right under the search, the way back to
 * the categories, and the grid switch goes, since there are no categories to lay out.
 */
@SuppressWarnings("deprecation")
public final class SettingsViewTogglePreference extends Preference implements ImmediateAction {
    public static final String KEY = "hushfeed_view_toggle";
    public static final String GRID_KEY = "hushfeed_grid_toggle";

    /** Which of the two switches a row is. */
    enum Kind { LIST, GRID }

    private final Kind kind;

    public SettingsViewTogglePreference(Context context, OnPreferenceClickListener listener) {
        this(context, Kind.LIST, listener);
    }

    SettingsViewTogglePreference(Context context, Kind kind, OnPreferenceClickListener listener) {
        super(context);
        this.kind = kind;
        setKey(kind == Kind.GRID ? GRID_KEY : KEY);
        setPersistent(false);
        setOnPreferenceClickListener(listener);
        refresh();
    }

    /**
     * The order it takes in the list view: right after the search (-900), the way back to the
     * categories where the reader starts.
     */
    static final int ORDER_IN_LIST = -850;
    /** The order it takes under the categories: in a small card of its own after Report a problem. */
    static final int ORDER_UNDER_CATEGORIES = 30_010;
    /** The grid switch, right under the list switch in that card. */
    static final int GRID_ORDER = 30_011;

    Kind kind() {
        return kind;
    }

    /** Whether the home page shows the categories as a grid of tiles. */
    static boolean grid() {
        return Settings.SETTINGS_CATEGORY_GRID.savedValue() && !Settings.SETTINGS_AS_LIST.savedValue();
    }

    /** Puts the title, the tile and the place in step with the saved view. */
    public void refresh() {
        Context context = getContext();
        boolean list = Settings.SETTINGS_AS_LIST.savedValue();
        if (kind == Kind.GRID) {
            boolean grid = Settings.SETTINGS_CATEGORY_GRID.savedValue();
            setTitle(L10n.t(context, grid ? "Show categories as rows" : "Show categories as a grid"));
            setIcon(SettingsMenuPreference.lineIconDrawable(context,
                    grid ? SettingsMenuPreference.Icon.LIST : SettingsMenuPreference.Icon.GRID));
            setOrder(GRID_ORDER);
            return;
        }
        setTitle(L10n.t(context, list ? "Show settings by category" : "Show all settings as a list"));
        setIcon(SettingsMenuPreference.lineIconDrawable(context,
                list ? SettingsMenuPreference.Icon.GRID : SettingsMenuPreference.Icon.LIST));
        setOrder(list ? ORDER_IN_LIST : ORDER_UNDER_CATEGORIES);
    }

    @Override public boolean actsOnTap() {
        return true;
    }
}
