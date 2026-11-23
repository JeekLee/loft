package com.jeeklee.loft.message.domain.policy;

import static com.jeeklee.loft.message.domain.exception.MessageErrorCode.*;
import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.message.domain.model.setting.ReceiveSetting;
import com.jeeklee.loft.message.domain.policy.MessagePolicy.Facts;
import com.jeeklee.loft.message.domain.policy.MessagePolicy.Quota;
import org.junit.jupiter.api.Test;

class MessagePolicyTest {
    private static final Quota FREE = new Quota(false, false, 0);

    /** Every check passes. */
    private static Facts ok() {
        return new Facts(true, true, false, false, false, ReceiveSetting.EVERYONE, false, FREE, false);
    }

    @Test
    void allowsWhenEveryCheckPasses() {
        assertThat(MessagePolicy.refusal(ok())).isEmpty();
    }

    @Test
    void eachCheckOnItsOwn() {
        Facts f = ok();
        assertThat(MessagePolicy.refusal(f.withBodyValid(false))).contains(INVALID_BODY);
        assertThat(MessagePolicy.refusal(f.withRecipientExists(false))).contains(RECIPIENT_NOT_FOUND);
        assertThat(MessagePolicy.refusal(f.withSelf(true))).contains(SELF);
        assertThat(MessagePolicy.refusal(f.withSenderBlockedRecipient(true))).contains(YOU_BLOCKED);
        assertThat(MessagePolicy.refusal(f.withRecipientBlockedSender(true))).contains(NOT_RECEIVING);
        assertThat(MessagePolicy.refusal(f.withSetting(ReceiveSetting.NOBODY))).contains(NOT_RECEIVING);
        assertThat(MessagePolicy.refusal(f.withSetting(ReceiveSetting.FRIENDS))).contains(FRIENDS_ONLY);
        assertThat(MessagePolicy.refusal(f.withQuota(new Quota(true, false, 20))))
                .contains(DAILY_QUOTA);
        assertThat(MessagePolicy.refusal(f.withRateExceeded(true))).contains(TOO_FAST);
    }

    @Test
    void theBlockIsNeverRevealedBehindNobody() {
        // "they blocked me" and "NOBODY" are the same answer, whatever else is true.
        Facts blocked = ok().withRecipientBlockedSender(true)
                .withSetting(ReceiveSetting.FRIENDS)
                .withFriends(true);
        Facts nobody = ok().withSetting(ReceiveSetting.NOBODY).withFriends(true);
        assertThat(MessagePolicy.refusal(blocked))
                .isEqualTo(MessagePolicy.refusal(nobody))
                .contains(NOT_RECEIVING);
    }

    @Test
    void friendsPassFriendsOnly() {
        assertThat(MessagePolicy.refusal(
                        ok().withSetting(ReceiveSetting.FRIENDS).withFriends(true)))
                .isEmpty();
    }

    @Test
    void quotaCountsOnlyANewCountingConversationBeyondTwenty() {
        assertThat(MessagePolicy.refusal(ok().withQuota(new Quota(true, false, 19))))
                .isEmpty();
        assertThat(MessagePolicy.refusal(ok().withQuota(new Quota(true, false, 20))))
                .contains(DAILY_QUOTA);
        // the same unanswered person again: already counted once
        assertThat(MessagePolicy.refusal(ok().withQuota(new Quota(true, true, 20))))
                .isEmpty();
        // a friend, or someone who answered: not counting
        assertThat(MessagePolicy.refusal(ok().withQuota(new Quota(false, false, 20))))
                .isEmpty();
    }

    @Test
    void firstFailureWinsInRulingOrder() {
        Facts everything = new Facts(
                false, false, true, true, true, ReceiveSetting.NOBODY, false, new Quota(true, false, 99), true);
        assertThat(MessagePolicy.refusal(everything)).contains(INVALID_BODY);
        Facts f = everything.withBodyValid(true);
        assertThat(MessagePolicy.refusal(f)).contains(RECIPIENT_NOT_FOUND);
        f = f.withRecipientExists(true);
        assertThat(MessagePolicy.refusal(f)).contains(SELF);
        f = f.withSelf(false);
        assertThat(MessagePolicy.refusal(f)).contains(YOU_BLOCKED);
        f = f.withSenderBlockedRecipient(false);
        assertThat(MessagePolicy.refusal(f)).contains(NOT_RECEIVING);
        f = f.withRecipientBlockedSender(false);
        assertThat(MessagePolicy.refusal(f)).contains(NOT_RECEIVING);
        f = f.withSetting(ReceiveSetting.FRIENDS);
        assertThat(MessagePolicy.refusal(f)).contains(FRIENDS_ONLY);
        f = f.withSetting(ReceiveSetting.EVERYONE);
        assertThat(MessagePolicy.refusal(f)).contains(DAILY_QUOTA);
        f = f.withQuota(FREE);
        assertThat(MessagePolicy.refusal(f)).contains(TOO_FAST);
        f = f.withRateExceeded(false);
        assertThat(MessagePolicy.refusal(f)).isEmpty();
    }
}
