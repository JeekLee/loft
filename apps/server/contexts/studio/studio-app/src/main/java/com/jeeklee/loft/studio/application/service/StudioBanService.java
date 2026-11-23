package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.repository.StudioBanRepository;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudioBanService {
    private final StudioBanRepository bans;
    private final Clock clock;

    public StudioBanService(StudioBanRepository bans, Clock clock) {
        this.bans = bans;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Optional<Instant> activeUntil(StudioId studio, MemberId member) {
        return bans.until(studio, member).filter(until -> until.isAfter(clock.instant()));
    }

    @Transactional
    public Instant ban(StudioId studio, MemberId member, int minutes) {
        if (minutes != 10 && minutes != 30 && minutes != 60)
            throw ExceptionCreator.create(StudioErrorCode.INVALID_BAN_MINUTES);
        Instant until = clock.instant().plusSeconds(minutes * 60L);
        bans.upsert(studio, member, until);
        return until;
    }

    @Transactional
    public void deleteStudio(StudioId studio) {
        bans.deleteStudio(studio);
    }

    @Transactional
    public void deleteMember(MemberId member) {
        bans.deleteMember(member);
    }
}
