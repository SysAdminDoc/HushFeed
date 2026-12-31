package app.morphe.extension.tiktok.profile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.os.Looper;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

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
 * (#647) goes with the same switch, and so does the column both sit in while it's empty (#769).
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

    /**
     * TikTok's header with no bio (#769), built the way its bio component does: a column with room
     * of its own above and below, holding a row for the small pills and then the bio's parts.
     */
    private final class Header {
        final LinearLayout page = new LinearLayout(header.getContext());
        final View name = part(40);
        final LinearLayout column = new LinearLayout(header.getContext());
        final LinearLayout pills = new LinearLayout(header.getContext());
        final View tabs = part(50);

        Header() {
            page.setOrientation(LinearLayout.VERTICAL);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setPadding(0, 14, 0, 0);
            pills.setPadding(0, 4, 0, 0);
            pills.setVisibility(View.GONE);
            column.addView(pills, new LinearLayout.LayoutParams(-2, -2));
            LinearLayout.LayoutParams room = new LinearLayout.LayoutParams(-1, -2);
            room.topMargin = 6;
            room.bottomMargin = 8;
            page.addView(name);
            page.addView(column, room);
            page.addView(tabs);
            header.addView(page, new FrameLayout.LayoutParams(-1, -2));
        }

        View part(int height) {
            View part = new View(header.getContext());
            part.setLayoutParams(new LinearLayout.LayoutParams(100, height));
            return part;
        }

        View in(LinearLayout row, int height) {
            View part = part(height);
            row.addView(part);
            return part;
        }

        /** Everything between the name and the tabs. */
        int gap() {
            return tabs.getTop() - name.getBottom();
        }

        void changed(View part) {
            part.requestLayout();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
    }

    @Test public void theEmptyColumnAroundAHiddenPromptClosesUp() {
        Header profile = new Header();
        View prompt = profile.in(profile.column, 30);
        ProfileAddBio.shown(prompt);
        layOut();
        assertEquals("TikTok's own", 6 + 14 + 30 + 8, profile.gap());
        Settings.HIDE_ADD_BIO.save(true);
        layOut();
        assertEquals("the prompt and the room around it", 0, profile.gap());
        assertEquals("the header itself isn't touched", -2, profile.page.getLayoutParams().height);
        assertEquals(40 + 50, profile.page.getHeight());
        Settings.HIDE_ADD_BIO.save(false);
        layOut();
        assertEquals("the room is TikTok's again", 6 + 14 + 8, profile.gap());
        assertEquals(-2, profile.column.getLayoutParams().height);
    }

    /** The pill row is visible as soon as it has a child, hidden or not, and spacers carry a tag. */
    @Test public void bothPromptsHiddenLeaveNoRoomInTheirRowsEither() {
        Settings.HIDE_ADD_BIO.save(true);
        Header profile = new Header();
        View school = profile.in(profile.pills, 20);
        profile.pills.setVisibility(View.VISIBLE);
        profile.in(profile.column, 7).setTag("divider");
        View prompt = profile.in(profile.column, 30);
        ProfileAddBio.schoolBuilt(school);
        ProfileAddBio.shown(prompt);
        layOut();
        assertEquals(0, profile.gap());
        PausedProcess.set(true);
        layOut();
        assertEquals("paused, the rows are TikTok's", 6 + 14 + 4 + 7 + 8, profile.gap());
    }

    @Test public void aBioThatShowsUpGetsItsRoomBack() {
        Settings.HIDE_ADD_BIO.save(true);
        Header profile = new Header();
        View prompt = profile.in(profile.column, 30);
        View bio = profile.in(profile.column, 25);
        bio.setVisibility(View.GONE);
        ProfileAddBio.shown(prompt);
        layOut();
        assertEquals(0, profile.gap());
        // The bio saved in Edit profile: only TikTok's own request for a layout says so.
        bio.setVisibility(View.VISIBLE);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(6 + 14 + 25 + 8, profile.gap());
        assertEquals(View.GONE, prompt.getVisibility());
        bio.setVisibility(View.GONE);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("and gone again", 0, profile.gap());
    }

    @Test public void aColumnWithAnythingElseInItKeepsItsRoom() {
        Settings.HIDE_ADD_BIO.save(true);
        Header profile = new Header();
        View school = profile.in(profile.pills, 20);
        View other = profile.in(profile.pills, 20);
        profile.pills.setVisibility(View.VISIBLE);
        ProfileAddBio.schoolBuilt(school);
        layOut();
        assertEquals("another pill in the row", 6 + 14 + 4 + 20 + 8, profile.gap());
        other.setVisibility(View.GONE);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(0, profile.gap());
        // A row that paints something is seen without a child to show.
        profile.pills.setBackgroundColor(Color.RED);
        profile.changed(profile.pills);
        assertEquals(6 + 14 + 4 + 8, profile.gap());
    }

    /** TikTok writes the column's height and top margin itself when the profile's looks change. */
    @Test public void whatTikTokSetsOnAClosedColumnIsWhatComesBack() {
        Settings.HIDE_ADD_BIO.save(true);
        Header profile = new Header();
        View prompt = profile.in(profile.column, 30);
        ProfileAddBio.shown(prompt);
        layOut();
        assertEquals(0, profile.gap());
        ViewGroup.MarginLayoutParams room = (ViewGroup.MarginLayoutParams) profile.column.getLayoutParams();
        room.topMargin = 11;
        room.height = 60;
        profile.changed(profile.column);
        assertEquals("still nothing in it", 0, profile.gap());
        Settings.HIDE_ADD_BIO.save(false);
        layOut();
        assertEquals(11 + 60 + 8, profile.gap());
    }

    /** With the prompt taken out of the column nothing watches it, so it can't stay closed. */
    @Test public void aColumnTheHiddenPromptLeavesIsTikToksAgain() {
        Settings.HIDE_ADD_BIO.save(true);
        Header profile = new Header();
        View prompt = profile.in(profile.column, 30);
        ProfileAddBio.shown(prompt);
        layOut();
        assertEquals(0, profile.gap());
        profile.column.removeView(prompt);
        layOut();
        assertEquals(6 + 14 + 8, profile.gap());
        profile.column.addView(prompt);
        layOut();
        assertEquals("back in, and closed again", 0, profile.gap());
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

    /** #783: clearing your bio opened TikTok's pop-up by the bottom bar with the switch on. */
    @Test public void thePopUpForAMissingBioStaysClosedWithTheSameSwitch() {
        assertFalse(ProfileAddBio.keepsEditBannerClosed());
        Settings.HIDE_ADD_BIO.save(true);
        assertTrue(ProfileAddBio.keepsEditBannerClosed());
        String report = String.join(" ", HookStatus.report());
        assertTrue(report, report.contains("profile edit pop-up: 2 found"));
        PausedProcess.set(true);
        assertFalse(ProfileAddBio.keepsEditBannerClosed());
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
