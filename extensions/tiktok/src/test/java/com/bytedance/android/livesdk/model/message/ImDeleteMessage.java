package com.bytedance.android.livesdk.model.message;

import com.bytedance.android.livesdkapi.message.BaseMessage;
import com.bytedance.android.livesdkapi.message.CommonMessageData;

import java.util.ArrayList;
import java.util.List;

/** What TikTok's server sends when a LIVE's comments are deleted, its two lists by their real names and types. */
public class ImDeleteMessage extends BaseMessage {
    public List<Long> deleteMsgIds = new ArrayList<>();
    public List<Long> deleteUserIds = new ArrayList<>();

    public ImDeleteMessage(long room, long id) {
        baseMessage = new CommonMessageData();
        baseMessage.roomId = room;
        baseMessage.messageId = id;
    }
}
