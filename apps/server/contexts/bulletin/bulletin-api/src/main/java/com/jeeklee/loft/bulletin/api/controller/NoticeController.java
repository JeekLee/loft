package com.jeeklee.loft.bulletin.api.controller;

import com.jeeklee.loft.bulletin.api.api.NoticeApi;
import com.jeeklee.loft.bulletin.api.response.NoticeListResponse;
import com.jeeklee.loft.bulletin.application.service.NoticeQueries;
import com.jeeklee.loft.bulletin.application.service.NoticeReaderService;
import java.security.Principal;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class NoticeController implements NoticeApi {
    private final NoticeQueries noticeQueries;
    private final NoticeReaderService noticeReaderService;

    @Override
    public NoticeListResponse listNotices(Principal principal) {
        return NoticeListResponse.of(noticeQueries.list(NoticeIds.viewer(principal)));
    }

    @Override
    public void markNoticesSeen(Principal principal) {
        noticeReaderService.seen(NoticeIds.viewer(principal));
    }
}
