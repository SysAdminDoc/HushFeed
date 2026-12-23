/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import static org.junit.Assert.*;

import android.app.AlertDialog;
import android.view.View;
import android.widget.EditText;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.UiCapture;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsPagesTest.PageActivity;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 29, qualifiers = "en-rUS-w360dp-h720dp-night-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class UnreadCountsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private final Info real = new Info(5, Kind.RED_NUM, 5);
    private final Chat chat = new Chat("group:7");
    private boolean previous;

    @Before public void setUp() {
        previous = SettingsStatus.unreadCountsEnabled;
        SettingsStatus.unreadCountsEnabled = true;
        SignedInUser.idForTests = "11";
        Settings.UNREAD_COUNT_EDITS.save(true);
        Settings.UNREAD_COUNT_VALUES.save("");
    }

    @After public void tearDown() {
        Settings.UNREAD_COUNT_EDITS.resetToDefault();
        Settings.UNREAD_COUNT_VALUES.resetToDefault();
        SignedInUser.idForTests = null;
        SettingsStatus.unreadCountsEnabled = previous;
    }

    @Test public void editedRowsSurviveReloadButNeverChangeTheOriginalOrAnotherAccount() {
        assertSame(real, UnreadCounts.rowUnread(real, chat));
        assertTrue(UnreadCounts.save("11", chat.id, 999));
        String saved = Settings.UNREAD_COUNT_VALUES.savedValue();
        assertRow(999, Kind.RED_NUM, 999);
        assertTrue(UnreadCounts.reset());
        assertSame(real, UnreadCounts.rowUnread(real, chat));
        Settings.UNREAD_COUNT_VALUES.save(saved);
        assertRow(999, Kind.RED_NUM, 999);
        assertSame(real, UnreadCounts.rowUnread(real, new Chat("other")));
        SignedInUser.idForTests = "22";
        assertSame(real, UnreadCounts.rowUnread(real, chat));
        assertFalse(UnreadCounts.save("11", chat.id, 7));
        assertTrue(UnreadCounts.save("22", chat.id, 0));
        assertRow(0, Kind.NONE, 0);
        assertTrue(UnreadCounts.reset());
        assertSame(real, UnreadCounts.rowUnread(real, chat));
        SignedInUser.idForTests = "11";
        assertRow(999, Kind.RED_NUM, 999);
        assertEquals(5, real.cell);
        assertEquals(5, real.inbox);
        SignedInUser.idForTests = "";
        assertSame(real, UnreadCounts.rowUnread(real, chat));
        assertFalse(UnreadCounts.reset());
    }

    @Test public void mutedHiddenAndDisabledChatsNeverAddToTheBadge() {
        assertTrue(UnreadCounts.save("11", chat.id, 9));
        chat.muted = true;
        assertRow(9, Kind.GRAY_NUM, 0);
        chat.muted = false;
        chat.hidden = true;
        assertSame(real, UnreadCounts.rowUnread(real, chat));
        chat.hidden = false;
        Settings.UNREAD_COUNT_EDITS.save(false);
        assertSame(real, UnreadCounts.rowUnread(real, chat));
        Settings.UNREAD_COUNT_EDITS.save(true);
        assertTrue(UnreadCounts.save("11", chat.id, null));
        assertSame(real, UnreadCounts.rowUnread(real, chat));
    }

    @Test public void malformedOrFullStoreCannotOverwriteOtherChats() {
        for (String invalid : List.of("broken", "{\"schema\":2,\"chats\":{}}",
                "{\"schema\":1,\"chats\":{\"11:group:7\":-1}}",
                "{\"schema\":1,\"chats\":{\"11:group:7\":1.9}}")) {
            Settings.UNREAD_COUNT_VALUES.save(invalid);
            assertSame(real, UnreadCounts.rowUnread(real, chat));
        }
        Settings.UNREAD_COUNT_VALUES.save("broken");
        assertTrue(UnreadCounts.reset());
        assertEquals("", Settings.UNREAD_COUNT_VALUES.savedValue());
        Settings.UNREAD_COUNT_VALUES.save("{\"schema\":2,\"chats\":{}}");
        assertFalse(UnreadCounts.save("11", chat.id, 2));
        assertFalse(UnreadCounts.reset());
        Settings.UNREAD_COUNT_VALUES.save("");
        assertFalse(UnreadCounts.save("11", chat.id, -1));
        assertFalse(UnreadCounts.save("11", chat.id, 1000));
        StringBuilder full = new StringBuilder("{\"schema\":1,\"chats\":{");
        for (int i = 0; i < 200; i++) {
            if (i > 0) full.append(',');
            full.append("\"11:").append(i).append("\":5");
        }
        Settings.UNREAD_COUNT_VALUES.save(full.append("}}").toString());
        assertFalse(UnreadCounts.save("11", chat.id, 1));
        assertTrue(UnreadCounts.save("11", "1", 4));
        assertTrue(UnreadCounts.save("11", "2", null));
        assertTrue(UnreadCounts.save("11", chat.id, 2));
        assertRow(2, Kind.RED_NUM, 2);
    }

    @Test public void bothHoldMenusEditOnlyTheHeldConversation() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            var activity = owner.get();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(40));
            assertTrue(activity.getWindow().getDecorView().isAttachedToWindow());
            List<Object> rows = new ArrayList<>();
            rows.add(new Popover());
            Session held = new Session(chat);
            Settings.UNREAD_COUNT_EDITS.save(false);
            UnreadCounts.addPopoverRow(rows, held, activity);
            assertEquals(1, rows.size());
            Settings.UNREAD_COUNT_EDITS.save(true);
            UnreadCounts.addPopoverRow(rows, new Session(new Object()), activity);
            assertEquals(1, rows.size());
            UnreadCounts.addPopoverRow(rows, held, activity);
            assertEquals(2, rows.size());
            // TikTok reads the answer as a Boolean, and true closes the menu. Anything else is a crash (#705).
            assertEquals(true, ((Popover) rows.get(1)).click.invoke());
            // Dialog posts onShow, which installs the validating click listener, on the main looper.
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(80));
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            assertTrue(dialog.isShowing());
            View decor = dialog.getWindow().getDecorView();
            EditText input = decor.findViewWithTag("unread_count");
            input.setText("1000");
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            assertTrue(dialog.isShowing());
            assertSame(real, UnreadCounts.rowUnread(real, chat));
            capture(decor, "unread-invalid");
            input.setText("7");
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            assertRow(7, Kind.RED_NUM, 7);

            rows.clear();
            rows.add(new Action());
            UnreadCounts.addActionRow(rows, held, activity);
            Action added = (Action) rows.get(1);
            assertFalse(added.LIZ.isEmpty());
            assertSame(kotlin.Unit.INSTANCE, added.click.invoke(null));
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(80));
            dialog = ShadowAlertDialog.getLatestAlertDialog();
            decor = dialog.getWindow().getDecorView();
            input = decor.findViewWithTag("unread_count");
            assertEquals("7", input.getText().toString());
            capture(decor, "unread");
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
            assertSame(real, UnreadCounts.rowUnread(real, chat));
        }
    }

    private static void capture(View decor, String name) throws Exception {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(120));
        assertTrue("Detached " + name + ", parent " + decor.getParent(), decor.isAttachedToWindow());
        decor.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.AT_MOST));
        UiCapture.save(decor, "dialogs/dark/" + name + ".png", 360, decor.getMeasuredHeight());
    }

    private void assertRow(int cell, Kind kind, int inbox) {
        Info result = (Info) UnreadCounts.rowUnread(real, chat);
        assertEquals(cell, result.cell);
        assertEquals(kind, result.kind);
        assertEquals(inbox, result.inbox);
    }

    public enum Kind { NONE, RED_NUM, GRAY_NUM }
    public static final class Info {
        final int cell, inbox;
        final Kind kind;
        public Info(int cell, Kind kind, int inbox) {
            this.cell = cell;
            this.kind = kind;
            this.inbox = inbox;
        }
    }

    public static final class Chat {
        final String id;
        boolean muted, hidden;
        Chat(String id) { this.id = id; }
        public String getConversationId() { return id; }
        public boolean isMute() { return muted; }
        public boolean isHide() { return hidden; }
    }

    public static final class Session {
        public final Object LIZJ;
        Session(Object chat) { LIZJ = chat; }
    }

    public interface Tap { Object invoke(); }
    public interface Select { Object invoke(Object row); }
    public static final class Popover {
        Tap click;
        public Popover() {}
        public Popover(CharSequence label, Tap click, int icon, Select a, int b, Select c, int d,
                       boolean e, boolean f, Tap g, int mask) {
            this.click = click;
            assertEquals(952, mask);
        }
    }

    public static class BaseAction {
        public String LIZ;
        Select click;
        public void LIZ(Select click) { this.click = click; }
    }
    public static final class Action extends BaseAction {
        public void LIZJ(int icon) {}
    }
}
