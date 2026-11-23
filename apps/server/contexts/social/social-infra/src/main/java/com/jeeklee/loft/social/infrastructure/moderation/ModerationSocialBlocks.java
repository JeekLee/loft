package com.jeeklee.loft.social.infrastructure.moderation;

import com.jeeklee.loft.moderation.application.dao.BlockDao;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.social.application.port.SocialBlocks;
import com.jeeklee.loft.social.domain.model.common.UserId;
import org.springframework.stereotype.Component;

@Component
class ModerationSocialBlocks implements SocialBlocks {
    private final BlockDao blocks;

    ModerationSocialBlocks(BlockDao blocks) {
        this.blocks = blocks;
    }

    public boolean eitherWay(UserId a, UserId b) {
        MemberId x = new MemberId(a.toString()), y = new MemberId(b.toString());
        return blocks.existsEitherWay(x, y);
    }
}
