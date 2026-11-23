package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.EmoteKind;
import com.jeeklee.loft.protocol.v1.ListFloors;
import com.jeeklee.loft.protocol.v1.SendChat;
import com.jeeklee.loft.protocol.v1.SendEmote;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.protocol.v1.UseElevator;
import com.jeeklee.loft.protocol.v1.VoiceAudibleSet;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * M3 V5 end to end: real sockets, the real world actor, runtime and outbound queues, moderation's real block
 * endpoints, voice on ({@code loft.features.voice=true}, as in every IT). Same context as {@link WorldRealtimeIT}
 * (same profile and properties: no extra Spring context, KI-008), so it empties the world the same way after each
 * test. Positions on the framed hall (M2b): spawns (144,144) and (176,144), 32 px apart (heard); (48,112) and (240,144)
 * are 194.6 px apart (beyond the 192 px leave radius).
 */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = {"loft.world.capacity=3", "loft.world.grace=1s"})
class VoiceRealtimeIT {

    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Autowired
    WorldRuntime world;

    private final List<WorldSocketTestClient> clients = new ArrayList<>();
    private final Set<String> joined = ConcurrentHashMap.newKeySet();

    @AfterEach
    void emptyTheWorld() throws Exception {
        for (WorldSocketTestClient client : clients) {
            if (client.isOpen()) {
                client.close();
            }
        }
        joined.forEach(id -> world.tell(new WorldCommand.Leave(new ParticipantId(id))));
        WorldSocketTestClient probe = WorldSocketTestClient.connect(port, http().devLogin("probe@example.com", "프로브"));
        String probeId = probe.join().getSnapshot().getSelfUserId();
        await().atMost(Duration.ofSeconds(10))
                .pollInterval(Duration.ofMillis(600))
                .until(() -> {
                    probe.send(ClientMessage.newBuilder()
                            .setListFloors(ListFloors.getDefaultInstance())
                            .build());
                    ServerMessage reply = probe.next(m -> m.hasFloorList() || m.hasError());
                    return reply.hasFloorList()
                            && reply.getFloorList().getFloorsList().stream()
                                            .mapToInt(f -> f.getOnline())
                                            .sum()
                                    == 1;
                });
        probe.close();
        world.tell(new WorldCommand.Leave(new ParticipantId(probeId)));
    }

    @Test
    void twoPeopleNearEachOtherGetSymmetricSetsAndBothLoseThemWhenTheyMoveApart() throws Exception {
        WorldSocketTestClient luna = joined("luna@example.com", "루나");
        WorldSocketTestClient sol = joined("sol@example.com", "솔라");
        String lunaId = id("luna@example.com");
        String solId = id("sol@example.com");

        ServerMessage lunaHears = luna.next(m -> hears(m, solId));
        ServerMessage solHears = sol.next(m -> hears(m, lunaId));
        for (ServerMessage set : List.of(lunaHears, solHears)) {
            assertThat(set.getSeq()).isZero();
            assertThat(set.getScope().getWorldId()).isEqualTo("loft");
            assertThat(set.getScope().getFloorId()).isEqualTo("1");
            VoiceAudibleSet body = set.getVoiceAudibleSet();
            assertThat(body.getSameRoomParticipantIdsList()).isEmpty();
            assertThat(body.getFullGainRadiusPx()).isEqualTo(64);
            assertThat(body.getEnterRadiusPx()).isEqualTo(160);
            assertThat(body.getLeaveRadiusPx()).isEqualTo(192);
        }
        assertThat(lunaHears.getVoiceAudibleSet().getAudibleParticipantIdsList())
                .containsExactly(solId);
        assertThat(solHears.getVoiceAudibleSet().getAudibleParticipantIdsList()).containsExactly(lunaId);
        // 2b: each set reaches the wire after the Snapshot it belongs to.
        assertSetsFollowTheFirstSnapshot(luna);
        assertSetsFollowTheFirstSnapshot(sol);

        luna.walk(new int[][] {{112, 144}, {80, 144}, {80, 112}, {48, 112}});
        sol.walk(new int[][] {{208, 144}, {240, 144}});

        assertThat(luna.next(VoiceRealtimeIT::isEmptySet).getVoiceAudibleSet().getVersion())
                .isGreaterThan(lunaHears.getVoiceAudibleSet().getVersion());
        assertThat(sol.next(VoiceRealtimeIT::isEmptySet).getVoiceAudibleSet().getVersion())
                .isGreaterThan(solHears.getVoiceAudibleSet().getVersion());
    }

    @Test
    void aBlockedPairNeverHearsEachOtherAndTheBlockedSendersBubblesSkipOnlyTheBlocker() throws Exception {
        String lunaSession = http().devLogin("luna@example.com", "루나");
        String solSession = http().devLogin("sol@example.com", "솔라");
        String miaSession = http().devLogin("mia@example.com", "미아");
        String lunaId = id("luna@example.com");
        String solId = id("sol@example.com");
        String miaId = id("mia@example.com");
        assertThat(http().send("PUT", "/api/me/blocks/" + solId, lunaSession, null, true)
                        .statusCode())
                .isEqualTo(204);

        WorldSocketTestClient luna = joined(lunaSession);
        WorldSocketTestClient sol = joined(solSession);
        WorldSocketTestClient mia = joined(miaSession);

        // Everyone stands within a few tiles: mia hears both, the blocked pair only mia.
        mia.next(m -> hears(m, lunaId) && hears(m, solId));
        luna.next(m -> hears(m, miaId));
        sol.next(m -> hears(m, miaId));

        sol.send(ClientMessage.newBuilder()
                .setSendChat(SendChat.newBuilder().setText("안녕"))
                .build());
        sol.send(ClientMessage.newBuilder()
                .setSendEmote(SendEmote.newBuilder().setKind(EmoteKind.EMOTE_KIND_HEART))
                .build());
        ServerMessage bubble = mia.next(ServerMessage::hasChatBubble);
        assertThat(bubble.getSeq()).isZero();
        assertThat(bubble.getChatBubble().getUserId()).isEqualTo(solId);
        assertThat(mia.next(ServerMessage::hasEmote).getSeq()).isZero();
        luna.assertNothing(m -> m.hasChatBubble() || m.hasEmote(), 700);

        // The floor seq goes on without a gap for the blocker: the next state event is the next number.
        mia.walk(new int[][] {{144, 112}});
        luna.next(m -> m.hasPositionsBatch()
                && m.getPositionsBatch().getPositionsList().stream()
                        .anyMatch(p -> p.getUserId().equals(miaId)));

        assertNeverHears(luna, solId);
        assertNeverHears(sol, lunaId);
        assertGapFreeWithOneSnapshot(luna);
    }

    @Test
    void aBlockMadeInTheWorldDropsThePairAndItsBubblesAndAnUnblockBringsItBack() throws Exception {
        String lunaSession = http().devLogin("luna@example.com", "루나");
        WorldSocketTestClient luna = joined(lunaSession);
        WorldSocketTestClient sol = joined("sol@example.com", "솔라");
        String lunaId = id("luna@example.com");
        String solId = id("sol@example.com");
        luna.next(m -> hears(m, solId));
        sol.next(m -> hears(m, lunaId));

        assertThat(http().send("PUT", "/api/me/blocks/" + solId, lunaSession, null, true)
                        .statusCode())
                .isEqualTo(204);
        luna.next(VoiceRealtimeIT::isEmptySet);
        sol.next(VoiceRealtimeIT::isEmptySet);

        // The live block also reaches bubbles and emotes (AddBlock → the actor leaves luna out of the recipients):
        // sol still gets their own, luna gets neither, and luna's floor seq has no gap and no resync.
        sol.send(ClientMessage.newBuilder()
                .setSendChat(SendChat.newBuilder().setText("안녕"))
                .build());
        sol.send(ClientMessage.newBuilder()
                .setSendEmote(SendEmote.newBuilder().setKind(EmoteKind.EMOTE_KIND_HEART))
                .build());
        assertThat(sol.next(ServerMessage::hasChatBubble).getSeq()).isZero();
        sol.next(ServerMessage::hasEmote);
        luna.assertNothing(m -> m.hasChatBubble() || m.hasEmote(), 700);
        assertGapFreeWithOneSnapshot(luna);

        assertThat(http().send("DELETE", "/api/me/blocks/" + solId, lunaSession, null, true)
                        .statusCode())
                .isEqualTo(204);
        luna.next(m -> hears(m, solId));
        sol.next(m -> hears(m, lunaId));
    }

    @Test
    void aClosedSocketLeavesTheOthersSetsAtTheNextCycleNotAtTheEndOfTheGrace() throws Exception {
        WorldSocketTestClient luna = joined("luna@example.com", "루나");
        WorldSocketTestClient sol = joined("sol@example.com", "솔라");
        String solId = id("sol@example.com");
        luna.next(m -> hears(m, solId));

        sol.close();

        luna.next(VoiceRealtimeIT::isEmptySet);
        ServerMessage left = luna.next(ServerMessage::hasPresenceLeft); // the 1 s grace ends after the set dropped sol
        assertThat(left.getPresenceLeft().getUserId()).isEqualTo(solId);
    }

    @Test
    void afterAnElevatorRideTheNewFloorsSetFollowsFloorChanged() throws Exception {
        WorldSocketTestClient luna = joined("luna@example.com", "루나");
        luna.next(ServerMessage::hasVoiceAudibleSet); // the fresh, empty set after joining

        luna.walk(new int[][] {{112, 144}, {80, 144}, {80, 112}});
        luna.send(ClientMessage.newBuilder()
                .setUseElevator(UseElevator.newBuilder().setFloorId("2"))
                .build());

        luna.next(ServerMessage::hasFloorChanged);
        ServerMessage set = luna.next(ServerMessage::hasVoiceAudibleSet);
        assertThat(set.getScope().getFloorId()).isEqualTo("2");
        List<ServerMessage> all = luna.received();
        int changed = indexOf(all, ServerMessage::hasFloorChanged);
        assertThat(all.subList(changed, all.size()))
                .filteredOn(ServerMessage::hasVoiceAudibleSet)
                .allMatch(m -> m.getScope().getFloorId().equals("2"));
    }

    // --- helpers

    private static boolean hears(ServerMessage message, String who) {
        return message.hasVoiceAudibleSet()
                && message.getVoiceAudibleSet().getAudibleParticipantIdsList().contains(who);
    }

    private static boolean isEmptySet(ServerMessage message) {
        return message.hasVoiceAudibleSet() && message.getVoiceAudibleSet().getAudibleParticipantIdsCount() == 0;
    }

    private static void assertNeverHears(WorldSocketTestClient client, String who) {
        assertThat(client.received())
                .filteredOn(ServerMessage::hasVoiceAudibleSet)
                .isNotEmpty()
                .noneMatch(m -> hears(m, who));
    }

    private static void assertSetsFollowTheFirstSnapshot(WorldSocketTestClient client) {
        List<ServerMessage> all = client.received();
        int snapshot = indexOf(all, ServerMessage::hasSnapshot);
        int firstSet = indexOf(all, ServerMessage::hasVoiceAudibleSet);
        assertThat(snapshot).isNotNegative();
        assertThat(firstSet).isGreaterThan(snapshot);
    }

    /**
     * Sequenced floor events (seq ≥ 1) after the Snapshot follow its seq one by one; no second Snapshot (no resync).
     * The joiner's own PresenceJoined comes just before its Snapshot with the same seq, so only what follows counts.
     */
    private static void assertGapFreeWithOneSnapshot(WorldSocketTestClient client) {
        List<ServerMessage> all = client.received();
        assertThat(all).filteredOn(ServerMessage::hasSnapshot).hasSize(1);
        int snapshot = indexOf(all, ServerMessage::hasSnapshot);
        long expected = all.get(snapshot).getSnapshot().getSeq();
        int sequenced = 0;
        for (ServerMessage message : all.subList(snapshot + 1, all.size())) {
            if (message.getSeq() > 0) {
                assertThat(message.getSeq()).as("floor seq without gaps").isEqualTo(++expected);
                sequenced++;
            }
        }
        assertThat(sequenced).as("sequenced events after the bubble").isPositive();
    }

    private static int indexOf(List<ServerMessage> all, java.util.function.Predicate<ServerMessage> wanted) {
        for (int i = 0; i < all.size(); i++) {
            if (wanted.test(all.get(i))) {
                return i;
            }
        }
        return -1;
    }

    private LoftHttp http() {
        return new LoftHttp(port);
    }

    private String id(String email) {
        return users.findByGoogleSubject("dev:" + email).orElseThrow().id().value();
    }

    private WorldSocketTestClient joined(String email, String name) throws Exception {
        return joined(http().devLogin(email, name));
    }

    private WorldSocketTestClient joined(String session) throws Exception {
        WorldSocketTestClient client = WorldSocketTestClient.connect(port, session);
        clients.add(client);
        joined.add(client.join().getSnapshot().getSelfUserId());
        return client;
    }
}
