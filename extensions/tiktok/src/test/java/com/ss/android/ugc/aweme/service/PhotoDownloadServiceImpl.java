package com.ss.android.ugc.aweme.service;

/** Shape of the current photo snapshot used by TikTok's own share actions. */
public final class PhotoDownloadServiceImpl {
    public static int current = -1;

    public static PhotoDownloadServiceImpl instance() { return new PhotoDownloadServiceImpl(); }
    public int sharedPhoto() { return current; }
}
