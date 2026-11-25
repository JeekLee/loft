package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.repository.StudioBanRepository;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class StudioBanService {

    private final StudioBanRepository studioBanRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public Optional<Instant> activeUntil(StudioId studio, MemberId member) {
        return studioBanRepository.until(studio, member).filter(until -> until.isAfter(clock.instant()));
    }

    @Transactional
    public Instant ban(StudioId studio, MemberId member, int minutes) {
        if (minutes != 10 && minutes != 30 && minutes != 60)
            throw ExceptionCreator.create(StudioErrorCode.INVALID_BAN_MINUTES);
        Instant until = clock.instant().plusSeconds(minutes * 60L);
        studioBanRepository.upsert(studio, member, until);
        return until;
    }

    @Transactional
    public void deleteStudio(StudioId studio) {
        studioBanRepository.deleteStudio(studio);
    }

    @Transactional
    public void deleteMember(MemberId member) {
        studioBanRepository.deleteMember(member);
    }
}
