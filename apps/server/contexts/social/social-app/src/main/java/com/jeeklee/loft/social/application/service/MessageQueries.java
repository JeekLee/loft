package com.jeeklee.loft.social.application.service;

import static com.jeeklee.loft.social.domain.exception.MessageErrorCode.*;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.social.application.dao.*;
import com.jeeklee.loft.social.application.dto.ConversationSummary;
import com.jeeklee.loft.social.application.dto.Counterpart;
import com.jeeklee.loft.social.application.dto.ListCursor;
import com.jeeklee.loft.social.application.dto.MessageItem;
import com.jeeklee.loft.social.application.dto.Recipient;
import com.jeeklee.loft.social.application.port.SocialMembers;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.conversation.Conversation;
import com.jeeklee.loft.social.domain.model.conversation.ConversationId;
import com.jeeklee.loft.social.domain.model.conversation.ConversationPair;
import com.jeeklee.loft.social.domain.model.conversation.Participant;
import com.jeeklee.loft.social.domain.model.message.Message;
import com.jeeklee.loft.social.domain.model.message.MessageId;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The caller's own conversations, threads and recipient lookups (ruling R10). Everything older than 90 days is hidden. */
@Service
@RequiredArgsConstructor
public class MessageQueries {

    @Transactional(readOnly = true)
    public ConversationPage conversationsForCaller(String user, @Nullable String before, @Nullable String limit) {
        return conversations(UserId.of(user), before, limit);
    }

    @Transactional(readOnly = true)
    public ThreadPage threadForCaller(
            String user, @Nullable String id, @Nullable String before, @Nullable String limit) {
        return thread(UserId.of(user), id, before, limit);
    }

    @Transactional(readOnly = true)
    public WithUser withUserForCaller(String user, @Nullable String userId) {
        return withUser(UserId.of(user), userId);
    }

    @Transactional(readOnly = true)
    public Recipient recipientForCaller(String user, @Nullable String handle) {
        return recipient(UserId.of(user), handle);
    }

    private final MessageDao messageDao;
    private final MessageViews messageViews;
    private final SocialMembers socialMembers;
    private final MessageRateLimits messageRateLimits;

    public record ConversationPage(
            List<ConversationSummary> items,
            long unreadConversations,
            @Nullable String nextBefore) {}

    public record ThreadPage(
            ConversationSummary conversation,
            List<MessageItem> items,
            @Nullable String counterpartReadUpTo,
            @Nullable String nextBefore) {}

    public record WithUser(@Nullable ConversationSummary conversation, Recipient counterpart) {}

    @Transactional(readOnly = true)
    public ConversationPage conversations(UserId user, @Nullable String before, @Nullable String limit) {
        int size = limit(limit, 20);
        ListCursor cursor = before == null ? null : decode(before);
        Instant cutoff = messageViews.cutoff();
        var found = messageDao.conversations(user, cutoff, cursor, size + 1);
        boolean more = found.size() > size;
        var visible = found.subList(0, Math.min(size, found.size()));
        return new ConversationPage(
                visible.stream().map(c -> messageViews.summary(user, c)).toList(),
                messageDao.unreadConversations(user, cutoff),
                more ? encode(visible.getLast()) : null);
    }

    @Transactional(readOnly = true)
    public ThreadPage thread(
            UserId user, @Nullable String conversationId, @Nullable String before, @Nullable String limit) {
        Conversation conversation = participating(user, conversationId);
        int size = limit(limit, 30);
        Message cursor = null;
        if (before != null)
            cursor = MessageId.parse(before)
                    .flatMap(messageDao::message)
                    .filter(m -> m.conversationId().equals(conversation.id()))
                    .orElseThrow(() -> ExceptionCreator.create(INVALID_REQUEST));
        var found = messageDao.thread(conversation.id(), messageViews.cutoff(), cursor, size + 1);
        boolean more = found.size() > size;
        var visible = found.subList(0, Math.min(size, found.size()));
        UserId other = conversation.pair().counterpartOf(user);
        String readUpTo = messageDao
                .participant(conversation.id(), other)
                .map(Participant::lastReadMessageId)
                .map(MessageId::value)
                .orElse(null);
        return new ThreadPage(
                messageViews.summary(user, conversation),
                visible.stream().map(MessageItem::of).toList(),
                readUpTo,
                more ? visible.getLast().id().value() : null);
    }

    /** Opening a conversation from the popover or the people menu: it may not exist yet (the first send creates it). */
    @Transactional(readOnly = true)
    public WithUser withUser(UserId user, @Nullable String userId) {
        UserId other;
        try {
            if (userId == null) throw new IllegalArgumentException();
            UUID parsed = UUID.fromString(userId);
            if (!parsed.toString().equals(userId)) throw new IllegalArgumentException();
            other = new UserId(parsed);
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(INVALID_REQUEST);
        }
        if (other.equals(user)) throw ExceptionCreator.create(SELF);
        Instant cutoff = messageViews.cutoff();
        var conversation = messageDao
                .conversationBetween(ConversationPair.of(user, other))
                .filter(c -> c.lastMessageAt().isAfter(cutoff))
                .filter(c -> messageDao.participant(c.id(), user).isPresent());
        if (conversation.isPresent()) {
            var summary = messageViews.summary(user, conversation.get());
            return new WithUser(summary, new Recipient(summary.counterpart(), summary.canSend(), summary.refusal()));
        }
        Counterpart counterpart = messageViews.counterpart(user, other, false);
        if (counterpart.deleted()) throw ExceptionCreator.create(RECIPIENT_NOT_FOUND);
        return new WithUser(null, messageViews.recipient(user, counterpart, null));
    }

    /** Exact {@code 이름#1234} only, never a list (no enumeration); 30 lookups per minute (ruling R9). */
    @Transactional(readOnly = true)
    public Recipient recipient(UserId user, @Nullable String handle) {
        var wait = messageRateLimits.tryLookup(user);
        if (wait.isPresent()) throw ExceptionCreator.tooManyRequests(TOO_FAST, wait.get());
        if (handle == null || handle.isBlank()) throw ExceptionCreator.create(INVALID_REQUEST);
        UserId found;
        try {
            found = socialMembers.resolve(null, handle).orElseThrow(() -> ExceptionCreator.create(RECIPIENT_NOT_FOUND));
        } catch (SocialMembers.InvalidHandle e) {
            throw ExceptionCreator.create(INVALID_REQUEST);
        }
        if (found.equals(user)) throw ExceptionCreator.create(SELF);
        Counterpart counterpart = messageViews.counterpart(user, found, false);
        // Ruling R33: a found person may already share a conversation with me (its quota state counts).
        var conversation = messageDao
                .conversationBetween(ConversationPair.of(user, found))
                .filter(c -> messageDao.participant(c.id(), user).isPresent())
                .orElse(null);
        return messageViews.recipient(user, counterpart, conversation);
    }

    private Conversation participating(UserId user, @Nullable String conversationId) {
        return ConversationId.parse(conversationId)
                .flatMap(messageDao::conversation)
                .filter(c -> messageDao.participant(c.id(), user).isPresent())
                .orElseThrow(() -> ExceptionCreator.create(CONVERSATION_NOT_FOUND));
    }

    private static int limit(@Nullable String limit, int fallback) {
        if (limit == null) return fallback;
        try {
            int value = Integer.parseInt(limit);
            if (value < 1 || value > 50) throw new NumberFormatException();
            return value;
        } catch (NumberFormatException e) {
            throw ExceptionCreator.create(INVALID_REQUEST);
        }
    }

    /** Opaque to clients: base64url of "epochMicros:conversationId". */
    static String encode(Conversation c) {
        Instant at = c.lastMessageAt();
        long micros = Math.addExact(Math.multiplyExact(at.getEpochSecond(), 1_000_000L), at.getNano() / 1_000);
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString((micros + ":" + c.id().value()).getBytes(StandardCharsets.UTF_8));
    }

    static ListCursor decode(String cursor) {
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            int colon = raw.indexOf(':');
            long micros = Long.parseLong(raw.substring(0, colon));
            Instant at = Instant.EPOCH.plus(Duration.of(micros, java.time.temporal.ChronoUnit.MICROS));
            return new ListCursor(at, new ConversationId(raw.substring(colon + 1)));
        } catch (RuntimeException e) {
            throw ExceptionCreator.create(INVALID_REQUEST);
        }
    }
}
