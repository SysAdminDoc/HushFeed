/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.util.TypedValue;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.GateReportExport;

import com.bytedance.android.live.base.model.user.User;
import com.bytedance.android.livesdk.model.message.CaptionMessage;
import com.bytedance.android.livesdk.model.message.ChatMessage;
import com.bytedance.android.livesdkapi.depend.model.live.Room;

import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowNotificationManager;
import org.robolectric.shadows.ShadowSystemClock;
import org.robolectric.util.ReflectionHelpers;

/**
 * LIVE name alerts (#424): each message the room's message manager dispatches comes here, and a
 * chat line that mentions you or a caption that says your name raises one alert, a notification
 * while TikTok's notifications are on.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class LiveMentionsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final long ME = 7200000000000000001L;
    private static final long ROOM = 7571234567890123456L;
    private boolean installed;
    private final List<LiveMentions.Alert> alerts = new ArrayList<>();

    @Before public void setUp() {
        installed = SettingsStatus.liveControlsEnabled;
        SettingsStatus.liveControlsEnabled = true;
        Settings.LIVE_NAME_ALERTS.save(false);
        Settings.LIVE_NAME_ALERT_NAMES.save("");
        LiveMentions.resetForTests();
        LiveMentions.alertsForTests = alerts;
        LiveMentions.nowForTests = 1_000_000;
        SignedInUser.idForTests = String.valueOf(ME);
        SignedInUser.handleForTests = "jess_plays22";
        SignedInUser.nicknameForTests = "Jessica Moreno";
    }

    @After public void tearDown() {
        LiveChatLog.clear();
        PausedProcess.set(false);
        SettingsStatus.liveControlsEnabled = installed;
        Settings.LIVE_NAME_ALERTS.save(false);
        Settings.LIVE_NAME_ALERT_NAMES.save("");
        LiveMentions.resetForTests();
        SignedInUser.idForTests = null;
        SignedInUser.handleForTests = null;
        SignedInUser.nicknameForTests = null;
    }

    private static User host() {
        return new User(42L, "Big Host");
    }

    /** The public screen's row, current model and comment view, with the fields used in 48.3.3. */
    private static final class Model {
        ChatMessage LJIL;
    }

    private static final class Holder {
        final Model LLJJJIL = new Model();
        final View itemView;
        final TextView LLL;

        Holder(View row, TextView line) {
            itemView = row;
            LLL = line;
        }
    }

    private static final class RowParams extends FrameLayout.LayoutParams {
        final Holder mViewHolder;

        RowParams(Holder holder) {
            super(240, 60);
            mViewHolder = holder;
        }
    }

    private static final class Page implements AutoCloseable {
        final Room room = new Room();
        final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        final FrameLayout chat = new FrameLayout(activity);
        final FrameLayout row = new FrameLayout(activity);
        final TextView line = new TextView(activity);
        final Holder holder = new Holder(row, line);
        final Map<Object, Boolean> pages = ReflectionHelpers.getStaticField(LiveRecordChip.class, "PAGES");
        final WeakReference<Activity> previous = ReflectionHelpers.getStaticField(LiveRecordChip.class, "host");

        Page() {
            room.idStr = String.valueOf(ROOM);
            line.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12);
            row.addView(line, 240, 60);
            chat.addView(row, new RowParams(holder));
            activity.setContentView(chat);
            pages.put(this, true);
            ReflectionHelpers.setStaticField(LiveRecordChip.class, "host", new WeakReference<>(activity));
            LiveChat.onLoad(chat, null);
        }

        public Activity getActivity() { return activity; }
        public View getView() { return chat; }

        void bind(ChatMessage message, String rendered) {
            holder.LLJJJIL.LJIL = message;
            line.setText(rendered);
            View decor = activity.getWindow().getDecorView();
            decor.measure(View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
            decor.layout(0, 0, 480, 720);
        }

        void draw() {
            ShadowSystemClock.advanceBy(250, TimeUnit.MILLISECONDS);
            chat.getViewTreeObserver().dispatchOnPreDraw();
            chat.getViewTreeObserver().dispatchOnDraw();
        }

        void show(ChatMessage message) {
            bind(message, message.content);
            draw();
        }

        @Override public void close() {
            pages.remove(this);
            ReflectionHelpers.setStaticField(LiveRecordChip.class, "host", previous);
        }
    }

    @Test public void onlyTheBoundMessageCountsEvenWhenOtherLinesShareTheSameTextOrSuffix() {
        try (Page page = new Page()) {
            assertTrue(LiveChatLog.start(page.room.idStr));
            LiveMentions.onMessage(new ChatMessage(ROOM, 1, host(), "hello"));
            LiveMentions.onMessage(new ChatMessage(ROOM, 2, host(), "Big Host: say hello"));
            ChatMessage line = new ChatMessage(ROOM, 3, host(), "say hello");
            LiveMentions.onMessage(line);
            page.bind(line, "Big Host: say hello");
            page.draw();
            assertEquals("say hello\n", LiveChatLog.text(page.room.idStr));
            ChatMessage next = new ChatMessage(ROOM, 4, host(), "say hello");
            LiveMentions.onMessage(next);
            page.draw();
            assertEquals("say hello\n", LiveChatLog.text(page.room.idStr));
            page.bind(next, "Big Host・say hello");
            page.draw();
            assertEquals("say hello\nsay hello\n", LiveChatLog.text(page.room.idStr));
        }
    }

    @Test public void aCancelledFrameClippedTextOrAnUnrelatedLabelDoesNotCountAsAComment() {
        try (Page page = new Page()) {
            String room = page.room.idStr;
            assertTrue(LiveChatLog.start(room));
            ChatMessage line = new ChatMessage(ROOM, 1, host(), "full message");
            LiveMentions.onMessage(line);
            page.bind(line, line.content);
            page.chat.getViewTreeObserver().dispatchOnPreDraw();
            assertEquals("", LiveChatLog.text(room));
            page.row.setTranslationY(-20);
            page.draw();
            assertEquals("", LiveChatLog.text(room));
            page.row.setTranslationY(0);
            page.row.setAlpha(0);
            page.draw();
            assertEquals("", LiveChatLog.text(room));
            page.row.setAlpha(1);
            page.show(new ChatMessage(ROOM + 1, 1, host(), line.content));
            page.show(new ChatMessage(ROOM, 7, host(), line.content));
            TextView label = new TextView(page.activity);
            label.setText(line.content);
            page.row.addView(label, 240, 60);
            page.bind(line, "translated");
            page.draw();
            assertEquals("", LiveChatLog.text(room));
            page.row.removeView(label);
            page.show(line);
            assertEquals("full message\n", LiveChatLog.text(room));
        }
    }

    @Test public void explicitClipsHideACommentEvenWhenItsLayoutStillFits() {
        try (Page page = new Page()) {
            String room = page.room.idStr;
            assertTrue(LiveChatLog.start(room));
            ChatMessage line = new ChatMessage(ROOM, 1, host(), "private");
            LiveMentions.onMessage(line);
            page.bind(line, line.content);
            for (View clipped : new View[]{page.line, page.row, page.chat}) {
                clipped.setClipBounds(new android.graphics.Rect(0, 0, 1, 1));
                page.draw();
                assertEquals("", LiveChatLog.text(room));
                clipped.setClipBounds(null);
            }
            page.draw();
            assertEquals("private\n", LiveChatLog.text(room));
        }
    }

    @Test public void aPartialRowWithAnInsetLabelIsNotACompleteComment() {
        try (Page page = new Page()) {
            String room = page.room.idStr;
            assertTrue(LiveChatLog.start(room));
            ChatMessage line = new ChatMessage(ROOM, 1, host(), "partial");
            LiveMentions.onMessage(line);
            page.row.getLayoutParams().height = 90;
            ((FrameLayout.LayoutParams) page.line.getLayoutParams()).topMargin = 30;
            page.bind(line, line.content);
            page.row.setTranslationY(-20);
            page.draw();
            assertEquals("", LiveChatLog.text(room));
            page.row.setTranslationY(0);
            page.draw();
            assertEquals("partial\n", LiveChatLog.text(room));
        }
    }

    @Test public void theNewMessageIdCannotMatchTheTailOfAStaleLabel() {
        try (Page page = new Page()) {
            String room = page.room.idStr;
            assertTrue(LiveChatLog.start(room));
            ChatMessage line = new ChatMessage(ROOM, 1, host(), "cat");
            LiveMentions.onMessage(line);
            page.bind(line, "Big Host: bobcat");
            page.draw();
            assertEquals("", LiveChatLog.text(room));
            page.bind(line, "Big Host: another cat");
            page.draw();
            assertEquals("", LiveChatLog.text(room));
            page.bind(line, "Big Host: cat");
            page.draw();
            assertEquals("cat\n", LiveChatLog.text(room));
        }
    }

    @Test public void onlyTheSendersOwnLabelCanPrecedeTheCompleteBody() {
        try (Page page = new Page()) {
            String room = page.room.idStr;
            assertTrue(LiveChatLog.start(room));
            ChatMessage line = new ChatMessage(ROOM, 1, host(), "cat");
            LiveMentions.onMessage(line);
            for (String label : new String[]{"Big Host: bob: cat", "Big Host: bob・cat", "Other: cat"}) {
                page.bind(line, label);
                page.draw();
                assertEquals("", LiveChatLog.text(room));
            }
            page.bind(line, "Big Host: cat");
            page.draw();
            assertEquals("cat\n", LiveChatLog.text(room));
        }
    }

    @Test public void nativeSpacingAfterTheSenderStillRequiresAnUnambiguousLabel() {
        try (Page page = new Page()) {
            String room = page.room.idStr;
            assertTrue(LiveChatLog.start(room));
            ChatMessage ambiguous = new ChatMessage(ROOM, 1, new User(42L, "Big Host: bob"), "cat");
            LiveMentions.onMessage(ambiguous);
            page.bind(ambiguous, "Big Host: bob: cat");
            page.draw();
            assertEquals("", LiveChatLog.text(room));
            ChatMessage line = new ChatMessage(ROOM, 2, host(), "cat");
            LiveMentions.onMessage(line);
            page.bind(line, "Big Host:\u2003cat");
            page.draw();
            assertEquals("cat\n", LiveChatLog.text(room));
        }
    }

    @Test public void aMessageMadePrivateBeforeDrawNeverReachesTheLog() {
        try (Page page = new Page()) {
            assertTrue(LiveChatLog.start(page.room.idStr));
            ChatMessage line = new ChatMessage(ROOM, 1, host(), "private");
            LiveMentions.onMessage(line);
            line.visibleToSender = true;
            page.show(line);
            assertEquals("", LiveChatLog.text(page.room.idStr));
        }
    }

    @Test public void onlyDisplayedPublicLinesInTheChosenRoomReachTheAnonymousChatFile() {
        String room = String.valueOf(ROOM);
        try (Page page = new Page()) {
            ChatMessage before = new ChatMessage(ROOM, 1, host(), "before");
            LiveMentions.onMessage(before);
            assertNull(LiveChatLog.text(room));
            assertTrue(LiveChatLog.start(room));
            page.show(before);
            ChatMessage elsewhere = new ChatMessage(ROOM + 1, 2, host(), "elsewhere");
            LiveMentions.onMessage(elsewhere);
            page.show(elsewhere);
            LiveMentions.onMessage(new ChatMessage(ROOM, 3, host(), "off screen"));
            ChatMessage filtered = new ChatMessage(ROOM, 4, host(), "hidden");
            filtered.communityflaggedStatus = 1;
            LiveMentions.onMessage(filtered);
            page.show(filtered);
            ChatMessage own = new ChatMessage(ROOM, 5, host(), "private");
            own.visibleToSender = true;
            LiveMentions.onMessage(own);
            page.show(own);
            ChatMessage publicLine = new ChatMessage(ROOM, 6, host(), "hello");
            LiveMentions.onMessage(publicLine);
            page.show(publicLine);
            LiveMentions.onMessage(publicLine);
            page.show(publicLine);
            assertEquals("hello\n", LiveChatLog.text(room));
        }
        assertTrue(alerts.isEmpty());
    }

    @Test @Config(sdk = 28)
    public void chatExportWritesOnlyVisibleTextAndRejectsAnOldOwner() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        String room = String.valueOf(ROOM);
        String owner = SignedInUser.id();
        assertTrue(LiveChatLog.start(room));
        try (Page page = new Page()) {
            ChatMessage line = new ChatMessage(ROOM, 9, host(), "Hola 😃");
            LiveMentions.onMessage(line);
            page.bind(line, "Big Host: Hola 😃");
            page.draw();
        }
        String lines = LiveChatLog.text(room);
        java.io.File saved = new java.io.File(GateReportExport.writeLiveChat(context, lines, owner));
        try {
            assertEquals("Hola 😃\n", new String(java.nio.file.Files.readAllBytes(saved.toPath()), StandardCharsets.UTF_8));
            SignedInUser.idForTests = "87";
            try {
                GateReportExport.writeLiveChat(context, lines, owner);
                org.junit.Assert.fail("wrong account");
            } catch (java.io.IOException expected) {
                assertTrue(saved.isFile());
            }
        } finally {
            assertTrue(saved.delete());
        }
    }

    @Test public void leavingTheRoomPausingOrSwitchingAccountsDiscardsTheChatAndRequiresANewStart() {
        String room = String.valueOf(ROOM);
        SignedInUser.idForTests = "";
        assertFalse(LiveChatLog.start(room));
        SignedInUser.idForTests = "42";
        assertTrue(LiveChatLog.start(room));
        try (Page page = new Page()) {
            ChatMessage line = new ChatMessage(ROOM, 1, host(), "hello");
            LiveMentions.onMessage(line);
            page.show(line);
            assertEquals("hello\n", LiveChatLog.text(room));
        }
        assertNull(LiveChatLog.text("17"));
        assertNull(LiveChatLog.text(room));
        assertTrue(LiveChatLog.start(room));
        PausedProcess.set(true);
        assertNull(LiveChatLog.text(room));
        assertFalse(LiveChatLog.start(room));
        PausedProcess.set(false);
        assertTrue(LiveChatLog.start(room));
        SignedInUser.idForTests = "43";
        assertNull(LiveChatLog.text(room));
        SignedInUser.idForTests = "42";
        assertNull(LiveChatLog.text(room));
    }

    @Test public void theSwitchStartsOffAndNothingIsRead() {
        assertFalse(Settings.LIVE_NAME_ALERTS.defaultValue);
        LiveMentions.onMessage(new ChatMessage(ROOM, 1, host(), "hi jessica moreno"));
        assertTrue(alerts.isEmpty());
    }

    @Test public void aChatLineThatMentionsYouAlertsWithWhoSentIt() {
        Settings.LIVE_NAME_ALERTS.save(true);
        ChatMessage mention = new ChatMessage(ROOM, 1, host(), "come up here");
        mention.mentionUserList.add(ME);
        LiveMentions.onMessage(mention);
        assertEquals(1, alerts.size());
        assertEquals(String.valueOf(ROOM), alerts.get(0).room);
        assertEquals("Big Host: come up here", alerts.get(0).line());
        assertFalse(alerts.get(0).spoken);
    }

    @Test public void yourHandleOrNameTypedInTheChatAlerts() {
        Settings.LIVE_NAME_ALERTS.save(true);
        LiveMentions.onMessage(new ChatMessage(ROOM, 1, host(), "where is @Jess_Plays22 today"));
        LiveMentions.onMessage(new ChatMessage(ROOM + 1, 2, host(), "JESSICA MORENO!!"));
        assertEquals(2, alerts.size());
    }

    @Test public void yourOwnLinesAndOtherPeoplesNamesDoNot() {
        Settings.LIVE_NAME_ALERTS.save(true);
        LiveMentions.onMessage(new ChatMessage(ROOM, 1, new User(ME, "Jessica Moreno"), "jessica moreno here"));
        LiveMentions.onMessage(new ChatMessage(ROOM, 2, host(), "jessica is someone else"));
        LiveMentions.onMessage(new ChatMessage(ROOM, 3, host(), "jess_plays220 is not you"));
        ChatMessage other = new ChatMessage(ROOM, 4, host(), "hey you");
        other.mentionUserList.add(ME + 1);
        LiveMentions.onMessage(other);
        assertTrue(alerts.isEmpty());
    }

    @Test public void aCaptionThatSaysYourNameAlertsOncePerLine() {
        Settings.LIVE_NAME_ALERTS.save(true);
        Settings.LIVE_NAME_ALERT_NAMES.save("Jess, Jessie");
        // TikTok sends a caption line again as it grows, under one sentence id.
        LiveMentions.onMessage(new CaptionMessage(ROOM, 9, "Big Host", "shout out to"));
        LiveMentions.onMessage(new CaptionMessage(ROOM, 9, "Big Host", "shout out to Jess"));
        LiveMentions.onMessage(new CaptionMessage(ROOM, 9, "Big Host", "shout out to Jess for the gift"));
        assertEquals(1, alerts.size());
        assertTrue(alerts.get(0).spoken);
        assertEquals("Big Host: shout out to Jess", alerts.get(0).line());
    }

    @Test public void aRoomGoesQuietForAWhileAfterAnAlert() {
        Settings.LIVE_NAME_ALERTS.save(true);
        LiveMentions.onMessage(new CaptionMessage(ROOM, 1, "Big Host", "thank you jessica moreno"));
        LiveMentions.onMessage(new CaptionMessage(ROOM, 2, "Big Host", "jessica moreno again"));
        LiveMentions.onMessage(new CaptionMessage(ROOM + 1, 3, "Other Host", "hi jessica moreno"));
        assertEquals("one per room", 2, alerts.size());
        LiveMentions.nowForTests += LiveMentions.QUIET_MS;
        LiveMentions.onMessage(new CaptionMessage(ROOM, 4, "Big Host", "jessica moreno one more time"));
        assertEquals(3, alerts.size());
    }

    @Test public void pausedOrNotInstalledReadsNothing() {
        Settings.LIVE_NAME_ALERTS.save(true);
        PausedProcess.set(true);
        LiveMentions.onMessage(new ChatMessage(ROOM, 1, host(), "jessica moreno"));
        PausedProcess.set(false);
        SettingsStatus.liveControlsEnabled = false;
        LiveMentions.onMessage(new ChatMessage(ROOM, 2, host(), "jessica moreno"));
        assertTrue(alerts.isEmpty());
    }

    @Test public void otherMessagesAndOddShapesAreLeftAlone() {
        Settings.LIVE_NAME_ALERTS.save(true);
        LiveMentions.onMessage(new Object());
        LiveMentions.onMessage(null);
        ChatMessage empty = new ChatMessage(ROOM, 1, null, null);
        empty.mentionUserList = null;
        LiveMentions.onMessage(empty);
        CaptionMessage blank = new CaptionMessage(ROOM, 2, null);
        blank.content = null;
        LiveMentions.onMessage(blank);
        assertTrue(alerts.isEmpty());
    }

    @Test public void namesMatchWholeWordsWithoutCaseOrAccents() {
        List<String> names = LiveMentions.namesFrom("ann", null, "José, Zoë");
        assertEquals("ann", LiveMentions.matchingName("Ann, come say hi", names));
        assertNull(LiveMentions.matchingName("our annual stream", names));
        assertEquals("jose", LiveMentions.matchingName("JOSE is here", names));
        assertEquals("zoe", LiveMentions.matchingName("thanks zoe!", names));
        assertNull(LiveMentions.matchingName("", names));
    }

    @Test public void scriptsWithoutSpacesMatchInsideTheLine() {
        List<String> names = LiveMentions.namesFrom(null, "小明", "さくら");
        assertEquals("小明", LiveMentions.matchingName("谢谢小明的礼物", names));
        assertEquals("さくら", LiveMentions.matchingName("さくらさん、ありがとう", names));
    }

    /** Android 6 has no Character.UnicodeScript, so the same names go through the block check. */
    @Config(sdk = 23)
    @Test public void scriptsWithoutSpacesMatchInsideTheLineOnAndroidSix() {
        List<String> names = LiveMentions.namesFrom(null, "小明", "さくら, サクラ, สมชาย, jessie");
        assertEquals("小明", LiveMentions.matchingName("谢谢小明的礼物", names));
        assertEquals("さくら", LiveMentions.matchingName("さくらさん、ありがとう", names));
        assertEquals("サクラ", LiveMentions.matchingName("サクラさん", names));
        assertEquals("สมชาย", LiveMentions.matchingName("ขอบคุณสมชายครับ", names));
        assertEquals("jessie", LiveMentions.matchingName("hi Jessie!", names));
        assertNull(LiveMentions.matchingName("hi jessiebear", names));
    }

    @Test public void shortOwnNamesAreSkippedButNamesYouAddAreKept() {
        List<String> names = LiveMentions.namesFrom("al", "Al", "Bo");
        assertEquals(List.of("bo"), names);
    }

    @Test public void theNamesFromSettingsApplyWithoutARestart() {
        Settings.LIVE_NAME_ALERTS.save(true);
        LiveMentions.onMessage(new CaptionMessage(ROOM, 1, "Big Host", "hello moon"));
        Settings.LIVE_NAME_ALERT_NAMES.save("Moon");
        LiveMentions.onMessage(new CaptionMessage(ROOM, 2, "Big Host", "hello moon"));
        assertEquals(1, alerts.size());
    }

    @Test public void withNotificationsOnItPostsASilentHeadsUp() {
        Context context = RuntimeEnvironment.getApplication();
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        ShadowNotificationManager shadow = Shadows.shadowOf(manager);
        shadow.setNotificationsEnabled(true);
        assertTrue(LiveMentions.notificationsOn(context));

        LiveMentions.notify(context, new LiveMentions.Alert("1", "Big Host", "shout out to Jess", true));

        List<Notification> posted = shadow.getAllNotifications();
        assertEquals(1, posted.size());
        assertEquals("Your name came up in a LIVE",
                String.valueOf(posted.get(0).extras.getCharSequence(Notification.EXTRA_TITLE)));
        assertEquals("Big Host: shout out to Jess",
                String.valueOf(posted.get(0).extras.getCharSequence(Notification.EXTRA_TEXT)));
        NotificationChannel channel = manager.getNotificationChannel(LiveMentions.CHANNEL);
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.getImportance());
        assertNull("no sound over the LIVE", channel.getSound());
        assertTrue(channel.shouldVibrate());

        shadow.setNotificationsEnabled(false);
        assertFalse("off means the banner", LiveMentions.notificationsOn(context));
    }

    @Test public void aLongLineIsCut() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 60; i++) text.append("word ");
        String cut = LiveMentions.snippet(text.toString());
        assertTrue(cut.length() <= 161);
        assertTrue(cut.endsWith("…"));
    }
}
