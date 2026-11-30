package com.jeeklee.loft.world.api.internal;

import com.jeeklee.loft.world.application.dto.WorldInput;
import com.jeeklee.loft.world.application.port.WorldWireDelivery;
import com.jeeklee.loft.world.application.service.WorldFacade;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class WorldPlaybackAdapter implements WorldPlaybackAccess {
    private final WorldFacade worldFacade;
    private final WorldWireDelivery worldWireDelivery;

    @Override
    public @Nullable Target target(String user, String connection) {
        var fence = worldWireDelivery.fence(connection);
        if (fence == null) return null;
        String channel = worldFacade
                .spaceOf(user)
                .map(at -> at.studioId() == null ? "hall" : "studio:" + at.studioId())
                .orElse(null);
        if (channel != null
                && !java.util.Objects.equals(
                        channel.equals("hall") ? "floor:" + worldFacade.hallFloor() : channel, fence.scope()))
            return null;
        return new Target(user, connection, channel, fence.generation(), fence.epoch());
    }

    @Override
    public void direct(Target target, byte[] frame) {
        String channel = worldFacade
                .spaceOf(target.user())
                .map(at -> at.studioId() == null ? "hall" : "studio:" + at.studioId())
                .orElse(null);
        if (!java.util.Objects.equals(channel, target.channel())) return;
        if (channel != null
                && !worldFacade
                        .connections(new WorldInput.Space(channel.equals("hall") ? null : channel.substring(7)))
                        .contains(target.connection())) return;
        worldWireDelivery.direct(
                target.connection(),
                new WorldWireDelivery.Fence(target.generation(), target.epoch(), target.channel()),
                frame);
    }

    @Override
    public void begin(String studio, String item, String performer) {
        worldFacade.tell(new WorldInput.BeginStage(studio, item, performer));
    }

    @Override
    public void end(String studio, String item) {
        worldFacade.tell(new WorldInput.EndStage(studio, item));
    }

    @Override
    public void sign(String studio, String sign) {
        worldFacade.tell(new WorldInput.SetStudioSign(studio, sign));
    }
}
