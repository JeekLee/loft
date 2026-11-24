package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.api.config.FeatureProperties;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.social.application.dto.ConversationSummary;
import com.jeeklee.loft.social.application.dto.MessageItem;
import com.jeeklee.loft.social.application.dto.MessagesChange;
import com.jeeklee.loft.social.application.port.MessagePusher;
import com.jeeklee.loft.social.application.service.*;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * {@code MessagesChanged} (230) through the per-socket outbound queues: direct, seq 0, every connection of the user
 * including unjoined tabs (ruling R11). Called after commit by message-app's {@code MessageChanges}; queues and
 * returns. Drops everything while {@code loft.features.messages} is off (ruling R4).
 */
@Slf4j
@Component
public class WorldMessagePusher implements MessagePusher {
    private final WorldRuntime world;
    private final boolean enabled;

    public WorldMessagePusher(WorldRuntime world, FeatureProperties features) {
        this.world = world;
        this.enabled = features.messages();
    }

    @Override
    public void changed(UserId user, MessagesChange change) {
        if (!enabled) return;
        try {
            world.outbound()
                    .toUser(
                            new ParticipantId(user.toString()),
                            ServerMessage.newBuilder()
                                    .setMessagesChanged(proto(change))
                                    .build());
        } catch (RuntimeException e) {
            log.warn("Messages change could not be queued; the next REST fetch restores it", e);
        }
    }

    static com.jeeklee.loft.protocol.v1.MessagesChanged proto(MessagesChange change) {
        var result = com.jeeklee.loft.protocol.v1.MessagesChanged.newBuilder()
                .setConversation(proto(change.conversation()))
                .setUnreadConversations((int) Math.min(0xffff_ffffL, change.unreadConversations()));
        change.added().forEach(m -> result.addAdded(proto(m)));
        change.redacted()
                .forEach(r -> result.addRedacted(com.jeeklee.loft.protocol.v1.MessageRedaction.newBuilder()
                        .setMessage(proto(r.message()))
                        .setPreview(r.preview())));
        if (change.counterpartReadUpTo() != null) result.setCounterpartReadUpTo(change.counterpartReadUpTo());
        return result.build();
    }

    private static com.jeeklee.loft.protocol.v1.MessageItem proto(MessageItem m) {
        var item = com.jeeklee.loft.protocol.v1.MessageItem.newBuilder()
                .setId(m.id())
                .setConversationId(m.conversationId())
                .setSenderId(m.senderId().toString())
                .setBody(m.body())
                .setCreatedAtMs(m.createdAt().toEpochMilli())
                .setKind(m.kind().name());
        if (m.gatheringId() != null) item.setGatheringId(m.gatheringId());
        return item.build();
    }

    static com.jeeklee.loft.protocol.v1.ConversationSummary proto(ConversationSummary s) {
        var c = s.counterpart();
        var counterpart = com.jeeklee.loft.protocol.v1.Counterpart.newBuilder()
                .setUserId(c.userId().toString())
                .setFriend(c.friend())
                .setDeleted(c.deleted());
        if (c.displayName() != null) counterpart.setDisplayName(c.displayName());
        if (c.tag() != null) counterpart.setTag(c.tag());
        var result = com.jeeklee.loft.protocol.v1.ConversationSummary.newBuilder()
                .setId(s.id())
                .setCounterpart(counterpart)
                .setUnreadCount(s.unreadCount())
                .setCanSend(s.canSend());
        if (s.refusal() != null) result.setRefusal(s.refusal());
        var last = s.lastMessage();
        if (last != null)
            result.setLastMessage(com.jeeklee.loft.protocol.v1.ConversationLastMessage.newBuilder()
                    .setId(last.id())
                    .setSenderIsMe(last.senderIsMe())
                    .setPreview(last.preview())
                    .setCreatedAtMs(last.createdAt().toEpochMilli())
                    .setKind(last.kind().name()));
        return result.build();
    }
}
