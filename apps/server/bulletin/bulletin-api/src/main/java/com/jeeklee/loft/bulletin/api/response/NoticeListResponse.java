package com.jeeklee.loft.bulletin.api.response;

import com.jeeklee.loft.bulletin.application.service.NoticeQueries.NoticeList;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(
        name = "NoticeList",
        requiredProperties = {"notices", "unread"})
public record NoticeListResponse(List<NoticeResponse> notices, boolean unread) {
    public static NoticeListResponse of(NoticeList list) {
        return new NoticeListResponse(
                list.notices().stream().map(NoticeResponse::of).toList(), list.unread());
    }
}
