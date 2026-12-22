package app.morphe.extension.tiktok.profile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

/**
 * Hide Add bio (#466): off by default, hides the shown prompt only with its switch, keeps it
 * hidden when TikTok's profile framework shows it again, honours Pause. The Add college pill
 * (#647) goes with the same switch.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ProfileAddBioTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private FrameLayout header;

    @Before public void setUp() {
        Settings.HIDE_ADD_BIO.resetToDefault();
        HookStatus.clear();
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        header = new FrameLayout(activity);
        activity.setContentView(header);
    }

    @After public void restore() {
        PausedProcess.set(false);
        HookStatus.clear();
        Settings.HIDE_ADD_BIO.resetToDefault();
    }

    private View prompt() {
        View prompt = new View(header.getContext());
        header.addView(prompt);
        return prompt;
    }

    private void layOut() {
        header.requestLayout();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void thePromptStaysUntilTheSwitchIsOn() {
        assertFalse(Settings.HIDE_ADD_BIO.defaultValue);
        assertEquals("hide_add_bio", Settings.HIDE_ADD_BIO.key);
        View prompt = prompt();
        ProfileAddBio.shown(prompt);
        layOut();
        assertEquals(View.VISIBLE, prompt.getVisibility());
    }

    @Test public void withTheSwitchOnTheShownPromptGoesStraightBack() {
        Settings.HIDE_ADD_BIO.save(true);
        View prompt = prompt();
        ProfileAddBio.shown(prompt);
        assertEquals(View.GONE, prompt.getVisibility());
        ProfileAddBio.shown(null);
        String hidden = String.join(" ", HookStatus.report());
        assertTrue(hidden, hidden.contains("profile add bio: 1 found"));
        // Switched off, the bind reports the prompt left, a second line of its own.
        Settings.HIDE_ADD_BIO.save(false);
        ProfileAddBio.shown(prompt());
        String both = String.join(" ", HookStatus.report());
        assertTrue(both, both.contains("profile add bio: 2 found"));
    }

    /** Clearing the bio in Edit profile and coming back: the framework shows the view again after the bind. */
    @Test public void aPromptTikTokShowsAgainIsGoneByTheNextLayout() {
        Settings.HIDE_ADD_BIO.save(true);
        View prompt = prompt();
        ProfileAddBio.shown(prompt);
        prompt.setVisibility(View.VISIBLE);
        layOut();
        assertEquals(View.GONE, prompt.getVisibility());
        // A second bind of the same view doesn't stack another keeper, and still ends gone.
        prompt.setVisibility(View.VISIBLE);
        ProfileAddBio.shown(prompt);
        prompt.setVisibility(View.VISIBLE);
        layOut();
        assertEquals(View.GONE, prompt.getVisibility());
    }

    @Test public void turnedOnLaterTheNextLayoutHidesIt() {
        View prompt = prompt();
        ProfileAddBio.shown(prompt);
        layOut();
        assertEquals(View.VISIBLE, prompt.getVisibility());
        Settings.HIDE_ADD_BIO.save(true);
        layOut();
        assertEquals(View.GONE, prompt.getVisibility());
    }

    @Test public void turnedOffTikTokCanShowItAgain() {
        Settings.HIDE_ADD_BIO.save(true);
        View prompt = prompt();
        ProfileAddBio.shown(prompt);
        Settings.HIDE_ADD_BIO.save(false);
        prompt.setVisibility(View.VISIBLE);
        layOut();
        assertEquals(View.VISIBLE, prompt.getVisibility());
    }

    /** #647: the "+ Add college" pill under your bio rides the same switch. */
    @Test public void theAddCollegePillGoesWithTheSameSwitch() {
        View pill = prompt();
        ProfileAddBio.schoolBuilt(pill);
        layOut();
        assertEquals(View.VISIBLE, pill.getVisibility());
        Settings.HIDE_ADD_BIO.save(true);
        layOut();
        assertEquals(View.GONE, pill.getVisibility());
        String report = String.join(" ", HookStatus.report());
        assertTrue(report, report.contains("profile add school: 1 found"));
    }

    /** The component builds its pill before the header holds it, and shows it once it's in. */
    @Test public void aPillBuiltBeforeItsHeaderIsKeptGoneOnceItIsAdded() {
        Settings.HIDE_ADD_BIO.save(true);
        View pill = new View(header.getContext());
        ProfileAddBio.schoolBuilt(pill);
        assertEquals(View.GONE, pill.getVisibility());
        header.addView(pill);
        pill.setVisibility(View.VISIBLE);
        layOut();
        assertEquals(View.GONE, pill.getVisibility());
        Settings.HIDE_ADD_BIO.save(false);
        pill.setVisibility(View.VISIBLE);
        layOut();
        assertEquals(View.VISIBLE, pill.getVisibility());
    }

    /** With no context the component builds nothing, and that null is neither touched nor counted. */
    @Test public void noPillIsLeftAlone() {
        Settings.HIDE_ADD_BIO.save(true);
        ProfileAddBio.schoolBuilt(null);
        String report = String.join(" ", HookStatus.report());
        assertFalse(report, report.contains("profile add school"));
    }

    /** #767: the grid gets TikTok's post idea, or none with the switch on. */
    @Test public void thePostIdeaOverYourPostsGoesWithTheSameSwitch() {
        Object idea = new Object();
        assertSame(idea, ProfileAddBio.postIdea(idea));
        Settings.HIDE_ADD_BIO.save(true);
        assertNull(ProfileAddBio.postIdea(idea));
        assertNull(ProfileAddBio.postIdea(null));
        String report = String.join(" ", HookStatus.report());
        assertTrue(report, report.contains("profile post idea: 2 found"));
        PausedProcess.set(true);
        assertSame(idea, ProfileAddBio.postIdea(idea));
    }

    @Test public void pausedThePromptIsTikToks() {
        Settings.HIDE_ADD_BIO.save(true);
        PausedProcess.set(true);
        View prompt = prompt();
        ProfileAddBio.shown(prompt);
        prompt.setVisibility(View.VISIBLE);
        layOut();
        assertEquals(View.VISIBLE, prompt.getVisibility());
    }
}
