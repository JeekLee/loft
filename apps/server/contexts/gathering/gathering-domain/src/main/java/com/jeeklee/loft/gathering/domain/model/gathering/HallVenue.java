package com.jeeklee.loft.gathering.domain.model.gathering;

public record HallVenue() implements Venue {
    @Override
    public String key() {
        return "hall";
    }
}
