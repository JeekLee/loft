package com.jeeklee.loft.identity.domain.model.user;

import com.jeeklee.loft.shared.id.Uuids;
import lombok.NonNull;

/** Identity of a {@link User}: a UUID (v7 for new users) in lowercase canonical form; a string in JSON. */
public record UserId(@NonNull String value) {

    public UserId {
        value = Uuids.canonical(value, "UserId");
    }

    @Override
    public String toString() {
        return value;
    }
}
