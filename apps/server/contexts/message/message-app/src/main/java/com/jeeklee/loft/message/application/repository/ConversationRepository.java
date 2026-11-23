package com.jeeklee.loft.message.application.repository;

import com.jeeklee.loft.message.domain.model.common.UserId;
import com.jeeklee.loft.message.domain.model.conversation.Conversation;
import com.jeeklee.loft.message.domain.model.conversation.ConversationId;
import com.jeeklee.loft.message.domain.model.conversation.ConversationPair;
import com.jeeklee.loft.message.domain.model.conversation.Participant;
import com.jeeklee.loft.message.domain.model.message.Message;
import com.jeeklee.loft.message.domain.model.message.MessageId;

import java.time.Instant;
import java.util.*;

/** The conversation aggregate: its participants and messages. */
public interface ConversationRepository {
    /**
     * Per-user transaction locks (until commit), taken in one exact order whatever the order of {@code users}. A send
     * takes both people's locks, so one sender's quota/clientId checks see committed state and a send cannot interleave
     * with either person's account deletion ({@link #forget} takes the deleted user's lock first).
     */
    void lockUsers(Collection<UserId> users);

    /**
     * The pair's conversation, locked until commit ({@code for update}, so the purge's {@code skip locked} passes it
     * by), created with both participant rows when absent. Race-safe on the pair's unique key: the insert does nothing
     * when another transaction created it first, and the row is read back. A conversation the purge deleted meanwhile
     * is simply created afresh.
     */
    Conversation getOrCreate(ConversationPair pair, UserId initiator, ConversationId newId, Instant now);

    /**
     * Stores {@code message} and, in the same transaction, makes it the conversation's last message, adds one to the
     * recipient's unread count (unless the message sorts at or behind the recipient's read cursor) and marks the sender
     * {@code has_sent}. When the conversation had gone quiet past {@code cutoff}, both unread counts are recounted
     * exactly (invisible old messages no longer count).
     */
    void append(Message message, UserId recipient, Instant cutoff);

    /**
     * Moves {@code reader}'s cursor to {@code upTo} unless it already is at or past it (never back), then recounts the
     * unread count exactly: the counterpart's visible messages after the cursor. Returns the participant afterwards.
     */
    Participant markRead(ConversationId id, UserId reader, MessageId upTo, Instant cutoff);

    /** Redacts invitation bodies, locking conversation rows before message rows. Returns changed conversations. */
    List<Message> redactInvitations(String gatheringId);

    record Tombstone(ConversationId conversationId, UserId counterpart) {}

    /**
     * Account deletion (ruling R13): takes {@code user}'s lock first (waits for that user's in-flight sends and sends
     * to them), then deletes every message of {@code user}'s conversations, {@code user}'s participant
     * rows; the counterpart keeps an empty conversation marked {@code counterpart_deleted} with nothing unread.
     * Conversations nobody is left in are deleted, and so is {@code user}'s receive setting. Returns the tombstones left behind.
     */
    List<Tombstone> forget(UserId user);

    /** Deletes up to {@code limit} messages created at or before {@code cutoff}; recounts unread where it removed any. */
    int purgeMessages(Instant cutoff, int limit);

    /** Deletes up to {@code limit} conversations whose last message is at or before {@code cutoff} (tombstones too). */
    int purgeConversations(Instant cutoff, int limit);
}
