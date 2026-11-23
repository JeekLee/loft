package com.jeeklee.loft.message.domain.policy;

import static com.jeeklee.loft.message.domain.exception.MessageErrorCode.*;

import com.jeeklee.loft.message.domain.exception.MessageErrorCode;
import com.jeeklee.loft.message.domain.model.setting.ReceiveSetting;
import java.util.Objects;
import java.util.Optional;

/**
 * The send checks (ruling R7), pure: given the facts, the first failing check in this order wins — body (MSG-001),
 * recipient missing or deleted (MSG-002), self (MSG-003), the sender blocked the recipient (MSG-006), the recipient
 * blocked the sender or receives from nobody (MSG-004, the same answer so the block is never revealed), friends only
 * and not friends (MSG-005), daily non-friend quota (MSG-007, ruling R8), per-minute rate (MSG-008, ruling R9).
 */
public final class MessagePolicy {
    /** Distinct counting conversations allowed per rolling 24 h (ruling R8). */
    public static final int DAILY_QUOTA_CONVERSATIONS = 20;

    private MessagePolicy() {}

    /**
     * Ruling R8's facts. {@code wouldCount}: the recipient is not a friend and has never sent in this conversation.
     * {@code alreadyCounted}: this conversation already holds one of the sender's counting messages of the last 24 h
     * (several messages to one unanswered person count once). {@code countedConversations}: the sender's distinct
     * counting conversations of the last 24 h.
     */
    public record Quota(boolean wouldCount, boolean alreadyCounted, int countedConversations) {
        boolean exceeded() {
            return wouldCount && !alreadyCounted && countedConversations >= DAILY_QUOTA_CONVERSATIONS;
        }
    }

    public record Facts(
            boolean bodyValid,
            boolean recipientExists,
            boolean self,
            boolean senderBlockedRecipient,
            boolean recipientBlockedSender,
            ReceiveSetting recipientSetting,
            boolean friends,
            Quota quota,
            boolean rateExceeded) {
        public Facts {
            Objects.requireNonNull(recipientSetting);
            Objects.requireNonNull(quota);
        }

        public Facts withBodyValid(boolean v) {
            return new Facts(
                    v,
                    recipientExists,
                    self,
                    senderBlockedRecipient,
                    recipientBlockedSender,
                    recipientSetting,
                    friends,
                    quota,
                    rateExceeded);
        }

        public Facts withRecipientExists(boolean v) {
            return new Facts(
                    bodyValid,
                    v,
                    self,
                    senderBlockedRecipient,
                    recipientBlockedSender,
                    recipientSetting,
                    friends,
                    quota,
                    rateExceeded);
        }

        public Facts withSelf(boolean v) {
            return new Facts(
                    bodyValid,
                    recipientExists,
                    v,
                    senderBlockedRecipient,
                    recipientBlockedSender,
                    recipientSetting,
                    friends,
                    quota,
                    rateExceeded);
        }

        public Facts withSenderBlockedRecipient(boolean v) {
            return new Facts(
                    bodyValid,
                    recipientExists,
                    self,
                    v,
                    recipientBlockedSender,
                    recipientSetting,
                    friends,
                    quota,
                    rateExceeded);
        }

        public Facts withRecipientBlockedSender(boolean v) {
            return new Facts(
                    bodyValid,
                    recipientExists,
                    self,
                    senderBlockedRecipient,
                    v,
                    recipientSetting,
                    friends,
                    quota,
                    rateExceeded);
        }

        public Facts withSetting(ReceiveSetting v) {
            return new Facts(
                    bodyValid,
                    recipientExists,
                    self,
                    senderBlockedRecipient,
                    recipientBlockedSender,
                    v,
                    friends,
                    quota,
                    rateExceeded);
        }

        public Facts withFriends(boolean v) {
            return new Facts(
                    bodyValid,
                    recipientExists,
                    self,
                    senderBlockedRecipient,
                    recipientBlockedSender,
                    recipientSetting,
                    v,
                    quota,
                    rateExceeded);
        }

        public Facts withQuota(Quota v) {
            return new Facts(
                    bodyValid,
                    recipientExists,
                    self,
                    senderBlockedRecipient,
                    recipientBlockedSender,
                    recipientSetting,
                    friends,
                    v,
                    rateExceeded);
        }

        public Facts withRateExceeded(boolean v) {
            return new Facts(
                    bodyValid,
                    recipientExists,
                    self,
                    senderBlockedRecipient,
                    recipientBlockedSender,
                    recipientSetting,
                    friends,
                    quota,
                    v);
        }
    }

    /** Empty when the send is allowed, else the first refusal in ruling R7's order. */
    public static Optional<MessageErrorCode> refusal(Facts f) {
        if (!f.bodyValid()) return Optional.of(INVALID_BODY);
        if (!f.recipientExists()) return Optional.of(RECIPIENT_NOT_FOUND);
        if (f.self()) return Optional.of(SELF);
        if (f.senderBlockedRecipient()) return Optional.of(YOU_BLOCKED);
        if (f.recipientBlockedSender() || f.recipientSetting() == ReceiveSetting.NOBODY)
            return Optional.of(NOT_RECEIVING);
        if (f.recipientSetting() == ReceiveSetting.FRIENDS && !f.friends()) return Optional.of(FRIENDS_ONLY);
        if (f.quota().exceeded()) return Optional.of(DAILY_QUOTA);
        if (f.rateExceeded()) return Optional.of(TOO_FAST);
        return Optional.empty();
    }
}
