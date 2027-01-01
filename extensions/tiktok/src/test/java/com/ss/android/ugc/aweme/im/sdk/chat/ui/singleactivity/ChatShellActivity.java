package com.ss.android.ugc.aweme.im.sdk.chat.ui.singleactivity;

import android.app.Activity;
import android.os.Bundle;
import android.widget.FrameLayout;

/** TikTok's own screen for a chat, by the name App lock knows it from. */
public class ChatShellActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(new FrameLayout(this));
    }
}
