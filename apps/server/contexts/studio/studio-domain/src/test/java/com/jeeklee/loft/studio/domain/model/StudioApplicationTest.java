package com.jeeklee.loft.studio.domain.model;

import com.jeeklee.loft.studio.domain.model.application.ApplicationId;
import com.jeeklee.loft.studio.domain.model.application.ApplicationStatus;
import com.jeeklee.loft.studio.domain.model.application.StudioApplication;
import com.jeeklee.loft.studio.domain.model.common.Reason;
import com.jeeklee.loft.studio.domain.model.common.StudioIntro;
import com.jeeklee.loft.studio.domain.model.common.StudioName;

import static com.jeeklee.loft.studio.domain.StudioAssertions.assertFailsWith;
import static com.jeeklee.loft.studio.domain.model.StudioFixtures.ADMIN;
import static com.jeeklee.loft.studio.domain.model.StudioFixtures.ID;
import static com.jeeklee.loft.studio.domain.model.StudioFixtures.NOW;
import static com.jeeklee.loft.studio.domain.model.StudioFixtures.OWNER;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class StudioApplicationTest {

    private static final ApplicationId APP_ID = new ApplicationId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a60");
    private static final Instant LATER = NOW.plusSeconds(60);

    private static StudioApplication pending() {
        return StudioApplication.submit(APP_ID, OWNER, StudioName.of("루나의 방"), StudioIntro.of("소개"), NOW);
    }

    @Test
    void submitIsPending() {
        StudioApplication application = pending();
        assertThat(application.status()).isEqualTo(ApplicationStatus.PENDING);
        assertThat(application.submittedAt()).isEqualTo(NOW);
        assertThat(application.decidedAt()).isNull();
    }

    @Test
    void approveRecordsTheDecisionAndTheStudio() {
        StudioApplication approved = pending().approve(ADMIN, ID, LATER);
        assertThat(approved.status()).isEqualTo(ApplicationStatus.APPROVED);
        assertThat(approved.decidedBy()).isEqualTo(ADMIN);
        assertThat(approved.decidedAt()).isEqualTo(LATER);
        assertThat(approved.studioId()).isEqualTo(ID);
    }

    @Test
    void rejectRecordsTheReason() {
        StudioApplication rejected = pending().reject(ADMIN, Reason.of("이름이 부적절해요"), LATER);
        assertThat(rejected.status()).isEqualTo(ApplicationStatus.REJECTED);
        assertThat(rejected.rejectReason()).isEqualTo(Reason.of("이름이 부적절해요"));
        assertThat(rejected.studioId()).isNull();
    }

    @Test
    void onlyAPendingApplicationCanBeDecided() {
        StudioApplication approved = pending().approve(ADMIN, ID, LATER);
        StudioApplication rejected = pending().reject(ADMIN, Reason.of("x"), LATER);
        assertFailsWith(StudioErrorCode.INVALID_STATE, () -> approved.approve(ADMIN, ID, LATER));
        assertFailsWith(StudioErrorCode.INVALID_STATE, () -> approved.reject(ADMIN, Reason.of("x"), LATER));
        assertFailsWith(StudioErrorCode.INVALID_STATE, () -> rejected.approve(ADMIN, ID, LATER));
        assertFailsWith(StudioErrorCode.INVALID_STATE, () -> rejected.reject(ADMIN, Reason.of("x"), LATER));
    }
}
