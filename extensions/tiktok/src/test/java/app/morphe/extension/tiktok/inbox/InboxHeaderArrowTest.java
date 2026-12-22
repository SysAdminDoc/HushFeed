package app.morphe.extension.tiktok.inbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Rect;
import android.view.View;
import android.widget.RelativeLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import app.morphe.extension.shared.Utils;

/**
 * Issue #758: the Inbox header's add icon under TikTok's back arrow. The header is built to the
 * sizes and rules of TikTok 48.3.3's own layout, at one pixel a dp.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "mdpi")
public class InboxHeaderArrowTest {
    private static final int ARROW = 101;
    private static final int ADD = 102;
    private static final int END_ICONS = 103;

    private RelativeLayout header;
    private View arrow;
    private View add;
    private View endIcons;

    @Before public void header() {
        Context context = RuntimeEnvironment.getApplication();
        Utils.setContext(context);
        header = new RelativeLayout(context);
        header.setPadding(6, 0, 6, 0);
        arrow = icon(ARROW, 24, RelativeLayout.ALIGN_PARENT_START);
        ((RelativeLayout.LayoutParams) arrow.getLayoutParams()).setMarginStart(10);
        arrow.setVisibility(View.GONE);
        add = icon(ADD, 44, RelativeLayout.ALIGN_PARENT_START);
        endIcons = icon(END_ICONS, 88, RelativeLayout.ALIGN_PARENT_END);
    }

    @Test public void theAddIconMovesBesideAnArrowAtTheStart() {
        arrow.setVisibility(View.VISIBLE);
        layOut();
        assertTrue("TikTok's own layout draws one over the other", overlap(arrow, add));
        Rect search = bounds(endIcons);

        arrange();
        layOut();
        assertFalse(overlap(arrow, add));
        assertEquals("the arrow keeps its place", 16, arrow.getLeft());
        assertEquals("the add icon sits right beside it", 40, add.getLeft());
        assertEquals("the end icons stay", search, bounds(endIcons));
    }

    @Test public void aSecondPassKeepsTheAddIconThere() {
        arrow.setVisibility(View.VISIBLE);
        arrange();
        layOut();
        arrange();
        arrange();
        layOut();
        assertEquals(40, add.getLeft());
    }

    @Test public void theEndIconsMoveBesideAnArrowAtTheEnd() {
        arrow.setVisibility(View.VISIBLE);
        RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) arrow.getLayoutParams();
        params.removeRule(RelativeLayout.ALIGN_PARENT_START);
        params.addRule(RelativeLayout.ALIGN_PARENT_END);
        params.setMarginStart(0);
        params.setMarginEnd(16);
        arrow.setLayoutParams(params);
        layOut();
        assertTrue("TikTok's own layout draws one over the other", overlap(arrow, endIcons));

        arrange();
        layOut();
        assertFalse(overlap(arrow, endIcons));
        assertEquals("the add icon stays at the start", 6, add.getLeft());
    }

    @Test public void aHeaderWithNoArrowIsLeftAlone() {
        layOut();
        Rect before = bounds(add);
        Rect search = bounds(endIcons);
        arrange();
        assertFalse("nothing asked for a new layout", header.isLayoutRequested());
        layOut();
        assertEquals(before, bounds(add));
        assertEquals(search, bounds(endIcons));
    }

    @Test public void theAddIconGoesBackWhenTheArrowGoes() {
        arrow.setVisibility(View.VISIBLE);
        arrange();
        layOut();
        arrow.setVisibility(View.GONE);
        arrange();
        layOut();
        assertEquals(6, add.getLeft());

        arrow.setVisibility(View.VISIBLE);
        arrange();
        layOut();
        assertEquals("and beside it again when it's back", 40, add.getLeft());
    }

    @Test public void aRightToLeftHeaderIsMirrored() {
        header.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        arrow.setVisibility(View.VISIBLE);
        layOut();
        assertTrue(overlap(arrow, add));
        arrange();
        layOut();
        assertFalse(overlap(arrow, add));
        assertEquals(360 - 40, add.getRight());
    }

    @Test public void theStandaloneInboxKeepsTikToksOwnPlacement() {
        // TikTok's pass there: the add icon goes to the end and the end icons go before it.
        arrow.setVisibility(View.VISIBLE);
        RelativeLayout.LayoutParams own = (RelativeLayout.LayoutParams) add.getLayoutParams();
        own.removeRule(RelativeLayout.ALIGN_PARENT_START);
        own.addRule(RelativeLayout.ALIGN_PARENT_END);
        add.setLayoutParams(own);
        RelativeLayout.LayoutParams end = (RelativeLayout.LayoutParams) endIcons.getLayoutParams();
        end.removeRule(RelativeLayout.ALIGN_PARENT_END);
        end.addRule(RelativeLayout.START_OF, ADD);
        endIcons.setLayoutParams(end);
        layOut();
        Rect addAt = bounds(add);
        Rect endAt = bounds(endIcons);
        arrange();
        layOut();
        assertEquals(addAt, bounds(add));
        assertEquals(endAt, bounds(endIcons));
    }

    @Test public void aHeaderShapedAnotherWayIsLeftAlone() {
        InboxHeaderArrow.arrange(null, ARROW, END_ICONS);
        InboxHeaderArrow.arrange(new View(RuntimeEnvironment.getApplication()), ARROW, END_ICONS);
        layOut();
        InboxHeaderArrow.arrange(add, 999, END_ICONS);
        assertFalse(header.isLayoutRequested());
    }

    private void arrange() {
        InboxHeaderArrow.arrange(add, ARROW, END_ICONS);
    }

    private View icon(int id, int width, int rule) {
        View view = new View(header.getContext());
        view.setId(id);
        RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(width, 24);
        params.addRule(rule);
        params.addRule(RelativeLayout.CENTER_VERTICAL);
        header.addView(view, params);
        return view;
    }

    private void layOut() {
        header.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(44, View.MeasureSpec.EXACTLY));
        header.layout(0, 0, 360, 44);
    }

    private static Rect bounds(View view) {
        return new Rect(view.getLeft(), view.getTop(), view.getRight(), view.getBottom());
    }

    private static boolean overlap(View one, View other) {
        return Rect.intersects(bounds(one), bounds(other));
    }
}
