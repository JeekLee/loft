package com.jeeklee.loft.bulletin.application.service;

import com.jeeklee.loft.bulletin.application.dao.NoticeDao;
import com.jeeklee.loft.bulletin.application.dto.NoticeView;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NoticeQueries {
    private final NoticeDao notices;

    public NoticeQueries(NoticeDao notices) {
        this.notices = notices;
    }

    @Transactional(readOnly = true)
    public NoticeList list(AuthorId user) {
        return new NoticeList(
                notices.latest(50), notices.anyCreatedAfter(notices.reader(user).lastSeenAt()));
    }

    public record NoticeList(List<NoticeView> notices, boolean unread) {}
}
