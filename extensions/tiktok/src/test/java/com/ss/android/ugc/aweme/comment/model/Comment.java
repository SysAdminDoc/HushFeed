package com.ss.android.ugc.aweme.comment.model;

/** Test stand-in for TikTok's comment model: its id, its like and its share details. */
public class Comment {
    private final String cid;
    private final boolean userDigged;
    public CommentShareInfo shareInfo;

    public Comment(String cid, boolean userDigged) {
        this.cid = cid;
        this.userDigged = userDigged;
    }

    public String getCid() { return cid; }

    public boolean isUserDigged() { return userDigged; }

    public CommentShareInfo getShareInfo() { return shareInfo; }

    public void setShareInfo(CommentShareInfo value) { shareInfo = value; }
}
