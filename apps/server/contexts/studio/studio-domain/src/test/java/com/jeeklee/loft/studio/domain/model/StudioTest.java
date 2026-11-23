package com.jeeklee.loft.studio.domain.model;

import com.jeeklee.loft.studio.domain.model.common.StudioIntro;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.domain.model.studio.StudioKind;
import com.jeeklee.loft.studio.domain.model.studio.StudioStatus;

import static com.jeeklee.loft.studio.domain.StudioAssertions.assertFailsWith;
import static com.jeeklee.loft.studio.domain.model.StudioFixtures.ID;
import static com.jeeklee.loft.studio.domain.model.StudioFixtures.NOW;
import static com.jeeklee.loft.studio.domain.model.StudioFixtures.OWNER;
import static com.jeeklee.loft.studio.domain.model.StudioFixtures.allocated;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class StudioTest {

    private static final Instant LATER = NOW.plusSeconds(60);

    @Test
    void allocateMakesAnOpenAllocatedStudio() {
        Studio studio = allocated();

        assertThat(studio.kind()).isEqualTo(StudioKind.ALLOCATED);
        assertThat(studio.status()).isEqualTo(StudioStatus.ALLOCATED);
        assertThat(studio.active()).isTrue();
        assertThat(studio.owner()).isEqualTo(OWNER);
        assertThat(studio.locked()).isFalse();
        assertThat(studio.lockVersion()).isZero();
        assertThat(studio.allocatedAt()).isEqualTo(NOW);
    }

    @Test
    void allocateRefusesTheGroundFloor() {
        assertThatThrownBy(() ->
                        Studio.allocate(ID, FloorSlot.of(1, 1), StudioName.of("x"), StudioIntro.of(""), OWNER, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void lockAndUnlockBumpTheLockVersion() {
        Studio locked = allocated().lock("$2a$hash");
        assertThat(locked.locked()).isTrue();
        assertThat(locked.lockVersion()).isEqualTo(1);

        Studio changed = locked.lock("$2a$other");
        assertThat(changed.lockHash()).isEqualTo("$2a$other");
        assertThat(changed.lockVersion()).isEqualTo(2);

        Studio open = changed.unlock();
        assertThat(open.locked()).isFalse();
        assertThat(open.lockVersion()).isEqualTo(3);
    }

    @Test
    void unlockingAnOpenStudioChangesNothing() {
        Studio studio = allocated();
        assertThat(studio.unlock()).isEqualTo(studio);
    }

    @Test
    void renameKeepsEverythingElse() {
        Studio renamed = allocated().lock("$2a$hash").rename(StudioName.of("새 이름"));
        assertThat(renamed.name().value()).isEqualTo("새 이름");
        assertThat(renamed.locked()).isTrue();
        assertThat(renamed.lockVersion()).isEqualTo(1);
    }

    @Test
    void revokeAndReturnEndTheStudioAndClearTheLock() {
        Studio revoked = allocated().lock("$2a$hash").revoke(LATER);
        assertThat(revoked.status()).isEqualTo(StudioStatus.REVOKED);
        assertThat(revoked.active()).isFalse();
        assertThat(revoked.locked()).isFalse();
        assertThat(revoked.lockVersion()).isEqualTo(2);
        assertThat(revoked.endedAt()).isEqualTo(LATER);

        Studio returned = allocated().returnStudio(LATER);
        assertThat(returned.status()).isEqualTo(StudioStatus.RETURNED);
        assertThat(returned.lockVersion()).isEqualTo(1);
        assertThat(returned.owner()).isEqualTo(OWNER);
    }

    @Test
    void anEndedStudioRefusesEveryChange() {
        Studio revoked = allocated().revoke(LATER);
        assertFailsWith(StudioErrorCode.INVALID_STATE, () -> revoked.revoke(LATER));
        assertFailsWith(StudioErrorCode.INVALID_STATE, () -> revoked.returnStudio(LATER));
        assertFailsWith(StudioErrorCode.INVALID_STATE, () -> revoked.rename(StudioName.of("x")));
        assertFailsWith(StudioErrorCode.INVALID_STATE, () -> revoked.lock("$2a$hash"));
        assertFailsWith(StudioErrorCode.INVALID_STATE, revoked::unlock);
    }

    @Test
    void aPublicStudioCannotBeRevokedRenamedOrLocked() {
        Studio open = Studio.restore(
                StudioId.publicStudio(1),
                StudioKind.PUBLIC,
                FloorSlot.of(1, 1),
                StudioName.of("공개 작업실 1"),
                StudioIntro.of(""),
                null,
                null,
                0,
                StudioStatus.ALLOCATED,
                NOW,
                null,
                0L);
        assertThat(open.active()).isTrue();
        assertFailsWith(StudioErrorCode.INVALID_STATE, () -> open.revoke(LATER));
        assertFailsWith(StudioErrorCode.INVALID_STATE, () -> open.returnStudio(LATER));
        assertFailsWith(StudioErrorCode.INVALID_STATE, () -> open.rename(StudioName.of("x")));
        assertFailsWith(StudioErrorCode.INVALID_STATE, () -> open.lock("$2a$hash"));
    }

    @Test
    void toStringHidesTheLockHash() {
        assertThat(allocated().lock("$2a$10$secretsecret").toString()).doesNotContain("secretsecret");
    }
}
