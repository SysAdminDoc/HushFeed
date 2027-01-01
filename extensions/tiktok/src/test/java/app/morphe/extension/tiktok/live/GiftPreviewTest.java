package app.morphe.extension.tiktok.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowSystemClock;
import org.robolectric.shadows.ShadowToast;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Preview gifts (#868): a gift plays on this phone and never reaches TikTok's send. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class GiftPreviewTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private final List<Message> shown = new ArrayList<>();
    private boolean inRoom = true;

    @Before public void on() {
        GiftPreview.resetForTests();
        ShadowToast.reset();
        GiftPreview.resultForTests = Result.class;
        GiftPreview.roomForTests = new GiftPreview.Room() {
            @Override public Object message(Object request, Object result) {
                return inRoom ? new Message((Result) result, ((Request) request).streaks) : null;
            }

            @Override public boolean show(Object sender, Object message) {
                return shown.add((Message) message);
            }
        };
        Settings.PREVIEW_GIFTS.save(true);
    }

    @After public void off() {
        Settings.PREVIEW_GIFTS.save(false);
        GiftPreview.resetForTests();
    }

    @Test public void offLeavesTheGiftToTikTok() {
        Settings.PREVIEW_GIFTS.save(false);
        assertFalse(GiftPreview.instead(this, new Request(5655, 1, true)));
        assertTrue(shown.isEmpty());
    }

    @Test public void aGiftIsShownHereAndNotSent() {
        assertTrue(GiftPreview.instead(this, new Request(5655, 3, true)));
        Result gift = shown.get(0).result;
        assertEquals(5655L, gift.mGiftId);
        assertEquals(3, gift.comboCount);
        assertEquals(3, gift.repeatCount);
        assertEquals(3, gift.groupCount);
        assertEquals("Preview only. Nothing was sent.", toast());
    }

    @Test public void tappingTheSameGiftAgainCountsOn() {
        for (int tap = 0; tap < 3; tap++) GiftPreview.instead(this, new Request(5655, 1, true));
        assertEquals(1, shown.get(0).result.comboCount);
        assertEquals(3, shown.get(2).result.comboCount);
        assertEquals(1, shown.get(2).result.groupCount);
        assertEquals(shown.get(0).result.groupId, shown.get(2).result.groupId);
        // TikTok skips a message whose id it has shown.
        assertNotEquals(shown.get(1).result.msgId, shown.get(2).result.msgId);
        ShadowLooper.idleMainLooper();
        assertEquals("one note for the three taps", 1, ShadowToast.shownToastCount());

        ShadowSystemClock.advanceBy(Duration.ofMillis(GiftPreview.STREAK_MILLIS));
        GiftPreview.instead(this, new Request(5655, 1, true));
        assertEquals("a tap after the wait starts over", 1, shown.get(3).result.comboCount);
    }

    @Test public void anotherGiftAndABigOneStartTheirOwnCount() {
        GiftPreview.instead(this, new Request(5655, 1, true));
        GiftPreview.instead(this, new Request(6090, 1, false));
        GiftPreview.instead(this, new Request(6090, 1, false));
        for (Message message : shown) assertEquals(1, message.result.comboCount);
    }

    /** Whatever goes wrong, the gift isn't sent, and the note says so. */
    @Test public void aGiftThatCantBeShownIsntSentEither() {
        inRoom = false;
        assertTrue(GiftPreview.instead(this, new Request(5655, 1, true)));
        assertEquals("This gift can't be previewed. Nothing was sent.", toast());
        assertTrue(GiftPreview.instead(this, new Object()));
        GiftPreview.resultForTests = null;
        inRoom = true;
        assertTrue(GiftPreview.instead(this, new Request(5655, 1, true)));
        assertTrue(shown.isEmpty());
    }

    private static String toast() {
        ShadowLooper.idleMainLooper();
        return ShadowToast.getTextOfLatestToast();
    }

    public static final class Request {
        private final long gift;
        private final int count;
        final boolean streaks;

        Request(long gift, int count, boolean streaks) {
            this.gift = gift;
            this.count = count;
            this.streaks = streaks;
        }

        public long getGiftId() {
            return gift;
        }

        public int getCount() {
            return count;
        }
    }

    /** TikTok's SendGiftResult, by the names it kept. */
    public static final class Result {
        public long msgId;
        public long mGiftId;
        public long groupId;
        public int repeatCount;
        public int comboCount;
        public int groupCount;
    }

    public static final class Gift {
        public boolean combo;
    }

    public static final class Message {
        public final Gift mGift = new Gift();
        final Result result;

        Message(Result result, boolean streaks) {
            this.result = result;
            mGift.combo = streaks;
        }
    }
}
