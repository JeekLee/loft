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
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NoticeAdminQueries {
    @Transactional(readOnly = true)
    public List<AdminNotice> listForCaller(String actor) {
        return list(NoticeIds.viewer(actor));
    }

    private final NoticeDao noticeDao;
    private final BulletinMembers bulletinMembers;

    @Transactional(readOnly = true)
    public List<AdminNotice> list(AuthorId actor) {
        if (!bulletinMembers.isAdmin(actor)) throw ExceptionCreator.create(CommonErrorCode.FORBIDDEN);
        var rows = noticeDao.all();
        var authors = bulletinMembers.authors(rows.stream()
                .map(NoticeView::author)
                .filter(Objects::nonNull)
                .map(AuthorId::new)
                .distinct()
                .toList());
        return rows.stream()
                .map(n -> new AdminNotice(n, n.author() == null ? null : authors.get(new AuthorId(n.author()))))
                .toList();
    }

    public record AdminNotice(NoticeView notice, @Nullable Author author) {}
}
