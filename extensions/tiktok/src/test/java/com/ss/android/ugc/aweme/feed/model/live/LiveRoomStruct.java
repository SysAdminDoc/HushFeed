package com.ss.android.ugc.aweme.feed.model.live;

import com.ss.android.ugc.aweme.profile.model.User;

/**
 * Test fixture for TikTok's feed-side LIVE room, the one search's results and the feed load, not
 * part of the extension. These member names and types are TikTok's own on 48.4.2.
 */
public class LiveRoomStruct {
    public long id;
    public String idStr;
    public User owner;
    public long ownerUserId;
    public long userId;
    public int user_count;
}
