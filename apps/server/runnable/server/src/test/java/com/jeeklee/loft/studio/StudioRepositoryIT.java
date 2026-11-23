package com.jeeklee.loft.studio;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.StudioIntro;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.domain.model.studio.StudioKind;
import com.jeeklee.loft.studio.domain.model.studio.StudioStatus;
import com.jeeklee.loft.support.IntegrationTest;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Only the known unique indexes become client errors (review S2 I1): a violation of any other constraint is a
 * bug (mapper or domain drifted from the schema) and must surface as such, not as a 409.
 */
@IntegrationTest
class StudioRepositoryIT {

    private static final Instant NOW = Instant.parse("2026-11-05T10:00:00Z");

    @Autowired
    StudioRepository studios;

    @Test
    void aSecondActiveStudioOfOneOwnerIsStu008() {
        MemberId owner = member();
        studios.save(studio(FloorSlot.of(2, 1), owner));
        assertFails(
                StudioErrorCode.ALREADY_HAS_STUDIO_OR_APPLICATION,
                () -> studios.save(studio(FloorSlot.of(2, 2), owner)));
    }

    @Test
    void aSecondActiveStudioInOneSlotIsCom409() {
        studios.save(studio(FloorSlot.of(2, 1), member()));
        assertFails(CommonErrorCode.CONFLICT, () -> studios.save(studio(FloorSlot.of(2, 1), member())));
    }

    @Test
    void anyOtherConstraintViolationIsNotTranslated() {
        // REVOKED without ended_at breaks studio_ended_ck: the domain record allows it, the schema does not.
        Studio broken = new Studio(
                new StudioId(UUID.randomUUID().toString()),
                StudioKind.ALLOCATED,
                FloorSlot.of(2, 3),
                StudioName.of("깨진 방"),
                StudioIntro.of(""),
                member(),
                null,
                0,
                StudioStatus.REVOKED,
                NOW,
                null,
                null);

        assertThatThrownBy(() -> studios.save(broken))
                .isInstanceOf(DataIntegrityViolationException.class)
                .isNotInstanceOf(AbstractException.class)
                .hasMessageContaining("studio_ended_ck");
    }

    private static Studio studio(FloorSlot location, MemberId owner) {
        return Studio.allocate(
                new StudioId(UUID.randomUUID().toString()),
                location,
                StudioName.of("방"),
                StudioIntro.of(""),
                owner,
                NOW);
    }

    private static MemberId member() {
        return new MemberId(UUID.randomUUID().toString());
    }

    private static void assertFails(com.jeeklee.loft.shared.exception.ErrorCode code, Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(code);
    }
}
