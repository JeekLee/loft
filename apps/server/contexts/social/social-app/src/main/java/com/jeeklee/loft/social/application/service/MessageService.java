package com.jeeklee.loft.social.application.service;

import static com.jeeklee.loft.social.domain.exception.MessageErrorCode.*;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.social.application.dao.MessageDao;
import com.jeeklee.loft.social.application.dto.ConversationSummary;
import com.jeeklee.loft.social.application.dto.MessageItem;
import com.jeeklee.loft.social.application.event.*;
import com.jeeklee.loft.social.application.repository.ConversationRepository;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.conversation.Conversation;
import com.jeeklee.loft.social.domain.model.conversation.ConversationId;
import com.jeeklee.loft.social.domain.model.conversation.ConversationPair;
import com.jeeklee.loft.social.domain.model.conversation.Participant;
import com.jeeklee.loft.social.domain.model.message.Message;
import com.jeeklee.loft.social.domain.model.message.MessageBody;
import com.jeeklee.loft.social.domain.model.message.MessageId;
import com.jeeklee.loft.social.domain.policy.MessagePolicy;
import java.time.Clock;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Sending and reading (rulings R7–R11). */
@Service
@RequiredArgsConstructor
public class MessageService {

    @Transactional
    public Sent sendForCaller(
            String sender, @Nullable String recipientId, @Nullable String body, @Nullable String clientId) {
        return send(UserId.of(sender), recipientId, body, clientId);
    }

    @Transactional
    public ReadResult readForCaller(String reader, @Nullable String conversationId, @Nullable String upTo) {
        return read(UserId.of(reader), conversationId, upTo);
    }

    private final ConversationRepository conversationRepository;
    private final MessageDao messageDao;
    private final MessageViews messageViews;
    private final MessageChanges messageChanges;
    private final MessageRateLimits messageRateLimits;
    private final MessageIds messageIds;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final Clock clock;

    public record Sent(MessageItem message, ConversationSummary conversation) {}

    public record ReadResult(long unreadConversations, ConversationSummary conversation) {}

    /**
     * One transaction: replay check, ruling R7 (first failure wins), get-or-create the conversation, store, publish
     * {@link MessageSent}; both sides get a push after commit. The same (sender, clientId) again returns the stored
     * message without checks, event or push — only for the same recipient and text, else 409 MSG-010.
     */
    @Transactional
    public Sent send(UserId sender, @Nullable String recipientId, @Nullable String body, @Nullable String clientId) {
        // Ruling R28: a coarse request budget in front of everything (refusals and replays cost a request too).
        var budget = messageRateLimits.trySendRequest(sender);
        if (budget.isPresent()) throw ExceptionCreator.tooManyRequests(TOO_FAST, budget.get());
        UserId recipient = new UserId(uuid(recipientId));
        UUID client = uuid(clientId);
        // Both people's locks, in the repository's one order (no deadlock between A→B and B→A); account deletion takes
        // the same lock.
        conversationRepository.lockUsers(List.of(sender, recipient));
        // Re-checked under the locks: a sender deleted meanwhile (its cleanup already ran) never writes again.
        if (!messageViews.exists(sender)) throw ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED);
        Optional<MessageBody> text = MessageBody.parse(body);
        Optional<Message> replay = messageDao.sentWithClientId(sender, client);
        if (replay.isPresent()) {
            Message stored = replay.get();
            Conversation c = messageDao.conversation(stored.conversationId()).orElseThrow();
            boolean same = c.pair().contains(recipient)
                    && !recipient.equals(sender)
                    && text.map(t -> t.equals(stored.body())).orElse(false);
            if (!same) throw ExceptionCreator.create(CLIENT_ID_REUSED);
            return new Sent(MessageItem.of(stored), messageViews.summary(sender, c));
        }
        if (text.isEmpty()) throw ExceptionCreator.create(INVALID_BODY);
        ConversationPair pair = sender.equals(recipient) ? null : ConversationPair.of(sender, recipient);
        Conversation existing =
                pair == null ? null : messageDao.conversationBetween(pair).orElse(null);
        MessagePolicy.Facts facts = messageViews.facts(sender, recipient, existing);
        var refusal = MessagePolicy.refusal(facts);
        if (refusal.isPresent()) throw ExceptionCreator.create(refusal.get());
        // The rate is ruling R7's last check: only a send that passed everything else takes a permit.
        var wait = messageRateLimits.trySend(sender);
        if (wait.isPresent()) throw ExceptionCreator.tooManyRequests(TOO_FAST, wait.get());

        var stamp = messageIds.next();
        Conversation conversation = conversationRepository.getOrCreate(
                Objects.requireNonNull(pair), sender, messageIds.conversation(), stamp.at());
        Message message = new Message(
                messageIds.message(stamp),
                conversation.id(),
                sender,
                text.get(),
                client,
                facts.quota().wouldCount(),
                stamp.at());
        conversationRepository.append(message, recipient, messageViews.cutoff());
        applicationEventPublisher.publishEvent(new MessageSent(
                message.id().value(),
                conversation.id().value(),
                sender.value(),
                recipient.value(),
                message.preview(),
                message.createdAt()));
        messageChanges.sent(conversation.id(), message.id());
        Conversation stored = messageDao.conversation(conversation.id()).orElseThrow();
        return new Sent(MessageItem.of(message), messageViews.summary(sender, stored));
    }

    /** Ruling R10 read-up-to: never moves back; recounts exactly; {@link ConversationRead} once per request. */
    @Transactional
    public ReadResult read(UserId reader, @Nullable String conversationId, @Nullable String upTo) {
        Conversation conversation = participating(reader, conversationId);
        MessageId target = MessageId.parse(upTo)
                .flatMap(messageDao::message)
                .filter(m -> m.conversationId().equals(conversation.id()))
                .map(Message::id)
                .orElseThrow(() -> ExceptionCreator.create(INVALID_REQUEST));
        Participant before = messageDao.participant(conversation.id(), reader).orElseThrow();
        Participant after = conversationRepository.markRead(conversation.id(), reader, target, messageViews.cutoff());
        UserId counterpart = conversation.pair().counterpartOf(reader);
        applicationEventPublisher.publishEvent(new ConversationRead(
                conversation.id().value(),
                reader.value(),
                counterpart.value(),
                Objects.requireNonNull(after.lastReadMessageId()).value(),
                after.unreadCount() == 0));
        if (!Objects.equals(before.lastReadMessageId(), after.lastReadMessageId())
                || before.unreadCount() != after.unreadCount()) messageChanges.read(conversation.id());
        return new ReadResult(
                messageDao.unreadConversations(reader, messageViews.cutoff()),
                messageViews.summary(reader, conversation));
    }

    /** The conversation, if {@code user} is in it; else MSG-009 (the same for unknown ids: existence is not revealed). */
    Conversation participating(UserId user, @Nullable String conversationId) {
        return ConversationId.parse(conversationId)
                .flatMap(messageDao::conversation)
                .filter(c -> messageDao.participant(c.id(), user).isPresent())
                .orElseThrow(() -> ExceptionCreator.create(CONVERSATION_NOT_FOUND));
    }

    private static UUID uuid(@Nullable String value) {
        try {
            if (value == null) throw new IllegalArgumentException();
            UUID parsed = UUID.fromString(value);
            if (!parsed.toString().equals(value)) throw new IllegalArgumentException();
            return parsed;
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(INVALID_REQUEST);
        }
    }
}
