package com.jeeklee.loft.bulletin.application.repository;

import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.reader.NoticeReader;

public interface NoticeReaderRepository {
    void save(NoticeReader reader);

    void delete(AuthorId user);
}
