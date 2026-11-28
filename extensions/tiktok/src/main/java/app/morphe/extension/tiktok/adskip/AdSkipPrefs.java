// Forked from: https://github.com/MidTano/metra-tiktok-sponsorblock/blob/0830bb4f05cc2499250241fe105922007910492e/extensions/tiktok/src/main/java/app/morphe/extension/tiktok/adskip/AdSkipPrefs.java
/*
 * Copyright 2026 Metra contributors
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.adskip;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.Utils;


/** SharedPreferences storage for editor options and local counters. */
public final class AdSkipPrefs {
    public static final String NAME = "metra_adskip";

    private AdSkipPrefs() {}

    @Nullable
    static SharedPreferences get() {
        Context context = Utils.getContext();
        return context == null ? null : context.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }


}
