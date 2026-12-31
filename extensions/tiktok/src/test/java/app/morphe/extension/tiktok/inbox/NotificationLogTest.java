package app.morphe.extension.tiktok.inbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * #814: a like or follow request that's taken back used to leave no trace once TikTok removed its
 * notification. With the log on, every notification TikTok posts is kept on the phone.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class NotificationLogTest {
    private static final String ACTIVITY = "like_push_associated_4";
    private static final String SUGGESTED = "recommend_video_push_associated_4";

    private Context context;
    private NotificationManager manager;
    private boolean controlsBefore, blockBefore;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        Utils.setContext(context);
        controlsBefore = SettingsStatus.notificationControlsEnabled;
        blockBefore = SettingsStatus.suggestedVideoPushBlockEnabled;
        SettingsStatus.notificationControlsEnabled = true;
        SettingsStatus.suggestedVideoPushBlockEnabled = true;
        manager = context.getSystemService(NotificationManager.class);
        for (String id : new String[]{ACTIVITY, SUGGESTED}) {
            manager.createNotificationChannel(new NotificationChannel(id, id, NotificationManager.IMPORTANCE_HIGH));
        }
        NotificationLog.clear(context);
    }

    @After
    public void tearDown() {
        NotificationLog.clear(context);
        Settings.NOTIFICATION_LOG.resetToDefault();
        SettingsStatus.notificationControlsEnabled = controlsBefore;
        SettingsStatus.suggestedVideoPushBlockEnabled = blockBefore;
    }

    private Notification notification(String channel, String title, String text) {
        return new Notification.Builder(context, channel).setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title).setContentText(text).build();
    }

    @Test
    public void aTakenBackLikeStaysInTheLogOnlyWhileTheSwitchIsOn() {
        assertEquals(Boolean.FALSE, Settings.NOTIFICATION_LOG.defaultValue);
        SuggestedVideoPushBlock.notify(manager, "app_notify_ame", 1, notification(ACTIVITY, "TikTok", "sam liked your video"));
        assertTrue("off by default, nothing is kept", NotificationLog.isEmpty(context));

        Settings.NOTIFICATION_LOG.save(true);
        SuggestedVideoPushBlock.notify(manager, "app_notify_ame", 1, notification(ACTIVITY, "TikTok", "sam liked your video"));
        // TikTok takes it away when the like is taken back. The log keeps it.
        manager.cancel("app_notify_ame", 1);
        SuggestedVideoPushBlock.notify(manager, 2, notification(ACTIVITY, "Follow request", "alex wants to follow you"));
        String log = NotificationLog.text(context);
        assertTrue(log, log.indexOf("alex wants to follow you") < log.indexOf("sam liked your video"));
        assertTrue(log, log.contains("Follow request") && log.contains("TikTok"));

        // The same one posted again as TikTok updates it, an ongoing upload and a dropped
        // suggested video aren't kept.
        SuggestedVideoPushBlock.notify(manager, 2, notification(ACTIVITY, "Follow request", "alex wants to follow you"));
        Notification upload = notification(ACTIVITY, "Posting", "42%");
        upload.flags |= Notification.FLAG_ONGOING_EVENT;
        SuggestedVideoPushBlock.notify(manager, 3, upload);
        SuggestedVideoPushBlock.notify(manager, 4, notification(SUGGESTED, "25M+ people viewed", "a video"));
        assertEquals(2, NotificationLog.read(context).size());
        assertFalse(NotificationLog.text(context).contains("25M+"));

        Settings.NOTIFICATION_LOG.save(false);
        SuggestedVideoPushBlock.notify(manager, 5, notification(ACTIVITY, "TikTok", "kim liked your video"));
        assertEquals("turning it off keeps what's there and adds nothing", 2, NotificationLog.read(context).size());
        NotificationLog.clear(context);
        assertTrue(NotificationLog.isEmpty(context));
    }

    /** What TikTok builds an in-app alert from. */
    public static class Alert {
        public final Template uiTemplate = new Template();

        public static class Template {
            public String title = "", content = "";
            public CharSequence contentChar;
        }
    }

    @Test
    public void whatTikTokIsToldIsKeptEvenWhenNothingReachesTheDrawer() {
        String push = "{\"id\":7301,\"title\":\"New follower\",\"text\":\"kim started following you\"}";
        NotificationLog.received(push);
        assertTrue("off by default, nothing is kept", NotificationLog.isEmpty(context));

        Settings.NOTIFICATION_LOG.save(true);
        NotificationLog.received(push);
        // The open app takes the same one in over its own connection, then posts it too.
        Alert alert = new Alert();
        alert.uiTemplate.title = "New follower";
        alert.uiTemplate.contentChar = "kim started following you";
        NotificationLog.alerted(alert);
        SuggestedVideoPushBlock.notify(manager, "app_notify_ame", 9, notification(ACTIVITY, "TikTok", "kim started following you"));
        assertEquals("one event is one entry", 1, NotificationLog.read(context).size());

        alert.uiTemplate.contentChar = null;
        alert.uiTemplate.content = "sam liked your video";
        NotificationLog.alerted(alert);
        // A push with no words, one about a video TikTok picked and one that isn't JSON.
        NotificationLog.received("{\"id\":7302,\"silent_push\":1}");
        NotificationLog.received("{\"title\":\"25M+ people viewed\",\"extra_str\":\"" + SUGGESTED + "\"}");
        NotificationLog.received("ping");
        assertEquals(2, NotificationLog.read(context).size());

        assertFalse(NotificationLog.text(context).contains("Taken back at"));
        NotificationLog.received("{\"id\":7303,\"revoke_id\":7301,\"title\":\"\",\"text\":\"\"}");
        String log = NotificationLog.text(context);
        assertEquals("the withdrawal marks its entry and adds none", 2, NotificationLog.read(context).size());
        assertTrue(log, log.indexOf("Taken back at") > log.indexOf("kim started following you"));
        assertEquals(log.indexOf("Taken back at"), log.lastIndexOf("Taken back at"));
    }

    @Test
    public void activityRowsAreKeptOnceAndStayGoneAfterAClear() throws Exception {
        long now = System.currentTimeMillis();
        java.util.List<NotificationLog.Entry> page = java.util.Arrays.asList(
                new NotificationLog.Entry("n2", now - 1_000, "Sam (@sam)", "requested to follow you."),
                new NotificationLog.Entry("n1", now - 90_000, "Alex (@alex)", "liked your video."));
        NotificationLog.keepRows(context, page);
        NotificationLog.keepRows(context, page);
        java.util.List<org.json.JSONObject> entries = NotificationLog.read(context);
        assertEquals(2, entries.size());
        assertEquals("oldest first, at the time it happened", now - 90_000, entries.get(0).getLong("t"));

        // A push that came in between is shown between them.
        NotificationLog.keep(context, now - 40_000, "TikTok", "in between", 0);
        String log = NotificationLog.text(context);
        assertTrue(log, log.indexOf("requested to follow") < log.indexOf("in between")
                && log.indexOf("in between") < log.indexOf("liked your video"));

        NotificationLog.clear(context);
        assertTrue(NotificationLog.isEmpty(context));
        NotificationLog.keepRows(context, page);
        assertTrue("a cleared log isn't filled again with the same rows", NotificationLog.isEmpty(context));
        NotificationLog.keepRows(context, java.util.Collections.singletonList(
                new NotificationLog.Entry("n3", System.currentTimeMillis() + 5_000, "Kim", "commented: hi")));
        assertEquals(1, NotificationLog.read(context).size());
    }

    @Test
    public void aLogPastItsSizeKeepsTheNewestAndADamagedLineIsSkipped() throws Exception {
        Settings.NOTIFICATION_LOG.save(true);
        String filler = new String(new char[700]).replace('\0', 'x');
        for (int index = 0; index < 420; index++) {
            NotificationLog.keep(context, 1_000L + index * NotificationLog.REPEAT_MS, "n" + index, filler, 0);
        }
        java.util.List<org.json.JSONObject> entries = NotificationLog.read(context);
        assertTrue("cut back once past its size: " + entries.size(), entries.size() < 420);
        assertTrue(entries.size() >= NotificationLog.MAX_ENTRIES);
        assertEquals("n419", entries.get(entries.size() - 1).getString("title"));

        try (java.io.FileOutputStream out = new java.io.FileOutputStream(NotificationLog.file(context), true)) {
            out.write("{\"t\":1,\"tit".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        NotificationLog.keep(context, 9_000_000L, "after", "a crash", 0);
        java.util.List<org.json.JSONObject> again = NotificationLog.read(context);
        assertEquals("a crash", again.get(again.size() - 1).getString("text"));
    }
}
