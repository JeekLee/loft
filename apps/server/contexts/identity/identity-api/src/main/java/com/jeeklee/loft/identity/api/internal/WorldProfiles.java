package com.jeeklee.loft.identity.api.internal;

import java.util.Optional;

public interface WorldProfiles {
    Optional<Profile> find(String id);

    record Profile(
            String name,
            String tag,
            String skin,
            String hairStyle,
            String hairColor,
            String outfit,
            String accessory) {}
}
