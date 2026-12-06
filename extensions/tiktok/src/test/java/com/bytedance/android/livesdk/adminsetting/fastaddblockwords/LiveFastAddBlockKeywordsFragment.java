package com.bytedance.android.livesdk.adminsetting.fastaddblockwords;

import android.app.Dialog;
import android.view.View;

import com.bytedance.android.live.design.resource.theme.LiveThemeAwareDialogFragment;

/** Test stand-in for the block keywords prompt's page, a themed LIVE dialog fragment shown inside the prompt's sheet. */
public class LiveFastAddBlockKeywordsFragment extends LiveThemeAwareDialogFragment {
    public Dialog dialog;
    public View view;

    public Dialog getDialog() {
        return dialog;
    }

    public View getView() {
        return view;
    }
}
