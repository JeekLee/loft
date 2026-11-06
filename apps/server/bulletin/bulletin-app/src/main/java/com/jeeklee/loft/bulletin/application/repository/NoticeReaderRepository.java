package com.jeeklee.loft.bulletin.application.repository;

import com.jeeklee.loft.bulletin.domain.model.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.NoticeReader;

public interface NoticeReaderRepository {
    void save(NoticeReader reader);

    void delete(AuthorId user);
}
