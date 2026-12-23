package com.bytedance.android.livesdk.model.message;

import com.bytedance.android.live.base.model.user.User;

/** One of the top viewers in a LIVE's header, by the real names and types of 48.3.3. */
public class Contributor {
    public long mScore;
    public long mRank;
    public long mDelta;
    public User mUser;

    public Contributor(User user, long score) {
        mUser = user;
        mScore = score;
    }
}
