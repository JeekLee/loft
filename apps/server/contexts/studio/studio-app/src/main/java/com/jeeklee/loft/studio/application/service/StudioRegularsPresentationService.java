package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.dto.*;
import com.jeeklee.loft.studio.application.service.StudioRegularsService.Regular;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Parses boundary values before calling the proxied transactional StudioRegularsService. */
@Service
@RequiredArgsConstructor
public class StudioRegularsPresentationService {
    private final StudioRegularsService studioRegularsService;
    public static final int MAX_REGULARS = StudioRegularsService.MAX_REGULARS;

    public boolean isRegularMember(String id, String member) {
        return studioRegularsService.isRegular(StudioIds.studio(id), StudioIds.member(member));
    }

    public List<Regular> myRegulars(String owner) {
        return studioRegularsService.mine(StudioIds.member(owner));
    }

    public List<Regular> addRegular(String owner, @Nullable String nickname, @Nullable String userId) {
        return studioRegularsService.add(StudioIds.member(owner), nickname, userId);
    }

    public void removeRegular(String owner, String member) {
        MemberId id;
        try {
            id = new MemberId(member);
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(StudioErrorCode.INVALID_REGULAR);
        }
        studioRegularsService.remove(StudioIds.member(owner), id);
    }
}
