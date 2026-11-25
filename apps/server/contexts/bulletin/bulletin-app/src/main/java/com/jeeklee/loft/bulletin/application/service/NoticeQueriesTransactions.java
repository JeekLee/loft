package com.jeeklee.loft.bulletin.application.service;

import com.jeeklee.loft.bulletin.application.dao.NoticeDao;
import com.jeeklee.loft.bulletin.application.service.NoticeQueries.*;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NoticeQueriesTransactions {

    private final NoticeDao noticeDao;

    @Transactional(readOnly = true)
    public NoticeList list(AuthorId user) {
        return new NoticeList(
                noticeDao.latest(50),
                noticeDao.anyCreatedAfter(noticeDao.reader(user).lastSeenAt()));
    }
}
