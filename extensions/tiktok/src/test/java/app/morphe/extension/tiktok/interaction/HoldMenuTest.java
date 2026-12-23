package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.view.ContextThemeWrapper;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SettingsContextRule;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** A held video's menu, whose show() asks HoldMenu first the way the patch has TikTok's ask. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class HoldMenuTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private Activity page;

    @Before public void setUp() {
        HoldMenu.resetForTests();
        page = Robolectric.buildActivity(Activity.class).setup().visible().get();
    }

    @After public void tearDown() {
        HoldMenu.resetForTests();
        HookStatus.clear();
    }

    private static final class Menu extends Dialog {
        Menu(Context context) {
            super(context);
        }

        @Override public void show() {
            if (HoldMenu.alreadyOpen(this)) return;
            super.show();
        }
    }

    @Test public void oneHoldThatTwoListenersHearOpensOneMenu() {
        Menu first = new Menu(page);
        Menu second = new Menu(new ContextThemeWrapper(page, 0));
        first.show();
        second.show();

        assertTrue(first.isShowing());
        assertFalse("a second menu opened under the first", second.isShowing());
    }

    @Test public void theNextHoldOpensItsMenuOnceTheFirstIsClosed() {
        Menu first = new Menu(page);
        first.show();
        first.dismiss();

        Menu next = new Menu(page);
        next.show();
        assertTrue(next.isShowing());
    }

    @Test public void aMenuHiddenAndShownAgainIsItsOwn() {
        Menu menu = new Menu(page);
        menu.show();
        menu.show();
        assertTrue(menu.isShowing());
    }

    @Test public void aMenuLeftOpenOnTheScreenBelowDoesNotCostThisOneIts() {
        Menu below = new Menu(page);
        below.show();
        Menu menu = new Menu(Robolectric.buildActivity(Activity.class).setup().visible().get());
        menu.show();
        assertTrue(menu.isShowing());
    }
}
