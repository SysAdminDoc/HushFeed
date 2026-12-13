/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.reflect.Method;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.HushfeedPause;

/**
 * A reply sent from a message notification leaves Android holding the notification with a
 * spinner, since TikTok only cancels it (#684). The clear now posts it once more, silently and
 * with a timeout, so the spinner goes and the cancel that follows can take it away.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class NotificationRepliesTest {
    private static final String TAG = "app_notify_ame";
    private static final int ID = 7;

    private Context context;
    private NotificationManager manager;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        // Settings and Pause read their preferences through the extension's context.
        Utils.setContext(context);
        manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
    }

    @After
    public void tearDown() throws Exception {
        pause(HushfeedPause.Reason.NONE);
        manager.cancelAll();
    }

    @Test
    public void aRepliedNotificationIsPostedAgainQuietlyAndTimesOut() {
        manager.notify(TAG, ID, message(true));

        NotificationReplies.beforeClear(context, TAG, ID);

        Notification after = posted(TAG, ID);
        assertNotNull(after);
        assertEquals("Android's reply mark is gone", 0,
                after.flags & NotificationReplies.LIFETIME_EXTENDED_BY_DIRECT_REPLY);
        assertNotEquals("no sound or pop up", 0, after.flags & Notification.FLAG_ONLY_ALERT_ONCE);
        assertEquals(NotificationReplies.REMOVE_AFTER_MS, after.getTimeoutAfter());
        assertEquals("Ana", after.extras.getCharSequence(Notification.EXTRA_TITLE).toString());
        assertEquals("hey", after.extras.getCharSequence(Notification.EXTRA_TEXT).toString());
    }

    @Test
    public void aNotificationWithoutTheReplyMarkIsLeftToTikTok() {
        Notification plain = message(false);
        manager.notify(TAG, ID, plain);

        NotificationReplies.beforeClear(context, TAG, ID);

        assertUntouched(plain, posted(TAG, ID));
    }

    @Test
    public void onlyTheTagAndIdBeingClearedAreLookedAt() {
        Notification other = message(true);
        manager.notify(TAG, ID + 1, other);
        Notification untagged = message(true);
        manager.notify(ID, untagged);

        NotificationReplies.beforeClear(context, TAG, ID);

        assertUntouched(other, posted(TAG, ID + 1));
        assertUntouched(untagged, posted(null, ID));
        assertNull("nothing is posted for a notification that's gone", posted(TAG, ID));
    }

    @Test
    public void pausedHushfeedLeavesTheNotificationAlone() throws Exception {
        Notification replied = message(true);
        manager.notify(TAG, ID, replied);
        pause(HushfeedPause.Reason.SWITCH);

        NotificationReplies.beforeClear(context, TAG, ID);

        assertUntouched(replied, posted(TAG, ID));
    }

    @Test
    @Config(sdk = 34)
    public void androidFourteenAndOlderKeepTikToksCancel() {
        Notification replied = message(true);
        manager.notify(TAG, ID, replied);

        NotificationReplies.beforeClear(context, TAG, ID);

        assertUntouched(replied, posted(TAG, ID));
    }

    @Test
    public void noContextDoesNothing() {
        NotificationReplies.beforeClear(null, TAG, ID);
        assertEquals(0, manager.getActiveNotifications().length);
    }

    private Notification message(boolean replied) {
        Notification notification = new Notification.Builder(context, "im_channel")
                .setSmallIcon(android.R.drawable.ic_dialog_email)
                .setContentTitle("Ana")
                .setContentText("hey")
                .build();
        if (replied) notification.flags |= NotificationReplies.LIFETIME_EXTENDED_BY_DIRECT_REPLY;
        return notification;
    }

    private Notification posted(String tag, int id) {
        for (StatusBarNotification posted : manager.getActiveNotifications()) {
            if (posted.getId() == id && TextUtils.equals(posted.getTag(), tag)) return posted.getNotification();
        }
        return null;
    }

    private static void assertUntouched(Notification expected, Notification actual) {
        assertNotNull(actual);
        assertSame(expected, actual);
        assertEquals(0, actual.flags & Notification.FLAG_ONLY_ALERT_ONCE);
        assertEquals(0L, actual.getTimeoutAfter());
    }

    private static void pause(HushfeedPause.Reason why) throws Exception {
        Method pause = HushfeedPause.class.getDeclaredMethod("pauseForTests", HushfeedPause.Reason.class);
        pause.setAccessible(true);
        pause.invoke(null, why);
    }
}
