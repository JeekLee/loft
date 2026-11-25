package com.jeeklee.loft.bulletin.application.service;

import com.jeeklee.loft.bulletin.application.dto.NoticeView;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.notice.NoticeId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Converts adapter inputs before crossing the proxied transaction boundary (ADR-0038). */
@Service
@RequiredArgsConstructor
public class NoticeAdminService {
    private final NoticeAdminTransactions noticeAdminTransactions;

    public NoticeView createForCaller(String actor, String title, String body, boolean pinned) {
        return create(NoticeIds.viewer(actor), title, body, pinned);
    }

    public NoticeView editForCaller(String actor, String id, String title, String body, boolean pinned) {
        return edit(NoticeIds.viewer(actor), NoticeIds.parse(id), title, body, pinned);
    }

    public void deleteForCaller(String actor, String id) {
        delete(NoticeIds.viewer(actor), NoticeIds.parse(id));
    }

    public NoticeView create(AuthorId actor, String title, String body, boolean pinned) {
        return noticeAdminTransactions.create(actor, title, body, pinned);
    }

    public NoticeView edit(AuthorId actor, NoticeId id, String title, String body, boolean pinned) {
        return noticeAdminTransactions.edit(actor, id, title, body, pinned);
    }

    public void delete(AuthorId actor, NoticeId id) {
        noticeAdminTransactions.delete(actor, id);
    }
}
