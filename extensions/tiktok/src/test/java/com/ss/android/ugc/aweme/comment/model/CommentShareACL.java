package com.ss.android.ugc.aweme.comment.model;

/** Test stand-in for a comment's share ACL. TikTok's empty one answers 0, "can share". */
public final class CommentShareACL {
    public final int code;

    public CommentShareACL() { this(0); }

    public CommentShareACL(int code) { this.code = code; }

    public int getCode() { return code; }
}
