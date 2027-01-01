package com.ss.android.ugc.aweme.comment.model;

/** Test stand-in for a comment's share details. */
public final class CommentShareInfo {
    public CommentShareACL acl;
    public String url;

    public CommentShareInfo() {}

    public CommentShareACL getAcl() { return acl; }

    public void setAcl(CommentShareACL value) { acl = value; }

    public String getUrl() { return url; }
}
