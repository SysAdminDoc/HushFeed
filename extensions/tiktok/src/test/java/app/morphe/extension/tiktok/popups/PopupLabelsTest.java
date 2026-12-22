package app.morphe.extension.tiktok.popups;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class PopupLabelsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** TikTok's popup task: a public getter for the label the layer logs and filters on. */
    public static class Task {
        private final String label;

        public Task(String label) {
            this.label = label;
        }

        public final String getElementLabel() {
            return label;
        }
    }

    /** A subclass, the way the real popups extend the task base. */
    public static final class Sub extends Task {
        public Sub(String label) {
            super(label);
        }
    }

    @Before @After public void reset() {
        PausedProcess.set(false);
        Settings.HIDE_EVERY_POPUP.resetToDefault();
        Settings.POPUP_LABEL_PICKS.save("");
        Settings.POPUP_LABEL_CATALOG.save("");
        PopupLabels.forgetSeen();
    }

    private static List<String> catalog() {
        return PopupLabelCatalog.labels();
    }

    @Test public void recordsEachLabelOnceInTheOrderSeenAndBlocksNothingByDefault() {
        assertFalse(PopupLabels.filter(new Sub("Follow friends"), false));
        assertFalse(PopupLabels.filter(new Sub("Upsell sheet"), false));
        assertFalse(PopupLabels.filter(new Sub("Follow friends"), false));

        assertEquals(Arrays.asList("Follow friends", "Upsell sheet"), catalog());
    }

    @Test public void aTickedLabelIsDroppedAtItsNextTriggerAndOthersAreNot() {
        PopupLabels.filter(new Sub("Follow friends"), false);
        Settings.POPUP_LABEL_PICKS.save("follow friends");

        assertTrue("ticked, matched without regard to case", PopupLabels.filter(new Sub("Follow Friends"), false));
        assertFalse(PopupLabels.filter(new Sub("Upsell sheet"), false));
        assertTrue("TikTok's own drop stays a drop", PopupLabels.filter(new Sub("Upsell sheet"), true));
    }

    /**
     * Hide every pop-up (#647) drops each labeled popup, one never seen or ticked included, and
     * still lists it. A prompt the account has to answer, one with no label and every popup
     * while Hushfeed is paused still show.
     */
    @Test public void hideEveryPopupDropsTheUnseenOnesTooButNeverASafetyPrompt() {
        assertFalse(Settings.HIDE_EVERY_POPUP.get());
        Settings.HIDE_EVERY_POPUP.save(true);

        assertTrue("a label never seen before", PopupLabels.filter(new Sub("Invite friends sheet"), false));
        assertTrue(PopupLabels.filter(new Sub("coin_task_upsell"), false));
        assertEquals("each one is still listed", Arrays.asList("Invite friends sheet", "coin_task_upsell"), catalog());
        for (String label : Arrays.asList("CAPTCHA challenge", "Verify your email", "age_gate",
                "privacy_consent", "Account suspended", "tiktok_adfree_pick_your_plan")) {
            assertFalse(label + " is dropped", PopupLabels.filter(new Sub(label), false));
        }
        assertFalse("a popup with no label", PopupLabels.filter(new Sub(""), false));

        PausedProcess.set(true);
        assertFalse("paused", PopupLabels.filter(new Sub("Invite friends sheet"), false));
        PausedProcess.set(false);
        Settings.HIDE_EVERY_POPUP.save(false);
        assertFalse("off again", PopupLabels.filter(new Sub("Invite friends sheet"), false));
    }

    @Test public void promptsTheAccountMustAnswerAreNeverRecordedOrBlockedEvenWhenTyped() {
        List<String> safety = Arrays.asList(
                "CAPTCHA challenge", "ReCaptchaPopup", "phone_verification", "Verify your email",
                "login_required", "SignInSheet", "age_gate", "AgeGate", "ban appeal", "Appeal",
                "privacy_consent", "GDPR consent", "terms of service", "Account suspended");
        Settings.POPUP_LABEL_PICKS.save(String.join(", ", safety));
        for (String label : safety) {
            assertTrue(label + " is a safety label", PopupLabels.isSafety(label));
            assertFalse(label + " is not blocked", PopupLabels.filter(new Sub(label), false));
        }
        assertEquals("none of them is listed", new ArrayList<String>(), catalog());
    }

    @Test public void ordinaryWordsThatContainAShortSafetyWordAreStillOrdinary() {
        for (String label : Arrays.asList("Banner promo", "Message friends", "Pinterest tip", "Image tips", "Manage storage")) {
            assertFalse(label, PopupLabels.isSafety(label));
        }
        assertTrue(PopupLabels.isSafety("com.ss.android.ugc.aweme.compliance.PopupTask"));
        assertFalse(PopupLabels.isSafety("com.ss.android.ugc.aweme.recommend.RecUserPopup"));
    }

    /**
     * TikTok's ad-free plan in the UK: the "ads or pay" choice and the plan's notices. The first
     * four are the labels 48.3.3 hands the popup layer. The rest are the same prompts without the
     * privacy_and_compliance_ prefix, and the names its classes and events go by.
     */
    @Test public void theAdFreePlanChoiceAndItsNoticesAreNeverRecordedOrBlockedEvenWhenTyped() {
        List<String> prompts = Arrays.asList(
                "privacy_and_compliance_tiktok_adfree_pick_your_plan",
                "privacy_and_compliance_tiktok_adfree_welcome",
                "privacy_and_compliance_tiktok_adfree_on_hold",
                "privacy_and_compliance_tiktok_adfree_standard_scheduled",
                "tiktok_adfree_pick_your_plan", "tiktok_adfree_welcome", "ad_free_subscription_uk",
                "AdFreeSubscriptionEndPrompt", "ads free plan", "ttadfree_reminder");
        Settings.POPUP_LABEL_PICKS.save(String.join(", ", prompts));
        for (String label : prompts) {
            assertTrue(label + " is a safety label", PopupLabels.isSafety(label));
            assertFalse(label + " is not blocked", PopupLabels.filter(new Sub(label), false));
        }
        assertEquals("none of them is listed", new ArrayList<String>(), catalog());
    }

    /**
     * The plan's classes sit in an adfreeuk package. On 48.3.3 that package is under compliance,
     * which is exempt already, so the second owner is the same class with compliance taken out.
     */
    @Test public void theAdFreePlansOwnClassesAreExemptWhateverTheLabel() {
        Settings.POPUP_LABEL_PICKS.save("some label");
        assertTrue("a ticked label drops for an ordinary class",
                PopupLabels.shouldDrop("Some label", "com.ss.android.ugc.aweme.recommend.Task"));
        assertFalse(PopupLabels.shouldDrop("Some label", "com.bytedance.ies.ugc.aweme.commercialize.compliance"
                + ".subscription.adfreeuk.ui.prompttrigger.PickYourPlanPromptTriggerComponent"));
        assertFalse(PopupLabels.shouldDrop("Some label",
                "com.bytedance.ies.ugc.aweme.commercialize.subscription.adfreeuk.ui.PickYourPlanPromptTrigger"));
    }

    @Test public void wordsThatOnlySpellAdFreeWhenJoinedAreStillOrdinary() {
        for (String label : Arrays.asList("thread_free_check", "download_free_tip", "Upload free trial",
                "bread free recipes", "ad_break_tip", "free_ad_credit")) {
            assertFalse(label, PopupLabels.isSafety(label));
        }
    }

    /** #449: the cold-start "Follow your friends" prompt and its contact and Facebook steps can be ticked off. */
    @Test public void theFollowYourFriendsPromptIsListedAndDroppedOnceTicked() {
        List<String> prompts = Arrays.asList("follow_your_friends_dialog", "424_contact", "424_fb", "424_email", "424_mlbb");
        for (String label : prompts) {
            assertFalse(label + " is no safety label", PopupLabels.isSafety(label));
            assertFalse(label + " shows until ticked", PopupLabels.filter(new Sub(label), false));
        }
        assertEquals(prompts, catalog());

        Settings.POPUP_LABEL_PICKS.save("follow_your_friends_dialog");
        assertTrue(PopupLabels.filter(new Sub("follow_your_friends_dialog"), false));
        assertFalse("an unticked step still shows", PopupLabels.filter(new Sub("424_contact"), false));
    }

    @Test public void aSafetyClassIsExemptWhateverItsLabel() {
        Settings.POPUP_LABEL_PICKS.save("some label");
        assertTrue(PopupLabels.shouldDrop("Some label", "com.ss.android.ugc.aweme.recommend.Task"));
        assertFalse(PopupLabels.shouldDrop("Some label", "com.ss.android.ugc.aweme.compliance.privacy.Task"));
    }

    @Test public void pausedNothingIsRecordedOrBlocked() {
        Settings.POPUP_LABEL_PICKS.save("follow friends");
        PausedProcess.set(true);

        assertFalse(PopupLabels.filter(new Sub("Follow friends"), false));
        assertEquals(new ArrayList<String>(), catalog());
        assertEquals("the saved pick is untouched", "follow friends", Settings.POPUP_LABEL_PICKS.savedValue());

        PausedProcess.set(false);
        assertTrue(PopupLabels.filter(new Sub("Follow friends"), false));
    }

    @Test public void theListIsBoundedAndKeepsWhatTheReaderTicked() {
        Settings.POPUP_LABEL_PICKS.save("label 0");
        for (int index = 0; index < PopupLabels.MAX_LABELS; index++) {
            PopupLabels.filter(new Sub("Label " + index), false);
        }
        assertEquals(PopupLabels.MAX_LABELS, catalog().size());

        PopupLabels.filter(new Sub("Fresh"), false);

        List<String> labels = catalog();
        assertEquals(PopupLabels.MAX_LABELS, labels.size());
        assertTrue("a ticked label stays", labels.contains("Label 0"));
        assertFalse("the oldest one not ticked makes room", labels.contains("Label 1"));
        assertEquals("the new one is last", "Fresh", labels.get(labels.size() - 1));
    }

    @Test public void anythingUnreadableIsLeftAlone() {
        assertFalse(PopupLabels.filter(null, false));
        assertFalse("no label getter", PopupLabels.filter(new Object(), false));
        assertFalse("no label", PopupLabels.filter(new Sub(""), false));
        assertFalse(PopupLabels.filter(new Sub(null), false));
        assertEquals(new ArrayList<String>(), catalog());
    }
}
