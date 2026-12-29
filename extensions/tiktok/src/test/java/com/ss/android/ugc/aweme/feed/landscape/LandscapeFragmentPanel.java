package com.ss.android.ugc.aweme.feed.landscape;

import app.morphe.extension.tiktok.interaction.LandscapeHoldMenuTest;

/**
 * The landscape viewer's panel. On 48.4.2 it's one of the panels TikTok's hold sheet takes
 * (LX/05Bh, a name Java can't spell, so the test's SheetPanel stands in for it).
 */
public class LandscapeFragmentPanel implements LandscapeHoldMenuTest.SheetPanel {
    public String getEventType() {
        return "homepage_hot";
    }
}
