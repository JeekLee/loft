package com.jeeklee.loft.bulletin.application.service;

import com.jeeklee.loft.bulletin.application.dto.NoticeView;
import com.jeeklee.loft.bulletin.application.port.BulletinMembers.Author;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Converts adapter inputs before crossing the proxied transaction boundary (ADR-0038). */
@Service
@RequiredArgsConstructor
public class NoticeAdminQueries {
    private final NoticeAdminQueriesTransactions noticeAdminQueriesTransactions;

    public record AdminNotice(NoticeView notice, @Nullable Author author) {}

    public List<AdminNotice> listForCaller(String actor) {
        return list(NoticeIds.viewer(actor));
    }

    public List<AdminNotice> list(AuthorId actor) {
        return noticeAdminQueriesTransactions.list(actor);
    }
}
