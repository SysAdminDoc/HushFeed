/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.camera;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Dialog;
import android.app.Fragment;
import android.content.Intent;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Looper;
import android.preference.PreferenceActivity;
import android.preference.PreferenceScreen;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.VideoView;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.ExtensionPreferenceCategory;

import java.time.Duration;
import java.util.ArrayList;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@SuppressWarnings("deprecation")
public class GalleryVideoPreviewTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private static final Uri CLIP = Uri.parse("content://media/external/video/media/13");
    private ActivityController<Activity> host;
    private Activity activity;
    // The test window's AttachInfo stays GONE after setup on both API 28 and 33.
    private static final class Surface extends FrameLayout {
        int window = View.VISIBLE;
        Surface(Activity activity) { super(activity); }
        @Override public int getWindowVisibility() { return window; }
    }

    private Surface root;
    private Recorder recorder;
    private Live live;
    private Fragment picker;
    private int request;

    static final class Recorder {
        FrameLayout view;
        View LLLLIILL;
        State LLLLLL = new State();
        FrameLayout LJJLIL() { return view; }
    }

    static final class State {
        Boolean recording = false;
        State isRecording() { return this; }
        Object LIZJ() { return recording; }
    }

    static final class Live {
        boolean ready;
        View view;
        boolean lT() { return ready; }
        View getView() { return view; }
    }

    @Before public void setUp() {
        host = Robolectric.buildActivity(Activity.class).setup();
        activity = host.get();
        root = new Surface(activity);
        recorder = new Recorder();
        live = new Live();
        recorder.view = root;
        recorder.LLLLIILL = root;
        live.view = root;
        activity.setContentView(root);
        Settings.GALLERY_VIDEO_PREVIEW.save(true);
        idle();
    }

    @After public void tearDown() {
        GalleryVideoPreview.dismiss();
        PausedProcess.set(false);
        Settings.GALLERY_VIDEO_PREVIEW.save(false);
        host.close();
    }

    public static final class Screen extends PreferenceActivity {
        @Override public void onCreate(android.os.Bundle state) {
            setTheme(android.R.style.Theme_Material_NoActionBar);
            super.onCreate(state);
        }
    }

    @Test public void onlyThePreviewPatchOffersTheSwitchAndItStartsOff() {
        assertEquals(Boolean.FALSE, Settings.GALLERY_VIDEO_PREVIEW.defaultValue);
        try (var controller = Robolectric.buildActivity(Screen.class).setup()) {
            Screen page = controller.get();
            app.morphe.extension.shared.Utils.setContext(page);
            SettingsStatus.galleryVideoPreviewEnabled = false;
            PreferenceScreen off = page.getPreferenceManager().createPreferenceScreen(page);
            new ExtensionPreferenceCategory(page, off);
            assertNull(off.findPreference("gallery_video_preview"));
            SettingsStatus.enableGalleryVideoPreview();
            PreferenceScreen on = page.getPreferenceManager().createPreferenceScreen(page);
            new ExtensionPreferenceCategory(page, on);
            assertNotNull(on.findPreference("gallery_video_preview"));
        } finally {
            SettingsStatus.galleryVideoPreviewEnabled = false;
        }
    }

    @Test public void offAndPauseLeaveBothScreensAlone() {
        live.ready = true;
        Settings.GALLERY_VIDEO_PREVIEW.save(false);
        GalleryVideoPreview.live(live, root);
        GalleryVideoPreview.recorder(recorder, root);
        assertNull(button());
        Settings.GALLERY_VIDEO_PREVIEW.save(true);
        PausedProcess.set(true);
        GalleryVideoPreview.live(live, root);
        GalleryVideoPreview.recorder(recorder, root);
        assertNull(button());
    }

    @Test public void recorderRequiresItsVisibleRootAndAnExplicitIdleAnswer() {
        recorder.LLLLLL.recording = null;
        GalleryVideoPreview.recorder(recorder, root);
        assertNull(button());
        recorder.LLLLLL.recording = true;
        assertNull(button());
        recorder.LLLLLL.recording = false;
        root.window = View.GONE;
        assertNull(button());
        root.window = View.VISIBLE;
        root.setVisibility(View.GONE);
        assertNull(button());
        root.setVisibility(View.VISIBLE);
        assertNotNull(button());
        recorder.view = new FrameLayout(activity);
        assertNull(button());
    }

    @Test public void thePreviewAndTheRecordControlsAreSeparateViewsOnTheSameScreen() {
        Surface preview = new Surface(activity);
        FrameLayout controls = new FrameLayout(activity);
        root.addView(preview);
        root.addView(controls);
        recorder.view = controls;
        recorder.LLLLIILL = preview;
        GalleryVideoPreview.recorder(recorder, preview);
        assertNotNull(button());
        controls.setVisibility(View.GONE);
        assertNull(button());
        controls.setVisibility(View.VISIBLE);
        assertNotNull(button());
        recorder.LLLLIILL = new FrameLayout(activity);
        assertNull(button());
    }

    @Test public void oneButtonAndPickerOpenAMutedLoopThatCloseStops() {
        GalleryVideoPreview.recorder(recorder, root);
        GalleryVideoPreview.recorder(recorder, root);
        Intent intent = choose();
        assertEquals(Intent.ACTION_GET_CONTENT, intent.getAction());
        assertTrue(intent.hasCategory(Intent.CATEGORY_OPENABLE));
        Dialog dialog = answer(CLIP);
        assertTrue(dialog.isShowing());
        View screen = dialog.getWindow().getDecorView();
        assertNotNull(text(screen, "Local preview"));
        VideoView video = findVideo(screen);
        assertNotNull(video);
        assertEquals(CLIP.toString(), shadowOf(video).getVideoURIString());
        assertFalse(video.isPlaying());
        MediaPlayer player = new MediaPlayer();
        try {
            shadowOf(video).getOnPreparedListener().onPrepared(player);
            assertEquals(0f, shadowOf(player).getLeftVolume(), 0f);
            assertEquals(0f, shadowOf(player).getRightVolume(), 0f);
            assertTrue(player.isLooping());
            assertTrue(video.isPlaying());
            text(screen, "Close preview").performClick();
            idle();
            assertFalse(dialog.isShowing());
            assertFalse(video.isPlaying());
            assertNotNull(button());
        } finally {
            player.release();
        }
    }

    @Test @Config(sdk = 33) public void liveWaitsForTheReturningHostAndBackClosesThePreview() {
        activity.setContentView(new FrameLayout(activity));
        GalleryVideoPreview.live(live, root);
        activity.setContentView(root);
        assertNull(button());
        live.ready = true;
        assertEquals("android.provider.action.PICK_IMAGES", choose().getAction());
        host.pause();
        live.ready = false;
        assertNull(answer(CLIP));
        live.ready = true;
        host.resume();
        idle();
        Dialog dialog = ShadowDialog.getLatestDialog();
        assertTrue(dialog.isShowing());
        dialog.onBackPressed();
        idle();
        assertFalse(dialog.isShowing());
    }

    @Test public void returningBeforeTheWindowIsVisibleKeepsThePickerResult() {
        live.ready = true;
        GalleryVideoPreview.live(live, root);
        choose();
        host.pause();
        assertNull(answer(CLIP));
        root.window = View.GONE;
        live.ready = false;
        host.resume();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
        assertNull(ShadowDialog.getLatestDialog());
        live.ready = true;
        root.window = View.VISIBLE;
        idle();
        assertNotNull(ShadowDialog.getLatestDialog());
        assertTrue(ShadowDialog.getLatestDialog().isShowing());
    }

    @Test public void stillWaitingForTheSameLiveHostAfterASlowPickerReturn() {
        live.ready = true;
        GalleryVideoPreview.live(live, root);
        choose();
        host.pause();
        assertNull(answer(CLIP));
        live.ready = false;
        host.resume();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));
        assertNull(ShadowDialog.getLatestDialog());
        live.ready = true;
        idle();
        assertNotNull(ShadowDialog.getLatestDialog());
        assertTrue(ShadowDialog.getLatestDialog().isShowing());
    }

    @Test public void theRecorderMustReportIdleAgainAfterAWaitingSelection() {
        GalleryVideoPreview.recorder(recorder, root);
        choose();
        recorder.LLLLLL.recording = null;
        assertNull(answer(CLIP));
        recorder.LLLLLL.recording = false;
        idle();
        assertNotNull(ShadowDialog.getLatestDialog());
        assertTrue(ShadowDialog.getLatestDialog().isShowing());
    }

    @Test public void aLocalPreviewStaysOutOfScreenCaptureAndReleasesAfterPreparation() {
        GalleryVideoPreview.recorder(recorder, root);
        choose();
        Dialog dialog = answer(CLIP);
        assertTrue((dialog.getWindow().getAttributes().flags
                & android.view.WindowManager.LayoutParams.FLAG_SECURE) != 0);
        VideoView video = findVideo(dialog.getWindow().getDecorView());
        MediaPlayer player = new MediaPlayer();
        try {
            recorder.LLLLLL.recording = true;
            shadowOf(video).getOnPreparedListener().onPrepared(player);
            assertFalse(video.isPlaying());
            assertTrue("the platform is still inside onPrepared", dialog.isShowing());
            idle();
            assertFalse(dialog.isShowing());
        } finally {
            player.release();
        }
    }

    @Test public void cancellationFilesAndNetworkLinksNeverReachThePlayer() {
        GalleryVideoPreview.recorder(recorder, root);
        choose();
        assertNull(answer(null));
        choose();
        assertNull(answer(Uri.parse("file:///private/clip.mp4")));
        choose();
        assertNull(answer(Uri.parse("https://example.invalid/clip.mp4")));
    }

    @Test public void aPickerCannotOutliveItsOwnerOrStartAfterCapture() {
        GalleryVideoPreview.recorder(recorder, root);
        choose();
        recorder.LLLLLL.recording = true;
        assertNull(answer(CLIP));
        recorder.LLLLLL.recording = false;
        choose();
        GalleryVideoPreview.dismiss();
        assertNull(answer(CLIP));
        choose();
        activity.setContentView(new FrameLayout(activity));
        assertNull(answer(CLIP));
        assertNull(button());
    }

    @Test public void noPreviewSurvivesGoLiveOrLeavingTheScreen() {
        live.ready = true;
        GalleryVideoPreview.live(live, root);
        choose();
        Dialog first = answer(CLIP);
        live.ready = false;
        assertNull(button());
        assertFalse(first.isShowing());
        live.ready = true;
        choose();
        Dialog second = answer(CLIP);
        host.pause();
        idle();
        assertFalse(second.isShowing());
        host.resume();
        choose();
        Dialog third = answer(CLIP);
        activity.setContentView(new FrameLayout(activity));
        idle();
        assertFalse(third.isShowing());
    }

    @Test public void handingTheSameScreenToLiveCancelsOnlyTheOldSelection() {
        GalleryVideoPreview.recorder(recorder, root);
        choose();
        live.ready = true;
        GalleryVideoPreview.live(live, root);
        assertNull(answer(CLIP));
        choose();
        GalleryVideoPreview.leave(recorder);
        Dialog active = answer(CLIP);
        assertNotNull(active);
        assertTrue(active.isShowing());
        GalleryVideoPreview.leave(live);
        assertFalse(active.isShowing());
    }

    @Test public void aLiveTabThatIsStillLoadingInvalidatesEvenAnUnansweredRecorderPicker() {
        GalleryVideoPreview.recorder(recorder, root);
        choose();
        Surface host = new Surface(activity);
        root.addView(host);
        live.view = host;
        live.ready = false;
        idle();
        GalleryVideoPreview.live(live, host);
        idle();
        host.setVisibility(View.GONE);
        assertNull(answer(CLIP));
        assertNotNull(button());
    }

    @Test public void aBriefLiveVisitBetweenChecksCancelsTheRecorderPicker() {
        GalleryVideoPreview.recorder(recorder, root);
        Surface host = new Surface(activity);
        host.setVisibility(View.GONE);
        root.addView(host);
        live.view = host;
        GalleryVideoPreview.live(live, host);
        choose();
        host.setVisibility(View.VISIBLE);
        host.layout(0, 0, root.getWidth(), root.getHeight());
        assertTrue(host.getGlobalVisibleRect(new android.graphics.Rect()));
        GalleryVideoPreview.leave(live);
        host.setVisibility(View.GONE);
        assertNull(answer(CLIP));
        assertNotNull(button());
    }

    @Test public void closingAnUnseenLiveTabLeavesTheRecorderPickerAlone() {
        GalleryVideoPreview.recorder(recorder, root);
        Surface host = new Surface(activity);
        host.setVisibility(View.GONE);
        root.addView(host);
        live.view = host;
        GalleryVideoPreview.live(live, host);
        choose();
        GalleryVideoPreview.leave(live);
        assertNotNull(answer(CLIP));
    }

    @Test public void nativeStartDismissesThePreviewImmediately() {
        GalleryVideoPreview.recorder(recorder, root);
        choose();
        Dialog dialog = answer(CLIP);
        GalleryVideoPreview.dismiss();
        assertFalse(dialog.isShowing());
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
    }

    private View button() {
        idle();
        return text(activity.getWindow().getDecorView(), "Preview video");
    }

    private static View text(View screen, String label) {
        ArrayList<View> views = new ArrayList<>();
        screen.findViewsWithText(views, label, View.FIND_VIEWS_WITH_TEXT);
        assertTrue("Duplicate " + label, views.size() <= 1);
        return views.isEmpty() || !views.get(0).isShown() ? null : views.get(0);
    }

    private Intent choose() {
        View button = button();
        assertNotNull(button);
        button.performClick();
        button.performClick();
        idle();
        var launched = shadowOf(activity).getNextStartedActivityForResult();
        assertNotNull(launched);
        assertEquals("video/*", launched.intent.getType());
        assertNull(shadowOf(activity).getNextStartedActivityForResult());
        picker = activity.getFragmentManager().findFragmentByTag("hushfeed_video_preview");
        assertNotNull(picker);
        request = launched.requestCode;
        return launched.intent;
    }

    private Dialog answer(Uri uri) {
        picker.onActivityResult(request, uri == null ? Activity.RESULT_CANCELED : Activity.RESULT_OK,
                uri == null ? null : new Intent().setData(uri));
        idle();
        return ShadowDialog.getLatestDialog();
    }

    private static VideoView findVideo(View view) {
        if (view instanceof VideoView) return (VideoView) view;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                VideoView video = findVideo(group.getChildAt(i));
                if (video != null) return video;
            }
        }
        return null;
    }
}
