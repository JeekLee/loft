package com.jeeklee.loft.social.api.realtime;

import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.shared.support.event.DeliveryContext;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import com.jeeklee.loft.social.application.dto.ConversationSummary;
import com.jeeklee.loft.social.application.dto.MessageItem;
import com.jeeklee.loft.social.application.dto.MessagesChange;
import com.jeeklee.loft.social.application.port.SocialPushDelivery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * {@code MessagesChanged} (230) through the per-socket outbound queues: direct, seq 0, every connection of the user
 * including unjoined tabs (ruling R11). Called after commit by message-app's {@code MessageChanges}; queues and
 * returns.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SocialMessagePushes {
    private final SocialPushDelivery socialPushDelivery;

    public record Message(String user, MessagesChange change) {}

    @IntegrationEventListener(value = "social.messages-changed", consumer = "social.messages-push")
    public void consume(Message event, DeliveryContext context) {
        changed(event.user(), event.change());
    }

    public void changed(String user, MessagesChange change) {

        try {
            socialPushDelivery.toUser(
                    user.toString(),
                    ServerMessage.newBuilder()
                            .setMessagesChanged(proto(change))
                            .build()
                            .toByteArray());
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
                .setKind(m.kind());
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
                    .setKind(last.kind()));
        return result.build();
    }
}
