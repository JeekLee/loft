package com.jeeklee.loft.bulletin.application.service;

import com.jeeklee.loft.bulletin.application.dto.NoticeView;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Converts adapter inputs before crossing the proxied transaction boundary (ADR-0038). */
@Service
@RequiredArgsConstructor
public class NoticeQueries {
    private final NoticeQueriesTransactions noticeQueriesTransactions;

    public record NoticeList(List<NoticeView> notices, boolean unread) {}

    public NoticeList listForCaller(String user) {
        return list(NoticeIds.viewer(user));
    }

    public NoticeList list(AuthorId user) {
        return noticeQueriesTransactions.list(user);
    }
}
