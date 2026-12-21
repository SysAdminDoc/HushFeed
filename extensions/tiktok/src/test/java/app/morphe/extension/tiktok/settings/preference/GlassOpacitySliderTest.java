package app.morphe.extension.tiktok.settings.preference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class GlassOpacitySliderTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @Test public void sliderStartsAtTheSavedGlassOpacityAndCoversEveryPreset() {
        try (var owner = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = owner.get();
            Settings.GLASS_OPACITY.save("light");
            ChoicePreference opacity = new ChoicePreference(activity, "Glass opacity", Settings.GLASS_OPACITY,
                    new String[]{"Clear", "Light", "Standard", "Frosted"},
                    new String[]{"clear", "light", "standard", "frosted"}).withSlider();
            AlertDialog.Builder builder = new AlertDialog.Builder(activity);
            opacity.onPrepareDialogBuilder(builder);
            AlertDialog dialog = builder.show();
            SeekBar slider = findSlider(dialog.getWindow().getDecorView());
            assertNotNull(slider);
            assertEquals(1, slider.getProgress());
            assertEquals(3, slider.getMax());
            dialog.dismiss();
        } finally { Settings.GLASS_OPACITY.resetToDefault(); }
    }

    private static SeekBar findSlider(View root) {
        if (root instanceof SeekBar) return (SeekBar) root;
        if (root instanceof ViewGroup) {
            ViewGroup parent = (ViewGroup) root;
            for (int i = 0; i < parent.getChildCount(); i++) {
                SeekBar result = findSlider(parent.getChildAt(i));
                if (result != null) return result;
            }
        }
        return null;
    }
}
