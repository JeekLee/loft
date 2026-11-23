package com.jeeklee.loft.message.domain.model.conversation;

import com.jeeklee.loft.message.domain.model.common.UserId;

import java.util.Objects;

/**
 * The unordered pair a conversation belongs to, stored as (low, high). Ordered by the canonical string, which is
 * PostgreSQL's unsigned byte order for {@code uuid} (Java's {@code UUID.compareTo} is signed and would disagree with
 * the table's {@code check (user_low < user_high)}).
 */
public record ConversationPair(UserId low, UserId high) {
    public ConversationPair {
        Objects.requireNonNull(low);
        Objects.requireNonNull(high);
        if (low.toString().compareTo(high.toString()) >= 0) throw new IllegalArgumentException("low must be < high");
    }

    public static ConversationPair of(UserId a, UserId b) {
        int order = a.toString().compareTo(b.toString());
        if (order == 0) throw new IllegalArgumentException("a conversation needs two people");
        return order < 0 ? new ConversationPair(a, b) : new ConversationPair(b, a);
    }

    public boolean contains(UserId user) {
        return low.equals(user) || high.equals(user);
    }

    public UserId counterpartOf(UserId user) {
        if (low.equals(user)) return high;
        if (high.equals(user)) return low;
        throw new IllegalArgumentException("not in this conversation");
    }
}
