/*
 * Copyright 2026 icysymmetra/tiktok-patches-for-morphe contributors
 * https://github.com/icysymmetra/tiktok-patches-for-morphe
 */
package app.morphe.extension.tiktok.settings.preference;

import app.morphe.extension.tiktok.settings.L10n;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.preference.Preference;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

@SuppressWarnings("deprecation")
public final class SettingsHeaderPreference extends Preference {
    /** The product name, which reads the same in every language and is not translated. */
    private static final String BRAND_MARK = "Hushfeed";

    private enum Kind {
        MASTER,
        SECTION,
        CAPTION
    }

    /** Tags of the bar's parts, for the tests and the device walk. */
    static final String PAGE_NAME_TAG = "hushfeed_bar_page_name";
    static final String SEARCH_TITLE_TAG = "hushfeed_bar_search_title";
    static final String SEARCH_BUTTON_TAG = "hushfeed_bar_search";

    private final Kind kind;
    private final String heading;
    private final String detail;
    private final Runnable backAction;
    private Runnable searchAction;
    private View brandView;
    private TextView pageNameView;
    private TextView searchTitleView;
    private View searchButton;

    /**
     * The settings' bar, on the main page and a category's alike (HushGram's SettingsDialog, the
     * 2026-12-28 redesign): Back, then Hushfeed's logo and name on the main page or the page's
     * own name on a category's, and the search button at the end, which opens the search field
     * folded away under it. Whether Hushfeed is on, paused or owed a restart stays in sight on the
     * page itself, in its status card and the green button while a restart is owed.
     */
    public static SettingsHeaderPreference master(Context context, Runnable backAction, Runnable searchAction) {
        SettingsHeaderPreference bar = new SettingsHeaderPreference(context, Kind.MASTER, BRAND_MARK, null, backAction);
        bar.searchAction = searchAction;
        return bar;
    }

    public static SettingsHeaderPreference section(Context context, String title, Runnable backAction) {
        return new SettingsHeaderPreference(context, Kind.SECTION, title, null, backAction);
    }

    public static SettingsHeaderPreference caption(Context context, String caption) {
        return new SettingsHeaderPreference(context, Kind.CAPTION, null, caption, null);
    }

    private SettingsHeaderPreference(
            Context context,
            Kind kind,
            String heading,
            String detail,
            Runnable backAction
    ) {
        super(context);
        this.kind = kind;
        this.heading = L10n.t(context, heading);
        this.detail = L10n.t(context, detail);
        this.backAction = backAction;
        setSelectable(false);
        setOrder(kind == Kind.CAPTION ? -900 : -1000);
    }

    @Override
    protected View onCreateView(ViewGroup parent) {
        if (kind == Kind.MASTER) {
            return createMasterHeader();
        }
        if (kind == Kind.CAPTION) {
            return createCaption();
        }
        return createSectionHeader();
    }

    private View createMasterHeader() {
        Context context = getContext();
        LinearLayout header = createHeader(context, null, backAction, true);
        LinearLayout toolbar = header.findViewWithTag("hushfeed_toolbar");
        toolbar.setPaddingRelative(0, 0, SettingsUi.dp(context, 4), 0);

        LinearLayout brand = SettingsHeader.brand(context);
        brandView = brand;
        LinearLayout.LayoutParams brandSpace = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        brandSpace.setMarginStart(SettingsUi.dp(context, 4));
        toolbar.addView(brand, brandSpace);

        // A category's name, in plain text by Back: the gradient is Hushfeed's own, and the page
        // used to carry its name in a row of its own under the tabs.
        pageNameView = barText(context, PAGE_NAME_TAG);
        toolbar.addView(pageNameView, barTextSpace(context));
        searchTitleView = barText(context, SEARCH_TITLE_TAG);
        searchTitleView.setText(L10n.t(context, "Search settings"));
        toolbar.addView(searchTitleView, barTextSpace(context));

        ImageView find = new ImageView(context);
        find.setTag(SEARCH_BUTTON_TAG);
        find.setContentDescription(L10n.t(context, "Search settings"));
        SettingsUi.markAsButton(find);
        // A 24 dp magnifier in the middle of its 48 dp target.
        find.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int inset = SettingsUi.dp(context, 12);
        find.setPadding(inset, inset, inset, inset);
        find.setImageDrawable(SettingsIcons.icon(context, SettingsIcons.SEARCH, SettingsUi.textPrimary()));
        find.setFocusable(true);
        android.graphics.drawable.LayerDrawable findSurface = new android.graphics.drawable.LayerDrawable(
                new Drawable[]{new android.graphics.drawable.ColorDrawable(SettingsUi.background()),
                        SettingsUi.focusRing(context, SettingsUi.RADIUS_CONTROL)});
        find.setBackground(SettingsUi.pressAndFocusOver(context, SettingsUi.RADIUS_CONTROL, findSurface));
        find.setOnClickListener(view -> { if (searchAction != null) searchAction.run(); });
        searchButton = find;
        toolbar.addView(find, new LinearLayout.LayoutParams(SettingsUi.dp(context, 48), SettingsUi.dp(context, 48)));
        return header;
    }

    /** A plain title for the bar: a page's name or the search's, 20 sp medium on one line. */
    private static TextView barText(Context context, String tag) {
        TextView text = new TextView(context);
        text.setTag(tag);
        text.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, SettingsHeader.NAME_SP);
        text.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        text.setTextColor(SettingsUi.textPrimary());
        text.setSingleLine(true);
        text.setEllipsize(android.text.TextUtils.TruncateAt.END);
        text.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        // Next to the back arrow in a right-to-left layout too, not at the bar's far end.
        text.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        SettingsUi.markHeading(text);
        text.setVisibility(View.GONE);
        return text;
    }

    private static LinearLayout.LayoutParams barTextSpace(Context context) {
        LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        space.setMarginStart(SettingsUi.dp(context, 8));
        return space;
    }

    @Override
    protected void onBindView(View view) {
        super.onBindView(view);
        if (kind != Kind.MASTER) return;
        brandView = view.findViewWithTag(SettingsHeader.BRAND);
        pageNameView = view.findViewWithTag(PAGE_NAME_TAG);
        searchTitleView = view.findViewWithTag(SEARCH_TITLE_TAG);
        searchButton = view.findViewWithTag(SEARCH_BUTTON_TAG);
    }

    /**
     * Lets go of the bar's views once the page's views are gone. The preference outlives them on a
     * page another one opened over, and its views hold the whole old page through their parents;
     * the bar built for the page's next view finds its own.
     */
    void forgetViews() {
        brandView = null;
        pageNameView = null;
        searchTitleView = null;
        searchButton = null;
    }

    /**
     * What the bar shows beside Back: [searchTitle] while a search is open, else [pageName] on a
     * category's page, else Hushfeed's logo and name. One of the three at a time. The search button
     * shows while there's a page of settings to search from, so not while a search is open.
     */
    public void showTitle(CharSequence searchTitle, CharSequence pageName) {
        boolean searching = searchTitle != null;
        boolean named = !searching && pageName != null;
        if (searchTitleView != null) {
            if (searching && !android.text.TextUtils.equals(searchTitleView.getText(), searchTitle)) {
                searchTitleView.setText(searchTitle);
            }
            show(searchTitleView, searching);
        }
        if (pageNameView != null) {
            // A new text asks for a layout, which a scroll in the middle of one shouldn't.
            if (named && !android.text.TextUtils.equals(pageNameView.getText(), pageName)) pageNameView.setText(pageName);
            show(pageNameView, named);
        }
        if (brandView != null) show(brandView, !searching && !named);
        if (searchButton != null) show(searchButton, !searching);
    }

    private static void show(View view, boolean shown) {
        int visibility = shown ? View.VISIBLE : View.GONE;
        if (view.getVisibility() != visibility) view.setVisibility(visibility);
    }

    private View createSectionHeader() { return createHeader(getContext(), heading, backAction); }

    /**
     * Shared compact toolbar for settings and the Lab. Back retains its whole 48 dp target.
     */
    public static LinearLayout createHeader(Context context, String title, Runnable onBack) {
        return createHeader(context, title, onBack, false);
    }

    private static LinearLayout createHeader(Context context, String title, Runnable onBack, boolean compact) {
        LinearLayout header = new LinearLayout(context);
        header.setTag("hushfeed_page_header");
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPaddingRelative(0, SettingsUi.dp(context, 4), 0, SettingsUi.dp(context, 4));
        header.setBackgroundColor(SettingsUi.background());
        LinearLayout toolbar = new LinearLayout(context);
        toolbar.setTag("hushfeed_toolbar");
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPaddingRelative(0, 0, SettingsUi.dp(context, 16), 0);
        ImageView back = new ImageView(context);
        back.setContentDescription(L10n.t(context, "Back"));
        SettingsUi.markAsButton(back);
        back.setImageDrawable(new BackDrawable(context));
        back.setOnClickListener(view -> { if (onBack != null) onBack.run(); });
        back.setFocusable(true);
        android.graphics.drawable.LayerDrawable backSurface = new android.graphics.drawable.LayerDrawable(
                new Drawable[]{new android.graphics.drawable.ColorDrawable(SettingsUi.background()),
                        SettingsUi.focusRing(context, SettingsUi.RADIUS_CONTROL)});
        back.setBackground(SettingsUi.pressAndFocusOver(context, SettingsUi.RADIUS_CONTROL, backSurface));
        toolbar.addView(back, new LinearLayout.LayoutParams(SettingsUi.dp(context, 48), SettingsUi.dp(context, 48)));
        header.addView(toolbar, new LinearLayout.LayoutParams(-1, -2));
        // The settings' own bar fills the rest itself: see createMasterHeader.
        if (compact) return header;
        TextView heading = SettingsUi.text(context, title, headingSizeSp(context, title),
                SettingsUi.textPrimary(), 1);
        heading.setTag("hushfeed_page_title");
        heading.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        heading.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        SettingsUi.markHeading(heading);
        ShimmerTitle.wear(heading);
        boolean stacked = context.getResources().getConfiguration().fontScale >= 1.3f;
        if (!stacked) {
            LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, -2, 1);
            titleParams.setMarginStart(SettingsUi.dp(context, 12));
            toolbar.addView(heading, titleParams);
        }
        if (stacked) {
            heading.setPaddingRelative(SettingsUi.dp(context, 16), 0, SettingsUi.dp(context, 16), 0);
            header.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        }
        return header;
    }

    private View createCaption() {
        Context context = getContext();
        TextView caption = SettingsUi.text(context, detail, SettingsUi.TEXT_LABEL, SettingsUi.textSecondary(), 0);
        caption.setLineSpacing(SettingsUi.dp(context, 1), 1f);
        caption.setPadding(SettingsUi.dp(context, 16), SettingsUi.dp(context, 2),
                SettingsUi.dp(context, 16), SettingsUi.dp(context, 12));
        caption.setBackgroundColor(SettingsUi.background());
        return caption;
    }

    /**
     * How large the page title may be at the reader's text scale.
     *
     * <p>The compact title grows through the first large-text preset, then adapts to keep
     * the page below it within reach. The 20sp floor keeps it readable at larger text scales.
     */
    public static int headingSizeSp(Context context) {
        float scale = context.getResources().getConfiguration().fontScale;
        if (scale <= 1.3f) return 22;
        return Math.max(20, Math.round(22 * 1.3f / scale));
    }

    /**
     * Keeps the longest word whole when a translated title meets large text on a narrow phone.
     * Android otherwise breaks an unhyphenated word at an arbitrary character, which made the
     * German "wiederherstellen" end with a two-line fragment even though a modestly smaller
     * display heading could keep the word intact. Body text and the system font scale are left
     * untouched; only this page title adapts, with 20sp as its floor.
     */
    static int headingSizeSp(Context context, String title) {
        int preferred = headingSizeSp(context);
        if (title == null || title.trim().isEmpty()) return preferred;

        android.content.res.Resources resources = context.getResources();
        android.util.DisplayMetrics metrics = resources.getDisplayMetrics();
        int screenWidthDp = resources.getConfiguration().screenWidthDp;
        float windowWidth = screenWidthDp > 0
                ? screenWidthDp * metrics.density
                : metrics.widthPixels;
        // The list contributes a 16dp gutter and this header contributes another 8dp per side.
        float available = Math.max(SettingsUi.dp(context, 160),
                windowWidth - SettingsUi.dp(context, 48));

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        paint.setTextSize(android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_SP, preferred, metrics));
        float longest = 0;
        for (String word : title.trim().split("\\s+")) {
            longest = Math.max(longest, paint.measureText(word));
        }
        if (longest <= available || longest <= 0) return preferred;
        int fitted = (int) Math.floor(preferred * available / longest);
        return Math.max(20, Math.min(preferred, fitted));
    }

    public static final class BackDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public BackDrawable(Context context) {
            paint.setColor(SettingsUi.textPrimary());
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(SettingsUi.strokePx(context, 2.1f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        /**
         * The header row mirrors, by margin and gravity, and the glyph inside it did not, so an
         * Arabic or Hebrew reader got a left pointing back arrow parked at the right edge.
         */
        @Override
        public boolean isAutoMirrored() {
            return true;
        }

        @Override
        public void draw(Canvas canvas) {
            float centerX = getBounds().exactCenterX();
            float centerY = getBounds().exactCenterY();
            float size = Math.min(getBounds().width(), getBounds().height()) * 0.18f;
            float offset = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? -size : size;
            float pointX = centerX - offset;
            canvas.drawLine(pointX, centerY, centerX + offset, centerY, paint);
            canvas.drawLine(pointX, centerY, centerX - offset * 0.1f, centerY - size * 0.9f, paint);
            canvas.drawLine(pointX, centerY, centerX - offset * 0.1f, centerY + size * 0.9f, paint);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
