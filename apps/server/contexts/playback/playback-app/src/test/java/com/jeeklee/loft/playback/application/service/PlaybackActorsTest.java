package com.jeeklee.loft.playback.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.playback.application.dto.Actor;
import com.jeeklee.loft.playback.application.port.PlaybackMembers;
import com.jeeklee.loft.playback.application.port.PlaybackMembers.Member;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The caller as playback's use cases see them: today's name (ruling R17) and an admin flag both sources agree on. */
class PlaybackActorsTest {

    private static final MemberId LUNA = new MemberId("00000000-0000-7000-8000-000000000001");
    private static final MemberId BOSS = new MemberId("00000000-0000-7000-8000-000000000002");

    private final Map<MemberId, Member> stored = new HashMap<>();
    private final PlaybackMembers members = id -> Optional.ofNullable(stored.get(id));
    private final PlaybackActors actors = new PlaybackActors(members);

    @Test
    void theNameIsTheStoredDisplayNameNow() {
        stored.put(LUNA, new Member("루나", false));

        assertThat(actors.actor(LUNA, false)).isEqualTo(new Actor(LUNA, "루나", false));
    }

    @Test
    void anAdminNeedsTheSessionRoleAndTheStoredRole() {
        stored.put(BOSS, new Member("보스", true));
        stored.put(LUNA, new Member("루나", false));

        assertThat(actors.actor(BOSS, true).admin()).isTrue();
        // Demoted since login (KI-005): the session still says admin, the account does not.
        assertThat(actors.actor(LUNA, true).admin()).isFalse();
        // Promoted since login: needs a new login, like /api/admin/**.
        assertThat(actors.actor(BOSS, false).admin()).isFalse();
    }

    @Test
    void aVanishedAccountIs401() {
        assertThatThrownBy(() -> actors.actor(LUNA, false))
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(CommonErrorCode.UNAUTHENTICATED);
    }
}
