package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.dto.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Parses boundary values before calling the proxied transactional StudioApplicationService. */
@Service
@RequiredArgsConstructor
public class StudioApplicationPresentationService {
    private final StudioApplicationService studioApplicationService;

    public String submitApplication(String owner, String name, String intro) {
        return studioApplicationService
                .submit(StudioIds.member(owner), name, intro)
                .value();
    }
}
