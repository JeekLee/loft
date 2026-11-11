import {
  type ClientMessage,
  create,
  ServerMessageSchema,
  StudioExitReason,
  StudioKind,
  StudioNoticeKind,
  StudioSlotState,
} from "@loft/protocol";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { worldMessages as m } from "@/shared/api/mocks";
import { recordClientEvent } from "@/shared/lib/telemetry";

import { STUDIO_CLOSED_NOTICE } from "./catalog";
import { createWorld } from "./world";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

beforeEach(() => {
  vi.useFakeTimers();
  vi.setSystemTime(1_000_000);
  vi.mocked(recordClientEvent).mockClear();
});
afterEach(() => vi.useRealTimers());

const luna = { userId: "u1", displayName: "루나", tag: "0427", x: 144, y: 144 };
const sol = { userId: "u2", displayName: "솔", tag: "1111", x: 240, y: 144 };
const garam = { userId: "u3", displayName: "가람", tag: "2222", x: 208, y: 112 };

const secret = { studioId: "s-secret", name: "비밀 작업실", ownerUserId: "u3", locked: true, floorId: "2", slot: 2 };
const floor2Slots = [
  { slot: 1, state: StudioSlotState.OCCUPIED, name: "솔의 방", studioId: "s-sol", online: 1 },
  { slot: 2, state: StudioSlotState.LOCKED, name: "비밀 작업실", studioId: "s-secret", online: 0 },
];

/** Joined on floor 2 (seq 5) with its doors. */
function onFloor2() {
  const sent: ClientMessage[] = [];
  const world = createWorld({ now: () => Date.now() });
  world.connected((message) => sent.push(message));
  world.receive(m.snapshot({ floorId: "2", seq: 5, selfUserId: "u1", presences: [luna, sol], slots: floor2Slots }));
  sent.length = 0;
  const last = () => sent.at(-1);
  return { world, sent, last, state: () => world.store.getState() };
}

/** Inside the locked studio (room seq 3) with garam. */
function inSecret() {
  const ctx = onFloor2();
  ctx.world.receive(
    m.studioEntered({ studio: secret, seq: 3, selfUserId: "u1", presences: [{ ...luna, x: 208, y: 112 }, garam] }),
  );
  ctx.sent.length = 0;
  return ctx;
}

const outOfScopeEvents = () =>
  vi.mocked(recordClientEvent).mock.calls.filter(([name]) => name === "world_event_out_of_scope");

describe("floor doors (M4)", () => {
  it("keeps the floor snapshot's doors by slot number", () => {
    const { state } = onFloor2();
    expect(state().slots[1]).toEqual({ slot: 1, state: StudioSlotState.OCCUPIED, name: "솔의 방", studioId: "s-sol", online: 1, plateColor: "", intro: "", photoVersion: 0 });
    expect(state().slots[2]?.state).toBe(StudioSlotState.LOCKED);
    expect(state().slots[3]).toEqual({ slot: 3, state: StudioSlotState.EMPTY, name: "", studioId: "", online: 0, plateColor: "", intro: "", photoVersion: 0 });
    expect(state().studio).toBeNull();
  });

  it("replaces one door on StudioSlotUpdated (floor seq)", () => {
    const { world, state } = onFloor2();
    world.receive(m.slotUpdated({ seq: 6, floorId: "2" }, { slot: 3, state: StudioSlotState.OCCUPIED, name: "새 방", studioId: "s-new" }));
    expect(state().seq).toBe(6n);
    expect(state().slots[3]).toMatchObject({ state: StudioSlotState.OCCUPIED, name: "새 방", studioId: "s-new" });
    expect(state().slots[1]?.name).toBe("솔의 방");
  });
});

describe("entering a studio (M4)", () => {
  it("an open door sends EnterStudio with that studio id and no password", () => {
    const { world, last, state } = onFloor2();
    world.useDoor("studio:1");
    expect(last()?.body).toMatchObject({ case: "enterStudio", value: { studioId: "s-sol", password: "" } });
    expect(state().entry).toMatchObject({ studioId: "s-sol", name: "솔의 방", pending: true, askPassword: false });
    // A second press while waiting sends nothing more.
    world.useDoor("studio:1");
    expect(world.store.getState().entry?.pending).toBe(true);
  });

  it("an empty door sends nothing and says it is empty", () => {
    const { world, sent, state } = onFloor2();
    world.useDoor("studio:4");
    expect(sent).toEqual([]);
    expect(state().notice?.code).toBe("STU-005");
    expect(state().entry).toBeNull();
  });

  it("public studio doors enter public-1 / public-2", () => {
    const sent: ClientMessage[] = [];
    const world = createWorld({ now: () => Date.now() });
    world.connected((message) => sent.push(message));
    world.receive(m.snapshot({ seq: 1, selfUserId: "u1", presences: [luna] }));
    world.useDoor("public-studio:2");
    expect(sent.at(-1)?.body).toMatchObject({ case: "enterStudio", value: { studioId: "public-2", password: "" } });
  });

  it("a locked studio asks for the password (STU-002), then sends it; wrong / too many stay in the dialog", () => {
    const { world, last, state } = onFloor2();
    world.useDoor("studio:2");
    world.receive(m.error("STU-002"));
    expect(state().entry).toMatchObject({ studioId: "s-secret", name: "비밀 작업실", pending: false, askPassword: true, error: null });
    expect(state().notice?.code).toBe("STU-002");

    expect(world.enterStudio("s-secret", "1234")).toBe(true);
    expect(last()?.body).toMatchObject({ case: "enterStudio", value: { studioId: "s-secret", password: "1234" } });
    expect(state().entry).toMatchObject({ pending: true, askPassword: true, error: null });

    world.receive(m.error("STU-003"));
    expect(state().entry).toMatchObject({ pending: false, askPassword: true, error: "STU-003" });
    expect(state().notice?.code).toBe("STU-003");

    world.enterStudio("s-secret", "4321");
    world.receive(m.error("STU-004"));
    expect(state().entry).toMatchObject({ askPassword: true, error: "STU-004" });

    world.cancelStudioEntry();
    expect(state().entry).toBeNull();
  });

  it("the password never reaches telemetry", () => {
    const { world } = onFloor2();
    world.useDoor("studio:2");
    world.receive(m.error("STU-002"));
    world.enterStudio("s-secret", "hunter22");
    world.receive(m.error("STU-003"));
    expect(JSON.stringify(vi.mocked(recordClientEvent).mock.calls)).not.toContain("hunter22");
  });

  it.each(["STU-001", "STU-005", "STU-006", "STU-007"])("%s ends the attempt with a notice", (code) => {
    const { world, state } = onFloor2();
    world.useDoor("studio:1");
    world.receive(m.error(code));
    expect(state().entry).toBeNull();
    expect(state().notice?.code).toBe(code);
  });

  it("StudioEntered switches to the room: studio map, its people, its seq; the floor is gone", () => {
    const { world, state } = onFloor2();
    world.receive(m.chat({ seq: 6, floorId: "2" }, "u2", "안녕"));
    world.useDoor("studio:2");
    // The entrant's own PresenceJoined in the room comes before StudioEntered (covered by its snapshot).
    world.receive(m.joined({ seq: 3, studioId: "s-secret" }, luna));
    world.receive(
      m.studioEntered({ studio: secret, seq: 3, selfUserId: "u1", presences: [{ ...luna, x: 208, y: 112 }, garam] }),
    );
    expect(outOfScopeEvents()).toEqual([]);
    expect(state().studio).toEqual({
      studioId: "s-secret",
      name: "비밀 작업실",
      ownerUserId: "u3",
      locked: true,
      floorId: "2",
      slot: 2,
      kind: StudioKind.ALLOCATED,
      announcementsRevision: 0n,
    });
    expect(state().floor?.mapId).toBe("studio");
    expect(state().seq).toBe(3n);
    expect(Object.keys(state().people).sort()).toEqual(["u1", "u3"]);
    expect(state().positions.u1).toMatchObject({ x: 208, y: 112 });
    expect(state().bubbles).toEqual({});
    expect(state().slots).toEqual({});
    expect(state().entry).toBeNull();
  });
});

describe("inside a studio (M4)", () => {
  it("applies room events of this studio only; floor events and other rooms are out of scope", () => {
    const { world, state } = inSecret();
    world.receive(m.chat({ seq: 4, studioId: "s-secret" }, "u3", "어서 와요"));
    expect(state().bubbles.u3?.text).toBe("어서 와요");
    expect(state().seq).toBe(4n);

    world.receive(m.joined({ seq: 7, floorId: "1" }, sol));
    world.receive(m.chat({ seq: 5, studioId: "s-other" }, "u3", "다른 방"));
    expect(state().people.u2).toBeUndefined();
    expect(state().bubbles.u3?.text).toBe("어서 와요");
    expect(state().seq).toBe(4n);
    expect(outOfScopeEvents()).toHaveLength(2);
  });

  it("drops unsequenced bubbles and emotes of another scope (R12)", () => {
    const { world, state } = inSecret();
    world.receive(m.chat({ seq: 0, floorId: "2" }, "u3", "복도 말"));
    expect(state().bubbles.u3).toBeUndefined();
    world.receive(m.chat({ seq: 0, studioId: "s-secret" }, "u3", "방 말"));
    expect(state().bubbles.u3?.text).toBe("방 말");
  });

  it("StudioUpdated renames or locks the studio", () => {
    const { world, state } = inSecret();
    world.receive(m.studioUpdated({ seq: 4, studioId: "s-secret" }, { ...secret, name: "새 이름", locked: false }));
    expect(state().studio).toMatchObject({ name: "새 이름", locked: false });
  });

  it("a room snapshot (resync or re-join) keeps the studio", () => {
    const { world, state } = inSecret();
    world.receive(m.snapshot({ studio: secret, seq: 9, selfUserId: "u1", presences: [luna] }));
    expect(state().studio?.studioId).toBe("s-secret");
    expect(state().floor?.mapId).toBe("studio");
    expect(state().seq).toBe(9n);
  });

  it("the exit door sends LeaveStudio; StudioExited puts us back on the floor in front of the door", () => {
    const { world, last, state } = inSecret();
    world.useDoor("exit");
    expect(last()?.body.case).toBe("leaveStudio");
    // The floor's PresenceJoined for us comes before StudioExited (covered by its snapshot).
    world.receive(m.joined({ seq: 8, floorId: "2" }, luna));
    world.receive(
      m.studioExited("s-secret", {
        floorId: "2",
        seq: 8,
        selfUserId: "u1",
        presences: [{ ...luna, x: 240, y: 112 }, sol],
        slots: floor2Slots,
      }),
    );
    expect(outOfScopeEvents()).toEqual([]);
    expect(state().studio).toBeNull();
    expect(state().floor).toEqual({ floorId: "2", number: 2, mapId: "floor-template" });
    expect(state().positions.u1).toMatchObject({ x: 240, y: 112 });
    expect(state().slots[2]?.name).toBe("비밀 작업실");
    expect(state().notice).toBeNull();
  });

  it("StudioExited(CLOSED) says the studio was closed", () => {
    const { world, state } = inSecret();
    world.receive(
      m.studioExited("s-secret", { floorId: "2", seq: 8, selfUserId: "u1", presences: [luna] }, StudioExitReason.CLOSED),
    );
    expect(state().studio).toBeNull();
    expect(state().notice?.code).toBe(STUDIO_CLOSED_NOTICE);
  });
});

describe("elevator list and notices (M4)", () => {
  it("FloorList keeps each door's state, name, id and head count", () => {
    const { world, state } = onFloor2();
    world.openElevator();
    world.receive(m.floorList([{ floorId: "1", number: 1, online: 3 }, { floorId: "2", number: 2, online: 4, slots: floor2Slots }]));
    expect(state().elevator.floors?.[1]?.slots).toEqual([
      { slot: 1, state: StudioSlotState.OCCUPIED, name: "솔의 방", studioId: "s-sol", online: 1, plateColor: "", intro: "", photoVersion: 0 },
      { slot: 2, state: StudioSlotState.LOCKED, name: "비밀 작업실", studioId: "s-secret", online: 0, plateColor: "", intro: "", photoVersion: 0 },
      { slot: 3, state: StudioSlotState.EMPTY, name: "", studioId: "", online: 0, plateColor: "", intro: "", photoVersion: 0 },
      { slot: 4, state: StudioSlotState.EMPTY, name: "", studioId: "", online: 0, plateColor: "", intro: "", photoVersion: 0 },
    ]);
  });

  it("FloorsChanged asks for the floor list again only while the elevator is open", () => {
    const { world, sent } = onFloor2();
    world.receive(m.floorsChanged());
    expect(sent).toEqual([]);
    world.openElevator();
    world.receive(m.floorsChanged());
    expect(sent.map((s) => s.body.case)).toEqual(["listFloors", "listFloors"]);
  });

  it("StudioNotice goes to the notice listeners (the studio query hook point)", () => {
    const { world } = onFloor2();
    const listener = vi.fn();
    const off = world.onStudioNotice(listener);
    world.receive(m.studioNotice({ noticeId: "n1", kind: StudioNoticeKind.APPROVED, studioName: "내 방", floorNumber: 3, slot: 2 }));
    expect(listener).toHaveBeenCalledWith({
      noticeId: "n1",
      kind: StudioNoticeKind.APPROVED,
      studioName: "내 방",
      reason: "",
      floorNumber: 3,
      slot: 2,
    });
    off();
    world.receive(m.studioNotice({ noticeId: "n2", kind: StudioNoticeKind.REJECTED }));
    expect(listener).toHaveBeenCalledTimes(1);
  });

  it("going offline drops a pending entry", () => {
    const { world, state } = onFloor2();
    world.useDoor("studio:2");
    world.disconnected();
    expect(state().entry).toBeNull();
  });
});

describe("review S6 fix round 1", () => {
  it("I1: inside a studio, door-floor events other than our own arrival are out of scope (recorded), and the exit snapshot is what counts", () => {
    const { world, state } = inSecret();
    world.receive(m.positions({ seq: 7, floorId: "2" }, [{ userId: "u2", x: 1, y: 2, facing: 1, moving: false }]));
    world.receive(m.chat({ seq: 8, floorId: "2" }, "u2", "복도 말"));
    world.receive(m.slotUpdated({ seq: 9, floorId: "2" }, { slot: 3, state: StudioSlotState.OCCUPIED, name: "새 방", studioId: "s-new" }));
    world.receive(m.chat({ seq: 0, floorId: "2" }, "u2", "복도 말 2"));
    expect(outOfScopeEvents()).toHaveLength(4);
    expect(state().bubbles.u2).toBeUndefined();
    expect(state().seq).toBe(3n);

    // Our own arrival on the door floor just before StudioExited is expected (covered by its snapshot): not recorded.
    world.receive(m.joined({ seq: 10, floorId: "2" }, luna));
    expect(outOfScopeEvents()).toHaveLength(4);
    world.receive(
      m.studioExited("s-secret", { floorId: "2", seq: 10, selfUserId: "u1", presences: [luna, sol], slots: floor2Slots }),
    );
    // No stale door state: the dropped SlotUpdated is not applied; the exit snapshot's doors are.
    expect(state().slots[3]).toMatchObject({ state: StudioSlotState.EMPTY, name: "" });
    expect(state().slots[2]?.name).toBe("비밀 작업실");
    expect(state().seq).toBe(10n);
  });

  it("M1: Cancel is ignored while the password check is pending; the reply still ends the entry", () => {
    const { world, state } = onFloor2();
    world.useDoor("studio:2");
    world.receive(m.error("STU-002"));
    world.enterStudio("s-secret", "1234");
    world.cancelStudioEntry();
    expect(state().entry).toMatchObject({ pending: true, askPassword: true });
    // The room's own PresenceJoined before StudioEntered is still expected.
    world.receive(m.joined({ seq: 3, studioId: "s-secret" }, luna));
    world.receive(m.studioEntered({ studio: secret, seq: 3, selfUserId: "u1", presences: [luna] }));
    expect(outOfScopeEvents()).toEqual([]);
    expect(state().studio?.studioId).toBe("s-secret");
    expect(state().entry).toBeNull();
  });

  it("M2: only STU / COM replies end a pending entry; another command's error leaves it alone", () => {
    const { world, state } = onFloor2();
    world.useDoor("studio:2");
    world.receive(m.error("WLD-004"));
    expect(state().entry).toMatchObject({ studioId: "s-secret", pending: true });
    expect(state().notice?.code).toBe("WLD-004");
    world.receive(m.error("STU-002"));
    expect(state().entry).toMatchObject({ askPassword: true, pending: false });
    // A server without studios answers COM-400: the attempt ends with a notice.
    world.enterStudio("s-secret", "1234");
    world.receive(m.error("COM-400"));
    expect(state().entry).toBeNull();
  });

  it("M2: a pending entry nobody answers ends after a while (the door works again)", () => {
    const { world, state, sent } = onFloor2();
    world.useDoor("studio:1");
    vi.advanceTimersByTime(10_000);
    expect(state().entry).toBeNull();
    world.useDoor("studio:1");
    expect(sent.filter((s) => s.body.case === "enterStudio")).toHaveLength(2);
  });

  it("M6: the exit door on a floor sends nothing", () => {
    const { world, sent } = onFloor2();
    world.useDoor("exit");
    expect(sent).toEqual([]);
  });
});


it("carries door customization through snapshots, slot updates and directory snapshots", () => {
  const { world, state } = onFloor2();
  const slot = { ...floor2Slots[0]!, plateColor: "SKY", intro: "A public intro", photoVersion: 23 };
  world.receive(m.snapshot({ floorId: "2", seq: 6, selfUserId: "u1", presences: [luna], slots: [slot] }));
  expect(state().slots[1]).toMatchObject({ plateColor: "SKY", intro: "A public intro", photoVersion: 23 });
  world.receive(m.slotUpdated({ floorId: "2", seq: 7 }, { ...slot, plateColor: "BONE", photoVersion: 24 }));
  expect(state().slots[1]).toMatchObject({ plateColor: "BONE", photoVersion: 24 });
  world.openStudioDirectory();
  world.receive(m.floorList([{ floorId: "2", number: 2, online: 0, slots: [slot] }]));
  expect(state().directory.floors?.[0]?.slots[0]).toMatchObject({ plateColor: "SKY", intro: "A public intro", photoVersion: 23 });
});

describe("M18 protocol compatibility", () => {
  it("ignores malformed StudioRedesigned without room identity", () => {
    const { world, sent, state } = inSecret();
    const before = state();
    world.receive(create(ServerMessageSchema, {
      scope: { worldId: "loft", studioId: secret.studioId },
      body: { case: "studioRedesigned", value: { snapshot: { selfUserId: "u1", seq: 99n, floor: { mapId: "studio-live" } } } },
    }));
    expect(state()).toBe(before);
    expect(sent).toEqual([]);
  });
});
