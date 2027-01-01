package com.bytedance.android.live.rank.impl.page.ui;

import android.app.Dialog;
import android.view.View;

import com.bytedance.android.live.design.resource.theme.LiveThemeAwareDialogFragment;

/** Test stand-in for LIVE's newer ranking page, a themed dialog whose root is its white sheet. */
public class CreatorRankingPageDialogFragment extends LiveThemeAwareDialogFragment {
    public Dialog dialog;
    public View view;

    public Dialog getDialog() {
        return dialog;
    }

    public View getView() {
        return view;
    }
}
