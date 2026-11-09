package com.jeeklee.loft.social.infrastructure.moderation;

import com.jeeklee.loft.moderation.application.service.BlockService;
import com.jeeklee.loft.moderation.domain.model.MemberId;
import com.jeeklee.loft.social.application.port.SocialBlocks;
import com.jeeklee.loft.social.domain.model.UserId;
import org.springframework.stereotype.Component;

@Component
class ModerationSocialBlocks implements SocialBlocks {
    private final BlockService blocks;

    ModerationSocialBlocks(BlockService blocks) {
        this.blocks = blocks;
    }

    public boolean eitherWay(UserId a, UserId b) {
        MemberId x = new MemberId(a.toString()), y = new MemberId(b.toString());
        return blocks.blockedIdsOf(x).contains(y) || blocks.blockedIdsOf(y).contains(x);
    }
}
