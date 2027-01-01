package com.ss.android.ugc.aweme.comment.model;

/** Test stand-in for the TikTok code that writes a comment's link from its video's. */
public final class CommentShareInfoKt {
    private CommentShareInfoKt() {}

    public static void updateShareInfo(Comment comment, Object video) {
        CommentShareInfo info = comment.getShareInfo();
        if (info != null) info.url = "https://video?share_comment_id=" + comment.getCid();
    }
}
