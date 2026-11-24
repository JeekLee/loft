package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.application.dao.MessageDao;
import com.jeeklee.loft.social.application.dto.MessageItem;
import com.jeeklee.loft.social.application.dto.MessagesChange;
import com.jeeklee.loft.social.application.port.MessagePusher;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.conversation.ConversationId;
import com.jeeklee.loft.social.domain.model.conversation.Participant;
import com.jeeklee.loft.social.domain.model.message.MessageId;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MessageChangesTransactions {
    private static final System.Logger LOG = System.getLogger(MessageChanges.class.getName());
    private final MessageDao dao;
    private final MessageViews views;
    private final MessagePusher pusher;

    public MessageChangesTransactions(MessageDao dao, MessageViews views, MessagePusher pusher) {
        this.dao = dao;
        this.views = views;
        this.pusher = pusher;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public void deliver(ConversationId id, Set<MessageId> added, Set<MessageId> redactions) {
        var conversation = dao.conversation(id);
        if (conversation.isEmpty()) return;
        var c = conversation.get();
        var cutoff = views.cutoff();
        List<MessageItem> items = added.stream()
                .map(dao::message)
                .flatMap(Optional::stream)
                .map(MessageItem::of)
                .toList();
        List<MessagesChange.Redaction> redacted = redactions.stream()
                .map(dao::message)
                .flatMap(Optional::stream)
                .map(m -> new MessagesChange.Redaction(MessageItem.of(m), m.preview()))
                .toList();
        for (UserId user : List.of(c.pair().low(), c.pair().high())) {
            if (dao.participant(id, user).isEmpty()) continue;
            UserId other = c.pair().counterpartOf(user);
            String readUpTo = dao.participant(id, other)
                    .map(Participant::lastReadMessageId)
                    .map(MessageId::value)
                    .orElse(null);
            try {
                pusher.changed(
                        user,
                        new MessagesChange(
                                views.summary(user, c),
                                items,
                                readUpTo,
                                dao.unreadConversations(user, cutoff),
                                redacted));
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "Message push failed; the next REST fetch restores it", e);
            }
        }
    }
}
