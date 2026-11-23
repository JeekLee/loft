package com.jeeklee.loft.social.domain.model;

import com.jeeklee.loft.social.domain.model.request.FriendRules;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;

class FriendRulesTest {
    @Test
    void mutualBeatsDisabledAndOutgoingCap() {
        assertThat(FriendRules.request(false, true, false, 0, 0, 50)).isEqualTo(FriendRules.Result.FRIENDS);
    }

    @Test
    void repeatedDeclinedRequestRemainsSent() {
        assertThat(FriendRules.request(true, false, false, 200, 200, 50)).isEqualTo(FriendRules.Result.SENT);
    }

    @Test
    void brandNewChecksToggleAndBothFriendLimits() {
        assertThatThrownBy(() -> FriendRules.request(false, false, false, 0, 0, 0))
                .hasMessageContaining("신청을 받지");
        assertThatThrownBy(() -> FriendRules.request(false, false, true, 0, 200, 0))
                .hasMessageContaining("200");
        assertThatThrownBy(() -> FriendRules.request(false, false, true, 0, 0, 50))
                .hasMessageContaining("50");
    }
}
