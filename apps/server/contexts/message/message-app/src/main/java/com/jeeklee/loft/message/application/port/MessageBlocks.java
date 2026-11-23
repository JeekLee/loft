package com.jeeklee.loft.message.application.port;

import com.jeeklee.loft.message.domain.model.common.UserId;

/** Moderation's blocks, one direction: the send policy tells "I blocked them" (MSG-006) from "they blocked me". */
public interface MessageBlocks {
    boolean blocked(UserId blocker, UserId blocked);
}
