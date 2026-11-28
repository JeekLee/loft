package com.jeeklee.loft.world.api.internal;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.*;
import org.jspecify.annotations.Nullable;

/** Published world facts and the temporary FIFO frame bridge used by unmigrated realtime adapters. */
public interface WorldAccess {
    String worldId();

    String hallFloor();

    Optional<Space> spaceOf(String user);

    Set<String> members(Space at);

    Set<String> connections(Space at);

    Optional<String> roomOf(String user);

    CompletableFuture<Map<String, Location>> locate(Set<String> users);

    void direct(String connection, byte[] frame);

    int toUser(String user, byte[] frame);

    void toAll(byte[] frame);

    void onBaseline(BiConsumer<String, String> handler);

    void onStage(Consumer<Stage> handler);

    record Space(@Nullable String studioId) {}

    record Performing(int floor, int slot) {}

    record Location(
            String floor,
            @Nullable String room,
            int x,
            int y,
            boolean connected,
            boolean away,
            @Nullable Performing performing) {}

    record Stage(String kind, String studioId, String itemId, String performer) {}
}
