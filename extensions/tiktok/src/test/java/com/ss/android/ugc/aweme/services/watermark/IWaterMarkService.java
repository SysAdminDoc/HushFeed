/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package com.ss.android.ugc.aweme.services.watermark;

/** The three calls TikTok's own save makes on 48.4.2's watermark service. */
public interface IWaterMarkService {
    void prepareDataForI18n(WaterMarkBuilder builder);
    void waterMark(WaterMarkBuilder builder);
    void cancelWaterMark();
}
