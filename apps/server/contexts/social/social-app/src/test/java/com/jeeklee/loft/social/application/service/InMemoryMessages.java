package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.application.dao.*;
import com.jeeklee.loft.social.application.dto.ListCursor;
import com.jeeklee.loft.social.application.repository.*;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.conversation.Conversation;
import com.jeeklee.loft.social.domain.model.conversation.ConversationId;
import com.jeeklee.loft.social.domain.model.conversation.ConversationPair;
import com.jeeklee.loft.social.domain.model.conversation.Participant;
import com.jeeklee.loft.social.domain.model.message.Message;
import com.jeeklee.loft.social.domain.model.message.MessageBody;
import com.jeeklee.loft.social.domain.model.message.MessageId;
import com.jeeklee.loft.social.domain.model.message.MessageKind;
import com.jeeklee.loft.social.domain.model.setting.ReceiveSetting;
import java.time.Instant;
import java.util.*;
import org.jspecify.annotations.Nullable;

/** The SQL adapters' semantics in memory (ids compare as strings, like {@code collate "C"}). */
final class InMemoryMessages implements ConversationRepository, MessageSettingRepository, MessageDao {
    final Map<ConversationId, Conversation> conversations = new LinkedHashMap<>();
    final Map<ConversationId, Map<UserId, Participant>> participants = new LinkedHashMap<>();
    final Map<MessageId, Message> messages = new LinkedHashMap<>();
    final Map<UserId, ReceiveSetting> settings = new HashMap<>();

    private static final Comparator<Message> NEWEST = Comparator.comparing(Message::createdAt)
            .thenComparing(m -> m.id().value())
            .reversed();

    final List<Set<UserId>> locks = new ArrayList<>();

    @Override
    public void lockUsers(Collection<UserId> users) {
        locks.add(Set.copyOf(users));
    }

    @Override
    public Conversation getOrCreate(ConversationPair pair, UserId initiator, ConversationId newId, Instant now) {
        return conversationBetween(pair).orElseGet(() -> {
            var c = new Conversation(newId, pair, initiator, now, now, null);
            conversations.put(newId, c);
            var map = new LinkedHashMap<UserId, Participant>();
            map.put(pair.low(), new Participant(newId, pair.low(), null, 0, false, false));
            map.put(pair.high(), new Participant(newId, pair.high(), null, 0, false, false));
            participants.put(newId, map);
            return c;
        });
    }

    @Override
    public void append(Message m, UserId recipient, Instant cutoff) {
        messages.put(m.id(), m);
        var c = conversations.get(m.conversationId());
        conversations.put(
                c.id(), new Conversation(c.id(), c.pair(), c.initiator(), c.createdAt(), m.createdAt(), m.id()));
        var ps = participants.get(c.id());
        var r = ps.get(recipient);
        ps.put(
                recipient,
                new Participant(
                        c.id(),
                        recipient,
                        r.lastReadMessageId(),
                        r.unreadCount() + 1,
                        r.hasSent(),
                        r.counterpartDeleted()));
        var s = ps.get(m.senderId());
        ps.put(
                m.senderId(),
                new Participant(
                        c.id(), m.senderId(), s.lastReadMessageId(), s.unreadCount(), true, s.counterpartDeleted()));
    }

    @Override
    public Participant markRead(ConversationId id, UserId reader, MessageId upTo, Instant cutoff) {
        var ps = participants.get(id);
        var p = ps.get(reader);
        MessageId cursor =
                p.lastReadMessageId() == null || upTo.isAfter(p.lastReadMessageId()) ? upTo : p.lastReadMessageId();
        int unread = (int) messages.values().stream()
                .filter(m -> m.conversationId().equals(id) && !m.senderId().equals(reader))
                .filter(m -> m.id().isAfter(cursor) && m.createdAt().isAfter(cutoff))
                .count();
        var updated = new Participant(id, reader, cursor, unread, p.hasSent(), p.counterpartDeleted());
        ps.put(reader, updated);
        return updated;
    }

    @Override
    public List<Tombstone> forget(UserId user) {
        List<Tombstone> result = new ArrayList<>();
        for (var c : List.copyOf(conversations.values())) {
            var ps = participants.get(c.id());
            if (!ps.containsKey(user)) continue;
            messages.values().removeIf(m -> m.conversationId().equals(c.id()));
            ps.remove(user);
            UserId other = c.pair().counterpartOf(user);
            var o = ps.get(other);
            if (o == null) {
                conversations.remove(c.id());
                participants.remove(c.id());
                continue;
            }
            ps.put(other, new Participant(c.id(), other, null, 0, o.hasSent(), true));
            conversations.put(
                    c.id(), new Conversation(c.id(), c.pair(), c.initiator(), c.createdAt(), c.lastMessageAt(), null));
            result.add(new Tombstone(c.id(), other));
        }
        settings.remove(user);
        return result;
    }

    @Override
    public int purgeMessages(Instant cutoff, int limit) {
        var old = messages.values().stream()
                .filter(m -> !m.createdAt().isAfter(cutoff))
                .limit(limit)
                .toList();
        old.forEach(m -> messages.remove(m.id()));
        return old.size();
    }

    @Override
    public int purgeConversations(Instant cutoff, int limit) {
        var old = conversations.values().stream()
                .filter(c -> !c.lastMessageAt().isAfter(cutoff))
                .limit(limit)
                .toList();
        old.forEach(c -> {
            conversations.remove(c.id());
            participants.remove(c.id());
            messages.values().removeIf(m -> m.conversationId().equals(c.id()));
        });
        return old.size();
    }

    @Override
    public void save(UserId user, ReceiveSetting receive, Instant now) {
        settings.put(user, receive);
    }

    @Override
    public Optional<Conversation> conversation(ConversationId id) {
        return Optional.ofNullable(conversations.get(id));
    }

    @Override
    public Optional<Conversation> conversationBetween(ConversationPair pair) {
        return conversations.values().stream()
                .filter(c -> c.pair().equals(pair))
                .findFirst();
    }

    @Override
    public Optional<Participant> participant(ConversationId id, UserId user) {
        return Optional.ofNullable(participants.getOrDefault(id, Map.of()).get(user));
    }

    @Override
    public List<Conversation> conversations(UserId user, Instant cutoff, @Nullable ListCursor before, int limit) {
        return conversations.values().stream()
                .filter(c -> participants.get(c.id()).containsKey(user))
                .filter(c -> c.lastMessageAt().isAfter(cutoff))
                .filter(c -> before == null
                        || c.lastMessageAt().isBefore(before.lastMessageAt())
                        || (c.lastMessageAt().equals(before.lastMessageAt())
                                && before.id().isAfter(c.id())))
                .sorted(Comparator.comparing(Conversation::lastMessageAt)
                        .thenComparing(c -> c.id().value())
                        .reversed())
                .limit(limit)
                .toList();
    }

    @Override
    public long unreadConversations(UserId user, Instant cutoff) {
        return conversations.values().stream()
                .filter(c -> c.lastMessageAt().isAfter(cutoff))
                .map(c -> participants.get(c.id()).get(user))
                .filter(p -> p != null && p.unreadCount() > 0)
                .count();
    }

    @Override
    public List<Message> thread(ConversationId id, Instant cutoff, @Nullable Message before, int limit) {
        return messages.values().stream()
                .filter(m -> m.conversationId().equals(id) && m.createdAt().isAfter(cutoff))
                .filter(m -> before == null || NEWEST.compare(m, before) > 0)
                .sorted(NEWEST)
                .limit(limit)
                .toList();
    }

    @Override
    public Optional<Message> message(MessageId id) {
        return Optional.ofNullable(messages.get(id));
    }

    @Override
    public Optional<Message> sentWithClientId(UserId sender, UUID clientId) {
        return messages.values().stream()
                .filter(m -> m.senderId().equals(sender) && clientId.equals(m.clientId()))
                .findFirst();
    }

    @Override
    public boolean invitedSince(UserId sender, ConversationId conversation, Instant since) {
        return messages.values().stream()
                .anyMatch(m -> m.senderId().equals(sender)
                        && m.conversationId().equals(conversation)
                        && m.kind() == MessageKind.GATHERING_INVITE
                        && m.createdAt().isAfter(since));
    }

    @Override
    public boolean invitationExists(String gatheringId, ConversationId conversation) {
        return messages.values().stream()
                .anyMatch(m -> gatheringId.equals(m.gatheringId())
                        && m.conversationId().equals(conversation));
    }

    @Override
    public List<Message> redactInvitations(String gatheringId) {
        var matches = messages.values().stream()
                .filter(m -> gatheringId.equals(m.gatheringId()))
                .toList();
        for (var m : matches)
            messages.put(
                    m.id(),
                    new Message(
                            m.id(),
                            m.conversationId(),
                            m.senderId(),
                            MessageBody.stored(""),
                            m.clientId(),
                            false,
                            m.createdAt(),
                            m.kind(),
                            m.gatheringId()));
        return matches;
    }

    @Override
    public ReceiveSetting setting(UserId user) {
        return settings.getOrDefault(user, ReceiveSetting.EVERYONE);
    }

    @Override
    public int countedConversations(UserId sender, Instant since) {
        return (int) messages.values().stream()
                .filter(m -> m.senderId().equals(sender)
                        && m.countsTowardQuota()
                        && m.createdAt().isAfter(since))
                .map(Message::conversationId)
                .distinct()
                .count();
    }

    @Override
    public boolean counted(UserId sender, ConversationId conversation, Instant since) {
        return messages.values().stream()
                .anyMatch(m -> m.senderId().equals(sender)
                        && m.conversationId().equals(conversation)
                        && m.countsTowardQuota()
                        && m.createdAt().isAfter(since));
    }
}
