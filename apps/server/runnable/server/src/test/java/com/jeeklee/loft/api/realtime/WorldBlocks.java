package com.jeeklee.loft.api.realtime;
/** Legacy fixture types translated into the actual app service. */
class WorldBlocks extends com.jeeklee.loft.world.application.service.WorldBlocks {
    WorldBlocks(WorldRealtime world, Source source) {
        super(world.execution(), source);
    }

    public void onUserBlocked(com.jeeklee.loft.social.application.event.UserBlocked event) {
        blocked(event.blocker().toString(), event.blocked().toString());
    }

    public void onUserUnblocked(com.jeeklee.loft.social.application.event.UserUnblocked event) {
        unblocked(event.blocker().toString(), event.blocked().toString());
    }
}
