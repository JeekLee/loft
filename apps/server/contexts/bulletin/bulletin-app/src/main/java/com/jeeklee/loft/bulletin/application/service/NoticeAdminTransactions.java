package com.jeeklee.loft.bulletin.application.service;

import com.jeeklee.loft.bulletin.application.dto.NoticeView;
import com.jeeklee.loft.bulletin.application.port.BulletinMembers;
import com.jeeklee.loft.bulletin.application.repository.NoticeRepository;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.notice.Notice;
import com.jeeklee.loft.bulletin.domain.model.notice.NoticeBody;
import com.jeeklee.loft.bulletin.domain.model.notice.NoticeId;
import com.jeeklee.loft.bulletin.domain.model.notice.NoticeTitle;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NoticeAdminTransactions {

    private final NoticeRepository noticeRepository;
    private final BulletinMembers bulletinMembers;
    private final NoticeIdGenerator noticeIdGenerator;
    private final Clock clock;

    @Transactional
    public NoticeView create(AuthorId actor, String title, String body, boolean pinned) {
        requireAdmin(actor);
        return NoticeView.of(noticeRepository.save(Notice.create(
                noticeIdGenerator.next(),
                NoticeTitle.of(title),
                NoticeBody.of(body),
                pinned,
                actor,
                clock.instant().truncatedTo(ChronoUnit.MICROS))));
    }

    @Transactional
    public NoticeView edit(AuthorId actor, NoticeId id, String title, String body, boolean pinned) {
        requireAdmin(actor);
        return NoticeView.of(noticeRepository.save(find(id).edit(
                        NoticeTitle.of(title),
                        NoticeBody.of(body),
                        pinned,
                        clock.instant().truncatedTo(ChronoUnit.MICROS))));
    }

    @Transactional
    public void delete(AuthorId actor, NoticeId id) {
        requireAdmin(actor);
        noticeRepository.delete(find(id));
    }

    private Notice find(NoticeId id) {
        return noticeRepository.findById(id).orElseThrow(() -> ExceptionCreator.create(CommonErrorCode.NOT_FOUND));
    }

    private void requireAdmin(AuthorId actor) {
        if (!bulletinMembers.isAdmin(actor)) throw ExceptionCreator.create(CommonErrorCode.FORBIDDEN);
    }
}
