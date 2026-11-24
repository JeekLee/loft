package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.repository.PlaybackChannelRepository;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transaction steps called through the injected proxy. Engine callbacks run under the caller's already-held
 * channel slot lock; this bean never acquires a memory lock. Returning includes transaction completion, so the
 * engine can install memory and publish while it still holds the slot.
 */
@Service
public class PlaybackChannelTransactions {
    private final PlaybackChannelRepository channels;

    public PlaybackChannelTransactions(PlaybackChannelRepository channels) {
        this.channels = channels;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public <T> T apply(Supplier<T> operation) {
        return operation.get();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public <T> T read(Supplier<T> operation) {
        return operation.get();
    }

    @Transactional(readOnly = true)
    public List<String> studioChannelsAfter(String after, int limit) {
        return channels.studioChannelsAfter(after, limit);
    }
}
