package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.event.StudioApplicationSubmitted;
import com.jeeklee.loft.studio.application.repository.StudioApplicationRepository;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.application.ApplicationId;
import com.jeeklee.loft.studio.domain.model.application.StudioApplication;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.StudioIntro;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import java.time.Clock;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** A user applies for a studio. There is no withdraw (ruling R8). */
@Service
public class StudioApplicationService {

    private final StudioApplicationRepository applications;
    private final StudioRepository studios;
    private final StudioIdGenerator ids;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public StudioApplicationService(
            StudioApplicationRepository applications,
            StudioRepository studios,
            StudioIdGenerator ids,
            ApplicationEventPublisher events,
            Clock clock) {
        this.applications = applications;
        this.studios = studios;
        this.ids = ids;
        this.events = events;
        this.clock = clock;
    }

    /**
     * Validates and stores a pending application; publishes {@link StudioApplicationSubmitted}.
     *
     * @throws com.jeeklee.loft.shared.exception.AbstractException {@code STU-009}/{@code STU-010} for a bad name or
     *     intro, {@code STU-008} when the user already owns an active studio or has a pending application
     */
    @Transactional
    public ApplicationId submit(MemberId applicant, String rawName, String rawIntro) {
        StudioName name = StudioName.of(rawName);
        StudioIntro intro = StudioIntro.of(rawIntro);
        if (studios.findActiveByOwner(applicant).isPresent()
                || applications.findPendingByApplicant(applicant).isPresent()) {
            throw ExceptionCreator.create(StudioErrorCode.ALREADY_HAS_STUDIO_OR_APPLICATION);
        }
        // A concurrent second submit passes the check above; the partial unique index turns it into STU-008.
        StudioApplication saved = applications.save(
                StudioApplication.submit(ids.nextApplicationId(), applicant, name, intro, clock.instant()));
        events.publishEvent(new StudioApplicationSubmitted(saved.id(), applicant, name));
        return saved.id();
    }

    /**
     * Deletes the pending application of a deleted account (TD-015, ruling R1): a REJECTED row would keep the
     * deleted user's text and look like an admin decision. Approved and rejected applications stay. Runs in its own
     * transaction because its caller is an after-commit listener of the account deletion.
     *
     * @return how many applications were deleted (0 or 1)
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int deletePendingOf(MemberId applicant) {
        return applications.deletePendingByApplicant(applicant);
    }
}
