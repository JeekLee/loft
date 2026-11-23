package com.jeeklee.loft.social.application.port;

import com.jeeklee.loft.social.application.service.MessagesChange;
import com.jeeklee.loft.social.domain.model.common.UserId;

/**
 * Delivers one {@code MessagesChanged} to all of {@code user}'s connections (direct, seq 0). Called after commit only;
 * implementations queue and return, never throw for delivery problems, and drop everything while
 * {@code loft.features.messages} is off.
 */
public interface MessagePusher {
    void changed(UserId user, MessagesChange change);
}
