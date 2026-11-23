package com.jeeklee.loft.message.infrastructure.social;

import com.jeeklee.loft.message.application.port.MessageBlocks;
import com.jeeklee.loft.message.domain.model.common.UserId;
import com.jeeklee.loft.social.application.dao.BlockDao;
import org.springframework.stereotype.Component;

@Component
class SocialMessageBlocks implements MessageBlocks {
    private final BlockDao blocks;

    SocialMessageBlocks(BlockDao blocks) {
        this.blocks = blocks;
    }

    @Override
    public boolean blocked(UserId blocker, UserId blocked) {
        return blocks.exists(
                com.jeeklee.loft.social.domain.model.common.UserId.of(blocker.toString()),
                com.jeeklee.loft.social.domain.model.common.UserId.of(blocked.toString()));
    }
}
