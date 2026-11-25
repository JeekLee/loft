package com.jeeklee.loft.bulletin.api.controller;

import com.jeeklee.loft.bulletin.api.api.AdminNoticeApi;
import com.jeeklee.loft.bulletin.api.request.NoticeRequest;
import com.jeeklee.loft.bulletin.api.response.AdminNoticeResponse;
import com.jeeklee.loft.bulletin.api.response.NoticeResponse;
import com.jeeklee.loft.bulletin.application.service.NoticeAdminQueries;
import com.jeeklee.loft.bulletin.application.service.NoticeAdminService;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.shared.support.security.annotation.RequireAuthority;
import com.jeeklee.loft.shared.support.security.enums.Authority;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

@RequireAuthority(Authority.ADMIN)
@RestController
@RequiredArgsConstructor
public class AdminNoticeController implements AdminNoticeApi {
    private final NoticeAdminService noticeAdminService;
    private final NoticeAdminQueries noticeAdminQueries;

    @Override
    public List<AdminNoticeResponse> listAdminNotices(@CurrentUserId String callerId) {
        return noticeAdminQueries.list(NoticeIds.viewer(callerId)).stream()
                .map(AdminNoticeResponse::of)
                .toList();
    }

    @Override
    public NoticeResponse createNotice(@CurrentUserId String callerId, NoticeRequest r) {
        return NoticeResponse.of(
                noticeAdminService.create(NoticeIds.viewer(callerId), r.title(), r.body(), r.pinned()));
    }

    @Override
    public NoticeResponse editNotice(@CurrentUserId String callerId, String id, NoticeRequest r) {
        return NoticeResponse.of(noticeAdminService.edit(
                NoticeIds.viewer(callerId), NoticeIds.parse(id), r.title(), r.body(), r.pinned()));
    }

    @Override
    public void deleteNotice(@CurrentUserId String callerId, String id) {
        noticeAdminService.delete(NoticeIds.viewer(callerId), NoticeIds.parse(id));
    }
}
