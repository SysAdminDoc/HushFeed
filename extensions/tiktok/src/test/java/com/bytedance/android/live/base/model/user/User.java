package com.bytedance.android.live.base.model.user;

import com.bytedance.android.live.base.model.ImageModel;

/** The LIVE user model's fields a name alert and a held room's host bar read, by their real names and types. */
public class User {
    public long id;
    public String idStr;
    public String nickName;
    public String displayId;
    /** The @username; the real getDisplayId and getUsername both read this field. */
    public String username;
    public ImageModel avatarThumb;
    /** follow_info; a host card reads its followerCount. */
    public FollowInfo followInfo;
    /** The bio; a host card shows it. The real model has no getter for it. */
    public String signature;
    /** The secure id the LIVE menu's Follow names the host by. */
    public String secUid;
    /** Two more marks of a follow the LIVE menu's Follow reads, besides followInfo's. */
    public boolean isFollowing;
    public Long followStatus;

    public User(long id, String nickName) {
        this.id = id;
        this.idStr = String.valueOf(id);
        this.nickName = nickName;
    }
}
