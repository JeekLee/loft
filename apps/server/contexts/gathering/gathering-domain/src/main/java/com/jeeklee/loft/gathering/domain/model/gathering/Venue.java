package com.jeeklee.loft.gathering.domain.model.gathering;

public sealed interface Venue permits StudioVenue, HallVenue {
    String key();
}
