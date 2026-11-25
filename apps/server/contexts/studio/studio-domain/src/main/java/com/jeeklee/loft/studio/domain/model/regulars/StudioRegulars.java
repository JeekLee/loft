package com.jeeklee.loft.studio.domain.model.regulars;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import lombok.NonNull;

@CheckReturnValue
public record StudioRegulars(
        @NonNull StudioId studioId, @NonNull Map<MemberId, Instant> members) {
    public static final int MAX = 50;

    public StudioRegulars {
        members = Map.copyOf(members);
    }

    public StudioRegulars add(MemberId owner, MemberId member, Instant now) {
        if (owner.equals(member)) throw ExceptionCreator.create(StudioErrorCode.REGULAR_SELF);
        if (members.containsKey(member)) return this;
        if (members.size() >= MAX) throw ExceptionCreator.create(StudioErrorCode.REGULAR_CAP);
        var next = new HashMap<>(members);
        next.put(member, now);
        return new StudioRegulars(studioId, next);
    }

    public StudioRegulars remove(MemberId member) {
        var next = new HashMap<>(members);
        next.remove(member);
        return new StudioRegulars(studioId, next);
    }
}
