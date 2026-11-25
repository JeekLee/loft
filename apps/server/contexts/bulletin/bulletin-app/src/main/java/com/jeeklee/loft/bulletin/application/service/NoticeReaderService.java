package com.jeeklee.loft.bulletin.application.service;

import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Converts adapter inputs before crossing the proxied transaction boundary (ADR-0038). */
@Service
@RequiredArgsConstructor
public class NoticeReaderService {
    private final NoticeReaderTransactions noticeReaderTransactions;

    public void seenForCaller(String user) {
        seen(NoticeIds.viewer(user));
    }

    public void seen(AuthorId user) {
        noticeReaderTransactions.seen(user);
    }

    public void deleteUser(AuthorId user) {
        noticeReaderTransactions.deleteUser(user);
    }
}
