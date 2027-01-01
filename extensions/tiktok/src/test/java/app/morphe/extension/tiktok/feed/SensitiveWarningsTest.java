package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

import java.util.ArrayList;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * The masks live on the Aweme under their real names, so these stand in for the model with
 * the same field shapes.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SensitiveWarningsTest {
    /** The kinds TikTok's own getters ask the list for. */
    private static final int REPORTED = 1;
    private static final int GENERAL = 3;
    private static final int FLASHING = 4;
    private static final int CLASSIFIED = 5;

    public static final class Mask {
        public Boolean showMask = Boolean.TRUE;
        public Integer maskType;

        Mask(Integer maskType) {
            this.maskType = maskType;
        }
    }

    /** 48.4.2's Aweme, as far as the masks go: ContentWarningMasksTest holds these names to the build. */
    public static final class Clip {
        public Mask videoMaskInfo;
        public List<Mask> _videoMaskInfos = new ArrayList<>();
        public Mask _generalMaskInfo;
        public Mask _photosensitiveMaskInfo;
        public Mask _reportMaskInfo;
        public Mask _contentClassificationMaskInfo;
    }

    public static final class Params {
        public final Clip aweme;

        Params(Clip aweme) {
            this.aweme = aweme;
        }
    }

    private Clip masked() {
        Clip clip = new Clip();
        clip.videoMaskInfo = new Mask(GENERAL);
        for (Integer type : new Integer[]{REPORTED, GENERAL, FLASHING, CLASSIFIED, null}) {
            clip._videoMaskInfos.add(new Mask(type));
        }
        clip._generalMaskInfo = new Mask(GENERAL);
        clip._photosensitiveMaskInfo = new Mask(FLASHING);
        clip._reportMaskInfo = new Mask(REPORTED);
        clip._contentClassificationMaskInfo = new Mask(CLASSIFIED);
        return clip;
    }

    @Before
    public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
    }

    @After
    public void tearDown() {
        Settings.HIDE_SENSITIVE_WARNINGS.save(false);
        Settings.SKIP_FLASHING_LIGHTS_WARNINGS.resetToDefault();
        // Shared with every later class in this sandbox, so what this recorded is cleared.
        HookStatus.clear();
    }

    /** This used to ask for the flashing-lights mask to go with the rest, which nobody had asked for. */
    @Test
    public void theFlashingLightsWarningStaysWhenTheOthersGo() {
        assertEquals(Boolean.FALSE, Settings.SKIP_FLASHING_LIGHTS_WARNINGS.defaultValue);
        Settings.HIDE_SENSITIVE_WARNINGS.save(true);
        Clip clip = masked();

        SensitiveWarnings.clear(new Params(clip));

        assertEquals(Boolean.FALSE, clip.videoMaskInfo.showMask);
        for (Mask mask : clip._videoMaskInfos) {
            boolean stays = mask.maskType == null || mask.maskType == FLASHING;
            assertEquals("kind " + mask.maskType, stays, mask.showMask);
        }
        // Dropped ones are read from the list again, where their flags are off.
        assertNull(clip._generalMaskInfo);
        assertNull(clip._reportMaskInfo);
        assertNull(clip._contentClassificationMaskInfo);
        assertEquals(Boolean.TRUE, clip._photosensitiveMaskInfo.showMask);

        Clip onlyFlashing = new Clip();
        onlyFlashing.videoMaskInfo = new Mask(FLASHING);
        SensitiveWarnings.clear(new Params(onlyFlashing));
        assertEquals(Boolean.TRUE, onlyFlashing.videoMaskInfo.showMask);
    }

    @Test
    public void withItsOwnSwitchOnTheFlashingLightsWarningGoesToo() {
        Settings.HIDE_SENSITIVE_WARNINGS.save(true);
        Settings.SKIP_FLASHING_LIGHTS_WARNINGS.save(true);
        Clip clip = masked();

        SensitiveWarnings.clear(new Params(clip));

        for (Mask mask : clip._videoMaskInfos) {
            assertEquals("kind " + mask.maskType, Boolean.FALSE, mask.showMask);
        }
        assertNull(clip._photosensitiveMaskInfo);

        // Alone it does nothing: the switch above is the one that skips warnings.
        Settings.HIDE_SENSITIVE_WARNINGS.save(false);
        Clip untouched = masked();
        SensitiveWarnings.clear(new Params(untouched));
        assertEquals(Boolean.TRUE, untouched._photosensitiveMaskInfo.showMask);
    }

    @Test
    public void theVideoIsUntouchedWhileTheSwitchIsOff() {
        Settings.HIDE_SENSITIVE_WARNINGS.save(false);
        Clip clip = masked();

        SensitiveWarnings.clear(new Params(clip));

        assertEquals(Boolean.TRUE, clip.videoMaskInfo.showMask);
        assertEquals(Boolean.TRUE, clip._videoMaskInfos.get(0).showMask);
        assertNotNull(clip._generalMaskInfo);
    }

    /** A mask model that kept the name of the field and nothing else. */
    public static final class RenamedMask {
        public Boolean overlayVisible = Boolean.TRUE;
        public Integer maskType = GENERAL;
    }

    public static final class RenamedClip {
        public RenamedMask videoMaskInfo = new RenamedMask();
        public List<RenamedMask> videoMaskInfos = new ArrayList<>();
    }

    /** The same shape as {@link Params}, around the model that was renamed. */
    public static final class RenamedParams {
        public final RenamedClip aweme = new RenamedClip();
    }

    @Test
    public void aRenamedMaskFlagIsNamedInTheHookStatusRowRatherThanPassedOver() {
        // The switch reads on whatever happens here, so a renamed model used to be
        // indistinguishable from a video TikTok never flagged: the warning was simply still
        // there and nothing anywhere said why.
        Settings.HIDE_SENSITIVE_WARNINGS.save(true);
        HookStatus.clear();

        SensitiveWarnings.clear(new RenamedParams());

        List<String> missing = HookStatus.missing(SensitiveWarnings.FAMILY);
        assertEquals("the renamed mask flag was passed over in silence: " + missing,
                1, missing.size());
        assertTrue("the row does not name the field that went missing: " + missing.get(0),
                missing.get(0).contains("showMask"));
        assertTrue("the row does not name the model it looked in: " + missing.get(0),
                missing.get(0).contains(RenamedMask.class.getName()));
    }

    @Test
    public void aMaskItCanTurnOffReportsAsBoundRatherThanAsMissing() {
        // The control for the case above: the same call on the real shape reports nothing
        // missing, so the line above is the rename talking.
        Settings.HIDE_SENSITIVE_WARNINGS.save(true);
        HookStatus.clear();

        SensitiveWarnings.clear(new Params(masked()));

        assertTrue("turning a real mask off was reported as a miss: "
                + HookStatus.missing(SensitiveWarnings.FAMILY),
                HookStatus.missing(SensitiveWarnings.FAMILY).isEmpty());
        assertFalse("the family says nothing at all, so the row cannot vouch for it",
                HookStatus.report().isEmpty());
    }

    @Test
    public void aVideoWithNoMasksAndAMissingAwemeAreBothHarmless() {
        Settings.HIDE_SENSITIVE_WARNINGS.save(true);
        Clip clip = new Clip();

        SensitiveWarnings.clear(new Params(clip));
        SensitiveWarnings.clear(new Params(null));
        SensitiveWarnings.clear(null);
        SensitiveWarnings.clear(new Object());

        assertNull(clip.videoMaskInfo);
        assertEquals(0, clip._videoMaskInfos.size());
    }
}
