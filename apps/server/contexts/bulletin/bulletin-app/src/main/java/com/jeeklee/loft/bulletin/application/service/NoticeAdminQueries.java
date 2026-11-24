package com.jeeklee.loft.bulletin.application.service;

import com.jeeklee.loft.bulletin.application.dao.NoticeDao;
import com.jeeklee.loft.bulletin.application.dto.NoticeView;
import com.jeeklee.loft.bulletin.application.port.BulletinMembers;
import com.jeeklee.loft.bulletin.application.port.BulletinMembers.Author;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NoticeAdminQueries {
    private final NoticeDao notices;
    private final BulletinMembers members;

    public NoticeAdminQueries(NoticeDao notices, BulletinMembers members) {
        this.notices = notices;
        this.members = members;
    }

    @Transactional(readOnly = true)
    public List<AdminNotice> list(AuthorId actor) {
        if (!members.isAdmin(actor)) throw ExceptionCreator.create(CommonErrorCode.FORBIDDEN);
        var rows = notices.all();
        var authors = members.authors(rows.stream()
                .map(NoticeView::author)
                .filter(Objects::nonNull)
                .distinct()
                .toList());
        return rows.stream()
                .map(n -> new AdminNotice(n, n.author() == null ? null : authors.get(n.author())))
                .toList();
    }

    public record AdminNotice(NoticeView notice, @Nullable Author author) {}
}
