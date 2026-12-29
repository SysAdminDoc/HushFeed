/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 *
 * Modified for hushfeed (TikTok), 2026.
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.preference.Preference;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.BuildDetails;

/**
 * The main page's brand: Hushfeed's 26 dp logo and its name on one line, in the bar beside Back
 * (HushGram's SettingsHeader.brand, the 2026-12-28 redesign). Back sat alone on a bar over a header
 * row of its own, logo, name and version line, and the two took about 100 dp before the first
 * setting. The version and build sit under About.
 *
 * <p>The row itself stays first on the main page, empty, so what reads the page's rows still finds
 * where it starts.
 */
@SuppressWarnings("deprecation")
public final class SettingsHeader extends Preference {
    static final String KEY = "hushfeed_settings_header";
    /** Tags of the brand's parts, for the tests. */
    static final String BRAND = "hushfeed_bar_brand";
    static final String ICON = "hushfeed_bar_logo";
    /** The name keeps the bar title's tag, which its gradient and the tests look for. */
    static final String NAME = "hushfeed_page_title";
    /** The resource patch that gives TikTok Hushfeed's launcher icon. */
    static final String LAUNCHER_ICON_PATCH = "customLauncherIcon";
    /** The product name, which reads the same in every language and is not translated. */
    static final String NAME_TEXT = "Hushfeed";
    /** The logo, and the gap between it and the name. */
    public static final int LOGO_DP = 26;
    public static final int LOGO_GAP_DP = 10;
    /** The name's size in the bar. */
    static final int NAME_SP = 20;
    /** Past this text scale the logo makes way, so the name stays whole between Back and search. */
    static final float LOGO_MAX_FONT_SCALE = 1.3f;
    /** Where the cards' text starts: their 16 dp side plus the 16 dp it sits in from their edge. */
    public static final int SIDE_DP = ScreenColors.CARD_SIDE_DP + ScreenColors.CARD_TEXT_DP;

    SettingsHeader(Context context) {
        super(context);
        setKey(KEY);
        // What the bar shows, for anything that reads rows by their titles.
        setTitle(NAME_TEXT);
        setPersistent(false);
        setSelectable(false);
    }

    /** Nothing on the page itself: the bar over it shows the logo and the name. */
    @Override
    protected View onCreateView(ViewGroup parent) {
        View empty = new View(getContext());
        empty.setMinimumHeight(0);
        empty.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return empty;
    }

    /**
     * The logo and the name for the bar: the name in 20 sp medium on one line, ending in an ellipsis
     * rather than pushing the bar taller, in TikTok's two colours as every Hushfeed title wears them.
     */
    static LinearLayout brand(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        ScreenColors colors = ScreenColors.current();
        LinearLayout row = new LinearLayout(context);
        row.setTag(BRAND);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(context);
        icon.setTag(ICON);
        icon.setImageDrawable(icon(context, colors, Utils.getBuildMetadata()));
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        // The name beside it says the same.
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = Math.round(LOGO_DP * density);
        LinearLayout.LayoutParams iconSpace = new LinearLayout.LayoutParams(size, size);
        iconSpace.setMarginEnd(Math.round(LOGO_GAP_DP * density));
        row.addView(icon, iconSpace);
        // Android 13 and older grow the name in step with the scale, so at 200% it lost its letters.
        if (context.getResources().getConfiguration().fontScale > LOGO_MAX_FONT_SCALE) icon.setVisibility(View.GONE);

        TextView name = new TextView(context);
        name.setTag(NAME);
        name.setText(NAME_TEXT);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, NAME_SP);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setTextColor(colors.title);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        name.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        SettingsUi.markHeading(name);
        ShimmerTitle.wear(name);
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    /**
     * The app's own launcher icon when this build has the launcher icon patch, which makes it
     * Hushfeed's, or the patched mark in the heading colour.
     */
    static Drawable icon(Context context, ScreenColors colors, String metadata) {
        if (BuildDetails.resourcePatchApplied(metadata, LAUNCHER_ICON_PATCH)) {
            Drawable own = context.getApplicationInfo().loadIcon(context.getPackageManager());
            if (own != null) return own;
        }
        return SettingsIcons.icon(context, SettingsIcons.PATCHED, colors.heading);
    }
}
