package com.jeeklee.loft.studio.api.internal;

import com.jeeklee.loft.studio.application.service.StudioBanPresentationService;

@org.springframework.stereotype.Component
@lombok.RequiredArgsConstructor
public class StudioBanAccessAdapter implements StudioBanAccess {
    private final StudioBanPresentationService studioBanPresentationService;

    @Override
    public java.time.Instant banMember(String studio, String user, int minutes) {
        return studioBanPresentationService.banMember(studio, user, minutes);
    }
}
