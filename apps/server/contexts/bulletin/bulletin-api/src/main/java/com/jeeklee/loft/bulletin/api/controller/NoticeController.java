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
    private final NoticeQueries queries;
    private final NoticeReaderService readers;

    @Override
    public NoticeListResponse listNotices(Principal principal) {
        return NoticeListResponse.of(queries.list(NoticeIds.viewer(principal)));
    }

    @Override
    public void markNoticesSeen(Principal principal) {
        readers.seen(NoticeIds.viewer(principal));
    }
}
