package com.bytedance.android.livesdk.model.message;

import com.bytedance.android.livesdkapi.message.BaseMessage;
import com.bytedance.android.livesdkapi.message.CommonMessageData;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The message a LIVE's header gets its top viewers from. */
public class RoomUserSeqMessage extends BaseMessage {
    public List<Contributor> mContributors;

    public RoomUserSeqMessage(long room, Contributor... viewers) {
        baseMessage = new CommonMessageData();
        baseMessage.roomId = room;
        mContributors = new ArrayList<>(Arrays.asList(viewers));
    }
}
