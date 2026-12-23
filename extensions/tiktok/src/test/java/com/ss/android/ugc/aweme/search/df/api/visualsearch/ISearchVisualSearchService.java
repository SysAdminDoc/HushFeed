package com.ss.android.ugc.aweme.search.df.api.visualsearch;

import android.app.Activity;
import android.graphics.Bitmap;

import app.morphe.extension.tiktok.interaction.VisualSearchTest;

/**
 * Test stand-in for TikTok's real-named visual search service, with the four ways in that take a
 * picture on 48.3.3 and the names R8 gave them there.
 */
public interface ISearchVisualSearchService {
    boolean isFeatureAvailable();
    void LJIIZILJ(Activity activity, Bitmap picture, VisualSearchTest.Post aweme, String enterFrom);
    void LJJIIZI(long at, Bitmap picture, String key);
    void LJJJLL(Activity activity, Bitmap picture, VisualSearchTest.Post aweme, String enterFrom, String source,
                boolean recycle, String token);
    String LJIJI(String first, String second);
}
