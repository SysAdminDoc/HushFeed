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

    @Test
    public void aLogPastItsSizeKeepsTheNewestAndADamagedLineIsSkipped() throws Exception {
        Settings.NOTIFICATION_LOG.save(true);
        String filler = new String(new char[700]).replace('\0', 'x');
        for (int index = 0; index < 420; index++) {
            NotificationLog.keep(context, 1_000L + index * NotificationLog.REPEAT_MS, "n" + index, filler);
        }
        java.util.List<org.json.JSONObject> entries = NotificationLog.read(context);
        assertTrue("cut back once past its size: " + entries.size(), entries.size() < 420);
        assertTrue(entries.size() >= NotificationLog.MAX_ENTRIES);
        assertEquals("n419", entries.get(entries.size() - 1).getString("title"));

        try (java.io.FileOutputStream out = new java.io.FileOutputStream(NotificationLog.file(context), true)) {
            out.write("{\"t\":1,\"tit".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        NotificationLog.keep(context, 9_000_000L, "after", "a crash");
        java.util.List<org.json.JSONObject> again = NotificationLog.read(context);
        assertEquals("a crash", again.get(again.size() - 1).getString("text"));
    }
}
