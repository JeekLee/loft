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
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Sending and reading (rulings R7–R11). */
@Service
public class MessageService {
    private final ConversationRepository conversations;
    private final MessageDao dao;
    private final MessageViews views;
    private final MessageChanges changes;
    private final MessageRateLimits limits;
    private final MessageIds ids;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public MessageService(
            ConversationRepository conversations,
            MessageDao dao,
            MessageViews views,
            MessageChanges changes,
            MessageRateLimits limits,
            MessageIds ids,
            ApplicationEventPublisher events,
            Clock clock) {
        this.conversations = conversations;
        this.dao = dao;
        this.views = views;
        this.changes = changes;
        this.limits = limits;
        this.ids = ids;
        this.events = events;
        this.clock = clock;
    }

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
        var budget = limits.trySendRequest(sender);
        if (budget.isPresent()) throw ExceptionCreator.tooManyRequests(TOO_FAST, budget.get());
        UserId recipient = new UserId(uuid(recipientId));
        UUID client = uuid(clientId);
        // Both people's locks, in the repository's one order (no deadlock between A→B and B→A); account deletion takes
        // the same lock.
        conversations.lockUsers(List.of(sender, recipient));
        // Re-checked under the locks: a sender deleted meanwhile (its cleanup already ran) never writes again.
        if (!views.exists(sender)) throw ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED);
        Optional<MessageBody> text = MessageBody.parse(body);
        Optional<Message> replay = dao.sentWithClientId(sender, client);
        if (replay.isPresent()) {
            Message stored = replay.get();
            Conversation c = dao.conversation(stored.conversationId()).orElseThrow();
            boolean same = c.pair().contains(recipient)
                    && !recipient.equals(sender)
                    && text.map(t -> t.equals(stored.body())).orElse(false);
            if (!same) throw ExceptionCreator.create(CLIENT_ID_REUSED);
            return new Sent(MessageItem.of(stored), views.summary(sender, c));
        }
        if (text.isEmpty()) throw ExceptionCreator.create(INVALID_BODY);
        ConversationPair pair = sender.equals(recipient) ? null : ConversationPair.of(sender, recipient);
        Conversation existing =
                pair == null ? null : dao.conversationBetween(pair).orElse(null);
        MessagePolicy.Facts facts = views.facts(sender, recipient, existing);
        var refusal = MessagePolicy.refusal(facts);
        if (refusal.isPresent()) throw ExceptionCreator.create(refusal.get());
        // The rate is ruling R7's last check: only a send that passed everything else takes a permit.
        var wait = limits.trySend(sender);
        if (wait.isPresent()) throw ExceptionCreator.tooManyRequests(TOO_FAST, wait.get());

        var stamp = ids.next();
        Conversation conversation =
                conversations.getOrCreate(Objects.requireNonNull(pair), sender, ids.conversation(), stamp.at());
        Message message = new Message(
                ids.message(stamp),
                conversation.id(),
                sender,
                text.get(),
                client,
                facts.quota().wouldCount(),
                stamp.at());
        conversations.append(message, recipient, views.cutoff());
        events.publishEvent(new MessageSent(
                message.id().value(),
                conversation.id().value(),
                sender.value(),
                recipient.value(),
                message.preview(),
                message.createdAt()));
        changes.sent(conversation.id(), message.id());
        Conversation stored = dao.conversation(conversation.id()).orElseThrow();
        return new Sent(MessageItem.of(message), views.summary(sender, stored));
    }

    /** Ruling R10 read-up-to: never moves back; recounts exactly; {@link ConversationRead} once per request. */
    @Transactional
    public ReadResult read(UserId reader, @Nullable String conversationId, @Nullable String upTo) {
        Conversation conversation = participating(reader, conversationId);
        MessageId target = MessageId.parse(upTo)
                .flatMap(dao::message)
                .filter(m -> m.conversationId().equals(conversation.id()))
                .map(Message::id)
                .orElseThrow(() -> ExceptionCreator.create(INVALID_REQUEST));
        Participant before = dao.participant(conversation.id(), reader).orElseThrow();
        Participant after = conversations.markRead(conversation.id(), reader, target, views.cutoff());
        UserId counterpart = conversation.pair().counterpartOf(reader);
        events.publishEvent(new ConversationRead(
                conversation.id().value(),
                reader.value(),
                counterpart.value(),
                Objects.requireNonNull(after.lastReadMessageId()).value(),
                after.unreadCount() == 0));
        if (!Objects.equals(before.lastReadMessageId(), after.lastReadMessageId())
                || before.unreadCount() != after.unreadCount()) changes.read(conversation.id());
        return new ReadResult(dao.unreadConversations(reader, views.cutoff()), views.summary(reader, conversation));
    }

    /** The conversation, if {@code user} is in it; else MSG-009 (the same for unknown ids: existence is not revealed). */
    Conversation participating(UserId user, @Nullable String conversationId) {
        return ConversationId.parse(conversationId)
                .flatMap(dao::conversation)
                .filter(c -> dao.participant(c.id(), user).isPresent())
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
