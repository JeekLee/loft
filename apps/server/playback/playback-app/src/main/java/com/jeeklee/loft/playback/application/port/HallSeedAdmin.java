package com.jeeklee.loft.playback.application.port;

import com.jeeklee.loft.playback.application.service.Actor;
import java.util.Optional;

/** The configured bootstrap administrator, if they have registered. */
public interface HallSeedAdmin {
    Optional<Actor> find();
}
