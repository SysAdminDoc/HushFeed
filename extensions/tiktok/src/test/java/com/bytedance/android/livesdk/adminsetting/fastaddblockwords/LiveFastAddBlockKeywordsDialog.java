package com.bytedance.android.livesdk.adminsetting.fastaddblockwords;

import android.app.Dialog;
import android.view.View;

import com.bytedance.android.live.design.resource.theme.LiveThemeAwareDialogFragment;

/** Test stand-in for the "Block these keywords from your LIVEs?" prompt: a themed LIVE dialog whose root holds its sheet. */
public class LiveFastAddBlockKeywordsDialog extends LiveThemeAwareDialogFragment {
    public Dialog dialog;
    public View view;

    public Dialog getDialog() {
        return dialog;
    }

    public View getView() {
        return view;
    }
}
