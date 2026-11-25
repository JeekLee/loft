package com.jeeklee.loft.bulletin.api.controller;

import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.notice.NoticeId;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.security.Principal;

final class NoticeIds {
    private NoticeIds() {}

    static AuthorId viewer(Principal p) {
        return new AuthorId(p.getName());
    }

    static NoticeId parse(String id) {
        try {
            return new NoticeId(id);
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(CommonErrorCode.NOT_FOUND, e);
        }
    }
}
