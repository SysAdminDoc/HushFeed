/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package com.ss.android.ugc.aweme.services.watermark;

/** 48.4.2's builder, with the setters TikTok's own save calls for a video it draws the mark into. */
public class WaterMarkBuilder {
    /** The obfuscated interface (LX/06rf) TikTok reads the creator's name through. */
    public interface Creator {}

    public Creator creator;
    public Object video;
    public boolean interMark, richEnd, inputResolution;
    public int saveType, aigcLabelType;
    public String inputPath, outPath;
    public WaterMarkListener listener;

    public WaterMarkBuilder setWaterParams(Creator creator, Object video) { this.creator = creator; this.video = video; return this; }
    public WaterMarkBuilder setAddInterMark(boolean on) { interMark = on; return this; }
    public WaterMarkBuilder setIsRichEndMode(boolean on) { richEnd = on; return this; }
    public WaterMarkBuilder setSaveType(int type) { saveType = type; return this; }
    public WaterMarkBuilder setForceInputResolution(boolean on) { inputResolution = on; return this; }
    public WaterMarkBuilder setInputPath(String path) { inputPath = path; return this; }
    public WaterMarkBuilder setOutPath(String path) { outPath = path; return this; }
    public WaterMarkBuilder setListener(WaterMarkListener listener) { this.listener = listener; return this; }
}
