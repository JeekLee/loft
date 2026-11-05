package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.protocol.v1.AvatarAppearance;
import com.jeeklee.loft.protocol.v1.ChatBubble;
import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.Emote;
import com.jeeklee.loft.protocol.v1.EmoteKind;
import com.jeeklee.loft.protocol.v1.Facing;
import com.jeeklee.loft.protocol.v1.FloorChanged;
import com.jeeklee.loft.protocol.v1.FloorInfo;
import com.jeeklee.loft.protocol.v1.FloorList;
import com.jeeklee.loft.protocol.v1.FloorSummary;
import com.jeeklee.loft.protocol.v1.JoinWorld;
import com.jeeklee.loft.protocol.v1.ListFloors;
import com.jeeklee.loft.protocol.v1.Move;
import com.jeeklee.loft.protocol.v1.PositionCorrection;
import com.jeeklee.loft.protocol.v1.PositionUpdate;
import com.jeeklee.loft.protocol.v1.PositionsBatch;
import com.jeeklee.loft.protocol.v1.Presence;
import com.jeeklee.loft.protocol.v1.PresenceJoined;
import com.jeeklee.loft.protocol.v1.PresenceLeft;
import com.jeeklee.loft.protocol.v1.PresenceLeftReason;
import com.jeeklee.loft.protocol.v1.PresenceUpdated;
import com.jeeklee.loft.protocol.v1.RequestSnapshot;
import com.jeeklee.loft.protocol.v1.Scope;
import com.jeeklee.loft.protocol.v1.SendChat;
import com.jeeklee.loft.protocol.v1.SendEmote;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.protocol.v1.SetAway;
import com.jeeklee.loft.protocol.v1.Sit;
import com.jeeklee.loft.protocol.v1.SitState;
import com.jeeklee.loft.protocol.v1.Snapshot;
import com.jeeklee.loft.protocol.v1.Stand;
import com.jeeklee.loft.protocol.v1.StudioSlot;
import com.jeeklee.loft.protocol.v1.StudioSlotState;
import com.jeeklee.loft.protocol.v1.UseElevator;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

/** M2 world messages (W1): every new body survives a binary round trip, and the wire bytes match TS. */
class WorldProtocolRoundTripTest {

    private static final Scope FLOOR_1 =
            Scope.newBuilder().setWorldId("loft").setFloorId("1").build();

    private static final AvatarAppearance APPEARANCE = AvatarAppearance.newBuilder()
            .setSkin("skin-2")
            .setHairStyle("bob")
            .setHairColor("black")
            .setOutfit("hoodie")
            .setAccessory("none")
            .build();

    @Test
    void everyWorldClientBodySurvivesBinaryRoundTrip() throws Exception {
        List<ClientMessage> messages = List.of(
                ClientMessage.newBuilder()
                        .setJoinWorld(JoinWorld.getDefaultInstance())
                        .build(),
                ClientMessage.newBuilder()
                        .setMove(Move.newBuilder()
                                .setX(320)
                                .setY(-48)
                                .setFacing(Facing.FACING_LEFT)
                                .setMoving(true)
                                .setInputSeq(9))
                        .build(),
                ClientMessage.newBuilder()
                        .setUseElevator(UseElevator.newBuilder().setFloorId("2"))
                        .build(),
                ClientMessage.newBuilder()
                        .setSendChat(SendChat.newBuilder().setText("안녕 👋"))
                        .build(),
                ClientMessage.newBuilder()
                        .setSendEmote(SendEmote.newBuilder().setKind(EmoteKind.EMOTE_KIND_MUSIC))
                        .build(),
                ClientMessage.newBuilder()
                        .setSit(Sit.newBuilder().setSeatId("stool-3"))
                        .build(),
                ClientMessage.newBuilder().setStand(Stand.getDefaultInstance()).build(),
                ClientMessage.newBuilder()
                        .setSetAway(SetAway.newBuilder().setAway(true))
                        .build(),
                ClientMessage.newBuilder()
                        .setRequestSnapshot(RequestSnapshot.getDefaultInstance())
                        .build(),
                ClientMessage.newBuilder()
                        .setListFloors(ListFloors.getDefaultInstance())
                        .build());

        for (ClientMessage original : messages) {
            ClientMessage decoded = ClientMessage.parseFrom(original.toByteArray());
            assertThat(decoded).isEqualTo(original);
            assertThat(decoded.getBodyCase()).isEqualTo(original.getBodyCase());
        }
        assertThat(messages).extracting(ClientMessage::getBodyCase).doesNotHaveDuplicates();
    }

    @Test
    void snapshotKeepsItsOwnSeqAndFullPresences() throws Exception {
        ServerMessage original = ServerMessage.newBuilder()
                .setSeq(0)
                .setScope(FLOOR_1)
                .setSnapshot(Snapshot.newBuilder()
                        .setSeq(17)
                        .setSelfUserId("u-1")
                        .setFloor(FloorInfo.newBuilder()
                                .setFloorId("1")
                                .setNumber(1)
                                .setMapId("hall-1f"))
                        .addPresences(Presence.newBuilder()
                                .setUserId("u-1")
                                .setDisplayName("루나")
                                .setTag("1234")
                                .setAppearance(APPEARANCE)
                                .setX(100)
                                .setY(200)
                                .setFacing(Facing.FACING_DOWN)
                                .setSeatId("sofa-1")))
                .build();

        ServerMessage decoded = ServerMessage.parseFrom(original.toByteArray());

        assertThat(decoded).isEqualTo(original);
        assertThat(decoded.getScope().getFloorId()).isEqualTo("1");
        assertThat(decoded.getSnapshot().getSeq()).isEqualTo(17L);
        assertThat(decoded.getSnapshot().getPresences(0).getAppearance().getHairColor())
                .isEqualTo("black");
    }

    @Test
    void everyWorldServerBodySurvivesBinaryRoundTrip() throws Exception {
        // Floor broadcasts: seq >= 1.
        List<ServerMessage.Builder> broadcasts = List.of(
                ServerMessage.newBuilder()
                        .setPositionsBatch(PositionsBatch.newBuilder()
                                .addPositions(PositionUpdate.newBuilder()
                                        .setUserId("u-1")
                                        .setX(1)
                                        .setY(2)
                                        .setFacing(Facing.FACING_UP)
                                        .setMoving(true))
                                .addPositions(PositionUpdate.newBuilder()
                                        .setUserId("u-2")
                                        .setX(3)
                                        .setY(4)
                                        .setFacing(Facing.FACING_RIGHT))),
                ServerMessage.newBuilder()
                        .setPresenceJoined(PresenceJoined.newBuilder()
                                .setPresence(Presence.newBuilder()
                                        .setUserId("u-2")
                                        .setDisplayName("솔")
                                        .setTag("0007")
                                        .setAppearance(APPEARANCE))),
                ServerMessage.newBuilder()
                        .setPresenceLeft(PresenceLeft.newBuilder()
                                .setUserId("u-2")
                                .setReason(PresenceLeftReason.PRESENCE_LEFT_REASON_FLOOR_CHANGED)),
                ServerMessage.newBuilder()
                        .setPresenceUpdated(PresenceUpdated.newBuilder()
                                .setUserId("u-2")
                                .setDisplayName("솔라")
                                .setTag("0007")
                                .setAppearance(APPEARANCE)),
                ServerMessage.newBuilder()
                        .setChatBubble(ChatBubble.newBuilder()
                                .setUserId("u-2")
                                .setText("hi")
                                .setSentAtMs(1_762_000_000_000L)),
                ServerMessage.newBuilder()
                        .setEmote(Emote.newBuilder().setUserId("u-2").setKind(EmoteKind.EMOTE_KIND_CLAP)),
                ServerMessage.newBuilder()
                        .setSitState(SitState.newBuilder().setUserId("u-2").setSeatId("stool-3")));
        // Direct replies: seq 0.
        List<ServerMessage.Builder> directs = List.of(
                ServerMessage.newBuilder()
                        .setFloorList(FloorList.newBuilder()
                                .addFloors(FloorSummary.newBuilder()
                                        .setFloorId("2")
                                        .setNumber(2)
                                        .setOnline(3)
                                        .addSlots(StudioSlot.newBuilder()
                                                .setState(StudioSlotState.STUDIO_SLOT_STATE_EMPTY)))),
                ServerMessage.newBuilder()
                        .setPositionCorrection(PositionCorrection.newBuilder()
                                .setX(64)
                                .setY(96)
                                .setFacing(Facing.FACING_DOWN)
                                .setLastInputSeq(9)),
                ServerMessage.newBuilder()
                        .setFloorChanged(FloorChanged.newBuilder()
                                .setFromFloorId("1")
                                .setToFloorId("2")
                                .setSnapshot(Snapshot.newBuilder()
                                        .setSeq(3)
                                        .setSelfUserId("u-1")
                                        .setFloor(FloorInfo.newBuilder()
                                                .setFloorId("2")
                                                .setNumber(2)
                                                .setMapId("floor-template")))));

        for (ServerMessage.Builder body : broadcasts) {
            assertRoundTrip(body.setSeq(5).setScope(FLOOR_1).build());
        }
        for (ServerMessage.Builder body : directs) {
            assertRoundTrip(body.setSeq(0).setScope(FLOOR_1).build());
        }
    }

    private static void assertRoundTrip(ServerMessage original) throws Exception {
        ServerMessage decoded = ServerMessage.parseFrom(original.toByteArray());
        assertThat(decoded).isEqualTo(original);
        assertThat(decoded.getBodyCase()).isEqualTo(original.getBodyCase());
        assertThat(decoded.getSeq()).isEqualTo(original.getSeq());
    }

    @Test
    void emoteKindHasExactlySixKindsBesidesUnspecified() {
        assertThat(EmoteKind.EMOTE_KIND_UNSPECIFIED.getNumber()).isZero();
        assertThat(Arrays.stream(EmoteKind.values())
                        .filter(k -> k != EmoteKind.UNRECOGNIZED)
                        .map(Enum::name))
                .containsExactly(
                        "EMOTE_KIND_UNSPECIFIED",
                        "EMOTE_KIND_THUMBS_UP",
                        "EMOTE_KIND_LAUGH",
                        "EMOTE_KIND_WOW",
                        "EMOTE_KIND_HEART",
                        "EMOTE_KIND_CLAP",
                        "EMOTE_KIND_MUSIC");
    }

    /** Same message and bytes as packages/protocol/test/world.test.ts. */
    @Test
    void positionsBatchMatchesTheGoldenBytesSharedWithTs() throws Exception {
        String golden = "0807" + "1209" + "0a046c6f6674" + "1a0131" + "6a0f" + "0a0d" + "0a027531" + "108005" + "1860"
                + "2003" + "2801";
        ServerMessage message = ServerMessage.newBuilder()
                .setSeq(7)
                .setScope(FLOOR_1)
                .setPositionsBatch(PositionsBatch.newBuilder()
                        .addPositions(PositionUpdate.newBuilder()
                                .setUserId("u1")
                                .setX(320)
                                .setY(48)
                                .setFacing(Facing.FACING_LEFT)
                                .setMoving(true)))
                .build();

        assertThat(HexFormat.of().formatHex(message.toByteArray())).isEqualTo(golden);
        assertThat(ServerMessage.parseFrom(HexFormat.of().parseHex(golden))).isEqualTo(message);
    }

    /** Same message and bytes as packages/protocol/test/world.test.ts. */
    @Test
    void moveMatchesTheGoldenBytesSharedWithTs() throws Exception {
        String golden = "1a0b" + "088005" + "105f" + "1803" + "2001" + "2809";
        ClientMessage message = ClientMessage.newBuilder()
                .setMove(Move.newBuilder()
                        .setX(320)
                        .setY(-48)
                        .setFacing(Facing.FACING_LEFT)
                        .setMoving(true)
                        .setInputSeq(9))
                .build();

        assertThat(HexFormat.of().formatHex(message.toByteArray())).isEqualTo(golden);
        assertThat(ClientMessage.parseFrom(HexFormat.of().parseHex(golden))).isEqualTo(message);
    }

    /** Same message and bytes as packages/protocol/test/world.test.ts. */
    @Test
    void positionCorrectionMatchesTheGoldenBytesSharedWithTs() throws Exception {
        String golden = "1209" + "0a046c6f6674" + "1a0131" + "b2010a" + "088001" + "10c001" + "1801" + "2009";
        ServerMessage message = ServerMessage.newBuilder()
                .setSeq(0)
                .setScope(FLOOR_1)
                .setPositionCorrection(PositionCorrection.newBuilder()
                        .setX(64)
                        .setY(96)
                        .setFacing(Facing.FACING_DOWN)
                        .setLastInputSeq(9))
                .build();

        assertThat(HexFormat.of().formatHex(message.toByteArray())).isEqualTo(golden);
        assertThat(ServerMessage.parseFrom(HexFormat.of().parseHex(golden))).isEqualTo(message);
    }
}
