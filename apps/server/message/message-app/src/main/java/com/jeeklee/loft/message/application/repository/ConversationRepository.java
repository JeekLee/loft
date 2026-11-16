package com.jeeklee.loft.message.application.repository;

import com.jeeklee.loft.message.domain.model.*;
import java.time.Instant;
import java.util.*;

/** The conversation aggregate: its participants and messages. */
public interface ConversationRepository {
    /** Serializes one sender's sends until commit (quota and clientId checks see committed state). */
    void lockSender(UserId sender);

    /**
     * The pair's conversation, created with both participant rows when absent. Race-safe on the pair's unique key: the
     * insert does nothing when another transaction created it first, and the row is read back.
     */
    Conversation getOrCreate(ConversationPair pair, UserId initiator, ConversationId newId, Instant now);

    /**
     * Stores {@code message} and, in the same transaction, makes it the conversation's last message, adds one to the
     * recipient's unread count and marks the sender {@code has_sent}.
     */
    void append(Message message, UserId recipient);

    /**
     * Moves {@code reader}'s cursor to {@code upTo} unless it already is at or past it (never back), then recounts the
     * unread count exactly: the counterpart's visible messages after the cursor. Returns the participant afterwards.
     */
    Participant markRead(ConversationId id, UserId reader, MessageId upTo, Instant cutoff);

    record Tombstone(ConversationId conversationId, UserId counterpart) {}

    /**
     * Account deletion (ruling R13): deletes every message of {@code user}'s conversations, {@code user}'s participant
     * rows; the counterpart keeps an empty conversation marked {@code counterpart_deleted} with nothing unread.
     * Conversations nobody is left in are deleted, and so is {@code user}'s receive setting. Returns the tombstones left behind.
     */
    List<Tombstone> forget(UserId user);

    /** Deletes up to {@code limit} messages created at or before {@code cutoff}; recounts unread where it removed any. */
    int purgeMessages(Instant cutoff, int limit);

    /** Deletes up to {@code limit} conversations whose last message is at or before {@code cutoff} (tombstones too). */
    int purgeConversations(Instant cutoff, int limit);
}
