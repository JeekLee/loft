package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.dto.*;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.StudioDesign;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Keeps the local cooldown monitor outside the transaction, including its commit callbacks. */
@Service
@RequiredArgsConstructor
public class StudioDesignService {
    public String changeDesign(String owner, @org.jspecify.annotations.Nullable String design) {
        return change(StudioIds.member(owner), StudioDesign.of(design)).id();
    }

    public String changeDesignAsAdmin(String id, @org.jspecify.annotations.Nullable String design) {
        return changeAsAdmin(StudioIds.studio(id), StudioDesign.of(design)).id();
    }

    private final StudioDesignTransactions studioDesignTransactions;

    public synchronized StudioDesign change(MemberId owner, StudioDesign design) {
        return studioDesignTransactions.change(owner, design);
    }

    /** Authorization uses the existing DB-backed /api/admin security chain. */
    public synchronized StudioDesign changeAsAdmin(StudioId id, StudioDesign design) {
        return studioDesignTransactions.changeAsAdmin(id, design);
    }
}
