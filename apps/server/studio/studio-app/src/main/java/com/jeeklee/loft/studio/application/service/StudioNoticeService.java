package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.event.StudioNoticeAcknowledged;
import com.jeeklee.loft.studio.application.repository.StudioNoticeRepository;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.NoticeId;
import com.jeeklee.loft.studio.domain.model.StudioNotice;
import java.time.Clock;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A user's allocation results (approved, rejected, revoked) until they acknowledge them (ruling R9). */
@Service
public class StudioNoticeService {

    private final StudioNoticeRepository notices;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    public StudioNoticeService(StudioNoticeRepository notices, Clock clock, ApplicationEventPublisher events) {
        this.notices = notices;
        this.clock = clock;
        this.events = events;
    }

    /** {@code member}'s unacknowledged notices, oldest first. */
    @Transactional(readOnly = true)
    public List<StudioNotice> notices(MemberId member) {
        return notices.findUnacked(member);
    }

    /**
     * Acknowledges one of {@code member}'s notices; acknowledging again is a no-op.
     *
     * @throws com.jeeklee.loft.shared.exception.NotFoundException {@code COM-404} for an unknown notice or one
     *     addressed to someone else (not told apart)
     */
    @Transactional
    public void ackNotice(MemberId member, NoticeId noticeId) {
        StudioNotice notice = notices.findById(noticeId)
                .filter(n -> n.recipient().equals(member))
                .orElseThrow(() -> ExceptionCreator.create(CommonErrorCode.NOT_FOUND));
        if (!notice.acked()) {
            notices.save(notice.ack(clock.instant()));
            events.publishEvent(new StudioNoticeAcknowledged(member, noticeId));
        }
    }
}
