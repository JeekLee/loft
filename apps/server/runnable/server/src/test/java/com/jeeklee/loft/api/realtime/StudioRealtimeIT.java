package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.protocol.v1.FloorSummary;
import com.jeeklee.loft.protocol.v1.NotificationKind;
import com.jeeklee.loft.protocol.v1.PresenceLeftReason;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.protocol.v1.StudioExitReason;
import com.jeeklee.loft.protocol.v1.StudioKind;
import com.jeeklee.loft.protocol.v1.StudioSlot;
import com.jeeklee.loft.protocol.v1.StudioSlotState;
import com.jeeklee.loft.studio.application.service.AllocatedStudio;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import com.jeeklee.loft.studio.application.service.StudioApplicationService;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * M4 S5 ({@code e2e} profile): the studio BC drives the real world actor over
 * real sockets. Allocations go through studio's use cases (as the admin endpoints do); their committed events reach
 * the world through {@code world-infra}'s relay. Same context configuration as the studio API ITs (KI-008).
 *
 * <p>Floor 2 (floor-template): spawns (48,144) and (80,144), studio door {@code n} reachable from (144 + 96(n-1),
 * 144). Studio map: spawn (208,112), within reach of its exit door.
 */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
@ExtendWith(OutputCaptureExtension.class)
class StudioRealtimeIT {

    @Autowired
    com.jeeklee.loft.studio.application.service.StudioAnnouncementService announcements;

    @Test
    void announcementAudienceAndRevisionReachRoomUpdateAndSnapshotThroughRelay() throws Exception {
        String ownerCookie = http().devLogin("announcement-wire-owner@example.com", "공지주인");
        String guestCookie = http().devLogin("announcement-wire-guest@example.com", "공지손님");
        var owner = StudioTestClient.connect(port, ownerCookie);
        clients.add(owner);
        owner.join();
        owner.rideTo("2");
        var guest = StudioTestClient.connect(port, guestCookie);
        clients.add(guest);
        guest.join();
        guest.rideTo("2");
        String id = approve(member(owner), "공지방").studioId().value();
        var today = java.time.LocalDate.now(com.jeeklee.loft.studio.domain.model.AnnouncementDates.ZONE);
        var item = announcements.create(
                member(owner),
                new com.jeeklee.loft.studio.application.service.StudioAnnouncementService.Input(
                        "공지", "내용", today, today, false));
        String route = "/api/studios/" + id + "/announcements";
        assertThat(http().get(route, ownerCookie).statusCode()).isEqualTo(200);
        assertThat(http().get(route, guestCookie).statusCode()).isEqualTo(403);
        var loaded = directory.load();
        world.tell(new WorldCommand.LoadDirectory(loaded.studios(), loaded.floors()));
        guest.walkToDoor(1);
        var entered = guest.entered(id, "");
        assertThat(entered.getStudioEntered().getSnapshot().getStudio().getAnnouncementsRevision())
                .isEqualTo(1);
        assertThat(http().get(route, guestCookie).statusCode()).isEqualTo(200);
        announcements.takeDown(member(owner), item.id(), item.version());
        var update = guest.next(
                m -> m.hasStudioUpdated() && m.getStudioUpdated().getStudio().getAnnouncementsRevision() == 2);
        assertThat(update.getStudioUpdated().getStudio().getAnnouncementsRevision())
                .isEqualTo(2);
        guest.send(com.jeeklee.loft.protocol.v1.ClientMessage.newBuilder()
                .setRequestSnapshot(com.jeeklee.loft.protocol.v1.RequestSnapshot.getDefaultInstance())
                .build());
        assertThat(guest.next(ServerMessage::hasSnapshot)
                        .getSnapshot()
                        .getStudio()
                        .getAnnouncementsRevision())
                .isEqualTo(2);
        guest.leave();
        guest.next(ServerMessage::hasStudioExited);
        assertThat(http().get(route, guestCookie).statusCode()).isEqualTo(403);
    }

    /** A lock password that must never show up in the logs. */
    private static final String SECRET = "쉿-비밀-7319";

    private static final MemberId ADMIN = new MemberId(UUID.randomUUID().toString());

    @LocalServerPort
    int port;

    @Autowired
    WorldRuntime world;

    @Autowired
    StudioDirectory directory;

    @Autowired
    StudioApplicationService applications;

    @Autowired
    StudioAllocationService allocation;

    @Autowired
    com.jeeklee.loft.studio.application.service.StudioDoorService doors;

    private final List<StudioTestClient> clients = new ArrayList<>();

    /** The previous test's studios are gone from the database (DatabaseCleaner): the world follows. */
    @BeforeEach
    void worldFollowsTheCleanDirectory() {
        StudioDirectory.Loaded loaded = directory.load();
        world.tell(new WorldCommand.LoadDirectory(loaded.studios(), loaded.floors()));
    }

    @AfterEach
    void leave() throws Exception {
        for (StudioTestClient client : clients) {
            client.close();
            if (client.selfId != null) {
                world.tell(new WorldCommand.Leave(new ParticipantId(client.selfId)));
            }
        }
    }

    @Autowired
    com.jeeklee.loft.studio.application.service.StudioRegularsService regulars;

    @Test
    void regularEntersLockedRoomWithoutPasswordAndKickBanOverridesRegular() throws Exception {
        var owner = onFloorTwo("kick-owner@example.com", "내보냄주인");
        var guest = onFloorTwo("kick-guest@example.com", "내보냄손님");
        String id = approve(member(owner), "단골잠금방").studioId().value();
        regulars.add(member(owner), null, guest.selfId);
        allocation.lock(member(owner), SECRET);
        guest.next(m -> m.hasStudioSlotUpdated()
                && m.getStudioSlotUpdated().getSlot().getStudioId().equals(id)
                && m.getStudioSlotUpdated().getSlot().getState() == StudioSlotState.STUDIO_SLOT_STATE_LOCKED);
        owner.walkToDoor(1);
        owner.entered(id, "");
        guest.walkToDoor(1);
        guest.entered(id, "");
        owner.send(com.jeeklee.loft.protocol.v1.ClientMessage.newBuilder()
                .setKickFromStudio(com.jeeklee.loft.protocol.v1.KickFromStudio.newBuilder()
                        .setUserId(guest.selfId)
                        .setBanMinutes(10))
                .build());
        assertThat(owner.next(ServerMessage::hasKickResult).getKickResult().getUserId())
                .isEqualTo(guest.selfId);
        var exit = guest.next(ServerMessage::hasStudioExited).getStudioExited();
        assertThat(exit.getReason()).isEqualTo(StudioExitReason.STUDIO_EXIT_REASON_KICKED);
        assertThat(exit.getBanUntilMs()).isPositive();
        guest.place(exit.getSnapshot());
        guest.enter(id, SECRET);
        var error = guest.next(ServerMessage::hasError).getError();
        assertThat(error.getCode()).isEqualTo("STU-024");
        assertThat(error.getRetryAfterMinutes()).isEqualTo(10);
        var admin = onFloorTwo("owner@example.com", "사장님");
        Thread.sleep(300); // fresh movement budget after the elevator arrival (R28)
        admin.walkToDoor(1);
        admin.entered(id, SECRET);
        owner.send(com.jeeklee.loft.protocol.v1.ClientMessage.newBuilder()
                .setKickFromStudio(com.jeeklee.loft.protocol.v1.KickFromStudio.newBuilder()
                        .setUserId(admin.selfId)
                        .setBanMinutes(10))
                .build());
        owner.next(ServerMessage::hasKickResult);
        var adminExit = admin.next(ServerMessage::hasStudioExited).getStudioExited();
        assertThat(adminExit.getBanUntilMs()).isPositive();
        admin.place(adminExit.getSnapshot());
        admin.enter(id, "");
        assertThat(admin.next(ServerMessage::hasError).getError().getCode()).isEqualTo("STU-002");
        admin.entered(id, SECRET);
    }

    @Test
    void doorChangesReachFloorEventsSnapshotsAndFloorLists() throws Exception {
        StudioTestClient owner = onFloorTwo("door-owner@example.com", "문주인");
        AllocatedStudio studio = approve(member(owner), "문");
        owner.next(ServerMessage::hasStudioSlotUpdated);
        doors.plate(member(owner), com.jeeklee.loft.studio.domain.model.DoorPlateColor.SKY);
        ServerMessage plate = owner.next(m -> m.hasStudioSlotUpdated()
                && m.getStudioSlotUpdated().getSlot().getPlateColor().equals("SKY"));
        assertThat(plate.getStudioSlotUpdated().getSlot().getPhotoVersion()).isZero();
        doors.intro(member(owner), "가\r\n🙂");
        var updated = owner.next(m -> m.hasStudioSlotUpdated()
                && m.getStudioSlotUpdated().getSlot().getIntro().equals("가 🙂"));
        assertThat(updated.getStudioSlotUpdated().getSlot().getPlateColor()).isEqualTo("SKY");
        var image = new java.awt.image.BufferedImage(20, 20, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 20; y++) for (int x = 0; x < 20; x++) image.setRGB(x, y, 0x6e96e6);
        var bytes = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", bytes);
        long version = doors.put(member(owner), bytes.toByteArray());
        owner.next(m ->
                m.hasStudioSlotUpdated() && m.getStudioSlotUpdated().getSlot().getPhotoVersion() == version);
        owner.send(com.jeeklee.loft.protocol.v1.ClientMessage.newBuilder()
                .setRequestSnapshot(com.jeeklee.loft.protocol.v1.RequestSnapshot.getDefaultInstance())
                .build());
        var snapshot = owner.next(ServerMessage::hasSnapshot).getSnapshot();
        assertThat(snapshot.getSlotsList().getFirst().getPhotoVersion()).isEqualTo(version);
        assertThat(snapshot.getSlotsList().getFirst().getIntro()).isEqualTo("가 🙂");
        owner.listFloors();
        var floors = owner.next(ServerMessage::hasFloorList).getFloorList();
        assertThat(floors.getFloorsList().stream()
                        .flatMap(f -> f.getSlotsList().stream())
                        .filter(slot ->
                                slot.getStudioId().equals(studio.studioId().value()))
                        .findFirst()
                        .orElseThrow()
                        .getIntro())
                .isEqualTo("가 🙂");
    }

    @Test
    void anApprovalOpensTheDoorAndOnlyTheRoomSeesAndHearsWhatHappensInside() throws Exception {
        StudioTestClient luna = onFloorTwo("luna@example.com", "루나");
        StudioTestClient sol = onFloorTwo("sol@example.com", "솔라");
        luna.drain();
        sol.drain();

        AllocatedStudio studio = approve(member(luna), "루나의 방");
        String studioId = studio.studioId().value();

        // The applicant, connected, gets the notice live; everyone on floor 2 sees the door open.
        ServerMessage notice = luna.next(ServerMessage::hasNotificationsChanged);
        assertThat(notice.getSeq()).isZero();
        assertThat(notice.getNotificationsChanged().getUpserted(0).getKind())
                .isEqualTo(NotificationKind.NOTIFICATION_KIND_STUDIO_APPROVED);
        assertThat(notice.getNotificationsChanged().getUpserted(0).getId()).isNotBlank();
        assertThat(notice.getNotificationsChanged().getUpserted(0).getStudio().getName())
                .isEqualTo("루나의 방");
        assertThat(notice.getNotificationsChanged().getUpserted(0).getStudio().getFloorNumber())
                .isEqualTo(2);
        assertThat(notice.getNotificationsChanged().getUpserted(0).getStudio().getSlot())
                .isEqualTo(1);
        ServerMessage opened = sol.next(ServerMessage::hasStudioSlotUpdated);
        assertThat(opened.getScope().getFloorId()).isEqualTo("2");
        assertThat(opened.getSeq()).isPositive();
        assertThat(opened.getStudioSlotUpdated().getSlot())
                .extracting(StudioSlot::getState, StudioSlot::getName, StudioSlot::getSlot, StudioSlot::getStudioId)
                .containsExactly(StudioSlotState.STUDIO_SLOT_STATE_OCCUPIED, "루나의 방", 1, studioId);

        // Luna goes in: the corridor sees her leave, nothing more.
        luna.walkToDoor(1);
        ServerMessage entered = luna.entered(studioId, "");
        assertThat(entered.getSeq()).isZero();
        assertThat(entered.getScope().getStudioId()).isEqualTo(studioId);
        assertThat(entered.getScope().getFloorId()).isEmpty();
        assertThat(entered.getStudioEntered().getSnapshot().getFloor().getMapId())
                .isEqualTo("studio");
        assertThat(entered.getStudioEntered().getStudio().getKind()).isEqualTo(StudioKind.STUDIO_KIND_ALLOCATED);
        assertThat(entered.getStudioEntered().getStudio().getOwnerUserId()).isEqualTo(luna.selfId);
        ServerMessage left = sol.next(ServerMessage::hasPresenceLeft);
        assertThat(left.getPresenceLeft().getUserId()).isEqualTo(luna.selfId);
        assertThat(left.getPresenceLeft().getReason()).isEqualTo(PresenceLeftReason.PRESENCE_LEFT_REASON_FLOOR_CHANGED);

        // FIFO barrier: Luna's bubble is processed (she hears it) before Sol's ListFloors reaches the actor, and Sol's
        // replies are queued in order, so a bubble meant for Sol would arrive before the FloorList.
        luna.chat("방 안에서만");
        ServerMessage own = luna.next(ServerMessage::hasChatBubble);
        assertThat(own.getScope().getStudioId()).isEqualTo(studioId);
        sol.listFloors();
        List<ServerMessage> toSol = sol.until(ServerMessage::hasFloorList);
        assertThat(toSol).noneMatch(ServerMessage::hasChatBubble);
        assertThat(toSol)
                .noneMatch(m -> m.hasPositionsBatch()
                        && m.getPositionsBatch().getPositionsList().stream()
                                .anyMatch(p -> p.getUserId().equals(luna.selfId)));
        FloorSummary floorTwo = floor(toSol.get(toSol.size() - 1), "2");
        assertThat(floorTwo.getOnline()).isEqualTo(2); // the corridor and the studio on floor 2
        assertThat(floorTwo.getSlots(0).getOnline()).isEqualTo(1);

        // Sol goes in too: now they see and hear each other.
        sol.walkToDoor(1);
        ServerMessage solInside = sol.entered(studioId, "");
        assertThat(solInside.getStudioEntered().getSnapshot().getPresencesList())
                .extracting(p -> p.getUserId())
                .contains(luna.selfId, sol.selfId);
        ServerMessage joined = luna.next(ServerMessage::hasPresenceJoined);
        assertThat(joined.getScope().getStudioId()).isEqualTo(studioId);
        assertThat(joined.getPresenceJoined().getPresence().getUserId()).isEqualTo(sol.selfId);
        sol.chat("안녕");
        ServerMessage heard = luna.next(ServerMessage::hasChatBubble);
        assertThat(heard.getChatBubble().getUserId()).isEqualTo(sol.selfId);

        // And Sol leaves through the exit door to the corridor below the door.
        sol.leave();
        ServerMessage exited = sol.next(ServerMessage::hasStudioExited);
        assertThat(exited.getStudioExited().getReason()).isEqualTo(StudioExitReason.STUDIO_EXIT_REASON_LEFT);
        assertThat(exited.getScope().getFloorId()).isEqualTo("2");
    }

    @Test
    void aLockedStudioNeedsTheRightPasswordExceptForItsOwner(CapturedOutput output) throws Exception {
        StudioTestClient luna = onFloorTwo("luna@example.com", "루나");
        StudioTestClient sol = onFloorTwo("sol@example.com", "솔라");
        String studioId = approve(member(luna), "루나의 방").studioId().value();
        allocation.lock(member(luna), SECRET);
        ServerMessage locked = sol.next(m -> m.hasStudioSlotUpdated()
                && m.getStudioSlotUpdated().getSlot().getState() == StudioSlotState.STUDIO_SLOT_STATE_LOCKED);
        assertThat(locked.getStudioSlotUpdated().getSlot().getStudioId()).isEqualTo(studioId);

        sol.walkToDoor(1);
        sol.enter(studioId, "");
        assertThat(sol.next(ServerMessage::hasError).getError().getCode()).isEqualTo("STU-002");
        sol.enter(studioId, "wrong-" + SECRET);
        assertThat(sol.next(ServerMessage::hasError).getError().getCode()).isEqualTo("STU-003");
        assertThat(sol.entered(studioId, SECRET).getStudioEntered().getStudio().getLocked())
                .isTrue();

        luna.walkToDoor(1);
        luna.entered(studioId, ""); // the owner needs no password
        assertThat(output.getAll()).doesNotContain(SECRET); // never logged (Review Focus 2)
    }

    @Test
    void aRevokeBringsEveryoneInsideOutAndTellsTheOwner() throws Exception {
        StudioTestClient luna = onFloorTwo("luna@example.com", "루나");
        StudioTestClient sol = onFloorTwo("sol@example.com", "솔라");
        AllocatedStudio studio = approve(member(luna), "루나의 방");
        String studioId = studio.studioId().value();
        luna.walkToDoor(1);
        luna.entered(studioId, "");
        sol.walkToDoor(1);
        sol.entered(studioId, "");
        luna.drain();

        allocation.revoke(studio.studioId(), ADMIN, "규칙 위반");

        // The notice goes straight to the owner's socket, the exit comes from the actor: either may be first.
        List<ServerMessage> toLuna = new ArrayList<>(luna.until(ServerMessage::hasStudioExited));
        if (toLuna.stream().noneMatch(ServerMessage::hasNotificationsChanged)) {
            toLuna.add(luna.next(ServerMessage::hasNotificationsChanged));
        }
        for (ServerMessage out : List.of(
                toLuna.stream()
                        .filter(ServerMessage::hasStudioExited)
                        .findFirst()
                        .orElseThrow(),
                sol.next(ServerMessage::hasStudioExited))) {
            assertThat(out.getStudioExited().getStudioId()).isEqualTo(studioId);
            assertThat(out.getStudioExited().getReason()).isEqualTo(StudioExitReason.STUDIO_EXIT_REASON_CLOSED);
            assertThat(out.getScope().getFloorId()).isEqualTo("2");
            assertThat(out.getStudioExited().getSnapshot().getSlots(0).getState())
                    .isEqualTo(StudioSlotState.STUDIO_SLOT_STATE_EMPTY);
        }
        ServerMessage notice = toLuna.stream()
                .filter(ServerMessage::hasNotificationsChanged)
                .findFirst()
                .orElseThrow();
        assertThat(notice.getNotificationsChanged().getUpserted(0).getKind())
                .isEqualTo(NotificationKind.NOTIFICATION_KIND_STUDIO_REVOKED);
        assertThat(notice.getNotificationsChanged().getUpserted(0).getStudio().getReason())
                .isEqualTo("규칙 위반");
    }

    @Test
    void floorTwoIsStillTheSeededFloor() throws Exception {
        StudioTestClient luna = StudioTestClient.connect(port, http().devLogin("luna@example.com", "루나"));
        clients.add(luna);
        luna.join();

        assertFloorTwoAsBefore(luna.rideTo("2").getFloorChanged().getSnapshot());
    }

    @Test
    void theFifthApprovalAddsFloorThreeWithoutARestart() throws Exception {
        StudioTestClient sol = StudioTestClient.connect(port, http().devLogin("sol@example.com", "솔라"));
        clients.add(sol);
        sol.join();
        // The actor keeps floors across tests (LoadDirectory only adds them), and only this test makes floor 3: if
        // another test in this context ever does, this precondition says so instead of passing on a stale floor.
        sol.listFloors();
        assertThat(sol.next(ServerMessage::hasFloorList).getFloorList().getFloorsList())
                .extracting(FloorSummary::getFloorId)
                .as("floor 3 must not exist before the fifth approval")
                .doesNotContain("3");
        for (int i = 1; i <= 4; i++) {
            approve(new MemberId(UUID.randomUUID().toString()), "작업실 " + i);
        }

        AllocatedStudio fifth = approve(new MemberId(UUID.randomUUID().toString()), "작업실 5");

        // FloorAdded and StudioChanged are relayed independently: seeing floor 3 alone can precede its slot.
        // Follow hints until both the floor and its occupied first slot have arrived (R18), without a sleep.
        assertThat(fifth.location().floor().value()).isEqualTo(3);
        Optional<FloorSummary> listed = Optional.empty();
        for (int hints = 0; listed.isEmpty(); hints++) {
            assertThat(hints).as("FloorsChanged hints before floor 3 is listed").isLessThan(6);
            ServerMessage hint = sol.next(ServerMessage::hasFloorsChanged);
            assertThat(hint.getSeq()).isZero();
            sol.listFloors();
            listed = sol.next(ServerMessage::hasFloorList).getFloorList().getFloorsList().stream()
                    .filter(f -> f.getFloorId().equals("3"))
                    .filter(f -> f.getSlotsCount() > 0
                            && f.getSlots(0).getState() == StudioSlotState.STUDIO_SLOT_STATE_OCCUPIED)
                    .findFirst();
        }
        FloorSummary floorThree = listed.orElseThrow();
        assertThat(floorThree.getNumber()).isEqualTo(3);
        assertThat(floorThree.getSlotsList())
                .extracting(StudioSlot::getState)
                .containsExactly(
                        StudioSlotState.STUDIO_SLOT_STATE_OCCUPIED,
                        StudioSlotState.STUDIO_SLOT_STATE_EMPTY,
                        StudioSlotState.STUDIO_SLOT_STATE_EMPTY,
                        StudioSlotState.STUDIO_SLOT_STATE_EMPTY);
    }

    private StudioTestClient onFloorTwo(String email, String name) throws Exception {
        StudioTestClient client = StudioTestClient.connect(port, http().devLogin(email, name));
        clients.add(client);
        client.join();
        client.rideTo("2");
        return client;
    }

    @Autowired
    com.jeeklee.loft.identity.application.repository.UserRepository users;

    /** Approve refuses an applicant whose account does not exist ({@code STU-040}): register it first. */
    private void registered(String id) {
        var userId = new com.jeeklee.loft.identity.domain.model.UserId(id);
        if (users.findById(userId).isEmpty()) {
            users.save(com.jeeklee.loft.identity.domain.model.User.register(
                    userId,
                    new com.jeeklee.loft.identity.domain.model.GoogleAccount(
                            "it-" + id, "it-" + id + "@example.com", true),
                    java.time.Instant.parse("2026-11-16T00:00:00Z")));
        }
    }

    private AllocatedStudio approve(MemberId applicant, String name) {
        registered(applicant.value());
        return allocation.approve(applications.submit(applicant, name, ""), ADMIN);
    }

    private static MemberId member(StudioTestClient client) {
        return new MemberId(client.selfId);
    }

    private static FloorSummary floor(ServerMessage list, String id) {
        return list.getFloorList().getFloorsList().stream()
                .filter(f -> f.getFloorId().equals(id))
                .findFirst()
                .orElseThrow(() -> new AssertionError("floor " + id + " not listed: " + list));
    }

    private LoftHttp http() {
        return new LoftHttp(port);
    }

    static void assertFloorTwoAsBefore(com.jeeklee.loft.protocol.v1.Snapshot floor) {
        assertThat(floor.getFloor().getFloorId()).isEqualTo("2");
        assertThat(floor.getFloor().getNumber()).isEqualTo(2);
        assertThat(floor.getFloor().getMapId()).isEqualTo("floor-template");
        assertThat(floor.getSlotsList())
                .extracting(StudioSlot::getSlot, StudioSlot::getState, StudioSlot::getStudioId)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1, StudioSlotState.STUDIO_SLOT_STATE_EMPTY, ""),
                        org.assertj.core.groups.Tuple.tuple(2, StudioSlotState.STUDIO_SLOT_STATE_EMPTY, ""),
                        org.assertj.core.groups.Tuple.tuple(3, StudioSlotState.STUDIO_SLOT_STATE_EMPTY, ""),
                        org.assertj.core.groups.Tuple.tuple(4, StudioSlotState.STUDIO_SLOT_STATE_EMPTY, ""));
    }
}
