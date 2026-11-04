package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.EnterStudio;
import com.jeeklee.loft.protocol.v1.FloorInfo;
import com.jeeklee.loft.protocol.v1.FloorsChanged;
import com.jeeklee.loft.protocol.v1.LeaveStudio;
import com.jeeklee.loft.protocol.v1.Presence;
import com.jeeklee.loft.protocol.v1.Scope;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.protocol.v1.Snapshot;
import com.jeeklee.loft.protocol.v1.StudioEntered;
import com.jeeklee.loft.protocol.v1.StudioExitReason;
import com.jeeklee.loft.protocol.v1.StudioExited;
import com.jeeklee.loft.protocol.v1.StudioInfo;
import com.jeeklee.loft.protocol.v1.StudioKind;
import com.jeeklee.loft.protocol.v1.StudioNotice;
import com.jeeklee.loft.protocol.v1.StudioNoticeKind;
import com.jeeklee.loft.protocol.v1.StudioSlot;
import com.jeeklee.loft.protocol.v1.StudioSlotState;
import com.jeeklee.loft.protocol.v1.StudioSlotUpdated;
import com.jeeklee.loft.protocol.v1.StudioUpdated;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

/** M4 studio messages (S1): every new body survives a binary round trip, and the wire bytes match TS. */
class StudioProtocolRoundTripTest {

    private static final Scope FLOOR_2 =
            Scope.newBuilder().setWorldId("loft").setFloorId("2").build();

    private static final Scope ROOM = Scope.newBuilder()
            .setWorldId("loft")
            .setStudioId("0190f5c2-7c1e-7a3b-9f00-000000000001")
            .build();

    private static final Scope WORLD = Scope.newBuilder().setWorldId("loft").build();

    private static final StudioInfo STUDIO = StudioInfo.newBuilder()
            .setStudioId("0190f5c2-7c1e-7a3b-9f00-000000000001")
            .setName("루나의 작업실")
            .setOwnerUserId("0190f5c2-0000-7000-8000-000000000042")
            .setLocked(true)
            .setFloorId("3")
            .setSlot(2)
            .setKind(StudioKind.STUDIO_KIND_ALLOCATED)
            .build();

    private static final StudioSlot LOCKED_SLOT = StudioSlot.newBuilder()
            .setState(StudioSlotState.STUDIO_SLOT_STATE_LOCKED)
            .setName("루나의 작업실")
            .setSlot(2)
            .setStudioId("0190f5c2-7c1e-7a3b-9f00-000000000001")
            .setOnline(5)
            .build();

    private static final Snapshot ROOM_SNAPSHOT = Snapshot.newBuilder()
            .setSeq(4)
            .setSelfUserId("u1")
            .setFloor(FloorInfo.newBuilder().setFloorId("3").setNumber(3).setMapId("studio"))
            .addPresences(Presence.newBuilder()
                    .setUserId("u1")
                    .setDisplayName("루나")
                    .setX(64)
                    .setY(96))
            .setStudio(STUDIO)
            .build();

    private static final Snapshot FLOOR_SNAPSHOT = Snapshot.newBuilder()
            .setSeq(11)
            .setSelfUserId("u1")
            .setFloor(FloorInfo.newBuilder().setFloorId("2").setNumber(2).setMapId("floor-template"))
            .addSlots(StudioSlot.newBuilder()
                    .setState(StudioSlotState.STUDIO_SLOT_STATE_OCCUPIED)
                    .setName("민트 방")
                    .setSlot(1)
                    .setStudioId("s-1")
                    .setOnline(1))
            .addSlots(LOCKED_SLOT)
            .addSlots(StudioSlot.newBuilder()
                    .setState(StudioSlotState.STUDIO_SLOT_STATE_EMPTY)
                    .setSlot(3))
            .build();

    @Test
    void everyStudioClientBodySurvivesBinaryRoundTrip() throws Exception {
        List<ClientMessage> messages = List.of(
                ClientMessage.newBuilder()
                        .setEnterStudio(
                                EnterStudio.newBuilder().setStudioId("public-1").setPassword(""))
                        .build(),
                ClientMessage.newBuilder()
                        .setEnterStudio(EnterStudio.newBuilder()
                                .setStudioId("0190f5c2-7c1e-7a3b-9f00-000000000001")
                                .setPassword("비밀번호 1234"))
                        .build(),
                ClientMessage.newBuilder()
                        .setLeaveStudio(LeaveStudio.getDefaultInstance())
                        .build());

        for (ClientMessage original : messages) {
            ClientMessage decoded = ClientMessage.parseFrom(original.toByteArray());
            assertThat(decoded).isEqualTo(original);
            assertThat(decoded.getBodyCase()).isEqualTo(original.getBodyCase());
        }
    }

    @Test
    void everyStudioServerBodySurvivesBinaryRoundTrip() throws Exception {
        List<ServerMessage> messages = List.of(
                // Direct (seq 0), scope = the room.
                ServerMessage.newBuilder()
                        .setSeq(0)
                        .setScope(ROOM)
                        .setStudioEntered(
                                StudioEntered.newBuilder().setStudio(STUDIO).setSnapshot(ROOM_SNAPSHOT))
                        .build(),
                // Direct (seq 0), scope = the floor returned to.
                ServerMessage.newBuilder()
                        .setSeq(0)
                        .setScope(FLOOR_2)
                        .setStudioExited(StudioExited.newBuilder()
                                .setStudioId(STUDIO.getStudioId())
                                .setReason(StudioExitReason.STUDIO_EXIT_REASON_CLOSED)
                                .setSnapshot(FLOOR_SNAPSHOT))
                        .build(),
                // Floor-scoped broadcast.
                ServerMessage.newBuilder()
                        .setSeq(12)
                        .setScope(FLOOR_2)
                        .setStudioSlotUpdated(StudioSlotUpdated.newBuilder().setSlot(LOCKED_SLOT))
                        .build(),
                // Room-scoped broadcast.
                ServerMessage.newBuilder()
                        .setSeq(5)
                        .setScope(ROOM)
                        .setStudioUpdated(StudioUpdated.newBuilder().setStudio(STUDIO))
                        .build(),
                // World hint, direct.
                ServerMessage.newBuilder()
                        .setSeq(0)
                        .setScope(WORLD)
                        .setFloorsChanged(FloorsChanged.getDefaultInstance())
                        .build(),
                // Direct notice.
                ServerMessage.newBuilder()
                        .setSeq(0)
                        .setScope(WORLD)
                        .setStudioNotice(StudioNotice.newBuilder()
                                .setNoticeId("n-1")
                                .setKind(StudioNoticeKind.STUDIO_NOTICE_KIND_REVOKED)
                                .setStudioName("루나의 작업실")
                                .setReason("운영 정책 위반")
                                .setFloorNumber(3)
                                .setSlot(2))
                        .build(),
                // Floor snapshot with door states, and a room snapshot with its studio.
                ServerMessage.newBuilder()
                        .setSeq(0)
                        .setScope(FLOOR_2)
                        .setSnapshot(FLOOR_SNAPSHOT)
                        .build(),
                ServerMessage.newBuilder()
                        .setSeq(0)
                        .setScope(ROOM)
                        .setSnapshot(ROOM_SNAPSHOT)
                        .build());

        for (ServerMessage original : messages) {
            ServerMessage decoded = ServerMessage.parseFrom(original.toByteArray());
            assertThat(decoded).isEqualTo(original);
            assertThat(decoded.getBodyCase()).isEqualTo(original.getBodyCase());
            assertThat(decoded.getSeq()).isEqualTo(original.getSeq());
            assertThat(decoded.getScope()).isEqualTo(original.getScope());
        }
    }

    @Test
    void roomScopeKeepsStudioIdAndLeavesFloorEmpty() throws Exception {
        ServerMessage decoded = ServerMessage.parseFrom(ServerMessage.newBuilder()
                .setSeq(5)
                .setScope(ROOM)
                .setStudioUpdated(StudioUpdated.newBuilder().setStudio(STUDIO))
                .build()
                .toByteArray());

        assertThat(decoded.getScope().getStudioId()).isEqualTo("0190f5c2-7c1e-7a3b-9f00-000000000001");
        assertThat(decoded.getScope().getFloorId()).isEmpty();
    }

    @Test
    void newEnumValuesKeepTheirNumbers() {
        assertThat(StudioSlotState.STUDIO_SLOT_STATE_EMPTY.getNumber()).isEqualTo(1);
        assertThat(StudioSlotState.STUDIO_SLOT_STATE_OCCUPIED.getNumber()).isEqualTo(2);
        assertThat(StudioSlotState.STUDIO_SLOT_STATE_LOCKED.getNumber()).isEqualTo(3);
        assertThat(StudioKind.STUDIO_KIND_PUBLIC.getNumber()).isEqualTo(1);
        assertThat(StudioKind.STUDIO_KIND_ALLOCATED.getNumber()).isEqualTo(2);
        assertThat(StudioExitReason.STUDIO_EXIT_REASON_LEFT.getNumber()).isEqualTo(1);
        assertThat(StudioExitReason.STUDIO_EXIT_REASON_CLOSED.getNumber()).isEqualTo(2);
        assertThat(StudioNoticeKind.STUDIO_NOTICE_KIND_APPROVED.getNumber()).isEqualTo(1);
        assertThat(StudioNoticeKind.STUDIO_NOTICE_KIND_REJECTED.getNumber()).isEqualTo(2);
        assertThat(StudioNoticeKind.STUDIO_NOTICE_KIND_REVOKED.getNumber()).isEqualTo(3);
    }

    /** Same message and bytes as packages/protocol/test/studio.test.ts. */
    @Test
    void enterStudioMatchesTheGoldenBytesSharedWithTs() throws Exception {
        // enter_studio=60 (tag e203) {studio_id=1 "public-1", password=2 "abcd"}
        String golden = "e20310" + "0a087075626c69632d31" + "120461626364";
        ClientMessage message = ClientMessage.newBuilder()
                .setEnterStudio(EnterStudio.newBuilder().setStudioId("public-1").setPassword("abcd"))
                .build();

        assertThat(HexFormat.of().formatHex(message.toByteArray())).isEqualTo(golden);
        assertThat(ClientMessage.parseFrom(HexFormat.of().parseHex(golden))).isEqualTo(message);
    }

    /** Same message and bytes as packages/protocol/test/studio.test.ts. */
    @Test
    void roomScopedStudioUpdatedMatchesTheGoldenBytesSharedWithTs() throws Exception {
        // seq=1 3 | scope=2 {world_id=1 "loft", studio_id=2 "s1"} |
        // studio_updated=63 (tag fa03) {studio=1 {studio_id=1 "s1", name=2 "A", locked=4 true}}
        String golden =
                "0803" + "120a" + "0a046c6f6674" + "12027331" + "fa030b" + "0a09" + "0a027331" + "120141" + "2001";
        ServerMessage message = ServerMessage.newBuilder()
                .setSeq(3)
                .setScope(Scope.newBuilder().setWorldId("loft").setStudioId("s1"))
                .setStudioUpdated(StudioUpdated.newBuilder()
                        .setStudio(StudioInfo.newBuilder()
                                .setStudioId("s1")
                                .setName("A")
                                .setLocked(true)))
                .build();

        assertThat(HexFormat.of().formatHex(message.toByteArray())).isEqualTo(golden);
        assertThat(ServerMessage.parseFrom(HexFormat.of().parseHex(golden))).isEqualTo(message);
    }
}
