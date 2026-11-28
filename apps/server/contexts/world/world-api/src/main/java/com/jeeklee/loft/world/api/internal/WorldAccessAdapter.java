package com.jeeklee.loft.world.api.internal;

import com.jeeklee.loft.world.application.dto.WorldInput;
import com.jeeklee.loft.world.application.port.WorldWireDelivery;
import com.jeeklee.loft.world.application.service.WorldFacade;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class WorldAccessAdapter implements WorldAccess {
    private final WorldFacade worldFacade;
    private final WorldWireDelivery worldWireDelivery;

    @Override
    public String worldId() {
        return worldFacade.worldId();
    }

    @Override
    public String hallFloor() {
        return worldFacade.hallFloor();
    }

    @Override
    public Optional<Space> spaceOf(String user) {
        return worldFacade.spaceOf(user).map(at -> new Space(at.studioId()));
    }

    @Override
    public Set<String> members(Space at) {
        return worldFacade.members(new WorldInput.Space(at.studioId()));
    }

    @Override
    public Set<String> connections(Space at) {
        return worldFacade.connections(new WorldInput.Space(at.studioId()));
    }

    @Override
    public Optional<String> roomOf(String user) {
        return worldFacade.roomOf(user);
    }

    @Override
    public CompletableFuture<Map<String, Location>> locate(Set<String> users) {
        var answer = new CompletableFuture<Map<String, WorldInput.Location>>();
        worldFacade.tell(new WorldInput.Locate(users, answer));
        return answer.thenApply(found -> {
            var result = new HashMap<String, Location>();
            found.forEach((id, at) -> result.put(
                    id,
                    new Location(
                            at.floor(),
                            at.room(),
                            at.position().x(),
                            at.position().y(),
                            at.connected(),
                            at.away(),
                            at.performing() == null
                                    ? null
                                    : new Performing(
                                            at.performing().floor(),
                                            at.performing().slot()))));
            return Map.copyOf(result);
        });
    }

    @Override
    public void direct(String connection, byte[] frame) {
        worldWireDelivery.direct(connection, frame);
    }

    @Override
    public int toUser(String user, byte[] frame) {
        return worldWireDelivery.toUser(user, frame);
    }

    @Override
    public void toAll(byte[] frame) {
        worldWireDelivery.toAll(frame);
    }

    @Override
    public void onBaseline(BiConsumer<String, String> handler) {
        worldWireDelivery.onBaseline(handler);
    }

    @Override
    public void onStage(Consumer<Stage> handler) {
        worldWireDelivery.onStage(c -> handler.accept(new Stage(c.kind(), c.studioId(), c.itemId(), c.performer())));
    }
}
