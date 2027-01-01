/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package com.ss.android.ugc.aweme.services.watermark;

/** 48.4.2's listener, whole. */
public interface WaterMarkListener {
    void onCancel();
    void onError(int code);
    void onProgress(int percent);
    void onStart();
    void onSuccess(String path);
}
