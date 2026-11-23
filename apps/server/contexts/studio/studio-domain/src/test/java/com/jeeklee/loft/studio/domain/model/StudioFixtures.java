package com.jeeklee.loft.studio.domain.model;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.StudioIntro;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;

import java.time.Instant;

final class StudioFixtures {

    static final Instant NOW = Instant.parse("2026-11-05T10:00:00Z");
    static final MemberId OWNER = new MemberId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b");
    static final MemberId ADMIN = new MemberId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5c");
    static final StudioId ID = new StudioId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5d");

    private StudioFixtures() {}

    static Studio allocated() {
        return Studio.allocate(ID, FloorSlot.of(2, 1), StudioName.of("루나의 방"), StudioIntro.of("소개"), OWNER, NOW);
    }
}
