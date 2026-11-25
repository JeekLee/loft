package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.dto.*;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.FloorNumber;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Parses boundary values before calling the proxied transactional StudioQueries. */
@Service
@RequiredArgsConstructor
public class StudioQueryPresentationService {
    private final StudioQueries studioQueries;

    public List<StudioData> directoryData() {
        return studioQueries.directory().stream().map(StudioData::of).toList();
    }

    public List<Integer> floorNumbers() {
        return studioQueries.floors().stream().map(FloorNumber::value).toList();
    }

    public Optional<StudioData> ownedActiveData(String member) {
        return studioQueries.ownedActive(new MemberId(member)).map(StudioData::of);
    }

    public Optional<StudioData> activeData(String id) {
        return studioQueries.active(new StudioId(id)).map(StudioData::of);
    }

    public Optional<StudioData> recordedData(String id) {
        return studioQueries.recorded(new StudioId(id)).map(StudioData::of);
    }

    public MyStudioData myStudio(String owner) {
        return MyStudioData.of(studioQueries.mine(StudioIds.member(owner)));
    }

    public static boolean wellFormed(String id) {
        try {
            new StudioId(id);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
