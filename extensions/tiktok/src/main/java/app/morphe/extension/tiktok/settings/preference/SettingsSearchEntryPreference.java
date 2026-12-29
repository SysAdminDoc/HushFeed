/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.preference.Preference;
import android.view.View;
import android.view.ViewGroup;

import app.morphe.extension.tiktok.settings.L10n;

/**
 * Where the search field opens, on the main page and a category's alike. Since HushGram's
 * 2026-12-28 redesign the field is folded away behind the bar's search button: this row holds the
 * field's place in the list and draws nothing, so the page starts with its settings. The bar's
 * button and Back open and fold it (TikTokPreferenceFragment.openSearch and closeSearch).
 */
@SuppressWarnings("deprecation")
public final class SettingsSearchEntryPreference extends Preference {
    public static final String KEY = "hushfeed_search_entry";
    public static final String ROW_TAG = "hushfeed_search_entry_row";

    public SettingsSearchEntryPreference(Context context, OnPreferenceClickListener listener) {
        super(context);
        setKey(KEY);
        setPersistent(false);
        setTitle(L10n.t(context, "Search settings"));
        setOnPreferenceClickListener(listener);
        // Folded: a keyboard's focus or a tap never lands on a row nobody can see.
        setSelectable(false);
        setOrder(-800);
    }

    @Override
    protected View onCreateView(ViewGroup parent) {
        View folded = new View(getContext());
        folded.setTag(ROW_TAG);
        folded.setMinimumHeight(0);
        folded.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return folded;
    }
}
