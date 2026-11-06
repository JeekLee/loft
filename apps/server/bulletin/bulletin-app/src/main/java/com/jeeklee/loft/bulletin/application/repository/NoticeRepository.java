package com.jeeklee.loft.bulletin.application.repository;

import com.jeeklee.loft.bulletin.domain.model.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.Notice;
import com.jeeklee.loft.bulletin.domain.model.NoticeId;
import java.util.Optional;

public interface NoticeRepository {
    Optional<Notice> findById(NoticeId id);

    Notice save(Notice notice);

    void delete(Notice notice);

    void anonymize(AuthorId author);
}
