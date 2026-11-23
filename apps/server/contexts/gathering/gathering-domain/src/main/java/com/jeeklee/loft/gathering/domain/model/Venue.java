package com.jeeklee.loft.gathering.domain.model;

public sealed interface Venue permits StudioVenue, HallVenue {
    String key();
}
