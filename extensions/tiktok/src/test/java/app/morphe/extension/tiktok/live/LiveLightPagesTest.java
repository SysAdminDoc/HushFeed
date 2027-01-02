/*
 * Copyright 2027 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** The LIVE web pages TikTok only draws light get their own drawing turned dark (#871). */
@RunWith(RobolectricTestRunner.class)
public class LiveLightPagesTest {
    public static final class Page {
        public String fullUrl;

        Page(String fullUrl) {
            this.fullUrl = fullUrl;
        }
    }

    /** TikTok's web page view: its page, and the view the page is drawn in. */
    public static final class PageView extends FrameLayout {
        final View content;
        Page page;

        PageView(Context context, String url) {
            super(context);
            page = new Page(url);
            content = new View(context);
            addView(content);
        }

        public Object getSparkContext() {
            return page;
        }

        public View getKitView() {
            return content;
        }
    }

    private static final String QUESTIONS =
            "aweme://lynxview?url=https%3A%2F%2Fexample%2Fpages%2Franking-rules%2Ftemplate.js&trait_mode=dark";

    @Test public void onlyTheLeagueAndQuestionsPagesAreLightOnly() {
        assertTrue(LiveLightPages.lightOnly(new Page(QUESTIONS)));
        assertTrue(LiveLightPages.lightOnly(new Page("https://example/pages/ranking-detail/template.js?a=1")));
        assertTrue(LiveLightPages.lightOnly(new Page("aweme://l?url=https%3A%2F%2Fexample%2Fpages%2Franking-detail%2Ftemplate.js&a=1")));
        assertFalse(LiveLightPages.lightOnly(new Page("aweme://lynxview?url=https%3A%2F%2Fexample%2Fpages%2Fgift%2Ftemplate.js")));
        assertFalse(LiveLightPages.lightOnly(new Page(null)));
        assertFalse(LiveLightPages.lightOnly(null));
    }

    @Test public void aLightOnlyPageIsDarkenedOnceAndAnotherPageInItsViewIsNot() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        FrameLayout window = new FrameLayout(context);
        PageView gift = new PageView(context, "aweme://lynxview?url=pages%2Fgift%2Ftemplate.js");
        PageView questions = new PageView(context, QUESTIONS);
        window.addView(questions);
        window.addView(gift);

        assertTrue(LiveLightPages.darkenIn(window, 0));
        assertFalse("it's dark already", LiveLightPages.darkenIn(window, 0));
        assertEquals(View.LAYER_TYPE_HARDWARE, questions.content.getLayerType());
        assertEquals(View.LAYER_TYPE_NONE, gift.content.getLayerType());

        android.app.Activity screen = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        screen.setContentView(window);
        questions.page = new Page("aweme://lynxview?url=pages%2Fgift%2Ftemplate.js");
        window.removeView(questions);
        window.addView(questions);
        assertEquals("another page in the same view", View.LAYER_TYPE_NONE, questions.content.getLayerType());
    }
}
