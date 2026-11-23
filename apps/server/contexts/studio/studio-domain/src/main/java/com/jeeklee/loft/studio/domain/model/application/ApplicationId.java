package com.jeeklee.loft.studio.domain.model.application;

import com.jeeklee.loft.shared.id.Uuids;

/** Identity of a {@link StudioApplication}: a UUID v7 string. */
public record ApplicationId(String value) {

    public ApplicationId {
        value = Uuids.canonical(value, "ApplicationId");
    }

    @Override
    public String toString() {
        return value;
    }
}
