package com.jeeklee.loft.message.infrastructure.moderation;

import com.jeeklee.loft.message.application.port.MessageBlocks;
import com.jeeklee.loft.message.domain.model.common.UserId;
import com.jeeklee.loft.moderation.application.dao.BlockDao;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import org.springframework.stereotype.Component;

@Component
class ModerationMessageBlocks implements MessageBlocks {
    private final BlockDao blocks;

    ModerationMessageBlocks(BlockDao blocks) {
        this.blocks = blocks;
    }

    @Override
    public boolean blocked(UserId blocker, UserId blocked) {
        return blocks.exists(new MemberId(blocker.toString()), new MemberId(blocked.toString()));
    }
}
