package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Parses boundary values before calling the proxied transactional StudioBanService. */
@Service
@RequiredArgsConstructor
public class StudioBanPresentationService {
    private final StudioBanService studioBanService;

    public Instant banMember(String studio, String member, int minutes) {
        return studioBanService.ban(new StudioId(studio), new MemberId(member), minutes);
    }
}
