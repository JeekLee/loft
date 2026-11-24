package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.StudioDesign;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import org.springframework.stereotype.Service;

/** Keeps the local cooldown monitor outside the transaction, including its commit callbacks. */
@Service
public class StudioDesignService {
    private final StudioDesignTransactions transactions;

    public StudioDesignService(StudioDesignTransactions transactions) {
        this.transactions = transactions;
    }

    public synchronized StudioDesign change(MemberId owner, StudioDesign design) {
        return transactions.change(owner, design);
    }

    /** Authorization uses the existing DB-backed /api/admin security chain. */
    public synchronized StudioDesign changeAsAdmin(StudioId id, StudioDesign design) {
        return transactions.changeAsAdmin(id, design);
    }
}
