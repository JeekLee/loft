package com.jeeklee.loft.social.application.dao;

import com.jeeklee.loft.social.application.dto.ListCursor;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.conversation.Conversation;
import com.jeeklee.loft.social.domain.model.conversation.ConversationId;
import com.jeeklee.loft.social.domain.model.conversation.ConversationPair;
import com.jeeklee.loft.social.domain.model.conversation.Participant;
import com.jeeklee.loft.social.domain.model.message.Message;
import com.jeeklee.loft.social.domain.model.message.MessageId;
import com.jeeklee.loft.social.domain.model.setting.ReceiveSetting;
import java.time.Instant;
import java.util.*;
import org.jspecify.annotations.Nullable;

/** Read-only message queries. {@code cutoff}: rows at or before it are older than 90 days and invisible. */
public interface MessageDao {
    Optional<Conversation> conversation(ConversationId id);

    Optional<Conversation> conversationBetween(ConversationPair pair);

    Optional<Participant> participant(ConversationId id, UserId user);

    /** {@code user}'s conversations with {@code lastMessageAt > cutoff}, newest first, after {@code before}. */
    List<Conversation> conversations(UserId user, Instant cutoff, @Nullable ListCursor before, int limit);

    /** {@code user}'s visible conversations with unread messages (the envelope badge). */
    long unreadConversations(UserId user, Instant cutoff);

    /** Newest first, created after {@code cutoff}, strictly older than {@code before}. */
    List<Message> thread(ConversationId id, Instant cutoff, @Nullable Message before, int limit);

    Optional<Message> message(MessageId id);

    Optional<Message> sentWithClientId(UserId sender, UUID clientId);

    boolean invitedSince(UserId sender, ConversationId conversation, Instant since);

    boolean invitationExists(String gatheringId, ConversationId conversation);

    ReceiveSetting setting(UserId user);

    /** Distinct conversations holding {@code sender}'s quota-counting messages created after {@code since}. */
    int countedConversations(UserId sender, Instant since);

    /** Whether {@code conversation} holds one of {@code sender}'s counting messages created after {@code since}. */
    boolean counted(UserId sender, ConversationId conversation, Instant since);
}
