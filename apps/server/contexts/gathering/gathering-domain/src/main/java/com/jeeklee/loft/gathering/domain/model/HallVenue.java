package com.jeeklee.loft.gathering.domain.model;

public record HallVenue() implements Venue {
    @Override
    public String key() {
        return "hall";
    }
}
