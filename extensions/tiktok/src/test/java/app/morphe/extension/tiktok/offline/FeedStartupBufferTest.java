/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.offline;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.net.NetworkCapabilities;
import android.os.Looper;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import com.ss.mediakit.medialoader.AVMDLDataLoader;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowNetworkCapabilities;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FeedStartupBufferTest {
    @Rule public final SettingsContextRule context = new SettingsContextRule();
    private final boolean installed = SettingsStatus.feedPrefetchEnabled;

    public static final class Post {
        final int id;
        String key;
        String mediaId;
        public String getVideoId() { return mediaId; }
        Post(int id) { this.id = id; key = "media-" + id; }
        public String getAid() { return String.valueOf(id); }
        public Object getVideo() { return this; }
        public Object getPlayAddr() { return this; }
        public String getUrlKey() { return key; }
        public List<?> getRawBitRate() { return List.of(new Post(id + 100)); }
        public boolean isAd() { return id == -1; }
        public Object getPhotoModeImageInfo() { return id == -2 ? this : null; }
    }

    public static final class Panel {
        final List<Post> rows = new ArrayList<>();
        int current;
        boolean resumed = true;
        public Post getCurrentAweme() { return rows.get(current); }
        public List<Post> getAwemeList() { return rows; }
        public boolean isResumed() { return resumed; }
        public boolean isViewValid() { return true; }
    }

    private final Panel panel = new Panel();
    private final List<Integer> submitted = new ArrayList<>();
    private boolean network = true;
    private Runnable pending;

    private void start(int count, boolean hold) {
        SettingsStatus.feedPrefetchEnabled = true;
        Settings.FEED_PREFETCH_COUNT.save(count);
        panel.rows.clear();
        for (int i = 0; i < 30; i++) panel.rows.add(new Post(i));
        new FeedStartupBuffer(panel, "0", count) {
            @Override boolean owns(Object owner) { return owner == FeedStartupBufferTest.this.panel; }
            @Override boolean allowed() { return network; }
            @Override void background(Runnable read) {
                if (hold) pending = read;
                else read.run();
            }
            @Override boolean preload(int bytes, Object post) {
                assertEquals(512 * 1024, bytes);
                submitted.add(((Post)post).id);
                return true;
            }
        }.run();
    }

    private static void advance(int ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS);
    }

    @After public void reset() {
        PausedProcess.set(false);
        Settings.FEED_PREFETCH_COUNT.resetToDefault();
        SettingsStatus.feedPrefetchEnabled = installed;
        AVMDLDataLoader.reset();
    }

    @Test public void fillsOnlyMissingVideosAmongTenIncludingPartialAndAlternateGearHits() {
        start(10, false);
        for (int i = 1; i < 9; i++) AVMDLDataLoader.HELD.put("media-" + i, new byte[10]);
        AVMDLDataLoader.LENGTHS.put("media-1", 1000L);
        AVMDLDataLoader.HELD.remove("media-8");
        AVMDLDataLoader.HELD.put("media-108", new byte[20]);
        advance(8000);
        assertTrue(submitted.isEmpty());
        advance(32000);
        assertEquals(List.of(9, 10), submitted);
    }

    @Test public void twentyDistinctMediaAtMostAndNoSecondRequestForAnotherPostWithTheSameVideo() {
        start(20, false);
        panel.rows.get(2).key = "media-1";
        panel.rows.get(3).key = "media-0";
        panel.rows.add(1, new Post(-1));
        panel.rows.add(1, new Post(-2));
        panel.rows.add(5, new Post(1));
        advance(40000);
        assertEquals(20, submitted.size());
        assertEquals(Integer.valueOf(1), submitted.get(0));
        assertEquals(Integer.valueOf(4), submitted.get(1));
        assertEquals(Integer.valueOf(22), submitted.get(19));
    }

    @Test public void differentKeysForOneVideoStillUseOnlyOneSlot() {
        start(10, false);
        panel.rows.get(3).mediaId = panel.rows.get(4).mediaId = "shared-id";
        advance(30000);
        assertEquals(List.of(1, 2, 3, 5, 6, 7, 8, 9, 10, 11), submitted);
    }

    @Test public void aChangeWhileReadingTheCacheCancelsTheWholeSession() {
        for (int change = 0; change < 6; change++) {
            start(10, true);
            advance(10500);
            assertTrue(pending != null);
            switch (change) {
                case 0 -> panel.current++;
                case 1 -> panel.resumed = false;
                case 2 -> network = false;
                case 3 -> Settings.FEED_PREFETCH_COUNT.save(3);
                case 4 -> PausedProcess.set(true);
                case 5 -> panel.rows.remove(1);
            }
            pending.run();
            pending = null;
            advance(2000);
            assertTrue(submitted.isEmpty());
            assertTrue(pending == null);
            panel.current = 0;
            network = panel.resumed = true;
            PausedProcess.set(false);
        }
    }

    @Test public void requiresValidatedUnmeteredWifiAndHonorsThePlayerDataSaver() {
        NetworkCapabilities caps = ShadowNetworkCapabilities.newInstance();
        Shadows.shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_WIFI);
        Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
        assertFalse(FeedStartupBuffer.permits(caps, false, 0));
        Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        assertTrue(FeedStartupBuffer.permits(caps, false, 0));
        assertFalse(FeedStartupBuffer.permits(caps, true, 0));
        assertFalse(FeedStartupBuffer.permits(caps, false, 2));
        Shadows.shadowOf(caps).removeTransportType(NetworkCapabilities.TRANSPORT_WIFI);
        Shadows.shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR);
        assertFalse(FeedStartupBuffer.permits(caps, false, 0));
    }
}
