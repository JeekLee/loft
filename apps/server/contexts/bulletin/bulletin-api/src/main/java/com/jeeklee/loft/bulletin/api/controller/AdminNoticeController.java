package com.jeeklee.loft.bulletin.api.controller;

import com.jeeklee.loft.bulletin.api.api.AdminNoticeApi;
import com.jeeklee.loft.bulletin.api.request.NoticeRequest;
import com.jeeklee.loft.bulletin.api.response.AdminNoticeResponse;
import com.jeeklee.loft.bulletin.api.response.NoticeResponse;
import com.jeeklee.loft.bulletin.application.service.NoticeAdminQueries;
import com.jeeklee.loft.bulletin.application.service.NoticeAdminService;
import java.security.Principal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class AdminNoticeController implements AdminNoticeApi {
    private final NoticeAdminService noticeAdminService;
    private final NoticeAdminQueries noticeAdminQueries;

    @Override
    public List<AdminNoticeResponse> listAdminNotices(Principal principal) {
        return noticeAdminQueries.list(NoticeIds.viewer(principal)).stream()
                .map(AdminNoticeResponse::of)
                .toList();
    }

    @Override
    public NoticeResponse createNotice(Principal principal, NoticeRequest r) {
        return NoticeResponse.of(
                noticeAdminService.create(NoticeIds.viewer(principal), r.title(), r.body(), r.pinned()));
    }

    @Override
    public NoticeResponse editNotice(Principal principal, String id, NoticeRequest r) {
        return NoticeResponse.of(noticeAdminService.edit(
                NoticeIds.viewer(principal), NoticeIds.parse(id), r.title(), r.body(), r.pinned()));
    }

    @Override
    public void deleteNotice(Principal principal, String id) {
        noticeAdminService.delete(NoticeIds.viewer(principal), NoticeIds.parse(id));
    }
}
