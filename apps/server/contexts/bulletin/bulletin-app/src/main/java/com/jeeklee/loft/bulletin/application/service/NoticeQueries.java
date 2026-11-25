package com.jeeklee.loft.bulletin.application.service;

import com.jeeklee.loft.bulletin.application.dao.NoticeDao;
import com.jeeklee.loft.bulletin.application.dto.NoticeView;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NoticeQueries {
    @Transactional(readOnly = true)
    public NoticeList listForCaller(String user) {
        return list(NoticeIds.viewer(user));
    }

    private final NoticeDao noticeDao;

    @Transactional(readOnly = true)
    public NoticeList list(AuthorId user) {
        return new NoticeList(
                noticeDao.latest(50),
                noticeDao.anyCreatedAfter(noticeDao.reader(user).lastSeenAt()));
    }

    public record NoticeList(List<NoticeView> notices, boolean unread) {}
}
