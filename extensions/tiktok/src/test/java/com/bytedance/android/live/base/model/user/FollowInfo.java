package com.bytedance.android.live.base.model.user;

/**
 * The LIVE user's follow_info as 48.3.3 has it: the host card reads followerCount
 * (follower_count), and the LIVE menu's Follow reads followStatus (follow_status, 0 for not followed).
 */
public class FollowInfo {
    public long followerCount;
    public long followStatus;
}
