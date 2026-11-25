package com.jeeklee.loft.bulletin.application.service;

import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.notice.NoticeId;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;

final class NoticeIds {
    private NoticeIds() {}

    static AuthorId viewer(String callerId) {
        return new AuthorId(callerId);
    }

    static NoticeId parse(String id) {
        try {
            return new NoticeId(id);
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(CommonErrorCode.NOT_FOUND, e);
        }
    }
}
