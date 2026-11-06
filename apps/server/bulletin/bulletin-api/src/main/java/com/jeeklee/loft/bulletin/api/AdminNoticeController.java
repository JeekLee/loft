package com.jeeklee.loft.bulletin.api;

import com.jeeklee.loft.bulletin.api.request.NoticeRequest;
import com.jeeklee.loft.bulletin.api.response.AdminNoticeResponse;
import com.jeeklee.loft.bulletin.api.response.NoticeResponse;
import com.jeeklee.loft.bulletin.application.service.NoticeAdminQueries;
import com.jeeklee.loft.bulletin.application.service.NoticeAdminService;
import java.security.Principal;
import java.util.List;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AdminNoticeController implements AdminNoticeApi {
    private final NoticeAdminService service;
    private final NoticeAdminQueries queries;

    public AdminNoticeController(NoticeAdminService service, NoticeAdminQueries queries) {
        this.service = service;
        this.queries = queries;
    }

    @Override
    public List<AdminNoticeResponse> listAdminNotices(Principal principal) {
        return queries.list(NoticeIds.viewer(principal)).stream()
                .map(AdminNoticeResponse::of)
                .toList();
    }

    @Override
    public NoticeResponse createNotice(Principal principal, NoticeRequest r) {
        return NoticeResponse.of(service.create(NoticeIds.viewer(principal), r.title(), r.body(), r.pinned()));
    }

    @Override
    public NoticeResponse editNotice(Principal principal, String id, NoticeRequest r) {
        return NoticeResponse.of(
                service.edit(NoticeIds.viewer(principal), NoticeIds.parse(id), r.title(), r.body(), r.pinned()));
    }

    @Override
    public void deleteNotice(Principal principal, String id) {
        service.delete(NoticeIds.viewer(principal), NoticeIds.parse(id));
    }
}
