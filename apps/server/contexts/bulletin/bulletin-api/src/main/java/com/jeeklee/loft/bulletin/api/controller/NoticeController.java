package com.jeeklee.loft.bulletin.api.controller;

import com.jeeklee.loft.bulletin.api.api.NoticeApi;
import com.jeeklee.loft.bulletin.api.response.NoticeListResponse;
import com.jeeklee.loft.bulletin.application.service.NoticeQueries;
import com.jeeklee.loft.bulletin.application.service.NoticeReaderService;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class NoticeController implements NoticeApi {
    private final NoticeQueries noticeQueries;
    private final NoticeReaderService noticeReaderService;

    @Override
    public NoticeListResponse listNotices(@CurrentUserId String callerId) {
        return NoticeListResponse.of(noticeQueries.list(NoticeIds.viewer(callerId)));
    }

    @Override
    public void markNoticesSeen(@CurrentUserId String callerId) {
        noticeReaderService.seen(NoticeIds.viewer(callerId));
    }
}
